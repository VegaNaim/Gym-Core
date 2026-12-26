package com.gymcore.app.util

import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.models.ExerciseGuide
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.utils.UnitConverter
import java.util.Collections
import java.util.EnumMap
import java.util.Locale
import java.util.TreeMap
import kotlin.math.max

/**
 * Pure JVM-testable engine computing effective working sets per canonical [MuscleGroup].
 *
 * Explicit rules:
 * - Completed non-deleted working set (`setType != WARMUP`):
 *     +1.0 effective set to the exercise's primary muscle group
 *     +0.5 effective set to each secondary muscle group
 * - Warmup set (`setType == WARMUP`): 0.0 effective sets
 */
object MuscleVolumeCalculator {

    const val PRIMARY_WEIGHT = 1.0
    const val SECONDARY_WEIGHT = 0.5
    const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    enum class RadarCategory {
        BACK,
        CHEST,
        CORE,
        SHOULDERS,
        NECK,
        ARMS,
        FOREARMS,
        GLUTES,
        LEGS,
        CALVES;

        companion object {
            @JvmStatic
            fun fromMuscleGroup(group: MuscleGroup): RadarCategory = when (group) {
                MuscleGroup.LATS, MuscleGroup.UPPER_BACK, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS -> BACK
                MuscleGroup.CHEST -> CHEST
                MuscleGroup.ABS_CORE, MuscleGroup.OBLIQUES -> CORE
                MuscleGroup.FRONT_DELTS, MuscleGroup.SIDE_DELTS, MuscleGroup.REAR_DELTS -> SHOULDERS
                MuscleGroup.NECK -> NECK
                MuscleGroup.BICEPS, MuscleGroup.TRICEPS -> ARMS
                MuscleGroup.FOREARMS -> FOREARMS
                MuscleGroup.GLUTES -> GLUTES
                MuscleGroup.CALVES -> CALVES
                MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.ADDUCTORS, MuscleGroup.ABDUCTORS -> LEGS
            }
        }
    }

    class RadarComparison(
        currentValues: Map<RadarCategory, Double>,
        previousValues: Map<RadarCategory, Double>,
        @JvmField val maxValue: Double
    ) {
        @JvmField
        val currentValues: Map<RadarCategory, Double> = Collections.unmodifiableMap(currentValues)

        @JvmField
        val previousValues: Map<RadarCategory, Double> = Collections.unmodifiableMap(previousValues)
    }

    enum class TimeRange(@JvmField val days: Int) {
        DAYS_7(7),
        DAYS_30(30),
        MONTHS_3(90),
        YEAR_1(365),
        ALL(0);

        fun cutoffEpochMillis(nowEpochMillis: Long): Long =
            if (days <= 0) Long.MIN_VALUE else nowEpochMillis - (days * DAY_MILLIS)
    }

    class ExerciseContribution(
        @JvmField val exerciseName: String,
        @JvmField val isPrimary: Boolean,
        @JvmField val workingSets: Int,
        @JvmField val effectiveSets: Double,
        @JvmField val bestWeightKg: Double,
        @JvmField val bestEst1RmKg: Double
    )

    class MuscleSessionPoint(
        @JvmField val dateEpochMillis: Long,
        @JvmField val effectiveSets: Double,
        @JvmField val volumeKg: Double,
        @JvmField val bestEst1RmKg: Double
    )

    class MuscleBreakdown(
        @JvmField val muscleGroup: MuscleGroup,
        @JvmField val totalEffectiveSets: Double,
        @JvmField val primaryEffectiveSets: Double,
        @JvmField val secondaryEffectiveSets: Double,
        exercises: List<ExerciseContribution>,
        history: List<MuscleSessionPoint>
    ) {
        @JvmField
        val exercises: List<ExerciseContribution> = Collections.unmodifiableList(exercises)

        @JvmField
        val history: List<MuscleSessionPoint> = Collections.unmodifiableList(history)
    }

    class MuscleVolumeReport(
        effectiveSetsByMuscle: Map<MuscleGroup, Double>,
        breakdowns: Map<MuscleGroup, MuscleBreakdown>,
        @JvmField val maxEffectiveSets: Double,
        @JvmField val totalPrimaryWorkingSets: Double,
        unmappedExercises: List<String>
    ) {
        @JvmField
        val effectiveSetsByMuscle: Map<MuscleGroup, Double> = Collections.unmodifiableMap(effectiveSetsByMuscle)

        @JvmField
        val breakdowns: Map<MuscleGroup, MuscleBreakdown> = Collections.unmodifiableMap(breakdowns)

        @JvmField
        val unmappedExercises: List<String> = Collections.unmodifiableList(unmappedExercises)

        fun getSortedNonZeroBreakdowns(): List<MuscleBreakdown> =
            breakdowns.values
                .filter { it.totalEffectiveSets > 0.0 }
                .sortedByDescending { it.totalEffectiveSets }
    }

    private class MutableExerciseAcc(val displayName: String) {
        var everPrimary = false
        var workingSets = 0
        var effectiveSets = 0.0
        var bestWeightKg = 0.0
        var bestEst1RmKg = 0.0
    }

    private class MutableSessionAcc(val sessionTimestamp: Long) {
        var effectiveSets = 0.0
        var volumeKg = 0.0
        var bestEst1RmKg = 0.0
    }

    private class MutableMuscleAcc {
        var primaryEffectiveSets = 0.0
        var secondaryEffectiveSets = 0.0
        val byExercise = LinkedHashMap<String, MutableExerciseAcc>()
        val bySession = HashMap<Long, MutableSessionAcc>()
    }

    @JvmStatic
    fun computeRadarComparison(
        sessions: List<WorkoutSessionEntity>?,
        sets: List<SetLogEntity>?,
        catalog: List<ExerciseGuide>?,
        customMap: Map<String, CustomExerciseMuscleStore.MuscleAssignment>?,
        range: TimeRange,
        nowEpochMillis: Long
    ): RadarComparison {
        val current = EnumMap<RadarCategory, Double>(RadarCategory::class.java)
        val previous = EnumMap<RadarCategory, Double>(RadarCategory::class.java)
        for (cat in RadarCategory.values()) {
            current[cat] = 0.0
            previous[cat] = 0.0
        }
        if (sessions.isNullOrEmpty() || sets.isNullOrEmpty()) {
            return RadarComparison(current, previous, 0.0)
        }

        val currentCutoff = range.cutoffEpochMillis(nowEpochMillis)
        val prevStart = if (range.days > 0) currentCutoff - (range.days * DAY_MILLIS) else Long.MIN_VALUE

        val sessionBucket = HashMap<Long, Int>()
        for (session in sessions) {
            if (session == null || session.isDeleted) continue
            val ts = sessionTimestamp(session)
            if (ts in currentCutoff..nowEpochMillis) {
                sessionBucket[session.id] = 1
            } else if (range.days > 0 && ts in prevStart until currentCutoff) {
                sessionBucket[session.id] = 0
            }
        }

        val cache = HashMap<String, ExerciseMuscleResolver.ResolvedMuscles?>()
        for (set in sets) {
            if (set == null || set.isDeleted || !set.isCompleted) continue
            if (SetType.fromValue(set.setType) == SetType.WARMUP) continue
            val bucket = sessionBucket[set.sessionId] ?: continue
            val rawName = set.exerciseName?.trim().orEmpty()
            if (rawName.isEmpty()) continue

            val normKey = ExerciseCatalogMatcher.normalize(rawName)
            val resolved = if (cache.containsKey(normKey)) {
                cache[normKey]
            } else {
                ExerciseMuscleResolver.resolve(rawName, catalog, customMap).also { cache[normKey] = it }
            } ?: continue

            val target = if (bucket == 1) current else previous
            val primaryCat = RadarCategory.fromMuscleGroup(resolved.primary)
            target[primaryCat] = (target[primaryCat] ?: 0.0) + PRIMARY_WEIGHT
            for (sec in resolved.secondary) {
                if (sec == resolved.primary) continue
                val secCat = RadarCategory.fromMuscleGroup(sec)
                target[secCat] = (target[secCat] ?: 0.0) + SECONDARY_WEIGHT
            }
        }

        var maxVal = 0.0
        for (cat in RadarCategory.values()) {
            maxVal = max(maxVal, max(current[cat] ?: 0.0, previous[cat] ?: 0.0))
        }
        return RadarComparison(current, previous, maxVal)
    }

    @JvmStatic
    fun compute(
        sessions: List<WorkoutSessionEntity>?,
        sets: List<SetLogEntity>?,
        catalog: List<ExerciseGuide>?,
        customMap: Map<String, CustomExerciseMuscleStore.MuscleAssignment>?,
        range: TimeRange,
        nowEpochMillis: Long
    ): MuscleVolumeReport {
        val accByMuscle = EnumMap<MuscleGroup, MutableMuscleAcc>(MuscleGroup::class.java)
        for (group in MuscleGroup.values()) {
            accByMuscle[group] = MutableMuscleAcc()
        }

        if (sessions.isNullOrEmpty() || sets.isNullOrEmpty()) {
            return buildEmptyReport()
        }

        val cutoff = range.cutoffEpochMillis(nowEpochMillis)
        val validSessions = HashMap<Long, WorkoutSessionEntity>()
        for (session in sessions) {
            if (session == null || session.isDeleted) continue
            if (sessionTimestamp(session) >= cutoff) {
                validSessions[session.id] = session
            }
        }

        val resolveCache = HashMap<String, ExerciseMuscleResolver.ResolvedMuscles?>()
        val unmapped = LinkedHashSet<String>()
        var totalPrimarySets = 0.0

        for (set in sets) {
            if (set == null || set.isDeleted || !set.isCompleted) continue
            if (SetType.fromValue(set.setType) == SetType.WARMUP) continue
            val session = validSessions[set.sessionId] ?: continue
            val rawName = set.exerciseName?.trim().orEmpty()
            if (rawName.isEmpty()) continue

            val normKey = ExerciseCatalogMatcher.normalize(rawName)
            val resolved = if (resolveCache.containsKey(normKey)) {
                resolveCache[normKey]
            } else {
                ExerciseMuscleResolver.resolve(rawName, catalog, customMap).also { resolveCache[normKey] = it }
            }
            if (resolved == null) {
                unmapped.add(rawName)
                continue
            }

            val ts = sessionTimestamp(session)
            val vol = UnitConverter.calculateVolumeKg(set.weightKg, set.reps)
            val est1Rm = UnitConverter.calculateEpley1RMKg(set.weightKg, set.reps)

            totalPrimarySets += PRIMARY_WEIGHT
            recordContribution(
                accByMuscle[resolved.primary], rawName, normKey,
                session.id, ts, true, PRIMARY_WEIGHT, set.weightKg, vol, est1Rm
            )

            for (sec in resolved.secondary) {
                if (sec == resolved.primary) continue
                recordContribution(
                    accByMuscle[sec], rawName, normKey,
                    session.id, ts, false, SECONDARY_WEIGHT, set.weightKg, vol * SECONDARY_WEIGHT, est1Rm
                )
            }
        }

        val totals = EnumMap<MuscleGroup, Double>(MuscleGroup::class.java)
        val breakdowns = EnumMap<MuscleGroup, MuscleBreakdown>(MuscleGroup::class.java)
        var maxEff = 0.0

        for (group in MuscleGroup.values()) {
            val acc = accByMuscle[group]!!
            val total = acc.primaryEffectiveSets + acc.secondaryEffectiveSets
            totals[group] = total
            if (total > maxEff) maxEff = total

            val exList = acc.byExercise.values.map { ex ->
                ExerciseContribution(
                    ex.displayName, ex.everPrimary, ex.workingSets,
                    ex.effectiveSets, ex.bestWeightKg, ex.bestEst1RmKg
                )
            }.sortedWith(
                compareByDescending<ExerciseContribution> { it.effectiveSets }
                    .thenBy { it.exerciseName.lowercase(Locale.US) }
            )

            val byTime = TreeMap<Long, MutableList<MutableSessionAcc>>()
            for (sAcc in acc.bySession.values) {
                byTime.getOrPut(sAcc.sessionTimestamp) { ArrayList() }.add(sAcc)
            }
            val history = ArrayList<MuscleSessionPoint>(acc.bySession.size)
            for (bucket in byTime.values) {
                for (sAcc in bucket) {
                    history.add(
                        MuscleSessionPoint(
                            sAcc.sessionTimestamp, sAcc.effectiveSets, sAcc.volumeKg, sAcc.bestEst1RmKg
                        )
                    )
                }
            }
            history.sortBy { it.dateEpochMillis }

            breakdowns[group] = MuscleBreakdown(
                group, total, acc.primaryEffectiveSets, acc.secondaryEffectiveSets, exList, history
            )
        }

        return MuscleVolumeReport(totals, breakdowns, maxEff, totalPrimarySets, ArrayList(unmapped))
    }

    private fun recordContribution(
        muscleAcc: MutableMuscleAcc?,
        displayName: String,
        normKey: String,
        sessionId: Long,
        sessionTs: Long,
        isPrimary: Boolean,
        weight: Double,
        weightKg: Double,
        volumeKg: Double,
        est1RmKg: Double
    ) {
        if (muscleAcc == null) return
        if (isPrimary) {
            muscleAcc.primaryEffectiveSets += weight
        } else {
            muscleAcc.secondaryEffectiveSets += weight
        }

        val exAcc = muscleAcc.byExercise.getOrPut(normKey) { MutableExerciseAcc(displayName) }
        if (isPrimary) exAcc.everPrimary = true
        exAcc.workingSets++
        exAcc.effectiveSets += weight
        if (weightKg > exAcc.bestWeightKg) exAcc.bestWeightKg = weightKg
        if (est1RmKg > exAcc.bestEst1RmKg) exAcc.bestEst1RmKg = est1RmKg

        val sAcc = muscleAcc.bySession.getOrPut(sessionId) { MutableSessionAcc(sessionTs) }
        sAcc.effectiveSets += weight
        sAcc.volumeKg += volumeKg
        if (est1RmKg > sAcc.bestEst1RmKg) sAcc.bestEst1RmKg = est1RmKg
    }

    private fun sessionTimestamp(session: WorkoutSessionEntity): Long =
        session.startTimestamp?.takeIf { it > 0L } ?: session.updatedAt

    private fun buildEmptyReport(): MuscleVolumeReport {
        val totals = EnumMap<MuscleGroup, Double>(MuscleGroup::class.java)
        val breakdowns = EnumMap<MuscleGroup, MuscleBreakdown>(MuscleGroup::class.java)
        for (g in MuscleGroup.values()) {
            totals[g] = 0.0
            breakdowns[g] = MuscleBreakdown(g, 0.0, 0.0, 0.0, emptyList(), emptyList())
        }
        return MuscleVolumeReport(totals, breakdowns, 0.0, 0.0, emptyList())
    }
}
