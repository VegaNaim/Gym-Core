package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface MealGroupDao {
    @Query("SELECT * FROM meal_groups WHERE isDeleted = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeActive(): LiveData<List<MealGroupEntity>>

    @Query("SELECT * FROM meal_groups WHERE isDeleted = 0 ORDER BY sortOrder ASC, id ASC")
    fun getActiveSync(): List<MealGroupEntity>

    @Query("SELECT * FROM meal_groups ORDER BY sortOrder ASC, id ASC")
    fun getAllForSync(): List<MealGroupEntity>

    @Query("SELECT * FROM meal_groups WHERE uuid = :uuid LIMIT 1")
    fun getByUuid(uuid: String): MealGroupEntity?

    @Query("SELECT COUNT(*) FROM meal_groups")
    fun countAll(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM meal_groups")
    fun getMaxSortOrder(): Int

    @Insert
    fun insert(group: MealGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertIgnore(group: MealGroupEntity): Long

    @Query("UPDATE meal_groups SET name = :name, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun updateName(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE meal_groups SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun markDeleted(id: Long, updatedAt: Long)

    @Query("UPDATE meal_groups SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    fun markSynced(uuid: String, updatedAt: Long)

    @Update
    fun updateFromSync(group: MealGroupEntity)
}
