package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.navigation.NavHostController
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ThemeChoice
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.CropPhoto
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.OffLine
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

typealias Rule1 = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

fun Rule1.waitFor(text: String) = try {
    waitUntil(15_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
} catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
    throw AssertionError("\"$text\" is not on the screen. There is: " + words(), e)
}

/** Everything written on the screen now, for a readable failure. */
fun Rule1.words() = onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true }).fetchSemanticsNodes().flatMap { n ->
    n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty()
}.joinToString(" | ")

fun Rule1.waitGone(text: String) = waitUntil(15_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty() }
fun Rule1.tap(text: String) { waitFor(text); onAllNodesWithText(text).onFirst().performClick(); waitForIdle() }
fun Rule1.tapIcon(label: String) {
    try {
        waitUntil(15_000) { onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("No \"$label\" on the screen. There is: " + words(), e)
    }
    onAllNodesWithContentDescription(label).onFirst().performClick(); waitForIdle()
}

fun Rule1.type(field: String, text: String) {
    val it = hasContentDescription(field) and hasSetTextAction()
    waitUntil(15_000) { onAllNodes(it).fetchSemanticsNodes().isNotEmpty() }
    onNode(it).performTextInput(text); waitForIdle()
}

enum class Look1(val qualifiers: String, val scale: Float) {
    LIGHT("w411dp-h891dp-notnight-420dpi", 1f), DARK("w411dp-h891dp-night-420dpi", 1f), SMALL("w360dp-h640dp-notnight-320dpi", 1f), BIG("w411dp-h891dp-notnight-420dpi", 1.8f),
}

/** Draws every screen to a picture, to be looked at. Only runs with -Doffline.shots=true. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ShotTest(private val look: Look1) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks() = Look1.entries.map { arrayOf<Any>(it) }
    }

    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() { RuntimeEnvironment.setQualifiers(look.qualifiers); RuntimeEnvironment.setFontScale(look.scale) }
    }).around(compose)

    @Before fun only() = assumeTrue(System.getProperty("roborazzi.test.record") == "true")

    private lateinit var nav: NavHostController
    private var user = true

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
        Thread.sleep(60); compose.waitForIdle()
        compose.onRoot().captureRoboImage("${System.getProperty("offline.shotdir") ?: "build/shots"}/${look.name.lowercase()}/$name.png")
    }

    private fun show(guest: Boolean = false, empty: Boolean = false, picked: Int = 0, setup: suspend (Phone) -> Unit = {}): Phone {
        val phone = Phone(auth = FakeAuth(if (guest) null else User("uidana", "ana@example.com")))
        runBlocking {
            if (guest) phone.graph.useWithoutAccount()
            val s = phone.open().store
            if (!empty) Sample.fill(s, picked)
            phone.settings.change { it.copy(theme = ThemeChoice.DEVICE, budget = 200000) }
            if (!guest) phone.graph.sync()
            setup(phone)
        }
        compose.setContent { OffLine(phone.graph) { nav = it } }
        compose.waitForIdle()
        compose.waitUntil(10_000) { ::nav.isInitialized }
        return phone
    }

    private fun go(route: String, wait: String) { compose.runOnUiThread { nav.navigate(route) }; compose.waitFor(wait) }

    @Test fun login() {
        val phone = Phone()
        compose.setContent { OffLine(phone.graph) }
        compose.waitFor("Log in to see"); shot("login")
        compose.onNodeWithText("Forgot password?").performScrollTo(); compose.tap("Forgot password?"); shot("forgot")
        compose.type("Email", "ana@example.com"); compose.tap("Send reset link"); compose.waitFor("Check your email"); shot("sent")
        compose.onNodeWithText("Back to log in").performScrollTo().performClick(); compose.waitForIdle()
        compose.onNodeWithText("Sign up").performScrollTo().performClick(); compose.waitForIdle(); shot("signup")
    }

    @Test fun list() {
        show(); compose.waitFor("Mangoes"); shot("list")
        compose.onNodeWithText("Bananas").performTouchInput { swipeLeft() }; shot("list-swiped")
        compose.tap("Delete"); compose.waitFor("deleted"); shot("list-deleted")
        compose.tap("Add item"); shot("add")
        compose.type("Name", "2 kg rice 110"); shot("add-typed")
        compose.tapIcon("Close"); compose.tapIcon("List options"); shot("list-menu")
    }

    @Test fun listEmpty() { show(guest = true, empty = true); compose.waitFor("Groceries"); shot("list-empty") }
    @Test fun overBudget() { show { p -> p.settings.change { it.copy(budget = 90000) } }; compose.waitFor("Mangoes"); shot("list-over") }
    @Test fun lists() { show(); go("lists", "Birthday party"); shot("lists"); compose.tap("New list"); shot("list-new") }
    @Test fun item() {
        val p = show(); val id = runBlocking { p.open().store.dao.itemsNow(ShopList.FIRST)[2].id }
        go("item/$id", "Brown bread"); shot("item")
    }

    @Test fun shop() {
        show(picked = 4) { it.open().store.startShopping(ShopList.FIRST) }; go("shop/groceries", "Mangoes"); shot("shop")
    }

    @Test fun finished() {
        val p = show(picked = 8); val id = runBlocking { p.open().store.updateList(ShopList.FIRST) { it.copy(store = "Mabini Market") }; p.open().store.finish(ShopList.FIRST)!!.tripId }
        go("finished/$id", "Mabini"); shot("finished"); go("trip/sample0", "Chicken"); shot("trip")
    }

    @Test fun past() { show(); go("past", "Mabini Market"); shot("past") }
    @Test fun pastEmpty() { show(empty = true); go("past", "Past lists"); shot("past-empty") }
    @Test fun money() { show(); go("spending", "trips,"); shot("spending"); go("prices", "Brown bread"); shot("prices"); go("price/Rice", "Last paid"); shot("price") }
    @Test fun kitchen() {
        show(); go("kitchen", "Running low"); shot("pantry"); compose.tap("Add to pantry"); shot("pantry-add"); compose.tapIcon("Close")
        compose.onAllNodesWithText("Recipes").onFirst().performClick(); compose.waitFor("Chicken adobo"); shot("recipes")
        go("recipe/adobo", "Ingredients"); shot("recipe"); go("recipe-edit/adobo", "Reads as"); shot("recipe-edit")
    }

    @Test fun profile() {
        show(); go("profile", "Ana Reyes"); shot("profile"); compose.onNodeWithText("Edit details").performScrollTo().performClick(); compose.waitForIdle(); shot("profile-edit")
    }

    @Test fun crop() {
        val b = android.graphics.Bitmap.createBitmap(1200, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).apply { drawColor(0xFFB9C7A0.toInt()); drawCircle(600f, 800f, 420f, android.graphics.Paint().apply { color = 0xFFD98B3A.toInt() }) }
        val phone = Phone()
        compose.setContent {
            com.kua.miguel.mobdeve.s11.argamosakuamp.ui.OffTheme(com.kua.miguel.mobdeve.s11.argamosakuamp.data.Settings()) {
                androidx.compose.runtime.CompositionLocalProvider(com.kua.miguel.mobdeve.s11.argamosakuamp.ui.LocalGraph provides phone.graph) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) { CropPhoto(b, {}, {}) { _, _ -> } }
                }
            }
        }
        shot("crop")
    }

    @Test fun shopping2() {
        val p = show(picked = 4) { it.open().store.startShopping(ShopList.FIRST); it.network.online.value = false; it.settings.change { s -> s.copy(budget = 50000, largeRows = true) } }
        go("shop/groceries", "No signal"); shot("shop-offline"); compose.tap("Finish shopping"); shot("shop-finish"); compose.tapIcon("Close")
        compose.onAllNodes(hasContentDescription("Mangoes", substring = true)).onFirst().performClick(); shot("shop-shelf"); p.graph
    }

    @Test fun share() { show(); compose.tapIcon("List options"); compose.tap("Share this list"); shot("share") }
    @Test fun search() { show(); compose.tapIcon("Search"); compose.type("Search your lists", "rice"); shot("search") }

    @Test fun profileGuest() { show(guest = true); go("profile", "not logged in"); shot("profile-guest") }
    @Test fun settings() {
        val p = show { it.settings.change { s -> s.copy(shoppingReminder = true, expiryReminder = true) } }
        go("settings", "Appearance"); shot("settings")
        for ((page, wait) in listOf("account" to "Change email", "appearance" to "Text size", "shopping" to "Large rows", "aisles" to "Bakery", "units" to "Currency", "budget" to "Warn me at", "reminders" to "Shopping day",
            "photos" to "Size of new", "sync" to "Sync now", "data" to "Spreadsheet", "about" to "Privacy", "privacy" to "On this phone", "licences" to "Hanken")) { go("settings/$page", wait); shot("set-$page") }
        go("settings/account", "Change email"); compose.onNodeWithText("Delete account").performScrollTo().performClick(); compose.waitForIdle(); shot("set-delete")
        check(p.graph.session.value is Session.Open)
    }
}
