package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Kind
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.MAX_NAME
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.PricePoint
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.lastByStore
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.monthOf
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.mostBought
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.nameKey
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.pricePoints
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.spendingByAisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.spendingByMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

data class MoneyUi(val trips: List<TripWithLines>, val aisles: List<Aisle>)

class MoneyVm(val graph: Graph, store: Store) : ViewModel() {
    val query = MutableStateFlow("")
    val state = combine(store.trips, store.aisles) { t, a -> MoneyUi(t, a) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

private fun YearMonth.named(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))

@Composable
fun SpendingScreen(vm: MoneyVm, back: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    val now = monthOf(vm.graph.clock())
    var chosen by rememberSaveable { mutableStateOf(now.toString()) }
    Screen(header = { BackBar(stringResource(R.string.spending), back) }) {
        val u = ui ?: return@Screen
        val months = spendingByMonth(u.trips, now)
        if (u.trips.isEmpty()) return@Screen Empty(stringResource(R.string.no_spending), stringResource(R.string.no_spending_help), listOf(R.drawable.art_rice, R.drawable.art_oil, R.drawable.art_bread))
        val month = months.firstOrNull { it.first.toString() == chosen } ?: months.last()
        val trips = u.trips.filter { monthOf(it.trip.finishedAt) == month.first }
        val parts = spendingByAisle(trips)
        val often = mostBought(u.trips)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(month.first.named("MMMM yyyy"), style = Type.section, color = p.muted)
                    Text(money(month.second), style = Type.big, modifier = Modifier.semantics { heading() })
                    val before = months.firstOrNull { it.first == month.first.minusMonths(1) }?.second ?: 0
                    val trips1 = pluralStringResource(R.plurals.trips_count, trips.size, trips.size)
                    Text(
                        if (before > 0 && month.second != before) stringResource(R.string.trip_when, trips1, stringResource(if (month.second > before) R.string.more_than else R.string.less_than, money(abs(month.second - before)), month.first.minusMonths(1).named("MMMM"))) else trips1,
                        style = Type.body, color = p.muted, modifier = Modifier.padding(top = 4.dp),
                    )
                    MonthBars(months, month.first) { chosen = it.toString() }
                }
            }
            item { SectionHead(stringResource(R.string.by_aisle)) }
            if (parts.isEmpty()) item { Text(stringResource(R.string.no_priced), style = Type.body, color = p.muted, modifier = Modifier.padding(horizontal = 16.dp)) }
            val most = parts.maxOfOrNull { it.second } ?: 1
            items(parts, key = { it.first ?: "rest" }) { (aisle, cents) ->
                val name = if (aisle == null) stringResource(R.string.not_itemised) else aisleName(aisle, u.aisles)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(name, style = Type.section, modifier = Modifier.weight(1f))
                        Text(money(cents), style = Type.section)
                    }
                    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                        val r = CornerRadius(4.dp.toPx())
                        drawRoundRect(p.soft, cornerRadius = r)
                        if (cents > 0) drawRoundRect(p.primary, size = Size(maxOf(size.width * cents / most, 6.dp.toPx()), size.height), cornerRadius = r)
                    }
                }
            }
            if (often.isNotEmpty()) item { SectionHead(stringResource(R.string.most_bought)) }
            items(often, key = { "often-" + it.name }) { o ->
                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
                    val line = u.trips.firstNotNullOfOrNull { t -> t.lines.firstOrNull { nameKey(it.name) == nameKey(o.name) } }
                    Tile(o.name, u.aisles.firstOrNull { it.id == line?.aisle }?.icon, line?.photo, Modifier.size(72.dp))
                    Text(o.name, style = Type.item, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                    Text(pluralStringResource(R.plurals.times, o.trips, o.trips), style = Type.body, color = p.muted, modifier = Modifier.padding(end = 16.dp))
                }
            }
        }
    }
}

/** Six months. Each bar can be tapped, and is read out with its month and amount. */
@Composable
private fun MonthBars(months: List<Pair<YearMonth, Long>>, chosen: YearMonth, onPick: (YearMonth) -> Unit) {
    val p = LocalPalette.current
    val most = months.maxOf { it.second }.coerceAtLeast(1)
    Box(Modifier.fillMaxWidth().padding(top = 18.dp).height(180.dp)) {
        Canvas(Modifier.fillMaxSize().padding(bottom = 36.dp)) {
            val slot = size.width / months.size
            val w = minOf(slot * .62f, 52.dp.toPx())
            months.forEachIndexed { n, (m, cents) ->
                val h = (size.height * cents / most).coerceAtLeast(if (cents > 0) 6.dp.toPx() else 0f)
                val r = 6.dp.toPx()
                val x = slot * n + (slot - w) / 2
                val bar = Path().apply {
                    moveTo(x, size.height); lineTo(x, size.height - h + r); quadraticBezierTo(x, size.height - h, x + r, size.height - h)
                    lineTo(x + w - r, size.height - h); quadraticBezierTo(x + w, size.height - h, x + w, size.height - h + r); lineTo(x + w, size.height); close()
                }
                if (h > 0) drawPath(bar, if (m == chosen) p.primary else p.chipLine)
            }
            drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        Row(Modifier.fillMaxSize()) {
            for ((m, cents) in months) {
                val spoken = stringResource(R.string.trip_when, m.named("MMMM yyyy"), money(cents))
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(m == chosen, role = Role.Tab) { onPick(m) }.semantics { contentDescription = spoken },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Text(
                        m.named("MMM"), style = if (m == chosen) Type.label else Type.small, color = if (m == chosen) p.ink else p.muted, maxLines = 1,
                        modifier = Modifier.padding(bottom = 8.dp).clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

/** The base price written out: "₱110 per kilo". Used to compare packs of different sizes. */
@Composable
fun basePriceText(pt: PricePoint): String = when (pt.measure.kind) {
    Kind.WEIGHT -> if (LocalSettings.current.metric) priceEach(pt.base, Measure.KILO) else priceEach((pt.base * Measure.POUND.base).toLong(), Measure.POUND)
    Kind.VOLUME -> priceEach(pt.base, Measure.LITRE)
    Kind.COUNT -> priceEach(pt.base, Measure.PIECE)
    else -> priceEach(pt.each, pt.measure)
}

@Composable
fun PricesScreen(vm: MoneyVm, back: () -> Unit, go: (String) -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsState()
    val p = LocalPalette.current
    Screen(header = { BackBar(stringResource(R.string.prices), back) }) {
        val u = ui ?: return@Screen
        val all = pricePoints(u.trips).groupBy { nameKey(it.name) }.values.sortedBy { nameKey(it.first().name) }
        if (all.isEmpty()) return@Screen Empty(stringResource(R.string.no_prices), stringResource(R.string.no_prices_help), listOf(R.drawable.art_mangoes, R.drawable.art_eggs, R.drawable.art_rice))
        val found = all.filter { nameKey(query) in nameKey(it.first().name) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Field(stringResource(R.string.search_prices), query, { vm.query.value = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), max = MAX_NAME, ime = ImeAction.Search) }
            if (found.isEmpty()) item { Text(stringResource(R.string.search_none_price, query.trim()), style = Type.lead, color = p.muted, modifier = Modifier.padding(16.dp)) }
            items(found, key = { nameKey(it.first().name) }) { points ->
                val last = points.first()
                val line = u.trips.firstNotNullOfOrNull { t -> t.lines.firstOrNull { nameKey(it.name) == nameKey(last.name) } }
                Row(Modifier.fillMaxWidth().heightIn(min = 88.dp).clickable(role = Role.Button) { go("price/${android.net.Uri.encode(last.name)}") }, verticalAlignment = Alignment.CenterVertically) {
                    TileAndName(last.name, u.aisles.firstOrNull { it.id == line?.aisle }?.icon, line?.photo, listOfNotNull(priceEach(last.each, last.measure), last.store, shortDay(last.at)).joinToString(" · "))
                    Icon(painterResource(R.drawable.ic_chevron), null, Modifier.padding(end = 16.dp).size(22.dp))
                }
            }
        }
    }
}

@Composable
fun PriceScreen(vm: MoneyVm, name: String, back: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    Screen(header = { BackBar(stringResource(R.string.price_history), back) }) {
        val u = ui ?: return@Screen
        val points = pricePoints(u.trips).filter { nameKey(it.name) == nameKey(name) }
        val last = points.firstOrNull() ?: return@Screen Text(stringResource(R.string.search_none_price, name), style = Type.lead, modifier = Modifier.padding(16.dp))
        // Only the same kind of unit can be drawn on one line.
        val same = points.filter { it.measure.kind == last.measure.kind }.reversed()
        val stores = lastByStore(points)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(last.name, style = Type.big, modifier = Modifier.semantics { heading() })
                    Text(stringResource(R.string.last_paid, priceEach(last.each, last.measure)), style = Type.lead, color = p.muted, modifier = Modifier.padding(top = 6.dp))
                    if (same.size > 1) PriceLine(same)
                }
            }
            if (stores.size > 1) {
                item { SectionHead(stringResource(R.string.by_store)) }
                items(stores, key = { "store-" + it.store }) { s ->
                    PriceRow(s.store ?: stringResource(R.string.no_store), shortDay(s.at), basePriceText(s), if (s == stores.first()) stringResource(R.string.cheapest) else null)
                }
            }
            item { SectionHead(stringResource(R.string.every_price)) }
            items(points) { x -> PriceRow(shortDay(x.at), x.store ?: stringResource(R.string.no_store), priceEach(x.each, x.measure), if (basePriceText(x) != priceEach(x.each, x.measure)) basePriceText(x) else null) }
        }
    }
}

@Composable
private fun PriceRow(title: String, under: String, price: String, note: String?) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.section)
            Text(under, style = Type.small, color = p.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(price, style = Type.section)
            if (note != null) Text(note, style = Type.small, color = p.muted)
        }
    }
}

@Composable
private fun PriceLine(points: List<PricePoint>) {
    val p = LocalPalette.current
    val low = points.minOf { it.base }; val high = points.maxOf { it.base }
    val lowest = basePriceText(points.first { it.base == low }); val highest = basePriceText(points.first { it.base == high })
    val spoken = pluralStringResource(R.plurals.price_chart, points.size, points.size, lowest, highest)
    Column(Modifier.padding(top = 18.dp).clearAndSetSemantics { contentDescription = spoken }) {
        Text(stringResource(R.string.highest, highest), style = Type.small, color = p.muted)
        Canvas(Modifier.fillMaxWidth().height(130.dp).padding(vertical = 12.dp, horizontal = 8.dp)) {
            val span = (high - low).coerceAtLeast(1)
            val spots = points.mapIndexed { n, x -> Offset(size.width * n / (points.size - 1), if (high == low) size.height / 2 else size.height * (high - x.base) / span) }
            drawLine(p.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
            drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val path = Path().apply { spots.forEachIndexed { n, o -> if (n == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
            drawPath(path, p.primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (o in spots) { drawCircle(p.bg, 7.dp.toPx(), o); drawCircle(p.primary, 5.dp.toPx(), o) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(stringResource(R.string.lowest, lowest), style = Type.small, color = p.muted)
            Text(shortDay(points.last().at), style = Type.small, color = p.muted)
        }
    }
}
