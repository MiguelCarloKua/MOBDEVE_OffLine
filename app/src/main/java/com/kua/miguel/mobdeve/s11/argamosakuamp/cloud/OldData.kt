package com.kua.miguel.mobdeve.s11.argamosakuamp.cloud

import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Trip
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.isId
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.isPhotoName
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.lineId
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.MAX_LINES
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_QTY
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.guessAisle
import java.net.URLDecoder
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reads what version 1 saved: `currentList/{id}` {itemName, quantity, imageUri} and `pastLists/{id}` {date, time, items[]}.
 * New ids are made from the old ones, so copying twice, or on two phones, gives the same rows and not doubles.
 */
object OldData {
    private fun newId(old: String) = "old-$old".take(64).takeIf(::isId)

    /** Old photos were saved as web links. The file sits in the same folder this version uses, so only its name is kept. */
    fun photoName(link: String?, uid: String): String? {
        if (link.isNullOrBlank()) return null
        val path = if ("/o/" in link) link.substringAfter("/o/").substringBefore('?') else link.substringAfter("images%2F", "")
            .let { if (it.isEmpty()) link.substringAfter("/images/", "").let { p -> if (p.isEmpty()) "" else "images/$p" } else "images%2F$it" }
        val plain = try { URLDecoder.decode(path, "UTF-8") } catch (e: IllegalArgumentException) { return null }
        val folder = "images/$uid/"
        return plain.takeIf { it.startsWith(folder) }?.removePrefix(folder)?.takeIf(::isPhotoName)
    }

    fun item(doc: CloudDoc, uid: String, position: Int, now: Long): Item? {
        val name = (doc.data["itemName"] as? String)?.trim()?.take(MAX_NAME)?.ifEmpty { null } ?: return null
        return Item(
            id = newId(doc.id) ?: return null, listId = ShopList.FIRST, name = name, qty = qty(doc.data["quantity"]), aisle = guessAisle(name),
            photo = photoName(doc.data["imageUri"] as? String, uid), position = position.toDouble(), createdAt = now, updatedAt = now, dirty = true,
        )
    }

    fun trip(doc: CloudDoc, uid: String, listName: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): TripWithLines? {
        val id = newId(doc.id) ?: return null
        val date = (doc.data["date"] as? String)?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
        val time = (doc.data["time"] as? String)?.let { runCatching { LocalTime.parse(it.trim()) }.getOrNull() } ?: LocalTime.NOON
        val at = date?.atTime(time)?.atZone(zone)?.toInstant()?.toEpochMilli() ?: now
        val lines = (doc.data["items"] as? List<*>).orEmpty().take(MAX_LINES).mapNotNull { row ->
            val m = row as? Map<*, *> ?: return@mapNotNull null
            val name = (m["itemName"] as? String)?.trim()?.take(MAX_NAME)?.ifEmpty { null } ?: return@mapNotNull null
            Triple(name, qty(m["quantity"]), photoName(m["imageUri"] as? String, uid))
        }.mapIndexed { n, (name, qty, photo) ->
            TripLine(lineId(id, n), id, name = name, qty = qty, aisle = guessAisle(name), picked = true, photo = photo, position = n)
        }
        return TripWithLines(Trip(id, listName = listName, finishedAt = at, updatedAt = now, dirty = true), lines)
    }

    private fun qty(v: Any?) = ((v as? Number)?.toDouble() ?: 1.0).let { if (it.isNaN()) 1.0 else it.coerceIn(1.0, MAX_QTY) }
}
