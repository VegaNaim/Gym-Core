package com.gymcore.app.util

import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.utils.UnitConverter
import java.util.Calendar
import java.util.Collections
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max

/**
 * Deterministic, rule-based cross-analysis engine (ZERO AI, ZERO medical diagnoses).
 * Compares the current window against the previous window across training volume,
 * estimated strength (Epley 1RM), body weight (MA7), waist circumference, calories & protein.
 */
object WeeklyCrossSummaryEngine {

    const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    const val WEEK_MILLIS = 7L * DAY_MILLIS

    enum class MissingDomain {
        TRAINING_CURRENT_WEEK,
        TRAINING_PREVIOUS_WEEK,
        STRENGTH_COMPARISON,
        BODY_WEIGHT,
        WAIST,
        NUTRITION
    }

    enum class InsightKind {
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

    class ExerciseStrengthDelta(
        @JvmField val exerciseName: String,
        @JvmField val previous1RmKg: Double,
        @JvmField val current1RmKg: Double
    ) {
        @JvmField
        val deltaKg: Double = current1RmKg - previous1RmKg
    }

    class CrossInsight(
        @JvmField val kind: InsightKind,
        @JvmField val exerciseName: String?,
        @JvmField val primaryValue: Double,
        @JvmField val secondaryValue: Double
    )

    class WeeklyCrossReport(
        @JvmField val currentSessionsCount: Int,
        @JvmField val previousSessionsCount: Int,
        @JvmField val currentVolumeKg: Double,
        @JvmField val previousVolumeKg: Double,
        @JvmField val volumeDeltaPercent: Double?,
        @JvmField val topStrengthGain: ExerciseStrengthDelta?,
        @JvmField val topStrengthDrop: ExerciseStrengthDelta?,
        @JvmField val currentWeightMa7Kg: Double?,
        @JvmField val previousWeightMa7Kg: Double?,
        @JvmField val weightMa7DeltaKg: Double?,
        @JvmField val currentWaistCm: Double?,
        @JvmField val previousWaistCm: Double?,
        @JvmField val waistDeltaCm: Double?,
        @JvmField val currentAvgDailyCalories: Double?,
        @JvmField val previousAvgDailyCalories: Double?,
        @JvmField val currentAvgDailyProteinG: Double?,
        @JvmField val previousAvgDailyProteinG: Double?,
        @JvmField val currentNutritionDays: Int,
        @JvmField val previousNutritionDays: Int,
        insights: List<CrossInsight>,
        missingDomains: List<MissingDomain>
    ) {
        @JvmField
        val insights: List<CrossInsight> = Collections.unmodifiableList(insights)

        @JvmField
        val missingDomains: List<MissingDomain> = Collections.unmodifiableList(missingDomains)
    }

    @JvmStatic
    @JvmOverloads
    fun evaluate(
        sessions: List<WorkoutSessionEntity>?,
        sets: List<SetLogEntity>?,
        measurements: List<BodyMeasurementEntity>?,
        meals: List<MealLogEntity>?,
        nowEpochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): WeeklyCrossReport = evaluateForWindow(
        sessions, sets, measurements, meals, nowEpochMillis, 7, timeZone
    )

    /**
     * Evaluates deterministic cross-domain metrics for a configurable window in days
     * (7, 30, 90, 365) or `<= 0` for all-time historical summary with no previous-period comparison.
     */
    @JvmStatic
    @JvmOverloads
    fun evaluateForWindow(
        sessions: List<WorkoutSessionEntity>?,
        sets: List<SetLogEntity>?,
        measurements: List<BodyMeasurementEntity>?,
        meals: List<MealLogEntity>?,
        nowEpochMillis: Long,
        windowDays: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): WeeklyCrossReport {
        val isAllTime = windowDays <= 0
        val windowMillis = if (isAllTime) 0L else windowDays * DAY_MILLIS
        val currentStart = if (isAllTime) Long.MIN_VALUE else nowEpochMillis - windowMillis
        val previousStart = if (isAllTime) Long.MIN_VALUE else nowEpochMillis - (2L * windowMillis)

        // 1. Sessions, Volume & Estimated 1RM per window
        val sessionWindow = HashMap<Long, Int>() // 1 = current, 2 = previous
        var currentSessions = 0
        var previousSessions = 0
        sessions?.forEach { s ->
            if (s == null || s.isDeleted || !s.isFinished) return@forEach
            val ts = s.startTimestamp?.takeIf { it > 0L } ?: s.updatedAt
            if (ts in currentStart..nowEpochMillis) {
                sessionWindow[s.id] = 1
                currentSessions++
            } else if (!isAllTime && ts in previousStart until currentStart) {
                sessionWindow[s.id] = 2
                previousSessions++
            }
        }

        var currentVol = 0.0
        var previousVol = 0.0
        val displayByNorm = HashMap<String, String>()
        val currentBest1Rm = HashMap<String, Double>()
        val previousBest1Rm = HashMap<String, Double>()

        sets?.forEach { set ->
            if (set == null || set.isDeleted || !set.isCompleted) return@forEach
            if (SetType.fromValue(set.setType) == SetType.WARMUP) return@forEach
            val win = sessionWindow[set.sessionId] ?: return@forEach
            val vol = UnitConverter.calculateVolumeKg(set.weightKg, set.reps)
            val est1Rm = UnitConverter.calculateEpley1RMKg(set.weightKg, set.reps)
            val name = set.exerciseName?.trim().orEmpty()
            val norm = ExerciseCatalogMatcher.normalize(name)

            if (win == 1) {
                currentVol += vol
                if (norm.isNotEmpty() && est1Rm > 0.0) {
                    displayByNorm[norm] = name
                    val prev = currentBest1Rm[norm]
                    if (prev == null || est1Rm > prev) currentBest1Rm[norm] = est1Rm
                }
            } else {
                previousVol += vol
                if (norm.isNotEmpty() && est1Rm > 0.0) {
                    displayByNorm.putIfAbsent(norm, name)
                    val prev = previousBest1Rm[norm]
                    if (prev == null || est1Rm > prev) previousBest1Rm[norm] = est1Rm
                }
            }
        }

        val volumeDeltaPct = if (previousVol > 0.0 && currentVol > 0.0) {
            ((currentVol - previousVol) / previousVol) * 100.0
        } else {
            null
        }

        var bestGain: ExerciseStrengthDelta? = null
        var worstDrop: ExerciseStrengthDelta? = null
        for ((key, curVal) in currentBest1Rm) {
            val prev = previousBest1Rm[key] ?: continue
            if (prev <= 0.0) continue
            val delta = ExerciseStrengthDelta(displayByNorm[key] ?: key, prev, curVal)
            if (delta.deltaKg >= 0.5 && (bestGain == null || delta.deltaKg > bestGain.deltaKg)) {
                bestGain = delta
            }
            if (delta.deltaKg <= -1.0 && (worstDrop == null || delta.deltaKg < worstDrop.deltaKg)) {
                worstDrop = delta
            }
        }

        // 2. Weight MA7 & Waist comparison
        var currentMa7: Double? = null
        var previousMa7: Double? = null
        val weightSeries = BodyMeasurementAnalytics.computeSeries(
            measurements, BodyMeasurementAnalytics.Metric.WEIGHT,
            BodyMeasurementAnalytics.TimeRange.ALL, nowEpochMillis, timeZone
        )
        for (pt in weightSeries) {
            val ma7 = pt.movingAverage7d ?: continue
            if (pt.dateEpochMillis in currentStart..nowEpochMillis) {
                currentMa7 = ma7
            } else if (!isAllTime && pt.dateEpochMillis in previousStart until currentStart) {
                previousMa7 = ma7
            }
        }
        val weightDelta = if (currentMa7 != null && previousMa7 != null) currentMa7 - previousMa7 else null

        var currentWaist: Double? = null
        var previousWaist: Double? = null
        val waistSeries = BodyMeasurementAnalytics.computeSeries(
            measurements, BodyMeasurementAnalytics.Metric.WAIST,
            BodyMeasurementAnalytics.TimeRange.ALL, nowEpochMillis, timeZone
        )
        for (pt in waistSeries) {
            if (pt.dateEpochMillis in currentStart..nowEpochMillis) {
                currentWaist = pt.value
            } else if (!isAllTime && pt.dateEpochMillis in previousStart until currentStart) {
                previousWaist = pt.value
            }
        }
        val waistDelta = if (currentWaist != null && previousWaist != null) currentWaist - previousWaist else null

        // 3. Nutrition (average daily calories & protein over logged calendar days)
        val currentMealsByDay = HashMap<Long, DoubleArray>()
        val previousMealsByDay = HashMap<Long, DoubleArray>()
        if (meals != null) {
            val cal = Calendar.getInstance(timeZone)
            for (m in meals) {
                if (m == null || m.isDeleted) continue
                val ts = m.dateEpochMillis
                if (ts > nowEpochMillis || (!isAllTime && ts < previousStart)) continue
                val dayNum = BodyMeasurementAnalytics.calendarDayNumber(cal, ts)
                val target = if (isAllTime || ts >= currentStart) currentMealsByDay else previousMealsByDay
                val acc = target.getOrPut(dayNum) { DoubleArray(2) }
                acc[0] += max(0.0, m.calories)
                acc[1] += max(0.0, m.proteinGrams)
            }
        }

        val curNutDays = currentMealsByDay.size
        val prevNutDays = previousMealsByDay.size
        val curAvgCals = averageIndex(currentMealsByDay, 0)
        val prevAvgCals = averageIndex(previousMealsByDay, 0)
        val curAvgProt = averageIndex(currentMealsByDay, 1)
        val prevAvgProt = averageIndex(previousMealsByDay, 1)

        // 4. Deterministic Missing Data list (100% honest)
        val missing = ArrayList<MissingDomain>()
        if (currentSessions == 0) {
            missing.add(MissingDomain.TRAINING_CURRENT_WEEK)
        } else if (!isAllTime && previousSessions == 0) {
            missing.add(MissingDomain.TRAINING_PREVIOUS_WEEK)
        }
        if (!isAllTime && bestGain == null && worstDrop == null) {
            val hasOverlap = currentBest1Rm.keys.any { previousBest1Rm.containsKey(it) }
            if (!hasOverlap && currentSessions > 0) {
                missing.add(MissingDomain.STRENGTH_COMPARISON)
            }
        }
        if (!isAllTime && (currentMa7 == null || previousMa7 == null)) {
            missing.add(MissingDomain.BODY_WEIGHT)
        }
        if (!isAllTime && (currentWaist == null || previousWaist == null)) {
            missing.add(MissingDomain.WAIST)
        }
        if (curNutDays == 0) {
            missing.add(MissingDomain.NUTRITION)
        }

        // 5. Deterministic Cross-Insights (clear factual rules, zero AI)
        val insights = ArrayList<CrossInsight>()
        val strengthUp = bestGain != null && bestGain.deltaKg >= 0.5
        val waistDown = waistDelta != null && waistDelta <= -0.3
        val waistUp = waistDelta != null && waistDelta >= 0.5
        val weightUp = weightDelta != null && weightDelta >= 0.2
        val weightDown = weightDelta != null && weightDelta <= -0.2

        when {
            waistDown && strengthUp -> insights.add(
                CrossInsight(
                    InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP,
                    bestGain!!.exerciseName,
                    abs(waistDelta!!),
                    bestGain.deltaKg
                )
            )
            weightUp && strengthUp -> insights.add(
                CrossInsight(
                    InsightKind.LEAN_GAIN_WEIGHT_UP_STRENGTH_UP,
                    bestGain!!.exerciseName,
                    weightDelta!!,
                    bestGain.deltaKg
                )
            )
            strengthUp -> insights.add(
                CrossInsight(
                    InsightKind.STRENGTH_PROGRESSION,
                    bestGain!!.exerciseName,
                    bestGain.deltaKg,
                    bestGain.current1RmKg
                )
            )
            worstDrop != null -> insights.add(
                CrossInsight(
                    InsightKind.STRENGTH_DROP,
                    worstDrop.exerciseName,
                    abs(worstDrop.deltaKg),
                    worstDrop.current1RmKg
                )
            )
        }

        if (weightDown && curAvgCals != null) {
            insights.add(
                CrossInsight(
                    InsightKind.CUT_WEIGHT_DOWN_CALORIES_TRACKED,
                    null,
                    abs(weightDelta!!),
                    curAvgCals
                )
            )
        } else if (weightDelta != null && abs(weightDelta) >= 0.2 && !(weightUp && strengthUp)) {
            insights.add(CrossInsight(InsightKind.WEIGHT_TREND, null, weightDelta, currentMa7!!))
        }

        if (waistDown && !strengthUp) {
            insights.add(CrossInsight(InsightKind.WAIST_DOWN, null, abs(waistDelta!!), currentWaist!!))
        } else if (waistUp) {
            insights.add(CrossInsight(InsightKind.WAIST_UP, null, waistDelta!!, currentWaist!!))
        }

        if (volumeDeltaPct != null) {
            if (volumeDeltaPct >= 5.0) {
                insights.add(CrossInsight(InsightKind.VOLUME_UP, null, volumeDeltaPct, currentVol))
            } else if (volumeDeltaPct <= -5.0) {
                insights.add(CrossInsight(InsightKind.VOLUME_DOWN, null, abs(volumeDeltaPct), currentVol))
            }
        }

        if (curAvgCals != null && curAvgProt != null) {
            insights.add(CrossInsight(InsightKind.NUTRITION_SUMMARY, null, curAvgCals, curAvgProt))
        }

        return WeeklyCrossReport(
            currentSessions, previousSessions, currentVol, previousVol, volumeDeltaPct,
            bestGain, worstDrop,
            currentMa7, previousMa7, weightDelta,
            currentWaist, previousWaist, waistDelta,
            curAvgCals, prevAvgCals, curAvgProt, prevAvgProt,
            curNutDays, prevNutDays,
            insights, missing
        )
    }

    private fun averageIndex(byDay: Map<Long, DoubleArray>, idx: Int): Double? {
        if (byDay.isEmpty()) return null
        var sum = 0.0
        for (vals in byDay.values) sum += vals[idx]
        return sum / byDay.size
    }
}
