package com.gymcore.app.util;

import com.gymcore.app.data.local.MealLogEntity;

import java.util.List;

public final class NutritionCalculator {
    private NutritionCalculator() {
    }

    public static Totals calculateDailyTotals(List<MealLogEntity> meals) {
        Totals totals = new Totals();
        if (meals == null) {
            return totals;
        }
        for (MealLogEntity meal : meals) {
            if (meal == null || meal.isDeleted) {
                continue;
            }
            totals.calories += meal.calories;
            totals.proteinGrams += meal.proteinGrams;
            totals.carbsGrams += meal.carbsGrams;
            totals.fatGrams += meal.fatGrams;
        }
        return totals;
    }

    public static int percentage(double consumed, double goal) {
        if (!Double.isFinite(consumed) || !Double.isFinite(goal) || goal <= 0 || consumed <= 0) {
            return 0;
        }
        double result = consumed / goal * 100;
        if (result >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.round(result);
    }

    public static final class Totals {
        public double calories;
        public double proteinGrams;
        public double carbsGrams;
        public double fatGrams;
    }
}
