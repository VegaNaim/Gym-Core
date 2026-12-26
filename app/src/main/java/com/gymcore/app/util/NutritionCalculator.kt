package com.gymcore.app.util

import com.gymcore.app.data.local.MealLogEntity
import kotlin.math.roundToInt

object NutritionCalculator {

    class Totals {
        @JvmField var calories: Double = 0.0
        @JvmField var proteinGrams: Double = 0.0
        @JvmField var carbsGrams: Double = 0.0
        @JvmField var fatGrams: Double = 0.0
    }

    @JvmStatic
    fun calculateDailyTotals(meals: List<MealLogEntity?>?): Totals {
        val totals = Totals()
        if (meals == null) return totals
        for (meal in meals) {
            if (meal == null || meal.isDeleted) continue
            totals.calories += meal.calories
            totals.proteinGrams += meal.proteinGrams
            totals.carbsGrams += meal.carbsGrams
            totals.fatGrams += meal.fatGrams
        }
        return totals
    }

    @JvmStatic
    fun percentage(consumed: Double, goal: Double): Int {
        if (!consumed.isFinite() || !goal.isFinite() || goal <= 0 || consumed <= 0) return 0
        val result = consumed / goal * 100
        if (result >= Int.MAX_VALUE) return Int.MAX_VALUE
        return result.roundToInt()
    }
}
