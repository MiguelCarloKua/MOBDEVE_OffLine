package com.kua.miguel.mobdeve.s11.argamosakuamp.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Money is kept as whole cents (centavos), never as a decimal number. */
enum class Currency(val code: String, val symbol: String) {
    PHP("PHP", "₱"), USD("USD", "$"), EUR("EUR", "€"), GBP("GBP", "£"), JPY("JPY", "¥"),
    SGD("SGD", "S$"), HKD("HKD", "HK$"), AUD("AUD", "A$"), CAD("CAD", "C$");

    fun format(cents: Long): String {
        val f = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
        val whole = cents % 100 == 0L
        if (whole) f.maximumFractionDigits = 0
        if (whole) f.minimumFractionDigits = 0
        val sign = if (cents < 0) "-" else ""
        return sign + symbol + f.format(BigDecimal(cents).abs().movePointLeft(2))
    }

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: PHP
    }
}

/** Reads "110", "1,250.50" or "₱95". Null when it is not a price we accept. */
fun parseMoney(text: String): Long? {
    val t = text.trim().trimStart('₱', '$', '€', '£', '¥').trim().replace(",", "")
    if (!Regex("\\d{1,8}(\\.\\d{0,2})?").matches(t)) return null
    return BigDecimal(t).setScale(2, RoundingMode.HALF_UP).movePointRight(2).toLong().takeIf { it <= MAX_PRICE }
}

/** What goes back into a price field: "110" or "95.50". */
fun moneyInput(cents: Long?): String = when {
    cents == null -> ""
    cents % 100 == 0L -> (cents / 100).toString()
    else -> BigDecimal(cents).movePointLeft(2).setScale(2).toPlainString()
}
