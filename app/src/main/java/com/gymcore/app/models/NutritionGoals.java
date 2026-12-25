package com.gymcore.app.models;

public final class NutritionGoals {
    public final double calories;
    public final double proteinGrams;
    public final double carbsGrams;
    public final double fatGrams;

    public NutritionGoals(double calories, double proteinGrams, double carbsGrams, double fatGrams) {
        this.calories = calories;
        this.proteinGrams = proteinGrams;
        this.carbsGrams = carbsGrams;
        this.fatGrams = fatGrams;
    }
}
