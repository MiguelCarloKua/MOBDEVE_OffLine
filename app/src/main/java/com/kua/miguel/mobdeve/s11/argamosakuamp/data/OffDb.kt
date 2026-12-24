package com.kua.miguel.mobdeve.s11.argamosakuamp.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OffDao {
    // Lists
    @Query("SELECT * FROM lists WHERE deleted = 0 ORDER BY position, createdAt") fun lists(): Flow<List<ShopList>>
    @Query("SELECT * FROM lists WHERE id = :id") suspend fun list(id: String): ShopList?
    @Query("SELECT * FROM lists") suspend fun allLists(): List<ShopList>
    @Upsert suspend fun putLists(rows: List<ShopList>)

    // Items
    @Query("SELECT * FROM items WHERE deleted = 0 AND listId = :listId ORDER BY position, createdAt") fun items(listId: String): Flow<List<Item>>
    @Query("SELECT * FROM items WHERE deleted = 0 ORDER BY position, createdAt") fun everyItem(): Flow<List<Item>>
    @Query("SELECT * FROM items WHERE deleted = 0 AND listId = :listId ORDER BY position, createdAt") suspend fun itemsNow(listId: String): List<Item>
    @Query("SELECT * FROM items WHERE id = :id") suspend fun item(id: String): Item?
    @Query("SELECT * FROM items") suspend fun allItems(): List<Item>
    @Query("SELECT MAX(position) FROM items WHERE listId = :listId") suspend fun lastPosition(listId: String): Double?
    @Upsert suspend fun putItems(rows: List<Item>)

    // Trips
    @Transaction @Query("SELECT * FROM trips WHERE deleted = 0 ORDER BY finishedAt DESC") fun trips(): Flow<List<TripWithLines>>
    @Transaction @Query("SELECT * FROM trips WHERE id = :id") suspend fun trip(id: String): TripWithLines?
    @Transaction @Query("SELECT * FROM trips") suspend fun allTrips(): List<TripWithLines>
    @Upsert suspend fun putTrips(rows: List<Trip>)
    @Upsert suspend fun putTripLines(rows: List<TripLine>)
    @Query("DELETE FROM trip_lines WHERE tripId = :tripId") suspend fun dropTripLines(tripId: String)

    // Pantry
    @Query("SELECT * FROM pantry WHERE deleted = 0 ORDER BY name COLLATE NOCASE") fun pantry(): Flow<List<PantryItem>>
    @Query("SELECT * FROM pantry WHERE id = :id") suspend fun pantryItem(id: String): PantryItem?
    @Query("SELECT * FROM pantry") suspend fun allPantry(): List<PantryItem>
    @Upsert suspend fun putPantry(rows: List<PantryItem>)

    // Recipes
    @Transaction @Query("SELECT * FROM recipes WHERE deleted = 0 ORDER BY name COLLATE NOCASE") fun recipes(): Flow<List<RecipeWithLines>>
    @Transaction @Query("SELECT * FROM recipes WHERE id = :id") suspend fun recipe(id: String): RecipeWithLines?
    @Transaction @Query("SELECT * FROM recipes") suspend fun allRecipes(): List<RecipeWithLines>
    @Upsert suspend fun putRecipes(rows: List<Recipe>)
    @Upsert suspend fun putRecipeLines(rows: List<RecipeLine>)
    @Query("DELETE FROM recipe_lines WHERE recipeId = :recipeId") suspend fun dropRecipeLines(recipeId: String)

    // Aisles
    @Query("SELECT * FROM aisles WHERE deleted = 0 ORDER BY position, name") fun aisles(): Flow<List<Aisle>>
    @Query("SELECT * FROM aisles WHERE id = :id") suspend fun aisle(id: String): Aisle?
    @Query("SELECT * FROM aisles") suspend fun allAisles(): List<Aisle>
    @Upsert suspend fun putAisles(rows: List<Aisle>)

    // Profile, photos, sync marks
    @Query("SELECT * FROM profile WHERE id = 'me'") fun profile(): Flow<Profile?>
    @Query("SELECT * FROM profile WHERE id = 'me'") suspend fun profileNow(): Profile?
    @Upsert suspend fun putProfile(row: Profile)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addPhotos(rows: List<Photo>)
    @Query("SELECT * FROM photos") suspend fun photos(): List<Photo>
    @Query("UPDATE photos SET uploaded = 1 WHERE name = :name") suspend fun photoUploaded(name: String)
    @Query("DELETE FROM photos WHERE name = :name") suspend fun dropPhoto(name: String)
    @Query("SELECT value FROM meta WHERE `key` = :key") suspend fun meta(key: String): String?
    @Query("SELECT value FROM meta WHERE `key` = :key") fun metaFlow(key: String): Flow<String?>
    @Upsert suspend fun putMeta(row: Meta)
    @Query("DELETE FROM meta") suspend fun dropMeta()

    /** How many changes have not reached the account yet. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM lists WHERE dirty = 1) + (SELECT COUNT(*) FROM items WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM trips WHERE dirty = 1) + (SELECT COUNT(*) FROM pantry WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM recipes WHERE dirty = 1) + (SELECT COUNT(*) FROM aisles WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM profile WHERE dirty = 1)",
    )
    fun waiting(): Flow<Int>

    /** Goes up with every edit, even of a row that was already waiting. */
    @Query(
        "SELECT MAX(COALESCE((SELECT MAX(updatedAt) FROM lists WHERE dirty = 1), 0), COALESCE((SELECT MAX(updatedAt) FROM items WHERE dirty = 1), 0), " +
            "COALESCE((SELECT MAX(updatedAt) FROM trips WHERE dirty = 1), 0), COALESCE((SELECT MAX(updatedAt) FROM pantry WHERE dirty = 1), 0), " +
            "COALESCE((SELECT MAX(updatedAt) FROM recipes WHERE dirty = 1), 0), COALESCE((SELECT MAX(updatedAt) FROM aisles WHERE dirty = 1), 0), " +
            "COALESCE((SELECT MAX(updatedAt) FROM profile WHERE dirty = 1), 0))",
    )
    fun newestWaiting(): Flow<Long>

    /** Photos something still shows that are not in the account yet. */
    @Query(
        "SELECT COUNT(*) FROM photos WHERE uploaded = 0 AND (name IN (SELECT photo FROM items WHERE deleted = 0) OR " +
            "name IN (SELECT receipt FROM trips WHERE deleted = 0) OR name IN (SELECT photo FROM pantry WHERE deleted = 0) OR " +
            "name IN (SELECT l.photo FROM trip_lines l JOIN trips t ON t.id = l.tripId WHERE t.deleted = 0) OR name IN (SELECT photo FROM profile))",
    )
    fun photosWaiting(): Flow<Int>

    // A row is only marked as synced when it has not changed again since it was sent.
    @Query("UPDATE lists SET dirty = 0 WHERE id = :id AND updatedAt = :at") suspend fun cleanList(id: String, at: Long)
    @Query("UPDATE items SET dirty = 0 WHERE id = :id AND updatedAt = :at") suspend fun cleanItem(id: String, at: Long)
    @Query("UPDATE trips SET dirty = 0 WHERE id = :id AND updatedAt = :at") suspend fun cleanTrip(id: String, at: Long)
    @Query("UPDATE pantry SET dirty = 0 WHERE id = :id AND updatedAt = :at") suspend fun cleanPantry(id: String, at: Long)
    @Query("UPDATE recipes SET dirty = 0 WHERE id = :id AND updatedAt = :at") suspend fun cleanRecipe(id: String, at: Long)
    @Query("UPDATE aisles SET dirty = 0 WHERE id = :id AND updatedAt = :at") suspend fun cleanAisle(id: String, at: Long)
    @Query("UPDATE profile SET dirty = 0 WHERE updatedAt = :at") suspend fun cleanProfile(at: Long)
}

@Database(
    entities = [
        ShopList::class, Item::class, Trip::class, TripLine::class, PantryItem::class, Recipe::class, RecipeLine::class,
        Aisle::class, Profile::class, Photo::class, Meta::class,
    ],
    version = 1,
)
abstract class OffDb : RoomDatabase() {
    abstract fun dao(): OffDao

    companion object {
        /** Each account has its own file, and so does using the app without one, so they can never mix. */
        fun open(context: Context, owner: String): OffDb = Room.databaseBuilder(context, OffDb::class.java, "offline_$owner.db").build()
        fun delete(context: Context, owner: String) = context.deleteDatabase("offline_$owner.db")
    }
}
