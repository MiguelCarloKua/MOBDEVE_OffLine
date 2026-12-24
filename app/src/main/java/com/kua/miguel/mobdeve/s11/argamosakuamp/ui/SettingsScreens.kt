package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.BuildConfig
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.SyncStatus
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.FileRead
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Files
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PhotoQuality
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Settings
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ThemeChoice
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Ticked
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.bundle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.merge
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Aisles
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Currency
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseMoney
import com.kua.miguel.mobdeve.s11.argamosakuamp.notify.Notices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

class SettingsVm(val graph: Graph, val store: Store, val user: User?) : ViewModel() {
    val aisles = store.aisles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val job = Job1()
    fun change(edit: (Settings) -> Settings) = graph.launch { graph.settings.change(edit) }
    fun remind(edit: (Settings) -> Settings) = graph.launch { graph.settings.change(edit); graph.background.setReminders(graph.settings.now()) }

    fun syncNow() = viewModelScope.launch {
        if (!graph.network.online.value) return@launch graph.say(Words(R.string.error_offline))
        val s = graph.sync()
        graph.say(Words(if (s) R.string.all_synced else R.string.sync_failed))
    }

    fun logOut() = graph.launch { graph.logOut() }
    fun changeEmail(password: String, email: String, then: () -> Unit) = run1(job, then) {
        graph.auth.confirmPassword(password)
        graph.auth.changeEmail(email.trim())
        graph.say(Words(R.string.email_link_sent, email.trim()))
    }

    fun changePassword(old: String, new: String, then: () -> Unit) = run1(job, then) {
        graph.auth.confirmPassword(old)
        graph.auth.changePassword(new)
        graph.say(Words(R.string.password_changed))
    }

    fun deleteAccount(password: String) = run1(job) { graph.deleteAccount(password); graph.say(Words(R.string.account_deleted)) }
    fun deleteGuest() = graph.launch { graph.deleteGuestData() }
    fun clearHistory() = graph.launch { store.clearHistory(); graph.say(Words(R.string.history_cleared)) }

    fun import(b: FileRead.Backup) = graph.launch {
        val m = store.merge(b.bundle, graph.clock())
        graph.say(Words(R.string.import_done, m.lists, m.items, m.trips))
    }

    fun saveAisle(old: Aisle?, name: String, icon: String) = graph.launch { store.saveAisle(old?.id, name, icon) }
    fun deleteAisle(a: Aisle) = graph.launch {
        store.deleteAisle(a.id)
        graph.say(Words(R.string.aisle_deleted, a.name), R.string.undo) { store.restoreAisle(a.id) }
    }

    fun orderAisles(ids: List<String>) = graph.launch { store.reorderAisles(ids) }
}

@Composable
private fun Page(title: String, back: () -> Unit, overlay: (@Composable BoxScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Screen(header = { BackBar(title, back) }, overlay = overlay) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp), content = content)
    }

@Composable
private fun Head(text: String) = Text(text, style = Type.label, color = LocalPalette.current.muted, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp).semantics { heading() })

private fun themeName(t: ThemeChoice) = when (t) {
    ThemeChoice.DEVICE -> R.string.theme_device
    ThemeChoice.LIGHT -> R.string.theme_light
    ThemeChoice.DARK -> R.string.theme_dark
}

private fun dayName(n: Int) = DayOfWeek.of(n).getDisplayName(TextStyle.FULL, Locale.getDefault())

@Composable
fun SettingsScreen(vm: SettingsVm, back: () -> Unit, go: (String) -> Unit) {
    val s = LocalSettings.current
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    Page(stringResource(R.string.settings), back) {
        @Composable fun row(icon: Int, title: Int, value: String?, page: String) = OpenRow(stringResource(title), { go("settings/$page") }, icon = icon, value = value)
        row(R.drawable.ic_profile, R.string.account, vm.user?.email ?: stringResource(R.string.no_account), "account")
        row(R.drawable.ic_palette, R.string.appearance, stringResource(themeName(s.theme)), "appearance")
        row(R.drawable.ic_basket, R.string.shopping, stringResource(if (s.keepScreenOn) R.string.screen_stays_on else R.string.screen_may_sleep), "shopping")
        row(R.drawable.ic_store, R.string.aisles, stringResource(R.string.aisles_help), "aisles")
        row(R.drawable.ic_ruler, R.string.units_money, stringResource(R.string.trip_when, stringResource(if (s.metric) R.string.metric else R.string.imperial), s.currency.code), "units")
        row(R.drawable.ic_wallet, R.string.budget, s.budget?.let { stringResource(R.string.per_list, money(it)) } ?: stringResource(R.string.budget_none), "budget")
        row(
            R.drawable.ic_bell, R.string.reminders,
            if (s.shoppingReminder) stringResource(R.string.trip_when, dayName(s.reminderDay), clock(s.reminderMinute)) else stringResource(if (s.expiryReminder) R.string.expiry_only else R.string.turned_off), "reminders",
        )
        row(R.drawable.ic_gallery, R.string.photos, stringResource(if (s.wifiOnly) R.string.wifi_only_short else R.string.any_network), "photos")
        row(R.drawable.ic_cloud_done, R.string.sync, stringResource(if (!sync.signedIn) R.string.saved_phone else if (sync.synced) R.string.all_synced else R.string.saved_will_sync), "sync")
        row(R.drawable.ic_document, R.string.your_data, stringResource(R.string.your_data_help), "data")
        row(R.drawable.ic_info, R.string.about, stringResource(R.string.version, BuildConfig.VERSION_NAME), "about")
    }
}

@Composable
fun SettingsPage(vm: SettingsVm, page: String, back: () -> Unit, go: (String) -> Unit) = when (page) {
    "account" -> AccountPage(vm, back, go)
    "appearance" -> AppearancePage(vm, back)
    "shopping" -> ShoppingPage(vm, back)
    "aisles" -> AislesPage(vm, back)
    "units" -> UnitsPage(vm, back)
    "budget" -> BudgetPage(vm, back)
    "reminders" -> RemindersPage(vm, back)
    "photos" -> PhotosPage(vm, back)
    "sync" -> SyncPage(vm, back, go)
    "data" -> DataPage(vm, back)
    "privacy" -> PrivacyPage(back)
    "licences" -> LicencesPage(back)
    else -> AboutPage(back, go)
}

// ---- Account ----

private enum class Ask1 { NONE, EMAIL, PASSWORD, DELETE, LOG_OUT }

@Composable
private fun AccountPage(vm: SettingsVm, back: () -> Unit, go: (String) -> Unit) {
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    val p = LocalPalette.current
    var ask by rememberSaveable { mutableStateOf(Ask1.NONE) }
    val close = { ask = Ask1.NONE; vm.job.error = null }
    Page(stringResource(R.string.account), back, overlay = when (ask) {
        Ask1.NONE -> null
        Ask1.LOG_OUT -> { { LogOutAsk(sync, { close(); vm.logOut() }, close) } }
        Ask1.EMAIL -> { {
            var password by remember { mutableStateOf("") }
            var email by rememberSaveable { mutableStateOf("") }
            Sheet(stringResource(R.string.change_email), close, footer = {
                Btn(stringResource(R.string.send_link), { vm.changeEmail(password, email, close) }, enabled = looksLikeEmail(email) && password.isNotEmpty(), busy = vm.job.busy)
            }) {
                Text(stringResource(R.string.change_email_text), style = Type.lead, color = p.muted)
                Field(stringResource(R.string.new_email), email, { email = it }, keyboard = KeyboardType.Email, hint = stringResource(R.string.email_hint))
                Field(stringResource(R.string.your_password), password, { password = it }, secret = true, ime = ImeAction.Done, error = vm.job.error?.let { stringResource(wrongPassword(it)) })
            }
        } }
        Ask1.PASSWORD -> { {
            var old by remember { mutableStateOf("") }
            var new by remember { mutableStateOf("") }
            Sheet(stringResource(R.string.change_password), close, footer = {
                Btn(stringResource(R.string.change_password), { vm.changePassword(old, new, close) }, enabled = old.isNotEmpty() && new.length >= MIN_PASSWORD, busy = vm.job.busy)
            }) {
                Field(stringResource(R.string.current_password), old, { old = it }, secret = true, error = vm.job.error?.let { stringResource(wrongPassword(it)) })
                Field(stringResource(R.string.new_password), new, { new = it }, secret = true, ime = ImeAction.Done, help = stringResource(if (new.length >= MIN_PASSWORD) R.string.password_ok else R.string.password_rule, MIN_PASSWORD))
            }
        } }
        Ask1.DELETE -> { {
            var password by remember { mutableStateOf("") }
            Sheet(stringResource(R.string.delete_account), close, footer = {
                Btn(stringResource(R.string.delete_account_yes), { vm.deleteAccount(password) }, look = Look.RED, enabled = password.isNotEmpty(), busy = vm.job.busy, icon = R.drawable.ic_trash)
                Btn(stringResource(R.string.cancel), close, look = Look.SOFT)
            }) {
                Text(stringResource(R.string.delete_account_text), style = Type.lead, color = p.muted)
                Field(stringResource(R.string.your_password), password, { password = it }, secret = true, ime = ImeAction.Done, error = vm.job.error?.let { stringResource(wrongPassword(it)) })
            }
        } }
    }) {
        if (vm.user == null) {
            Text(stringResource(R.string.guest_text), style = Type.lead, color = p.muted, modifier = Modifier.padding(vertical = 12.dp))
            Btn(stringResource(R.string.sign_up), { go("login?signup=true") })
            Btn(stringResource(R.string.log_in), { go("login") }, Modifier.padding(top = 10.dp), Look.SOFT)
        } else {
            OpenRow(stringResource(R.string.profile_details), { go("profile") }, icon = R.drawable.ic_profile, value = stringResource(R.string.profile_details_help))
            OpenRow(stringResource(R.string.change_email), { ask = Ask1.EMAIL }, icon = R.drawable.ic_mail, value = vm.user.email)
            OpenRow(stringResource(R.string.change_password), { ask = Ask1.PASSWORD }, icon = R.drawable.ic_lock)
            OpenRow(stringResource(R.string.log_out), { ask = Ask1.LOG_OUT }, icon = R.drawable.ic_back, chevron = false)
            OpenRow(stringResource(R.string.delete_account), { ask = Ask1.DELETE }, icon = R.drawable.ic_trash, red = true, value = stringResource(R.string.delete_account_help))
        }
    }
}

/** On these forms the only thing that can fail to match is the password. */
private fun wrongPassword(error: Int) = if (error == R.string.error_no_match) R.string.wrong_password else error

// ---- Looks and shopping ----

@Composable
private fun AppearancePage(vm: SettingsVm, back: () -> Unit) {
    val s = LocalSettings.current
    val p = LocalPalette.current
    Page(stringResource(R.string.appearance), back) {
        Head(stringResource(R.string.theme))
        for (t in ThemeChoice.entries) ChoiceRow(stringResource(themeName(t)), s.theme == t, { vm.change { it.copy(theme = t) } }, if (t == ThemeChoice.DEVICE) stringResource(R.string.theme_device_help) else null)
        Head(stringResource(R.string.text_size))
        for ((size, name) in listOf(.9f to R.string.text_small, 1f to R.string.text_normal, 1.15f to R.string.text_large, 1.3f to R.string.text_larger))
            ChoiceRow(stringResource(name), s.textSize == size, { vm.change { it.copy(textSize = size) } })
        Text(stringResource(R.string.text_help), style = Type.small, color = p.muted, modifier = Modifier.padding(vertical = 6.dp))
        SwitchRow(stringResource(R.string.haptics), s.haptics, { on -> vm.change { it.copy(haptics = on) } }, help = stringResource(R.string.haptics_help))
    }
}

@Composable
private fun ShoppingPage(vm: SettingsVm, back: () -> Unit) {
    val s = LocalSettings.current
    Page(stringResource(R.string.shopping), back) {
        SwitchRow(stringResource(R.string.keep_screen), s.keepScreenOn, { on -> vm.change { it.copy(keepScreenOn = on) } }, help = stringResource(R.string.keep_screen_help))
        SwitchRow(stringResource(R.string.large_rows), s.largeRows, { on -> vm.change { it.copy(largeRows = on) } }, help = stringResource(R.string.large_rows_help))
        SwitchRow(stringResource(R.string.group_aisles), s.groupByAisle, { on -> vm.change { it.copy(groupByAisle = on) } }, help = stringResource(R.string.group_aisles_help))
        SwitchRow(stringResource(R.string.ask_finish), s.confirmFinish, { on -> vm.change { it.copy(confirmFinish = on) } }, help = stringResource(R.string.ask_finish_help))
        Head(stringResource(R.string.ticked_items))
        for ((t, name) in listOf(Ticked.STAY to R.string.ticked_stay, Ticked.SINK to R.string.ticked_sink, Ticked.HIDE to R.string.ticked_hide))
            ChoiceRow(stringResource(name), s.ticked == t, { vm.change { it.copy(ticked = t) } })
    }
}

@Composable
private fun AislesPage(vm: SettingsVm, back: () -> Unit) {
    val aisles by vm.aisles.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val moves = rememberCoroutineScope()
    val drag = remember { DragState(listState, moves) }
    var order by remember(aisles) { mutableStateOf(aisles) }
    val edited = aisles.firstOrNull { it.id == editing }
    Screen(
        header = { BackBar(stringResource(R.string.aisles), back) },
        bottom = { BottomBar { Btn(stringResource(R.string.add_aisle), { editing = "+" }, icon = R.drawable.ic_plus) } },
        overlay = if (editing == "+" || edited != null) { {
            var name by rememberSaveable { mutableStateOf(edited?.name.orEmpty()) }
            var icon by rememberSaveable { mutableStateOf(edited?.icon ?: Aisles.OTHER) }
            Sheet(stringResource(if (edited == null) R.string.add_aisle else R.string.edit_aisle), { editing = null }, footer = {
                Btn(stringResource(if (edited == null) R.string.add_aisle else R.string.save_changes), { vm.saveAisle(edited, name, icon); editing = null }, enabled = name.isNotBlank())
                if (edited != null) Btn(stringResource(R.string.delete_aisle), { vm.deleteAisle(edited); editing = null }, look = Look.RED, icon = R.drawable.ic_trash)
            }) {
                Field(stringResource(R.string.name), name, { name = it }, max = 24, counter = true, hint = stringResource(R.string.aisle_hint))
                IconPick(icon) { icon = it }
                if (edited != null) Text(stringResource(R.string.delete_aisle_help), style = Type.small, color = p.muted)
            }
        } } else null,
    ) {
        LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(bottom = 20.dp)) {
            item { Text(stringResource(R.string.aisles_order), style = Type.lead, color = p.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            items(order, key = { it.id }, contentType = { DragState.ROW }) { a ->
                val moving = drag.key == a.id
                val up = stringResource(R.string.move_up); val down = stringResource(R.string.move_down)
                fun move(by: Int): Boolean {
                    val ids = order.map { it.id }.toMutableList(); val n = ids.indexOf(a.id)
                    if (n + by !in ids.indices) return false
                    ids.add(n + by, ids.removeAt(n)); vm.orderAisles(ids); return true
                }
                Row(Modifier.fillMaxWidth().zIndex(if (moving) 1f else 0f).graphicsLayer { translationY = if (moving) drag.shift else 0f }, verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 72.dp).clickable(onClickLabel = stringResource(R.string.edit)) { editing = a.id }
                            .semantics { customActions = listOf(CustomAccessibilityAction(up) { move(-1) }, CustomAccessibilityAction(down) { move(1) }) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Tile("", a.icon, null, Modifier.size(72.dp))
                        Text(a.name, style = Type.item, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                    }
                    DragHandle(drag, a.id, a.name, { x, y -> order = order.swapped(x, y) { it.id } }, { vm.orderAisles(order.map { it.id }) })
                }
            }
        }
    }
}

@Composable
private fun UnitsPage(vm: SettingsVm, back: () -> Unit) {
    val s = LocalSettings.current
    val p = LocalPalette.current
    Page(stringResource(R.string.units_money), back) {
        Head(stringResource(R.string.units))
        ChoiceRow(stringResource(R.string.metric), s.metric, { vm.change { it.copy(metric = true) } }, stringResource(R.string.metric_help))
        ChoiceRow(stringResource(R.string.imperial), !s.metric, { vm.change { it.copy(metric = false) } }, stringResource(R.string.imperial_help))
        Column(Modifier.padding(top = 12.dp)) {
            Chips(stringResource(R.string.usual_unit)) {
                for (m in Measure.offered(s.metric, Measure.of(s.defaultUnit))) Chip(stringResource(unitName(m)), { vm.change { it.copy(defaultUnit = m.code) } }, on = s.defaultUnit == m.code)
            }
        }
        Column(Modifier.padding(top = 24.dp)) {
            Chips(stringResource(R.string.currency)) {
                for (c in Currency.entries) Chip("${c.symbol} ${c.code}", { vm.change { it.copy(currency = c) } }, on = s.currency == c)
            }
        }
        Text(stringResource(R.string.currency_help), style = Type.small, color = p.muted, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun BudgetPage(vm: SettingsVm, back: () -> Unit) {
    val s = LocalSettings.current
    val p = LocalPalette.current
    var text by rememberSaveable { mutableStateOf(moneyInput(s.budget)) }
    val cents = parseMoney(text)
    val bad = text.isNotBlank() && cents == null
    Page(stringResource(R.string.budget), back) {
        Text(stringResource(R.string.budget_lead), style = Type.lead, color = p.muted, modifier = Modifier.padding(bottom = 16.dp))
        Field(
            stringResource(R.string.usual_budget), text, { text = it }, max = 12, keyboard = KeyboardType.Decimal, prefix = s.currency.symbol, ime = ImeAction.Done,
            error = if (bad) stringResource(R.string.bad_price) else null, help = stringResource(R.string.budget_help),
        )
        Btn(stringResource(R.string.save_budget), { vm.change { it.copy(budget = cents?.takeIf { c -> c > 0 }) }; vm.graph.say(Words(R.string.budget_saved)) }, Modifier.padding(top = 12.dp), enabled = !bad && cents != s.budget)
        Column(Modifier.padding(top = 24.dp)) {
            Chips(stringResource(R.string.warn_at)) { for (n in listOf(70, 80, 90, 100)) Chip(stringResource(R.string.percent, n), { vm.change { it.copy(warnAt = n) } }, on = s.warnAt == n) }
        }
        val limit = s.budget
        Text(if (limit == null) stringResource(R.string.warn_help) else stringResource(R.string.warn_example, money(limit * s.warnAt / 100)), style = Type.small, color = p.muted, modifier = Modifier.padding(top = 10.dp))
    }
}

// ---- Reminders ----

@Composable
private fun RemindersPage(vm: SettingsVm, back: () -> Unit) {
    val s = LocalSettings.current
    val p = LocalPalette.current
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Notices.allowed(context)) }
    LifecycleResumeEffect(Unit) { allowed = Notices.allowed(context); onPauseOrDispose { } }
    var refused by rememberSaveable { mutableStateOf(false) }
    var then by remember { mutableStateOf<((Settings) -> Settings)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = Notices.allowed(context)
        if (ok) then?.let { vm.remind(it) } else refused = true
        then = null
    }
    // Permission is asked for when a reminder is turned on, never before.
    fun turnOn(edit: (Settings) -> Settings) {
        if (Build.VERSION.SDK_INT >= 33 && !Notices.allowed(context)) { then = edit; permission.launch(Manifest.permission.POST_NOTIFICATIONS) } else vm.remind(edit)
    }
    Page(stringResource(R.string.reminders), back) {
        if (!allowed && (refused || s.shoppingReminder || s.expiryReminder)) Notice(stringResource(R.string.notices_off), stringResource(R.string.notices_off_help), R.drawable.ic_bell, warn = true, action = stringResource(R.string.open_settings), onAction = {
            context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        })
        SwitchRow(stringResource(R.string.shopping_day), s.shoppingReminder, { on -> if (on) turnOn { it.copy(shoppingReminder = true) } else vm.remind { it.copy(shoppingReminder = false) } }, help = stringResource(R.string.shopping_day_help))
        if (s.shoppingReminder) {
            Chips(stringResource(R.string.day)) { for (d in 1..7) Chip(dayName(d), { vm.remind { it.copy(reminderDay = d) } }, on = s.reminderDay == d) }
            OpenRow(stringResource(R.string.time), {
                TimePickerDialog(context, { _, h, m -> vm.remind { it.copy(reminderMinute = h * 60 + m) } }, s.reminderMinute / 60, s.reminderMinute % 60, DateFormat.is24HourFormat(context)).show()
            }, Modifier.padding(top = 8.dp), R.drawable.ic_history, clock(s.reminderMinute))
        }
        SwitchRow(stringResource(R.string.expiry), s.expiryReminder, { on -> if (on) turnOn { it.copy(expiryReminder = true) } else vm.remind { it.copy(expiryReminder = false) } }, Modifier.padding(top = 8.dp), stringResource(R.string.expiry_help))
        if (s.expiryReminder) Chips(stringResource(R.string.how_early)) {
            for (d in listOf(0, 1, 3, 7)) Chip(if (d == 0) stringResource(R.string.same_day) else pluralStringResource(R.plurals.days_before, d, d), { vm.remind { it.copy(expiryDays = d) } }, on = s.expiryDays == d)
        }
        Text(stringResource(R.string.reminders_local), style = Type.small, color = p.muted, modifier = Modifier.padding(top = 20.dp))
    }
}

// ---- Photos, sync, data ----

@Composable
private fun PhotosPage(vm: SettingsVm, back: () -> Unit) {
    val s = LocalSettings.current
    val p = LocalPalette.current
    Page(stringResource(R.string.photos), back) {
        SwitchRow(stringResource(R.string.wifi_only), s.wifiOnly, { on -> vm.change { it.copy(wifiOnly = on) }; if (!on) vm.graph.launch { vm.graph.sync() } }, help = stringResource(R.string.wifi_only_help))
        Head(stringResource(R.string.photo_quality))
        ChoiceRow(stringResource(R.string.quality_small), s.photoQuality == PhotoQuality.SMALL, { vm.change { it.copy(photoQuality = PhotoQuality.SMALL) } }, stringResource(R.string.quality_small_help))
        ChoiceRow(stringResource(R.string.quality_standard), s.photoQuality == PhotoQuality.STANDARD, { vm.change { it.copy(photoQuality = PhotoQuality.STANDARD) } }, stringResource(R.string.quality_standard_help))
        ChoiceRow(stringResource(R.string.quality_large), s.photoQuality == PhotoQuality.LARGE, { vm.change { it.copy(photoQuality = PhotoQuality.LARGE) } }, stringResource(R.string.quality_large_help))
        Text(stringResource(R.string.photo_privacy), style = Type.small, color = p.muted, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun SyncPage(vm: SettingsVm, back: () -> Unit, go: (String) -> Unit) {
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    val p = LocalPalette.current
    Page(stringResource(R.string.sync), back) {
        SyncBlock(sync)
        if (!sync.signedIn) return@Page Btn(stringResource(R.string.sign_up), { go("login?signup=true") })
        if (!sync.online) Notice(stringResource(R.string.no_signal), stringResource(R.string.no_signal_help), R.drawable.ic_no_signal, Modifier.padding(bottom = 12.dp))
        if (sync.refused > 0) Notice(pluralStringResource(R.plurals.refused, sync.refused, sync.refused), stringResource(R.string.refused_help), R.drawable.ic_alert, Modifier.padding(bottom = 12.dp), warn = true)
        else if (sync.failed) Notice(stringResource(R.string.sync_failed), stringResource(R.string.sync_failed_help), R.drawable.ic_alert, Modifier.padding(bottom = 12.dp), warn = true)
        Fact(stringResource(R.string.last_synced), sync.lastSync?.let { stringResource(R.string.trip_when, shortDay(it), clock(it)) } ?: stringResource(R.string.never))
        Fact(stringResource(R.string.changes), sync.waiting.toString())
        Fact(stringResource(R.string.photos_waiting), sync.photosWaiting.toString())
        Btn(stringResource(R.string.sync_now), { vm.syncNow() }, Modifier.padding(top = 16.dp), icon = R.drawable.ic_cloud_done, busy = sync.running)
        Text(stringResource(R.string.sync_explained), style = Type.small, color = p.muted, modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun Fact(label: String, value: String) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text(label, style = Type.section, modifier = Modifier.weight(1f))
    Text(value, style = Type.body, color = LocalPalette.current.muted)
}

@Composable
private fun DataPage(vm: SettingsVm, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = LocalPalette.current
    var ask by rememberSaveable { mutableIntStateOf(0) }
    var read by remember { mutableStateOf<FileRead.Backup?>(null) }
    fun write(uri: Uri?, make: suspend () -> String) {
        if (uri == null) return
        scope.launch {
            val ok = try {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(make().toByteArray()) } != null }
            } catch (e: IOException) {
                false
            }
            vm.graph.say(Words(if (ok) R.string.file_saved else R.string.file_not_saved))
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it) { Files.csv(vm.store.bundle()) } }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { write(it) { Files.backup(vm.store.bundle()) } }
    val pick = rememberImport { r ->
        when (r) {
            is FileRead.Backup -> read = r
            is FileRead.SharedList -> vm.graph.launch {
                val id = importList(vm.graph, vm.store, r)
                vm.graph.say(Words.many(R.plurals.list_imported, listOf(r.items.size, r.name), r.items.size), R.string.undo) { vm.store.deleteList(id) }
            }
            else -> fileProblem(r)?.let { vm.graph.say(it) }
        }
    }
    fun open(run: () -> Unit) = try { run() } catch (e: android.content.ActivityNotFoundException) { vm.graph.say(Words(R.string.no_files_app)) }
    val b = read
    Page(stringResource(R.string.your_data), back, overlay = when {
        b != null -> { {
            Ask(
                stringResource(R.string.import_title), stringResource(R.string.import_text, b.bundle.lists.size, b.bundle.items.size, b.bundle.trips.size) +
                    if (b.skipped > 0) " " + pluralStringResource(R.plurals.import_skipped, b.skipped, b.skipped) else "",
                stringResource(R.string.import_yes), { vm.import(b); read = null }, { read = null },
            )
        } }
        ask == 1 -> { { Ask(stringResource(R.string.clear_history_title), stringResource(R.string.clear_history_text), stringResource(R.string.clear_history), { vm.clearHistory(); ask = 0 }, { ask = 0 }, red = true) } }
        ask == 2 -> { { Ask(stringResource(R.string.erase_title), stringResource(R.string.erase_text), stringResource(R.string.erase_yes), { vm.deleteGuest(); ask = 0 }, { ask = 0 }, red = true) } }
        else -> null
    }) {
        Head(stringResource(R.string.take_out))
        OpenRow(stringResource(R.string.export_csv), { open { csv.launch("off-line-lists.csv") } }, icon = R.drawable.ic_chart, value = stringResource(R.string.export_csv_help), chevron = false)
        OpenRow(stringResource(R.string.export_json), { open { json.launch("off-line-copy.json") } }, icon = R.drawable.ic_share, value = stringResource(R.string.export_json_help), chevron = false)
        Head(stringResource(R.string.bring_in))
        OpenRow(stringResource(R.string.import_file), pick, icon = R.drawable.ic_download, value = stringResource(R.string.import_file_help), chevron = false)
        Head(stringResource(R.string.remove))
        OpenRow(stringResource(R.string.clear_history), { ask = 1 }, icon = R.drawable.ic_history, red = true, value = stringResource(R.string.clear_history_help), chevron = false)
        if (vm.user == null) OpenRow(stringResource(R.string.erase), { ask = 2 }, icon = R.drawable.ic_trash, red = true, value = stringResource(R.string.erase_help), chevron = false)
        Text(stringResource(R.string.files_plain), style = Type.small, color = p.muted, modifier = Modifier.padding(top = 16.dp))
    }
}

// ---- About ----

@Composable
private fun AboutPage(back: () -> Unit, go: (String) -> Unit) {
    val p = LocalPalette.current
    Page(stringResource(R.string.about), back) {
        Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
            Wordmark(44)
            Text(stringResource(R.string.about_text), style = Type.lead, color = p.muted)
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = Type.body)
        }
        OpenRow(stringResource(R.string.privacy), { go("settings/privacy") }, icon = R.drawable.ic_lock, value = stringResource(R.string.privacy_help))
        OpenRow(stringResource(R.string.licences), { go("settings/licences") }, icon = R.drawable.ic_document, value = stringResource(R.string.licences_help))
    }
}

@Composable
private fun PrivacyPage(back: () -> Unit) {
    val p = LocalPalette.current
    Page(stringResource(R.string.privacy), back) {
        for ((title, text) in listOf(
            R.string.privacy_phone to R.string.privacy_phone_text, R.string.privacy_account to R.string.privacy_account_text, R.string.privacy_photos to R.string.privacy_photos_text,
            R.string.privacy_never to R.string.privacy_never_text, R.string.privacy_delete to R.string.privacy_delete_text,
        )) {
            Text(stringResource(title), style = Type.section, modifier = Modifier.padding(top = 18.dp).semantics { heading() })
            Text(stringResource(text), style = Type.lead, color = p.muted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private class Lib(val name: String, val licence: Int, val file: String?)

@Composable
private fun LicencesPage(back: () -> Unit) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val libs = listOf(
        Lib("Hanken Grotesk", R.string.licence_ofl, "hanken-grotesk"), Lib("Inter", R.string.licence_ofl, "inter"),
        Lib("Android Jetpack, Compose, Room, WorkManager", R.string.licence_apache, "apache-2.0"), Lib("Kotlin, kotlinx.coroutines", R.string.licence_apache, "apache-2.0"),
        Lib("Firebase Android SDK", R.string.licence_apache, "apache-2.0"), Lib("gRPC, OkHttp, Guava", R.string.licence_apache, "apache-2.0"),
        Lib("Protocol Buffers", R.string.licence_bsd, "protobuf"), Lib("desugar_jdk_libs", R.string.licence_gpl, null),
    )
    val lib = open?.toIntOrNull()?.let(libs::getOrNull)
    Page(stringResource(R.string.licences), back, overlay = lib?.file?.let { f -> {
        val text by produceState("", f) { value = withContext(Dispatchers.IO) { context.assets.open("licenses/$f.txt").bufferedReader().readText() } }
        Sheet(lib.name, { open = null }) { Text(text, style = Type.small) }
    } }) {
        libs.forEachIndexed { n, l ->
            if (l.file != null) OpenRow(l.name, { open = n.toString() }, value = stringResource(l.licence))
            else Column(Modifier.padding(vertical = 12.dp)) { Text(l.name, style = Type.section); Text(stringResource(l.licence), style = Type.small, color = LocalPalette.current.muted) }
        }
    }
}
