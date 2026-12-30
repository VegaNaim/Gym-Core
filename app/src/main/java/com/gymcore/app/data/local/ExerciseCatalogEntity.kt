package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gymcore.app.models.MuscleGroup

/**
 * Canonical exercise catalog entry stored in Room (`exercise_catalog`).
 * Combines built-in exercises, master routine muscle profiles, and user-created exercises
 * so routines, live sessions, and analytics resolve history deterministically by `exerciseId`.
 */
@Entity(
    tableName = "exercise_catalog",
    indices = [
        Index(value = ["normalized_name"], unique = true),
        Index(value = ["primary_muscle"])
    ]
)
class ExerciseCatalogEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @ColumnInfo(name = "name")
    @JvmField
    var name: String = ""

    @ColumnInfo(name = "normalized_name")
    @JvmField
    var normalizedName: String = ""

    @ColumnInfo(name = "primary_muscle")
    @JvmField
    var primaryMuscle: String = MuscleGroup.CHEST.key

    @ColumnInfo(name = "secondary_muscles", defaultValue = "''")
    @JvmField
    var secondaryMuscles: String = ""

    @ColumnInfo(name = "equipment", defaultValue = "''")
    @JvmField
    var equipment: String = ""

    @ColumnInfo(name = "is_custom", defaultValue = "0")
    @JvmField
    var isCustom: Boolean = false

    @ColumnInfo(name = "updated_at", defaultValue = "0")
    @JvmField
    var updatedAt: Long = System.currentTimeMillis()

    fun primaryMuscleGroup(): MuscleGroup? = MuscleGroup.fromKey(primaryMuscle)

    fun secondaryMuscleGroups(): List<MuscleGroup> {
        if (secondaryMuscles.isBlank()) return emptyList()
        return secondaryMuscles.split(",")
            .mapNotNull { MuscleGroup.fromKey(it.trim()) }
            .filter { it.key != primaryMuscle }
            .distinct()
    }
}
