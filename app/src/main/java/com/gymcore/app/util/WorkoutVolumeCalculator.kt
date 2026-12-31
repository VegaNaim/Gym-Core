package com.gymcore.app.util

import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToLong

/**
 * Single source of truth for workout volume calculations, PDF display rounding
 * (rounding per set BEFORE summing exercise subtotals and grand totals to avoid ±1 drift),
 * and chronological nutrition meal ordering.
 */
object WorkoutVolumeCalculator {

    @JvmStatic
    fun isWarmup(setType: String?): Boolean =
        "WARMUP".equals(setType?.trim(), ignoreCase = true)

    @JvmStatic
    fun isEffectiveVolumeSet(set: SetLogEntity, includeWarmups: Boolean = false): Boolean {
        if (set.isDeleted || !set.isCompleted) return false
        if (!includeWarmups && isWarmup(set.setType)) return false
        return set.weightKg > 0.0 && set.reps > 0
    }

    /**
     * Computes exact effective volume in kg for a collection of sets.
     * Warmup sets are excluded by default across Analytics, Weekly Summary, and PDF exports.
     */
    @JvmStatic
    @JvmOverloads
    fun computeSetsVolumeKg(
        sets: List<SetLogEntity>,
        includeWarmups: Boolean = false
    ): Double {
        var total = 0.0
        for (set in sets) {
            if (isEffectiveVolumeSet(set, includeWarmups)) {
                total += set.weightKg * set.reps
            }
        }
        return total
    }

    /**
     * Computes unified total volume in kg across sessions within [startMillisInclusive, endMillisInclusive].
     * Uses the exact same time window and warmup exclusion rule everywhere in the app.
     */
    @JvmStatic
    @JvmOverloads
    fun computePeriodVolumeKg(
        sessions: List<WorkoutSessionEntity>,
        sets: List<SetLogEntity>,
        startMillisInclusive: Long,
        endMillisInclusive: Long = Long.MAX_VALUE,
        includeWarmups: Boolean = false
    ): Double {
        val validSessionIds = HashSet<Long>()
        for (session in sessions) {
            val ts = session.startTimestamp ?: continue
            if (!session.isDeleted && ts in startMillisInclusive..endMillisInclusive) {
                validSessionIds.add(session.id)
            }
        }
        if (validSessionIds.isEmpty()) return 0.0
        var total = 0.0
        for (set in sets) {
            if (set.sessionId in validSessionIds && isEffectiveVolumeSet(set, includeWarmups)) {
                total += set.weightKg * set.reps
            }
        }
        return total
    }

    /**
     * Rounds a storage weight (kg) to a clean display weight in the target unit.
     * For lb, rounds cleanly to nearest 0.5 lb (or whole integer when within 0.05) so
     * conversions like 60 kg -> 132.277 lb display cleanly as 132.5 lb or 132 lb without ugly decimals.
     * For kg, rounds to 1 decimal place.
     */
    @JvmStatic
    fun roundDisplayWeight(weightKg: Double, unit: String): Double {
        val isLb = UnitConverter.UNIT_LB.equals(unit.trim(), ignoreCase = true)
        val normalizedUnit = if (isLb) UnitConverter.UNIT_LB else UnitConverter.UNIT_KG
        val raw = UnitConverter.fromStorageKg(weightKg, normalizedUnit)
        if (!raw.isFinite() || raw <= 0.0) return 0.0
        return if (isLb) {
            val nearestHalf = round(raw * 2.0) / 2.0
            if (abs(nearestHalf - round(nearestHalf)) < 0.05) round(nearestHalf) else nearestHalf
        } else {
            round(raw * 10.0) / 10.0
        }
    }

    /**
     * Computes a single set's rounded display volume (integer) from its already-rounded display weight.
     * Summing these values guarantees that: sum(displayed sets) == exercise subtotal == grand total.
     */
    @JvmStatic
    fun computeRoundedSetDisplayVolume(weightKg: Double, reps: Int, unit: String): Long {
        if (weightKg <= 0.0 || reps <= 0) return 0L
        val cleanWeight = roundDisplayWeight(weightKg, unit)
        return (cleanWeight * reps).roundToLong()
    }

    /**
     * Sums per-set rounded display volumes so exercise subtotals and grand totals match exact sum
     * of displayed rows with zero ±1 rounding discrepancy.
     */
    @JvmStatic
    fun sumRoundedDisplayVolumes(sets: List<SetLogEntity>, unit: String, includeWarmups: Boolean = false): Long {
        var total = 0L
        for (set in sets) {
            if (isEffectiveVolumeSet(set, includeWarmups)) {
                total += computeRoundedSetDisplayVolume(set.weightKg, set.reps, unit)
            }
        }
        return total
    }

    /**
     * Canonical chronological order of daily meals: Desayuno -> Comida -> Snack -> Cena.
     */
    @JvmStatic
    fun mealTypeChronologicalRank(mealType: String?): Int {
        val norm = mealType?.trim()?.uppercase(Locale.US) ?: return 99
        return when {
            norm == "DESAYUNO" || norm == "BREAKFAST" -> 0
            norm == "COMIDA" || norm == "ALMUERZO" || norm == "LUNCH" -> 1
            norm == "SNACK" || norm == "MERIENDA" || norm == "COLACION" || norm == "COLACIÓN" -> 2
            norm == "CENA" || norm == "DINNER" -> 3
            else -> 4
        }
    }

    /**
     * Sorts meal logs in chronological meal-slot order (Desayuno -> Comida -> Snack -> Cena),
     * breaking ties by timestamp and id.
     */
    @JvmStatic
    fun sortMealsChronologically(meals: List<MealLogEntity>): List<MealLogEntity> =
        meals.sortedWith(
            compareBy<MealLogEntity> { mealTypeChronologicalRank(it.mealType) }
                .thenBy { it.dateEpochMillis }
                .thenBy { it.id }
        )

    /**
     * Returns consistent kcal for a meal or macro total.
     * When macros are provided (P/C/F > 0), uses the Atwater formula (4P + 4C + 9F) rounded to integer
     * if storedCalories is missing or diverges significantly (> 15 kcal) from the macro sum,
     * otherwise preserves storedCalories rounded consistently.
     */
    @JvmStatic
    fun consistentCalories(
        calories: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double
    ): Double {
        val macroSum = proteinG.coerceAtLeast(0.0) * 4.0 +
            carbsG.coerceAtLeast(0.0) * 4.0 +
            fatG.coerceAtLeast(0.0) * 9.0
        val safeCal = if (calories.isFinite() && calories > 0.0) calories else 0.0
        if (macroSum <= 0.0) return round(safeCal)
        if (safeCal <= 0.0 || abs(safeCal - macroSum) > 15.0) {
            return round(macroSum)
        }
        return round(safeCal)
    }

    /**
     * Stable exercise grouping key: uses Room `exerciseId` when linked (> 0),
     * falling back to normalized name for legacy unlinked rows (`exercise_id == 0`).
     */
    @JvmStatic
    fun exerciseHistoryKey(exerciseId: Long, exerciseName: String?): String =
        if (exerciseId > 0L) {
            "id:$exerciseId"
        } else {
            "name:${ExerciseMuscleResolver.normalizeName(exerciseName)}"
        }
}
