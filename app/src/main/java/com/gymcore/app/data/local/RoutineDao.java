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

    @Insert
    long insert(RoutineEntity routine);

    @Query("UPDATE routines SET name = :name, exercise_names = :exerciseNames, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void update(long id, String name, String exerciseNames, long updatedAt);

    @Query("UPDATE routines SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);
}
