package com.gymcore.app.nutrition;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FoodCatalogItem {
    public final String id;
    public final String nameEs;
    public final String nameEn;
    public final FoodCategory category;
    public final FoodColorProfile colorProfile;
    public final int servingGrams;
    public final String servingEs;
    public final String servingEn;
    public final int calories;
    public final double proteinGrams;
    public final double carbsGrams;
    public final double fatGrams;
    public final List<String> labels;

    public FoodCatalogItem(
            @NonNull String id,
            @NonNull String nameEs,
            @NonNull String nameEn,
            @NonNull FoodCategory category,
            int servingGrams,
            @NonNull String servingEs,
            @NonNull String servingEn,
            int calories,
            double proteinGrams,
            double carbsGrams,
            double fatGrams,
            @NonNull List<String> labels
    ) {
        this(id, nameEs, nameEn, category, FoodColorProfile.NEUTRAL, servingGrams,
                servingEs, servingEn, calories, proteinGrams, carbsGrams, fatGrams, labels);
    }

    public FoodCatalogItem(
            @NonNull String id,
            @NonNull String nameEs,
            @NonNull String nameEn,
            @NonNull FoodCategory category,
            @NonNull FoodColorProfile colorProfile,
            int servingGrams,
            @NonNull String servingEs,
            @NonNull String servingEn,
            int calories,
            double proteinGrams,
            double carbsGrams,
            double fatGrams,
            @NonNull List<String> labels
    ) {
        this.id = id;
        this.nameEs = nameEs;
        this.nameEn = nameEn;
        this.category = category;
        this.colorProfile = colorProfile == null ? FoodColorProfile.NEUTRAL : colorProfile;
        this.servingGrams = Math.max(1, servingGrams);
        this.servingEs = servingEs;
        this.servingEn = servingEn;
        this.calories = Math.max(0, calories);
        this.proteinGrams = Math.max(0.0, proteinGrams);
        this.carbsGrams = Math.max(0.0, carbsGrams);
        this.fatGrams = Math.max(0.0, fatGrams);
        this.labels = Collections.unmodifiableList(new ArrayList<>(labels));
    }

    @NonNull
    public String getLocalizedName(boolean english) {
        return english ? nameEn : nameEs;
    }

    @NonNull
    public String getLocalizedServing(boolean english) {
        return english ? servingEn : servingEs;
    }

    @NonNull
    public ScaledMacros scaleByMultiplier(double multiplier) {
        double safeMultiplier = Math.max(0.1, multiplier);
        int scaledGrams = Math.max(1, (int) Math.round(servingGrams * safeMultiplier));
        int scaledCalories = Math.max(0, (int) Math.round(calories * safeMultiplier));
        double scaledProtein = roundOneDecimal(proteinGrams * safeMultiplier);
        double scaledCarbs = roundOneDecimal(carbsGrams * safeMultiplier);
        double scaledFat = roundOneDecimal(fatGrams * safeMultiplier);
        return new ScaledMacros(
                safeMultiplier, scaledGrams, scaledCalories, scaledProtein, scaledCarbs, scaledFat);
    }

    private static double roundOneDecimal(double value) {
        return Math.round(Math.max(0.0, value) * 10.0) / 10.0;
    }

    public static final class ScaledMacros {
        public final double multiplier;
        public final int grams;
        public final int calories;
        public final double proteinGrams;
        public final double carbsGrams;
        public final double fatGrams;

        public ScaledMacros(double multiplier, int grams, int calories,
                            double proteinGrams, double carbsGrams, double fatGrams) {
            this.multiplier = multiplier;
            this.grams = grams;
            this.calories = calories;
            this.proteinGrams = proteinGrams;
            this.carbsGrams = carbsGrams;
            this.fatGrams = fatGrams;
        }
    }
}
