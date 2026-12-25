package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "routines", indices = [Index(value = ["uuid"], unique = true)])
class RoutineEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @ColumnInfo(name = "name")
    @JvmField
    var name: String = ""

    @ColumnInfo(name = "notes")
    @JvmField
    var notes: String? = null

    @ColumnInfo(name = "exercise_names")
    @JvmField
    var exerciseNames: String? = null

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

    @ColumnInfo(name = "scheduledOrCreatedAt", defaultValue = "0")
    @JvmField
    var scheduledOrCreatedAt: Long = System.currentTimeMillis()

    @ColumnInfo(name = "exercise_configs_json", defaultValue = "''")
    @JvmField
    var exerciseConfigsJson: String = ""
}
