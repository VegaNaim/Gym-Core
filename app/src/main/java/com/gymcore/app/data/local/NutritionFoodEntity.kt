package com.gymcore.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.FoodCategory
import com.gymcore.app.nutrition.FoodColorProfile
import kotlin.math.roundToInt

/**
 * Local deterministic nutrition catalog stored in Room (`nutrition_foods`).
 * Calories and macronutrients are ALWAYS read from this table — never invented by an LLM.
 */
@Entity(
    tableName = "nutrition_foods",
    indices = [
        Index(value = ["normalizedName"], name = "index_nutrition_foods_normalizedName"),
        Index(value = ["category"], name = "index_nutrition_foods_category"),
        Index(value = ["lastUsedAt"], name = "index_nutrition_foods_lastUsedAt")
    ]
)
class NutritionFoodEntity {
    @PrimaryKey
    @JvmField
    var foodId: String = ""

    @JvmField
    var nameEs: String = ""

    @JvmField
    var nameEn: String = ""

    @JvmField
    var normalizedName: String = ""

    @JvmField
    var category: String = FoodCategory.MEAL.name

    @JvmField
    var colorProfile: String = FoodColorProfile.NEUTRAL.name

    @JvmField
    var servingGrams: Int = 100

    @JvmField
    var servingEs: String = ""

    @JvmField
    var servingEn: String = ""

    @JvmField
    var caloriesPerServing: Double = 0.0

    @JvmField
    var proteinPerServing: Double = 0.0

    @JvmField
    var carbsPerServing: Double = 0.0

    @JvmField
    var fatPerServing: Double = 0.0

    @JvmField
    var searchTokens: String = ""

    @ColumnInfo(defaultValue = "0")
    @JvmField
    var isMexicanDish: Boolean = false

    @ColumnInfo(defaultValue = "'SEED_CATALOG'")
    @JvmField
    var source: String = SOURCE_SEED_CATALOG

    @ColumnInfo(defaultValue = "1")
    @JvmField
    var catalogVersion: Int = 1

    @ColumnInfo(defaultValue = "0")
    @JvmField
    var lastUsedAt: Long = 0L

    fun toFoodCatalogItem(): FoodCatalogItem {
        val parsedLabels = searchTokens
            .split('|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return FoodCatalogItem(
            id = foodId,
            nameEs = nameEs,
            nameEn = nameEn,
            category = FoodCategory.fromRaw(category),
            colorProfile = FoodColorProfile.fromRaw(colorProfile),
            servingGrams = servingGrams,
            servingEs = servingEs,
            servingEn = servingEn,
            calories = caloriesPerServing.roundToInt(),
            proteinGrams = proteinPerServing,
            carbsGrams = carbsPerServing,
            fatGrams = fatPerServing,
            labels = parsedLabels
        )
    }

    companion object {
        const val SOURCE_SEED_CATALOG = "SEED_CATALOG"
        const val SOURCE_USER_CUSTOM = "USER_CUSTOM"
    }
}
