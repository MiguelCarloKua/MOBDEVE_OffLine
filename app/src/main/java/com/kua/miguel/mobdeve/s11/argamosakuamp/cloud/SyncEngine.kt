package com.kua.miguel.mobdeve.s11.argamosakuamp.cloud

import androidx.room.withTransaction
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Meta
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PhotoFiles
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Profile
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Synced
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Table
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripTable
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.isPhotoName
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.tables

/** [refused] changes the server would not take. They stay on the phone. [photosLeft] photos still wait, for Wi-Fi or a retry. */
data class SyncResult(val refused: Int, val photosLeft: Int)

/**
 * Brings one phone and one account together. Always in this order: read what changed, copy the first version's data
 * once, add lists made before signing in, then send what is waiting. When two phones changed the same row, the later change wins.
 */
class SyncEngine(
    private val store: Store,
    private val cloud: Cloud,
    private val uid: String,
    private val files: PhotoFiles,
    private val firstListName: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = store.dao

    suspend fun run(sendPhotos: Boolean, addGuestLists: suspend () -> Unit = {}): SyncResult {
        for (t in tables) pull(t)
        pullProfile()
        copyOldData()
        addGuestLists()
        var refused = 0
        for (t in tables) refused += push(t)
        pushProfile()
        if (refused == 0) markOldDataCopied()
        val left = if (sendPhotos) sendPhotos() else dao.photos().count { !it.uploaded }
        dao.putMeta(Meta(LAST_SYNC, clock().toString()))
        return SyncResult(refused, left)
    }

    private suspend fun <T : Synced> pull(table: Table<T>) {
        val key = "read_${table.name}"
        val from = dao.meta(key)?.toLongOrNull() ?: 0
        // Read a little further back than last time, in case two phones wrote in the same moment.
        val docs = cloud.changed(uid, table.name, maxOf(0, from - OVERLAP))
        for (doc in docs) store.db.withTransaction {
            val at = (doc.data["updatedAt"] as? Number)?.toLong() ?: 0
            val mine = table.get(dao, doc.id)
            when {
                mine != null && mine.updatedAt >= at -> Unit
                doc.data["deleted"] == true -> if (mine != null) table.put(dao, listOf(table.mark(mine, at, deleted = true, dirty = false)))
                else -> {
                    val read = table.readOrNull(doc.id, doc.data)
                    if (read != null) table.put(dao, listOf(table.mark(read, at, deleted = false, dirty = false)))
                }
            }
        }
        docs.maxOfOrNull { it.syncedAt }?.let { dao.putMeta(Meta(key, maxOf(it, from).toString())) }
    }

    private suspend fun <T : Synced> push(table: Table<T>): Int {
        var refused = 0
        for (rows in table.all(dao).filter { it.dirty }.chunked(BATCH)) {
            val docs = rows.associate { it.id to written(table, it) }
            try {
                cloud.push(uid, table.name, docs)
                rows.forEach { table.clean(dao, it.id, it.updatedAt) }
            } catch (e: CloudProblem) {
                if (e.kind == CloudProblem.Kind.OFFLINE) throw e
                // One bad row must not hold back the others: send them one by one.
                for (row in rows) try {
                    cloud.push(uid, table.name, mapOf(row.id to docs.getValue(row.id)))
                    table.clean(dao, row.id, row.updatedAt)
                } catch (e: CloudProblem) {
                    if (e.kind == CloudProblem.Kind.OFFLINE) throw e
                    refused++
                }
            }
        }
        return refused
    }

    private fun <T : Synced> written(table: Table<T>, row: T): Map<String, Any?> =
        if (row.deleted) mapOf("deleted" to true, "updatedAt" to row.updatedAt)
        else table.write(row) + mapOf("deleted" to false, "updatedAt" to row.updatedAt)

    // ---- Profile ----

    private suspend fun pullProfile() {
        val doc = cloud.profile(uid) ?: return
        val mine = dao.profileNow()
        val at = (doc["updatedAt"] as? Number)?.toLong() ?: 0
        if (mine != null && (mine.dirty || mine.updatedAt >= at)) return
        fun text(key: String) = (doc[key] as? String)?.trim()?.take(80).orEmpty()
        dao.putProfile(
            Profile(
                name = text("name"), birthday = text("birthday"), contact = text("contact").ifEmpty { text("contactnumber") },
                photo = if ("photo" in doc) (doc["photo"] as? String)?.takeIf(::isPhotoName) else OldData.photoName(doc["profileURL"] as? String, uid),
                updatedAt = at,
            ),
        )
    }

    private suspend fun pushProfile() {
        val p = dao.profileNow()?.takeIf { it.dirty } ?: return
        cloud.saveProfile(uid, mapOf("name" to p.name, "birthday" to p.birthday, "contact" to p.contact, "photo" to p.photo, "updatedAt" to p.updatedAt))
        dao.cleanProfile(p.updatedAt)
    }

    // ---- Version 1 ----

    private suspend fun copyOldData() {
        if (dao.meta(OLD_DATA) != null) return
        if (cloud.profile(uid)?.get("migratedAt") != null) return dao.putMeta(Meta(OLD_DATA, DONE))
        val items = cloud.oldDocs(uid, "currentList")
        val trips = cloud.oldDocs(uid, "pastLists")
        val now = clock()
        store.db.withTransaction {
            dao.putItems(items.mapIndexedNotNull { n, d -> OldData.item(d, uid, n, now) }.filter { dao.item(it.id) == null })
            TripTable.put(dao, trips.mapNotNull { OldData.trip(it, uid, firstListName, now) }.filter { dao.trip(it.trip.id) == null })
            dao.putMeta(Meta(OLD_DATA, COPIED))
        }
    }

    /** Only once the copies are safely in the account. The originals are left where they are. */
    private suspend fun markOldDataCopied() {
        if (dao.meta(OLD_DATA) != COPIED) return
        cloud.saveProfile(uid, mapOf("migratedAt" to clock()))
        dao.putMeta(Meta(OLD_DATA, DONE))
    }

    // ---- Photos ----

    private suspend fun sendPhotos(): Int {
        val used = store.photosInUse()
        var left = 0
        for (p in dao.photos()) {
            val file = files.file(store.owner, p.name)
            if (p.name in used) {
                if (p.uploaded) continue
                if (!file.exists()) { dao.dropPhoto(p.name); continue }
                try {
                    cloud.uploadPhoto(uid, p.name, file)
                    dao.photoUploaded(p.name)
                } catch (e: CloudProblem) {
                    if (e.kind == CloudProblem.Kind.OFFLINE) throw e
                    left++
                }
            } else if (clock() - p.createdAt > KEEP_UNUSED) {
                // Nothing shows it any more, and it is long past undoing.
                try {
                    if (p.uploaded) cloud.deletePhoto(uid, p.name)
                    file.delete()
                    dao.dropPhoto(p.name)
                } catch (e: CloudProblem) {
                    if (e.kind == CloudProblem.Kind.OFFLINE) throw e
                }
            }
        }
        return left
    }

    companion object {
        const val LAST_SYNC = "last_sync"
        const val OLD_DATA = "old_data"
        private const val COPIED = "copied"
        private const val DONE = "done"
        private const val OVERLAP = 60_000L
        private const val BATCH = 200
        const val KEEP_UNUSED = 7 * 24 * 3600 * 1000L
    }
}
