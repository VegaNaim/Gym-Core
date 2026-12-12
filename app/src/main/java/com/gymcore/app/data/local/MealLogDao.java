package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.ColumnInfo;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface MealLogDao {
    @Query("SELECT * FROM meal_logs WHERE isDeleted = 0 " +
            "AND dateEpochMillis >= :startOfDay AND dateEpochMillis < :startOfNextDay " +
            "ORDER BY dateEpochMillis ASC, id ASC")
    LiveData<List<MealLogEntity>> observeForDay(long startOfDay, long startOfNextDay);

    @Query("SELECT COALESCE(SUM(calories), 0) AS calories, " +
            "COALESCE(SUM(proteinGrams), 0) AS proteinGrams, " +
            "COALESCE(SUM(carbsGrams), 0) AS carbsGrams, " +
            "COALESCE(SUM(fatGrams), 0) AS fatGrams FROM meal_logs " +
            "WHERE isDeleted = 0 AND dateEpochMillis >= :startOfDay " +
            "AND dateEpochMillis < :startOfNextDay")
    LiveData<DailyTotals> observeTotalsForDay(long startOfDay, long startOfNextDay);

    @Insert
    long insert(MealLogEntity mealLog);

    @Query("SELECT * FROM meal_logs ORDER BY id ASC")
    List<MealLogEntity> getAllForSync();

    @Query("SELECT * FROM meal_logs WHERE uuid = :uuid LIMIT 1")
    MealLogEntity getByUuid(String uuid);

    @Query("UPDATE meal_logs SET foodName = :foodName, calories = :calories, " +
            "proteinGrams = :proteinGrams, carbsGrams = :carbsGrams, fatGrams = :fatGrams, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void update(long id, String foodName, double calories, double proteinGrams,
                double carbsGrams, double fatGrams, long updatedAt);

    @Query("UPDATE meal_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);

    @Query("UPDATE meal_logs SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    void markSynced(String uuid, long updatedAt);

    @Update
    void updateFromSync(MealLogEntity mealLog);

    class DailyTotals {
        @ColumnInfo(name = "calories")
        public double calories;

        @ColumnInfo(name = "proteinGrams")
        public double proteinGrams;

        @ColumnInfo(name = "carbsGrams")
        public double carbsGrams;

        @ColumnInfo(name = "fatGrams")
        public double fatGrams;
    }
}
