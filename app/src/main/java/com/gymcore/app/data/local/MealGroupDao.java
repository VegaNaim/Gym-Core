package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface MealGroupDao {
    @Query("SELECT * FROM meal_groups WHERE isDeleted = 0 ORDER BY sortOrder ASC, id ASC")
    LiveData<List<MealGroupEntity>> observeActive();

    @Query("SELECT * FROM meal_groups WHERE isDeleted = 0 ORDER BY sortOrder ASC, id ASC")
    List<MealGroupEntity> getActiveSync();

    @Query("SELECT * FROM meal_groups ORDER BY sortOrder ASC, id ASC")
    List<MealGroupEntity> getAllForSync();

    @Query("SELECT * FROM meal_groups WHERE uuid = :uuid LIMIT 1")
    MealGroupEntity getByUuid(String uuid);

    @Query("SELECT COUNT(*) FROM meal_groups")
    int countAll();

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM meal_groups")
    int getMaxSortOrder();

    @Insert
    long insert(MealGroupEntity group);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIgnore(MealGroupEntity group);

    @Query("UPDATE meal_groups SET name = :name, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateName(long id, String name, long updatedAt);

    @Query("UPDATE meal_groups SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);

    @Query("UPDATE meal_groups SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    void markSynced(String uuid, long updatedAt);

    @Update
    void updateFromSync(MealGroupEntity group);
}
