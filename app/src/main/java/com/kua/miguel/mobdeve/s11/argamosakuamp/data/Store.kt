package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import androidx.room.withTransaction
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Aisles
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_QTY
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.cleanQty
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.convert
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** What finishing did, so it can be shown and undone. */
data class Finish(val tripId: String)

/**
 * Everything the app can do to one person's data. All of it is saved on the phone first; syncing is somebody else's job.
 * Deleting only marks a row, which is what makes "Undo" and syncing deletions possible.
 */
class Store(val db: OffDb, val owner: String, private val clock: () -> Long = System::currentTimeMillis) {
    val dao = db.dao()
    val isGuest get() = owner == GUEST

    val lists: Flow<List<ShopList>> = dao.lists()
    val trips: Flow<List<TripWithLines>> = dao.trips()
    val pantry: Flow<List<PantryItem>> = dao.pantry()
    val recipes: Flow<List<RecipeWithLines>> = dao.recipes()
    val aisles: Flow<List<Aisle>> = dao.aisles()
    val profile: Flow<Profile?> = dao.profile()

    private fun newId() = UUID.randomUUID().toString()

    /** Marks a change. The time always moves forward, even if the phone's clock was set back. */
    private fun <T : Synced> Table<T>.changed(row: T, deleted: Boolean = false) =
        mark(row, updatedAt = maxOf(clock(), row.updatedAt + 1), deleted = deleted, dirty = true)

    private suspend fun <T : Synced> save(table: Table<T>, vararg rows: T) = table.put(dao, rows.map { table.changed(it) })
    private suspend fun <T : Synced> setDeleted(table: Table<T>, id: String, deleted: Boolean) {
        table.get(dao, id)?.let { table.put(dao, listOf(table.changed(it, deleted))) }
    }

    /** The first list and the starting aisles. They count as unchanged, so they are the same on every phone. */
    suspend fun prepare(firstListName: String, aisleNames: Map<String, String>) = db.withTransaction {
        if (dao.list(ShopList.FIRST) == null) dao.putLists(listOf(ShopList(ShopList.FIRST, firstListName, position = 0.0)))
        val have = dao.allAisles().map { it.id }.toSet()
        dao.putAisles(
            Aisles.starters.filter { it !in have }.mapIndexed { n, id -> Aisle(id, aisleNames[id] ?: id, id, position = n.toDouble()) },
        )
    }

    // ---- Lists ----

    suspend fun saveList(id: String?, name: String, color: String, icon: String, budget: Long?): String = db.withTransaction {
        val old = id?.let { dao.list(it) }
        val row = old?.copy(name = name.trim(), color = color, icon = icon, budget = budget)
            ?: ShopList(newId(), name.trim(), color, icon, position = clock().toDouble(), budget = budget, createdAt = clock())
        save(ListTable, row)
        row.id
    }

    suspend fun updateList(id: String, change: (ShopList) -> ShopList) = db.withTransaction {
        dao.list(id)?.let { save(ListTable, change(it)) }
        Unit
    }

    suspend fun duplicateList(id: String, newName: String): String? = db.withTransaction {
        val old = dao.list(id) ?: return@withTransaction null
        val copy = old.copy(
            id = newId(), name = newName, position = clock().toDouble(), createdAt = clock(), updatedAt = 0, archived = false, shoppingSince = null,
        )
        save(ListTable, copy)
        save(ItemTable, *dao.itemsNow(id).map { it.copy(id = newId(), listId = copy.id, state = Item.TODO, paid = null, updatedAt = 0) }.toTypedArray())
        copy.id
    }

    suspend fun deleteList(id: String) = setDeleted(ListTable, id, true)
    suspend fun restoreList(id: String) = setDeleted(ListTable, id, false)

    // ---- Items ----

    /** Adds an item. The same thing in the same unit is not listed twice: the amounts are added together. */
    suspend fun addItem(item: Item): Added = db.withTransaction {
        val twin = dao.itemsNow(item.listId).firstOrNull {
            nameKey(it.name) == nameKey(item.name) && it.unit == item.unit && nameKey(it.brand.orEmpty()) == nameKey(item.brand.orEmpty()) && it.state == Item.TODO
        }
        if (twin != null) {
            save(
                ItemTable,
                twin.copy(
                    qty = cleanQty(twin.qty + item.qty), price = item.price ?: twin.price, note = item.note ?: twin.note, photo = item.photo ?: twin.photo,
                ),
            )
            Added(twin.id, twin)
        } else {
            val row = item.copy(id = newId(), name = item.name.trim(), position = (dao.lastPosition(item.listId) ?: 0.0) + 1, createdAt = clock(), updatedAt = 0)
            save(ItemTable, row)
            Added(row.id, null)
        }
    }

    /** Takes back one [addItem]. */
    suspend fun undoAdd(added: Added) = db.withTransaction {
        if (added.before == null) setDeleted(ItemTable, added.id, true)
        else dao.item(added.id)?.let { now -> save(ItemTable, added.before.copy(updatedAt = now.updatedAt)) }
        Unit
    }

    data class Added(val id: String, val before: Item?)

    suspend fun updateItem(id: String, change: (Item) -> Item) = db.withTransaction {
        dao.item(id)?.let { save(ItemTable, change(it)) }
        Unit
    }

    suspend fun deleteItem(id: String) = setDeleted(ItemTable, id, true)
    suspend fun restoreItem(id: String) = setDeleted(ItemTable, id, false)

    /** Saves the order after dragging. Only rows that moved are changed. */
    suspend fun reorder(ids: List<String>) = db.withTransaction {
        ids.forEachIndexed { n, id ->
            dao.item(id)?.takeIf { it.position != n.toDouble() }?.let { save(ItemTable, it.copy(position = n.toDouble())) }
        }
    }

    // ---- Shopping ----

    suspend fun startShopping(listId: String) = updateList(listId) { it.copy(shoppingSince = it.shoppingSince ?: clock(), archived = false) }
    suspend fun stopShopping(listId: String) = updateList(listId) { it.copy(shoppingSince = null) }

    /**
     * Saves the trip first, then takes what was bought off the list. What was not bought stays there for next time.
     * Null when nothing was picked up, because there is nothing to save.
     */
    suspend fun finish(listId: String): Finish? = db.withTransaction {
        val list = dao.list(listId) ?: return@withTransaction null
        val items = dao.itemsNow(listId).take(MAX_LINES)
        if (items.none { it.state == Item.PICKED }) return@withTransaction null
        val id = newId()
        val trip = Trip(id, listId, list.name, list.store, list.shoppingSince, finishedAt = clock(), budget = list.budget)
        val lines = items.mapIndexed { n, i ->
            TripLine(
                lineId(id, n), id, i.id, i.name, i.qty, i.unit, i.aisle, i.brand, i.price, i.paid,
                picked = i.state == Item.PICKED, notFound = i.state == Item.NOT_FOUND, photo = i.photo, position = n,
            )
        }
        save(TripTable, TripWithLines(trip, lines))
        for (i in items) if (i.state == Item.PICKED) setDeleted(ItemTable, i.id, true) else save(ItemTable, i.copy(state = Item.TODO, paid = null))
        save(ListTable, list.copy(shoppingSince = null))
        Finish(id)
    }

    /** Puts the list back exactly as it was, ticks and prices included. */
    suspend fun undoFinish(tripId: String) = db.withTransaction {
        val t = dao.trip(tripId) ?: return@withTransaction
        if (t.trip.deleted) return@withTransaction
        for (l in t.lines) {
            val item = l.itemId?.let { dao.item(it) } ?: continue
            val state = if (l.picked) Item.PICKED else if (l.notFound) Item.NOT_FOUND else Item.TODO
            save(ItemTable, item.copy(state = state, paid = l.paid))
        }
        t.trip.listId?.let { id -> dao.list(id)?.let { save(ListTable, it.copy(shoppingSince = t.trip.startedAt ?: clock())) } }
        setDeleted(TripTable, tripId, true)
    }

    suspend fun updateTrip(id: String, change: (Trip) -> Trip) = db.withTransaction {
        dao.trip(id)?.let { save(TripTable, it.copy(trip = change(it.trip))) }
        Unit
    }

    suspend fun deleteTrip(id: String) = setDeleted(TripTable, id, true)
    suspend fun restoreTrip(id: String) = setDeleted(TripTable, id, false)
    suspend fun clearHistory() = db.withTransaction { dao.allTrips().filter { !it.deleted }.forEach { setDeleted(TripTable, it.id, true) } }

    /** Puts lines of a past trip on a list. The price paid last time becomes the estimate. */
    suspend fun buyAgain(lines: List<TripLine>, listId: String): List<Added> = db.withTransaction {
        lines.map { l ->
            addItem(
                Item("", listId, l.name, l.qty, l.unit, l.aisle, brand = l.brand, price = l.paid ?: l.price, photo = l.photo),
            )
        }
    }

    suspend fun undoAdds(added: List<Added>) = db.withTransaction { added.asReversed().forEach { undoAdd(it) } }

    // ---- Pantry ----

    suspend fun savePantry(row: PantryItem): String {
        val r = if (row.id.isEmpty()) row.copy(id = newId()) else row
        save(PantryTable, r.copy(name = r.name.trim()))
        return r.id
    }

    suspend fun updatePantry(id: String, change: (PantryItem) -> PantryItem) = db.withTransaction {
        dao.pantryItem(id)?.let { save(PantryTable, change(it)) }
        Unit
    }

    suspend fun deletePantry(id: String) = setDeleted(PantryTable, id, true)
    suspend fun restorePantry(id: String) = setDeleted(PantryTable, id, false)

    /**
     * Moves bought items into the pantry. Something already there in a unit that can be compared is topped up.
     * Returns how each row was before (null for a new one), for [undoStock].
     */
    suspend fun stockPantry(lines: List<TripLine>): List<Pair<String, PantryItem?>> = db.withTransaction {
        lines.map { l ->
            val home = dao.allPantry().filter { !it.deleted && nameKey(it.name) == nameKey(l.name) }
            val match = home.firstNotNullOfOrNull { p -> convert(l.qty, Measure.of(l.unit), Measure.of(p.unit))?.let { p to it } }
            if (match != null) {
                save(PantryTable, match.first.copy(qty = cleanQty((match.first.qty + match.second).coerceAtMost(MAX_QTY))))
                match.first.id to match.first
            } else {
                val row = PantryItem(newId(), l.name, l.qty, l.unit, l.aisle, lowAt = Measure.of(l.unit).step, photo = l.photo)
                save(PantryTable, row)
                row.id to null
            }
        }
    }

    suspend fun undoStock(before: List<Pair<String, PantryItem?>>) = db.withTransaction {
        for ((id, old) in before.asReversed()) {
            if (old == null) setDeleted(PantryTable, id, true)
            else dao.pantryItem(id)?.let { save(PantryTable, it.copy(qty = old.qty)) }
        }
    }

    // ---- Recipes ----

    suspend fun saveRecipe(recipe: Recipe, lines: List<RecipeLine>): String {
        val id = recipe.id.ifEmpty { newId() }
        save(RecipeTable, RecipeWithLines(recipe.copy(id = id, name = recipe.name.trim()), lines.mapIndexed { n, l -> l.copy(id = lineId(id, n), recipeId = id, position = n) }))
        return id
    }

    suspend fun deleteRecipe(id: String) = setDeleted(RecipeTable, id, true)
    suspend fun restoreRecipe(id: String) = setDeleted(RecipeTable, id, false)

    // ---- Aisles ----

    suspend fun saveAisle(id: String?, name: String, icon: String) = db.withTransaction {
        val old = id?.let { dao.aisle(it) }
        val last = dao.allAisles().maxOfOrNull { it.position } ?: 0.0
        save(AisleTable, old?.copy(name = name.trim(), icon = icon) ?: Aisle(newId(), name.trim(), icon, last + 1))
    }

    suspend fun deleteAisle(id: String) = setDeleted(AisleTable, id, true)
    suspend fun restoreAisle(id: String) = setDeleted(AisleTable, id, false)
    suspend fun reorderAisles(ids: List<String>) = db.withTransaction {
        ids.forEachIndexed { n, id -> dao.aisle(id)?.takeIf { it.position != n.toDouble() }?.let { save(AisleTable, it.copy(position = n.toDouble())) } }
    }

    // ---- Profile ----

    suspend fun saveProfile(change: (Profile) -> Profile) = db.withTransaction {
        val old = dao.profileNow() ?: Profile()
        dao.putProfile(change(old).copy(id = "me", updatedAt = maxOf(clock(), old.updatedAt + 1), dirty = true))
    }

    /** Photos some row still shows. Anything else can go. */
    suspend fun photosInUse(): Set<String> = buildSet {
        dao.allItems().forEach { if (!it.deleted) it.photo?.let(::add) }
        dao.allTrips().forEach { t -> if (!t.deleted) { t.trip.receipt?.let(::add); t.lines.forEach { l -> l.photo?.let(::add) } } }
        dao.allPantry().forEach { if (!it.deleted) it.photo?.let(::add) }
        dao.profileNow()?.photo?.let(::add)
    }

    companion object {
        const val GUEST = "guest"

        /** The name of an account's file on this phone. */
        fun ownerOf(uid: String) = "u_" + uid.filter { it.isLetterOrDigit() }
    }
}
