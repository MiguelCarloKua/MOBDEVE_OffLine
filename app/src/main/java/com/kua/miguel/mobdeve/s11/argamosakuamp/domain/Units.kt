package com.kua.miguel.mobdeve.s11.argamosakuamp.domain

import kotlin.math.roundToLong

/** What a unit measures. Prices can only be compared inside one kind. */
enum class Kind { COUNT, WEIGHT, VOLUME, PACK, CAN, BOTTLE, BUNCH, SACK }

enum class UnitSystem { ANY, METRIC, IMPERIAL }

/**
 * A unit an item can be bought in. [code] is what is stored, so it must never change.
 * [base] turns one of this unit into the base of its kind (pieces, kilos, litres).
 */
enum class Measure(
    val code: String,
    val kind: Kind,
    val base: Double,
    val step: Double,
    val system: UnitSystem,
    private vararg val words: String,
) {
    PIECE("pc", Kind.COUNT, 1.0, 1.0, UnitSystem.ANY, "pc", "pcs", "piece", "pieces", "piraso"),
    PACK("pack", Kind.PACK, 1.0, 1.0, UnitSystem.ANY, "pack", "packs", "pk", "pkt", "packet", "packets", "balot"),
    KILO("kg", Kind.WEIGHT, 1.0, 0.5, UnitSystem.METRIC, "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms"),
    GRAM("g", Kind.WEIGHT, 0.001, 50.0, UnitSystem.METRIC, "g", "gr", "gram", "grams"),
    LITRE("l", Kind.VOLUME, 1.0, 0.5, UnitSystem.METRIC, "l", "ltr", "litre", "litres", "liter", "liters"),
    MILLILITRE("ml", Kind.VOLUME, 0.001, 50.0, UnitSystem.METRIC, "ml", "millilitre", "millilitres", "milliliters"),
    POUND("lb", Kind.WEIGHT, 0.45359237, 0.5, UnitSystem.IMPERIAL, "lb", "lbs", "pound", "pounds"),
    OUNCE("oz", Kind.WEIGHT, 0.028349523125, 1.0, UnitSystem.IMPERIAL, "oz", "ounce", "ounces"),
    GALLON("gal", Kind.VOLUME, 3.785411784, 0.5, UnitSystem.IMPERIAL, "gal", "gallon", "gallons"),
    CAN("can", Kind.CAN, 1.0, 1.0, UnitSystem.ANY, "can", "cans", "tin", "tins", "lata"),
    BOTTLE("bottle", Kind.BOTTLE, 1.0, 1.0, UnitSystem.ANY, "bottle", "bottles", "btl", "bote"),
    DOZEN("dozen", Kind.COUNT, 12.0, 1.0, UnitSystem.ANY, "dozen", "doz", "dosena"),
    BUNCH("bunch", Kind.BUNCH, 1.0, 1.0, UnitSystem.ANY, "bunch", "bunches", "tali"),
    SACK("sack", Kind.SACK, 1.0, 1.0, UnitSystem.ANY, "sack", "sacks", "sako");

    /** The unit a price is given in. Nobody prices one gram, so grams use the price per kilo. */
    val priced: Measure
        get() = when (this) {
            GRAM -> KILO
            MILLILITRE -> LITRE
            OUNCE -> POUND
            else -> this
        }

    companion object {
        fun of(code: String?): Measure = entries.firstOrNull { it.code == code } ?: PIECE
        fun fromWord(word: String): Measure? =
            word.lowercase().trimEnd('.').let { w -> entries.firstOrNull { w in it.words } }

        /** Units to offer. The one in use always stays in the list. */
        fun offered(metric: Boolean, inUse: Measure? = null): List<Measure> = entries.filter {
            it == inUse || it.system == UnitSystem.ANY || (it.system == UnitSystem.METRIC) == metric
        }
    }
}

const val MAX_QTY = 9999.0
const val MAX_PRICE = 100_000_000L // one million, in cents
const val MAX_NAME = 40

/** Rounds away the noise that adding 0.1 many times leaves behind. */
fun cleanQty(q: Double): Double = ((q * 1000).roundToLong() / 1000.0).coerceIn(0.0, MAX_QTY)

fun stepUp(q: Double, m: Measure): Double = cleanQty(q + m.step)

/** Never goes below one step, except when the amount was already smaller. */
fun stepDown(q: Double, m: Measure): Double = if (q - m.step < minOf(m.step, q)) minOf(m.step, q) else cleanQty(q - m.step)

fun canStepDown(q: Double, m: Measure): Boolean = stepDown(q, m) < q

/** "2", "0.5", "1.25": no trailing zeros. */
fun qtyText(q: Double): String = java.math.BigDecimal(cleanQty(q)).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** Cost in cents of [qty] of [m], when [price] is the price of one priced unit. */
fun lineTotal(qty: Double, m: Measure, price: Long): Long = (qty * m.base / m.priced.base * price).roundToLong()

/** Price of one base unit (piece, kilo, litre), to compare packs of different sizes. */
fun basePrice(m: Measure, price: Long): Long = (price / m.priced.base).roundToLong()

/** Turns [qty] of [from] into [to]. Null when they measure different things. */
fun convert(qty: Double, from: Measure, to: Measure): Double? =
    if (from.kind != to.kind) null else qty * from.base / to.base

/** The key used to tell that two items are the same thing. */
fun nameKey(name: String): String = name.trim().lowercase().replace(Regex("\\s+"), " ")
