package com.kua.miguel.mobdeve.s11.argamosakuamp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.*
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.DarkPalette
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Things that must stay in step with each other. */
class ContractTest {
    /** Firestore refuses a field its rules do not list, so the rules and the app must name the same ones. */
    @Test fun rulesListExactlyTheFieldsTheAppWrites() {
        val rules = File("../firestore.rules").readText()
        fun fields(check: String) = Regex("function $check\\(d\\) \\{\\s*return isLive\\(d, \\[([^]]*)]").find(rules)!!.groupValues[1].split(',').map { it.trim().trim('\'') }.toSet()
        assertEquals(AisleTable.write(Aisle("a", "a")).keys, fields("isAisle")); assertEquals(ListTable.write(ShopList("a", "a")).keys, fields("isList"))
        assertEquals(ItemTable.write(Item("a", "l", "a")).keys, fields("isItem")); assertEquals(PantryTable.write(PantryItem("a", "a")).keys, fields("isPantryItem"))
        assertEquals(TripTable.write(TripWithLines(Trip("a", finishedAt = 1), emptyList())).keys, fields("isTrip"))
        assertEquals(RecipeTable.write(RecipeWithLines(Recipe("a", "a"), emptyList())).keys, fields("isRecipe"))
    }

    @Test fun textCanBeReadInLightAndDark() {
        fun ratio(a: Color, b: Color): Float { val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending(); return (hi + .05f) / (lo + .05f) }
        for (p in listOf(LightPalette, DarkPalette)) {
            val text = listOf(
                p.ink to p.bg, p.muted to p.bg, p.link to p.bg, p.red to p.bg, p.muted to p.stepper, p.ink to p.stepper, p.onPrimary to p.primary, p.onSoft to p.soft, p.muted to p.field, p.ink to p.field,
                p.muted to p.sheet, p.red to p.sheet, p.red to p.redSoft, p.onWarnSoft to p.warnSoft, p.onHeader to p.header, p.onSnack to p.snack, p.snackAction to p.snack,
            )
            for ((n, c) in text.withIndex()) assertTrue("text $n, dark=${p.dark}: ${ratio(c.first, c.second)}", ratio(c.first, c.second) >= 4.5f)
            for ((n, c) in listOf(p.fieldLine to p.bg, p.off to p.bg, p.primary to p.bg, p.tileInk to p.tile).withIndex())
                assertTrue("shape $n, dark=${p.dark}: ${ratio(c.first, c.second)}", ratio(c.first, c.second) >= 3f)
        }
    }
}
