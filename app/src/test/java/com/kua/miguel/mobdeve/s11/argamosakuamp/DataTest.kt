package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.app.Application
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.CloudDoc
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.OldData
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DataTest {
    private var now = 1_000L
    private fun store(owner: String = "a") = Store(memoryDb(), owner) { ++now }.also { runBlocking { it.prepare("Groceries", emptyMap()) } }
    private fun item(name: String, qty: Double = 1.0, unit: String = "pc", list: String = ShopList.FIRST, price: Long? = null) = Item("", list, name, qty, unit, price = price)
    private suspend fun Store.items(list: String = ShopList.FIRST) = dao.itemsNow(list)

    @Test fun addingTheSameThingTwiceAddsTheAmounts() = runBlocking {
        val s = store()
        s.addItem(item("Eggs", 6.0)); val again = s.addItem(item(" eggs ", 6.0)); s.addItem(item("Eggs", 1.0, "dozen"))
        assertEquals(listOf(12.0, 1.0), s.items().map { it.qty })
        s.undoAdd(again)
        assertEquals(listOf(6.0, 1.0), s.items().map { it.qty })
    }

    @Test fun finishingKeepsWhatWasNotBoughtAndCanBeUndone() = runBlocking {
        val s = store()
        val rice = s.addItem(item("Rice", 2.0, "kg", price = 11000)).id; val milk = s.addItem(item("Milk")).id; val soap = s.addItem(item("Soap")).id
        assertNull(s.finish(ShopList.FIRST)) // nothing picked up, nothing saved
        s.startShopping(ShopList.FIRST)
        s.updateItem(rice) { it.copy(state = Item.PICKED, paid = 11500) }; s.updateItem(soap) { it.copy(state = Item.NOT_FOUND) }
        val before = s.items()
        val trip = s.finish(ShopList.FIRST)!!.tripId
        assertEquals(listOf("Milk", "Soap"), s.items().map { it.name }); assertTrue(s.items().all { it.state == Item.TODO })
        assertNull(s.dao.list(ShopList.FIRST)!!.shoppingSince)
        val t = s.dao.trip(trip)!!
        assertEquals(listOf(true, false, false), t.lines.map { it.picked }); assertEquals(11500L, t.lines[0].paid)
        s.undoFinish(trip)
        fun List<Item>.plain() = sortedBy { it.id }.map { it.copy(updatedAt = 0, dirty = false) }
        assertEquals(before.plain(), s.items().plain())
        assertTrue(s.dao.trip(trip)!!.trip.deleted); assertNotNull(s.dao.list(ShopList.FIRST)!!.shoppingSince)
        assertEquals(milk, s.items()[1].id)
    }

    @Test fun stockingTheKitchenTopsUpInItsOwnUnitAndCanBeUndone() = runBlocking {
        val s = store()
        val id = s.savePantry(PantryItem("", "Rice", 1.0, "kg"))
        val before = s.stockPantry(listOf(TripLine("1", "t", name = "rice", qty = 500.0, unit = "g"), TripLine("2", "t", name = "Eggs", qty = 1.0, unit = "dozen")))
        assertEquals(1.5, s.dao.pantryItem(id)!!.qty, 0.0); assertEquals(2, s.pantry.first().size)
        s.undoStock(before)
        assertEquals(listOf(1.0), s.pantry.first().map { it.qty })
    }

    @Test fun mergingGuestListsLosesNothingAndMakesNoDoubles() = runBlocking {
        val guest = store("guest"); val account = store("u")
        account.addItem(item("Rice", 2.0, "kg")); account.addItem(item("Bread"))
        guest.addItem(item("rice", 5.0, "kg", price = 11000)); guest.addItem(item("Mangoes", 3.0))
        val party = guest.saveList(null, "Party", "blue", "drinks", 50000); guest.addItem(item("Juice", list = party))
        guest.savePantry(PantryItem("", "Salt")); guest.saveRecipe(Recipe("", "Adobo"), listOf(RecipeLine("", "", "Chicken")))
        val m = account.merge(guest.bundle(), ++now)
        assertEquals(Merged(2, 0, 1), m)
        assertEquals(mapOf("Rice" to 5.0, "Bread" to 1.0, "Mangoes" to 3.0), account.items().associate { it.name to it.qty })
        assertEquals(11000L, account.items().first { it.name == "Rice" }.price)
        assertEquals(listOf("Juice"), account.items(party).map { it.name })
        assertEquals(1, account.pantry.first().size); assertEquals(1, account.recipes.first().single().lines.size)
        val after = account.bundle()
        assertEquals(Merged(0, 0, 0), account.merge(guest.bundle(), ++now)) // again changes nothing
        assertEquals(after, account.bundle())
    }

    @Test fun aRenamedFirstListStaysItsOwnList() = runBlocking {
        val guest = store("guest"); val account = store("u")
        guest.updateList(ShopList.FIRST) { it.copy(name = "Weekend") }; guest.addItem(item("Corn"))
        account.merge(guest.bundle(), ++now)
        val lists = account.lists.first()
        assertEquals(setOf("Groceries", "Weekend"), lists.map { it.name }.toSet())
        assertEquals(listOf("Corn"), account.items(lists.first { it.name == "Weekend" }.id).map { it.name })
        assertTrue(account.items().isEmpty())
    }

    @Test fun backupsComeBackWhole() = runBlocking {
        val a = store("a")
        a.addItem(item("Rice, \"best\"", 2.5, "kg", price = 11050)); a.savePantry(PantryItem("", "Milk", expires = 20600)); a.saveRecipe(Recipe("", "Adobo", 6, "Cook."), listOf(RecipeLine("", "", "Chicken", 1.0, "kg")))
        a.updateItem(a.items()[0].id) { it.copy(state = Item.PICKED) }; a.finish(ShopList.FIRST); a.addItem(item("Bread"))
        val read = Files.read(Files.backup(a.bundle())) as FileRead.Backup
        assertEquals(0, read.skipped)
        val b = store("b"); b.merge(read.bundle, ++now)
        fun Bundle.shape() = listOf(items.map { it.name to it.qty }, trips.map { t -> t.lines.map { it.name to it.price } }, pantry.map { it.name to it.expires }, recipes.map { it.recipe.method to it.lines.size })
        assertEquals(a.bundle().shape(), b.bundle().shape())
    }

    @Test fun filesFromStrangersAreChecked() {
        for (bad in listOf("", "hello", "[]", "{}", """{"app":"other"}""", """{"app":"off-line","version":0,"kind":"backup"}""", "[".repeat(50_000), """{"app":"off-line","version":1,"kind":"list","name":"x","items":[]}"""))
            assertEquals(bad.take(40), FileRead.NotOurs, Files.read(bad))
        assertEquals(FileRead.Newer, Files.read("""{"app":"off-line","version":9,"kind":"backup"}"""))
        assertEquals(FileRead.TooBig, Files.read("x".repeat(Files.MAX_BYTES + 1)))
        val rows = listOf(
            """{"id":"ok","listId":"l","name":"Rice","qty":2,"photo":"../../secret","price":100}""", """{"id":"../x","listId":"l","name":"A"}""", """{"id":"b","listId":"l","name":""}""",
            """{"id":"c","listId":"l","name":"A","qty":-1}""", """{"id":"d","listId":"l","name":"A","price":1e30}""", """{"id":"e","listId":"l","name":["A"]}""", """{"id":"ok","listId":"l","name":"Twice"}""", "7",
        )
        val r = Files.read("""{"app":"off-line","version":1,"kind":"backup","items":[${rows.joinToString(",")}]}""") as FileRead.Backup
        assertEquals(listOf("Rice"), r.bundle.items.map { it.name }); assertNull(r.bundle.items[0].photo)
        assertEquals(6, r.skipped)
    }

    @Test fun aSharedListCarriesNothingPrivate() {
        val text = Files.shared("Party", listOf(Item("id1", "l", "Juice", 2.0, "bottle", price = 100, paid = 95, photo = "me.jpg", state = Item.PICKED)))
        assertFalse(listOf("id1", "me.jpg", "paid", "95").any { it in text })
        val r = Files.read(text) as FileRead.SharedList
        assertEquals("Party", r.name); assertEquals(Item.TODO, r.items[0].state); assertEquals(2.0, r.items[0].qty, 0.0)
    }

    @Test fun spreadsheetCellsCannotRunAsFormulas() {
        val csv = Files.csv(Bundle(lists = listOf(ShopList("l", "A, \"B\"")), items = listOf(Item("1", "l", "=HYPERLINK(\"x\")", note = "+1"))), ZoneOffset.UTC)
        assertTrue("\"'=HYPERLINK(\"\"x\"\")\"" in csv); assertTrue("'+1" in csv); assertTrue("\"A, \"\"B\"\"\"" in csv)
    }

    @Test fun versionOneRowsAreRead() {
        val link = "https://firebasestorage.googleapis.com/v0/b/bucket/o/images%2Fu1%2Frice%20bag.jpg?alt=media&token=t"
        val i = OldData.item(CloudDoc("abc", mapOf("itemName" to " Rice ", "quantity" to 3L, "imageUri" to link), 0), "u1", 0, 5)!!
        assertEquals(listOf("old-abc", "Rice", 3.0, "rice bag.jpg"), listOf(i.id, i.name, i.qty, i.photo))
        assertNull(OldData.photoName(link, "someone-else"))
        assertNull(OldData.item(CloudDoc("x", mapOf("quantity" to 1), 0), "u1", 0, 5))
        val t = OldData.trip(CloudDoc("t", mapOf("date" to "2024-03-09", "time" to "14:05:00", "items" to listOf(mapOf("itemName" to "Milk", "quantity" to 0), "junk")), 0), "u1", "Groceries", 5, ZoneOffset.UTC)!!
        assertEquals(1709993100000L, t.trip.finishedAt); assertEquals(listOf("Milk" to 1.0), t.lines.map { it.name to it.qty })
    }

    /** What DataStore can do when its first read meets a write: the change is saved, but never reported. */
    @Test fun aSavedSettingIsSeenEvenIfTheFileNeverReportsIt() = runBlocking {
        val file = object : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
            var now = androidx.datastore.preferences.core.emptyPreferences()
            override val data = kotlinx.coroutines.flow.flow { emit(now); kotlinx.coroutines.awaitCancellation() }
            override suspend fun updateData(transform: suspend (androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences) = transform(now).also { now = it }
        }
        val settings = SettingsStore(file)
        assertFalse(settings.now().guest)
        settings.change { it.copy(guest = true) }; settings.change { it.copy(warnAt = 90) }
        assertTrue(settings.now().guest); assertEquals(90, settings.now().warnAt)
    }
}
