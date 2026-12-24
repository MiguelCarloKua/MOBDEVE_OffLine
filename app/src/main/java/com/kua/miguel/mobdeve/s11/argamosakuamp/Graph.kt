package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.content.Context
import androidx.annotation.AnyRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.Auth
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.Cloud
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.CloudProblem
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.FirebaseAccounts
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.FirebaseCloud
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.Network
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.PhoneNetwork
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.SyncEngine
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.OffDb
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PhotoFiles
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.SettingsStore
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.bundle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.merge
import com.kua.miguel.mobdeve.s11.argamosakuamp.notify.Background
import com.kua.miguel.mobdeve.s11.argamosakuamp.notify.WorkBackground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Who is using the app. */
sealed interface Session {
    data object Loading : Session
    data object SignedOut : Session
    data class Open(val store: Store, val user: User?) : Session
}

/** Text for the screen, chosen where the words are not known yet. */
class Words private constructor(@AnyRes val id: Int, val list: List<Any>, val count: Int?) {
    constructor(@StringRes id: Int, vararg args: Any) : this(id = id, list = args.toList(), count = null)

    companion object {
        fun many(@PluralsRes id: Int, args: List<Any>, count: Int) = Words(id = id, list = args, count = count)
    }
}

/** The short message at the bottom of the screen, with one thing you can do about it. */
data class Snack(val words: Words, @StringRes val action: Int? = null, val run: (suspend () -> Unit)? = null, val key: Long = System.nanoTime())

/** Where syncing stands, in one value for the screens. */
data class SyncStatus(
    val signedIn: Boolean = false,
    val online: Boolean = true,
    val running: Boolean = false,
    val waiting: Int = 0,
    val photosWaiting: Int = 0,
    val lastSync: Long? = null,
    val refused: Int = 0,
    val failed: Boolean = false,
) {
    val synced get() = signedIn && waiting == 0 && lastSync != null
}

private data class SyncRun(val running: Boolean = false, val refused: Int = 0, val failed: Boolean = false)

/** Everything the screens need, made once. Tests make one with stand-ins for Firebase and the clock. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class Graph(
    val context: Context,
    val settings: SettingsStore,
    val auth: Auth,
    private val cloud: Cloud,
    val network: Network,
    val background: Background,
    val photos: PhotoFiles = PhotoFiles(context),
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    val clock: () -> Long = System::currentTimeMillis,
    private val openDb: (String) -> OffDb = { OffDb.open(context, it) },
    private val hasDb: (String) -> Boolean = { context.getDatabasePath("offline_$it.db").exists() },
) {
    private val stores = HashMap<String, Store>()
    private val syncing = Mutex()
    @Volatile private var syncJob: Job? = null
    private val run = MutableStateFlow(SyncRun())
    private val _session = MutableStateFlow<Session>(Session.Loading)
    val session: StateFlow<Session> = _session
    val snack = MutableStateFlow<Snack?>(null)

    /** Set by the app shortcut or a notification, and taken by the list screen. */
    val openAdd = MutableStateFlow(false)

    fun say(words: Words, @StringRes action: Int? = null, run: (suspend () -> Unit)? = null) {
        snack.value = Snack(words, action, run)
    }

    /** Runs to the end even when the screen that asked for it closes. */
    fun launch(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)

    init {
        scope.launch {
            // Whoever is logged in owns the data on screen. Without an account it is the phone's own.
            combine(auth.user, settings.settings.map { it.guest }.distinctUntilChanged()) { user, guest -> user to guest }.collect { (user, guest) ->
                val old = _session.value
                val owner = user?.let { Store.ownerOf(it.uid) } ?: if (guest) Store.GUEST else null
                if (owner == null) _session.value = Session.SignedOut
                else if ((old as? Session.Open)?.store?.owner != owner || old.user != user) {
                    val store = storeOf(owner)
                    _session.value = Session.Open(store, user)
                    if (user != null) launch { sync() }
                }
            }
        }
        // Every change asks for a sync shortly after. So does getting signal back.
        scope.launch {
            session.flatMapLatest { s -> if (s is Session.Open && s.user != null) s.store.dao.newestWaiting() else emptyFlow() }
                .filter { it > 0 }.debounce(1500).collect { if (network.online.value) launch { sync() } else background.syncLater() }
        }
        scope.launch { network.online.collect { if (it) launch { sync() } } }
    }

    private suspend fun storeOf(owner: String): Store = withContext(io) {
        val store = synchronized(stores) { stores.getOrPut(owner) { Store(openDb(owner), owner, clock) } }
        store.prepare(context.getString(R.string.first_list), starterAisles.mapValues { context.getString(it.value) })
        store
    }

    /** "Remember me" was off: a fresh start of the app logs out, unless a shopping trip is still going. */
    suspend fun freshStart() {
        val open = session.first { it != Session.Loading } as? Session.Open ?: return
        if (open.user == null || settings.now().rememberMe) return
        if (open.store.lists.first().any { it.shoppingSince != null }) return
        logOut()
    }

    // ---- Syncing ----

    val syncStatus: Flow<SyncStatus> = session.flatMapLatest { s ->
        if (s !is Session.Open) return@flatMapLatest flowOf(SyncStatus())
        val dao = s.store.dao
        combine(network.online, run, dao.waiting(), dao.photosWaiting(), dao.metaFlow(SyncEngine.LAST_SYNC)) { online, run, waiting, photos, last ->
            SyncStatus(s.user != null, online, run.running, waiting, photos, last?.toLongOrNull(), run.refused, run.failed)
        }
    }.distinctUntilChanged()

    /** True when everything that could be sent was sent. */
    suspend fun sync(): Boolean = syncing.withLock {
        val open = session.value as? Session.Open ?: return true
        val user = open.user ?: return true
        if (!network.online.value) return false
        val job = scope.async { syncOnce(open.store, user) }
        syncJob = job
        try {
            job.await()
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // it was this caller that stopped
            run.value = SyncRun()
            false
        }
    }

    private suspend fun syncOnce(store: Store, user: User): Boolean {
        run.value = SyncRun(running = true)
        try {
            val s = settings.now()
            val sendPhotos = !s.wifiOnly || network.unmetered.value
            val result = withContext(io) {
                SyncEngine(store, cloud, user.uid, photos, context.getString(R.string.first_list), clock).run(sendPhotos) { addGuestLists(store) }
            }
            run.value = SyncRun(refused = result.refused)
            if (result.photosLeft > 0) background.syncLater(wifi = s.wifiOnly)
            return result.refused == 0
        } catch (e: CloudProblem) {
            run.value = SyncRun(failed = e.kind != CloudProblem.Kind.OFFLINE)
            background.syncLater()
            return false
        }
    }

    /** Lists made before logging in join the account, once, and only after the account's own data has been read. */
    private suspend fun addGuestLists(account: Store) {
        if (!stores.containsKey(Store.GUEST) && !hasDb(Store.GUEST)) return
        val guest = storeOf(Store.GUEST)
        val mine = guest.bundle()
        if (mine.isEmpty) return
        val merged = account.merge(mine, clock())
        photos.move(Store.GUEST, account.owner)
        guest.db.clearAllTables()
        if (merged.items > 0) say(Words.many(R.plurals.joined_account, listOf(merged.items), merged.items))
    }

    /** The photo on this phone, fetched from the account the first time it is needed. */
    suspend fun photo(name: String): java.io.File? = withContext(io) {
        val open = session.value as? Session.Open ?: return@withContext null
        val file = photos.file(open.store.owner, name)
        if (file.exists()) return@withContext file
        val user = open.user ?: return@withContext null
        if (!network.online.value) return@withContext null
        val part = java.io.File(file.path + ".part")
        try {
            cloud.downloadPhoto(user.uid, name, part)
            file.takeIf { part.renameTo(it) }
        } catch (e: CloudProblem) {
            part.delete()
            null
        }
    }

    // ---- Accounts ----

    suspend fun logIn(email: String, password: String, remember: Boolean) {
        auth.signIn(email.trim(), password)
        settings.change { it.copy(rememberMe = remember, guest = false) }
    }

    suspend fun signUp(email: String, password: String) {
        auth.signUp(email.trim(), password)
        settings.change { it.copy(rememberMe = true, guest = false) }
        val user = auth.user.value ?: return
        launch {
            // The same fields version 1 wrote, so an older copy of the app still finds a profile.
            try {
                cloud.saveProfile(user.uid, mapOf("email" to user.email, "createdAt" to java.time.LocalDateTime.now().withNano(0).toString().replace('T', ' ')))
            } catch (e: CloudProblem) {
                // Not needed by this version.
            }
        }
    }

    suspend fun useWithoutAccount() = settings.change { it.copy(guest = true) }

    /** Changes still waiting stay on the phone, out of reach, until the same person logs in again. */
    suspend fun logOut() {
        val open = session.value as? Session.Open
        if (open?.user == null) return settings.change { it.copy(guest = false) }
        settings.change { it.copy(guest = false, currentList = ShopList.FIRST) }
        auth.signOut()
        session.first { it !is Session.Open || it.user == null }
        syncJob?.cancelAndJoin()
        syncing.withLock {
            val waiting = open.store.dao.waiting().first() + open.store.dao.photosWaiting().first()
            if (waiting == 0) wipe(open.store)
        }
    }

    /** Asks for the password first, so a borrowed phone is not enough. */
    suspend fun deleteAccount(password: String) {
        val open = session.value as? Session.Open ?: return
        val user = open.user ?: return
        auth.confirmPassword(password)
        syncJob?.cancelAndJoin()
        syncing.withLock {
            withContext(io) { cloud.deleteEverything(user.uid) }
            auth.deleteAccount()
            settings.change { it.copy(guest = false, currentList = ShopList.FIRST) }
            session.first { it !is Session.Open || it.user == null }
            wipe(open.store)
        }
    }

    /** Without an account: everything on this phone goes, and the app starts again. */
    suspend fun deleteGuestData() {
        val open = session.value as? Session.Open ?: return
        if (open.user != null) return
        settings.change { it.copy(guest = false, currentList = ShopList.FIRST) }
        session.first { it !is Session.Open }
        wipe(open.store)
    }

    private suspend fun wipe(store: Store) = withContext(io) {
        store.db.clearAllTables()
        photos.deleteAll(store.owner)
    }

    companion object {
        val starterAisles = mapOf(
            "fruit" to R.string.aisle_fruit, "bakery" to R.string.aisle_bakery, "dairy" to R.string.aisle_dairy,
            "meat" to R.string.aisle_meat, "pantry" to R.string.aisle_pantry, "home" to R.string.aisle_home,
        )

        fun real(context: Context): Graph = Graph(
            context, SettingsStore(context), FirebaseAccounts(FirebaseAuth.getInstance()),
            FirebaseCloud(FirebaseFirestore.getInstance(), FirebaseStorage.getInstance()), PhoneNetwork(context), WorkBackground(context),
        )
    }
}
