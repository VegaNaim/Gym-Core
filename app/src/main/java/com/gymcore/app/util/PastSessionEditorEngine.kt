package com.gymcore.app.util

import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.utils.UnitConverter
import java.util.Collections
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Pure JVM-testable engine backing the Full Past-Session Editor:
 * - Parses and formats session durations in hh:mm:ss, mm:ss, or plain minutes.
 * - Groups persisted [SetLogEntity] rows into editable exercise blocks.
 * - Computes exact atomic insert/update/soft-delete diffs preserving UUIDs and sync flags.
 * - Recalculates Personal Records (PRs) via [PrCalculator] for every affected exercise.
 */
object PastSessionEditorEngine {

    const val MAX_DURATION_SECONDS = 3L * 24L * 60L * 60L // 72h safety cap

    class EditedSetItem(
        @JvmField var existingSetId: Long, // >0 for existing SetLogEntity, <=0 for new set
        weightKg: Double,
        reps: Int,
        setType: String?,
        @JvmField var isCompleted: Boolean,
        notes: String?
    ) {
        @JvmField
        var weightKg: Double = max(0.0, weightKg)

        @JvmField
        var reps: Int = max(0, reps)

        @JvmField
        var setType: String = SetType.fromValue(setType).name

        @JvmField
        var notes: String = notes?.trim().orEmpty()
    }

    class EditedExerciseBlock(
        exerciseName: String,
        sets: List<EditedSetItem>?
    ) {
        @JvmField
        var exerciseName: String = exerciseName.trim()

        @JvmField
        val sets: MutableList<EditedSetItem> =
            if (sets == null) ArrayList() else ArrayList(sets)
    }

    class EditedSessionPayload(
        @JvmField val sessionId: Long,
        sessionName: String,
        category: String?,
        startTimestamp: Long,
        durationSeconds: Long,
        exercises: List<EditedExerciseBlock>
    ) {
        @JvmField
        val sessionName: String = sessionName.trim()

        @JvmField
        val category: String = category?.trim().orEmpty()

        @JvmField
        val startTimestamp: Long = max(0L, startTimestamp)

        @JvmField
        val durationSeconds: Long = clampDuration(durationSeconds)

        @JvmField
        val exercises: List<EditedExerciseBlock> = Collections.unmodifiableList(ArrayList(exercises))
    }

    class LoadedSession(
        @JvmField val session: WorkoutSessionEntity,
        @JvmField val exercises: List<EditedExerciseBlock>
    )

    class PlannedSetUpdate(
        @JvmField val setId: Long,
        @JvmField val exerciseName: String,
        @JvmField val setNumber: Int,
        @JvmField val weightKg: Double,
        @JvmField val reps: Int,
        @JvmField val setType: String,
        @JvmField val isCompleted: Boolean,
        @JvmField val notes: String
    )

    class PlannedSetInsert(
        @JvmField val exerciseName: String,
        @JvmField val setNumber: Int,
        @JvmField val weightKg: Double,
        @JvmField val reps: Int,
        @JvmField val setType: String,
        @JvmField val isCompleted: Boolean,
        @JvmField val notes: String
    )

    class SessionDiffPlan(
        updates: List<PlannedSetUpdate>,
        inserts: List<PlannedSetInsert>,
        softDeleteSetIds: List<Long>,
        affectedExercises: Set<String>
    ) {
        @JvmField
        val updates: List<PlannedSetUpdate> = Collections.unmodifiableList(updates)

        @JvmField
        val inserts: List<PlannedSetInsert> = Collections.unmodifiableList(inserts)

        @JvmField
        val softDeleteSetIds: List<Long> = Collections.unmodifiableList(softDeleteSetIds)

        @JvmField
        val affectedExercises: Set<String> = Collections.unmodifiableSet(affectedExercises)
    }

    class ExercisePrSummary(
        @JvmField val exerciseName: String,
        @JvmField val bestWeightKg: Double,
        @JvmField val bestEst1RmKg: Double,
        @JvmField val bestSetVolumeKg: Double,
        @JvmField val sessionHoldsPr: Boolean
    )

    class SaveSummary(
        @JvmField val updatedSets: Int,
        @JvmField val insertedSets: Int,
        @JvmField val deletedSets: Int,
        @JvmField val prCountInSession: Int,
        recalculatedPrs: List<ExercisePrSummary>
    ) {
        @JvmField
        val recalculatedPrs: List<ExercisePrSummary> = Collections.unmodifiableList(recalculatedPrs)
    }

    /**
     * Parses duration text in `hh:mm:ss`, `mm:ss`, or plain integer minutes (e.g. "55").
     */
    @JvmStatic
    fun parseDurationToSeconds(raw: String?, fallbackSeconds: Long): Long {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return clampDuration(fallbackSeconds)
        return try {
            if (clean.contains(":")) {
                val parts = clean.split(":")
                when (parts.size) {
                    3 -> {
                        val h = parts[0].trim().toLong()
                        val m = parts[1].trim().toLong()
                        val s = parts[2].trim().toLong()
                        if (h < 0 || m < 0 || s < 0) clampDuration(fallbackSeconds)
                        else clampDuration(h * 3600L + m * 60L + s)
                    }
                    2 -> {
                        val m = parts[0].trim().toLong()
                        val s = parts[1].trim().toLong()
                        if (m < 0 || s < 0) clampDuration(fallbackSeconds)
                        else clampDuration(m * 60L + s)
                    }
                    else -> clampDuration(fallbackSeconds)
                }
            } else {
                val minutes = clean.replace(',', '.').toDouble().roundToLong()
                if (minutes < 0) clampDuration(fallbackSeconds) else clampDuration(minutes * 60L)
            }
        } catch (_: NumberFormatException) {
            clampDuration(fallbackSeconds)
        }
    }

    @JvmStatic
    fun formatDurationHms(durationSeconds: Long): String {
        val clamped = clampDuration(durationSeconds)
        val h = clamped / 3600L
        val m = (clamped % 3600L) / 60L
        val s = clamped % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    @JvmStatic
    fun computeDurationSecondsFromEnd(startEpochMillis: Long, endEpochMillis: Long): Long =
        if (endEpochMillis <= startEpochMillis) 0L
        else clampDuration((endEpochMillis - startEpochMillis) / 1000L)

    @JvmStatic
    fun computeStartTimestampFromEnd(endEpochMillis: Long, durationSeconds: Long): Long =
        endEpochMillis - (clampDuration(durationSeconds) * 1000L)

    @JvmStatic
    fun computeEndTimestampFromStart(startEpochMillis: Long, durationSeconds: Long): Long =
        startEpochMillis + (clampDuration(durationSeconds) * 1000L)

    @JvmStatic
    fun clampDuration(seconds: Long): Long = max(0L, min(MAX_DURATION_SECONDS, seconds))

    @JvmStatic
    fun groupSetsIntoExerciseBlocks(sessionSets: List<SetLogEntity>?): List<EditedExerciseBlock> {
        if (sessionSets.isNullOrEmpty()) return ArrayList()
        val byNormName = LinkedHashMap<String, EditedExerciseBlock>()
        for (entity in sessionSets) {
            if (entity == null || entity.isDeleted) continue
            val cleanName = entity.exerciseName?.trim().orEmpty()
            if (cleanName.isEmpty()) continue
            val key = cleanName.lowercase(Locale.US)
            val block = byNormName.getOrPut(key) { EditedExerciseBlock(cleanName, ArrayList()) }
            block.sets.add(
                EditedSetItem(
                    entity.id,
                    entity.weightKg,
                    entity.reps,
                    entity.setType,
                    entity.isCompleted,
                    entity.notes
                )
            )
        }
        return ArrayList(byNormName.values)
    }

    @JvmStatic
    fun planDiff(
        existingSets: List<SetLogEntity>?,
        payload: EditedSessionPayload
    ): SessionDiffPlan {
        val existingById = HashMap<Long, SetLogEntity>()
        val affected = LinkedHashSet<String>()
        existingSets?.forEach { e ->
            if (e != null && !e.isDeleted) {
                existingById[e.id] = e
                val name = e.exerciseName?.trim().orEmpty()
                if (name.isNotEmpty()) affected.add(name)
            }
        }

        val updates = ArrayList<PlannedSetUpdate>()
        val inserts = ArrayList<PlannedSetInsert>()
        val retainedIds = HashSet<Long>()

        for (block in payload.exercises) {
            val cleanName = block.exerciseName.trim()
            if (cleanName.isEmpty()) continue
            affected.add(cleanName)

            var setNumber = 1
            for (item in block.sets) {
                val cleanType = SetType.fromValue(item.setType).name
                val cleanNotes = item.notes.trim()
                if (item.existingSetId > 0L && existingById.containsKey(item.existingSetId)) {
                    retainedIds.add(item.existingSetId)
                    updates.add(
                        PlannedSetUpdate(
                            item.existingSetId, cleanName, setNumber,
                            max(0.0, item.weightKg), max(0, item.reps),
                            cleanType, item.isCompleted, cleanNotes
                        )
                    )
                } else {
                    inserts.add(
                        PlannedSetInsert(
                            cleanName, setNumber,
                            max(0.0, item.weightKg), max(0, item.reps),
                            cleanType, item.isCompleted, cleanNotes
                        )
                    )
                }
                setNumber++
            }
        }

        val deletes = existingById.keys.filter { !retainedIds.contains(it) }
        return SessionDiffPlan(updates, inserts, deletes, affected)
    }

    @JvmStatic
    fun recomputeExercisePrSummary(
        exerciseName: String,
        targetSessionId: Long,
        allExerciseSets: List<SetLogEntity>?
    ): ExercisePrSummary {
        var bestWeight = 0.0
        var best1Rm = 0.0
        var bestVolume = 0.0

        val otherSessionSets = ArrayList<SetLogEntity>()
        val targetSessionSets = ArrayList<SetLogEntity>()

        allExerciseSets?.forEach { s ->
            if (s == null || s.isDeleted || !s.isCompleted) return@forEach
            if (SetType.fromValue(s.setType) == SetType.WARMUP) return@forEach
            if (s.weightKg <= 0.0 || s.reps <= 0) return@forEach

            val est1Rm = UnitConverter.calculateEpley1RMKg(s.weightKg, s.reps)
            val vol = UnitConverter.calculateVolumeKg(s.weightKg, s.reps)
            if (s.weightKg > bestWeight) bestWeight = s.weightKg
            if (est1Rm > best1Rm) best1Rm = est1Rm
            if (vol > bestVolume) bestVolume = vol

            if (s.sessionId == targetSessionId) {
                targetSessionSets.add(s)
            } else {
                otherSessionSets.add(s)
            }
        }

        val sessionHoldsPr = targetSessionSets.isNotEmpty() && otherSessionSets.isNotEmpty() &&
            targetSessionSets.any { candidate ->
                PrCalculator.detectPersonalRecords(candidate, otherSessionSets).hasAny()
            }

        return ExercisePrSummary(exerciseName, bestWeight, best1Rm, bestVolume, sessionHoldsPr)
    }
}
