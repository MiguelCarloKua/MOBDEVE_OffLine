package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.lineTotal
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/** What a file turned out to be. [skipped] rows were not valid and were left out. */
sealed interface FileRead {
    data class Backup(val bundle: Bundle, val skipped: Int) : FileRead
    data class SharedList(val name: String, val items: List<Item>, val skipped: Int) : FileRead
    /** Not one of our files, damaged, or made by a newer version. */
    data object NotOurs : FileRead
    data object Newer : FileRead
    data object TooBig : FileRead
}

/** Reading and writing Off-Line's own files. Every value read is checked: a file can come from anyone. */
object Files {
    const val MAX_BYTES = 5 * 1024 * 1024
    private const val VERSION = 1
    private const val MAX_ROWS = 20_000
    private const val MAX_DEPTH = 8

    fun backup(b: Bundle): String = JSONObject().apply {
        put("app", "off-line"); put("kind", "backup"); put("version", VERSION)
        put("aisles", rows(AisleTable, b.aisles)); put("lists", rows(ListTable, b.lists)); put("items", rows(ItemTable, b.items))
        put("trips", rows(TripTable, b.trips)); put("pantry", rows(PantryTable, b.pantry)); put("recipes", rows(RecipeTable, b.recipes))
    }.toString(1)

    /** One list to give to somebody else. Prices paid, photos and ids stay out of it. */
    fun shared(name: String, items: List<Item>): String = JSONObject().apply {
        put("app", "off-line"); put("kind", "list"); put("version", VERSION); put("name", name)
        put("items", JSONArray(items.map { i ->
            json(ItemTable.write(i).filterKeys { it in setOf("name", "qty", "unit", "aisle", "note", "brand", "price") })
        }))
    }.toString(1)

    private fun <T : Synced> rows(t: Table<T>, rows: List<T>) = JSONArray(rows.map { json(t.write(it) + ("id" to it.id) - "photo" - "receipt") })

    private fun json(m: Map<*, *>): JSONObject = JSONObject().apply { m.forEach { (k, v) -> put(k as String, value(v)) } }
    private fun value(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> json(v - "photo")
        is List<*> -> JSONArray(v.map(::value))
        else -> v
    }

    fun read(text: String): FileRead {
        if (text.length > MAX_BYTES) return FileRead.TooBig
        if (tooDeep(text)) return FileRead.NotOurs
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return FileRead.NotOurs
        }
        if (root.optString("app") != "off-line") return FileRead.NotOurs
        val version = root.optInt("version", 0)
        if (version > VERSION) return FileRead.Newer
        if (version < 1) return FileRead.NotOurs
        return when (root.optString("kind")) {
            "backup" -> {
                var skipped = 0
                fun <T : Synced> all(t: Table<T>): List<T> {
                    val a = root.optJSONArray(t.name) ?: return emptyList()
                    if (a.length() > MAX_ROWS) throw JSONException("rows")
                    return (0 until a.length()).mapNotNull { n ->
                        val m = a.optJSONObject(n)?.let(::map)
                        val row = m?.let { t.readOrNull(it["id"] as? String ?: "", it - "photo" - "receipt") }
                        if (row == null) skipped++
                        row
                    }.distinctBy { it.id }
                }
                try {
                    FileRead.Backup(Bundle(all(AisleTable), all(ListTable), all(ItemTable), all(TripTable), all(PantryTable), all(RecipeTable)), skipped)
                } catch (e: JSONException) {
                    FileRead.TooBig
                }
            }
            "list" -> {
                val a = root.optJSONArray("items") ?: return FileRead.NotOurs
                if (a.length() > MAX_LINES * 2) return FileRead.TooBig
                val items = (0 until a.length()).mapNotNull { n ->
                    a.optJSONObject(n)?.let(::map)?.let { m ->
                        ItemTable.readOrNull(UUID.randomUUID().toString(), m - "photo" - "paid" - "state" - "position" + ("listId" to "new"))
                    }
                }
                val name = Reader(mapOf("name" to root.opt("name"))).let { r -> runCatching { r.text("name", 40) }.getOrNull() }
                if (name == null || items.isEmpty()) FileRead.NotOurs else FileRead.SharedList(name, items, a.length() - items.size)
            }
            else -> FileRead.NotOurs
        }
    }

    private fun map(o: JSONObject): Map<String, Any?> = o.keys().asSequence().associateWith { plain(o.get(it)) }
    private fun plain(v: Any?): Any? = when (v) {
        JSONObject.NULL -> null
        is JSONObject -> map(v)
        is JSONArray -> (0 until v.length()).map { plain(v.get(it)) }
        else -> v
    }

    /** Our files are three levels deep. Thousands of nested brackets are only there to crash the reader. */
    private fun tooDeep(text: String): Boolean {
        var depth = 0; var quoted = false; var i = 0
        while (i < text.length) {
            when (text[i]) {
                '\\' -> if (quoted) i++
                '"' -> quoted = !quoted
                '{', '[' -> if (!quoted && ++depth > MAX_DEPTH) return true
                '}', ']' -> if (!quoted) depth--
            }
            i++
        }
        return false
    }

    // ---- Spreadsheet ----

    /** Everything on the lists and in past trips, one row per item. */
    fun csv(b: Bundle, zone: ZoneId = ZoneId.systemDefault()): String {
        val aisles = b.aisles.associate { it.id to it.name }
        val lists = b.lists.associate { it.id to it.name }
        val day = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zone)
        val out = StringBuilder("\uFEFF")
        fun row(vararg cells: String?) { out.append(cells.joinToString(",") { cell(it.orEmpty()) }).append("\r\n") }
        row("Kind", "List", "Date", "Store", "Item", "Brand", "Quantity", "Unit", "Aisle", "Price", "Total", "Picked up", "Note")
        for (i in b.items) {
            val p = i.paid ?: i.price
            row(
                "List", lists[i.listId], null, null, i.name, i.brand, qtyText(i.qty), i.unit, aisles[i.aisle], moneyInput(p),
                moneyInput(p?.let { lineTotal(i.qty, i.measure, it) }), if (i.state == Item.PICKED) "yes" else "no", i.note,
            )
        }
        for (t in b.trips.sortedByDescending { it.trip.finishedAt }) for (l in t.lines) {
            val p = l.paid ?: l.price
            row(
                "Past trip", t.trip.listName, day.format(Instant.ofEpochMilli(t.trip.finishedAt)), t.trip.store, l.name, l.brand, qtyText(l.qty), l.unit,
                aisles[l.aisle], moneyInput(p), moneyInput(p?.let { lineTotal(l.qty, Measure.of(l.unit), it) }), if (l.picked) "yes" else "no", null,
            )
        }
        return out.toString()
    }

    /** Spreadsheets run a cell that starts with one of these as a formula, so it is marked as text. */
    private fun cell(v: String): String {
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return if (safe.any { it in ",\"\n\r" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
