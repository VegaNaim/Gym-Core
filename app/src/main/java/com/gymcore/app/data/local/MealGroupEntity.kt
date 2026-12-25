package com.gymcore.app.data.local

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gymcore.app.R
import java.util.UUID

@Entity(tableName = "meal_groups", indices = [Index(value = ["uuid"], unique = true)])
class MealGroupEntity {
    @PrimaryKey(autoGenerate = true)
    @JvmField
    var id: Long = 0L

    @JvmField
    var uuid: String = UUID.randomUUID().toString()

    @JvmField
    var name: String = ""

    @JvmField
    var sortOrder: Int = 0

    @JvmField
    var updatedAt: Long = System.currentTimeMillis()

    @JvmField
    var isDeleted: Boolean = false

    @ColumnInfo(name = "isSynced", defaultValue = "0")
    @JvmField
    var isSynced: Boolean = false

    fun getLocalizedDisplayName(context: Context): String {
        if (MealType.DESAYUNO.name == uuid && "Desayuno".equals(name.trim(), ignoreCase = true)) {
            return context.getString(R.string.meal_type_breakfast)
        }
        if (MealType.COMIDA.name == uuid && "Comida".equals(name.trim(), ignoreCase = true)) {
            return context.getString(R.string.meal_type_lunch)
        }
        if (MealType.CENA.name == uuid && "Cena".equals(name.trim(), ignoreCase = true)) {
            return context.getString(R.string.meal_type_dinner)
        }
        if (MealType.SNACK.name == uuid && "Snack".equals(name.trim(), ignoreCase = true)) {
            return context.getString(R.string.meal_type_snack)
        }
        return name
    }
}
