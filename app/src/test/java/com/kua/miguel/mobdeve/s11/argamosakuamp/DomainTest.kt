package com.kua.miguel.mobdeve.s11.argamosakuamp

import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PantryItem
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.RecipeLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Trip
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.TripWithLines
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.*
import com.kua.miguel.mobdeve.s11.argamosakuamp.notify.expiringSoon
import com.kua.miguel.mobdeve.s11.argamosakuamp.notify.nextReminder
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.readIngredients
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.writeIngredients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class QuickAddTest {
    private fun check(line: String, name: String, qty: Double, unit: Measure, price: Long?) {
        val q = parseQuickAdd(line)!!
        assertEquals(line, listOf(name, qty, unit, price), listOf(q.name, q.qty, q.measure, q.price))
    }

    @Test fun readsAmountUnitNameAndPrice() {
        check("2 kg rice 110", "Rice", 2.0, Measure.KILO, 11000)
        check("500g beef", "Beef", 500.0, Measure.GRAM, null)
        check("1/2 kilo pork 320.50", "Pork", 0.5, Measure.KILO, 32050)
        check("½ kg pork", "Pork", 0.5, Measure.KILO, null)
        check("3x soap", "Soap", 3.0, Measure.PIECE, null)
        check("12 eggs", "Eggs", 12.0, Measure.PIECE, null)
        check("2 packs of noodles ₱15", "Noodles", 2.0, Measure.PACK, 1500)
        check("milk @ 95", "Milk", 1.0, Measure.PIECE, 9500)
        check("rice 5 kg", "Rice", 5.0, Measure.KILO, null)
        check("eggs x12", "Eggs", 12.0, Measure.PIECE, null)
        check("soap 1,250.50", "Soap", 1.0, Measure.PIECE, 125050)
    }

    @Test fun keepsWhatItDoesNotUnderstand() {
        check("Milk", "Milk", 1.0, Measure.PIECE, null)
        check("3 in 1 coffee", "3 in 1 coffee", 1.0, Measure.PIECE, null)
        check("7up", "7up", 1.0, Measure.PIECE, null)
        check("2 pack", "Pack", 2.0, Measure.PIECE, null)
        check("0 kg rice", "0 kg rice", 1.0, Measure.PIECE, null)
        assertNull(parseQuickAdd("   "))
    }

    @Test fun staysInsideTheLimits() {
        assertTrue(parseQuickAdd("a".repeat(500))!!.name.length <= MAX_NAME)
        assertNull(parseMoney("99999999")); assertNull(parseMoney("-5")); assertNull(parseMoney("1.234")); assertNull(parseMoney("abc"))
        assertEquals(9500L, parseMoney("₱95"))
    }
}

class SumsTest {
    private fun item(qty: Double, unit: String, price: Long?, paid: Long? = null, state: Int = 0) = Item("i", "l", "x", qty, unit, price = price, paid = paid, state = state)
    private fun at(date: String) = LocalDate.parse(date).atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun line(name: String, qty: Double, unit: String, price: Long?, paid: Long? = null, picked: Boolean = true, aisle: String = "pantry") =
        TripLine(name, "t", name = name, qty = qty, unit = unit, price = price, paid = paid, picked = picked, aisle = aisle)
    private fun trip(date: String, vararg lines: TripLine, total: Long? = null, store: String? = null) = TripWithLines(Trip("t$date", finishedAt = at(date), total = total, store = store), lines.toList())

    @Test fun addsUpWithoutRoundingErrors() {
        assertEquals(22000, lineTotal(2.0, Measure.KILO, 11000))
        assertEquals(16000, lineTotal(500.0, Measure.GRAM, 32000)) // grams use the price of a kilo
        assertEquals(30, (1..3).sumOf { lineTotal(1.0, Measure.PIECE, 10) })
        assertEquals(3333, lineTotal(0.333, Measure.KILO, 10010))
    }

    @Test fun keepsEstimateAndActualApart() {
        val t = totals(listOf(item(2.0, "kg", 11000), item(1.0, "pc", 9500, 9900, Item.PICKED), item(1.0, "pc", 5000, state = Item.NOT_FOUND), item(1.0, "pc", null)))
        assertEquals(22000L + 9500 + 5000, t.estimate); assertEquals(9900, t.soFar); assertEquals(22000, t.left)
        assertEquals(1, t.unpriced); assertEquals(1, t.picked); assertEquals(4, t.count)
    }

    @Test fun budgetHasClearSteps() {
        assertEquals(BudgetState.NONE, budgetState(500, null, 80))
        assertEquals(BudgetState.FINE, budgetState(7999, 10000, 80))
        assertEquals(BudgetState.NEAR, budgetState(8000, 10000, 80))
        assertEquals(BudgetState.NEAR, budgetState(10000, 10000, 80))
        assertEquals(BudgetState.OVER, budgetState(10001, 10000, 80))
    }

    @Test fun spendingPartsAddUpToTheReceipt() {
        val trips = listOf(
            trip("2026-05-10", line("Rice", 2.0, "kg", 11000), line("Fish", 1.0, "kg", 30000, aisle = "meat"), line("Soap", 1.0, "pc", 4000, picked = false), total = 53000),
            trip("2026-06-01", line("Milk", 1.0, "pc", 9500, 9900, aisle = "dairy")),
        )
        val months = spendingByMonth(trips, YearMonth.of(2026, 6), 3, ZoneOffset.UTC)
        assertEquals(listOf(0L, 53000L, 9900L), months.map { it.second })
        val parts = spendingByAisle(trips.take(1))
        assertEquals(53000, parts.sumOf { it.second })
        assertEquals(1000L, parts.first { it.first == null }.second)
    }

    @Test fun monthsFollowTheLocalDay() {
        val late = ZonedDateTime.of(2026, 1, 31, 23, 30, 0, 0, ZoneId.of("Asia/Manila")).toInstant().toEpochMilli()
        assertEquals(YearMonth.of(2026, 1), monthOf(late, ZoneId.of("Asia/Manila")))
    }

    @Test fun pricesCompareAcrossSizes() {
        val points = pricePoints(
            listOf(
                trip("2026-05-01", line("Rice", 2.0, "kg", 11000), store = "Mabini Market"), trip("2026-05-08", line("rice", 500.0, "g", 9800), store = "Sari Mart"),
                trip("2026-05-15", line("Rice", 1.0, "kg", 11500), store = "Mabini Market"),
            ),
        )
        assertEquals(listOf(11500L, 9800L, 11000L), points.map { it.base })
        assertEquals(listOf("Sari Mart" to 9800L, "Mabini Market" to 11500L), lastByStore(points).map { it.store to it.base })
        assertEquals(1000, basePrice(Measure.DOZEN, 12000)) // per egg
    }

    @Test fun mostBoughtCountsTripsNotLines() {
        val o = mostBought(listOf(trip("2026-05-01", line("Milk", 1.0, "pc", 1), line("milk", 1.0, "l", 1)), trip("2026-05-02", line("Milk", 1.0, "pc", 1), line("Rice", 1.0, "kg", 1))))
        assertEquals(listOf("Milk" to 2, "Rice" to 1), o.map { it.name to it.trips })
    }
}

class KitchenTest {
    private fun need(name: String, qty: Double, unit: String) = RecipeLine(name, "r", name, qty, unit)

    @Test fun scalesAndTakesOffWhatIsAtHome() {
        val lines = listOf(need("Rice", 500.0, "g"), need("Eggs", 6.0, "pc"), need("Salt", 1.0, "pack"))
        val pantry = listOf(PantryItem("a", "rice", 0.4, "kg"), PantryItem("b", "Eggs", 1.0, "dozen"), PantryItem("c", "Salt", 100.0, "g"))
        val n = needed(lines, 4, 8, pantry, true)
        assertEquals(1000.0, n[0].qty, 0.0); assertEquals(600.0, n[0].need, 0.0001)
        assertEquals(0.0, n[1].need, 0.0) // twelve eggs at home
        assertEquals(2.0, n[2].need, 0.0) // a pack and grams cannot be compared, so it is still bought
        assertEquals(listOf(1000.0, 12.0, 2.0), needed(lines, 4, 8, pantry, false).map { it.need })
    }

    @Test fun theSamePantryItemIsNotUsedTwice() {
        val n = needed(listOf(need("Eggs", 4.0, "pc"), need("Eggs", 4.0, "pc")), 1, 1, listOf(PantryItem("b", "Eggs", 5.0, "pc")), true)
        assertEquals(listOf(0.0, 3.0), n.map { it.need })
    }

    @Test fun lowMeansAtOrUnderTheChosenAmount() {
        assertTrue(isLow(PantryItem("a", "Rice", 1.0, "kg", lowAt = 1.0))); assertFalse(isLow(PantryItem("a", "Rice", 1.5, "kg", lowAt = 1.0)))
    }

    @Test fun ingredientsSurviveBeingWrittenAndRead() {
        val lines = readIngredients("1 kg chicken\n\n0.5 bottle vinegar\n6 eggs\neggs 2\nsalt")
        assertEquals(listOf("Chicken", "Vinegar", "Eggs", "Eggs", "Salt"), lines.map { it.name })
        assertEquals(listOf(1.0, 0.5, 6.0, 2.0, 1.0), lines.map { it.qty })
        assertEquals(lines, readIngredients(writeIngredients(lines)))
    }

    @Test fun remindersFallOnTheChosenDay() {
        val zone = ZoneId.of("Asia/Manila")
        val friday = ZonedDateTime.of(2026, 5, 15, 9, 0, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 5, 16, 8, 0, 0, 0, zone), nextReminder(friday, 6, 480))
        assertEquals(ZonedDateTime.of(2026, 5, 22, 8, 0, 0, 0, zone), nextReminder(friday, 5, 480)) // today's time has passed
        assertEquals(ZonedDateTime.of(2026, 5, 15, 10, 0, 0, 0, zone), nextReminder(friday, 5, 600))
    }

    @Test fun expiryLooksAheadByTheChosenDays() {
        val today = LocalDate.of(2026, 5, 15)
        fun p(id: String, d: Long?) = PantryItem(id, id, expires = d?.let { today.toEpochDay() + it })
        val soon = expiringSoon(listOf(p("late", -1), p("today", 0), p("three", 3), p("four", 4), p("none", null)), today, 3)
        assertTrue("three" in soon.map { it.id } && "today" in soon.map { it.id }); assertFalse("four" in soon.map { it.id } || "none" in soon.map { it.id })
    }

    @Test fun aislesAreGuessedFromWholeWords() {
        assertEquals("dairy", guessAisle("Fresh milk")); assertEquals("fruit", guessAisle("Mangoes")); assertEquals("other", guessAisle("Xyz"))
    }

    @Test fun steppingNeverReachesZero() {
        assertEquals(0.5, stepDown(1.0, Measure.KILO), 0.0); assertFalse(canStepDown(0.5, Measure.KILO)); assertFalse(canStepDown(1.0, Measure.PIECE))
        assertEquals(0.25, stepDown(0.25, Measure.KILO), 0.0)
    }
}
