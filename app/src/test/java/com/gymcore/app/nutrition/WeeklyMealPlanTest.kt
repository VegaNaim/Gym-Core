package com.gymcore.app.nutrition

import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class WeeklyMealPlanTest {

    @Test
    fun presetWeeklyPlansCoverCutMaintainAndBulkWith7FullDaysEach() {
        val plans = WeeklyMealPlanCatalog.getPresetPlans()
        assertEquals(3, plans.size)

        for (plan in plans) {
            assertFalse(plan.getLocalizedName(false).isEmpty())
            assertFalse(plan.getLocalizedName(true).isEmpty())
            assertEquals("Expected 7 days in plan ${plan.id}", 7, plan.days.size)
            for (day in plan.days) {
                assertTrue("Each day must have >= 3 meals", day.meals.size >= 3)
                assertTrue("Daily calories must be > 1000", day.totalCalories() > 1000)
                assertTrue("Daily protein must be > 80g", day.totalProtein() > 80)
            }
        }

        val cutAvg = plans[0].days[0].totalCalories()
        val maintainAvg = plans[1].days[0].totalCalories()
        val bulkAvg = plans[2].days[0].totalCalories()
        assertTrue(cutAvg < maintainAvg)
        assertTrue(maintainAvg < bulkAvg)
    }

    @Test
    fun buildsSequentialWeekEntitiesForArbitraryCalendarDate() {
        val maintain = WeeklyMealPlanCatalog.getPresetPlans()[1]
        val start = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 14, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val weekMeals = WeeklyMealPlanCatalog.buildEntitiesForWeek(maintain, start.timeInMillis, false)
        assertEquals(28, weekMeals.size)

        val firstCal = Calendar.getInstance().apply { timeInMillis = weekMeals.first().dateEpochMillis }
        assertEquals(2026, firstCal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, firstCal.get(Calendar.MONTH))
        assertEquals(14, firstCal.get(Calendar.DAY_OF_MONTH))

        val lastCal = Calendar.getInstance().apply { timeInMillis = weekMeals.last().dateEpochMillis }
        assertEquals(20, lastCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun serializesAndRestoresCustomDayTemplatesCleanly() {
        val cal = Calendar.getInstance()
        cal.set(2026, Calendar.DECEMBER, 12, 8, 15, 0)
        val m1 = MealLogEntity().apply {
            mealType = MealType.DESAYUNO.name
            foodName = "Huevos con espinaca"
            calories = 340.0
            proteinGrams = 29.0
            carbsGrams = 5.0
            fatGrams = 22.0
            mealTag = MealTag.HIGH_PROTEIN.storageKey
            dateEpochMillis = cal.timeInMillis
        }

        cal.set(2026, Calendar.DECEMBER, 12, 16, 45, 0)
        val m2 = MealLogEntity().apply {
            mealType = "custom-group-pre"
            foodName = "Avena con plátano"
            calories = 380.0
            proteinGrams = 14.0
            carbsGrams = 68.0
            fatGrams = 6.0
            mealTag = MealTag.PRE_WORKOUT.storageKey
            dateEpochMillis = cal.timeInMillis
        }

        val tpl = WeeklyMealPlanStore.fromMealLogs("Día de pierna", listOf(m1, m2))
        val json = WeeklyMealPlanStore.serializeTemplates(listOf(tpl))
        val parsed = WeeklyMealPlanStore.parseTemplates(json)

        assertEquals(1, parsed.size)
        assertEquals("Día de pierna", parsed[0].name)
        assertEquals(2, parsed[0].meals.size)
        assertEquals("custom-group-pre", parsed[0].meals[1].mealType)
        assertEquals(16, parsed[0].meals[1].hourOfDay)
        assertEquals(45, parsed[0].meals[1].minute)

        val target = Calendar.getInstance().apply { set(2027, Calendar.JANUARY, 5, 12, 0, 0) }
        val applied = WeeklyMealPlanStore.toMealEntities(parsed[0], target.timeInMillis)
        assertEquals(2, applied.size)
        val appliedCal = Calendar.getInstance().apply { timeInMillis = applied[1].dateEpochMillis }
        assertEquals(2027, appliedCal.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, appliedCal.get(Calendar.MONTH))
        assertEquals(5, appliedCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(16, appliedCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(45, appliedCal.get(Calendar.MINUTE))
    }
}
