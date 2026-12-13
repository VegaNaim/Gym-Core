package com.gymcore.app.nutrition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FoodAnalysisResult {
    public final boolean isFood;
    public final String foodName;
    public final String portionDescription;
    public final int calories;
    public final double proteinGrams;
    public final double carbsGrams;
    public final double fatGrams;
    public final List<DetectedItem> detectedItems;
    public final FoodCategory category;
    public final int baseServingGrams;
    public final boolean cloudEnriched;
    public final List<FoodCatalogItem> topMatches;
    public final List<String> visualLabels;
    /** True when the on-device scanner could not confidently recognize a dish (no invented macros). */
    public final boolean isUncertain;
    @NonNull
    public final FoodVisionEngine.EngineType engineType;
    @NonNull
    public final FoodVisionEngine.Availability nanoAvailability;
    @Nullable
    public final String fallbackReason;
    @NonNull
    public final List<ResolvedFoodItem> resolvedItems;

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems) {
        this(isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems, FoodCategory.MEAL, 200, false,
                Collections.emptyList(), Collections.emptyList(), false,
                FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.UNAVAILABLE,
                null,
                Collections.emptyList());
    }

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems,
                              FoodCategory category, int baseServingGrams, boolean cloudEnriched,
                              List<FoodCatalogItem> topMatches, List<String> visualLabels) {
        this(isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
                false,
                FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.UNAVAILABLE,
                null,
                Collections.emptyList());
    }

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems,
                              FoodCategory category, int baseServingGrams, boolean cloudEnriched,
                              List<FoodCatalogItem> topMatches, List<String> visualLabels,
                              boolean isUncertain) {
        this(isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
                isUncertain,
                FoodVisionEngine.EngineType.LABELING_HSV,
                FoodVisionEngine.Availability.UNAVAILABLE,
                null,
                Collections.emptyList());
    }

    public FoodAnalysisResult(boolean isFood, String foodName, String portionDescription,
                              int calories, double proteinGrams, double carbsGrams, double fatGrams,
                              List<DetectedItem> detectedItems,
                              FoodCategory category, int baseServingGrams, boolean cloudEnriched,
                              List<FoodCatalogItem> topMatches, List<String> visualLabels,
                              boolean isUncertain,
                              @NonNull FoodVisionEngine.EngineType engineType,
                              @NonNull FoodVisionEngine.Availability nanoAvailability,
                              @Nullable String fallbackReason,
                              @NonNull List<ResolvedFoodItem> resolvedItems) {
        this.isUncertain = isUncertain;
        this.isFood = isFood;
        this.foodName = foodName == null ? "" : foodName;
        this.portionDescription = portionDescription == null ? "" : portionDescription;
        this.calories = Math.max(0, calories);
        this.proteinGrams = Math.max(0.0, proteinGrams);
        this.carbsGrams = Math.max(0.0, carbsGrams);
        this.fatGrams = Math.max(0.0, fatGrams);
        this.detectedItems = Collections.unmodifiableList(new ArrayList<>(
                detectedItems == null ? Collections.emptyList() : detectedItems));
        this.category = category == null ? FoodCategory.MEAL : category;
        this.baseServingGrams = Math.max(1, baseServingGrams);
        this.cloudEnriched = cloudEnriched;
        this.topMatches = Collections.unmodifiableList(new ArrayList<>(
                topMatches == null ? Collections.emptyList() : topMatches));
        this.visualLabels = Collections.unmodifiableList(new ArrayList<>(
                visualLabels == null ? Collections.emptyList() : visualLabels));
        this.engineType = engineType;
        this.nanoAvailability = nanoAvailability;
        this.fallbackReason = fallbackReason;
        this.resolvedItems = Collections.unmodifiableList(new ArrayList<>(resolvedItems));
    }

    @NonNull
    public FoodAnalysisResult withEngineMetadata(
            @NonNull FoodVisionEngine.EngineType newEngineType,
            @NonNull FoodVisionEngine.Availability newNanoAvailability,
            @Nullable String newFallbackReason,
            @NonNull List<ResolvedFoodItem> newResolvedItems
    ) {
        return new FoodAnalysisResult(
                isFood, foodName, portionDescription, calories, proteinGrams, carbsGrams, fatGrams,
                detectedItems, category, baseServingGrams, cloudEnriched, topMatches, visualLabels,
                isUncertain, newEngineType, newNanoAvailability, newFallbackReason, newResolvedItems
        );
    }

    public static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    /**
     * A single detected food item resolved (or explicitly unmatched) against
     * {@code foods_nutrition_db.json}. Macros are ALWAYS computed from the catalog item
     * scaled by {@code estimatedGrams / catalogItem.servingGrams} — never invented by the model.
     */
    public static final class ResolvedFoodItem {
        @NonNull
        public final String detectedName;
        @Nullable
        public final FoodCatalogItem catalogItem;
        public final int estimatedGrams;
        public final double confidence;
        public final boolean matched;
        public final double matchScore;
        @NonNull
        public final List<FoodCatalogItem> alternatives;

        public ResolvedFoodItem(@NonNull String detectedName,
                                @Nullable FoodCatalogItem catalogItem,
                                int estimatedGrams,
                                double confidence,
                                double matchScore,
                                @NonNull List<FoodCatalogItem> alternatives) {
            this.detectedName = detectedName;
            this.catalogItem = catalogItem;
            this.estimatedGrams = Math.max(1, estimatedGrams);
            this.confidence = Math.max(0.0, Math.min(1.0, confidence));
            this.matched = catalogItem != null;
            this.matchScore = Math.max(0.0, matchScore);
            this.alternatives = Collections.unmodifiableList(new ArrayList<>(alternatives));
        }

        public double scaleFactor() {
            if (catalogItem == null) {
                return 0.0;
            }
            return (double) estimatedGrams / (double) Math.max(1, catalogItem.servingGrams);
        }

        public int getCalories() {
            if (catalogItem == null) {
                return 0;
            }
            return (int) Math.round(catalogItem.calories * scaleFactor());
        }

        public double getProteinGrams() {
            if (catalogItem == null) {
                return 0.0;
            }
            return round1(catalogItem.proteinGrams * scaleFactor());
        }

        public double getCarbsGrams() {
            if (catalogItem == null) {
                return 0.0;
            }
            return round1(catalogItem.carbsGrams * scaleFactor());
        }

        public double getFatGrams() {
            if (catalogItem == null) {
                return 0.0;
            }
            return round1(catalogItem.fatGrams * scaleFactor());
        }

        @NonNull
        public String getDisplayName(boolean english) {
            return catalogItem != null ? catalogItem.getLocalizedName(english) : detectedName;
        }

        @NonNull
        public ResolvedFoodItem withGrams(int newGrams) {
            int safeGrams = Math.max(1, Math.min(FoodVisionJsonValidator.MAX_ESTIMATED_GRAMS, newGrams));
            return new ResolvedFoodItem(
                    detectedName, catalogItem, safeGrams, confidence, matchScore, alternatives);
        }

        @NonNull
        public ResolvedFoodItem withCatalogItem(@NonNull FoodCatalogItem replacement, boolean resetGramsToServing) {
            int grams = resetGramsToServing ? Math.max(1, replacement.servingGrams) : estimatedGrams;
            List<FoodCatalogItem> updatedAlts = new ArrayList<>();
            updatedAlts.add(replacement);
            for (FoodCatalogItem alt : alternatives) {
                if (!alt.id.equals(replacement.id) && updatedAlts.size() < 4) {
                    updatedAlts.add(alt);
                }
            }
            return new ResolvedFoodItem(
                    detectedName, replacement, grams, confidence, 100.0, updatedAlts);
        }
    }

    public static final class DetectedItem {
        public final String name;
        public final String portion;
        public final int calories;
        public final double proteinGrams;
        public final double carbsGrams;
        public final double fatGrams;

        public DetectedItem(String name, String portion, int calories,
                            double proteinGrams, double carbsGrams, double fatGrams) {
            this.name = name;
            this.portion = portion;
            this.calories = calories;
            this.proteinGrams = proteinGrams;
            this.carbsGrams = carbsGrams;
            this.fatGrams = fatGrams;
        }
    }

    public enum ErrorType {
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

    public static final class FoodAnalysisException extends Exception {
        public final ErrorType errorType;

        public FoodAnalysisException(ErrorType errorType, String message) {
            super(message);
            this.errorType = errorType;
        }

        public FoodAnalysisException(ErrorType errorType, String message, Throwable cause) {
            super(message, cause);
            this.errorType = errorType;
        }
    }
}
