package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "meal_logs", indices = [Index(value = ["uuid"], unique = true)])
class MealLogEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @JvmField
    var uuid: String = UUID.randomUUID().toString()

    @JvmField
    var dateEpochMillis: Long = 0L

    @JvmField
    var mealType: String = MealType.DESAYUNO.name

    @JvmField
    var foodName: String = ""

    @JvmField
    var calories: Double = 0.0

    @JvmField
    var proteinGrams: Double = 0.0

    @JvmField
    var carbsGrams: Double = 0.0

    @JvmField
    var fatGrams: Double = 0.0

    @JvmField
    var updatedAt: Long = System.currentTimeMillis()

    @JvmField
    var isSynced: Boolean = false

    @JvmField
    var isDeleted: Boolean = false

    @ColumnInfo(name = "mealTag", defaultValue = "''")
    @JvmField
    var mealTag: String = ""
}
