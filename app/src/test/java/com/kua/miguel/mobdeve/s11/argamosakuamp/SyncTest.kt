package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.app.Application
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.AuthProblem
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.User
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two phones, one account, and a connection that comes and goes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SyncTest {
    private val uid = "uidana"
    private val ana = User(uid, "ana@example.com")
    private fun item(name: String, qty: Double = 1.0, photo: String? = null) = Item("", ShopList.FIRST, name, qty, photo = photo)
    private suspend fun Store.names() = dao.itemsNow(ShopList.FIRST).map { it.name }.sorted()
    private suspend fun until(what: suspend () -> Boolean) = withTimeout(20_000) { while (!what()) delay(20) }

    @Test fun changesMadeOfflineAreSentLater() = runBlocking {
        val cloud = FakeCloud(); val a = Phone(cloud, FakeAuth(ana), FakeNetwork(on = false))
        val s = a.open().store
        s.addItem(item("Rice")); val milk = s.addItem(item("Milk")).id; s.deleteItem(milk)
        assertFalse(a.graph.sync()); assertEquals(2, a.graph.syncStatus.first().waiting)
        a.network.online.value = true // getting signal back is enough
        until { a.graph.syncStatus.first().let { it.waiting == 0 && it.lastSync != null } }
        assertEquals(listOf("Rice"), cloud.live(uid, "items").values.map { it["name"] })
        assertEquals(setOf("deleted", "updatedAt"), cloud.rows(uid, "items")[milk]!!.keys)
    }

    @Test fun theLaterChangeWinsOnBothPhones() = runBlocking {
        val cloud = FakeCloud(); val a = Phone(cloud, FakeAuth(ana)); val b = Phone(cloud, FakeAuth(ana), now = System.currentTimeMillis() + 60_000)
        val sa = a.open().store; val sb = b.open().store
        val id = sa.addItem(item("Rice")).id
        assertTrue(a.graph.sync()); assertTrue(b.graph.sync()); assertEquals(listOf("Rice"), sb.names())
        a.network.online.value = false; b.network.online.value = false
        sa.updateItem(id) { it.copy(qty = 2.0) }; sb.updateItem(id) { it.copy(qty = 7.0) }
        b.network.online.value = true; b.graph.sync(); a.network.online.value = true; a.graph.sync(); b.graph.sync()
        assertEquals(7.0, sa.dao.item(id)!!.qty, 0.0); assertEquals(7.0, sb.dao.item(id)!!.qty, 0.0)
        sb.deleteItem(id); b.graph.sync(); a.graph.sync()
        assertTrue(sa.names().isEmpty())
    }

    @Test fun aLostConnectionHalfwayLosesNothing() = runBlocking {
        val cloud = FakeCloud(); val a = Phone(cloud, FakeAuth(ana)); val s = a.open().store
        a.graph.sync(); a.network.online.value = false
        repeat(450) { s.addItem(item("Thing $it")) }
        cloud.dropAfter = cloud.pushes + 1
        a.network.online.value = true
        assertFalse(a.graph.sync())
        assertEquals(200, cloud.live(uid, "items").size); assertEquals(250, a.graph.syncStatus.first().waiting)
        cloud.dropAfter = Int.MAX_VALUE
        assertTrue(a.graph.sync())
        assertEquals(450, cloud.live(uid, "items").size); assertEquals(0, a.graph.syncStatus.first().waiting)
    }

    @Test fun oneRefusedRowDoesNotBlockTheRest() = runBlocking {
        val cloud = FakeCloud(); cloud.refuse = { it["name"] == "Bad" }
        val a = Phone(cloud, FakeAuth(ana)); val s = a.open().store
        s.addItem(item("Good")); s.addItem(item("Bad")); s.addItem(item("Fine"))
        assertFalse(a.graph.sync())
        assertEquals(setOf("Good", "Fine"), cloud.live(uid, "items").values.map { it["name"] }.toSet())
        assertEquals(1, a.graph.syncStatus.first().refused); assertEquals(1, a.graph.syncStatus.first().waiting)
    }

    @Test fun versionOneDataIsCopiedOnceAndLeftInPlace() = runBlocking {
        val cloud = FakeCloud()
        cloud.profiles[uid] = mapOf("email" to "ana@example.com", "name" to "Ana Reyes", "contactnumber" to "0917 555 0100", "profileURL" to "https://x/o/images%2F$uid%2Fme.jpg?alt=media")
        cloud.old(uid, "currentList", "i1", "itemName" to "Rice", "quantity" to 2L); cloud.old(uid, "currentList", "i2", "itemName" to "Milk", "quantity" to 1L)
        cloud.old(uid, "pastLists", "p1", "date" to "2024-03-09", "time" to "14:05:00", "items" to listOf(mapOf("itemName" to "Eggs", "quantity" to 12L)))
        cloud.dropAfter = 0
        val a = Phone(cloud, FakeAuth(ana)); val s = a.open().store
        assertFalse(a.graph.sync())
        assertEquals(listOf("Milk", "Rice"), s.names()); assertFalse("migratedAt" in cloud.profiles[uid]!!) // not marked before it is safe
        cloud.dropAfter = Int.MAX_VALUE
        assertTrue(a.graph.sync()); assertTrue(a.graph.sync())
        assertTrue("migratedAt" in cloud.profiles[uid]!!)
        assertEquals(2, cloud.live(uid, "items").size); assertEquals(1, cloud.live(uid, "trips").size)
        assertEquals(2, cloud.rows(uid, "currentList").size); assertEquals(1, cloud.rows(uid, "pastLists").size)
        val me = s.dao.profileNow()!!
        assertEquals(listOf("Ana Reyes", "0917 555 0100", "me.jpg"), listOf(me.name, me.contact, me.photo))
        val rice = s.dao.itemsNow(ShopList.FIRST).first { it.name == "Rice" }.id; s.deleteItem(rice); a.graph.sync()
        val b = Phone(cloud, FakeAuth(ana)); val sb = b.open().store; assertTrue(b.graph.sync())
        assertEquals(listOf("Milk"), sb.names()) // the second phone does not bring deleted things back
    }

    @Test fun twoPhonesMigratingAtOnceMakeNoDoubles() = runBlocking {
        val cloud = FakeCloud(); cloud.old(uid, "currentList", "i1", "itemName" to "Rice", "quantity" to 2L)
        val a = Phone(cloud, FakeAuth(ana), FakeNetwork(false)); val b = Phone(cloud, FakeAuth(ana), FakeNetwork(false)); val sa = a.open().store; val sb = b.open().store
        cloud.dropAfter = 0
        a.network.online.value = true; b.network.online.value = true; a.graph.sync(); b.graph.sync()
        cloud.dropAfter = Int.MAX_VALUE
        a.graph.sync(); b.graph.sync(); a.graph.sync()
        assertEquals(listOf("Rice"), sa.names()); assertEquals(listOf("Rice"), sb.names()); assertEquals(1, cloud.live(uid, "items").size)
    }

    @Test fun guestListsJoinTheAccountOnLogIn() = runBlocking {
        val cloud = FakeCloud()
        val other = Phone(cloud, FakeAuth(ana)); other.open().store.apply { addItem(item("Rice", 1.0)); addItem(item("Bread")) }; assertTrue(other.graph.sync())
        val a = Phone(cloud)
        a.graph.useWithoutAccount()
        val g = a.open().store; assertTrue(g.isGuest); g.addItem(item("rice", 3.0)); g.addItem(item("Corn"))
        a.graph.logIn("ana@example.com", "correct horse", true)
        until { a.open().store.let { !it.isGuest && it.names() == listOf("Bread", "Corn", "Rice") } }
        val s = a.open().store
        assertEquals(3.0, s.dao.itemsNow(ShopList.FIRST).first { it.name == "Rice" }.qty, 0.0)
        until { cloud.live(uid, "items").size == 3 }
        assertTrue(a.graph.sync()); assertTrue(g.dao.allItems().isEmpty()) // moved, not copied
        assertEquals(3, s.names().size)
    }

    @Test fun loggingInWhileOfflineKeepsGuestDataUntilItIsMerged() = runBlocking {
        val cloud = FakeCloud(); cloud.online = false; val a = Phone(cloud)
        a.graph.useWithoutAccount(); val g = a.open().store; g.addItem(item("Corn"))
        a.graph.logIn("ana@example.com", "correct horse", true); until { !a.open().store.isGuest }
        a.graph.sync(); assertEquals(1, g.dao.allItems().size)
        cloud.online = true; assertTrue(a.graph.sync()); assertEquals(listOf("Corn"), a.open().store.names())
    }

    @Test fun loggingOutClearsThePhoneOnlyWhenEverythingIsSaved() = runBlocking {
        val cloud = FakeCloud(); val a = Phone(cloud, FakeAuth(ana)); val s = a.open().store
        s.addItem(item("Rice")); assertTrue(a.graph.sync())
        a.graph.logOut(); assertEquals(Session.SignedOut, a.graph.session.value); assertTrue(s.dao.allItems().isEmpty())
        a.graph.logIn("ana@example.com", "correct horse", true); a.open(); assertTrue(a.graph.sync()); assertEquals(listOf("Rice"), a.open().store.names())
        cloud.online = false; a.network.online.value = false
        a.open().store.addItem(item("Milk")); a.graph.logOut()
        assertEquals(2, s.dao.allItems().size) // kept for the next log in
    }

    @Test fun rememberMeOffLogsOutOnAFreshStart() = runBlocking {
        val a = Phone(FakeCloud(), FakeAuth(ana)); val s = a.open().store
        a.graph.freshStart(); assertTrue(a.graph.session.value is Session.Open)
        a.settings.change { it.copy(rememberMe = false) }
        s.startShopping(ShopList.FIRST); a.graph.freshStart(); assertTrue(a.graph.session.value is Session.Open) // not in the middle of the shop
        s.stopShopping(ShopList.FIRST); a.graph.freshStart(); assertEquals(Session.SignedOut, a.graph.session.value)
    }

    @Test fun deletingTheAccountNeedsThePasswordAndLeavesNothing() = runBlocking {
        val cloud = FakeCloud(); cloud.old(uid, "currentList", "i1", "itemName" to "Rice", "quantity" to 2L)
        val auth = FakeAuth(ana); val a = Phone(cloud, auth); val s = a.open().store; assertTrue(a.graph.sync())
        try { a.graph.deleteAccount("wrong"); fail() } catch (e: AuthProblem) { assertEquals(AuthProblem.Kind.NO_MATCH, e.kind) }
        assertTrue(cloud.docs.isNotEmpty())
        a.graph.deleteAccount("correct horse")
        assertTrue(cloud.docs.isEmpty() && cloud.profiles.isEmpty()); assertTrue(s.dao.allItems().isEmpty()); assertTrue(auth.accounts.isEmpty())
    }

    @Test fun photosWaitForWifi() = runBlocking {
        val cloud = FakeCloud(); val a = Phone(cloud, FakeAuth(ana), FakeNetwork(on = true, wifi = false)); val s = a.open().store
        a.graph.photos.file(s.owner, "p.jpg").writeBytes(byteArrayOf(1, 2)); s.dao.addPhotos(listOf(com.kua.miguel.mobdeve.s11.argamosakuamp.data.Photo("p.jpg", 1)))
        s.addItem(item("Rice", photo = "p.jpg"))
        assertTrue(a.graph.sync()); assertTrue(cloud.photos.isEmpty()); assertEquals(1, a.graph.syncStatus.first().photosWaiting); assertTrue(a.background.later > 0)
        a.settings.change { it.copy(wifiOnly = false) }; assertTrue(a.graph.sync())
        assertEquals(setOf("$uid/p.jpg"), cloud.photos.keys); assertEquals(0, a.graph.syncStatus.first().photosWaiting)
        val b = Phone(cloud, FakeAuth(ana)); b.open(); b.graph.photos.file(s.owner, "p.jpg").delete()
        assertEquals(2, b.graph.photo("p.jpg")!!.readBytes().size)
    }
}
