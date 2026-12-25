package com.gymcore.app.util

import com.gymcore.app.data.local.MealLogEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class NutritionCalculatorTest {
    @Test
    fun calculatesDailyCaloriesAndMacroTotals() {
        val breakfast = meal(420.0, 24.0, 48.0, 12.0)
        val lunch = meal(680.0, 42.0, 75.0, 20.0)
        val deleted = meal(900.0, 50.0, 80.0, 30.0).apply { isDeleted = true }

        val totals = NutritionCalculator.calculateDailyTotals(listOf(breakfast, lunch, deleted))

        assertEquals(1100.0, totals.calories, 0.001)
        assertEquals(66.0, totals.proteinGrams, 0.001)
        assertEquals(123.0, totals.carbsGrams, 0.001)
        assertEquals(32.0, totals.fatGrams, 0.001)
    }

    @Test
    fun calculatesMacroGoalPercentagesAndHandlesEmptyGoals() {
        assertEquals(50, NutritionCalculator.percentage(75.0, 150.0))
        assertEquals(125, NutritionCalculator.percentage(250.0, 200.0))
        assertEquals(0, NutritionCalculator.percentage(20.0, 0.0))
        assertEquals(0, NutritionCalculator.percentage(20.0, -1.0))
        assertEquals(0, NutritionCalculator.percentage(0.0, 100.0))
        assertEquals(Int.MAX_VALUE, NutritionCalculator.percentage(Double.MAX_VALUE, 0.0001))
    }

    @Test
    fun returnsZeroTotalsForAnEmptyDay() {
        val totals = NutritionCalculator.calculateDailyTotals(emptyList())

        assertEquals(0.0, totals.calories, 0.0)
        assertEquals(0.0, totals.proteinGrams, 0.0)
        assertEquals(0.0, totals.carbsGrams, 0.0)
        assertEquals(0.0, totals.fatGrams, 0.0)
    }

    private fun meal(calories: Double, protein: Double, carbs: Double, fat: Double): MealLogEntity =
        MealLogEntity().apply {
            this.calories = calories
            this.proteinGrams = protein
            this.carbsGrams = carbs
            this.fatGrams = fat
        }
}
