package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure

/**
 * Every row that can sync carries three marks: when it last changed, whether it was deleted (kept so the
 * deletion can sync and be undone) and whether the change still has to reach the account.
 */
interface Synced {
    val id: String
    val updatedAt: Long
    val deleted: Boolean
    val dirty: Boolean
}

@Entity(tableName = "lists")
data class ShopList(
    @PrimaryKey override val id: String,
    val name: String,
    val color: String = "green",
    val icon: String = "other",
    val position: Double = 0.0,
    val archived: Boolean = false,
    val budget: Long? = null,
    val sort: String = SORT_AISLE,
    val store: String? = null,
    /** When shopping started. Null when nobody is shopping with this list. */
    val shoppingSince: Long? = null,
    val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val dirty: Boolean = false,
) : Synced {
    companion object {
        /** The list every phone starts with. A fixed id, so two phones never make two of them. */
        const val FIRST = "groceries"
        const val SORT_AISLE = "aisle"
        const val SORT_OWN = "own"
        const val SORT_NAME = "name"
        const val SORT_RECENT = "recent"
        val sorts = listOf(SORT_AISLE, SORT_OWN, SORT_NAME, SORT_RECENT)
        val colors = listOf("green", "blue", "orange", "plum", "red", "teal")
    }
}

@Entity(tableName = "items", indices = [Index("listId")])
data class Item(
    @PrimaryKey override val id: String,
    val listId: String,
    val name: String,
    val qty: Double = 1.0,
    val unit: String = "pc",
    val aisle: String = "other",
    val note: String? = null,
    val brand: String? = null,
    /** Expected price of one priced unit, in cents. */
    val price: Long? = null,
    /** Price seen in the shop, in cents. */
    val paid: Long? = null,
    /** File name of the photo, on this phone and in the account. */
    val photo: String? = null,
    val position: Double = 0.0,
    val state: Int = TODO,
    val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val dirty: Boolean = false,
) : Synced {
    val measure: Measure get() = Measure.of(unit)

    companion object {
        const val TODO = 0
        const val PICKED = 1
        const val NOT_FOUND = 2
    }
}

@Entity(tableName = "trips")
data class Trip(
    @PrimaryKey override val id: String,
    val listId: String? = null,
    val listName: String = "",
    val store: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long,
    val budget: Long? = null,
    /** Amount on the receipt, when it was typed in. Otherwise the items are added up. */
    val total: Long? = null,
    val receipt: String? = null,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val dirty: Boolean = false,
) : Synced

/** One item of a finished trip. Saved and synced together with its trip. */
@Entity(tableName = "trip_lines", indices = [Index("tripId")])
data class TripLine(
    @PrimaryKey val id: String,
    val tripId: String,
    /** The list item it came from, so finishing can be undone. */
    val itemId: String? = null,
    val name: String,
    val qty: Double = 1.0,
    val unit: String = "pc",
    val aisle: String = "other",
    val brand: String? = null,
    val price: Long? = null,
    val paid: Long? = null,
    val picked: Boolean = true,
    val notFound: Boolean = false,
    val photo: String? = null,
    val position: Int = 0,
)

data class TripWithLines(
    @Embedded val trip: Trip,
    @Relation(parentColumn = "id", entityColumn = "tripId") val unordered: List<TripLine>,
) : Synced {
    val lines: List<TripLine> get() = unordered.sortedBy { it.position }
    override val id: String get() = trip.id
    override val updatedAt: Long get() = trip.updatedAt
    override val deleted: Boolean get() = trip.deleted
    override val dirty: Boolean get() = trip.dirty
}

@Entity(tableName = "pantry")
data class PantryItem(
    @PrimaryKey override val id: String,
    val name: String,
    val qty: Double = 1.0,
    val unit: String = "pc",
    val aisle: String = "other",
    /** At this amount or less it is running low. */
    val lowAt: Double = 1.0,
    /** Best before, as days since 1970. */
    val expires: Long? = null,
    val photo: String? = null,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val dirty: Boolean = false,
) : Synced

@Entity(tableName = "recipes")
data class Recipe(
    @PrimaryKey override val id: String,
    val name: String,
    val servings: Int = 4,
    val method: String? = null,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val dirty: Boolean = false,
) : Synced

@Entity(tableName = "recipe_lines", indices = [Index("recipeId")])
data class RecipeLine(
    @PrimaryKey val id: String,
    val recipeId: String,
    val name: String,
    val qty: Double = 1.0,
    val unit: String = "pc",
    val aisle: String = "other",
    val position: Int = 0,
)

data class RecipeWithLines(
    @Embedded val recipe: Recipe,
    @Relation(parentColumn = "id", entityColumn = "recipeId") val unordered: List<RecipeLine>,
) : Synced {
    val lines: List<RecipeLine> get() = unordered.sortedBy { it.position }
    override val id: String get() = recipe.id
    override val updatedAt: Long get() = recipe.updatedAt
    override val deleted: Boolean get() = recipe.deleted
    override val dirty: Boolean get() = recipe.dirty
}

@Entity(tableName = "aisles")
data class Aisle(
    @PrimaryKey override val id: String,
    val name: String,
    val icon: String = "other",
    val position: Double = 0.0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val dirty: Boolean = false,
) : Synced

/** The account holder's own details. One row. */
@Entity(tableName = "profile")
data class Profile(
    @PrimaryKey val id: String = "me",
    val name: String = "",
    val birthday: String = "",
    val contact: String = "",
    val photo: String? = null,
    val updatedAt: Long = 0,
    val dirty: Boolean = false,
)

/** Photos made on this phone, and whether each has reached the account. */
@Entity(tableName = "photos")
data class Photo(@PrimaryKey val name: String, val createdAt: Long, val uploaded: Boolean = false)

/** Small facts about the sync itself: where each collection was read up to, and when. */
@Entity(tableName = "meta")
data class Meta(@PrimaryKey val key: String, val value: String)
