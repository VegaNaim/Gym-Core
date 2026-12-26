package com.gymcore.app.nutrition

import kotlin.math.max

/**
 * Resolves parsed on-device vision detections against the offline nutrition catalog.
 */
object FoodCatalogResolver {

    const val MIN_CATALOG_MATCH_SCORE = 28.0
    const val MIN_ALTERNATIVE_SCORE = 14.0
    const val MAX_ALTERNATIVES = 4

    private class CandidateScore(val item: FoodCatalogItem, val bestScore: Double)

    @JvmStatic
    fun resolve(
        response: FoodVisionEngine.ParsedVisionResponse,
        catalog: List<FoodCatalogItem>,
        english: Boolean,
        nanoAvailability: FoodVisionEngine.Availability
    ): FoodAnalysisResult {
        if (!response.isFood || response.items.isEmpty()) {
            return buildUncertainResult(
                response.isFood,
                FoodVisionEngine.EngineType.GEMINI_NANO,
                nanoAvailability,
                null,
                emptyList()
            )
        }

        val maxConfidence = response.items.maxOf { it.confidence }
        if (maxConfidence < FoodVisionJsonValidator.MIN_CONFIDENCE_THRESHOLD) {
            return buildUncertainResult(
                true,
                FoodVisionEngine.EngineType.GEMINI_NANO,
                nanoAvailability,
                null,
                emptyList()
            )
        }

        val resolvedItems = ArrayList<FoodAnalysisResult.ResolvedFoodItem>(response.items.size)
        val detectedItems = ArrayList<FoodAnalysisResult.DetectedItem>(response.items.size)
        val combinedTopMatches = ArrayList<FoodCatalogItem>()
        val visualLabels = ArrayList<String>(response.items.size)

        var totalCalories = 0
        var totalProtein = 0.0
        var totalCarbs = 0.0
        var totalFat = 0.0
        var totalGrams = 0
        var primaryCategory = FoodCategory.MEAL
        var categoryAssigned = false

        for (visionItem in response.items) {
            val resolved = resolveSingleItem(visionItem, catalog, english)
            resolvedItems.add(resolved)
            visualLabels.add(visionItem.name)

            val itemCalories = resolved.getCalories()
            val itemProtein = resolved.getProteinGrams()
            val itemCarbs = resolved.getCarbsGrams()
            val itemFat = resolved.getFatGrams()

            totalCalories += itemCalories
            totalProtein += itemProtein
            totalCarbs += itemCarbs
            totalFat += itemFat
            totalGrams += resolved.estimatedGrams

            detectedItems.add(
                FoodAnalysisResult.DetectedItem(
                    resolved.getDisplayName(english),
                    "${resolved.estimatedGrams} g",
                    itemCalories,
                    itemProtein,
                    itemCarbs,
                    itemFat
                )
            )

            val matched = resolved.catalogItem
            if (matched != null && !categoryAssigned) {
                primaryCategory = matched.category
                categoryAssigned = true
            }
            for (alt in resolved.alternatives) {
                if (combinedTopMatches.none { it.id == alt.id } && combinedTopMatches.size < 5) {
                    combinedTopMatches.add(alt)
                }
            }
        }

        return FoodAnalysisResult(
            true,
            buildSummaryName(resolvedItems, english),
            buildSummaryPortion(resolvedItems, totalGrams, english),
            totalCalories,
            FoodAnalysisResult.round1(totalProtein),
            FoodAnalysisResult.round1(totalCarbs),
            FoodAnalysisResult.round1(totalFat),
            detectedItems,
            primaryCategory,
            max(1, totalGrams),
            false,
            combinedTopMatches,
            visualLabels,
            false,
            FoodVisionEngine.EngineType.GEMINI_NANO,
            nanoAvailability,
            null,
            resolvedItems
        )
    }

    @JvmStatic
    fun resolveSingleItem(
        visionItem: FoodVisionEngine.VisionItem,
        catalog: List<FoodCatalogItem>,
        english: Boolean
    ): FoodAnalysisResult.ResolvedFoodItem {
        val queries = ArrayList<String>(1 + visionItem.searchTerms.size).apply {
            add(visionItem.name)
            visionItem.searchTerms.map { it.trim() }.filter { it.isNotEmpty() }.forEach(::add)
        }

        val bestById = LinkedHashMap<String, CandidateScore>()
        for (query in queries) {
            accumulateScores(bestById, OfflineFoodMatcher.searchByTextScored(catalog, query, english, 8))
            accumulateScores(bestById, OfflineFoodMatcher.searchByTextScored(catalog, query, !english, 8))
        }

        val ranked = bestById.values.sortedWith(
            compareByDescending<CandidateScore> { it.bestScore }
                .thenBy { it.item.getLocalizedName(english).length }
        )

        var matchedItem: FoodCatalogItem? = null
        var topScore = 0.0
        if (ranked.isNotEmpty()) {
            topScore = ranked[0].bestScore
            if (topScore >= MIN_CATALOG_MATCH_SCORE) {
                matchedItem = ranked[0].item
            }
        }

        val alternatives = ranked
            .takeWhile { it.bestScore >= MIN_ALTERNATIVE_SCORE }
            .take(MAX_ALTERNATIVES)
            .map { it.item }

        return FoodAnalysisResult.ResolvedFoodItem(
            visionItem.name,
            matchedItem,
            visionItem.estimatedGrams,
            visionItem.confidence,
            topScore,
            alternatives
        )
    }

    @JvmStatic
    fun wrapLabelingResult(
        rawLabelingResult: FoodAnalysisResult,
        nanoAvailability: FoodVisionEngine.Availability,
        fallbackReason: String?,
        english: Boolean
    ): FoodAnalysisResult {
        if (rawLabelingResult.isUncertain || rawLabelingResult.topMatches.isEmpty()) {
            return rawLabelingResult.withEngineMetadata(
                FoodVisionEngine.EngineType.LABELING_HSV,
                nanoAvailability,
                fallbackReason,
                emptyList()
            )
        }
        val primary = rawLabelingResult.topMatches[0]
        val alternatives = rawLabelingResult.topMatches.take(5)
        val singleResolved = FoodAnalysisResult.ResolvedFoodItem(
            primary.getLocalizedName(english),
            primary,
            max(1, primary.servingGrams),
            0.70,
            100.0,
            alternatives
        )
        return rawLabelingResult.withEngineMetadata(
            FoodVisionEngine.EngineType.LABELING_HSV,
            nanoAvailability,
            fallbackReason,
            listOf(singleResolved)
        )
    }

    @JvmStatic
    fun buildUncertainResult(
        isFood: Boolean,
        engineType: FoodVisionEngine.EngineType,
        nanoAvailability: FoodVisionEngine.Availability,
        fallbackReason: String?,
        visualLabels: List<String>
    ): FoodAnalysisResult = FoodAnalysisResult(
        isFood, "", "", 0, 0.0, 0.0, 0.0,
        emptyList(), FoodCategory.MEAL, 100, false,
        emptyList(), visualLabels, true, engineType,
        nanoAvailability, fallbackReason, emptyList()
    )

    private fun accumulateScores(
        map: MutableMap<String, CandidateScore>,
        matches: List<OfflineFoodMatcher.ScoredCatalogMatch>
    ) {
        for (match in matches) {
            val existing = map[match.item.id]
            if (existing == null || match.score > existing.bestScore) {
                map[match.item.id] = CandidateScore(match.item, match.score)
            }
        }
    }

    @JvmStatic
    fun buildSummaryName(
        items: List<FoodAnalysisResult.ResolvedFoodItem>,
        english: Boolean
    ): String = items.joinToString(" + ") { it.getDisplayName(english) }

    @JvmStatic
    fun buildSummaryPortion(
        items: List<FoodAnalysisResult.ResolvedFoodItem>,
        totalGrams: Int,
        english: Boolean
    ): String {
        if (items.size == 1 && items[0].catalogItem != null) {
            val single = items[0]
            val catItem = single.catalogItem!!
            return if (single.estimatedGrams == catItem.servingGrams) {
                catItem.getLocalizedServing(english)
            } else {
                "~${single.estimatedGrams} g"
            }
        }
        return if (english) "~$totalGrams g (${items.size} items)"
        else "~$totalGrams g (${items.size} alimentos)"
    }
}
