package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Aisles
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.artFor
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.canStepDown
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.guessAisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.moneyInput
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseMoney
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.parseQuickAdd
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.stepDown
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.stepUp
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_QTY

/** What is typed about one item. [setX] marks what the person chose, so guesses never overwrite it. */
data class ItemForm(
    val text: String = "", val qty: String = "1", val unit: String = "pc", val aisle: String = Aisles.OTHER, val price: String = "", val brand: String = "",
    val note: String = "", val photo: String? = null, val setAisle: Boolean = false, val setQty: Boolean = false, val setPrice: Boolean = false, val more: Boolean = false,
) {
    val measure get() = Measure.of(unit)
    val amount: Double? get() = qty.trim().toDoubleOrNull()?.takeIf { it > 0 && it <= MAX_QTY }
    val cents: Long? get() = parseMoney(price)
    val badPrice get() = price.isNotBlank() && cents == null
    /** Read as one line, such as "2 kg rice 110". */
    val quick get() = parseQuickAdd(text, Measure.of(unit))
    val isLine get() = quick?.let { it.hasQty || it.price != null } == true

    /** New text in the name field, when adding: fills in what the line says and guesses the aisle. */
    fun typed(t: String, defaultUnit: String): ItemForm {
        val q = parseQuickAdd(t, Measure.of(defaultUnit))
        return copy(
            text = t, aisle = if (setAisle || q == null) aisle else guessAisle(q.name),
            qty = if (setQty) qty else qtyText(q?.qty ?: 1.0), unit = if (setQty) unit else (q?.measure?.code ?: defaultUnit),
            price = if (setPrice) price else moneyInput(q?.price),
        )
    }

    fun toItem(listId: String, name: String) = Item(
        "", listId, name.trim(), amount ?: 1.0, unit, aisle, note.trim().ifEmpty { null }, brand.trim().ifEmpty { null }, cents, photo = photo,
    )

    companion object {
        fun of(i: Item) = ItemForm(i.name, qtyText(i.qty), i.unit, i.aisle, moneyInput(i.price), i.brand.orEmpty(), i.note.orEmpty(), i.photo, true, true, true, true)
        val Saver = listSaver<ItemForm, Any?>(
            { listOf(it.text, it.qty, it.unit, it.aisle, it.price, it.brand, it.note, it.photo, it.setAisle, it.setQty, it.setPrice, it.more) },
            { ItemForm(it[0] as String, it[1] as String, it[2] as String, it[3] as String, it[4] as String, it[5] as String, it[6] as String, it[7] as String?, it[8] as Boolean, it[9] as Boolean, it[10] as Boolean, it[11] as Boolean) },
        )
    }
}

@Composable
fun rememberItemForm(key: Any?, start: ItemForm) = rememberSaveable(key, stateSaver = ItemForm.Saver) { mutableStateOf(start) }

@Composable
fun aisleName(id: String, aisles: List<Aisle>): String = aisles.firstOrNull { it.id == id }?.name ?: stringResource(R.string.aisle_other)

@Composable
fun AislePick(aisle: String, aisles: List<Aisle>, onPick: (String) -> Unit) = Chips(stringResource(R.string.aisle)) {
    val known = aisles.any { it.id == aisle }
    for (a in aisles) Chip(a.name, { onPick(a.id) }, on = a.id == aisle)
    Chip(stringResource(R.string.aisle_other), { onPick(Aisles.OTHER) }, on = !known)
}

/** Amount with minus and plus, or typed; and the unit it is in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmountPick(qty: String, unit: String, onChange: (String, String) -> Unit, trailing: @Composable () -> Unit = {}) {
    val m = Measure.of(unit)
    val q = qty.toDoubleOrNull()?.takeIf { it > 0 && it <= MAX_QTY }
    var typing by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (typing) Field(
                    stringResource(R.string.quantity), qty, { onChange(it.replace(',', '.'), unit) }, Modifier.widthIn(max = 180.dp), max = 8, keyboard = KeyboardType.Decimal,
                    ime = ImeAction.Done, onDone = { if (q != null) typing = false }, error = if (q == null) stringResource(R.string.bad_quantity) else null,
                ) else {
                    Text(stringResource(R.string.quantity), style = Type.label)
                    Stepper(
                        qtyText(q ?: 1.0), amount(q ?: 1.0, m), { onChange(qtyText(stepDown(q ?: 1.0, m)), unit) }, { onChange(qtyText(stepUp(q ?: 1.0, m)), unit) }, canStepDown(q ?: 1.0, m),
                        stringResource(R.string.less), stringResource(R.string.more_of), Modifier.widthIn(min = 148.dp), unitShort(m), boxed = true, onText = { typing = true }, textLabel = stringResource(R.string.type_quantity),
                    )
                }
            }
            trailing()
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (u in Measure.offered(LocalSettings.current.metric, m)) Chip(stringResource(unitName(u)), {
                // Going from 1 piece to grams should not mean one gram.
                val start = if (u.kind != m.kind || q == null) (if (u.step > 1) 100.0 else 1.0).let { d -> if (q != null && u.step <= 1 && m.step <= 1) q else d } else com.kua.miguel.mobdeve.s11.argamosakuamp.domain.convert(q, m, u) ?: q
                onChange(qtyText(start), u.code)
            }, on = u == m)
        }
    }
}

@Composable
fun DetailFields(f: ItemForm, set: (ItemForm) -> Unit) {
    Field(
        stringResource(priceLabel(f.measure)), f.price, { set(f.copy(price = it, setPrice = true)) }, max = 12, keyboard = KeyboardType.Decimal, prefix = LocalSettings.current.currency.symbol,
        error = if (f.badPrice) stringResource(R.string.bad_price) else null,
    )
    Field(stringResource(R.string.brand), f.brand, { set(f.copy(brand = it)) }, max = MAX_NAME)
    Field(stringResource(R.string.note), f.note, { set(f.copy(note = it)) }, max = 200, lines = 2, hint = stringResource(R.string.note_hint))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoRow(name: String, icon: String?, photo: String?, picker: PhotoPicker, onRemove: () -> Unit) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Tile(name, icon, photo, Modifier.size(112.dp).clip(RoundedCornerShape(14.dp)), description = stringResource(if (photo != null) R.string.your_photo else R.string.item_picture))
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Column {
                Text(buildAnnotatedString {
                    append(stringResource(R.string.photo)); append(' ')
                    withStyle(Type.small.copy(fontWeight = FontWeight.Medium, color = p.muted).toSpanStyle()) { append(stringResource(R.string.optional)) }
                }, style = Type.label)
                Text(stringResource(if (photo != null) R.string.photo_good else if (artFor(name) != null) R.string.photo_drawing else R.string.photo_icon), style = Type.small, color = p.muted)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(stringResource(if (photo != null) R.string.retake else R.string.camera), picker.camera, icon = R.drawable.ic_camera)
                Chip(stringResource(R.string.gallery), picker.gallery, icon = R.drawable.ic_gallery)
                if (photo != null) Chip(stringResource(R.string.remove), onRemove, icon = R.drawable.ic_trash, tint = p.red)
            }
        }
    }
}
