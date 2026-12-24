package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.SyncStatus
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PantryItem
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Trip
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_PRICE
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.lineTotal
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.linesTotal
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseMoney
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.tripTotal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TripUi(val trip: TripWithLines?, val aisles: List<Aisle>, val lists: List<ShopList>, val listItems: Set<String>, val stores: List<String>)

/** One finished trip, both right after shopping and later from Past lists. */
class TripVm(val graph: Graph, val store: Store, val id: String) : ViewModel() {
    val state = combine(store.trips, store.aisles, store.lists, store.dao.everyItem()) { trips, aisles, lists, items ->
        TripUi(trips.firstOrNull { it.trip.id == id }, aisles, lists.filter { !it.archived }, items.map { it.id }.toSet(), recentStores(trips))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val stocked = MutableStateFlow<List<Pair<String, PantryItem?>>?>(null)
    val inPantry = stocked

    fun keep(line: TripLine, on: Boolean) = graph.launch { line.itemId?.let { if (on) store.restoreItem(it) else store.deleteItem(it) } }
    fun change(edit: (Trip) -> Trip) = graph.launch { store.updateTrip(id, edit) }

    fun stock(lines: List<TripLine>) = graph.launch {
        val before = store.stockPantry(lines)
        stocked.value = before
        graph.say(Words.many(R.plurals.moved_to_pantry, listOf(lines.size), lines.size), R.string.undo) { store.undoStock(before); stocked.value = null }
    }

    /** Takes back the whole finish, the pantry included. */
    fun undo(then: (String?) -> Unit) = viewModelScope.launch {
        val listId = store.dao.trip(id)?.trip?.listId
        stocked.value?.let { store.undoStock(it) }
        store.undoFinish(id)
        then(listId)
    }

    fun again(lines: List<TripLine>, list: ShopList, then: () -> Unit) = graph.launch {
        val added = store.buyAgain(lines, list.id)
        graph.say(Words.many(R.plurals.added_to_list, listOf(lines.size, list.name), lines.size), R.string.undo) { store.undoAdds(added) }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { then() }
    }

    fun delete(then: () -> Unit) {
        graph.launch {
            store.deleteTrip(id)
            graph.say(Words(R.string.trip_deleted), R.string.undo) { store.restoreTrip(id) }
        }
        then()
    }
}

/** Eight pictures of what was bought, as on the login screen. */
@Composable
private fun Mosaic(lines: List<TripLine>, icons: Map<String, String>) {
    val shown = lines.take(8).let { if (it.size in 5..7) it.take(4) else it }
    Column(Modifier.clearAndSetSemantics { }) {
        for (row in shown.chunked(4)) Row(Modifier.fillMaxWidth()) {
            for (l in row) Tile(l.name, icons[l.aisle], l.photo, Modifier.weight(1f).aspectRatio(1f))
            repeat(4 - row.size) { Box(Modifier.weight(1f).aspectRatio(1f).background(LocalPalette.current.soft)) }
        }
    }
}

@Composable
fun FinishedScreen(vm: TripVm, toList: () -> Unit, keepShopping: (String?) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    val stocked by vm.inPantry.collectAsState()
    val p = LocalPalette.current
    BackHandler(onBack = toList)
    val u = ui; val t = u?.trip
    if (u == null || t == null) return Screen {}
    val icons = u.aisles.associate { it.id to it.icon }
    val picked = t.lines.filter { it.picked }; val left = t.lines.filter { !it.picked }
    val edit = rememberTripEdit(vm, t, u.stores)
    Screen(
        bottom = {
            BottomBar {
                Btn(stringResource(R.string.back_to_list), toList)
                Btn(stringResource(R.string.undo_finish), { vm.undo(keepShopping) }, look = Look.SOFT, icon = R.drawable.ic_undo)
            }
        },
        overlay = edit.overlay,
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Mosaic(picked, icons)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 80.dp)) {
                Wordmark()
                Text(stringResource(R.string.shopping_done), style = Type.big, modifier = Modifier.padding(top = 16.dp).semantics { heading() })
                Text(stringResource(R.string.done_text, picked.size, t.lines.size), style = Type.lead, color = p.muted, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(painterResource(if (sync.synced) R.drawable.ic_cloud_done else if (sync.signedIn) R.drawable.ic_cloud_wait else R.drawable.ic_phone), null, Modifier.size(26.dp), tint = p.onSoft)
                    Text(stringResource(if (!sync.signedIn) R.string.done_phone else if (sync.synced) R.string.done_synced else R.string.done_later), style = Type.label, color = p.onSoft)
                }
                if (left.isNotEmpty()) {
                    Text(stringResource(R.string.not_picked), style = Type.section, modifier = Modifier.padding(top = 26.dp, bottom = 10.dp).semantics { heading() })
                    for (l in left) {
                        val on = l.itemId in u.listItems
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(bottom = 8.dp).toggleable(on, role = Role.Switch) { vm.keep(l, it) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                        ) {
                            Tile(l.name, icons[l.aisle], l.photo, Modifier.size(88.dp))
                            Column(Modifier.weight(1f)) {
                                Text(l.name, style = Type.item)
                                Text(stringResource(if (on) R.string.moves_on else R.string.stays_off), style = Type.small, color = p.muted)
                            }
                            SwitchMark(on)
                        }
                    }
                }
                Column(Modifier.padding(top = 18.dp)) {
                    edit.Rows()
                    if (stocked == null) OpenRow(stringResource(R.string.move_to_pantry), { vm.stock(picked) }, icon = R.drawable.ic_jar, value = stringResource(R.string.move_to_pantry_help), chevron = false)
                }
            }
        }
    }
}

/** Store, amount paid and receipt: the same three rows on both trip screens. */
class TripEdit(val overlay: (@Composable BoxScope.() -> Unit)?, val Rows: @Composable () -> Unit)

private enum class Part { NONE, STORE, TOTAL, RECEIPT }

@Composable
private fun rememberTripEdit(vm: TripVm, t: TripWithLines, stores: List<String>): TripEdit {
    var part by rememberSaveable { mutableStateOf(Part.NONE) }
    val picker = rememberPhotoPicker(crop = false) { name -> vm.change { it.copy(receipt = name) } }
    val close = { part = Part.NONE }
    val sum = linesTotal(t.lines)
    return TripEdit(
        overlay = when (part) {
            Part.STORE -> { {
                var v by rememberSaveable { mutableStateOf(t.trip.store.orEmpty()) }
                Sheet(stringResource(R.string.store), close, footer = { Btn(stringResource(R.string.save), { vm.change { it.copy(store = v.trim().ifEmpty { null }) }; close() }) }) { StoreField(v, stores) { v = it } }
            } }
            Part.TOTAL -> { {
                var v by rememberSaveable { mutableStateOf(moneyInput(t.trip.total ?: sum.takeIf { it > 0 })) }
                val cents = parseMoney(v)
                Sheet(stringResource(R.string.total_paid), close, footer = {
                    Btn(stringResource(R.string.save), { vm.change { it.copy(total = cents) }; close() }, enabled = cents != null && cents <= MAX_PRICE)
                    if (t.trip.total != null) Btn(stringResource(R.string.use_sum, money(sum)), { vm.change { it.copy(total = null) }; close() }, look = Look.SOFT)
                }) {
                    Field(stringResource(R.string.total_paid), v, { v = it }, max = 12, keyboard = KeyboardType.Decimal, prefix = LocalSettings.current.currency.symbol, help = stringResource(R.string.total_help), ime = ImeAction.Done)
                }
            } }
            Part.RECEIPT -> { {
                Sheet(stringResource(R.string.receipt), close, footer = { Btn(stringResource(R.string.remove_photo), { vm.change { it.copy(receipt = null) }; close() }, look = Look.RED, icon = R.drawable.ic_trash) }) {
                    val b = photoBitmap(t.trip.receipt, 1600)
                    if (b != null) Image(b.asImageBitmap(), stringResource(R.string.receipt_photo), Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    else Text(stringResource(R.string.photo_not_here), style = Type.lead, color = LocalPalette.current.muted)
                }
            } }
            Part.NONE -> null
        },
        Rows = {
            OpenRow(stringResource(R.string.total_paid), { part = Part.TOTAL }, icon = R.drawable.ic_wallet, value = if (tripTotal(t) > 0) money(tripTotal(t)) else stringResource(R.string.total_none))
            OpenRow(stringResource(R.string.store), { part = Part.STORE }, icon = R.drawable.ic_store, value = t.trip.store ?: stringResource(R.string.store_none))
            if (t.trip.receipt != null) OpenRow(stringResource(R.string.receipt), { part = Part.RECEIPT }, icon = R.drawable.ic_receipt, value = stringResource(R.string.receipt_saved))
            else Column(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.receipt), style = Type.section)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.camera), picker.camera, icon = R.drawable.ic_camera)
                    Chip(stringResource(R.string.gallery), picker.gallery, icon = R.drawable.ic_gallery)
                }
            }
        },
    )
}

@Composable
fun TripScreen(vm: TripVm, back: () -> Unit, toList: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val stocked by vm.inPantry.collectAsState()
    val p = LocalPalette.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val u = ui; val t = u?.trip
    if (u == null || t == null) return Screen(header = { BackBar(stringResource(R.string.past_list), back) }) {}
    val icons = u.aisles.associate { it.id to it.icon }
    val lines = t.lines
    val take = if (choosing) lines.filter { it.id in chosen } else lines
    val edit = rememberTripEdit(vm, t, u.stores)
    fun use(list: ShopList) { picking = false; choosing = false; vm.again(take, list) { vm.graph.launch { vm.graph.settings.change { it.copy(currentList = list.id) } }; toList() } }
    BackHandler(choosing) { choosing = false }
    Screen(
        header = { BackBar(stringResource(R.string.past_list), back) { IconBtn(R.drawable.ic_trash, stringResource(R.string.delete_trip), { vm.delete(back) }) } },
        bottom = {
            BottomBar {
                Btn(
                    if (choosing) pluralStringResource(R.plurals.add_chosen, take.size, take.size) else stringResource(R.string.use_again),
                    { if (u.lists.size == 1) use(u.lists.first()) else picking = true }, enabled = take.isNotEmpty() && u.lists.isNotEmpty(),
                )
            }
        },
        overlay = edit.overlay ?: if (picking) { { ListPick(u.lists, { picking = false }) { use(it) } } } else null,
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                    Text(longDay(t.trip.finishedAt), style = Type.big, modifier = Modifier.semantics { heading() })
                    Text(stringResource(R.string.trip_finished, pluralStringResource(R.plurals.items_count, lines.size, lines.size), clock(t.trip.finishedAt)), style = Type.section.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = p.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.End) {
                    LinkBtn(stringResource(if (choosing) R.string.choose_all else R.string.choose_items), { choosing = !choosing; chosen = if (choosing) lines.map { it.id } else emptyList() })
                }
            }
            items(lines, key = { it.id }) { l ->
                val on = l.id in chosen
                val m = Measure.of(l.unit)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 88.dp).then(if (choosing) Modifier.toggleable(on, role = Role.Checkbox) { chosen = if (it) chosen + l.id else chosen - l.id } else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val cost = (l.paid ?: l.price)?.let { money(lineTotal(l.qty, m, it)) }
                    val note = if (l.notFound) stringResource(R.string.not_found) else if (!l.picked) stringResource(R.string.was_not_picked) else null
                    TileAndName(l.name, icons[l.aisle], l.photo, listOfNotNull(cost, l.brand, note).joinToString(" · "))
                    Column(Modifier.padding(end = 20.dp), horizontalAlignment = Alignment.End) {
                        Text(com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText(l.qty), style = Type.number, color = p.muted)
                        unitShort(m)?.let { Text(it, style = Type.tiny, color = p.muted) }
                    }
                    if (choosing) Box(Modifier.padding(end = 16.dp)) { TickBox(on) }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    edit.Rows()
                    if (stocked == null) OpenRow(stringResource(R.string.move_to_pantry), { vm.stock(lines.filter { it.picked }) }, icon = R.drawable.ic_jar, value = stringResource(R.string.move_to_pantry_help), chevron = false)
                }
            }
        }
    }
}

/** Which list something goes on. Asked only when there is more than one. */
@Composable
fun BoxScope.ListPick(lists: List<ShopList>, onClose: () -> Unit, onPick: (ShopList) -> Unit) = Sheet(stringResource(R.string.which_list), onClose) {
    Column { for (l in lists) OpenRow(l.name, { onPick(l) }, icon = R.drawable.ic_list, chevron = false) }
}

// ---- Past lists ----

class PastVm(val graph: Graph, val store: Store) : ViewModel() {
    val query = MutableStateFlow("")
    val state = combine(store.trips, store.aisles, store.lists) { t, a, l -> TripsUi(t, a, l.filter { !it.archived }) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun again(t: TripWithLines, list: ShopList) = graph.launch {
        val added = store.buyAgain(t.lines, list.id)
        graph.say(Words.many(R.plurals.added_to_list, listOf(t.lines.size, list.name), t.lines.size), R.string.undo) { store.undoAdds(added) }
    }
}

data class TripsUi(val trips: List<TripWithLines>, val aisles: List<Aisle>, val lists: List<ShopList>)

/** By item, brand, store, list or date. */
fun findTrips(trips: List<TripWithLines>, query: String): List<TripWithLines> {
    val k = nameKey(query)
    if (k.isEmpty()) return trips
    return trips.filter { t ->
        k in nameKey(t.trip.store.orEmpty()) || k in nameKey(t.trip.listName) || k in nameKey(longDay(t.trip.finishedAt)) || t.lines.any { k in nameKey(it.name) || k in nameKey(it.brand.orEmpty()) }
    }
}

@Composable
fun PastScreen(vm: PastVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsState()
    val p = LocalPalette.current
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val u = ui
    val chosen = u?.trips?.firstOrNull { it.trip.id == picking }
    Screen(
        header = {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
                Wordmark()
                Text(stringResource(R.string.tab_past), style = Type.big, modifier = Modifier.padding(top = 14.dp).semantics { heading() })
            }
        },
        bottom = { NavBar(Tab.PAST, tab) },
        overlay = if (u != null && chosen != null) { { ListPick(u.lists, { picking = null }) { picking = null; vm.again(chosen, it) } } } else null,
    ) {
        if (u == null) return@Screen
        val icons = u.aisles.associate { it.id to it.icon }
        val found = findTrips(u.trips, query)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (u.trips.isEmpty()) item { Empty(stringResource(R.string.no_past), stringResource(R.string.no_past_help), listOf(R.drawable.art_milk, R.drawable.art_eggs, R.drawable.art_bread)) }
            else {
                item {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(stringResource(R.string.spending), { go("spending") }, icon = R.drawable.ic_chart)
                            Chip(stringResource(R.string.prices), { go("prices") }, icon = R.drawable.ic_tag)
                        }
                        Field(stringResource(R.string.search_past), query, { vm.query.value = it }, max = MAX_NAME, ime = ImeAction.Search, hint = stringResource(R.string.search_past_hint))
                    }
                }
                if (found.isEmpty()) item { Text(stringResource(R.string.search_none_past, query.trim()), style = Type.lead, color = p.muted, modifier = Modifier.padding(16.dp)) }
            }
            items(found, key = { it.trip.id }) { t ->
                Column(Modifier.padding(bottom = 18.dp)) {
                    Column(Modifier.clickable(role = Role.Button) { go("trip/${t.trip.id}") }) {
                        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                            val shown = t.lines.take(4)
                            for (l in shown) Tile(l.name, icons[l.aisle], l.photo, Modifier.weight(1f).aspectRatio(1f))
                            val more = t.lines.size - shown.size
                            repeat(5 - shown.size) { n ->
                                Box(Modifier.weight(1f).aspectRatio(1f).background(p.soft), contentAlignment = Alignment.Center) { if (n == 0 && more > 0) Text("+$more", style = Type.number, color = p.onSoft) }
                            }
                        }
                        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(longDay(t.trip.finishedAt), style = Type.item)
                                val total = tripTotal(t)
                                Text(
                                    listOfNotNull(stringResource(R.string.trip_when, pluralStringResource(R.plurals.items_count, t.lines.size, t.lines.size), clock(t.trip.finishedAt)), t.trip.store, if (total > 0) money(total) else null).joinToString(" · "),
                                    style = Type.body, color = p.muted,
                                )
                            }
                            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(22.dp))
                        }
                    }
                    if (u.lists.isNotEmpty()) LinkBtn(stringResource(R.string.use_again), { if (u.lists.size == 1) vm.again(t, u.lists.first()) else picking = t.trip.id }, Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}
