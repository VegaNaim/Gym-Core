package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.util.WeeklyCrossSummaryEngine.InsightKind;
import com.gymcore.app.util.WeeklyCrossSummaryEngine.MissingDomain;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.TimeZone;

public class WeeklyCrossSummaryEngineTest {

    private static final long DAY = WeeklyCrossSummaryEngine.DAY_MILLIS;
    private static final long NOW = 1_760_000_000_000L;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    @Test
    public void emitsRecompCrossInsightWhenWaistDropsAndEstimated1RmRises() {
        WorkoutSessionEntity prevSession = makeSession(1L, NOW - 10L * DAY);
        WorkoutSessionEntity currSession = makeSession(2L, NOW - 2L * DAY);

        // Previous week: Bench 80 kg x 5 (1RM = 93.33 kg); Current week: Bench 85 kg x 5 (1RM = 99.17 kg)
        // Warmup set of 200 kg x 10 MUST be ignored!
        SetLogEntity prevSet = makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 5);
        SetLogEntity currSet = makeSet(2L, "Press de banca plano", SetType.NORMAL, 85.0, 5);
        SetLogEntity warmupOutlier = makeSet(2L, "Press de banca plano", SetType.WARMUP, 200.0, 10);

        BodyMeasurementEntity prevBm = makeBm(NOW - 10L * DAY, 80.0, 86.0);
        BodyMeasurementEntity currBm = makeBm(NOW - 2L * DAY, 79.4, 84.5);

        MealLogEntity meal1 = makeMeal(NOW - 2L * DAY, 1200, 95);
        MealLogEntity meal2 = makeMeal(NOW - 2L * DAY + 3_600_000L, 1100, 85); // same calendar day -> 2300 kcal, 180g prot

        WeeklyCrossSummaryEngine.WeeklyCrossReport report = WeeklyCrossSummaryEngine.evaluate(
                Arrays.asList(prevSession, currSession),
                Arrays.asList(prevSet, currSet, warmupOutlier),
                Arrays.asList(prevBm, currBm),
                Arrays.asList(meal1, meal2),
                NOW, UTC);

        assertTrue("Expected zero missing domains when all signals are present",
                report.missingDomains.isEmpty());
        assertNotNull(report.topStrengthGain);
        assertEquals("Press de banca plano", report.topStrengthGain.exerciseName);
        assertTrue(report.topStrengthGain.deltaKg > 5.0);
        assertEquals(-1.5, report.waistDeltaCm, 0.001);
        assertEquals(2300.0, report.currentAvgDailyCalories, 0.01);
        assertEquals(180.0, report.currentAvgDailyProteinG, 0.01);

        boolean foundRecomp = false;
        boolean foundNutrition = false;
        for (WeeklyCrossSummaryEngine.CrossInsight ins : report.insights) {
            if (ins.kind == InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP) {
                foundRecomp = true;
            }
            if (ins.kind == InsightKind.NUTRITION_SUMMARY) {
                foundNutrition = true;
            }
        }
        assertTrue("Expected RECOMP_WAIST_DOWN_STRENGTH_UP insight", foundRecomp);
        assertTrue("Expected NUTRITION_SUMMARY insight", foundNutrition);
    }

    @Test
    public void reportsAllMissingDomainsHonestlyAndNeverInventsTrendsWhenEmpty() {
        WeeklyCrossSummaryEngine.WeeklyCrossReport empty = WeeklyCrossSummaryEngine.evaluate(
                Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList(),
                NOW, UTC);

        assertTrue("Must never invent insights with empty data", empty.insights.isEmpty());
        assertTrue(empty.missingDomains.contains(MissingDomain.TRAINING_CURRENT_WEEK));
        assertTrue(empty.missingDomains.contains(MissingDomain.BODY_WEIGHT));
        assertTrue(empty.missingDomains.contains(MissingDomain.WAIST));
        assertTrue(empty.missingDomains.contains(MissingDomain.NUTRITION));
    }

    @Test
    public void flagsMissingWaistAndNutritionExplicitlyWhenOnlyTrainingExists() {
        WorkoutSessionEntity prevSession = makeSession(1L, NOW - 11L * DAY);
        WorkoutSessionEntity currSession = makeSession(2L, NOW - 1L * DAY);
        SetLogEntity prevSet = makeSet(1L, "Sentadilla", SetType.NORMAL, 100.0, 5);
        SetLogEntity currSet = makeSet(2L, "Sentadilla", SetType.NORMAL, 105.0, 5);

        WeeklyCrossSummaryEngine.WeeklyCrossReport report = WeeklyCrossSummaryEngine.evaluate(
                Arrays.asList(prevSession, currSession),
                Arrays.asList(prevSet, currSet),
                Collections.emptyList(),
                Collections.emptyList(),
                NOW, UTC);

        assertFalse(report.insights.isEmpty());
        assertEquals(InsightKind.STRENGTH_PROGRESSION, report.insights.get(0).kind);
        assertTrue(report.missingDomains.contains(MissingDomain.BODY_WEIGHT));
        assertTrue(report.missingDomains.contains(MissingDomain.WAIST));
        assertTrue(report.missingDomains.contains(MissingDomain.NUTRITION));
        assertFalse(report.missingDomains.contains(MissingDomain.TRAINING_CURRENT_WEEK));
    }

    private static WorkoutSessionEntity makeSession(long id, long ts) {
        WorkoutSessionEntity s = new WorkoutSessionEntity();
        s.id = id;
        s.startTimestamp = ts;
        s.updatedAt = ts;
        s.isFinished = true;
        s.isDeleted = false;
        return s;
    }

    private static SetLogEntity makeSet(long sessionId, String name, SetType type,
                                        double weightKg, int reps) {
        SetLogEntity e = new SetLogEntity();
        e.sessionId = sessionId;
        e.exerciseName = name;
        e.setType = type.name();
        e.weightKg = weightKg;
        e.reps = reps;
        e.isCompleted = true;
        e.isDeleted = false;
        return e;
    }

    private static BodyMeasurementEntity makeBm(long ts, Double weightKg, Double waistCm) {
        BodyMeasurementEntity e = new BodyMeasurementEntity();
        e.dateEpochMillis = ts;
        e.weightKg = weightKg;
        e.waistCm = waistCm;
        e.isDeleted = false;
        return e;
    }

    private static MealLogEntity makeMeal(long ts, double cals, double protein) {
        MealLogEntity m = new MealLogEntity();
        m.dateEpochMillis = ts;
        m.calories = cals;
        m.proteinGrams = protein;
        m.isDeleted = false;
        return m;
    }
}
