package com.gymcore.app.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface WorkoutSessionDao {
    @Query("SELECT * FROM sessions WHERE isDeleted = 0 ORDER BY id DESC")
    fun observeAll(): LiveData<List<WorkoutSessionEntity>>

    @Query(
        "SELECT * FROM sessions WHERE isDeleted = 0 AND is_finished = 1 " +
            "ORDER BY COALESCE(start_timestamp, updatedAt) DESC, id DESC"
    )
    fun observeFinishedSessions(): LiveData<List<WorkoutSessionEntity>>

    @Insert
    fun insert(session: WorkoutSessionEntity): Long

    @Query("SELECT * FROM sessions ORDER BY id ASC")
    fun getAllForSync(): List<WorkoutSessionEntity>

    @Query("SELECT * FROM sessions WHERE uuid = :uuid LIMIT 1")
    fun getByUuid(uuid: String): WorkoutSessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    fun getById(id: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM sessions WHERE isDeleted = 0 AND is_finished = 0 ORDER BY start_timestamp DESC, id DESC LIMIT 1")
    fun getLatestUnfinishedSession(): WorkoutSessionEntity?

    @Query("UPDATE sessions SET isDeleted = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun markDeleted(id: Long, updatedAt: Long)

    @Update
    fun updateFromSync(session: WorkoutSessionEntity)

    @Query("UPDATE sessions SET isSynced = 1 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    fun markSynced(uuid: String, updatedAt: Long)

    @Query("UPDATE sessions SET duration_seconds = :durationSeconds, is_finished = 1, updatedAt = :updatedAt, isSynced = 0 WHERE id = :id")
    fun finish(id: Long, durationSeconds: Long, updatedAt: Long)

    @Query("UPDATE sessions SET session_name = :sessionName, updatedAt = :updatedAt, isSynced = 0 WHERE routine_id = :routineId")
    fun updateNamesForRoutine(routineId: Long, sessionName: String?, updatedAt: Long)

    @Query("UPDATE sessions SET session_name = :sessionName, updatedAt = :updatedAt, isSynced = 0 WHERE id = :sessionId")
    fun updateSessionName(sessionId: Long, sessionName: String?, updatedAt: Long)

    @Query(
        "UPDATE sessions SET session_name = :sessionName, category = :category, " +
            "start_timestamp = :startTimestamp, updatedAt = :updatedAt, isSynced = 0 WHERE id = :sessionId"
    )
    fun updateSessionMetadata(
        sessionId: Long,
        sessionName: String?,
        category: String,
        startTimestamp: Long,
        updatedAt: Long
    )

    @Query(
        "UPDATE sessions SET session_name = :sessionName, category = :category, " +
            "start_timestamp = :startTimestamp, duration_seconds = :durationSeconds, " +
            "updatedAt = :updatedAt, isSynced = 0 WHERE id = :sessionId"
    )
    fun updateFullSessionMetadata(
        sessionId: Long,
        sessionName: String?,
        category: String,
        startTimestamp: Long,
        durationSeconds: Long,
        updatedAt: Long
    )
}
