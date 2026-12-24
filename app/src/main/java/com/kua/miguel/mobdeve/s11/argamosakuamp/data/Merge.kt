package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import androidx.room.withTransaction
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import java.util.UUID

/** A whole set of data, from a backup file or from the phone before signing in. */
data class Bundle(
    val aisles: List<Aisle> = emptyList(),
    val lists: List<ShopList> = emptyList(),
    val items: List<Item> = emptyList(),
    val trips: List<TripWithLines> = emptyList(),
    val pantry: List<PantryItem> = emptyList(),
    val recipes: List<RecipeWithLines> = emptyList(),
    val photos: List<Photo> = emptyList(),
) {
    val isEmpty get() = items.isEmpty() && trips.isEmpty() && pantry.isEmpty() && recipes.isEmpty() && photos.isEmpty() &&
        lists.all { it.id == ShopList.FIRST && it.updatedAt == 0L } && aisles.all { it.updatedAt == 0L }
}

data class Merged(val items: Int, val trips: Int, val lists: Int)

suspend fun Store.bundle(): Bundle = db.withTransaction {
    Bundle(
        dao.allAisles().filter { !it.deleted }, dao.allLists().filter { !it.deleted }, dao.allItems().filter { !it.deleted },
        dao.allTrips().filter { !it.deleted }, dao.allPantry().filter { !it.deleted }, dao.allRecipes().filter { !it.deleted }, dao.photos(),
    )
}

/**
 * Adds [from] to this store without losing anything that is already here and without making doubles.
 *
 * - A row whose id is already here is the same row: the one here stays. (Deleted here and in the file: it comes back.)
 * - Lists with the same name become one list.
 * - An item already on that list, with the same name, unit and brand, stays one item with the larger amount, and gaps
 *   such as a missing price or note are filled in. Two such items inside [from] itself are kept as they were.
 *
 * It is one transaction, and running it twice changes nothing the second time.
 */
suspend fun Store.merge(from: Bundle, now: Long = System.currentTimeMillis()): Merged = db.withTransaction {
    var newItems = 0; var newTrips = 0; var newLists = 0

    // Aisles: the same id is the same aisle. Another aisle with the same name takes its place.
    val aisleIds = HashMap<String, String>()
    val aisles = dao.allAisles().filter { !it.deleted }
    for (a in from.aisles) {
        val here = aisles.firstOrNull { it.id == a.id } ?: aisles.firstOrNull { nameKey(it.name) == nameKey(a.name) }
        if (here == null) dao.putAisles(listOf(a.copy(updatedAt = now, dirty = true, deleted = false)))
        else if (here.id == a.id && here.updatedAt == 0L && a.updatedAt > 0) dao.putAisles(listOf(a.copy(updatedAt = now, dirty = true, deleted = false)))
        aisleIds[a.id] = here?.id ?: a.id
    }
    fun aisle(id: String) = aisleIds[id] ?: id

    val listIds = HashMap<String, String>()
    for (l in from.lists) {
        val lists = dao.allLists()
        val twin = lists.firstOrNull { !it.deleted && nameKey(it.name) == nameKey(l.name) }
        val same = lists.firstOrNull { it.id == l.id }
        listIds[l.id] = when {
            twin != null -> {
                if (twin.budget == null && l.budget != null || twin.shoppingSince == null && l.shoppingSince != null) dao.putLists(
                    listOf(twin.copy(budget = twin.budget ?: l.budget, shoppingSince = twin.shoppingSince ?: l.shoppingSince, updatedAt = maxOf(now, twin.updatedAt + 1), dirty = true)),
                )
                twin.id
            }
            // The first list has the same id on every phone, so a renamed one needs its own.
            same != null && (l.id == ShopList.FIRST || same.deleted) -> {
                val id = if (same.deleted && l.id != ShopList.FIRST) l.id else UUID.randomUUID().toString()
                newLists++
                dao.putLists(listOf(l.copy(id = id, updatedAt = maxOf(now, same.updatedAt + 1), dirty = true, deleted = false)))
                id
            }
            same != null -> same.id
            else -> {
                newLists++
                dao.putLists(listOf(l.copy(updatedAt = now, dirty = true, deleted = false)))
                l.id
            }
        }
    }

    val ours = dao.allItems()
    val byId = ours.associateBy { it.id }
    val incoming = from.items.map { it.id }.toSet()
    fun key(i: Item, list: String) = listOf(list, nameKey(i.name), i.unit, nameKey(i.brand.orEmpty()))
    val byKey = ours.filter { !it.deleted && it.id !in incoming }.associateBy { key(it, it.listId) }.toMutableMap()
    for (i in from.items) {
        val list = listIds[i.listId] ?: continue // an item of a list that is not in the file
        val here = byId[i.id]
        if (here != null && !here.deleted) continue
        val twin = byKey.remove(key(i, list))
        if (twin != null) {
            val filled = twin.copy(
                qty = maxOf(twin.qty, i.qty), price = twin.price ?: i.price, paid = twin.paid ?: i.paid, note = twin.note ?: i.note, photo = twin.photo ?: i.photo,
                state = if (twin.state == Item.TODO) i.state else twin.state,
            )
            if (filled != twin) dao.putItems(listOf(filled.copy(updatedAt = maxOf(now, twin.updatedAt + 1), dirty = true)))
        } else {
            newItems++
            dao.putItems(listOf(i.copy(listId = list, aisle = aisle(i.aisle), updatedAt = maxOf(now, (here?.updatedAt ?: 0) + 1), dirty = true, deleted = false)))
        }
    }

    for (t in from.trips) {
        val here = dao.trip(t.id)
        if (here != null && !here.deleted) continue
        newTrips++
        TripTable.put(
            dao,
            listOf(
                t.copy(
                    trip = t.trip.copy(listId = t.trip.listId?.let { listIds[it] ?: it }, updatedAt = maxOf(now, (here?.updatedAt ?: 0) + 1), dirty = true, deleted = false),
                    unordered = t.unordered.map { it.copy(aisle = aisle(it.aisle)) },
                ),
            ),
        )
    }

    val pantry = dao.allPantry()
    for (p in from.pantry) {
        val here = pantry.firstOrNull { it.id == p.id }
        if (here != null && !here.deleted) continue
        val twin = pantry.firstOrNull { !it.deleted && nameKey(it.name) == nameKey(p.name) && it.unit == p.unit }
        if (twin != null) {
            val filled = twin.copy(qty = maxOf(twin.qty, p.qty), expires = twin.expires ?: p.expires, photo = twin.photo ?: p.photo)
            if (filled != twin) dao.putPantry(listOf(filled.copy(updatedAt = maxOf(now, twin.updatedAt + 1), dirty = true)))
        } else dao.putPantry(listOf(p.copy(aisle = aisle(p.aisle), updatedAt = maxOf(now, (here?.updatedAt ?: 0) + 1), dirty = true, deleted = false)))
    }

    val recipes = dao.allRecipes()
    for (r in from.recipes) {
        val here = recipes.firstOrNull { it.id == r.id }
        if (here != null && !here.deleted) continue
        if (recipes.any { !it.deleted && nameKey(it.recipe.name) == nameKey(r.recipe.name) && sameLines(it, r) }) continue
        RecipeTable.put(dao, listOf(RecipeTable.mark(r, maxOf(now, (here?.updatedAt ?: 0) + 1), deleted = false, dirty = true)))
    }
    dao.addPhotos(from.photos.map { it.copy(uploaded = false) })
    Merged(newItems, newTrips, newLists)
}

private fun sameLines(a: RecipeWithLines, b: RecipeWithLines) =
    a.lines.map { Triple(nameKey(it.name), it.qty, it.unit) } == b.lines.map { Triple(nameKey(it.name), it.qty, it.unit) }
