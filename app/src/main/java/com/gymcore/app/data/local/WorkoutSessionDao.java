package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface WorkoutSessionDao {
    @Query("SELECT * FROM sessions WHERE isDeleted = 0 ORDER BY id DESC")
    LiveData<List<WorkoutSessionEntity>> observeAll();

    @Insert
    long insert(WorkoutSessionEntity session);

    @Query("UPDATE sessions SET duration_seconds = :durationSeconds, is_finished = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void finish(long id, long durationSeconds, long updatedAt);
}
