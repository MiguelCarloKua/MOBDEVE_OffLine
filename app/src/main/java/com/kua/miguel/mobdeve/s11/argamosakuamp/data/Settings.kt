package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Currency
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class ThemeChoice { DEVICE, LIGHT, DARK }
enum class Ticked { STAY, SINK, HIDE }
enum class PhotoQuality(val pixels: Int, val jpeg: Int) { SMALL(800, 70), STANDARD(1280, 80), LARGE(2048, 90) }

/** Every choice on the Settings screens, with what a new install starts with. They stay on this phone. */
data class Settings(
    val theme: ThemeChoice = ThemeChoice.DEVICE,
    /** Multiplies the phone's own text size, never replaces it. */
    val textSize: Float = 1f,
    val haptics: Boolean = true,
    val keepScreenOn: Boolean = true,
    val largeRows: Boolean = false,
    val groupByAisle: Boolean = true,
    val ticked: Ticked = Ticked.STAY,
    val confirmFinish: Boolean = true,
    val currency: Currency = Currency.PHP,
    val metric: Boolean = true,
    val defaultUnit: String = "pc",
    val budget: Long? = null,
    val warnAt: Int = 80,
    val shoppingReminder: Boolean = false,
    /** 1 is Monday, 7 is Sunday. */
    val reminderDay: Int = 7,
    val reminderMinute: Int = 8 * 60,
    val expiryReminder: Boolean = false,
    val expiryDays: Int = 3,
    val wifiOnly: Boolean = true,
    val photoQuality: PhotoQuality = PhotoQuality.STANDARD,
    val rememberMe: Boolean = true,
    /** Using the app without an account. */
    val guest: Boolean = false,
    /** The list that opens first. */
    val currentList: String = ShopList.FIRST,
)

class SettingsStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(
        PreferenceDataStoreFactory.create(ReplaceFileCorruptionHandler { emptyPreferences() }) { context.preferencesDataStoreFile("settings") },
    )

    private val changing = Mutex()
    private val latest = MutableStateFlow<Preferences?>(null)

    /**
     * Follows what [change] saved, not the file. A DataStore whose first read meets a write can take the old
     * values for the new ones and never report the change, and then "Try it without an account" would do nothing.
     */
    val settings: Flow<Settings> = flow {
        if (latest.value == null) latest.compareAndSet(null, store.data.first())
        emitAll(latest.filterNotNull().map(::read))
    }

    suspend fun now(): Settings = settings.first()

    /** Finishes even if the screen that asked for it closes, so the file and [settings] always agree. */
    suspend fun change(edit: (Settings) -> Settings) = withContext(NonCancellable) {
        changing.withLock { latest.value = write(edit) }
    }

    private suspend fun write(edit: (Settings) -> Settings): Preferences =
        store.edit { p ->
            val s = edit(read(p))
            p[THEME] = s.theme.name; p[TEXT] = s.textSize; p[HAPTICS] = s.haptics
            p[SCREEN_ON] = s.keepScreenOn; p[LARGE] = s.largeRows; p[GROUP] = s.groupByAisle; p[TICKED] = s.ticked.name; p[CONFIRM] = s.confirmFinish
            p[CURRENCY] = s.currency.code; p[METRIC] = s.metric; p[UNIT] = s.defaultUnit
            if (s.budget == null) p.remove(BUDGET) else p[BUDGET] = s.budget
            p[WARN] = s.warnAt
            p[REMIND] = s.shoppingReminder; p[DAY] = s.reminderDay; p[MINUTE] = s.reminderMinute; p[EXPIRY] = s.expiryReminder; p[EXPIRY_DAYS] = s.expiryDays
            p[WIFI] = s.wifiOnly; p[QUALITY] = s.photoQuality.name
            p[REMEMBER] = s.rememberMe; p[GUEST] = s.guest; p[LIST] = s.currentList
        }

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            theme = pick(p[THEME], d.theme), textSize = (p[TEXT] ?: d.textSize).coerceIn(0.85f, 1.5f), haptics = p[HAPTICS] ?: d.haptics,
            keepScreenOn = p[SCREEN_ON] ?: d.keepScreenOn, largeRows = p[LARGE] ?: d.largeRows, groupByAisle = p[GROUP] ?: d.groupByAisle,
            ticked = pick(p[TICKED], d.ticked), confirmFinish = p[CONFIRM] ?: d.confirmFinish,
            currency = Currency.of(p[CURRENCY]), metric = p[METRIC] ?: d.metric, defaultUnit = p[UNIT] ?: d.defaultUnit,
            budget = p[BUDGET], warnAt = (p[WARN] ?: d.warnAt).coerceIn(50, 100),
            shoppingReminder = p[REMIND] ?: d.shoppingReminder, reminderDay = (p[DAY] ?: d.reminderDay).coerceIn(1, 7),
            reminderMinute = (p[MINUTE] ?: d.reminderMinute).coerceIn(0, 1439), expiryReminder = p[EXPIRY] ?: d.expiryReminder,
            expiryDays = (p[EXPIRY_DAYS] ?: d.expiryDays).coerceIn(0, 30),
            wifiOnly = p[WIFI] ?: d.wifiOnly, photoQuality = pick(p[QUALITY], d.photoQuality),
            rememberMe = p[REMEMBER] ?: d.rememberMe, guest = p[GUEST] ?: d.guest, currentList = p[LIST] ?: d.currentList,
        )
    }

    private inline fun <reified E : Enum<E>> pick(name: String?, default: E): E = enumValues<E>().firstOrNull { it.name == name } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme"); val TEXT = floatPreferencesKey("text_size"); val HAPTICS = booleanPreferencesKey("haptics")
        val SCREEN_ON = booleanPreferencesKey("screen_on"); val LARGE = booleanPreferencesKey("large_rows"); val GROUP = booleanPreferencesKey("group_by_aisle")
        val TICKED = stringPreferencesKey("ticked"); val CONFIRM = booleanPreferencesKey("confirm_finish")
        val CURRENCY = stringPreferencesKey("currency"); val METRIC = booleanPreferencesKey("metric"); val UNIT = stringPreferencesKey("default_unit")
        val BUDGET = longPreferencesKey("budget"); val WARN = intPreferencesKey("warn_at")
        val REMIND = booleanPreferencesKey("shopping_reminder"); val DAY = intPreferencesKey("reminder_day"); val MINUTE = intPreferencesKey("reminder_minute")
        val EXPIRY = booleanPreferencesKey("expiry_reminder"); val EXPIRY_DAYS = intPreferencesKey("expiry_days")
        val WIFI = booleanPreferencesKey("wifi_only"); val QUALITY = stringPreferencesKey("photo_quality")
        val REMEMBER = booleanPreferencesKey("remember_me"); val GUEST = booleanPreferencesKey("guest"); val LIST = stringPreferencesKey("current_list")
    }
}
