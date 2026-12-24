package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.MAX_LINES
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PantryItem
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Recipe
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.RecipeLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.RecipeWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Needed
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.guessAisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.needed
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseQuickAdd
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RecipeUi(val recipe: RecipeWithLines?, val pantry: List<PantryItem>, val lists: List<ShopList>)

class RecipeVm(val graph: Graph, val store: Store, val id: String?) : ViewModel() {
    val state = combine(store.recipes, store.pantry, store.lists) { r, p, l -> RecipeUi(r.firstOrNull { it.recipe.id == id }, p, l.filter { !it.archived }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun add(needed: List<Needed>, list: ShopList) = graph.launch {
        val added = needed.filter { it.need > 0 }.map { n -> store.addItem(Item("", list.id, n.line.name, n.need, n.line.unit, n.line.aisle)) }
        graph.say(Words.many(R.plurals.added_to_list, listOf(added.size, list.name), added.size), R.string.undo) { store.undoAdds(added) }
    }

    fun delete(name: String, then: () -> Unit) {
        val r = id ?: return
        graph.launch {
            store.deleteRecipe(r)
            graph.say(Words(R.string.item_deleted, name), R.string.undo) { store.restoreRecipe(r) }
        }
        then()
    }

    fun save(name: String, servings: Int, method: String, lines: List<RecipeLine>, then: (String) -> Unit) = viewModelScope.launch {
        then(store.saveRecipe(Recipe(id.orEmpty(), name, servings, method.trim().ifEmpty { null }, state.value?.recipe?.updatedAt ?: 0), lines))
    }
}

@Composable
fun RecipeScreen(vm: RecipeVm, back: () -> Unit, go: (String) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    val u = ui; val r = u?.recipe
    if (u == null || r == null) return Screen(header = { BackBar(stringResource(R.string.recipe), back) }) {}
    var servings by rememberSaveable(r.recipe.servings) { mutableIntStateOf(r.recipe.servings) }
    var usePantry by rememberSaveable { mutableStateOf(true) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val need = needed(r.lines, r.recipe.servings, servings, u.pantry, usePantry)
    val buy = need.count { it.need > 0 }
    Screen(
        header = {
            BackBar(stringResource(R.string.recipe), back) {
                IconBtn(R.drawable.ic_edit, stringResource(R.string.edit_recipe), { go("recipe-edit/${r.recipe.id}") })
                IconBtn(R.drawable.ic_trash, stringResource(R.string.delete_recipe), { vm.delete(r.recipe.name, back) })
            }
        },
        bottom = {
            BottomBar {
                Btn(
                    if (buy == 0) stringResource(R.string.have_everything) else pluralStringResource(R.plurals.add_ingredients, buy, buy),
                    { if (u.lists.size == 1) vm.add(need, u.lists.first()) else picking = true }, enabled = buy > 0 && u.lists.isNotEmpty(),
                )
            }
        },
        overlay = if (picking) { { ListPick(u.lists, { picking = false }) { picking = false; vm.add(need, it) } } } else null,
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp)) {
            item {
                Text(r.recipe.name, style = Type.big, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp).semantics { heading() })
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(stringResource(R.string.servings), style = Type.section)
                    Stepper(
                        servings.toString(), pluralStringResource(R.plurals.serves, servings, servings), { servings-- }, { if (servings < 99) servings++ }, servings > 1,
                        stringResource(R.string.fewer_servings), stringResource(R.string.more_servings), boxed = true,
                    )
                }
                SwitchRow(stringResource(R.string.skip_pantry), usePantry, { usePantry = it }, Modifier.padding(top = 6.dp), stringResource(R.string.skip_pantry_help))
                Text(stringResource(R.string.ingredients), style = Type.section, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() })
                if (r.lines.isEmpty()) Text(stringResource(R.string.no_ingredients), style = Type.body, color = p.muted)
            }
            items(need, key = { it.line.id }) { n ->
                val m = Measure.of(n.line.unit)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(n.line.name, style = Type.lead.copy(fontWeight = Strong), color = if (n.need == 0.0) p.muted else p.ink)
                        if (n.have > 0) Text(
                            if (n.need == 0.0) stringResource(R.string.have_it) else stringResource(R.string.have_some, amount(n.have, m), amount(n.need, m)), style = Type.small, color = p.muted,
                        )
                    }
                    Text(amount(n.qty, m), style = Type.body, color = p.muted)
                }
                Line()
            }
            r.recipe.method?.let { text ->
                item {
                    Text(stringResource(R.string.method), style = Type.section, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp).semantics { heading() })
                    Text(text, style = Type.lead)
                }
            }
        }
    }
}

/** Ingredients are typed one per line, the same way as adding an item. */
fun readIngredients(text: String): List<RecipeLine> = text.lines().filter { it.isNotBlank() }.take(MAX_LINES).mapNotNull { line ->
    // A number at the end is no price here ("eggs 2" means two eggs).
    val tail = Regex("^(.*\\D)\\s+(\\d+(?:\\.\\d+)?)$").matchEntire(line.trim())
    val q = parseQuickAdd(line) ?: return@mapNotNull null
    val fixed = if (q.price != null && !q.hasQty && tail != null) parseQuickAdd(tail.groupValues[2] + " " + tail.groupValues[1]) ?: q else q
    RecipeLine("", "", fixed.name, fixed.qty, fixed.measure.code, guessAisle(fixed.name))
}

fun writeIngredients(lines: List<RecipeLine>): String = lines.joinToString("\n") { l ->
    qtyText(l.qty) + (if (l.unit == "pc") "" else " " + l.unit) + " " + l.name
}

@Composable
fun RecipeEditScreen(vm: RecipeVm, back: () -> Unit, saved: (String) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val u = ui
    if (u == null || (vm.id != null && u.recipe == null)) return Screen {}
    val old = u.recipe
    val start = old?.let { writeIngredients(it.lines) }.orEmpty()
    var name by rememberSaveable { mutableStateOf(old?.recipe?.name.orEmpty()) }
    var servings by rememberSaveable { mutableIntStateOf(old?.recipe?.servings ?: 4) }
    var text by rememberSaveable { mutableStateOf(start) }
    var method by rememberSaveable { mutableStateOf(old?.recipe?.method.orEmpty()) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val lines = readIngredients(text)
    val changed = name != old?.recipe?.name.orEmpty() || servings != (old?.recipe?.servings ?: 4) || text != start || method != old?.recipe?.method.orEmpty()
    val leave = { if (changed) leaving = true else back() }
    BackHandler(onBack = leave)
    val p = LocalPalette.current
    Screen(
        header = { BackBar(stringResource(if (old == null) R.string.new_recipe else R.string.edit_recipe), leave) },
        bottom = { BottomBar { Btn(stringResource(R.string.save_recipe), { vm.save(name, servings, method, lines, saved) }, enabled = name.isNotBlank() && lines.isNotEmpty()) } },
        overlay = if (leaving) { { Ask(stringResource(R.string.leave_title), stringResource(R.string.leave_text), stringResource(R.string.leave_yes), back, { leaving = false }, no = stringResource(R.string.leave_no)) } } else null,
    ) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(18.dp)) {
            Field(stringResource(R.string.name), name, { name = it }, max = MAX_NAME, counter = true, hint = stringResource(R.string.recipe_hint))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.servings), style = Type.label)
                Stepper(servings.toString(), pluralStringResource(R.plurals.serves, servings, servings), { servings-- }, { if (servings < 99) servings++ }, servings > 1, stringResource(R.string.fewer_servings), stringResource(R.string.more_servings), boxed = true)
            }
            Field(stringResource(R.string.ingredients), text, { text = it }, max = 6000, lines = 5, hint = stringResource(R.string.ingredients_hint), help = stringResource(R.string.ingredients_help))
            if (lines.isNotEmpty()) Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.read_as), style = Type.label)
                for (l in lines) Text(stringResource(R.string.trip_when, l.name, amount(l.qty, Measure.of(l.unit))), style = Type.body, color = p.muted, modifier = Modifier.padding(top = 4.dp))
            }
            Field(stringResource(R.string.method_optional), method, { method = it }, max = 4000, lines = 4, ime = ImeAction.Default)
        }
    }
}
