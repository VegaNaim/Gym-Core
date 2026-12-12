package com.gymcore.app.util;

import com.gymcore.app.data.local.MealLogEntity;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class NutritionCalculatorTest {
    @Test
    public void calculatesDailyCaloriesAndMacroTotals() {
        MealLogEntity breakfast = meal(420, 24, 48, 12);
        MealLogEntity lunch = meal(680, 42, 75, 20);
        MealLogEntity deleted = meal(900, 50, 80, 30);
        deleted.isDeleted = true;

        NutritionCalculator.Totals totals = NutritionCalculator.calculateDailyTotals(
                Arrays.asList(breakfast, lunch, deleted)
        );

        assertEquals(1100, totals.calories, 0.001);
        assertEquals(66, totals.proteinGrams, 0.001);
        assertEquals(123, totals.carbsGrams, 0.001);
        assertEquals(32, totals.fatGrams, 0.001);
    }

    @Test
    public void calculatesMacroGoalPercentagesAndHandlesEmptyGoals() {
        assertEquals(50, NutritionCalculator.percentage(75, 150));
        assertEquals(125, NutritionCalculator.percentage(250, 200));
        assertEquals(0, NutritionCalculator.percentage(20, 0));
        assertEquals(0, NutritionCalculator.percentage(20, -1));
        assertEquals(0, NutritionCalculator.percentage(0, 100));
        assertEquals(Integer.MAX_VALUE, NutritionCalculator.percentage(Double.MAX_VALUE, 0.0001));
    }

    @Test
    public void returnsZeroTotalsForAnEmptyDay() {
        NutritionCalculator.Totals totals = NutritionCalculator.calculateDailyTotals(
                Collections.emptyList()
        );

        assertEquals(0, totals.calories, 0);
        assertEquals(0, totals.proteinGrams, 0);
        assertEquals(0, totals.carbsGrams, 0);
        assertEquals(0, totals.fatGrams, 0);
    }

    private static MealLogEntity meal(double calories, double protein, double carbs, double fat) {
        MealLogEntity meal = new MealLogEntity();
        meal.calories = calories;
        meal.proteinGrams = protein;
        meal.carbsGrams = carbs;
        meal.fatGrams = fat;
        return meal;
    }
}
