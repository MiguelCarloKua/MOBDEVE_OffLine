package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.Auth
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.AuthProblem
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.Cloud
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.CloudDoc
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.CloudProblem
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.Network
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.OffDb
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Settings
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.SettingsStore
import com.kua.miguel.mobdeve.s11.argamosakuamp.notify.Background
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** The account, held in memory. It keeps server time apart from the phones' clocks, as the real one does. */
class FakeCloud : Cloud {
    val docs = HashMap<String, LinkedHashMap<String, CloudDoc>>()
    val profiles = HashMap<String, Map<String, Any?>>()
    val photos = HashMap<String, ByteArray>()
    var online = true
    var pushes = 0
    /** Rows the server says no to. */
    var refuse: (Map<String, Any?>) -> Boolean = { false }
    /** Loses the connection when this many pushes have gone through. */
    var dropAfter = Int.MAX_VALUE
    private var time = 1_000_000L

    private fun table(uid: String, name: String) = docs.getOrPut("$uid/$name") { LinkedHashMap() }
    fun rows(uid: String, name: String): Map<String, Map<String, Any?>> = table(uid, name).mapValues { it.value.data }
    fun live(uid: String, name: String) = rows(uid, name).filter { it.value["deleted"] != true }
    fun old(uid: String, collection: String, id: String, vararg fields: Pair<String, Any?>) { table(uid, collection)[id] = CloudDoc(id, mapOf(*fields), 0) }
    private fun check() { if (!online) throw CloudProblem(CloudProblem.Kind.OFFLINE) }

    override suspend fun changed(uid: String, table: String, after: Long): List<CloudDoc> {
        check()
        return synchronized(this) { table(uid, table).values.filter { it.syncedAt > after }.sortedBy { it.syncedAt } }
    }

    override suspend fun push(uid: String, table: String, docs: Map<String, Map<String, Any?>>) = synchronized(this) {
        check()
        if (pushes >= dropAfter) throw CloudProblem(CloudProblem.Kind.OFFLINE)
        if (docs.values.any(refuse)) throw CloudProblem(CloudProblem.Kind.DENIED)
        pushes++; time += 1000
        for ((id, d) in docs) { table(uid, table).remove(id); table(uid, table)[id] = CloudDoc(id, d, time) }
    }

    override suspend fun profile(uid: String): Map<String, Any?>? { check(); return profiles[uid] }
    override suspend fun saveProfile(uid: String, fields: Map<String, Any?>) { check(); profiles[uid] = profiles[uid].orEmpty() + fields }
    override suspend fun oldDocs(uid: String, collection: String): List<CloudDoc> { check(); return table(uid, collection).values.toList() }
    override suspend fun uploadPhoto(uid: String, name: String, file: File) { check(); photos["$uid/$name"] = file.readBytes() }
    override suspend fun downloadPhoto(uid: String, name: String, to: File) { check(); to.writeBytes(photos["$uid/$name"] ?: throw CloudProblem(CloudProblem.Kind.FAILED)) }
    override suspend fun deletePhoto(uid: String, name: String) { check(); photos.remove("$uid/$name") }
    override suspend fun deleteEverything(uid: String) {
        check()
        docs.keys.filter { it.startsWith("$uid/") }.forEach(docs::remove); profiles.remove(uid); photos.keys.filter { it.startsWith("$uid/") }.forEach(photos::remove)
    }
}

class FakeAuth(start: User? = null) : Auth {
    override val user = MutableStateFlow(start)
    val accounts = mutableMapOf("ana@example.com" to "correct horse")
    val resets = ArrayList<String>()
    private fun uid(email: String) = "uid" + email.substringBefore('@')

    override suspend fun signIn(email: String, password: String) {
        if (accounts[email] != password) throw AuthProblem(AuthProblem.Kind.NO_MATCH)
        user.value = User(uid(email), email)
    }

    override suspend fun signUp(email: String, password: String) {
        if (email in accounts) throw AuthProblem(AuthProblem.Kind.CANNOT_CREATE)
        accounts[email] = password; user.value = User(uid(email), email)
    }

    override suspend fun sendReset(email: String) { resets += email }
    override suspend fun confirmPassword(password: String) { if (accounts[user.value?.email] != password) throw AuthProblem(AuthProblem.Kind.NO_MATCH) }
    override suspend fun changeEmail(email: String) { resets += email }
    override suspend fun changePassword(password: String) { accounts[user.value!!.email] = password }
    override suspend fun deleteAccount() { accounts.remove(user.value!!.email); user.value = null }
    override fun signOut() { user.value = null }
}

class FakeNetwork(on: Boolean = true, wifi: Boolean = true) : Network {
    override val online = MutableStateFlow(on)
    override val unmetered = MutableStateFlow(wifi)
}

class FakeBackground : Background {
    var later = 0
    var planned: Settings? = null
    override fun syncLater(wifi: Boolean) { later++ }
    override fun setReminders(settings: Settings) { planned = settings }
}

val context: Context get() = ApplicationProvider.getApplicationContext()

fun memoryDb(): OffDb = Room.inMemoryDatabaseBuilder(context, OffDb::class.java).allowMainThreadQueries().build()

/** A phone: its own databases and settings, sharing an account with other phones through [cloud]. */
class Phone(val cloud: FakeCloud = FakeCloud(), val auth: FakeAuth = FakeAuth(), val network: FakeNetwork = FakeNetwork(), now: Long = System.currentTimeMillis()) {
    val time = AtomicLong(now)
    val background = FakeBackground()
    private val dbs = HashMap<String, OffDb>()
    val settings = SettingsStore(PreferenceDataStoreFactory.create { File.createTempFile("settings", ".preferences_pb").apply { delete() } })
    val graph = Graph(
        context, settings, auth, cloud, network, background, clock = { time.incrementAndGet() },
        openDb = { o -> synchronized(dbs) { dbs.getOrPut(o, ::memoryDb) } }, hasDb = { o -> synchronized(dbs) { o in dbs } },
    )

    suspend fun open(): Session.Open = kotlinx.coroutines.withTimeout(20_000) {
        var s = graph.session.value
        while (s !is Session.Open) { kotlinx.coroutines.delay(10); s = graph.session.value }
        s
    }
}
