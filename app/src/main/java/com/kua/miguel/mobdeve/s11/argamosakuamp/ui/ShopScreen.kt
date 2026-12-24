package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Ticked
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_QTY
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Totals
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.lineTotal
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseMoney
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.totals
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ShopUi(val list: ShopList, val items: List<Item>, val aisles: List<Aisle>, val totals: Totals, val stores: List<String>, val past: List<Past>)

class ShopVm(val graph: Graph, val store: Store, private val listId: String) : ViewModel() {
    val state = combine(store.lists, store.dao.items(listId), store.aisles, store.trips) { lists, items, aisles, trips ->
        lists.firstOrNull { it.id == listId }?.let { l ->
            ShopUi(
                l, items, aisles, totals(items), recentStores(trips),
                trips.flatMap { it.lines }.groupBy { nameKey(it.name) }.values.sortedByDescending { it.size }.map { g -> g.first().let { Past(it.name, it.qty, it.unit, it.aisle, it.paid ?: it.price, it.brand, it.photo) } },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Each tap is saved at once, so closing the app in the shop loses nothing.
    fun mark(id: String, state: Int) = graph.launch { store.updateItem(id) { it.copy(state = state) } }
    fun shelf(id: String, qty: Double, unit: String, paid: Long?, state: Int) = graph.launch { store.updateItem(id) { it.copy(qty = qty, unit = unit, paid = paid, state = state) } }
    fun add(item: Item) = graph.launch {
        val a = store.addItem(item)
        graph.say(Words(R.string.item_added, item.name), R.string.undo) { store.undoAdd(a) }
    }

    fun finish(at: String?, then: (String) -> Unit) = viewModelScope.launch {
        store.updateList(listId) { it.copy(store = at?.trim()?.ifEmpty { null }) }
        store.finish(listId)?.let { graph.snack.value = null; then(it.tripId) }
    }

    fun stop(then: () -> Unit) = viewModelScope.launch { store.stopShopping(listId); then() }
}

/** Shops used lately, newest first. */
fun recentStores(trips: List<TripWithLines>): List<String> = trips.mapNotNull { it.trip.store }.distinctBy(::nameKey).take(5)

/** Ticked items stay in place, sink to the end of their aisle, or disappear, as set. */
fun arrange(items: List<Item>, ticked: Ticked): List<Item> = when (ticked) {
    Ticked.STAY -> items
    Ticked.SINK -> items.sortedBy { if (it.state == Item.TODO) 0 else 1 }
    Ticked.HIDE -> items.filter { it.state != Item.PICKED }
}

private enum class Over { NONE, ADD, FINISH, NOTHING }

@Composable
fun ShopScreen(vm: ShopVm, back: () -> Unit, finished: (String) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    val s = LocalSettings.current
    val p = LocalPalette.current
    val view = LocalView.current
    DisposableEffect(s.keepScreenOn) {
        view.keepScreenOn = s.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    var over by rememberSaveable { mutableStateOf(Over.NONE) }
    var shelf by rememberSaveable { mutableStateOf<String?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = back)
    val u = ui ?: return Screen(top = p.header) {}
    val t = u.totals
    val done = t.count > 0 && t.picked == t.count
    val at = u.items.firstOrNull { it.id == shelf }
    fun finish() { if (t.picked == 0) over = Over.NOTHING else if (s.confirmFinish) over = Over.FINISH else vm.finish(u.list.store, finished) }
    Screen(
        top = p.header,
        header = { CompositionLocalProvider(LocalContentColor provides p.onHeader) { ShopHeader(t, done, back) } },
        bottom = {
            Line()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(stringResource(R.string.total_so_far, money(t.soFar)), style = Type.number)
                    val rest = listOfNotNull(
                        if (t.left > 0) stringResource(R.string.still_to_get, money(t.left)) else null,
                        if (t.unpriced > 0) pluralStringResource(R.plurals.no_price, t.unpriced, t.unpriced) else null,
                    )
                    if (rest.isNotEmpty()) Text(rest.joinToString(" · "), style = Type.small, color = p.muted)
                }
                IconBtn(R.drawable.ic_plus, stringResource(R.string.add_item), { over = Over.ADD }, tint = p.link)
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) { Btn(stringResource(R.string.finish_shopping), { finish() }, look = if (done) Look.PRIMARY else Look.SOFT) }
        },
        overlay = when {
            at != null -> { { ShelfSheet(at, { shelf = null }) { q, un, paid, st -> vm.shelf(at.id, q, un, paid, st); shelf = null } } }
            over == Over.ADD -> { { AddSheet(u.aisles, u.past, { over = Over.NONE }) { f, name, again -> vm.add(f.toItem(u.list.id, name)); if (!again) over = Over.NONE } } }
            over == Over.FINISH -> { { FinishSheet(u, { over = Over.NONE }) { vm.finish(it, finished) } } }
            over == Over.NOTHING -> { { Ask(stringResource(R.string.nothing_picked), stringResource(R.string.nothing_picked_help), stringResource(R.string.stop_shopping), { vm.stop(back) }, { over = Over.NONE }, no = stringResource(R.string.keep_shopping)) } }
            else -> null
        },
    ) {
        val hidden = s.ticked == Ticked.HIDE && !showHidden
        val groups = remember(u, s, hidden) {
            val base = if (s.groupByAisle) byAisle(u.items, u.aisles) else listOf(Group("all", null, null, ListVm.sorted(u.items, u.list.sort, u.aisles)))
            base.map { g -> g to arrange(g.items, if (s.ticked == Ticked.HIDE && !hidden) Ticked.STAY else s.ticked) }.filter { it.second.isNotEmpty() }
        }
        val icons = remember(u.aisles) { u.aisles.associate { it.id to it.icon } }
        val other = stringResource(R.string.aisle_other)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            top()
            item(key = "notes") {
                Column {
                    if (sync.signedIn && !sync.online) Notice(stringResource(R.string.no_signal), stringResource(R.string.no_signal_help), R.drawable.ic_no_signal)
                    BudgetNotice(t.soFar, u.list, estimated = false, modifier = Modifier)
                }
            }
            if (u.items.isEmpty()) item(key = "empty") { Empty(stringResource(R.string.empty_list), stringResource(R.string.shop_empty_help), listOf(R.drawable.art_mangoes, R.drawable.art_rice)) }
            if (hidden && t.picked > 0) item(key = "hidden") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.hidden_items, t.picked, t.picked), style = Type.small, color = p.muted, modifier = Modifier.weight(1f))
                    LinkBtn(stringResource(R.string.show), { showHidden = true })
                }
            }
            for ((g, rows) in groups) {
                if (s.groupByAisle) item(key = "head-" + g.key) {
                    val left = g.items.count { it.state == Item.TODO }
                    SectionHead(g.title ?: other, end = if (left == 0) stringResource(R.string.aisle_done) else stringResource(R.string.aisle_left, left))
                }
                items(rows, key = { it.id }) { i -> ShopRow(i, icons[i.aisle], { vm.mark(i.id, if (i.state == Item.PICKED) Item.TODO else Item.PICKED) }, { vm.mark(i.id, if (i.state == Item.NOT_FOUND) Item.TODO else Item.NOT_FOUND) }) { shelf = i.id } }
            }
        }
    }
}

@Composable
private fun ShopHeader(t: Totals, done: Boolean, back: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        IconBtn(R.drawable.ic_back, stringResource(R.string.leave_shopping), back)
        Wordmark(color = p.onHeader)
    }
    Text(
        if (done) stringResource(R.string.all_picked, t.count) else stringResource(R.string.picked_of, t.picked, t.count), style = Type.big, color = p.onHeader,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
    )
    // One bar per item, until there are too many to see.
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 18.dp), Arrangement.spacedBy(4.dp)) {
        val shape = RoundedCornerShape(3.dp)
        if (t.count in 1..20) repeat(t.count) { n -> Box(Modifier.weight(1f).height(5.dp).background(if (n < t.picked) p.onHeader else p.barOff, shape)) }
        else Box(Modifier.fillMaxWidth().height(5.dp).background(p.barOff, shape)) {
            if (t.picked > 0) Box(Modifier.fillMaxWidth(t.picked.toFloat() / t.count).height(5.dp).background(p.onHeader, shape))
        }
    }
}

@Composable
private fun ShopRow(i: Item, icon: String?, onTick: () -> Unit, onNotFound: () -> Unit, onShelf: () -> Unit) {
    val p = LocalPalette.current
    val large = LocalSettings.current.largeRows
    val haptic = rememberHaptic()
    val picked = i.state == Item.PICKED; val missing = i.state == Item.NOT_FOUND
    val price = i.paid ?: i.price
    val size = if (large) 112.dp else 88.dp
    var open by remember { mutableStateOf(false) }
    val under = if (missing) stringResource(R.string.not_found) else listOfNotNull(price?.let { money(lineTotal(i.qty, i.measure, it)) }, i.brand, i.note).joinToString(" · ")
    SwipeRow(
        open, { open = it },
        listOf(
            RowAction(stringResource(R.string.change), R.drawable.ic_edit, EditGreen, onShelf),
            RowAction(stringResource(if (missing) R.string.found_it else R.string.not_there), if (missing) R.drawable.ic_undo else R.drawable.ic_close, androidx.compose.ui.graphics.Color(0xFF6B4A00), onNotFound),
        ),
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = size).toggleable(picked, role = Role.Checkbox) { haptic(); onTick() }, verticalAlignment = Alignment.CenterVertically,
        ) { TileAndName(i.name, icon, i.photo, under, size, faded = picked, struck = picked) }
        val spoken = stringResource(R.string.change_shelf, amount(i.qty, i.measure), i.name)
        Column(
            Modifier.clip(RoundedCornerShape(12.dp)).background(p.stepper).clickable(onClick = onShelf).heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp)
                .clearAndSetSemantics { contentDescription = spoken; role = Role.Button; onClick { onShelf(); true } },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(qtyText(i.qty), style = Type.number, color = if (picked) p.muted else p.ink)
            unitShort(i.measure)?.let { Text(it, style = Type.tiny, color = p.muted) }
        }
        // The box is part of the row: tapping anywhere ticks it. It is not read out a second time.
        Box(Modifier.heightIn(min = size).clearAndSetSemantics { }.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { haptic(); onTick() }.padding(start = 10.dp, end = 16.dp), contentAlignment = Alignment.Center) {
            TickBox(picked, if (large) 44.dp else 36.dp, crossed = missing)
        }
    }
}

/** At the shelf: how much you really take, and what it really costs. */
@Composable
private fun BoxScope.ShelfSheet(i: Item, onClose: () -> Unit, onSave: (Double, String, Long?, Int) -> Unit) {
    var qty by rememberSaveable { mutableStateOf(qtyText(i.qty)) }
    var unit by rememberSaveable { mutableStateOf(i.unit) }
    var price by rememberSaveable { mutableStateOf(moneyInput(i.paid ?: i.price)) }
    val q = qty.toDoubleOrNull()?.takeIf { it > 0 && it <= MAX_QTY }
    val cents = parseMoney(price)
    val bad = price.isNotBlank() && cents == null
    val m = Measure.of(unit)
    val missing = i.state == Item.NOT_FOUND
    Sheet(i.name, onClose, footer = {
        Btn(stringResource(if (i.state == Item.PICKED) R.string.save_changes else R.string.save_and_pick), { onSave(q!!, unit, cents, Item.PICKED) }, enabled = q != null && !bad)
        Btn(stringResource(if (missing) R.string.put_back else R.string.could_not_find), { onSave(q ?: i.qty, unit, cents, if (missing) Item.TODO else Item.NOT_FOUND) }, look = Look.SOFT, enabled = !bad)
    }) {
        AmountPick(qty, unit, { a, b -> qty = a; unit = b })
        Field(
            stringResource(priceLabel(m)), price, { price = it }, max = 12, keyboard = KeyboardType.Decimal, prefix = LocalSettings.current.currency.symbol,
            error = if (bad) stringResource(R.string.bad_price) else null,
            help = i.price?.let { stringResource(R.string.you_expected, priceEach(it, i.measure)) },
        )
        if (cents != null && q != null) Text(stringResource(R.string.costs, money(lineTotal(q, m, cents))), style = Type.section)
    }
}

@Composable
private fun BoxScope.FinishSheet(u: ShopUi, onClose: () -> Unit, onFinish: (String) -> Unit) {
    var at by rememberSaveable { mutableStateOf(u.list.store.orEmpty()) }
    val left = u.totals.count - u.totals.picked
    Sheet(stringResource(R.string.finish_title), onClose, footer = {
        Btn(stringResource(R.string.finish_shopping), { onFinish(at) })
        Btn(stringResource(R.string.keep_shopping), onClose, look = Look.SOFT)
    }) {
        Text(
            stringResource(R.string.finish_text, u.totals.picked, u.totals.count) + if (left > 0) " " + pluralStringResource(R.plurals.finish_left, left, left) else "",
            style = Type.lead, color = LocalPalette.current.muted,
        )
        StoreField(at, u.stores) { at = it }
    }
}

@Composable
fun StoreField(value: String, stores: List<String>, onChange: (String) -> Unit) {
    Field(stringResource(R.string.store_optional), value, onChange, max = MAX_NAME, hint = stringResource(R.string.store_hint), help = stringResource(R.string.store_help))
    if (stores.isNotEmpty()) Chips(stringResource(R.string.recent_stores)) { for (s in stores) Chip(s, { onChange(s) }, on = nameKey(s) == nameKey(value)) }
}
