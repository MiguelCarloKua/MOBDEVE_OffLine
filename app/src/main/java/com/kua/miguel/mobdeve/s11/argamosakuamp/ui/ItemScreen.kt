package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.PricePoint
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.pricePoints
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ItemUi(val aisles: List<Aisle>, val lists: List<ShopList>, val prices: List<PricePoint>)

class ItemVm(val graph: Graph, val store: Store, val id: String) : ViewModel() {
    suspend fun load(): Item? = store.dao.item(id)?.takeIf { !it.deleted }
    val state = combine(store.aisles, store.lists, store.trips) { a, l, t -> ItemUi(a, l.filter { !it.archived }, pricePoints(t)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun save(f: ItemForm, listId: String, then: () -> Unit) = viewModelScope.launch {
        store.updateItem(id) { old ->
            val n = f.toItem(listId, f.text)
            old.copy(listId = listId, name = n.name, qty = n.qty, unit = n.unit, aisle = n.aisle, note = n.note, brand = n.brand, price = n.price, photo = n.photo)
        }
        then()
    }

    fun delete(name: String, then: () -> Unit) {
        graph.launch {
            store.deleteItem(id)
            graph.say(Words(R.string.item_deleted, name), R.string.undo) { store.restoreItem(id) }
        }
        then()
    }
}

@Composable
fun ItemScreen(vm: ItemVm, back: () -> Unit, go: (String) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val loaded by produceState<Item?>(null) { value = vm.load(); if (value == null) back() }
    val item = loaded
    val u = ui
    if (item == null || u == null) return Screen {}
    val start = ItemForm.of(item)
    var f by rememberItemForm(item.id, start)
    var listId by rememberSaveable { mutableStateOf(item.listId) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val picker = rememberPhotoPicker { f = f.copy(photo = it) }
    val changed = f != start || listId != item.listId
    val leave = { if (changed) leaving = true else back() }
    BackHandler(onBack = leave)
    val ready = f.text.isNotBlank() && f.amount != null && !f.badPrice
    val p = LocalPalette.current
    Screen(
        bottom = { BottomBar { Btn(stringResource(R.string.save_changes), { vm.save(f, listId, back) }, enabled = ready) } },
        overlay = when {
            picker.waiting != null -> { { PhotoOverlay(picker) } }
            leaving -> { { Ask(stringResource(R.string.leave_title), stringResource(R.string.leave_text), stringResource(R.string.leave_yes), back, { leaving = false }, no = stringResource(R.string.leave_no)) } }
            else -> null
        },
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())) {
            Box {
                Tile(f.text, u.aisles.firstOrNull { it.id == f.aisle }?.icon, f.photo, Modifier.fillMaxWidth().height(if (f.photo == null && com.kua.miguel.mobdeve.s11.argamosakuamp.domain.artFor(f.text) == null) 220.dp else 300.dp), max = 1080)
                Box(Modifier.padding(12.dp).background(p.bg, RoundedCornerShape(12.dp))) { IconBtn(R.drawable.ic_back, stringResource(R.string.back), leave) }
                Chip(stringResource(if (f.photo == null) R.string.add_photo else R.string.change_photo), picker.gallery, Modifier.align(Alignment.BottomEnd).padding(12.dp), icon = R.drawable.ic_gallery)
                Chip(stringResource(R.string.camera), picker.camera, Modifier.align(Alignment.BottomStart).padding(12.dp), icon = R.drawable.ic_camera)
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), Arrangement.spacedBy(18.dp)) {
                Field(stringResource(R.string.name), f.text, { f = f.copy(text = it) }, max = MAX_NAME, counter = true, capital = KeyboardCapitalization.Sentences, error = if (f.text.isBlank()) stringResource(R.string.need_name) else null)
                AislePick(f.aisle, u.aisles) { f = f.copy(aisle = it) }
                AmountPick(f.qty, f.unit, { q, un -> f = f.copy(qty = q, unit = un) }) {
                    Btn(stringResource(R.string.delete_item), { vm.delete(item.name, back) }, look = Look.RED, icon = R.drawable.ic_trash, wide = false, modifier = Modifier.align(Alignment.End))
                }
                DetailFields(f) { f = it }
                val last = u.prices.firstOrNull { nameKey(it.name) == nameKey(item.name) }
                if (last != null) OpenRow(
                    stringResource(R.string.price_history), { go("price/${android.net.Uri.encode(last.name)}") }, icon = R.drawable.ic_tag,
                    value = listOfNotNull(priceEach(last.each, last.measure), last.store, shortDay(last.at)).joinToString(", "),
                )
                if (f.photo != null) OpenRow(stringResource(R.string.remove_photo), { f = f.copy(photo = null) }, icon = R.drawable.ic_trash, chevron = false)
                if (u.lists.size > 1) Chips(stringResource(R.string.on_list)) { for (l in u.lists) Chip(l.name, { listId = l.id }, on = l.id == listId) }
            }
        }
    }
}
