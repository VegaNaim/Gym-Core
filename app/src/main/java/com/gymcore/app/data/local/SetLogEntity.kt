package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "set_logs",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["exercise_id"])
    ]
)
class SetLogEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @ColumnInfo(name = "session_id")
    @JvmField
    var sessionId: Long = 0L

    @ColumnInfo(name = "session_uuid", defaultValue = "''")
    @JvmField
    var sessionUuid: String = ""

    @ColumnInfo(name = "exercise_id", defaultValue = "0")
    @JvmField
    var exerciseId: Long = 0L

    @ColumnInfo(name = "exercise_name")
    @JvmField
    var exerciseName: String = ""

    @ColumnInfo(name = "set_number")
    @JvmField
    var setNumber: Int = 0

    @ColumnInfo(name = "weight_kg")
    @JvmField
    var weightKg: Double = 0.0

    @ColumnInfo(name = "reps")
    @JvmField
    var reps: Int = 0

    @ColumnInfo(name = "set_type", defaultValue = "'NORMAL'")
    @JvmField
    var setType: String = SetType.NORMAL.name

    @ColumnInfo(name = "notes", defaultValue = "''")
    @JvmField
    var notes: String = ""

    @ColumnInfo(name = "is_completed")
    @JvmField
    var isCompleted: Boolean = false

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
}
