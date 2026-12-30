package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface SetLogDao {
    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 ORDER BY id ASC")
    fun observeAll(): LiveData<List<SetLogEntity>>

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId ORDER BY set_number ASC, id ASC")
    fun observeForSession(sessionId: Long): LiveData<List<SetLogEntity>>

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId ORDER BY id ASC")
    fun getForSessionSync(sessionId: Long): List<SetLogEntity>

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:exerciseName) ORDER BY set_number ASC, id ASC")
    fun observeForExercise(sessionId: Long, exerciseName: String): LiveData<List<SetLogEntity>>

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:exerciseName) ORDER BY set_number ASC, id ASC")
    fun getForExercise(sessionId: Long, exerciseName: String): List<SetLogEntity>

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND session_id = :sessionId AND exercise_id = :exerciseId ORDER BY set_number ASC, id ASC")
    fun getForExerciseById(sessionId: Long, exerciseId: Long): List<SetLogEntity>

    @Query("SELECT DISTINCT s.id FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND sl.exercise_id = :exerciseId AND s.id != :currentSessionId AND s.is_finished = 1 ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1")
    fun getPreviousFinishedSessionIdByExerciseId(exerciseId: Long, currentSessionId: Long): Long?

    @Query("SELECT DISTINCT s.id FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND sl.exercise_id = :exerciseId AND s.id != :currentSessionId ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1")
    fun getPreviousSessionIdByExerciseId(exerciseId: Long, currentSessionId: Long): Long?

    @Query("SELECT DISTINCT exercise_name FROM set_logs WHERE isDeleted = 0 AND exercise_id = 0")
    fun getUnlinkedExerciseNamesSync(): List<String>

    @Query("UPDATE set_logs SET exercise_id = :exerciseId WHERE exercise_id = 0 AND exercise_name = :exerciseName")
    fun backfillExerciseIdByName(exerciseName: String, exerciseId: Long)

    @Query("SELECT * FROM set_logs WHERE isDeleted = 0 AND exercise_id = :exerciseId ORDER BY id ASC")
    fun getAllByExerciseIdSync(exerciseId: Long): List<SetLogEntity>

    @Query(
        "SELECT sl.* FROM set_logs sl JOIN sessions s ON s.id = sl.session_id " +
            "WHERE sl.isDeleted = 0 AND sl.is_completed = 1 " +
            "AND LOWER(sl.exercise_name) = LOWER(:exerciseName) " +
            "AND (s.is_finished = 1 OR s.id = :currentSessionId) " +
            "AND UPPER(COALESCE(sl.set_type, 'NORMAL')) != 'WARMUP'"
    )
    fun getCompletedSetsForPrComparison(exerciseName: String, currentSessionId: Long): List<SetLogEntity>

    @Query("SELECT DISTINCT s.id FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND LOWER(sl.exercise_name) = LOWER(:exerciseName) AND s.id != :currentSessionId AND s.is_finished = 1 ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1")
    fun getPreviousFinishedSessionId(exerciseName: String, currentSessionId: Long): Long?

    @Query("SELECT DISTINCT s.id FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND LOWER(sl.exercise_name) = LOWER(:exerciseName) AND s.id != :currentSessionId ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 1")
    fun getPreviousSessionId(exerciseName: String, currentSessionId: Long): Long?

    @Query("SELECT DISTINCT sl.exercise_name FROM set_logs sl JOIN sessions s ON sl.session_id = s.id WHERE sl.isDeleted = 0 AND s.start_timestamp >= :cutoffTime ORDER BY sl.exercise_name ASC")
    fun getExerciseNames(cutoffTime: Long): List<String>

    @Query("SELECT DISTINCT s.id, s.start_timestamp FROM sessions s JOIN set_logs sl ON s.id = sl.session_id WHERE sl.isDeleted = 0 AND LOWER(sl.exercise_name) = LOWER(:exerciseName) ORDER BY s.start_timestamp DESC, s.id DESC LIMIT 2")
    fun getTopSessionIds(exerciseName: String): List<SessionTimestamp>

    @Insert
    fun insert(setLog: SetLogEntity): Long

    @Query("SELECT * FROM set_logs ORDER BY id ASC")
    fun getAllForSync(): List<SetLogEntity>

    @Query("SELECT * FROM set_logs WHERE uuid = :uuid LIMIT 1")
    fun getByUuid(uuid: String): SetLogEntity?

    @Update
    fun updateFromSync(setLog: SetLogEntity)

    @Query("UPDATE set_logs SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    fun markSynced(uuid: String, updatedAt: Long)

    @Query("UPDATE set_logs SET weight_kg = :weightKg, reps = :reps, set_number = :setNumber, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun update(id: Long, weightKg: Double, reps: Int, setNumber: Int, updatedAt: Long)

    @Query("UPDATE set_logs SET weight_kg = :weightKg, reps = :reps, set_number = :setNumber, notes = :notes, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun updateWithNotes(id: Long, weightKg: Double, reps: Int, setNumber: Int, notes: String, updatedAt: Long)

    @Query("UPDATE set_logs SET set_type = :setType, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun updateSetType(id: Long, setType: String, updatedAt: Long)

    @Query(
        "UPDATE set_logs SET exercise_name = :exerciseName, set_number = :setNumber, " +
            "weight_kg = :weightKg, reps = :reps, set_type = :setType, is_completed = :isCompleted, " +
            "notes = :notes, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id"
    )
    fun updateFullSet(
        id: Long,
        exerciseName: String,
        setNumber: Int,
        weightKg: Double,
        reps: Int,
        setType: String,
        isCompleted: Boolean,
        notes: String,
        updatedAt: Long
    )

    @Query("UPDATE set_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun markDeleted(id: Long, updatedAt: Long)

    @Query("UPDATE set_logs SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE LOWER(exercise_name) = LOWER(:exerciseName)")
    fun markExerciseDeleted(exerciseName: String, updatedAt: Long)

    @Query(
        "UPDATE set_logs SET exercise_name = :newName, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE isDeleted = 0 AND LOWER(exercise_name) = LOWER(:oldName) " +
            "AND session_id IN (SELECT id FROM sessions WHERE routine_id = :routineId)"
    )
    fun renameExerciseForRoutine(routineId: Long, oldName: String, newName: String, updatedAt: Long)

    @Query(
        "UPDATE set_logs SET exercise_name = :newName, exercise_id = :exerciseId, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:oldName)"
    )
    fun renameExerciseForSessionWithId(
        sessionId: Long,
        oldName: String,
        newName: String,
        exerciseId: Long,
        updatedAt: Long
    )

    @Query(
        "UPDATE set_logs SET exercise_name = :newName, updatedAt = :updatedAt, isSynced = 0 " +
            "WHERE isDeleted = 0 AND session_id = :sessionId AND LOWER(exercise_name) = LOWER(:oldName)"
    )
    fun renameExerciseForSession(sessionId: Long, oldName: String, newName: String, updatedAt: Long)

    class SessionTimestamp {
        @ColumnInfo(name = "id")
        @JvmField
        var id: Long = 0L

        @ColumnInfo(name = "start_timestamp")
        @JvmField
        var startTimestamp: Long = 0L
    }
}
