package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines WHERE isDeleted = 0 ORDER BY id DESC")
    fun observeAll(): LiveData<List<RoutineEntity>>

    @Query("SELECT * FROM routines WHERE isDeleted = 0 ORDER BY id DESC")
    fun getAll(): List<RoutineEntity>

    @Query("SELECT * FROM routines ORDER BY id ASC")
    fun getAllForSync(): List<RoutineEntity>

    @Query("SELECT * FROM routines WHERE uuid = :uuid LIMIT 1")
    fun getByUuid(uuid: String): RoutineEntity?

    @Query("SELECT * FROM routines WHERE id = :id LIMIT 1")
    fun getById(id: Long): RoutineEntity?

    @Insert
    fun insert(routine: RoutineEntity): Long

    @Update
    fun updateFromSync(routine: RoutineEntity)

    @Query("UPDATE routines SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    fun markSynced(uuid: String, updatedAt: Long)

    @Query("UPDATE routines SET name = :name, exercise_names = :exerciseNames, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun update(id: Long, name: String, exerciseNames: String?, updatedAt: Long)

    @Query(
        "UPDATE routines SET name = :name, exercise_names = :exerciseNames, category = :category, " +
            "scheduledOrCreatedAt = :scheduledOrCreatedAt, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id"
    )
    fun updateFull(
        id: Long,
        name: String,
        exerciseNames: String?,
        category: String,
        scheduledOrCreatedAt: Long,
        updatedAt: Long
    )

    @Query(
        "UPDATE routines SET name = :name, exercise_names = :exerciseNames, " +
            "exercise_configs_json = :exerciseConfigsJson, category = :category, " +
            "scheduledOrCreatedAt = :scheduledOrCreatedAt, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id"
    )
    fun updateFullWithConfigs(
        id: Long,
        name: String,
        exerciseNames: String?,
        exerciseConfigsJson: String,
        category: String,
        scheduledOrCreatedAt: Long,
        updatedAt: Long
    )

    @Query("UPDATE routines SET name = :name, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun updateName(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE routines SET exercise_names = :exerciseNames, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun updateExerciseNames(id: Long, exerciseNames: String?, updatedAt: Long)

    @Query(
        "UPDATE routines SET exercise_names = :exerciseNames, exercise_configs_json = :exerciseConfigsJson, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :id"
    )
    fun updateExerciseConfigs(
        id: Long,
        exerciseNames: String?,
        exerciseConfigsJson: String,
        updatedAt: Long
    )

    @Query("UPDATE routines SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun markDeleted(id: Long, updatedAt: Long)
}
