package com.gymcore.app.ui.nutrition

import androidx.compose.runtime.Immutable
import com.gymcore.app.nutrition.FoodCatalogItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class FoodScanPhase {
    PICKING,
    ANALYZING,
    RESULT,
    UNCERTAIN,
    ERROR
}

enum class PortionPreset(val multiplier: Float) {
    SMALL(0.7f),
    NORMAL(1.0f),
    LARGE(1.4f)
}

@Immutable
data class FoodCandidateUi(
    val item: FoodCatalogItem,
    val confidencePercent: Int? = null
)

@Immutable
data class FoodMealGroupOption(
    val uuid: String,
    val name: String
)

@Immutable
data class FoodMealTagOption(
    val key: String,
    val label: String
)

@Immutable
data class DeterministicMacros(
    val calories: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double
) {
    companion object {
        val ZERO = DeterministicMacros(0, 0.0, 0.0, 0.0)
    }
}

@Immutable
data class FoodScanUiState(
    val photoUri: String? = null,
    val phase: FoodScanPhase = FoodScanPhase.PICKING,
    val engineBadgeLabel: String = "",
    val sourceBadgeLabel: String = "",
    val candidates: List<FoodCandidateUi> = emptyList(),
    val recentFoods: List<FoodCatalogItem> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<FoodCatalogItem> = emptyList(),
    val selectedFood: FoodCatalogItem? = null,
    val grams: Int = 0,
    val gramsInputText: String = "",
    val activePreset: PortionPreset? = null,
    val macros: DeterministicMacros = DeterministicMacros.ZERO,
    val targetDateEpoch: Long = 0L,
    val dateLabel: String = "",
    val timeLabel: String = "",
    val mealGroups: List<FoodMealGroupOption> = emptyList(),
    val selectedMealGroupKey: String = "",
    val mealTags: List<FoodMealTagOption> = emptyList(),
    val selectedMealTagKey: String = "",
    val errorMessage: String? = null,
    val english: Boolean = false
) {
    val canConfirmSave: Boolean
        get() = selectedFood != null && grams > 0 && phase != FoodScanPhase.ANALYZING
}

/**
 * Pure deterministic macro calculator backed strictly by Room `nutrition_foods` rows.
 * Never invents or estimates macros when no real catalog item is selected.
 */
object FoodScanMacroCalculator {

    const val MAX_GRAMS = 5000

    fun compute(item: FoodCatalogItem?, grams: Int): DeterministicMacros {
        if (item == null || grams <= 0) return DeterministicMacros.ZERO
        val baseServing = max(1, item.servingGrams)
        val ratio = grams.toDouble() / baseServing.toDouble()
        return DeterministicMacros(
            calories = (item.calories * ratio).roundToInt(),
            proteinGrams = roundOneDecimal(item.proteinGrams * ratio),
            carbsGrams = roundOneDecimal(item.carbsGrams * ratio),
            fatGrams = roundOneDecimal(item.fatGrams * ratio)
        )
    }

    fun gramsForPreset(servingGrams: Int, preset: PortionPreset): Int {
        val base = max(1, servingGrams)
        return max(1, (base * preset.multiplier).roundToInt())
    }

    fun inferPreset(servingGrams: Int, grams: Int): PortionPreset? {
        if (grams <= 0) return null
        val base = max(1, servingGrams)
        return PortionPreset.entries.firstOrNull { preset ->
            val target = max(1, (base * preset.multiplier).roundToInt())
            abs(grams - target) <= 2
        }
    }

    private fun roundOneDecimal(value: Double): Double =
        (max(0.0, value) * 10.0).roundToLong() / 10.0
}
