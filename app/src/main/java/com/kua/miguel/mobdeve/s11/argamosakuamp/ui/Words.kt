package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import android.text.format.DateFormat
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.ceil

// How amounts, prices and dates are written, in one place.

@StringRes
fun unitName(m: Measure): Int = when (m) {
    Measure.PIECE -> R.string.unit_piece
    Measure.PACK -> R.string.unit_pack
    Measure.KILO -> R.string.unit_kilo
    Measure.GRAM -> R.string.unit_gram
    Measure.LITRE -> R.string.unit_litre
    Measure.MILLILITRE -> R.string.unit_ml
    Measure.POUND -> R.string.unit_pound
    Measure.OUNCE -> R.string.unit_ounce
    Measure.GALLON -> R.string.unit_gallon
    Measure.CAN -> R.string.unit_can
    Measure.BOTTLE -> R.string.unit_bottle
    Measure.DOZEN -> R.string.unit_dozen
    Measure.BUNCH -> R.string.unit_bunch
    Measure.SACK -> R.string.unit_sack
}

@PluralsRes
private fun unitCount(m: Measure): Int = when (m) {
    Measure.PIECE -> R.plurals.count_piece
    Measure.PACK -> R.plurals.count_pack
    Measure.CAN -> R.plurals.count_can
    Measure.BOTTLE -> R.plurals.count_bottle
    Measure.BUNCH -> R.plurals.count_bunch
    Measure.SACK -> R.plurals.count_sack
    Measure.KILO -> R.plurals.count_kilo
    Measure.GRAM -> R.plurals.count_gram
    Measure.LITRE -> R.plurals.count_litre
    Measure.MILLILITRE -> R.plurals.count_ml
    Measure.POUND -> R.plurals.count_pound
    Measure.OUNCE -> R.plurals.count_ounce
    Measure.GALLON -> R.plurals.count_gallon
    Measure.DOZEN -> R.plurals.count_dozen
}

/** Under the number in a row. Plain pieces need no word. */
@Composable
fun unitShort(m: Measure): String? = if (m == Measure.PIECE) null else stringResource(
    when (m) {
        Measure.KILO -> R.string.short_kilo
        Measure.GRAM -> R.string.short_gram
        Measure.LITRE -> R.string.short_litre
        Measure.MILLILITRE -> R.string.short_ml
        Measure.POUND -> R.string.short_pound
        Measure.OUNCE -> R.string.short_ounce
        Measure.GALLON -> R.string.short_gallon
        else -> unitName(m)
    },
).let { if (m.system == com.kua.miguel.mobdeve.s11.argamosakuamp.domain.UnitSystem.ANY) it.lowercase() else it }

/** "2 kg", "3 packs", "6 pieces". */
@Composable
fun amount(q: Double, m: Measure): String = pluralStringResource(unitCount(m), if (q == 1.0) 1 else ceil(q).toInt().coerceAtLeast(2), qtyText(q))

@Composable
fun money(cents: Long): String = LocalSettings.current.currency.format(cents)

/** "₱110 per kilo", "₱45 each". */
@Composable
fun priceEach(cents: Long, m: Measure): String = stringResource(perUnit(m), money(cents))

@StringRes
fun perUnit(m: Measure): Int = when (m.priced) {
    Measure.PIECE -> R.string.per_piece
    Measure.PACK -> R.string.per_pack
    Measure.KILO -> R.string.per_kilo
    Measure.LITRE -> R.string.per_litre
    Measure.POUND -> R.string.per_pound
    Measure.GALLON -> R.string.per_gallon
    Measure.CAN -> R.string.per_can
    Measure.BOTTLE -> R.string.per_bottle
    Measure.DOZEN -> R.string.per_dozen
    Measure.BUNCH -> R.string.per_bunch
    else -> R.string.per_sack
}

@StringRes
fun priceLabel(m: Measure): Int = when (m.priced) {
    Measure.PIECE -> R.string.price_piece
    Measure.PACK -> R.string.price_pack
    Measure.KILO -> R.string.price_kilo
    Measure.LITRE -> R.string.price_litre
    Measure.POUND -> R.string.price_pound
    Measure.GALLON -> R.string.price_gallon
    Measure.CAN -> R.string.price_can
    Measure.BOTTLE -> R.string.price_bottle
    Measure.DOZEN -> R.string.price_dozen
    Measure.BUNCH -> R.string.price_bunch
    else -> R.string.price_sack
}

private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

/** "Sunday, 28 July", with the year when it is not this one. */
fun longDay(millis: Long, today: LocalDate = LocalDate.now()): String =
    at(millis).let { it.format(DateTimeFormatter.ofPattern(if (it.year == today.year) "EEEE, d MMMM" else "d MMMM yyyy", Locale.getDefault())) }

/** The year is only written when it is another one. */
fun shortDay(millis: Long): String = at(millis).let { it.format(DateTimeFormatter.ofPattern(if (it.year == LocalDate.now().year) "d MMM" else "d MMM yyyy", Locale.getDefault())) }
fun nearDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).let { it.format(DateTimeFormatter.ofPattern(if (it.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy", Locale.getDefault())) }
fun day(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))

@Composable
fun clock(millis: Long): String = clock(at(millis).toLocalTime().let { it.hour * 60 + it.minute })

@Composable
fun clock(minuteOfDay: Int): String = java.time.LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    .format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a", Locale.getDefault()))

/** Version 1 let people type any date, so several ways of writing one are read. */
fun readDate(text: String): LocalDate? {
    val t = text.trim()
    for (p in listOf("yyyy-MM-dd", "d MMMM yyyy", "d MMM yyyy", "MMMM d, yyyy", "MMM d, yyyy", "MM/dd/yyyy", "M/d/yyyy")) try {
        return LocalDate.parse(t, DateTimeFormatter.ofPattern(p, Locale.ENGLISH))
    } catch (e: DateTimeParseException) {
        // Try the next way.
    }
    return null
}
