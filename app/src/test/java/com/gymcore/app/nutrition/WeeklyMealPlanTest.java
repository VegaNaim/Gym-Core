package com.gymcore.app.nutrition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

public class WeeklyMealPlanTest {

    @Test
    public void presetWeeklyPlansCoverCutMaintainAndBulkWith7FullDaysEach() {
        List<WeeklyMealPlanCatalog.WeeklyPlan> plans = WeeklyMealPlanCatalog.getPresetPlans();
        assertEquals(3, plans.size());

        for (WeeklyMealPlanCatalog.WeeklyPlan plan : plans) {
            assertFalse(plan.getLocalizedName(false).isEmpty());
            assertFalse(plan.getLocalizedName(true).isEmpty());
            assertEquals("Expected 7 days in plan " + plan.id, 7, plan.days.size());
            for (WeeklyMealPlanCatalog.PlanDay day : plan.days) {
                assertTrue("Each day must have >= 3 meals", day.meals.size() >= 3);
                assertTrue("Daily calories must be > 1000", day.totalCalories() > 1000);
                assertTrue("Daily protein must be > 80g", day.totalProtein() > 80);
            }
        }

        // Verify caloric progression: Cut < Maintain < Bulk
        double cutAvg = plans.get(0).days.get(0).totalCalories();
        double maintainAvg = plans.get(1).days.get(0).totalCalories();
        double bulkAvg = plans.get(2).days.get(0).totalCalories();
        assertTrue(cutAvg < maintainAvg);
        assertTrue(maintainAvg < bulkAvg);
    }

    @Test
    public void buildsSequentialWeekEntitiesForArbitraryCalendarDate() {
        WeeklyMealPlanCatalog.WeeklyPlan maintain = WeeklyMealPlanCatalog.getPresetPlans().get(1);
        Calendar start = Calendar.getInstance();
        start.set(2026, Calendar.DECEMBER, 14, 12, 0, 0);
        start.set(Calendar.MILLISECOND, 0);

        List<MealLogEntity> weekMeals = WeeklyMealPlanCatalog.buildEntitiesForWeek(
                maintain, start.getTimeInMillis(), false);
        assertEquals(28, weekMeals.size());

        Calendar firstCal = Calendar.getInstance();
        firstCal.setTimeInMillis(weekMeals.get(0).dateEpochMillis);
        assertEquals(2026, firstCal.get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, firstCal.get(Calendar.MONTH));
        assertEquals(14, firstCal.get(Calendar.DAY_OF_MONTH));

        Calendar lastCal = Calendar.getInstance();
        lastCal.setTimeInMillis(weekMeals.get(weekMeals.size() - 1).dateEpochMillis);
        assertEquals(20, lastCal.get(Calendar.DAY_OF_MONTH));
    }

    @Test
    public void serializesAndRestoresCustomDayTemplatesCleanly() throws Exception {
        MealLogEntity m1 = new MealLogEntity();
        m1.mealType = MealType.DESAYUNO.name();
        m1.foodName = "Huevos con espinaca";
        m1.calories = 340;
        m1.proteinGrams = 29;
        m1.carbsGrams = 5;
        m1.fatGrams = 22;
        m1.mealTag = MealTag.HIGH_PROTEIN.getStorageKey();
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 12, 8, 15, 0);
        m1.dateEpochMillis = cal.getTimeInMillis();

        MealLogEntity m2 = new MealLogEntity();
        m2.mealType = "custom-group-pre";
        m2.foodName = "Avena con plátano";
        m2.calories = 380;
        m2.proteinGrams = 14;
        m2.carbsGrams = 68;
        m2.fatGrams = 6;
        m2.mealTag = MealTag.PRE_WORKOUT.getStorageKey();
        cal.set(2026, Calendar.DECEMBER, 12, 16, 45, 0);
        m2.dateEpochMillis = cal.getTimeInMillis();

        WeeklyMealPlanStore.SavedDayTemplate tpl =
                WeeklyMealPlanStore.fromMealLogs("Día de pierna", Arrays.asList(m1, m2));
        String json = WeeklyMealPlanStore.serializeTemplates(Collections.singletonList(tpl));
        List<WeeklyMealPlanStore.SavedDayTemplate> parsed = WeeklyMealPlanStore.parseTemplates(json);

        assertEquals(1, parsed.size());
        assertEquals("Día de pierna", parsed.get(0).name);
        assertEquals(2, parsed.get(0).meals.size());
        assertEquals("custom-group-pre", parsed.get(0).meals.get(1).mealType);
        assertEquals(16, parsed.get(0).meals.get(1).hourOfDay);
        assertEquals(45, parsed.get(0).meals.get(1).minute);

        // Apply to a target date and verify timestamps
        Calendar target = Calendar.getInstance();
        target.set(2027, Calendar.JANUARY, 5, 12, 0, 0);
        List<MealLogEntity> applied = WeeklyMealPlanStore.toMealEntities(
                parsed.get(0), target.getTimeInMillis());
        assertEquals(2, applied.size());
        Calendar appliedCal = Calendar.getInstance();
        appliedCal.setTimeInMillis(applied.get(1).dateEpochMillis);
        assertEquals(2027, appliedCal.get(Calendar.YEAR));
        assertEquals(Calendar.JANUARY, appliedCal.get(Calendar.MONTH));
        assertEquals(5, appliedCal.get(Calendar.DAY_OF_MONTH));
        assertEquals(16, appliedCal.get(Calendar.HOUR_OF_DAY));
        assertEquals(45, appliedCal.get(Calendar.MINUTE));
    }
}
