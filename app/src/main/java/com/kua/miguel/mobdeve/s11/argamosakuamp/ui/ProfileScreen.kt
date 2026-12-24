package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.SyncStatus
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Profile
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class ProfileVm(val graph: Graph, val store: Store, val user: User?) : ViewModel() {
    val profile = store.profile.map { it ?: Profile() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun save(name: String, birthday: String, contact: String) = graph.launch { store.saveProfile { it.copy(name = name.trim(), birthday = birthday, contact = contact.trim()) } }
    fun picture(name: String?) = graph.launch { store.saveProfile { it.copy(photo = name) } }
    fun logOut() = graph.launch { graph.logOut() }
}

/** The person's picture, or a plain figure. */
@Composable
fun Avatar(photo: String?) {
    val p = LocalPalette.current
    val b = photoBitmap(photo, 256)
    Box(Modifier.size(88.dp).background(p.soft), contentAlignment = Alignment.Center) {
        if (b != null) Image(b.asImageBitmap(), stringResource(R.string.your_picture), Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Icon(painterResource(R.drawable.ic_profile), null, Modifier.size(48.dp), tint = p.onSoft)
    }
}

@Composable
fun ProfileScreen(vm: ProfileVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    val p = LocalPalette.current
    var asking by rememberSaveable { mutableStateOf(false) }
    val picker = rememberPhotoPicker { vm.picture(it) }
    Screen(
        header = {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 14.dp)) {
                Wordmark()
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tab_profile), style = Type.big, modifier = Modifier.weight(1f).semantics { heading() })
                    IconBtn(R.drawable.ic_settings, stringResource(R.string.settings), { go("settings") })
                }
            }
        },
        bottom = { NavBar(Tab.PROFILE, tab) },
        overlay = when {
            picker.waiting != null -> { { PhotoOverlay(picker) } }
            asking -> { { LogOutAsk(sync, { asking = false; vm.logOut() }) { asking = false } } }
            else -> null
        },
    ) {
        val me = profile ?: return@Screen
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (vm.user == null) {
                Text(stringResource(R.string.guest_title), style = Type.title)
                Text(stringResource(R.string.guest_text), style = Type.lead, color = p.muted, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn(stringResource(R.string.sign_up), { go("login?signup=true") })
                    Btn(stringResource(R.string.log_in), { go("login") }, look = Look.SOFT)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(me.photo)
                    Column {
                        LinkBtn(stringResource(if (me.photo == null) R.string.add_picture else R.string.change_picture), picker.gallery)
                        LinkBtn(stringResource(R.string.take_photo), picker.camera)
                        if (me.photo != null) LinkBtn(stringResource(R.string.remove_picture), { vm.picture(null) }, color = p.red)
                    }
                }
                Details(vm, me, vm.user)
                Box(Modifier.padding(top = 10.dp)) { SyncBlock(sync) { go("settings/sync") } }
            }
            Line(Modifier.padding(vertical = 10.dp))
            OpenRow(stringResource(R.string.settings), { go("settings") }, icon = R.drawable.ic_settings, value = stringResource(R.string.settings_help))
            if (vm.user != null) LinkBtn(stringResource(R.string.log_out), { asking = true }, color = p.ink)
        }
    }
}

@Composable
private fun Details(vm: ProfileVm, me: Profile, user: User) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable(me.name) { mutableStateOf(me.name) }
    var contact by rememberSaveable(me.contact) { mutableStateOf(me.contact) }
    val saved = readDate(me.birthday)
    var date by rememberSaveable(me.birthday) { mutableStateOf(DateText.of(saved).write()) }
    val typed = DateText.read(date)
    val future = typed.date?.isAfter(java.time.LocalDate.now()) == true
    val bad = !typed.empty && (typed.date == null || future)
    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
        if (editing) {
            Field(stringResource(R.string.name), name, { name = it }, max = 80, capital = KeyboardCapitalization.Words)
            DateField(stringResource(R.string.birthday), typed, { date = it.write() }, error = if (bad && typed.year.length == 4) stringResource(R.string.bad_date) else null)
            Field(stringResource(R.string.contact), contact, { contact = it }, max = 30, keyboard = KeyboardType.Phone)
        } else {
            val none = stringResource(R.string.not_set)
            Shown(stringResource(R.string.name), me.name.ifEmpty { none })
            Shown(stringResource(R.string.birthday), saved?.let { day(it.toEpochDay()) } ?: me.birthday.ifEmpty { none })
            Shown(stringResource(R.string.contact), me.contact.ifEmpty { none })
        }
        Shown(stringResource(R.string.email), user.email)
        Btn(stringResource(if (editing) R.string.save_details else R.string.edit_details), {
            if (editing) vm.save(name, typed.date?.toString() ?: if (typed.empty) "" else me.birthday, contact)
            editing = !editing
        }, look = if (editing) Look.PRIMARY else Look.SOFT, enabled = !editing || !bad, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Shown(label: String, value: String) = Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    Text(label, style = Type.label)
    Text(value, style = Type.number.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), modifier = Modifier.padding(top = 4.dp))
}

/** Where the data is, in plain words. */
@Composable
fun SyncBlock(s: SyncStatus, onClick: (() -> Unit)? = null) {
    val (icon, title, text) = when {
        !s.signedIn -> Triple(R.drawable.ic_phone, stringResource(R.string.saved_phone), stringResource(R.string.sync_guest))
        s.waiting + s.photosWaiting > 0 -> Triple(R.drawable.ic_cloud_wait, pluralStringResource(R.plurals.changes_waiting, s.waiting + s.photosWaiting, s.waiting + s.photosWaiting), stringResource(if (s.online) R.string.sync_soon else R.string.sync_when_online))
        s.lastSync == null -> Triple(R.drawable.ic_cloud_wait, stringResource(R.string.not_synced_yet), stringResource(if (s.online) R.string.sync_soon else R.string.sync_when_online))
        else -> Triple(R.drawable.ic_cloud_done, stringResource(R.string.all_synced), stringResource(R.string.sync_itself))
    }
    val m = Modifier.fillMaxWidth().padding(vertical = 14.dp)
    if (onClick != null) OpenRow(title, onClick, icon = icon, value = text)
    else Row(m, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(26.dp))
        Column {
            Text(title, style = Type.section)
            Text(text, style = Type.small, color = LocalPalette.current.muted)
        }
    }
}

@Composable
fun androidx.compose.foundation.layout.BoxScope.LogOutAsk(s: SyncStatus, onYes: () -> Unit, onClose: () -> Unit) {
    val waiting = s.waiting + s.photosWaiting
    Ask(
        stringResource(R.string.log_out_title), if (waiting > 0) pluralStringResource(R.plurals.log_out_waiting, waiting, waiting) else stringResource(R.string.log_out_text),
        stringResource(R.string.log_out), onYes, onClose,
    )
}
