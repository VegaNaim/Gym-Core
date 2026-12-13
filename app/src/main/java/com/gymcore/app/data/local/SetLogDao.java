package com.gymcore.app.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import androidx.room.ColumnInfo;

import java.util.List;

@Dao
public interface SetLogDao {
    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 ORDER BY id ASC")
    LiveData<List<SetLogEntity>> observeAll();

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId ORDER BY set_number ASC, id ASC")
    LiveData<List<SetLogEntity>> observeForSession(long sessionId);

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId ORDER BY id ASC")
    List<SetLogEntity> getForSessionSync(long sessionId);

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:exerciseName) ORDER BY set_number ASC, id ASC")
    LiveData<List<SetLogEntity>> observeForExercise(long sessionId, String exerciseName);

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:exerciseName) ORDER BY set_number ASC, id ASC")
    List<SetLogEntity> getForExercise(long sessionId, String exerciseName);

    @Query("SELECT sl.* FROM set_logs sl JOIN sessions s ON s.id = sl.session_id " +
            "WHERE sl.isDeleted = 0 AND sl.is_completed = 1 " +
            "AND LOWER(sl.exercise_name) = LOWER(:exerciseName) " +
            "AND (s.is_finished = 1 OR s.id = :currentSessionId) " +
            "AND UPPER(COALESCE(sl.set_type, 'NORMAL')) != 'WARMUP'")
    List<SetLogEntity> getCompletedSetsForPrComparison(String exerciseName, long currentSessionId);

    @Query("SELECT DISTINCT s.id FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND LOWER(sl.exercise_name) = LOWER(:exerciseName) AND s.id != :currentSessionId AND s.is_finished = 1 ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1")
    Long getPreviousFinishedSessionId(String exerciseName, long currentSessionId);

    @Query("SELECT DISTINCT s.id FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND LOWER(sl.exercise_name) = LOWER(:exerciseName) AND s.id != :currentSessionId ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1")
    Long getPreviousSessionId(String exerciseName, long currentSessionId);

    @Query("SELECT DISTINCT sl.exercise_name FROM set_logs sl JOIN sessions s ON sl.session_id = s.id WHERE sl.isDeleted = 0 AND s.start_timestamp >= :cutoffTime ORDER BY sl.exercise_name ASC")
    List<String> getExerciseNames(long cutoffTime);

    @Query("SELECT DISTINCT s.id, s.start_timestamp FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND LOWER(sl.exercise_name) = LOWER(:exerciseName) ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 2")
    List<SessionTimestamp> getTopSessionIds(String exerciseName);

    @Insert
    long insert(SetLogEntity setLog);

    @Query("SELECT * FROM set_logs ORDER BY id ASC")
    List<SetLogEntity> getAllForSync();

    @Query("SELECT * FROM set_logs WHERE uuid = :uuid LIMIT 1")
    SetLogEntity getByUuid(String uuid);

    @Update
    void updateFromSync(SetLogEntity setLog);

    @Query("UPDATE set_logs SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    void markSynced(String uuid, long updatedAt);

    @Query("UPDATE set_logs SET weight_kg = :weightKg, reps = :reps, set_number = :setNumber, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void update(long id, double weightKg, int reps, int setNumber, long updatedAt);

    @Query("UPDATE set_logs SET weight_kg = :weightKg, reps = :reps, set_number = :setNumber, notes = :notes, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateWithNotes(long id, double weightKg, int reps, int setNumber, String notes, long updatedAt);

    @Query("UPDATE set_logs SET set_type = :setType, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateSetType(long id, String setType, long updatedAt);

    @Query("UPDATE set_logs SET exercise_name = :exerciseName, set_number = :setNumber, " +
            "weight_kg = :weightKg, reps = :reps, set_type = :setType, is_completed = :isCompleted, " +
            "notes = :notes, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void updateFullSet(long id, String exerciseName, int setNumber, double weightKg, int reps,
                       String setType, boolean isCompleted, String notes, long updatedAt);

    @Query("UPDATE set_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    void markDeleted(long id, long updatedAt);

    @Query("UPDATE set_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE LOWER(exercise_name) = LOWER(:exerciseName)")
    void markExerciseDeleted(String exerciseName, long updatedAt);

    @Query("UPDATE set_logs SET exercise_name = :newName, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE isDeleted = 0 AND LOWER(exercise_name) = LOWER(:oldName) " +
            "AND session_id IN (SELECT id FROM sessions WHERE routine_id = :routineId)")
    void renameExerciseForRoutine(long routineId, String oldName, String newName, long updatedAt);

    @Query("UPDATE set_logs SET exercise_name = :newName, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:oldName)")
    void renameExerciseForSession(long sessionId, String oldName, String newName, long updatedAt);

    class SessionTimestamp {
        @ColumnInfo(name = "id")
        public long id;

        @ColumnInfo(name = "start_timestamp")
        public long startTimestamp;
    }
}
