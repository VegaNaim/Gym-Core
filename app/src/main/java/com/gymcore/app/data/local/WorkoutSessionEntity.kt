package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "sessions", indices = [Index(value = ["uuid"], unique = true)])
class WorkoutSessionEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @ColumnInfo(name = "routine_id")
    @JvmField
    var routineId: Long? = null

    @ColumnInfo(name = "routine_uuid")
    @JvmField
    var routineUuid: String? = null

    @ColumnInfo(name = "session_name")
    @JvmField
    var sessionName: String? = null

    @ColumnInfo(name = "start_timestamp")
    @JvmField
    var startTimestamp: Long? = null

    @ColumnInfo(name = "duration_seconds")
    @JvmField
    var durationSeconds: Long = 0L

    @ColumnInfo(name = "is_finished")
    @JvmField
    var isFinished: Boolean = false

    @ColumnInfo(name = "uuid")
    @JvmField
    var uuid: String = UUID.randomUUID().toString()

    @ColumnInfo(name = "updatedAt")
    @JvmField
    var updatedAt: Long = System.currentTimeMillis()

    @ColumnInfo(name = "isSynced")
    @JvmField
    var isSynced: Boolean = false

    @ColumnInfo(name = "isDeleted")
    @JvmField
    var isDeleted: Boolean = false

    @ColumnInfo(name = "category", defaultValue = "''")
    @JvmField
    var category: String = ""
}
