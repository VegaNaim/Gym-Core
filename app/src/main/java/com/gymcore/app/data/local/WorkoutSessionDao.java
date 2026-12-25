package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface WorkoutSessionDao {
    @Query("SELECT * FROM sessions WHERE isDeleted = 0 ORDER BY id DESC")
    LiveData<List<WorkoutSessionEntity>> observeAll();

    @Query("SELECT * FROM sessions WHERE isDeleted = 0 AND is_finished = 1 " +
            "ORDER BY COALESCE(start_timestamp, updatedAt) DESC, id DESC")
    LiveData<List<WorkoutSessionEntity>> observeFinishedSessions();

    @Insert
    long insert(WorkoutSessionEntity session);

    @Query("SELECT * FROM sessions ORDER BY id ASC")
    List<WorkoutSessionEntity> getAllForSync();

    @Query("SELECT * FROM sessions WHERE uuid = :uuid LIMIT 1")
    WorkoutSessionEntity getByUuid(String uuid);

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    WorkoutSessionEntity getById(long id);

    @Query("SELECT * FROM sessions WHERE isDeleted = 0 AND is_finished = 0 ORDER BY start_timestamp DESC, id DESC LIMIT 1")
    WorkoutSessionEntity getLatestUnfinishedSession();

    @Query("UPDATE sessions SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);

    @Update
    void updateFromSync(WorkoutSessionEntity session);

    @Query("UPDATE sessions SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    void markSynced(String uuid, long updatedAt);

    @Query("UPDATE sessions SET duration_seconds = :durationSeconds, is_finished = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void finish(long id, long durationSeconds, long updatedAt);

    @Query("UPDATE sessions SET session_name = :sessionName, updatedAt = :updatedAt, isSynced = 0 WHERE routine_id = :routineId")
    void updateNamesForRoutine(long routineId, String sessionName, long updatedAt);

    @Query("UPDATE sessions SET session_name = :sessionName, updatedAt = :updatedAt, isSynced = 0 WHERE id = :sessionId")
    void updateSessionName(long sessionId, String sessionName, long updatedAt);

    @Query("UPDATE sessions SET session_name = :sessionName, category = :category, " +
            "start_timestamp = :startTimestamp, updatedAt = :updatedAt, isSynced = 0 WHERE id = :sessionId")
    void updateSessionMetadata(long sessionId, String sessionName, String category,
                               long startTimestamp, long updatedAt);

    @Query("UPDATE sessions SET session_name = :sessionName, category = :category, " +
            "start_timestamp = :startTimestamp, duration_seconds = :durationSeconds, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :sessionId")
    void updateFullSessionMetadata(long sessionId, String sessionName, String category,
                                   long startTimestamp, long durationSeconds, long updatedAt);
}
