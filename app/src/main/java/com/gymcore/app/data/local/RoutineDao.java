package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface RoutineDao {
    @Query("SELECT * FROM routines WHERE isDeleted = 0 ORDER BY id DESC")
    LiveData<List<RoutineEntity>> observeAll();

    @Query("SELECT * FROM routines WHERE isDeleted = 0 ORDER BY id DESC")
    List<RoutineEntity> getAll();

    @Query("SELECT * FROM routines ORDER BY id ASC")
    List<RoutineEntity> getAllForSync();

    @Query("SELECT * FROM routines WHERE uuid = :uuid LIMIT 1")
    RoutineEntity getByUuid(String uuid);

    @Query("SELECT * FROM routines WHERE id = :id LIMIT 1")
    RoutineEntity getById(long id);

    @Insert
    long insert(RoutineEntity routine);

    @Update
    void updateFromSync(RoutineEntity routine);

    @Query("UPDATE routines SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    void markSynced(String uuid, long updatedAt);

    @Query("UPDATE routines SET name = :name, exercise_names = :exerciseNames, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void update(long id, String name, String exerciseNames, long updatedAt);

    @Query("UPDATE routines SET name = :name, exercise_names = :exerciseNames, category = :category, " +
            "scheduledOrCreatedAt = :scheduledOrCreatedAt, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateFull(long id, String name, String exerciseNames, String category,
                    long scheduledOrCreatedAt, long updatedAt);

    @Query("UPDATE routines SET name = :name, exercise_names = :exerciseNames, " +
            "exercise_configs_json = :exerciseConfigsJson, category = :category, " +
            "scheduledOrCreatedAt = :scheduledOrCreatedAt, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateFullWithConfigs(long id, String name, String exerciseNames, String exerciseConfigsJson,
                               String category, long scheduledOrCreatedAt, long updatedAt);

    @Query("UPDATE routines SET name = :name, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateName(long id, String name, long updatedAt);

    @Query("UPDATE routines SET exercise_names = :exerciseNames, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateExerciseNames(long id, String exerciseNames, long updatedAt);

    @Query("UPDATE routines SET exercise_names = :exerciseNames, exercise_configs_json = :exerciseConfigsJson, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateExerciseConfigs(long id, String exerciseNames, String exerciseConfigsJson, long updatedAt);

    @Query("UPDATE routines SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);
}
