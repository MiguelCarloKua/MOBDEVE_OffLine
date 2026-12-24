package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PantryItem
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.RecipeWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_QTY
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.cleanQty
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.guessAisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.isLow
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.stepUp
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class KitchenUi(val pantry: List<PantryItem>, val recipes: List<RecipeWithLines>, val aisles: List<Aisle>, val lists: List<ShopList>)

class KitchenVm(val graph: Graph, val store: Store) : ViewModel() {
    val state = combine(store.pantry, store.recipes, store.aisles, store.lists) { p, r, a, l -> KitchenUi(p, r, a, l.filter { !it.archived }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun qty(p: PantryItem, qty: Double) = graph.launch { store.updatePantry(p.id) { it.copy(qty = qty) } }
    fun save(p: PantryItem) = graph.launch { store.savePantry(p) }
    fun delete(p: PantryItem) = graph.launch {
        store.deletePantry(p.id)
        graph.say(Words(R.string.item_deleted, p.name), R.string.undo) { store.restorePantry(p.id) }
    }

    /** One of each thing that is running low. What is already on the list is left alone. */
    fun addLow(low: List<PantryItem>, list: ShopList) = graph.launch {
        val there = store.dao.itemsNow(list.id).map { com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey(it.name) }.toSet()
        val missing = low.filter { com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey(it.name) !in there }
        if (missing.isEmpty()) return@launch graph.say(Words(R.string.low_already, list.name))
        val added = missing.map { p -> val m = Measure.of(p.unit); store.addItem(Item("", list.id, p.name, maxOf(m.step, 1.0), p.unit, p.aisle, photo = p.photo)) }
        graph.say(Words.many(R.plurals.added_to_list, listOf(added.size, list.name), added.size), R.string.undo) { store.undoAdds(added) }
    }
}

private const val NEW_ITEM = "+"

@Composable
fun KitchenScreen(vm: KitchenVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var recipes by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val u = ui
    val low = u?.pantry.orEmpty().filter(::isLow)
    val edited = u?.pantry?.firstOrNull { it.id == editing }
    Screen(
        header = {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
                Wordmark()
                Text(stringResource(if (recipes) R.string.recipes else R.string.pantry), style = Type.big, modifier = Modifier.padding(top = 14.dp, bottom = 12.dp).semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.pantry), { recipes = false }, on = !recipes)
                    Chip(stringResource(R.string.recipes), { recipes = true }, on = recipes)
                }
            }
        },
        bottom = {
            Line()
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (recipes) Btn(stringResource(R.string.new_recipe), { go("recipe-edit/new") }, icon = R.drawable.ic_plus)
                else Btn(stringResource(R.string.add_pantry), { editing = NEW_ITEM }, icon = R.drawable.ic_plus)
            }
            NavBar(Tab.KITCHEN, tab)
        },
        overlay = when {
            u == null -> null
            editing == NEW_ITEM || edited != null -> { { PantrySheet(edited, u.aisles, { editing = null }, { vm.save(it); editing = null }) { edited?.let(vm::delete); editing = null } } }
            picking -> { { ListPick(u.lists, { picking = false }) { picking = false; vm.addLow(low, it) } } }
            else -> null
        },
    ) {
        if (u == null) return@Screen
        if (recipes) Recipes(u, go) else Pantry(vm, u, low, { editing = it }) { if (u.lists.size == 1) vm.addLow(low, u.lists.first()) else picking = true }
    }
}

@Composable
private fun Pantry(vm: KitchenVm, u: KitchenUi, low: List<PantryItem>, onEdit: (String) -> Unit, onAddLow: () -> Unit) {
    val p = LocalPalette.current
    val today = LocalDate.now().toEpochDay()
    var opened by remember { mutableStateOf<String?>(null) }
    val icons = remember(u.aisles) { u.aisles.associate { it.id to it.icon } }
    if (u.pantry.isEmpty()) return Empty(stringResource(R.string.pantry_empty), stringResource(R.string.pantry_empty_help), listOf(R.drawable.art_rice, R.drawable.art_pasta, R.drawable.art_oil))
    val groups = listOf(R.string.running_low to low, R.string.enough to u.pantry.filter { !isLow(it) })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        top()
        for ((title, rows) in groups) {
            if (rows.isEmpty()) continue
            item(key = title) { SectionHead(stringResource(title), end = rows.size.toString()) }
            if (title == R.string.running_low && u.lists.isNotEmpty()) item(key = "add-low") {
                Btn(pluralStringResource(R.plurals.add_low, rows.size, rows.size), onAddLow, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Look.SOFT, R.drawable.ic_list)
            }
            items(rows, key = { it.id }) { i ->
                val m = Measure.of(i.unit)
                SwipeRow(opened == i.id, { opened = if (it) i.id else null }, editDelete({ onEdit(i.id) }, { vm.delete(i) })) {
                    Row(Modifier.weight(1f).heightIn(min = 88.dp).clickable(onClickLabel = stringResource(R.string.edit)) { if (opened != null) opened = null else onEdit(i.id) }, verticalAlignment = Alignment.CenterVertically) {
                        val soon = i.expires != null && i.expires <= today + LocalSettings.current.expiryDays
                        TileAndName(i.name, icons[i.aisle], i.photo, i.expires?.let { stringResource(if (it < today) R.string.went_off else R.string.best_before, nearDay(it)) }, warn = soon)
                    }
                    // Zero is allowed here: it means there is none left.
                    Stepper(
                        qtyText(i.qty), if (i.qty == 0.0) stringResource(R.string.none_left) else amount(i.qty, m), { vm.qty(i, cleanQty((i.qty - m.step).coerceAtLeast(0.0))) }, { vm.qty(i, stepUp(i.qty, m)) }, i.qty > 0,
                        stringResource(R.string.less_of, i.name), stringResource(R.string.more_named, i.name), Modifier.padding(end = 4.dp), unitShort(m),
                    )
                }
            }
        }
        item { Text(stringResource(R.string.low_explained), style = Type.small, color = p.muted, modifier = Modifier.padding(16.dp)) }
    }
}

@Composable
private fun BoxScope.PantrySheet(old: PantryItem?, aisles: List<Aisle>, onClose: () -> Unit, onSave: (PantryItem) -> Unit, onDelete: () -> Unit) {
    val s = LocalSettings.current
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var qty by rememberSaveable { mutableStateOf(qtyText(old?.qty ?: 1.0)) }
    var unit by rememberSaveable { mutableStateOf(old?.unit ?: s.defaultUnit) }
    var aisle by rememberSaveable { mutableStateOf(old?.aisle ?: "other") }
    var setAisle by rememberSaveable { mutableStateOf(old != null) }
    var low by rememberSaveable { mutableStateOf(qtyText(old?.lowAt ?: Measure.of(s.defaultUnit).step)) }
    var date by rememberSaveable { mutableStateOf(DateText.of(old?.expires?.let(LocalDate::ofEpochDay)).write()) }
    val typed = DateText.read(date)
    val q = qty.toDoubleOrNull()?.takeIf { it in 0.0..MAX_QTY }
    val l = low.toDoubleOrNull()?.takeIf { it in 0.0..MAX_QTY }
    val badDate = !typed.empty && typed.date == null && typed.year.length == 4
    val ready = name.isNotBlank() && q != null && l != null && (typed.empty || typed.date != null)
    val m = Measure.of(unit)
    Sheet(stringResource(if (old == null) R.string.add_pantry else R.string.edit_pantry), onClose, footer = {
        Btn(stringResource(if (old == null) R.string.add_pantry else R.string.save_changes), {
            onSave((old ?: PantryItem("", "")).copy(name = name, qty = q!!, unit = unit, aisle = aisle, lowAt = l!!, expires = typed.date?.toEpochDay()))
        }, enabled = ready)
        if (old != null) Btn(stringResource(R.string.delete_item), onDelete, look = Look.RED, icon = R.drawable.ic_trash)
    }) {
        Field(stringResource(R.string.name), name, { name = it; if (!setAisle) aisle = guessAisle(it) }, max = MAX_NAME, counter = true, hint = stringResource(R.string.pantry_hint))
        AmountPick(qty, unit, { a, b ->
            // The "low" amount follows the unit, or 1 kilo would become 1 gram.
            if (b != unit) low = l?.let { com.kua.miguel.mobdeve.s11.argamosakuamp.domain.convert(it, m, Measure.of(b)) }?.let(::qtyText) ?: qtyText(Measure.of(b).step)
            qty = a; unit = b
        })
        Field(
            stringResource(R.string.low_at), low, { low = it }, max = 8, keyboard = KeyboardType.Decimal, prefix = null,
            error = if (l == null) stringResource(R.string.bad_low) else null, help = l?.let { stringResource(R.string.low_at_help, amount(it, m)) },
        )
        DateField(stringResource(R.string.best_before_optional), typed, { date = it.write() }, error = if (badDate) stringResource(R.string.bad_date) else null, help = stringResource(R.string.date_help))
        AislePick(aisle, aisles) { aisle = it; setAisle = true }
    }
}

@Composable
private fun Recipes(u: KitchenUi, go: (String) -> Unit) {
    val p = LocalPalette.current
    if (u.recipes.isEmpty()) return Empty(stringResource(R.string.recipes_empty), stringResource(R.string.recipes_empty_help), listOf(R.drawable.art_eggs, R.drawable.art_pasta, R.drawable.art_mangoes))
    val icons = u.aisles.associate { it.id to it.icon }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp, top = 6.dp)) {
        top()
        items(u.recipes, key = { it.recipe.id }) { r ->
            Row(Modifier.fillMaxWidth().heightIn(min = 88.dp).clickable(role = Role.Button) { go("recipe/${r.recipe.id}") }, verticalAlignment = Alignment.CenterVertically) {
                // The first thing in it that we have a drawing of stands for the recipe.
                val face = r.lines.firstOrNull { com.kua.miguel.mobdeve.s11.argamosakuamp.domain.artFor(it.name) != null } ?: r.lines.firstOrNull()
                Tile(face?.name ?: r.recipe.name, face?.let { icons[it.aisle] }, null, Modifier.size(88.dp))
                Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(r.recipe.name, style = Type.item)
                    Text(
                        stringResource(R.string.trip_when, pluralStringResource(R.plurals.serves, r.recipe.servings, r.recipe.servings), pluralStringResource(R.plurals.ingredients_count, r.lines.size, r.lines.size)),
                        style = Type.small, color = p.muted,
                    )
                }
                Icon(painterResource(R.drawable.ic_chevron), null, Modifier.padding(end = 16.dp).size(22.dp))
            }
        }
    }
}
