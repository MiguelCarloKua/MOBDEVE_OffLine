package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.FileRead
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Aisles
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseMoney
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.totals
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ListRow(val list: ShopList, val count: Int, val estimate: Long)

class ListsVm(val graph: Graph, val store: Store) : ViewModel() {
    val state = combine(store.lists, store.dao.everyItem()) { lists, items ->
        val by = items.groupBy { it.listId }
        lists.map { l -> by[l.id].orEmpty().let { ListRow(l, it.size, totals(it).estimate) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun open(id: String, then: () -> Unit) = viewModelScope.launch { graph.settings.change { it.copy(currentList = id) }; then() }
    fun save(id: String?, name: String, color: String, icon: String, budget: Long?, then: () -> Unit) = viewModelScope.launch {
        val saved = store.saveList(id, name, color, icon, budget)
        if (id == null) graph.settings.change { it.copy(currentList = saved) }
        then()
    }

    fun duplicate(l: ShopList, name: String) = graph.launch {
        val id = store.duplicateList(l.id, name) ?: return@launch
        graph.say(Words(R.string.list_copied, name), R.string.undo) { store.deleteList(id) }
    }

    fun archive(l: ShopList, on: Boolean) = graph.launch {
        store.updateList(l.id) { it.copy(archived = on) }
        graph.say(Words(if (on) R.string.list_archived else R.string.list_back, l.name), R.string.undo) { store.updateList(l.id) { it.copy(archived = !on) } }
    }

    fun delete(l: ShopList) = graph.launch {
        store.deleteList(l.id)
        graph.say(Words(R.string.item_deleted, l.name), R.string.undo) { store.restoreList(l.id) }
    }

    fun import(r: FileRead.SharedList) = graph.launch {
        val id = importList(graph, store, r)
        graph.say(Words.many(R.plurals.list_imported, listOf(r.items.size, r.name), r.items.size), R.string.undo) { store.deleteList(id) }
    }
}

@Composable
fun listColor(name: String): Color {
    val dark = LocalPalette.current.dark
    return when (name) {
        "blue" -> if (dark) Color(0xFF24405F) else Color(0xFFBFD3EE)
        "orange" -> if (dark) Color(0xFF5F3C1F) else Color(0xFFF6C7A0)
        "plum" -> if (dark) Color(0xFF443A63) else Color(0xFFD8D2EA)
        "red" -> if (dark) Color(0xFF5F3227) else Color(0xFFF3C3B2)
        "teal" -> if (dark) Color(0xFF1F4A55) else Color(0xFFBFD9E6)
        else -> if (dark) Color(0xFF33492A) else Color(0xFFCFE0B4)
    }
}

private fun colorName(c: String) = when (c) {
    "blue" -> R.string.color_blue
    "orange" -> R.string.color_orange
    "plum" -> R.string.color_plum
    "red" -> R.string.color_red
    "teal" -> R.string.color_teal
    else -> R.string.color_green
}

fun iconName(i: String) = when (i) {
    "fruit" -> R.string.icon_fruit
    "bakery" -> R.string.icon_bread
    "dairy" -> R.string.icon_milk
    "meat" -> R.string.icon_fish
    "pantry" -> R.string.icon_jar
    "frozen" -> R.string.icon_snow
    "drinks" -> R.string.icon_cup
    "home" -> R.string.icon_bottle
    "health" -> R.string.icon_medicine
    "baby" -> R.string.icon_baby
    "pet" -> R.string.icon_paw
    else -> R.string.icon_basket
}

@Composable
fun ListsScreen(vm: ListsVm, startNew: Boolean, startEdit: String?, back: () -> Unit, toList: () -> Unit) {
    val rows by vm.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(if (startNew) NEW else startEdit) }
    var menu by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberImport { r ->
        when (r) {
            is FileRead.SharedList -> vm.import(r)
            is FileRead.Backup -> vm.graph.say(Words(R.string.file_is_backup))
            else -> fileProblem(r)?.let { vm.graph.say(it) }
        }
    }
    val all = rows ?: return Screen(header = { BackBar(stringResource(R.string.my_lists), back) }) {}
    val edited = all.firstOrNull { it.list.id == editing }?.list
    val chosen = all.firstOrNull { it.list.id == menu }?.list
    Screen(
        header = { BackBar(stringResource(R.string.my_lists), back) },
        bottom = { BottomBar { Btn(stringResource(R.string.new_list), { editing = NEW }, icon = R.drawable.ic_plus) } },
        overlay = when {
            editing == NEW || edited != null -> { { ListSheet(edited, { editing = null; if (startEdit != null) back() }) { n, c, i, b -> vm.save(edited?.id, n, c, i, b) { editing = null; if (startEdit != null || edited == null) toList() } } } }
            chosen != null -> { {
                val copy = stringResource(R.string.copy_of, chosen.name).take(MAX_NAME)
                Sheet(chosen.name, { menu = null }) {
                    Column {
                        OpenRow(stringResource(R.string.edit_list), { menu = null; editing = chosen.id }, icon = R.drawable.ic_edit)
                        OpenRow(stringResource(R.string.duplicate), { menu = null; vm.duplicate(chosen, copy) }, icon = R.drawable.ic_copy, chevron = false)
                        OpenRow(stringResource(if (chosen.archived) R.string.unarchive else R.string.archive), { menu = null; vm.archive(chosen, !chosen.archived) }, icon = R.drawable.ic_archive, chevron = false)
                        OpenRow(stringResource(R.string.delete_list), { menu = null; vm.delete(chosen) }, icon = R.drawable.ic_trash, red = true, chevron = false)
                    }
                }
            } }
            else -> null
        },
    ) {
        val (old, now) = all.partition { it.list.archived }
        val archived = stringResource(R.string.archived)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            top()
            items(now, key = { it.list.id }) { ListLine(it, { vm.open(it.list.id, toList) }) { menu = it.list.id } }
            item(key = "import") {
                OpenRow(stringResource(R.string.import_list), pick, Modifier.padding(horizontal = 16.dp), R.drawable.ic_download, stringResource(R.string.import_list_help))
            }
            if (old.isNotEmpty()) item(key = "old") { SectionHead(archived) }
            items(old, key = { it.list.id }) { ListLine(it, { menu = it.list.id }) { menu = it.list.id } }
        }
    }
}

private const val NEW = "+"

@Composable
private fun ListLine(r: ListRow, onOpen: () -> Unit, onMenu: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 88.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 88.dp).clickable(role = Role.Button, onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(88.dp).background(listColor(r.list.color)), contentAlignment = Alignment.Center) {
                Icon(painterResource(aisleRes(r.list.icon)), null, Modifier.size(88.dp), tint = if (p.dark) p.ink else p.tileInk)
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(r.list.name, style = Type.item)
                val count = pluralStringResource(R.plurals.items_count, r.count, r.count)
                Text(
                    if (r.list.shoppingSince != null) stringResource(R.string.shopping_now, count) else if (r.estimate > 0) stringResource(R.string.things_and_cost, count, money(r.estimate)) else count,
                    style = Type.small, color = p.muted,
                )
            }
        }
        IconBtn(R.drawable.ic_more, stringResource(R.string.options_for, r.list.name), onMenu, Modifier.padding(end = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.ListSheet(list: ShopList?, onClose: () -> Unit, onSave: (String, String, String, Long?) -> Unit) {
    val p = LocalPalette.current
    val s = LocalSettings.current
    var name by rememberSaveable { mutableStateOf(list?.name.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(list?.color ?: "green") }
    var icon by rememberSaveable { mutableStateOf(list?.icon ?: Aisles.OTHER) }
    var budget by rememberSaveable { mutableStateOf(moneyInput(list?.budget)) }
    val cents = parseMoney(budget)
    val bad = budget.isNotBlank() && cents == null
    Sheet(stringResource(if (list == null) R.string.new_list else R.string.edit_list), onClose, footer = {
        Btn(stringResource(if (list == null) R.string.make_list else R.string.save_changes), { onSave(name, color, icon, cents) }, enabled = name.isNotBlank() && !bad)
    }) {
        Field(stringResource(R.string.name), name, { name = it }, max = MAX_NAME, counter = true, hint = stringResource(R.string.list_hint))
        Field(
            stringResource(R.string.budget), budget, { budget = it }, max = 12, keyboard = KeyboardType.Decimal, prefix = s.currency.symbol,
            error = if (bad) stringResource(R.string.bad_price) else null,
            help = s.budget?.let { stringResource(R.string.budget_default_help, money(it)) } ?: stringResource(R.string.budget_help),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.color), style = Type.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in ShopList.colors) {
                    val label = stringResource(colorName(c))
                    Box(
                        Modifier.size(52.dp).background(listColor(c), RoundedCornerShape(12.dp)).border(if (c == color) 3.dp else 0.dp, if (c == color) p.primary else Color.Transparent, RoundedCornerShape(12.dp))
                            .selectable(c == color, role = Role.RadioButton) { color = c }.semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) { if (c == color) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(26.dp), tint = p.ink) }
                }
            }
        }
        IconPick(icon) { icon = it }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconPick(icon: String, onPick: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val p = LocalPalette.current
    Text(stringResource(R.string.icon), style = Type.label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in Aisles.icons) {
            val label = stringResource(iconName(i))
            Box(
                Modifier.size(52.dp).background(p.tile, RoundedCornerShape(12.dp)).border(if (i == icon) 3.dp else 0.dp, if (i == icon) p.primary else Color.Transparent, RoundedCornerShape(12.dp))
                    .selectable(i == icon, role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(aisleRes(i)), null, Modifier.size(52.dp), tint = p.tileInk) }
        }
    }
}
