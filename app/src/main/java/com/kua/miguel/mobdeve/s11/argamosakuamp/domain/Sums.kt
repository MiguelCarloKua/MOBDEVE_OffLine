package com.kua.miguel.mobdeve.s11.argamosakuamp.domain

import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PantryItem
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.RecipeLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripWithLines
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

// ---- One list ----

/** [estimate] covers the whole list, [soFar] only what is ticked. [unpriced] items are in neither. */
data class Totals(val estimate: Long, val soFar: Long, val left: Long, val unpriced: Int, val picked: Int, val count: Int)

fun totals(items: List<Item>): Totals {
    var estimate = 0L; var soFar = 0L; var left = 0L; var unpriced = 0; var picked = 0
    for (i in items) {
        val est = i.price?.let { lineTotal(i.qty, i.measure, it) }
        val real = (i.paid ?: i.price)?.let { lineTotal(i.qty, i.measure, it) }
        estimate += est ?: 0
        when (i.state) {
            Item.PICKED -> { picked++; soFar += real ?: 0; if (real == null) unpriced++ }
            Item.TODO -> { left += real ?: 0; if (real == null) unpriced++ }
        }
    }
    return Totals(estimate, soFar, left, unpriced, picked, items.size)
}

enum class BudgetState { NONE, FINE, NEAR, OVER }

/** [limit] in cents, [warnAt] a percentage of it. */
fun budgetState(spent: Long, limit: Long?, warnAt: Int): BudgetState = when {
    limit == null || limit <= 0 -> BudgetState.NONE
    spent > limit -> BudgetState.OVER
    spent * 100 >= limit * warnAt -> BudgetState.NEAR
    else -> BudgetState.FINE
}

// ---- Past trips ----

fun tripTotal(t: TripWithLines): Long = t.trip.total ?: linesTotal(t.lines)
fun linesTotal(lines: List<TripLine>): Long =
    lines.filter { it.picked }.sumOf { l -> (l.paid ?: l.price)?.let { lineTotal(l.qty, Measure.of(l.unit), it) } ?: 0 }

fun monthOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): YearMonth = YearMonth.from(Instant.ofEpochMilli(millis).atZone(zone))

/** The last [count] months up to [now], oldest first. Months with nothing bought are zero. */
fun spendingByMonth(trips: List<TripWithLines>, now: YearMonth, count: Int = 6, zone: ZoneId = ZoneId.systemDefault()): List<Pair<YearMonth, Long>> {
    val sums = trips.groupBy { monthOf(it.trip.finishedAt, zone) }.mapValues { (_, t) -> t.sumOf(::tripTotal) }
    return (count - 1 downTo 0).map { now.minusMonths(it.toLong()) }.map { it to (sums[it] ?: 0) }
}

/** Priced lines by aisle. What a typed receipt total adds or removes goes under null, so the parts add up to the whole. */
fun spendingByAisle(trips: List<TripWithLines>): List<Pair<String?, Long>> {
    val out = HashMap<String?, Long>()
    for (t in trips) {
        for (l in t.lines) if (l.picked) {
            val cost = (l.paid ?: l.price)?.let { lineTotal(l.qty, Measure.of(l.unit), it) } ?: continue
            out[l.aisle] = (out[l.aisle] ?: 0) + cost
        }
        val rest = tripTotal(t) - linesTotal(t.lines)
        if (rest != 0L) out[null] = (out[null] ?: 0) + rest
    }
    return out.toList().filter { it.second != 0L }.sortedByDescending { it.second }
}

data class Often(val name: String, val trips: Int)

fun mostBought(trips: List<TripWithLines>, count: Int = 8): List<Often> =
    trips.flatMap { t -> t.lines.filter { it.picked }.distinctBy { nameKey(it.name) } }
        .groupBy { nameKey(it.name) }
        .map { (_, l) -> Often(l.first().name, l.size) }
        .sortedWith(compareByDescending<Often> { it.trips }.thenBy { it.name }).take(count)

// ---- Prices ----

/** One price paid. [each] is per priced unit, [base] per piece, kilo or litre so sizes can be compared. */
data class PricePoint(val name: String, val at: Long, val store: String?, val measure: Measure, val each: Long, val base: Long)

/** Newest first. Only prices that were really paid, or confirmed by ticking the item at its estimate. */
fun pricePoints(trips: List<TripWithLines>): List<PricePoint> = trips.sortedByDescending { it.trip.finishedAt }.flatMap { t ->
    t.lines.filter { it.picked }.mapNotNull { l ->
        val each = l.paid ?: l.price ?: return@mapNotNull null
        val m = Measure.of(l.unit)
        PricePoint(l.name, t.trip.finishedAt, t.trip.store, m, each, basePrice(m, each))
    }
}

/** Newest price at each store for one item, cheapest first. Only one kind of unit is compared. */
fun lastByStore(points: List<PricePoint>): List<PricePoint> {
    val kind = points.firstOrNull()?.measure?.kind ?: return emptyList()
    return points.filter { it.measure.kind == kind }.distinctBy { it.store?.let(::nameKey) }.sortedBy { it.base }
}

// ---- Recipes and pantry ----

fun isLow(p: PantryItem): Boolean = p.qty <= p.lowAt

/** Something a recipe needs. [need] is what still has to be bought once [have] is taken off. */
data class Needed(val line: RecipeLine, val qty: Double, val have: Double, val need: Double)

/**
 * Scales a recipe to [servings]. With [usePantry] what is at home is taken off, when the units can be compared.
 * Something in the pantry in a unit that cannot be compared (a "pack" against grams) is not guessed at: it is still bought.
 */
fun needed(lines: List<RecipeLine>, from: Int, servings: Int, pantry: List<PantryItem>, usePantry: Boolean): List<Needed> {
    val home = HashMap<Int, Double>()
    return lines.map { l ->
        val m = Measure.of(l.unit)
        val qty = cleanQty(l.qty * servings / from.coerceAtLeast(1))
        var short = qty
        if (usePantry) pantry.forEachIndexed { i, p ->
            if (nameKey(p.name) == nameKey(l.name) && short > 0) {
                val left = home[i] ?: p.qty
                val inMine = convert(left, Measure.of(p.unit), m) ?: return@forEachIndexed
                val used = minOf(inMine, short)
                short -= used
                home[i] = convert(inMine - used, m, Measure.of(p.unit)) ?: 0.0
            }
        }
        val need = cleanQty(short)
        Needed(l, qty, cleanQty(qty - need), need)
    }
}
