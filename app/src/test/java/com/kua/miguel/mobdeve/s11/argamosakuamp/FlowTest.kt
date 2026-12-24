package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.test.core.app.ApplicationProvider
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Ticked
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Currency
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.OffLine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What a person does, tapped through on the real screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class FlowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var nav: NavHostController

    private fun show(p: Phone) { compose.setContent { OffLine(p.graph) { nav = it } }; compose.waitForIdle() }
    private fun signedIn(fill: Boolean = true) = Phone(auth = FakeAuth(User("uidana", "ana@example.com"))).also { p -> runBlocking { val s = p.open().store; if (fill) Sample.fill(s) } }
    private fun go(route: String, wait: String) { compose.runOnUiThread { nav.navigate(route) }; compose.waitFor(wait) }
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun press(text: String) { compose.waitFor(text); compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performScrollTo().performClick(); compose.waitForIdle() }
    private fun replace(field: String, text: String) { compose.onNode(hasContentDescription(field) and hasSetTextAction()).performTextClearance(); compose.type(field, text) }
    private fun eventually(what: suspend () -> Boolean) = compose.waitUntil(15_000) { runBlocking { what() } }
    private fun items(s: Store, list: String = ShopList.FIRST) = runBlocking { s.dao.itemsNow(list) }

    @Test fun startWithoutAnAccountAddAndUndo() {
        val p = Phone(); show(p)
        press("Try it without an account"); compose.waitFor("Nothing to buy")
        compose.tap("Add item"); compose.type("Name", "2 kg rice 110"); compose.tap("Add to list")
        compose.waitFor("about ₱220")
        val s = runBlocking { p.open().store }
        assertEquals(listOf("Rice", 2.0, "kg", 11000L, "pantry"), items(s).single().let { listOf(it.name, it.qty, it.unit, it.price, it.aisle) })
        compose.tapIcon("More Rice"); eventually { items(s).single().qty == 2.5 }
        compose.tap("Rice"); compose.waitFor("Save changes"); press("Delete item"); compose.waitFor("Nothing to buy"); compose.tap("Undo"); compose.waitFor("Rice")
        assertEquals(1, items(s).size); assertEquals(Store.GUEST, s.owner)
    }

    @Test fun aWholeShoppingTrip() {
        val p = signedIn(); val s = runBlocking { p.open().store }; show(p)
        compose.tap("Start shopping"); compose.waitFor("0 of 9 picked up")
        compose.tap("Mangoes"); compose.waitFor("1 of 9 picked up"); assertEquals(Item.PICKED, items(s).first { it.name == "Mangoes" }.state)
        compose.onAllNodes(hasContentDescription("Bananas", substring = true) and hasClickAction()).onFirst().performClick(); compose.waitForIdle()
        replace("Price of one", "12"); compose.tap("Save and pick up"); compose.waitFor("2 of 9 picked up"); compose.waitFor("₱192 so far")
        compose.tap("Finish shopping"); compose.waitFor("Mabini Market"); compose.tap("Mabini Market"); compose.onAllNodesWithText("Finish shopping").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        compose.waitFor("Shopping done"); compose.waitFor("2 of 9 things")
        assertEquals(7, items(s).size); assertTrue(items(s).all { it.state == Item.TODO })
        val trip = runBlocking { s.trips.first().first() }
        assertEquals("Mabini Market", trip.trip.store); assertEquals(1200L, trip.lines.first { it.name == "Bananas" }.paid)
        compose.tap("Undo, keep shopping"); compose.waitFor("2 of 9 picked up"); assertEquals(9, items(s).size)
    }

    @Test fun aTripSurvivesTheAppBeingKilled() {
        val db = java.util.concurrent.ConcurrentHashMap<String, com.kua.miguel.mobdeve.s11.argamosakuamp.data.OffDb>()
        val open = { o: String -> androidx.room.Room.databaseBuilder(context, com.kua.miguel.mobdeve.s11.argamosakuamp.data.OffDb::class.java, "kill_$o.db").allowMainThreadQueries().build().also { db[o] = it } }
        fun graph(s: com.kua.miguel.mobdeve.s11.argamosakuamp.data.SettingsStore, life: kotlinx.coroutines.CompletableJob = kotlinx.coroutines.SupervisorJob()) = Graph(context, s, FakeAuth(User("uidana", "a@example.com")), FakeCloud(), FakeNetwork(false), FakeBackground(), scope = kotlinx.coroutines.CoroutineScope(life + kotlinx.coroutines.Dispatchers.Default), openDb = open, hasDb = { false })
        val settings = Phone().settings
        val life = kotlinx.coroutines.SupervisorJob()
        val first = graph(settings, life)
        runBlocking {
            while (first.session.value !is Session.Open) kotlinx.coroutines.delay(10)
            val s = (first.session.value as Session.Open).store; Sample.fill(s); s.startShopping(ShopList.FIRST)
            s.updateItem(s.dao.itemsNow(ShopList.FIRST)[0].id) { it.copy(state = Item.PICKED) }
            life.cancel(); life.join(); s.db.close() // the process is gone
        }
        compose.setContent { OffLine(graph(settings)) { nav = it } }
        compose.tap("Keep shopping"); compose.waitFor("1 of 9 picked up"); compose.waitFor("No signal")
    }

    @Test fun whatArrivesAtTheTopOfAListIsSeen() {
        val p = signedIn(); val s = runBlocking { p.open().store }
        runBlocking { s.updateList(ShopList.FIRST) { it.copy(sort = ShopList.SORT_RECENT) } }; show(p); compose.waitFor("Dish soap")
        runBlocking { s.addItem(Item("new1", ShopList.FIRST, "Candles")) }
        compose.waitFor("Candles"); compose.onNodeWithText("Candles").assertIsDisplayed()
        runBlocking { s.startShopping(ShopList.FIRST) }; go("shop/groceries", "picked up"); compose.waitFor("Mangoes")
        p.network.online.value = false; compose.waitFor("No signal"); compose.onNodeWithText("No signal", substring = true).assertIsDisplayed()
    }

    @Test fun logInErrorsSayNothingAboutTheAccount() {
        val p = Phone(); show(p); compose.waitFor("Log in to see")
        press("Log in"); compose.waitFor("Enter your email and your password")
        compose.type("Email", "ana@example.com"); compose.type("Password", "wrong"); press("Log in"); compose.waitFor("don’t match")
        replace("Email", "nobody@example.com"); press("Log in"); compose.waitFor("don’t match") // the same words
        press("Forgot password?"); replace("Email", "nobody@example.com"); press("Send reset link"); compose.waitFor("If that address has an account")
        press("Back to log in"); replace("Email", "ana@example.com"); compose.type("Password", "correct horse"); press("Log in"); compose.waitFor("Groceries")
    }

    @Test fun signingUpKeepsWhatWasOnThePhone() {
        val p = Phone(); runBlocking { p.graph.useWithoutAccount(); p.open().store.addItem(Item("", ShopList.FIRST, "Corn")) }
        show(p); compose.waitFor("Corn"); compose.tap("Profile"); press("Sign up"); compose.waitFor("Make an account")
        compose.type("Email", "ben@example.com"); compose.type("Password", "short"); press("Sign up"); assertNull(p.auth.user.value)
        replace("Password", "long enough"); press("Sign up"); compose.waitFor("Corn")
        eventually { p.cloud.live("uidben", "items").size == 1 }
    }

    @Test fun settingsAreObeyedWhileShopping() {
        val p = signedIn(); runBlocking { p.open().store.startShopping(ShopList.FIRST) }; show(p)
        go("settings/shopping", "Large rows"); press("Disappear"); compose.onAllNodes(isToggleable()).apply { get(2).performClick() } // group by aisle off
        press("Ask before finishing"); press("Keep the screen on"); compose.waitForIdle()
        eventually { p.settings.now().let { it.ticked == Ticked.HIDE && !it.groupByAisle && !it.confirmFinish && !it.keepScreenOn } }
        go("settings/units", "Currency"); press("$ USD"); eventually { p.settings.now().currency == Currency.USD }
        go("shop/groceries", "Mangoes"); compose.waitGone("Fruit and veg"); compose.tap("Mangoes"); compose.waitGone("Mangoes"); compose.waitFor("$120 so far"); compose.waitFor("picked up")
        compose.tap("Finish shopping"); compose.waitFor("Shopping done") // no question asked
    }

    @Test fun budgetWarnsAndClears() {
        val p = signedIn(); show(p); go("settings/budget", "Warn me at")
        compose.type("Usual budget", "900"); press("Save budget"); eventually { p.settings.now().budget == 90000L }
        compose.runOnUiThread { nav.popBackStack("list", false) }; compose.waitFor("over budget"); go("settings/budget", "Warn me at")
        replace("Usual budget", "1400"); press("Save budget"); eventually { p.settings.now().budget == 140000L }; compose.runOnUiThread { nav.popBackStack("list", false) }; compose.waitGone("over budget"); compose.waitFor("left")
    }

    @Test fun remindersAreOnlyPlannedWithPermission() {
        val p = signedIn(); show(p); go("settings/reminders", "Shopping day")
        press("Shopping day"); assertNull(p.background.planned) // permission is asked for first
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        press("Shopping day"); eventually { p.background.planned?.shoppingReminder == true }
        press("Friday"); eventually { p.background.planned?.reminderDay == 5 }; press("Shopping day"); eventually { p.background.planned?.shoppingReminder == false }
    }

    @Test fun listsCanBeMadeCopiedArchivedAndDeleted() {
        val p = signedIn(); val s = runBlocking { p.open().store }; show(p); go("lists", "Birthday party")
        compose.tap("New list"); compose.type("Name", "Camping"); compose.tap("Make a list"); eventually { s.lists.first().any { it.name == "Camping" } }
        compose.waitFor("Nothing to buy"); go("lists", "Birthday party")
        compose.tapIcon("Options for Birthday party"); compose.tap("Make a copy"); eventually { s.lists.first().count { it.name.startsWith("Birthday party") } == 2 }
        compose.waitForIdle(); compose.runOnUiThread { nav.popBackStack("list", false) }; go("lists", "Birthday party")
        compose.tapIcon("Options for Camping"); compose.tap("Archive"); eventually { s.lists.first().first { it.name == "Camping" }.archived }
        compose.tapIcon("Options for Camping"); compose.tap("Delete list"); eventually { s.lists.first().none { it.name == "Camping" } }
        compose.tap("Undo"); eventually { s.lists.first().any { it.name == "Camping" } }
    }

    @Test fun pantryAndRecipesFillTheList() {
        val p = signedIn(fill = false); val s = runBlocking { p.open().store }
        runBlocking { Sample.fill(s); s.dao.itemsNow(ShopList.FIRST).forEach { s.deleteItem(it.id) }; s.lists.first().filter { it.id != ShopList.FIRST }.forEach { s.deleteList(it.id) } }
        show(p); compose.tap("Kitchen"); compose.tap("Add 2 low items to a list"); eventually { items(s).map { it.name }.toSet() == setOf("Eggs", "Rice") }
        compose.tap("Add 2 low items to a list"); compose.waitFor("already on Groceries"); assertEquals(2, items(s).size)
        runBlocking { items(s).forEach { s.deleteItem(it.id) } }
        go("recipe/adobo", "Ingredients"); compose.tap("Add 5 ingredients to a list"); eventually { items(s).size == 5 }
        assertEquals(0.5, items(s).first { it.name == "Rice" }.qty, 0.0); assertTrue(items(s).none { it.name == "Cooking oil" })
        compose.tap("Undo"); eventually { items(s).isEmpty() }
        press("Skip what’s in my pantry"); compose.tapIcon("More servings"); compose.tap("Add 6 ingredients to a list"); eventually { items(s).size == 6 }
        assertEquals(1.25, items(s).first { it.name == "Chicken" }.qty, 0.0)
    }

    @Test fun buyAgainFromAPastList() {
        val p = signedIn(); val s = runBlocking { p.open().store }; runBlocking { s.dao.itemsNow(ShopList.FIRST).forEach { s.deleteItem(it.id) }; s.lists.first().filter { it.id != ShopList.FIRST }.forEach { s.deleteList(it.id) } }
        show(p); go("trip/sample1", "Cooking oil"); compose.tap("Use this list again"); eventually { items(s).size == 4 }
        assertEquals(9900L, items(s).first { it.name == "Fresh milk" }.price) // what was paid is the new estimate
    }

    @Test fun deletingTheAccount() {
        val p = signedIn(); runBlocking { p.graph.sync() }; show(p); go("settings/account", "Change email"); press("Delete account")
        compose.type("Your password", "nope"); press("Delete everything"); compose.waitFor("isn’t right"); assertNotNull(p.auth.user.value)
        replace("Your password", "correct horse"); press("Delete everything"); compose.waitFor("Log in to see"); assertTrue(p.cloud.docs.isEmpty())
    }

    /** Everything that can be tapped is big enough and says what it is, on every screen. */
    @Test fun everythingTappableIsNamedAndLargeEnough() {
        val p = signedIn(); runBlocking { p.settings.change { it.copy(shoppingReminder = true, expiryReminder = true) } }; show(p); compose.waitFor("Mangoes")
        val problems = ArrayList<String>()
        fun check(name: String) {
            compose.waitForIdle()
            val min = 48 * compose.density.density - 1
            for (n in compose.onAllNodes(SemanticsMatcher("can be tapped") { it.config.contains(SemanticsActions.OnClick) }).fetchSemanticsNodes()) {
                val said = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
                val b = n.touchBoundsInRoot
                if (said.all { it.isBlank() }) problems += "$name: no name at $b"
                val cut = b.bottom >= compose.activity.window.decorView.height - 1 || n.size.height > n.boundsInRoot.height + 1 // half scrolled out of view
                if (!cut && (b.width < min || b.height < min)) problems += "$name: ${said.firstOrNull()} is ${b.width}x${b.height}"
            }
        }
        check("list"); val item = items(runBlocking { p.open().store })[0].id
        for ((route, wait) in listOf(
            "lists" to "Birthday", "item/$item" to "Save changes", "shop/groceries" to "Mangoes", "past" to "Mabini", "trip/sample0" to "Chicken", "spending" to "trips,", "prices" to "Brown bread", "price/Rice" to "Last paid",
            "kitchen" to "Running low", "recipe/adobo" to "Ingredients", "recipe-edit/adobo" to "Reads as", "profile" to "Ana Reyes", "settings" to "Appearance",
        ) + listOf("account", "appearance", "shopping", "aisles", "units", "budget", "reminders", "photos", "sync", "data", "about", "privacy", "licences").map { "settings/$it" to "" }) {
            if (wait.isEmpty()) { compose.runOnUiThread { nav.navigate(route) } } else go(route, wait)
            check(route)
        }
        assertEquals("", problems.joinToString("\n"))
    }

    @Test fun draggingSetsYourOwnOrder() {
        val p = signedIn(); val s = runBlocking { p.open().store }; runBlocking { s.updateList(ShopList.FIRST) { it.copy(sort = ShopList.SORT_OWN) } }
        show(p); compose.waitFor("Mangoes")
        val row = 88 * compose.density.density
        val handle = compose.onNode(hasContentDescription(compose.activity.getString(R.string.drag_row, "Mangoes")))
        val start = handle.fetchSemanticsNode().boundsInRoot.center
        val screen = compose.onRoot()
        screen.performTouchInput { down(start) }
        repeat(20) { screen.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, row * 2.7f / 20)) }; compose.waitForIdle() }
        screen.performTouchInput { up() }
        Thread.sleep(500); assertEquals(listOf("Bananas", "Brown bread", "Mangoes"), items(s).sortedBy { it.position }.take(3).map { it.name })
    }

    @Test fun backLeavesNothingBehind() {
        val p = signedIn(); show(p); compose.tap("Start shopping"); compose.waitFor("picked up"); back(); compose.waitFor("Keep shopping")
        compose.tap("Add item"); compose.waitFor("Add to list"); back(); compose.waitGone("Add to list"); compose.onNodeWithText("Groceries").assertIsDisplayed()
    }
}
