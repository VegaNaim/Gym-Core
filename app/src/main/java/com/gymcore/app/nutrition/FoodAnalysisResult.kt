package com.gymcore.app.nutrition

import java.util.Collections
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class FoodAnalysisResult(
    @JvmField val isFood: Boolean,
    foodName: String?,
    portionDescription: String?,
    calories: Int,
    proteinGrams: Double,
    carbsGrams: Double,
    fatGrams: Double,
    detectedItems: List<DetectedItem>?,
    category: FoodCategory?,
    baseServingGrams: Int,
    @JvmField val cloudEnriched: Boolean,
    topMatches: List<FoodCatalogItem>?,
    visualLabels: List<String>?,
    /** True when the on-device scanner could not confidently recognize a dish (no invented macros). */
    @JvmField val isUncertain: Boolean,
    @JvmField val engineType: FoodVisionEngine.EngineType,
    @JvmField val nanoAvailability: FoodVisionEngine.Availability,
    @JvmField val fallbackReason: String?,
    resolvedItems: List<ResolvedFoodItem>
) {
    @JvmField
    val foodName: String = foodName ?: ""

    @JvmField
    val portionDescription: String = portionDescription ?: ""

    @JvmField
    val calories: Int = max(0, calories)

    @JvmField
    val proteinGrams: Double = max(0.0, proteinGrams)

    @JvmField
    val carbsGrams: Double = max(0.0, carbsGrams)

    @JvmField
    val fatGrams: Double = max(0.0, fatGrams)

    @JvmField
    val detectedItems: List<DetectedItem> =
        Collections.unmodifiableList(ArrayList(detectedItems ?: emptyList()))

    @JvmField
    val category: FoodCategory = category ?: FoodCategory.MEAL

    @JvmField
    val baseServingGrams: Int = max(1, baseServingGrams)

    @JvmField
    val topMatches: List<FoodCatalogItem> =
        Collections.unmodifiableList(ArrayList(topMatches ?: emptyList()))

    @JvmField
    val visualLabels: List<String> =
        Collections.unmodifiableList(ArrayList(visualLabels ?: emptyList()))

    @JvmField
    val resolvedItems: List<ResolvedFoodItem> =
        Collections.unmodifiableList(ArrayList(resolvedItems))

    constructor(
        isFood: Boolean,
        foodName: String?,
        portionDescription: String?,
        calories: Int,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        detectedItems: List<DetectedItem>?
    ) : this(
        isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
        detectedItems, FoodCategory.MEAL, 200, false,
        emptyList(), emptyList(), false,
        FoodVisionEngine.EngineType.LABELING_HSV,
        FoodVisionEngine.Availability.UNAVAILABLE,
        null,
        emptyList()
    )

    constructor(
        isFood: Boolean,
        foodName: String?,
        portionDescription: String?,
        calories: Int,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        detectedItems: List<DetectedItem>?,
        category: FoodCategory?,
        baseServingGrams: Int,
        cloudEnriched: Boolean,
        topMatches: List<FoodCatalogItem>?,
        visualLabels: List<String>?
    ) : this(
        isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
        detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
        false,
        FoodVisionEngine.EngineType.LABELING_HSV,
        FoodVisionEngine.Availability.UNAVAILABLE,
        null,
        emptyList()
    )

    constructor(
        isFood: Boolean,
        foodName: String?,
        portionDescription: String?,
        calories: Int,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        detectedItems: List<DetectedItem>?,
        category: FoodCategory?,
        baseServingGrams: Int,
        cloudEnriched: Boolean,
        topMatches: List<FoodCatalogItem>?,
        visualLabels: List<String>?,
        isUncertain: Boolean
    ) : this(
        isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
        detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
        isUncertain,
        FoodVisionEngine.EngineType.LABELING_HSV,
        FoodVisionEngine.Availability.UNAVAILABLE,
        null,
        emptyList()
    )

    fun withEngineMetadata(
        newEngineType: FoodVisionEngine.EngineType,
        newNanoAvailability: FoodVisionEngine.Availability,
        newFallbackReason: String?,
        newResolvedItems: List<ResolvedFoodItem>
    ): FoodAnalysisResult = FoodAnalysisResult(
        isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
        detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
        isUncertain, newEngineType, newNanoAvailability, newFallbackReason, newResolvedItems
    )

    companion object {
        @JvmStatic
        fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0
    }

    /**
     * A single detected food item resolved (or explicitly unmatched) against
     * `foods_nutrition_db.json`. Macros are ALWAYS computed from the catalog item
     * scaled by `estimatedGrams / catalogItem.servingGrams` — never invented by the model.
     */
    class ResolvedFoodItem(
        @JvmField val detectedName: String,
        @JvmField val catalogItem: FoodCatalogItem?,
        estimatedGrams: Int,
        confidence: Double,
        matchScore: Double,
        alternatives: List<FoodCatalogItem>
    ) {
        @JvmField
        val estimatedGrams: Int = max(1, estimatedGrams)

        @JvmField
        val confidence: Double = max(0.0, min(1.0, confidence))

        @JvmField
        val matched: Boolean = catalogItem != null

        @JvmField
        val matchScore: Double = max(0.0, matchScore)

        @JvmField
        val alternatives: List<FoodCatalogItem> = Collections.unmodifiableList(ArrayList(alternatives))

        fun scaleFactor(): Double {
            val item = catalogItem ?: return 0.0
            return estimatedGrams.toDouble() / max(1, item.servingGrams).toDouble()
        }

        fun getCalories(): Int {
            val item = catalogItem ?: return 0
            return (item.calories * scaleFactor()).roundToInt()
        }

        fun getProteinGrams(): Double {
            val item = catalogItem ?: return 0.0
            return round1(item.proteinGrams * scaleFactor())
        }

        fun getCarbsGrams(): Double {
            val item = catalogItem ?: return 0.0
            return round1(item.carbsGrams * scaleFactor())
        }

        fun getFatGrams(): Double {
            val item = catalogItem ?: return 0.0
            return round1(item.fatGrams * scaleFactor())
        }

        fun getDisplayName(english: Boolean): String =
            catalogItem?.getLocalizedName(english) ?: detectedName

        fun withGrams(newGrams: Int): ResolvedFoodItem {
            val safeGrams = max(1, min(FoodVisionJsonValidator.MAX_ESTIMATED_GRAMS, newGrams))
            return ResolvedFoodItem(detectedName, catalogItem, safeGrams, confidence, matchScore, alternatives)
        }

        fun withCatalogItem(replacement: FoodCatalogItem, resetGramsToServing: Boolean): ResolvedFoodItem {
            val grams = if (resetGramsToServing) max(1, replacement.servingGrams) else estimatedGrams
            val updatedAlts = ArrayList<FoodCatalogItem>()
            updatedAlts.add(replacement)
            for (alt in alternatives) {
                if (alt.id != replacement.id && updatedAlts.size < 4) {
                    updatedAlts.add(alt)
                }
            }
            return ResolvedFoodItem(detectedName, replacement, grams, confidence, 100.0, updatedAlts)
        }
    }

    class DetectedItem(
        @JvmField val name: String?,
        @JvmField val portion: String?,
        @JvmField val calories: Int,
        @JvmField val proteinGrams: Double,
        @JvmField val carbsGrams: Double,
        @JvmField val fatGrams: Double
    )

    enum class ErrorType {
        MISSING_API_KEY,
        INVALID_API_KEY,
        NETWORK_ERROR,
        NOT_FOOD,
        RATE_LIMIT,
        SERVER_ERROR,
        PARSE_ERROR,
        IMAGE_ERROR,
        CATALOG_UNAVAILABLE,
        CANCELLED,
        CONCURRENT_REQUEST
    }

    class FoodAnalysisException : Exception {
        @JvmField
        val errorType: ErrorType?

        constructor(errorType: ErrorType?, message: String?) : super(message) {
            this.errorType = errorType
        }

        constructor(errorType: ErrorType?, message: String?, cause: Throwable?) : super(message, cause) {
            this.errorType = errorType
        }
    }
}
