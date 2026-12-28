package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface MealLogDao {
    @Query(
        "SELECT * FROM meal_logs WHERE isDeleted = 0 " +
            "AND dateEpochMillis >= :startOfDay AND dateEpochMillis < :startOfNextDay " +
            "ORDER BY dateEpochMillis ASC, id ASC"
    )
    fun observeForDay(startOfDay: Long, startOfNextDay: Long): LiveData<List<MealLogEntity>>

    @Query(
        "SELECT * FROM meal_logs WHERE isDeleted = 0 " +
            "AND dateEpochMillis >= :startEpochMillis AND dateEpochMillis < :endEpochMillis " +
            "ORDER BY dateEpochMillis ASC, id ASC"
    )
    fun getForRangeSync(startEpochMillis: Long, endEpochMillis: Long): List<MealLogEntity>

    @Query(
        "SELECT * FROM meal_logs WHERE isDeleted = 0 " +
            "AND dateEpochMillis >= :sinceEpochMillis " +
            "ORDER BY dateEpochMillis ASC, id ASC"
    )
    fun observeActiveSince(sinceEpochMillis: Long): LiveData<List<MealLogEntity>>

    @Query(
        "SELECT COALESCE(SUM(calories), 0) AS calories, " +
            "COALESCE(SUM(proteinGrams), 0) AS proteinGrams, " +
            "COALESCE(SUM(carbsGrams), 0) AS carbsGrams, " +
            "COALESCE(SUM(fatGrams), 0) AS fatGrams FROM meal_logs " +
            "WHERE isDeleted = 0 AND dateEpochMillis >= :startOfDay " +
            "AND dateEpochMillis < :startOfNextDay"
    )
    fun observeTotalsForDay(startOfDay: Long, startOfNextDay: Long): LiveData<DailyTotals>

    @Insert
    fun insert(mealLog: MealLogEntity): Long

    @Query("SELECT * FROM meal_logs ORDER BY id ASC")
    fun getAllForSync(): List<MealLogEntity>

    @Query("SELECT * FROM meal_logs WHERE uuid = :uuid LIMIT 1")
    fun getByUuid(uuid: String): MealLogEntity?

    @Query(
        "UPDATE meal_logs SET foodName = :foodName, calories = :calories, " +
            "proteinGrams = :proteinGrams, carbsGrams = :carbsGrams, fatGrams = :fatGrams, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :id"
    )
    fun update(
        id: Long,
        foodName: String,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        updatedAt: Long
    )

    @Query(
        "UPDATE meal_logs SET mealType = :mealType, foodName = :foodName, calories = :calories, " +
            "proteinGrams = :proteinGrams, carbsGrams = :carbsGrams, fatGrams = :fatGrams, " +
            "dateEpochMillis = :dateEpochMillis, mealTag = :mealTag, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :id"
    )
    fun updateFull(
        id: Long,
        mealType: String,
        foodName: String,
        calories: Double,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        dateEpochMillis: Long,
        mealTag: String,
        updatedAt: Long
    )

    @Query("SELECT COUNT(*) FROM meal_logs WHERE isDeleted = 0 AND mealType = :mealType")
    fun countActiveByMealType(mealType: String): Int

    @Query(
        "UPDATE meal_logs SET mealType = :newMealType, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE mealType = :oldMealType AND isDeleted = 0"
    )
    fun reassignMealType(oldMealType: String, newMealType: String, updatedAt: Long)

    @Query(
        "UPDATE meal_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE mealType = :mealType AND isDeleted = 0"
    )
    fun markDeletedByMealType(mealType: String, updatedAt: Long)

    @Query("UPDATE meal_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun markDeleted(id: Long, updatedAt: Long)

    @Query("UPDATE meal_logs SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    fun markSynced(uuid: String, updatedAt: Long)

    @Update
    fun updateFromSync(mealLog: MealLogEntity)

    class DailyTotals {
        @ColumnInfo(name = "calories")
        @JvmField
        var calories: Double = 0.0

        @ColumnInfo(name = "proteinGrams")
        @JvmField
        var proteinGrams: Double = 0.0

        @ColumnInfo(name = "carbsGrams")
        @JvmField
        var carbsGrams: Double = 0.0

        @ColumnInfo(name = "fatGrams")
        @JvmField
        var fatGrams: Double = 0.0
    }
}
