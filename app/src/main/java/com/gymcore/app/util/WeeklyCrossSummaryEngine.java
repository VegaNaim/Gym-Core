package com.gymcore.app.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Deterministic, rule-based weekly cross-analysis engine (ZERO AI, ZERO medical diagnoses).
 *
 * Compares the current 7-day window {@code [now - 7d .. now]} against the previous 7-day window
 * {@code [now - 14d .. now - 7d]} across:
 *   1. Total training volume (working sets only, excluding WARMUP)
 *   2. Estimated strength (Epley 1RM) on exercises trained in both windows
 *   3. Body weight (7-day calendar moving average)
 *   4. Waist circumference
 *   5. Daily average calories (across days with logged meals)
 *   6. Daily average protein (across days with logged meals)
 *
 * Explicitly reports every missing variable instead of inventing trends.
 */
public final class WeeklyCrossSummaryEngine {

    public static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;
    public static final long WEEK_MILLIS = 7L * DAY_MILLIS;

    private WeeklyCrossSummaryEngine() {
    }

    public enum MissingDomain {
        TRAINING_CURRENT_WEEK,
        TRAINING_PREVIOUS_WEEK,
        STRENGTH_COMPARISON,
        BODY_WEIGHT,
        WAIST,
        NUTRITION
    }

    public enum InsightKind {
        RECOMP_WAIST_DOWN_STRENGTH_UP,
        LEAN_GAIN_WEIGHT_UP_STRENGTH_UP,
        CUT_WEIGHT_DOWN_CALORIES_TRACKED,
        STRENGTH_PROGRESSION,
        STRENGTH_DROP,
        VOLUME_UP,
        VOLUME_DOWN,
        WAIST_DOWN,
        WAIST_UP,
        WEIGHT_TREND,
        NUTRITION_SUMMARY
    }

    public static final class ExerciseStrengthDelta {
        @NonNull
        public final String exerciseName;
        public final double previous1RmKg;
        public final double current1RmKg;
        public final double deltaKg;

        public ExerciseStrengthDelta(@NonNull String exerciseName,
                                     double previous1RmKg,
                                     double current1RmKg) {
            this.exerciseName = exerciseName;
            this.previous1RmKg = previous1RmKg;
            this.current1RmKg = current1RmKg;
            this.deltaKg = current1RmKg - previous1RmKg;
        }
    }

    public static final class CrossInsight {
        @NonNull
        public final InsightKind kind;
        @Nullable
        public final String exerciseName;
        public final double primaryValue;
        public final double secondaryValue;

        public CrossInsight(@NonNull InsightKind kind,
                            @Nullable String exerciseName,
                            double primaryValue,
                            double secondaryValue) {
            this.kind = kind;
            this.exerciseName = exerciseName;
            this.primaryValue = primaryValue;
            this.secondaryValue = secondaryValue;
        }
    }

    public static final class WeeklyCrossReport {
        public final int currentSessionsCount;
        public final int previousSessionsCount;
        public final double currentVolumeKg;
        public final double previousVolumeKg;
        @Nullable
        public final Double volumeDeltaPercent;

        @Nullable
        public final ExerciseStrengthDelta topStrengthGain;
        @Nullable
        public final ExerciseStrengthDelta topStrengthDrop;

        @Nullable
        public final Double currentWeightMa7Kg;
        @Nullable
        public final Double previousWeightMa7Kg;
        @Nullable
        public final Double weightMa7DeltaKg;

        @Nullable
        public final Double currentWaistCm;
        @Nullable
        public final Double previousWaistCm;
        @Nullable
        public final Double waistDeltaCm;

        @Nullable
        public final Double currentAvgDailyCalories;
        @Nullable
        public final Double previousAvgDailyCalories;
        @Nullable
        public final Double currentAvgDailyProteinG;
        @Nullable
        public final Double previousAvgDailyProteinG;
        public final int currentNutritionDays;
        public final int previousNutritionDays;

        @NonNull
        public final List<CrossInsight> insights;
        @NonNull
        public final List<MissingDomain> missingDomains;

        public WeeklyCrossReport(int currentSessionsCount,
                                 int previousSessionsCount,
                                 double currentVolumeKg,
                                 double previousVolumeKg,
                                 @Nullable Double volumeDeltaPercent,
                                 @Nullable ExerciseStrengthDelta topStrengthGain,
                                 @Nullable ExerciseStrengthDelta topStrengthDrop,
                                 @Nullable Double currentWeightMa7Kg,
                                 @Nullable Double previousWeightMa7Kg,
                                 @Nullable Double weightMa7DeltaKg,
                                 @Nullable Double currentWaistCm,
                                 @Nullable Double previousWaistCm,
                                 @Nullable Double waistDeltaCm,
                                 @Nullable Double currentAvgDailyCalories,
                                 @Nullable Double previousAvgDailyCalories,
                                 @Nullable Double currentAvgDailyProteinG,
                                 @Nullable Double previousAvgDailyProteinG,
                                 int currentNutritionDays,
                                 int previousNutritionDays,
                                 @NonNull List<CrossInsight> insights,
                                 @NonNull List<MissingDomain> missingDomains) {
            this.currentSessionsCount = currentSessionsCount;
            this.previousSessionsCount = previousSessionsCount;
            this.currentVolumeKg = currentVolumeKg;
            this.previousVolumeKg = previousVolumeKg;
            this.volumeDeltaPercent = volumeDeltaPercent;
            this.topStrengthGain = topStrengthGain;
            this.topStrengthDrop = topStrengthDrop;
            this.currentWeightMa7Kg = currentWeightMa7Kg;
            this.previousWeightMa7Kg = previousWeightMa7Kg;
            this.weightMa7DeltaKg = weightMa7DeltaKg;
            this.currentWaistCm = currentWaistCm;
            this.previousWaistCm = previousWaistCm;
            this.waistDeltaCm = waistDeltaCm;
            this.currentAvgDailyCalories = currentAvgDailyCalories;
            this.previousAvgDailyCalories = previousAvgDailyCalories;
            this.currentAvgDailyProteinG = currentAvgDailyProteinG;
            this.previousAvgDailyProteinG = previousAvgDailyProteinG;
            this.currentNutritionDays = currentNutritionDays;
            this.previousNutritionDays = previousNutritionDays;
            this.insights = Collections.unmodifiableList(insights);
            this.missingDomains = Collections.unmodifiableList(missingDomains);
        }
    }

    @NonNull
    public static WeeklyCrossReport evaluate(@Nullable List<WorkoutSessionEntity> sessions,
                                             @Nullable List<SetLogEntity> sets,
                                             @Nullable List<BodyMeasurementEntity> measurements,
                                             @Nullable List<MealLogEntity> meals,
                                             long nowEpochMillis) {
        return evaluate(sessions, sets, measurements, meals, nowEpochMillis, TimeZone.getDefault());
    }

    @NonNull
    public static WeeklyCrossReport evaluate(@Nullable List<WorkoutSessionEntity> sessions,
                                             @Nullable List<SetLogEntity> sets,
                                             @Nullable List<BodyMeasurementEntity> measurements,
                                             @Nullable List<MealLogEntity> meals,
                                             long nowEpochMillis,
                                             @NonNull TimeZone timeZone) {
        long currentStart = nowEpochMillis - WEEK_MILLIS;
        long previousStart = nowEpochMillis - (2L * WEEK_MILLIS);

        // 1. Sessions, Volume & Estimated 1RM per window
        Map<Long, Integer> sessionWindow = new HashMap<>(); // 1 = current, 2 = previous
        int currentSessions = 0;
        int previousSessions = 0;
        if (sessions != null) {
            for (WorkoutSessionEntity s : sessions) {
                if (s == null || s.isDeleted || !s.isFinished) continue;
                long ts = (s.startTimestamp != null && s.startTimestamp > 0L)
                        ? s.startTimestamp : s.updatedAt;
                if (ts >= currentStart && ts <= nowEpochMillis) {
                    sessionWindow.put(s.id, 1);
                    currentSessions++;
                } else if (ts >= previousStart && ts < currentStart) {
                    sessionWindow.put(s.id, 2);
                    previousSessions++;
                }
            }
        }

        double currentVol = 0.0;
        double previousVol = 0.0;
        Map<String, String> displayByNorm = new HashMap<>();
        Map<String, Double> currentBest1Rm = new HashMap<>();
        Map<String, Double> previousBest1Rm = new HashMap<>();

        if (sets != null) {
            for (SetLogEntity set : sets) {
                if (set == null || set.isDeleted || !set.isCompleted) continue;
                if (SetType.fromValue(set.setType) == SetType.WARMUP) continue;
                Integer win = sessionWindow.get(set.sessionId);
                if (win == null) continue;
                double vol = UnitConverter.calculateVolumeKg(set.weightKg, set.reps);
                double est1Rm = UnitConverter.calculateEpley1RMKg(set.weightKg, set.reps);
                String name = set.exerciseName == null ? "" : set.exerciseName.trim();
                String norm = ExerciseCatalogMatcher.normalize(name);

                if (win == 1) {
                    currentVol += vol;
                    if (!norm.isEmpty() && est1Rm > 0.0) {
                        displayByNorm.put(norm, name);
                        Double prev = currentBest1Rm.get(norm);
                        if (prev == null || est1Rm > prev) {
                            currentBest1Rm.put(norm, est1Rm);
                        }
                    }
                } else {
                    previousVol += vol;
                    if (!norm.isEmpty() && est1Rm > 0.0) {
                        displayByNorm.putIfAbsent(norm, name);
                        Double prev = previousBest1Rm.get(norm);
                        if (prev == null || est1Rm > prev) {
                            previousBest1Rm.put(norm, est1Rm);
                        }
                    }
                }
            }
        }

        Double volumeDeltaPct = (previousVol > 0.0 && currentVol > 0.0)
                ? ((currentVol - previousVol) / previousVol) * 100.0 : null;

        ExerciseStrengthDelta bestGain = null;
        ExerciseStrengthDelta worstDrop = null;
        for (Map.Entry<String, Double> entry : currentBest1Rm.entrySet()) {
            Double prev = previousBest1Rm.get(entry.getKey());
            if (prev == null || prev <= 0.0) continue;
            ExerciseStrengthDelta delta = new ExerciseStrengthDelta(
                    displayByNorm.get(entry.getKey()), prev, entry.getValue());
            if (delta.deltaKg >= 0.5 && (bestGain == null || delta.deltaKg > bestGain.deltaKg)) {
                bestGain = delta;
            }
            if (delta.deltaKg <= -1.0 && (worstDrop == null || delta.deltaKg < worstDrop.deltaKg)) {
                worstDrop = delta;
            }
        }

        // 2. Weight MA7 & Waist comparison
        Double currentMa7 = null;
        Double previousMa7 = null;
        List<BodyMeasurementAnalytics.SeriesPoint> weightSeries = BodyMeasurementAnalytics.computeSeries(
                measurements, BodyMeasurementAnalytics.Metric.WEIGHT,
                BodyMeasurementAnalytics.TimeRange.ALL, nowEpochMillis, timeZone);
        for (BodyMeasurementAnalytics.SeriesPoint pt : weightSeries) {
            if (pt.movingAverage7d == null) continue;
            if (pt.dateEpochMillis >= currentStart && pt.dateEpochMillis <= nowEpochMillis) {
                currentMa7 = pt.movingAverage7d;
            } else if (pt.dateEpochMillis >= previousStart && pt.dateEpochMillis < currentStart) {
                previousMa7 = pt.movingAverage7d;
            }
        }
        Double weightDelta = (currentMa7 != null && previousMa7 != null)
                ? (currentMa7 - previousMa7) : null;

        Double currentWaist = null;
        Double previousWaist = null;
        List<BodyMeasurementAnalytics.SeriesPoint> waistSeries = BodyMeasurementAnalytics.computeSeries(
                measurements, BodyMeasurementAnalytics.Metric.WAIST,
                BodyMeasurementAnalytics.TimeRange.ALL, nowEpochMillis, timeZone);
        for (BodyMeasurementAnalytics.SeriesPoint pt : waistSeries) {
            if (pt.dateEpochMillis >= currentStart && pt.dateEpochMillis <= nowEpochMillis) {
                currentWaist = pt.value;
            } else if (pt.dateEpochMillis >= previousStart && pt.dateEpochMillis < currentStart) {
                previousWaist = pt.value;
            }
        }
        Double waistDelta = (currentWaist != null && previousWaist != null)
                ? (currentWaist - previousWaist) : null;

        // 3. Nutrition (average daily calories & protein over logged calendar days)
        Map<Long, double[]> currentMealsByDay = new HashMap<>();
        Map<Long, double[]> previousMealsByDay = new HashMap<>();
        if (meals != null) {
            Calendar cal = Calendar.getInstance(timeZone);
            for (MealLogEntity m : meals) {
                if (m == null || m.isDeleted) continue;
                long ts = m.dateEpochMillis;
                if (ts < previousStart || ts > nowEpochMillis) continue;
                long dayNum = BodyMeasurementAnalytics.calendarDayNumber(cal, ts);
                Map<Long, double[]> target = ts >= currentStart ? currentMealsByDay : previousMealsByDay;
                double[] acc = target.get(dayNum);
                if (acc == null) {
                    acc = new double[2];
                    target.put(dayNum, acc);
                }
                acc[0] += Math.max(0.0, m.calories);
                acc[1] += Math.max(0.0, m.proteinGrams);
            }
        }

        int curNutDays = currentMealsByDay.size();
        int prevNutDays = previousMealsByDay.size();
        Double curAvgCals = averageIndex(currentMealsByDay, 0);
        Double prevAvgCals = averageIndex(previousMealsByDay, 0);
        Double curAvgProt = averageIndex(currentMealsByDay, 1);
        Double prevAvgProt = averageIndex(previousMealsByDay, 1);

        // 4. Deterministic Missing Data list (100% honest)
        List<MissingDomain> missing = new ArrayList<>();
        if (currentSessions == 0) {
            missing.add(MissingDomain.TRAINING_CURRENT_WEEK);
        } else if (previousSessions == 0) {
            missing.add(MissingDomain.TRAINING_PREVIOUS_WEEK);
        }
        if (bestGain == null && worstDrop == null) {
            // Check whether ANY exercise overlapped between both weeks
            boolean hasOverlap = false;
            for (String key : currentBest1Rm.keySet()) {
                if (previousBest1Rm.containsKey(key)) {
                    hasOverlap = true;
                    break;
                }
            }
            if (!hasOverlap && currentSessions > 0) {
                missing.add(MissingDomain.STRENGTH_COMPARISON);
            }
        }
        if (currentMa7 == null || previousMa7 == null) {
            missing.add(MissingDomain.BODY_WEIGHT);
        }
        if (currentWaist == null || previousWaist == null) {
            missing.add(MissingDomain.WAIST);
        }
        if (curNutDays == 0) {
            missing.add(MissingDomain.NUTRITION);
        }

        // 5. Deterministic Cross-Insights (clear factual rules, zero AI)
        List<CrossInsight> insights = new ArrayList<>();
        boolean strengthUp = bestGain != null && bestGain.deltaKg >= 0.5;
        boolean waistDown = waistDelta != null && waistDelta <= -0.3;
        boolean waistUp = waistDelta != null && waistDelta >= 0.5;
        boolean weightUp = weightDelta != null && weightDelta >= 0.2;
        boolean weightDown = weightDelta != null && weightDelta <= -0.2;

        if (waistDown && strengthUp) {
            insights.add(new CrossInsight(
                    InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP,
                    bestGain.exerciseName,
                    Math.abs(waistDelta),
                    bestGain.deltaKg));
        } else if (weightUp && strengthUp) {
            insights.add(new CrossInsight(
                    InsightKind.LEAN_GAIN_WEIGHT_UP_STRENGTH_UP,
                    bestGain.exerciseName,
                    weightDelta,
                    bestGain.deltaKg));
        } else if (strengthUp) {
            insights.add(new CrossInsight(
                    InsightKind.STRENGTH_PROGRESSION,
                    bestGain.exerciseName,
                    bestGain.deltaKg,
                    bestGain.current1RmKg));
        } else if (worstDrop != null) {
            insights.add(new CrossInsight(
                    InsightKind.STRENGTH_DROP,
                    worstDrop.exerciseName,
                    Math.abs(worstDrop.deltaKg),
                    worstDrop.current1RmKg));
        }

        if (weightDown && curAvgCals != null) {
            insights.add(new CrossInsight(
                    InsightKind.CUT_WEIGHT_DOWN_CALORIES_TRACKED,
                    null,
                    Math.abs(weightDelta),
                    curAvgCals));
        } else if (weightDelta != null && Math.abs(weightDelta) >= 0.2 && !(weightUp && strengthUp)) {
            insights.add(new CrossInsight(
                    InsightKind.WEIGHT_TREND,
                    null,
                    weightDelta,
                    currentMa7));
        }

        if (waistDown && !strengthUp) {
            insights.add(new CrossInsight(InsightKind.WAIST_DOWN, null, Math.abs(waistDelta), currentWaist));
        } else if (waistUp) {
            insights.add(new CrossInsight(InsightKind.WAIST_UP, null, waistDelta, currentWaist));
        }

        if (volumeDeltaPct != null) {
            if (volumeDeltaPct >= 5.0) {
                insights.add(new CrossInsight(InsightKind.VOLUME_UP, null, volumeDeltaPct, currentVol));
            } else if (volumeDeltaPct <= -5.0) {
                insights.add(new CrossInsight(InsightKind.VOLUME_DOWN, null, Math.abs(volumeDeltaPct), currentVol));
            }
        }

        if (curAvgCals != null && curAvgProt != null) {
            insights.add(new CrossInsight(
                    InsightKind.NUTRITION_SUMMARY, null, curAvgCals, curAvgProt));
        }

        return new WeeklyCrossReport(
                currentSessions, previousSessions, currentVol, previousVol, volumeDeltaPct,
                bestGain, worstDrop,
                currentMa7, previousMa7, weightDelta,
                currentWaist, previousWaist, waistDelta,
                curAvgCals, prevAvgCals, curAvgProt, prevAvgProt,
                curNutDays, prevNutDays,
                insights, missing
        );
    }

    @Nullable
    private static Double averageIndex(@NonNull Map<Long, double[]> byDay, int idx) {
        if (byDay.isEmpty()) {
            return null;
        }
        double sum = 0.0;
        for (double[] vals : byDay.values()) {
            sum += vals[idx];
        }
        return sum / byDay.size();
    }
}
