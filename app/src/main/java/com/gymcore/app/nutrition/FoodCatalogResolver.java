package com.gymcore.app.nutrition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves parsed on-device vision detections against the offline nutrition catalog
 * ({@code foods_nutrition_db.json}).
 *
 * Guarantees:
 * - Never trusts or accepts calories/macros from the generative model.
 * - Enforces a strict minimum similarity score ({@link #MIN_CATALOG_MATCH_SCORE}) so ambiguous
 *   or unknown dishes are marked as unmatched (0 macros) rather than silently mapped to wrong foods.
 * - Scales macros strictly by {@code estimatedGrams / catalogItem.servingGrams}.
 * - Surfaces up to {@link #MAX_ALTERNATIVES} close catalog candidates so the user can disambiguate
 *   with a single tap.
 */
public final class FoodCatalogResolver {

    /**
     * Minimum text similarity score required to auto-bind a detected item to a catalog entry.
     * In {@link OfflineFoodMatcher#searchByTextScored}:
     * exact = 100, startsWith = 55-70, wholeWord = 44-48, all multi-tokens = +42, contains = 28-36,
     * single generic label = 14-24. Setting the floor at 28.0 rejects weak single-label collisions.
     */
    public static final double MIN_CATALOG_MATCH_SCORE = 28.0;
    public static final double MIN_ALTERNATIVE_SCORE = 14.0;
    public static final int MAX_ALTERNATIVES = 4;

    private FoodCatalogResolver() {
    }

    @NonNull
    public static FoodAnalysisResult resolve(
            @NonNull FoodVisionEngine.ParsedVisionResponse response,
            @NonNull List<FoodCatalogItem> catalog,
            boolean english,
            @NonNull FoodVisionEngine.Availability nanoAvailability
    ) {
        if (!response.isFood || response.items.isEmpty()) {
            return buildUncertainResult(
                    response.isFood,
                    FoodVisionEngine.EngineType.GEMINI_NANO,
                    nanoAvailability,
                    null,
                    Collections.emptyList()
            );
        }

        double maxConfidence = 0.0;
        for (FoodVisionEngine.VisionItem item : response.items) {
            if (item.confidence > maxConfidence) {
                maxConfidence = item.confidence;
            }
        }
        if (maxConfidence < FoodVisionJsonValidator.MIN_CONFIDENCE_THRESHOLD) {
            return buildUncertainResult(
                    true,
                    FoodVisionEngine.EngineType.GEMINI_NANO,
                    nanoAvailability,
                    null,
                    Collections.emptyList()
            );
        }

        List<FoodAnalysisResult.ResolvedFoodItem> resolvedItems =
                new ArrayList<>(response.items.size());
        List<FoodAnalysisResult.DetectedItem> detectedItems =
                new ArrayList<>(response.items.size());
        List<FoodCatalogItem> combinedTopMatches = new ArrayList<>();
        List<String> visualLabels = new ArrayList<>(response.items.size());

        int totalCalories = 0;
        double totalProtein = 0.0;
        double totalCarbs = 0.0;
        double totalFat = 0.0;
        int totalGrams = 0;
        FoodCategory primaryCategory = FoodCategory.MEAL;
        boolean categoryAssigned = false;

        for (FoodVisionEngine.VisionItem visionItem : response.items) {
            FoodAnalysisResult.ResolvedFoodItem resolved =
                    resolveSingleItem(visionItem, catalog, english);
            resolvedItems.add(resolved);
            visualLabels.add(visionItem.name);

            int itemCalories = resolved.getCalories();
            double itemProtein = resolved.getProteinGrams();
            double itemCarbs = resolved.getCarbsGrams();
            double itemFat = resolved.getFatGrams();

            totalCalories += itemCalories;
            totalProtein += itemProtein;
            totalCarbs += itemCarbs;
            totalFat += itemFat;
            totalGrams += resolved.estimatedGrams;

            detectedItems.add(new FoodAnalysisResult.DetectedItem(
                    resolved.getDisplayName(english),
                    resolved.estimatedGrams + " g",
                    itemCalories,
                    itemProtein,
                    itemCarbs,
                    itemFat
            ));

            if (resolved.catalogItem != null && !categoryAssigned) {
                primaryCategory = resolved.catalogItem.category;
                categoryAssigned = true;
            }
            for (FoodCatalogItem alt : resolved.alternatives) {
                if (!containsId(combinedTopMatches, alt.id) && combinedTopMatches.size() < 5) {
                    combinedTopMatches.add(alt);
                }
            }
        }

        String summaryName = buildSummaryName(resolvedItems, english);
        String summaryPortion = buildSummaryPortion(resolvedItems, totalGrams, english);

        return new FoodAnalysisResult(
                true,
                summaryName,
                summaryPortion,
                totalCalories,
                FoodAnalysisResult.round1(totalProtein),
                FoodAnalysisResult.round1(totalCarbs),
                FoodAnalysisResult.round1(totalFat),
                detectedItems,
                primaryCategory,
                Math.max(1, totalGrams),
                false,
                combinedTopMatches,
                visualLabels,
                false,
                FoodVisionEngine.EngineType.GEMINI_NANO,
                nanoAvailability,
                null,
                resolvedItems
        );
    }

    @NonNull
    public static FoodAnalysisResult.ResolvedFoodItem resolveSingleItem(
            @NonNull FoodVisionEngine.VisionItem visionItem,
            @NonNull List<FoodCatalogItem> catalog,
            boolean english
    ) {
        List<String> queries = new ArrayList<>(1 + visionItem.searchTerms.size());
        queries.add(visionItem.name);
        for (String term : visionItem.searchTerms) {
            if (term != null && !term.trim().isEmpty()) {
                queries.add(term.trim());
            }
        }

        Map<String, CandidateScore> bestById = new LinkedHashMap<>();
        for (String query : queries) {
            // Query against both English and Spanish localized names so EN searchTerms always hit ES dishes too
            accumulateScores(bestById, OfflineFoodMatcher.searchByTextScored(catalog, query, english, 8));
            accumulateScores(bestById, OfflineFoodMatcher.searchByTextScored(catalog, query, !english, 8));
        }

        List<CandidateScore> ranked = new ArrayList<>(bestById.values());
        Collections.sort(ranked, new Comparator<CandidateScore>() {
            @Override
            public int compare(CandidateScore a, CandidateScore b) {
                int cmp = Double.compare(b.bestScore, a.bestScore);
                if (cmp != 0) {
                    return cmp;
                }
                return Integer.compare(
                        a.item.getLocalizedName(english).length(),
                        b.item.getLocalizedName(english).length());
            }
        });

        FoodCatalogItem matchedItem = null;
        double topScore = 0.0;
        if (!ranked.isEmpty()) {
            topScore = ranked.get(0).bestScore;
            if (topScore >= MIN_CATALOG_MATCH_SCORE) {
                matchedItem = ranked.get(0).item;
            }
        }

        List<FoodCatalogItem> alternatives = new ArrayList<>(MAX_ALTERNATIVES);
        for (CandidateScore candidate : ranked) {
            if (candidate.bestScore < MIN_ALTERNATIVE_SCORE) {
                break;
            }
            alternatives.add(candidate.item);
            if (alternatives.size() >= MAX_ALTERNATIVES) {
                break;
            }
        }

        return new FoodAnalysisResult.ResolvedFoodItem(
                visionItem.name,
                matchedItem,
                visionItem.estimatedGrams,
                visionItem.confidence,
                topScore,
                alternatives
        );
    }

    /**
     * Wraps a {@link LabelingEngine} result so it exposes the same {@code resolvedItems},
     * {@code engineType}, {@code nanoAvailability}, and {@code fallbackReason} metadata to the UI.
     */
    @NonNull
    public static FoodAnalysisResult wrapLabelingResult(
            @NonNull FoodAnalysisResult rawLabelingResult,
            @NonNull FoodVisionEngine.Availability nanoAvailability,
            @Nullable String fallbackReason,
            boolean english
    ) {
        if (rawLabelingResult.isUncertain || rawLabelingResult.topMatches.isEmpty()) {
            return rawLabelingResult.withEngineMetadata(
                    FoodVisionEngine.EngineType.LABELING_HSV,
                    nanoAvailability,
                    fallbackReason,
                    Collections.emptyList()
            );
        }

        FoodCatalogItem primary = rawLabelingResult.topMatches.get(0);
        List<FoodCatalogItem> alternatives = new ArrayList<>();
        for (int i = 0; i < rawLabelingResult.topMatches.size() && alternatives.size() < 5; i++) {
            alternatives.add(rawLabelingResult.topMatches.get(i));
        }
        FoodAnalysisResult.ResolvedFoodItem singleResolved = new FoodAnalysisResult.ResolvedFoodItem(
                primary.getLocalizedName(english),
                primary,
                Math.max(1, primary.servingGrams),
                0.70,
                100.0,
                alternatives
        );
        return rawLabelingResult.withEngineMetadata(
                FoodVisionEngine.EngineType.LABELING_HSV,
                nanoAvailability,
                fallbackReason,
                Collections.singletonList(singleResolved)
        );
    }

    @NonNull
    public static FoodAnalysisResult buildUncertainResult(
            boolean isFood,
            @NonNull FoodVisionEngine.EngineType engineType,
            @NonNull FoodVisionEngine.Availability nanoAvailability,
            @Nullable String fallbackReason,
            @NonNull List<String> visualLabels
    ) {
        return new FoodAnalysisResult(
                isFood,
                "",
                "",
                0,
                0.0,
                0.0,
                0.0,
                Collections.emptyList(),
                FoodCategory.MEAL,
                100,
                false,
                Collections.emptyList(),
                visualLabels,
                true,
                engineType,
                nanoAvailability,
                fallbackReason,
                Collections.emptyList()
        );
    }

    private static void accumulateScores(
            @NonNull Map<String, CandidateScore> map,
            @NonNull List<OfflineFoodMatcher.ScoredCatalogMatch> matches
    ) {
        for (OfflineFoodMatcher.ScoredCatalogMatch match : matches) {
            CandidateScore existing = map.get(match.item.id);
            if (existing == null || match.score > existing.bestScore) {
                map.put(match.item.id, new CandidateScore(match.item, match.score));
            }
        }
    }

    private static boolean containsId(@NonNull List<FoodCatalogItem> list, @NonNull String id) {
        for (FoodCatalogItem item : list) {
            if (id.equals(item.id)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static String buildSummaryName(
            @NonNull List<FoodAnalysisResult.ResolvedFoodItem> items,
            boolean english
    ) {
        if (items.isEmpty()) {
            return "";
        }
        if (items.size() == 1) {
            return items.get(0).getDisplayName(english);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(" + ");
            }
            sb.append(items.get(i).getDisplayName(english));
        }
        return sb.toString();
    }

    @NonNull
    public static String buildSummaryPortion(
            @NonNull List<FoodAnalysisResult.ResolvedFoodItem> items,
            int totalGrams,
            boolean english
    ) {
        if (items.size() == 1 && items.get(0).catalogItem != null) {
            FoodAnalysisResult.ResolvedFoodItem single = items.get(0);
            if (single.estimatedGrams == single.catalogItem.servingGrams) {
                return single.catalogItem.getLocalizedServing(english);
            }
            return "~" + single.estimatedGrams + " g";
        }
        return (english ? "~" + totalGrams + " g (" + items.size() + " items)"
                : "~" + totalGrams + " g (" + items.size() + " alimentos)");
    }

    private static final class CandidateScore {
        final FoodCatalogItem item;
        final double bestScore;

        CandidateScore(FoodCatalogItem item, double bestScore) {
            this.item = item;
            this.bestScore = bestScore;
        }
    }
}
