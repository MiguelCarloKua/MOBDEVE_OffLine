package com.kua.miguel.mobdeve.s11.argamosakuamp.domain

data class QuickItem(val name: String, val qty: Double, val measure: Measure, val price: Long?, val hasQty: Boolean)

/**
 * Reads one line such as "2 kg rice 110": how much, what, and the price of one.
 * Anything it does not understand stays in the name, so nothing typed is lost.
 */
fun parseQuickAdd(line: String, default: Measure = Measure.PIECE): QuickItem? {
    var words = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    var qty: Double? = null
    var measure: Measure? = null
    var price: Long? = null

    // "3 in 1 coffee" is a name, not three of something.
    val isXinY = words.size > 2 && words[1].equals("in", true) && words[2].toDoubleOrNull() != null

    // How much, at the front: "2 kg rice", "500g beef", "1/2 kilo pork", "3x soap"
    if (!isXinY && words.size > 1) {
        val glued = glued(words[0])
        val number = number(words[0].removeSuffix("x"))
        if (glued != null) {
            qty = glued.first; measure = glued.second; words = words.drop(1)
        } else if (number != null) {
            qty = number; words = words.drop(1)
            val m = Measure.fromWord(words[0])
            if (m != null && words.size > 1) {
                measure = m; words = words.drop(1)
            }
            if (words.size > 1 && words[0].equals("of", true)) words = words.drop(1)
        }
    }

    // The price, at the end: "rice 110", "rice ₱110", "rice @110"
    if (words.size > 1) {
        val last = words.last()
        val marked = last.startsWith("₱") || last.startsWith("@") || last.startsWith("$")
        val cents = parseMoney(last.removePrefix("@"))
        if (cents != null && (marked || !isXinY || words.size > 3)) {
            price = cents; words = words.dropLast(1)
            if (words.size > 1 && words.last() in setOf("@", "at", "₱")) words = words.dropLast(1)
        }
    }

    // How much, at the end: "rice 5 kg", "eggs x12", "beef 500g"
    if (qty == null && words.size > 1) {
        val last = words.last()
        val m = Measure.fromWord(last)
        val before = if (m != null && words.size > 2) number(words[words.size - 2]) else null
        val glued = glued(last)
        val times = if (last.startsWith("x", true)) number(last.drop(1)) else null
        when {
            before != null -> { qty = before; measure = m; words = words.dropLast(2) }
            glued != null -> { qty = glued.first; measure = glued.second; words = words.dropLast(1) }
            times != null -> { qty = times; words = words.dropLast(1) }
        }
    }

    val name = words.joinToString(" ").take(MAX_NAME).trim()
    if (name.isEmpty()) return null
    val q = qty?.takeIf { it > 0 && it <= MAX_QTY }
    return QuickItem(name.replaceFirstChar { it.uppercase() }, q ?: 1.0, measure ?: default, price, q != null)
}

private fun number(s: String): Double? {
    Regex("(\\d{1,3})/(\\d{1,3})").matchEntire(s)?.let { m ->
        val (a, b) = m.destructured
        return if (b.toInt() == 0) null else cleanQty(a.toDouble() / b.toDouble()).takeIf { it > 0 }
    }
    when (s) { "½" -> return 0.5; "¼" -> return 0.25; "¾" -> return 0.75 }
    return if (Regex("\\d{1,4}(\\.\\d{1,3})?").matches(s)) s.toDouble().takeIf { it > 0 } else null
}

private fun glued(s: String): Pair<Double, Measure>? {
    val m = Regex("([\\d./½¼¾]+)([A-Za-z]+)").matchEntire(s) ?: return null
    val q = number(m.groupValues[1]) ?: return null
    return Measure.fromWord(m.groupValues[2])?.let { q to it }
}
