package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Aisles
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_PRICE
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_QTY
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure

/** Thrown when a value read from a file or the account is not one we accept. The row it is in is skipped. */
class BadRow(field: String) : Exception(field)

private val idShape = Regex("[A-Za-z0-9_-]{1,64}")
private val photoShape = Regex("[^/\\\\\\p{Cntrl}]{1,120}")
private val control = Regex("[\\p{Cntrl}&&[^\n]]")

fun isId(s: String) = idShape.matches(s)

/** A bare file name. Anything that could point to another folder is refused. */
fun isPhotoName(s: String) = photoShape.matches(s) && !s.startsWith(".")

/** Reads values without trusting them. */
class Reader(private val map: Map<String, Any?>) {
    fun text(key: String, max: Int): String? = when (val v = map[key]) {
        null -> null
        is String -> v.replace(control, "").trim().take(max).ifEmpty { null }
        else -> throw BadRow(key)
    }

    fun need(key: String, max: Int): String = text(key, max) ?: throw BadRow(key)
    fun id(key: String): String? = text(key, 64)?.also { if (!isId(it)) throw BadRow(key) }
    fun photo(key: String): String? = text(key, 120)?.also { if (!isPhotoName(it)) throw BadRow(key) }

    fun decimal(key: String, default: Double, min: Double, max: Double): Double {
        val v = map[key] ?: return default
        val d = (v as? Number)?.toDouble() ?: throw BadRow(key)
        if (d.isNaN() || d < min || d > max) throw BadRow(key)
        return d
    }

    fun long(key: String, min: Long, max: Long): Long? {
        val v = map[key] ?: return null
        val n = (v as? Number)?.toLong() ?: throw BadRow(key)
        if (n < min || n > max) throw BadRow(key)
        return n
    }

    fun money(key: String) = long(key, 0, MAX_PRICE)
    fun time(key: String) = long(key, 0, LATEST)
    fun bool(key: String): Boolean = when (val v = map[key]) {
        null -> false
        is Boolean -> v
        else -> throw BadRow(key)
    }

    fun unit(key: String) = Measure.of(text(key, 12)).code
    fun aisle(key: String) = id(key) ?: Aisles.OTHER

    fun rows(key: String, max: Int): List<Reader> {
        val v = map[key] ?: return emptyList()
        val list = v as? List<*> ?: throw BadRow(key)
        if (list.size > max) throw BadRow(key)
        return list.map { row ->
            @Suppress("UNCHECKED_CAST")
            Reader((row as? Map<*, *>)?.takeIf { m -> m.keys.all { it is String } } as Map<String, Any?>? ?: throw BadRow(key))
        }
    }

    private companion object {
        const val LATEST = 4_102_444_800_000L // the year 2100
    }
}

const val MAX_LINES = 300

/** Lines are named after the row they belong to, so a file can never claim the lines of another one. */
fun lineId(parent: String, n: Int) = "$parent-$n"

/**
 * One kind of row: how it is stored on the phone, and how it is written as plain values.
 * The account, backups and shared lists all use the same written form.
 */
abstract class Table<T : Synced>(val name: String) {
    abstract suspend fun all(dao: OffDao): List<T>
    abstract suspend fun get(dao: OffDao, id: String): T?
    abstract suspend fun put(dao: OffDao, rows: List<T>)
    abstract suspend fun clean(dao: OffDao, id: String, at: Long)
    abstract fun write(row: T): Map<String, Any?>
    protected abstract fun read(id: String, r: Reader): T
    abstract fun mark(row: T, updatedAt: Long = row.updatedAt, deleted: Boolean = row.deleted, dirty: Boolean = row.dirty): T

    /** Null when the row is not valid. */
    fun readOrNull(id: String, map: Map<String, Any?>): T? = try {
        if (isId(id)) read(id, Reader(map)) else null
    } catch (e: BadRow) {
        null
    }
}

object ListTable : Table<ShopList>("lists") {
    override suspend fun all(dao: OffDao) = dao.allLists()
    override suspend fun get(dao: OffDao, id: String) = dao.list(id)
    override suspend fun put(dao: OffDao, rows: List<ShopList>) = dao.putLists(rows)
    override suspend fun clean(dao: OffDao, id: String, at: Long) = dao.cleanList(id, at)
    override fun mark(row: ShopList, updatedAt: Long, deleted: Boolean, dirty: Boolean) = row.copy(updatedAt = updatedAt, deleted = deleted, dirty = dirty)
    override fun write(row: ShopList) = mapOf(
        "name" to row.name, "color" to row.color, "icon" to row.icon, "position" to row.position, "archived" to row.archived,
        "budget" to row.budget, "sort" to row.sort, "store" to row.store, "shoppingSince" to row.shoppingSince, "createdAt" to row.createdAt,
    )

    override fun read(id: String, r: Reader) = ShopList(
        id = id, name = r.need("name", MAX_NAME),
        color = r.text("color", 12).takeIf { it in ShopList.colors } ?: "green",
        icon = r.text("icon", 12).takeIf { it in Aisles.icons } ?: Aisles.OTHER,
        position = r.decimal("position", 0.0, -1e15, 1e15), archived = r.bool("archived"), budget = r.money("budget"),
        sort = r.text("sort", 12).takeIf { it in ShopList.sorts } ?: ShopList.SORT_AISLE,
        store = r.text("store", MAX_NAME), shoppingSince = r.time("shoppingSince"), createdAt = r.time("createdAt") ?: 0,
    )
}

object ItemTable : Table<Item>("items") {
    override suspend fun all(dao: OffDao) = dao.allItems()
    override suspend fun get(dao: OffDao, id: String) = dao.item(id)
    override suspend fun put(dao: OffDao, rows: List<Item>) = dao.putItems(rows)
    override suspend fun clean(dao: OffDao, id: String, at: Long) = dao.cleanItem(id, at)
    override fun mark(row: Item, updatedAt: Long, deleted: Boolean, dirty: Boolean) = row.copy(updatedAt = updatedAt, deleted = deleted, dirty = dirty)
    override fun write(row: Item) = mapOf(
        "listId" to row.listId, "name" to row.name, "qty" to row.qty, "unit" to row.unit, "aisle" to row.aisle, "note" to row.note,
        "brand" to row.brand, "price" to row.price, "paid" to row.paid, "photo" to row.photo, "position" to row.position,
        "state" to row.state, "createdAt" to row.createdAt,
    )

    override fun read(id: String, r: Reader) = Item(
        id = id, listId = r.id("listId") ?: throw BadRow("listId"), name = r.need("name", MAX_NAME),
        qty = r.decimal("qty", 1.0, 0.001, MAX_QTY), unit = r.unit("unit"), aisle = r.aisle("aisle"),
        note = r.text("note", 200), brand = r.text("brand", MAX_NAME), price = r.money("price"), paid = r.money("paid"),
        photo = r.photo("photo"), position = r.decimal("position", 0.0, -1e15, 1e15),
        state = (r.long("state", 0, 2) ?: 0).toInt(), createdAt = r.time("createdAt") ?: 0,
    )
}

object TripTable : Table<TripWithLines>("trips") {
    override suspend fun all(dao: OffDao) = dao.allTrips()
    override suspend fun get(dao: OffDao, id: String) = dao.trip(id)
    override suspend fun put(dao: OffDao, rows: List<TripWithLines>) {
        dao.putTrips(rows.map { it.trip })
        rows.forEach { dao.dropTripLines(it.trip.id); dao.putTripLines(it.unordered) }
    }

    override suspend fun clean(dao: OffDao, id: String, at: Long) = dao.cleanTrip(id, at)
    override fun mark(row: TripWithLines, updatedAt: Long, deleted: Boolean, dirty: Boolean) =
        row.copy(trip = row.trip.copy(updatedAt = updatedAt, deleted = deleted, dirty = dirty))

    override fun write(row: TripWithLines) = mapOf(
        "listId" to row.trip.listId, "listName" to row.trip.listName, "store" to row.trip.store, "startedAt" to row.trip.startedAt,
        "finishedAt" to row.trip.finishedAt, "budget" to row.trip.budget, "total" to row.trip.total, "receipt" to row.trip.receipt,
        "items" to row.lines.map { l ->
            mapOf(
                "itemId" to l.itemId, "name" to l.name, "qty" to l.qty, "unit" to l.unit, "aisle" to l.aisle, "brand" to l.brand,
                "price" to l.price, "paid" to l.paid, "picked" to l.picked, "notFound" to l.notFound, "photo" to l.photo,
            )
        },
    )

    override fun read(id: String, r: Reader) = TripWithLines(
        Trip(
            id = id, listId = r.id("listId"), listName = r.text("listName", MAX_NAME) ?: "", store = r.text("store", MAX_NAME),
            startedAt = r.time("startedAt"), finishedAt = r.time("finishedAt") ?: throw BadRow("finishedAt"),
            budget = r.money("budget"), total = r.long("total", 0, MAX_PRICE * 10), receipt = r.photo("receipt"),
        ),
        r.rows("items", MAX_LINES).mapIndexed { n, l ->
            TripLine(
                id = lineId(id, n), tripId = id, itemId = l.id("itemId"), name = l.need("name", MAX_NAME),
                qty = l.decimal("qty", 1.0, 0.001, MAX_QTY), unit = l.unit("unit"), aisle = l.aisle("aisle"), brand = l.text("brand", MAX_NAME),
                price = l.money("price"), paid = l.money("paid"), picked = l.bool("picked"), notFound = l.bool("notFound"),
                photo = l.photo("photo"), position = n,
            )
        },
    )
}

object PantryTable : Table<PantryItem>("pantry") {
    override suspend fun all(dao: OffDao) = dao.allPantry()
    override suspend fun get(dao: OffDao, id: String) = dao.pantryItem(id)
    override suspend fun put(dao: OffDao, rows: List<PantryItem>) = dao.putPantry(rows)
    override suspend fun clean(dao: OffDao, id: String, at: Long) = dao.cleanPantry(id, at)
    override fun mark(row: PantryItem, updatedAt: Long, deleted: Boolean, dirty: Boolean) = row.copy(updatedAt = updatedAt, deleted = deleted, dirty = dirty)
    override fun write(row: PantryItem) = mapOf(
        "name" to row.name, "qty" to row.qty, "unit" to row.unit, "aisle" to row.aisle, "lowAt" to row.lowAt, "expires" to row.expires, "photo" to row.photo,
    )

    override fun read(id: String, r: Reader) = PantryItem(
        id = id, name = r.need("name", MAX_NAME), qty = r.decimal("qty", 1.0, 0.0, MAX_QTY), unit = r.unit("unit"), aisle = r.aisle("aisle"),
        lowAt = r.decimal("lowAt", 1.0, 0.0, MAX_QTY), expires = r.long("expires", 0, 60_000), photo = r.photo("photo"),
    )
}

object RecipeTable : Table<RecipeWithLines>("recipes") {
    override suspend fun all(dao: OffDao) = dao.allRecipes()
    override suspend fun get(dao: OffDao, id: String) = dao.recipe(id)
    override suspend fun put(dao: OffDao, rows: List<RecipeWithLines>) {
        dao.putRecipes(rows.map { it.recipe })
        rows.forEach { dao.dropRecipeLines(it.recipe.id); dao.putRecipeLines(it.unordered) }
    }

    override suspend fun clean(dao: OffDao, id: String, at: Long) = dao.cleanRecipe(id, at)
    override fun mark(row: RecipeWithLines, updatedAt: Long, deleted: Boolean, dirty: Boolean) =
        row.copy(recipe = row.recipe.copy(updatedAt = updatedAt, deleted = deleted, dirty = dirty))

    override fun write(row: RecipeWithLines) = mapOf(
        "name" to row.recipe.name, "servings" to row.recipe.servings, "method" to row.recipe.method,
        "items" to row.lines.map { l -> mapOf("name" to l.name, "qty" to l.qty, "unit" to l.unit, "aisle" to l.aisle) },
    )

    override fun read(id: String, r: Reader) = RecipeWithLines(
        Recipe(id = id, name = r.need("name", MAX_NAME), servings = (r.long("servings", 1, 99) ?: 4).toInt(), method = r.text("method", 4000)),
        r.rows("items", MAX_LINES).mapIndexed { n, l ->
            RecipeLine(
                id = lineId(id, n), recipeId = id, name = l.need("name", MAX_NAME),
                qty = l.decimal("qty", 1.0, 0.001, MAX_QTY), unit = l.unit("unit"), aisle = l.aisle("aisle"), position = n,
            )
        },
    )
}

object AisleTable : Table<Aisle>("aisles") {
    override suspend fun all(dao: OffDao) = dao.allAisles()
    override suspend fun get(dao: OffDao, id: String) = dao.aisle(id)
    override suspend fun put(dao: OffDao, rows: List<Aisle>) = dao.putAisles(rows)
    override suspend fun clean(dao: OffDao, id: String, at: Long) = dao.cleanAisle(id, at)
    override fun mark(row: Aisle, updatedAt: Long, deleted: Boolean, dirty: Boolean) = row.copy(updatedAt = updatedAt, deleted = deleted, dirty = dirty)
    override fun write(row: Aisle) = mapOf("name" to row.name, "icon" to row.icon, "position" to row.position)
    override fun read(id: String, r: Reader) = Aisle(
        id = id, name = r.need("name", 24), icon = r.text("icon", 12).takeIf { it in Aisles.icons } ?: Aisles.OTHER,
        position = r.decimal("position", 0.0, -1e15, 1e15),
    )
}

/** Lists come before the items in them. */
val tables: List<Table<*>> = listOf(AisleTable, ListTable, ItemTable, TripTable, PantryTable, RecipeTable)
