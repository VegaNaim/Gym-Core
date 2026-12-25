package com.gymcore.app.nutrition

import java.util.Collections
import kotlin.math.max
import kotlin.math.roundToInt

class FoodCatalogItem(
    @JvmField val id: String,
    @JvmField val nameEs: String,
    @JvmField val nameEn: String,
    @JvmField val category: FoodCategory,
    colorProfile: FoodColorProfile?,
    servingGrams: Int,
    @JvmField val servingEs: String,
    @JvmField val servingEn: String,
    calories: Int,
    proteinGrams: Double,
    carbsGrams: Double,
    fatGrams: Double,
    labels: List<String>
) {
    @JvmField
    val colorProfile: FoodColorProfile = colorProfile ?: FoodColorProfile.NEUTRAL

    @JvmField
    val servingGrams: Int = max(1, servingGrams)

    @JvmField
    val calories: Int = max(0, calories)

    @JvmField
    val proteinGrams: Double = max(0.0, proteinGrams)

    @JvmField
    val carbsGrams: Double = max(0.0, carbsGrams)

    @JvmField
    val fatGrams: Double = max(0.0, fatGrams)

    @JvmField
    val labels: List<String> = Collections.unmodifiableList(ArrayList(labels))

    constructor(
        id: String,
        nameEs: String,
        nameEn: String,
        category: FoodCategory,
        servingGrams: Int,
        servingEs: String,
        servingEn: String,
        calories: Int,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        labels: List<String>
    ) : this(
        id = id,
        nameEs = nameEs,
        nameEn = nameEn,
        category = category,
        colorProfile = FoodColorProfile.NEUTRAL,
        servingGrams = servingGrams,
        servingEs = servingEs,
        servingEn = servingEn,
        calories = calories,
        proteinGrams = proteinGrams,
        carbsGrams = carbsGrams,
        fatGrams = fatGrams,
        labels = labels
    )

    fun getLocalizedName(english: Boolean): String = if (english) nameEn else nameEs

    fun getLocalizedServing(english: Boolean): String = if (english) servingEn else servingEs

    fun scaleByMultiplier(multiplier: Double): ScaledMacros {
        val safeMultiplier = max(0.1, multiplier)
        val scaledGrams = max(1, (servingGrams * safeMultiplier).roundToInt())
        val scaledCalories = max(0, (calories * safeMultiplier).roundToInt())
        val scaledProtein = roundOneDecimal(proteinGrams * safeMultiplier)
        val scaledCarbs = roundOneDecimal(carbsGrams * safeMultiplier)
        val scaledFat = roundOneDecimal(fatGrams * safeMultiplier)
        return ScaledMacros(
            safeMultiplier,
            scaledGrams,
            scaledCalories,
            scaledProtein,
            scaledCarbs,
            scaledFat
        )
    }

    class ScaledMacros(
        @JvmField val multiplier: Double,
        @JvmField val grams: Int,
        @JvmField val calories: Int,
        @JvmField val proteinGrams: Double,
        @JvmField val carbsGrams: Double,
        @JvmField val fatGrams: Double
    )

    companion object {
        private fun roundOneDecimal(value: Double): Double =
            Math.round(max(0.0, value) * 10.0) / 10.0
    }
}
