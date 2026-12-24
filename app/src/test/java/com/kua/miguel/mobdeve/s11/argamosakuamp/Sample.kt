package com.kua.miguel.mobdeve.s11.argamosakuamp

import com.kua.miguel.mobdeve.s11.argamosakuamp.data.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Made-up data for tests and pictures. The people and shops do not exist. */
object Sample {
    private val today = LocalDate.now()
    private fun at(daysAgo: Long, h: Int, m: Int) = today.minusDays(daysAgo).atTime(LocalTime.of(h, m)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun item(name: String, qty: Double, unit: String, aisle: String, price: Long?, note: String? = null, brand: String? = null) =
        Item("", ShopList.FIRST, name, qty, unit, aisle, note, brand, price)

    suspend fun fill(s: Store, picked: Int = 0) {
        for (i in listOf(
            item("Mangoes", 3.0, "pc", "fruit", 4000), item("Bananas", 6.0, "pc", "fruit", 1000), item("Brown bread", 1.0, "pack", "bakery", 8500, "Sliced, for sandwiches"),
            item("Fresh milk", 2.0, "l", "dairy", 9500, brand = "Bukid"), item("Eggs", 12.0, "pc", "dairy", 900), item("Chicken", 1.0, "kg", "meat", 21000),
            item("Rice", 5.0, "kg", "pantry", 5800), item("Cooking oil", 1.0, "bottle", "pantry", 14500), item("Dish soap", 1.0, "bottle", "home", 6500),
        )) s.addItem(i)
        s.dao.itemsNow(ShopList.FIRST).take(picked).forEachIndexed { n, i -> s.updateItem(i.id) { it.copy(state = Item.PICKED, paid = if (n == 1) 1200 else null) } }
        val party = s.saveList(null, "Birthday party", "plum", "drinks", 250000)
        for ((n, q) in listOf("Pasta" to 3.0, "Juice" to 4.0, "Ice cream" to 2.0)) s.addItem(Item("", party, n, q, aisle = "other"))
        s.saveList(null, "Lola’s medicine", "blue", "health", null)
        val old = s.saveList(null, "Beach trip", "teal", "other", null); s.updateList(old) { it.copy(archived = true) }

        data class L(val name: String, val qty: Double, val unit: String, val aisle: String, val price: Long, val paid: Long? = null, val picked: Boolean = true)
        val rice = L("Rice", 5.0, "kg", "pantry", 5800); val eggs = L("Eggs", 12.0, "pc", "dairy", 900, 950); val milk = L("Fresh milk", 2.0, "l", "dairy", 9500)
        val chicken = L("Chicken", 1.5, "kg", "meat", 21000, 22000); val mango = L("Mangoes", 4.0, "pc", "fruit", 4000); val bread = L("Brown bread", 1.0, "pack", "bakery", 8500)
        val oil = L("Cooking oil", 1.0, "bottle", "pantry", 14500); val soap = L("Dish soap", 1.0, "bottle", "home", 6500, picked = false)
        val trips = listOf(
            Triple(2L, "Mabini Market", listOf(rice, eggs, milk, chicken, mango, soap)), Triple(9L, "Sari Mart", listOf(eggs, milk.copy(paid = 9900), bread, oil)),
            Triple(37L, "Mabini Market", listOf(rice.copy(paid = 5600), eggs, chicken, bread)), Triple(44L, "Sari Mart", listOf(milk, mango, rice.copy(paid = 6100))),
            Triple(70L, "Mabini Market", listOf(rice.copy(paid = 5400), eggs, milk, oil, chicken)), Triple(100L, "Mabini Market", listOf(rice.copy(paid = 5300), eggs, bread)),
        )
        trips.forEachIndexed { n, (ago, store, lines) ->
            val id = "sample$n"
            TripTable.put(
                s.dao,
                listOf(
                    TripWithLines(
                        Trip(id, ShopList.FIRST, "Groceries", store, at(ago, 16, 10), at(ago, 17, 5), budget = 100000, updatedAt = 1),
                        lines.mapIndexed { k, l -> TripLine(lineId(id, k), id, null, l.name, l.qty, l.unit, l.aisle, null, l.price, l.paid, l.picked, !l.picked, position = k) },
                    ),
                ),
            )
        }
        val day = today.toEpochDay()
        for (p in listOf(
            PantryItem("rice", "Rice", 0.5, "kg", "pantry", 1.0), PantryItem("eggs", "Eggs", 2.0, "pc", "dairy", 3.0, day + 2), PantryItem("oil", "Cooking oil", 2.0, "bottle", "pantry", 1.0),
            PantryItem("pasta", "Pasta", 3.0, "pack", "pantry", 1.0, day + 200), PantryItem("salt", "Salt", 250.0, "g", "pantry", 50.0),
        )) s.savePantry(p)
        fun r(name: String, qty: Double, unit: String, aisle: String) = RecipeLine("", "", name, qty, unit, aisle)
        s.saveRecipe(
            Recipe("adobo", "Chicken adobo", 4, "Simmer the chicken in the vinegar, soy sauce and garlic for 40 minutes. Fry the pieces until brown, then pour the sauce back over."),
            listOf(r("Chicken", 1.0, "kg", "meat"), r("Vinegar", 0.5, "bottle", "pantry"), r("Soy sauce", 0.5, "bottle", "pantry"), r("Garlic", 1.0, "pc", "fruit"), r("Rice", 1.0, "kg", "pantry"), r("Cooking oil", 1.0, "bottle", "pantry")),
        )
        s.saveRecipe(Recipe("pasta", "Tuna pasta", 6), listOf(r("Pasta", 2.0, "pack", "pantry"), r("Tuna", 3.0, "can", "pantry"), r("Fresh milk", 0.5, "l", "dairy")))
        s.saveProfile { it.copy(name = "Ana Reyes", birthday = "1998-04-12", contact = "0917 555 0100") }
    }
}
