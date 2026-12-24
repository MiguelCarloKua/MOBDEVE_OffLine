package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.BudgetState
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Totals
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.budgetState
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.canStepDown
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.lineTotal
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.stepDown
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.stepUp
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.totals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Items under one heading. [aisle] is null under "Everything else" and in a flat list. */
data class Group(val key: String, val aisle: Aisle?, val title: String?, val items: List<Item>)

/** By aisle, in the order of the shop. Items whose aisle was deleted come last. */
fun byAisle(items: List<Item>, aisles: List<Aisle>): List<Group> {
    val known = aisles.map { it.id }.toSet()
    return aisles.map { a -> Group(a.id, a, a.name, items.filter { it.aisle == a.id }) }.filter { it.items.isNotEmpty() } +
        items.filter { it.aisle !in known }.let { if (it.isEmpty()) emptyList() else listOf(Group("other", null, null, it)) }
}

/** Something bought before, to fill in with one tap. */
data class Past(val name: String, val qty: Double, val unit: String, val aisle: String, val price: Long?, val brand: String?, val photo: String?)

data class ListUi(
    val list: ShopList?, val lists: List<ShopList>, val items: List<Item>, val aisles: List<Aisle>, val totals: Totals, val everything: List<Item>, val past: List<Past>,
)

class ListVm(val graph: Graph, val store: Store) : ViewModel() {
    val query = MutableStateFlow<String?>(null)
    private val past = combine(store.trips, store.dao.everyItem()) { trips, items ->
        val bought = trips.flatMap { it.lines }.map { Past(it.name, it.qty, it.unit, it.aisle, it.paid ?: it.price, it.brand, it.photo) }
        val listed = items.map { Past(it.name, it.qty, it.unit, it.aisle, it.paid ?: it.price, it.brand, it.photo) }
        // Most often first. The newest one of each decides the price and unit.
        (bought + listed).groupBy { nameKey(it.name) }.values.sortedByDescending { it.size }.map { it.first() }
    }
    val state = combine(store.lists, store.dao.everyItem(), store.aisles, graph.settings.settings, past) { lists, items, aisles, s, past ->
        val open = lists.filter { !it.archived }
        val list = open.firstOrNull { it.id == s.currentList } ?: open.firstOrNull()
        val mine = items.filter { it.listId == list?.id }
        val live = lists.map { it.id }.toSet()
        ListUi(list, open, mine, aisles, totals(mine), items.filter { it.listId in live }, past)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun qty(item: Item, qty: Double) = graph.launch { store.updateItem(item.id) { it.copy(qty = qty) } }
    fun delete(item: Item) = graph.launch {
        store.deleteItem(item.id)
        graph.say(Words(R.string.item_deleted, item.name), R.string.undo) { store.restoreItem(item.id) }
    }

    fun add(item: Item) = graph.launch {
        val added = store.addItem(item)
        graph.say(if (added.before == null) Words(R.string.item_added, item.name) else Words(R.string.item_added_more, item.name), R.string.undo) { store.undoAdd(added) }
    }

    fun sort(list: ShopList, by: String) = graph.launch {
        // "My own order" starts from what is on screen now.
        if (by == ShopList.SORT_OWN) store.reorder(sorted(store.dao.itemsNow(list.id), list.sort, store.aisles.first()).map { it.id })
        store.updateList(list.id) { it.copy(sort = by) }
    }

    fun reorder(ids: List<String>) = graph.launch { store.reorder(ids) }
    fun start(list: ShopList, then: () -> Unit) = viewModelScope.launch { store.startShopping(list.id); then() }

    companion object {
        fun sorted(items: List<Item>, by: String, aisles: List<Aisle>): List<Item> = when (by) {
            ShopList.SORT_NAME -> items.sortedBy { nameKey(it.name) }
            ShopList.SORT_RECENT -> items.sortedByDescending { it.createdAt }
            ShopList.SORT_AISLE -> byAisle(items, aisles).flatMap { it.items }
            else -> items.sortedBy { it.position }
        }
    }
}

/** What opens over the list. */
private enum class Open { NONE, ADD, MENU, SORT, SHARE }

@Composable
fun ListScreen(vm: ListVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val sync by vm.graph.syncStatus.collectAsStateWithLifecycle(SyncStatus())
    val query by vm.query.collectAsState()
    var open by rememberSaveable { mutableStateOf(Open.NONE) }
    val askedToAdd by vm.graph.openAdd.collectAsState()
    LaunchedEffect(askedToAdd) { if (askedToAdd) { open = Open.ADD; vm.graph.openAdd.value = false } }
    val u = ui ?: return Screen(bottom = { NavBar(Tab.LIST, tab) }) {}
    val list = u.list
    Screen(
        header = { ListHeader(u, sync, query, { vm.query.value = it }, { go("lists") }, { open = Open.MENU }, { go("settings/sync") }) },
        bottom = {
            if (list != null) {
                Line()
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Btn(stringResource(R.string.add_item), { open = Open.ADD }, Modifier.weight(.45f), Look.SOFT, R.drawable.ic_plus)
                    if (u.items.isNotEmpty()) Btn(stringResource(if (list.shoppingSince != null) R.string.keep_shopping else R.string.start_shopping), { vm.start(list) { go("shop/${list.id}") } }, Modifier.weight(.55f))
                }
            }
            NavBar(Tab.LIST, tab)
        },
        overlay = when {
            open == Open.NONE || list == null -> null
            else -> { {
                val close = { open = Open.NONE }
                when (open) {
                    Open.ADD -> AddSheet(u.aisles, u.past, close) { form, name, again -> vm.add(form.toItem(list.id, name)); if (!again) close() }
                    Open.MENU -> MenuSheet(u, list, close, { open = Open.SORT }, { open = Open.SHARE }, go)
                    Open.SORT -> SortSheet(list, close) { vm.sort(list, it); close() }
                    else -> ShareSheet(list, u.items, u.aisles, close)
                }
            } }
        },
    ) {
        when {
            list == null -> Empty(stringResource(R.string.no_lists), stringResource(R.string.no_lists_help), listOf(R.drawable.art_milk, R.drawable.art_bread, R.drawable.art_eggs), action = stringResource(R.string.make_list), onAction = { go("lists?new=true") })
            query != null -> Found(u, query.orEmpty(), go)
            u.items.isEmpty() -> Empty(stringResource(R.string.empty_list), stringResource(R.string.empty_list_help), listOf(R.drawable.art_bananas, R.drawable.art_milk, R.drawable.art_bread))
            else -> Items(vm, u, list, go)
        }
    }
}

@Composable
private fun ColumnScope.ListHeader(u: ListUi, sync: SyncStatus, query: String?, onQuery: (String?) -> Unit, onLists: () -> Unit, onMenu: () -> Unit, onSync: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Wordmark()
        SyncLabel(sync, onSync)
    }
    val list = u.list ?: return
    if (query != null) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
            Field(stringResource(R.string.search_lists), query, onQuery, Modifier.weight(1f).focusRequester(focus), max = MAX_NAME, ime = ImeAction.Search)
            IconBtn(R.drawable.ic_close, stringResource(R.string.stop_search), { onQuery(null) }, Modifier.padding(bottom = 4.dp))
        }
        return
    }
    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val change = stringResource(R.string.change_list)
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = change, role = Role.Button, onClick = onLists).semantics(mergeDescendants = true) { heading() },
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Text(list.name, style = Type.big, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
            Icon(painterResource(R.drawable.ic_down), null, tint = p.muted, modifier = Modifier.size(24.dp))
        }
        IconBtn(R.drawable.ic_search, stringResource(R.string.search), { onQuery("") })
        IconBtn(R.drawable.ic_more, stringResource(R.string.list_menu), onMenu)
    }
    val count = pluralStringResource(R.plurals.things_to_buy, u.items.size, u.items.size)
    if (u.items.isNotEmpty()) Text(
        if (u.totals.estimate > 0) stringResource(R.string.things_and_cost, count, money(u.totals.estimate)) else count,
        style = Type.section.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = p.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
    )
    BudgetNotice(u.totals.estimate, list, estimated = true)
}

/** Nothing while spending is fine. A clear message when the limit is close or passed. */
@Composable
fun BudgetNotice(spent: Long, list: ShopList, estimated: Boolean, modifier: Modifier = Modifier.padding(top = 8.dp)) {
    val s = LocalSettings.current
    val limit = list.budget ?: s.budget
    when (budgetState(spent, limit, s.warnAt)) {
        BudgetState.OVER -> Notice(
            stringResource(R.string.over_budget, money(spent - limit!!)), stringResource(if (estimated) R.string.budget_estimate else R.string.budget_actual, money(limit), money(spent)),
            R.drawable.ic_wallet, modifier, red = true,
        )
        BudgetState.NEAR -> Notice(
            stringResource(R.string.near_budget, money(limit!! - spent)), stringResource(if (estimated) R.string.budget_estimate else R.string.budget_actual, money(limit), money(spent)),
            R.drawable.ic_wallet, modifier, warn = true,
        )
        else -> Unit
    }
}

@Composable
fun SyncLabel(s: SyncStatus, onClick: () -> Unit) {
    val p = LocalPalette.current
    val (icon, text) = when {
        !s.signedIn -> R.drawable.ic_phone to stringResource(R.string.saved_phone)
        !s.online -> R.drawable.ic_no_signal to stringResource(R.string.saved_no_signal)
        s.running -> R.drawable.ic_cloud_wait to stringResource(R.string.syncing)
        s.failed || s.refused > 0 -> R.drawable.ic_alert to stringResource(R.string.sync_problem)
        s.waiting > 0 || s.lastSync == null -> R.drawable.ic_cloud_wait to stringResource(R.string.saved_will_sync)
        else -> R.drawable.ic_cloud_done to stringResource(R.string.saved_synced)
    }
    Row(
        Modifier.heightIn(min = 48.dp).clickable(onClickLabel = stringResource(R.string.open_sync), onClick = onClick),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = p.muted, modifier = Modifier.size(20.dp))
        Text(text, style = Type.tiny.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)), color = p.muted)
    }
}

/** Under the name: what it costs, and what to look for. */
@Composable
fun itemUnder(i: Item): String {
    val cost = i.price?.let { money(lineTotal(i.qty, i.measure, it)) }
    return listOfNotNull(cost, i.brand, i.note).joinToString(" · ")
}

@Composable
private fun Items(vm: ListVm, u: ListUi, list: ShopList, go: (String) -> Unit) {
    var opened by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val moves = rememberCoroutineScope()
    val drag = remember { DragState(listState, moves) }
    val own = list.sort == ShopList.SORT_OWN
    var order by remember(u.items, list.sort) { mutableStateOf(ListVm.sorted(u.items, list.sort, u.aisles)) }
    val groups = if (list.sort == ShopList.SORT_AISLE) byAisle(u.items, u.aisles) else listOf(Group("all", null, null, order))
    val other = stringResource(R.string.aisle_other)
    val icons = remember(u.aisles) { u.aisles.associate { it.id to it.icon } }
    LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(bottom = 20.dp, top = if (list.sort == ShopList.SORT_AISLE) 0.dp else 12.dp)) {
        top()
        for (g in groups) {
            if (list.sort == ShopList.SORT_AISLE) item(key = "head-" + g.key) { SectionHead(g.title ?: other) }
            items(g.items, key = { it.id }, contentType = { DragState.ROW }) { i ->
                val moving = drag.key == i.id
                val up = stringResource(R.string.move_up); val down = stringResource(R.string.move_down)
                val edit = stringResource(R.string.edit)
                val n = order.indexOfFirst { it.id == i.id }
                fun move(by: Int): Boolean {
                    val ids = order.map { it.id }.toMutableList()
                    if (n + by !in ids.indices) return false
                    ids.add(n + by, ids.removeAt(n)); vm.reorder(ids); return true
                }
                SwipeRow(
                    opened == i.id, { opened = if (it) i.id else null }, editDelete({ go("item/${i.id}") }, { vm.delete(i) }),
                    Modifier.zIndex(if (moving) 1f else 0f).graphicsLayer { translationY = if (moving) drag.shift else 0f; shadowElevation = if (moving) 12f else 0f },
                ) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 88.dp).clickable(onClickLabel = edit) { if (opened != null) opened = null else go("item/${i.id}") }
                            .semantics {
                                if (own) customActions = listOf(CustomAccessibilityAction(up) { move(-1) }, CustomAccessibilityAction(down) { move(1) })
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) { TileAndName(i.name, icons[i.aisle], i.photo, itemUnder(i)) }
                    Stepper(
                        qtyText(i.qty), amount(i.qty, i.measure), { vm.qty(i, stepDown(i.qty, i.measure)) }, { vm.qty(i, stepUp(i.qty, i.measure)) }, canStepDown(i.qty, i.measure),
                        stringResource(R.string.less_of, i.name), stringResource(R.string.more_named, i.name), Modifier.padding(end = 4.dp), unitShort(i.measure),
                    )
                    if (own) DragHandle(drag, i.id, i.name, { a, b -> order = order.swapped(a, b) { it.id } }, { vm.reorder(order.map { it.id }) })
                }
            }
        }
    }
}

/** Search looks through every list, not only the open one. */
@Composable
private fun Found(u: ListUi, query: String, go: (String) -> Unit) {
    val key = nameKey(query)
    val found = if (key.isEmpty()) emptyList() else u.everything.filter { key in nameKey(it.name) || key in nameKey(it.brand.orEmpty()) || key in nameKey(it.note.orEmpty()) }
    val icons = u.aisles.associate { it.id to it.icon }
    val p = LocalPalette.current
    if (key.isEmpty() || found.isEmpty()) return Text(
        if (key.isEmpty()) stringResource(R.string.search_help) else stringResource(R.string.search_none, query.trim()), style = Type.lead, color = p.muted, modifier = Modifier.padding(16.dp),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        for (l in u.lists) {
            val mine = found.filter { it.listId == l.id }
            if (mine.isEmpty()) continue
            item(key = "head-" + l.id) { SectionHead(l.name, end = mine.size.toString()) }
            items(mine, key = { it.id }) { i ->
                Row(Modifier.fillMaxWidth().heightIn(min = 88.dp).clickable { go("item/${i.id}") }, verticalAlignment = Alignment.CenterVertically) {
                    TileAndName(i.name, icons[i.aisle], i.photo, itemUnder(i))
                    Text(amount(i.qty, i.measure), style = Type.small, color = p.muted, modifier = Modifier.padding(end = 16.dp))
                }
            }
        }
    }
}

// ---- Sheets ----

/** Adding an item. A name is enough; a whole line such as "2 kg rice 110" works too. */
@Composable
fun BoxScope.AddSheet(aisles: List<Aisle>, past: List<Past>, onClose: () -> Unit, onAdd: (ItemForm, String, Boolean) -> Unit) {
    val s = LocalSettings.current
    val p = LocalPalette.current
    var f by rememberItemForm(Unit, ItemForm(unit = s.defaultUnit))
    val picker = rememberPhotoPicker { f = f.copy(photo = it) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val quick = f.quick
    val name = if (f.isLine) quick!!.name else f.text.trim()
    val ready = name.isNotEmpty() && f.amount != null && !f.badPrice
    fun add(again: Boolean) {
        if (!ready) return
        onAdd(f, name, again)
        if (again) f = ItemForm(unit = s.defaultUnit, more = f.more)
    }
    Sheet(stringResource(R.string.add_item), onClose, footer = { Btn(stringResource(R.string.add_to_list), { add(false) }, enabled = ready) }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(
                stringResource(R.string.name), f.text, { f = f.typed(it, s.defaultUnit) }, Modifier.focusRequester(focus), hint = stringResource(R.string.need_what), max = MAX_NAME, counter = true,
                ime = ImeAction.Done, onDone = { add(true) },
                help = if (f.isLine) stringResource(R.string.reads_as, listOfNotNull(amount(f.amount ?: 1.0, f.measure), name, f.cents?.let { priceEach(it, f.measure) }).joinToString(", "))
                else stringResource(R.string.quick_help),
            )
            val key = nameKey(name)
            val ideas = past.filter { key.isEmpty() || (key in nameKey(it.name) && nameKey(it.name) != key) }.take(4)
            if (ideas.isNotEmpty() && !f.isLine) Chips(stringResource(if (key.isEmpty()) R.string.often_bought else R.string.bought_before)) {
                for (i in ideas) Chip(i.name, {
                    f = ItemForm(i.name, qtyText(i.qty), i.unit, i.aisle, moneyInput(i.price), i.brand.orEmpty(), "", i.photo ?: f.photo, true, true, true, f.more)
                })
            }
        }
        AislePick(f.aisle, aisles) { f = f.copy(aisle = it, setAisle = true) }
        AmountPick(f.qty, f.unit, { q, un -> f = f.copy(qty = q, unit = un, setQty = true) })
        PhotoRow(name, aisles.firstOrNull { it.id == f.aisle }?.icon, f.photo, picker) { f = f.copy(photo = null) }
        if (f.more) DetailFields(f) { f = it } else LinkBtn(stringResource(R.string.more_details), { f = f.copy(more = true) })
        LinkBtn(stringResource(R.string.add_and_next), { add(true) }, color = if (ready) p.link else p.muted)
    }
    PhotoOverlay(picker)
}

@Composable
private fun BoxScope.MenuSheet(u: ListUi, list: ShopList, onClose: () -> Unit, onSort: () -> Unit, onShare: () -> Unit, go: (String) -> Unit) = Sheet(list.name, onClose) {
    Column {
        OpenRow(stringResource(R.string.sort_by), onSort, icon = R.drawable.ic_sort, value = stringResource(sortName(list.sort)))
        if (u.items.isNotEmpty()) OpenRow(stringResource(R.string.share_list), onShare, icon = R.drawable.ic_share)
        OpenRow(
            stringResource(R.string.edit_list), { onClose(); go("lists?edit=${list.id}") }, icon = R.drawable.ic_edit,
            value = (list.budget ?: LocalSettings.current.budget)?.let { stringResource(R.string.budget_is, money(it)) } ?: stringResource(R.string.budget_none),
        )
        OpenRow(stringResource(R.string.all_lists), { onClose(); go("lists") }, icon = R.drawable.ic_list, value = pluralStringResource(R.plurals.lists_count, u.lists.size, u.lists.size))
        OpenRow(stringResource(R.string.edit_aisles), { onClose(); go("settings/aisles") }, icon = R.drawable.ic_store)
    }
}

fun sortName(by: String) = when (by) {
    ShopList.SORT_OWN -> R.string.sort_own
    ShopList.SORT_NAME -> R.string.sort_name
    ShopList.SORT_RECENT -> R.string.sort_recent
    else -> R.string.sort_aisle
}

@Composable
private fun BoxScope.SortSheet(list: ShopList, onClose: () -> Unit, onPick: (String) -> Unit) = Sheet(stringResource(R.string.sort_by), onClose) {
    Column {
        for (s in ShopList.sorts) ChoiceRow(stringResource(sortName(s)), list.sort == s, { onPick(s) }, if (s == ShopList.SORT_OWN) stringResource(R.string.sort_own_help) else null)
    }
}
