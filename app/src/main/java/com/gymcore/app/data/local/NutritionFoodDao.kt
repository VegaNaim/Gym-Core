package com.gymcore.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

data class FoodLastUsedRow(
    val foodId: String,
    val lastUsedAt: Long
)

@Dao
interface NutritionFoodDao {

    @Query("SELECT * FROM nutrition_foods ORDER BY lastUsedAt DESC, isMexicanDish DESC, nameEs ASC")
    fun getAllSync(): List<NutritionFoodEntity>

    @Query("SELECT * FROM nutrition_foods WHERE foodId = :foodId LIMIT 1")
    fun getByIdSync(foodId: String): NutritionFoodEntity?

    @Query("SELECT COUNT(*) FROM nutrition_foods")
    fun countSync(): Int

    @Query("SELECT MAX(catalogVersion) FROM nutrition_foods WHERE source = 'SEED_CATALOG'")
    fun getMaxSeedCatalogVersionSync(): Int?

    @Query(
        "SELECT * FROM nutrition_foods " +
            "WHERE normalizedName LIKE '%' || :normalizedQuery || '%' " +
            "OR searchTokens LIKE '%' || :normalizedQuery || '%' " +
            "ORDER BY CASE WHEN normalizedName LIKE :normalizedQuery || '%' THEN 0 ELSE 1 END, " +
            "lastUsedAt DESC, isMexicanDish DESC, nameEs ASC " +
            "LIMIT :limit"
    )
    fun searchSync(normalizedQuery: String, limit: Int): List<NutritionFoodEntity>

    @Query("SELECT * FROM nutrition_foods WHERE lastUsedAt > 0 ORDER BY lastUsedAt DESC LIMIT :limit")
    fun getRecentSync(limit: Int): List<NutritionFoodEntity>

    @Query("SELECT foodId, lastUsedAt FROM nutrition_foods WHERE lastUsedAt > 0")
    fun getLastUsedTimestampsSync(): List<FoodLastUsedRow>

    @Query("UPDATE nutrition_foods SET lastUsedAt = :timestamp WHERE foodId = :foodId")
    fun markUsedSync(foodId: String, timestamp: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAllSync(items: List<NutritionFoodEntity>)

    @Transaction
    fun seedPreservingRecents(items: List<NutritionFoodEntity>) {
        if (items.isEmpty()) return
        val existingLastUsed = getLastUsedTimestampsSync()
            .associate { it.foodId to it.lastUsedAt }
        if (existingLastUsed.isNotEmpty()) {
            for (item in items) {
                val prev = existingLastUsed[item.foodId]
                if (prev != null && prev > item.lastUsedAt) {
                    item.lastUsedAt = prev
                }
            }
        }
        upsertAllSync(items)
    }
}
