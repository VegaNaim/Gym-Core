package com.gymcore.app.ui.workout

import android.content.Context
import android.os.SystemClock
import com.gymcore.app.data.local.SetType
import com.gymcore.app.ui.WorkoutTimerController
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Collections
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Persistent local draft store for an active workout session.
 *
 * Guarantees:
 * - Preserves active session metadata, chronometer pause/resume state, ordered exercises,
 *   per-exercise rest durations (seconds), and ALL unmarked typed set values (weight, reps,
 *   set type, notes) across minimize, Android background process kill, and full device reboot.
 * - Uses `SystemClock.elapsedRealtime()` for Doze-immune precision within the same boot,
 *   and automatically re-anchors from persisted wall-clock timestamps if a reboot resets
 *   `elapsedRealtime`.
 * - Pure serialization, live-edit reconciliation, and timer math are 100% JVM unit-testable.
 */
object ActiveWorkoutDraftStore {

    private const val PREFS_NAME = "active_workout_draft_store"
    private const val KEY_DRAFT_JSON = "active_draft_v1"
    private const val MAX_SESSION_SPAN_MS = 24L * 3600L * 1000L

    class SetRowDraft(
        @JvmField val setLogId: Long,
        @JvmField val completed: Boolean,
        weightText: String?,
        repsText: String?,
        setType: String?,
        notes: String?
    ) {
        @JvmField
        val weightText: String = weightText ?: ""

        @JvmField
        val repsText: String = repsText ?: ""

        @JvmField
        val setType: String = SetType.fromValue(setType).name

        @JvmField
        val notes: String = notes ?: ""

        fun hasTypedValues(): Boolean {
            val w = weightText.trim()
            val r = repsText.trim()
            return (w.isNotEmpty() && w != "0" && w != "0.0") ||
                (r.isNotEmpty() && r != "0") ||
                notes.trim().isNotEmpty()
        }
    }

    class ExerciseDraft(
        blockId: String?,
        name: String,
        restSeconds: Int,
        rows: List<SetRowDraft>?
    ) {
        @JvmField
        val blockId: String =
            if (blockId.isNullOrBlank()) UUID.randomUUID().toString() else blockId.trim()

        @JvmField
        val name: String = name.trim()

        @JvmField
        val restSeconds: Int = max(5, min(600, restSeconds))

        @JvmField
        val rows: List<SetRowDraft> =
            Collections.unmodifiableList(ArrayList(rows ?: emptyList()))

        fun countCompletedSets(): Int = rows.count { it.completed }
    }

    class ActiveWorkoutDraft(
        @JvmField val sessionId: Long,
        @JvmField val routineId: Long,
        sessionName: String?,
        category: String?,
        @JvmField val sessionStartTimestamp: Long,
        @JvmField val timerStartWallClockMs: Long,
        @JvmField val timerStartElapsedRealtimeMs: Long,
        @JvmField val lastSavedElapsedRealtimeMs: Long,
        accumulatedPausedMs: Long,
        @JvmField val paused: Boolean,
        pausedAtElapsedRealtimeMs: Long,
        pausedAtWallClockMs: Long,
        @JvmField val modifiedRoutine: Boolean,
        weightUnit: String?,
        exercises: List<ExerciseDraft>?
    ) {
        @JvmField
        val sessionName: String = sessionName?.trim().orEmpty()

        @JvmField
        val category: String = category?.trim().orEmpty()

        @JvmField
        val accumulatedPausedMs: Long = max(0L, accumulatedPausedMs)

        @JvmField
        val pausedAtElapsedRealtimeMs: Long = if (paused) pausedAtElapsedRealtimeMs else -1L

        @JvmField
        val pausedAtWallClockMs: Long = if (paused) pausedAtWallClockMs else -1L

        @JvmField
        val weightUnit: String = if (weightUnit.isNullOrBlank()) "KG" else weightUnit.trim()

        @JvmField
        val exercises: List<ExerciseDraft> =
            Collections.unmodifiableList(ArrayList(exercises ?: emptyList()))

        fun getExerciseNames(): List<String> =
            exercises.mapNotNull { it.name.takeIf { name -> name.isNotEmpty() } }
    }

    class LiveEditItem(
        @JvmField val blockId: String?,
        name: String,
        restSeconds: Int
    ) {
        @JvmField
        val name: String = name.trim()

        @JvmField
        val restSeconds: Int = max(5, min(600, restSeconds))
    }

    class RenamedExercise(
        @JvmField val oldName: String,
        @JvmField val newName: String
    )

    class LiveEditResult(
        @JvmField val updatedDraft: ActiveWorkoutDraft,
        @JvmField val structureChanged: Boolean,
        renamedExercises: List<RenamedExercise>,
        deletedCompletedSetIds: List<Long>
    ) {
        @JvmField
        val renamedExercises: List<RenamedExercise> = Collections.unmodifiableList(renamedExercises)

        @JvmField
        val deletedCompletedSetIds: List<Long> = Collections.unmodifiableList(deletedCompletedSetIds)
    }

    // ==================== ANDROID PREFERENCES PERSISTENCE ====================

    @JvmStatic
    fun hasActiveDraft(context: Context): Boolean = load(context) != null

    @JvmStatic
    fun load(context: Context): ActiveWorkoutDraft? {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DRAFT_JSON, null)
        if (raw.isNullOrBlank()) return null
        return try {
            val parsed = fromJson(raw)
            if (parsed == null || parsed.sessionId <= 0L) null else parsed
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun save(context: Context, draft: ActiveWorkoutDraft) {
        if (draft.sessionId <= 0L) return
        try {
            val json = toJson(draft)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DRAFT_JSON, json)
                .apply()
        } catch (_: JSONException) {
        }
    }

    @JvmStatic
    fun saveImmediate(context: Context, draft: ActiveWorkoutDraft) {
        if (draft.sessionId <= 0L) return
        try {
            val json = toJson(draft)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DRAFT_JSON, json)
                .commit()
        } catch (_: JSONException) {
        }
    }

    @JvmStatic
    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DRAFT_JSON)
            .commit()
    }

    @JvmStatic
    fun togglePause(context: Context): ActiveWorkoutDraft? {
        val current = load(context) ?: return null
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val updated = if (current.paused) {
            withResumed(current, nowElapsed, nowWall)
        } else {
            withPaused(current, nowElapsed, nowWall)
        }
        saveImmediate(context, updated)
        return updated
    }

    // ==================== PURE TIMER & REBOOT SURVIVAL MATH ====================

    @JvmStatic
    fun didDeviceReboot(draft: ActiveWorkoutDraft, nowElapsedMs: Long): Boolean {
        if (draft.lastSavedElapsedRealtimeMs > 0L && nowElapsedMs < draft.lastSavedElapsedRealtimeMs) {
            return true
        }
        return draft.timerStartElapsedRealtimeMs > 0L && nowElapsedMs < draft.timerStartElapsedRealtimeMs
    }

    @JvmStatic
    fun reanchorIfRebooted(
        draft: ActiveWorkoutDraft,
        nowElapsedMs: Long,
        nowWallMs: Long
    ): ActiveWorkoutDraft {
        if (!didDeviceReboot(draft, nowElapsedMs)) return draft
        val referenceWall = if (draft.paused && draft.pausedAtWallClockMs > 0L) {
            draft.pausedAtWallClockMs
        } else {
            nowWallMs
        }
        var activeMs = max(0L, referenceWall - draft.timerStartWallClockMs - draft.accumulatedPausedMs)
        activeMs = min(activeMs, MAX_SESSION_SPAN_MS)

        val reanchoredStartElapsed = nowElapsedMs - activeMs
        val reanchoredStartWall = nowWallMs - activeMs
        return ActiveWorkoutDraft(
            draft.sessionId,
            draft.routineId,
            draft.sessionName,
            draft.category,
            draft.sessionStartTimestamp,
            reanchoredStartWall,
            reanchoredStartElapsed,
            nowElapsedMs,
            0L,
            draft.paused,
            if (draft.paused) nowElapsedMs else -1L,
            if (draft.paused) nowWallMs else -1L,
            draft.modifiedRoutine,
            draft.weightUnit,
            draft.exercises
        )
    }

    @JvmStatic
    fun computeElapsedSeconds(
        draft: ActiveWorkoutDraft,
        nowElapsedMs: Long,
        nowWallMs: Long
    ): Long {
        val effective = reanchorIfRebooted(draft, nowElapsedMs, nowWallMs)
        return WorkoutTimerController.computeActiveElapsedSeconds(
            effective.timerStartElapsedRealtimeMs,
            nowElapsedMs,
            effective.accumulatedPausedMs,
            effective.paused,
            effective.pausedAtElapsedRealtimeMs
        )
    }

    @JvmStatic
    fun withPaused(
        draft: ActiveWorkoutDraft,
        nowElapsedMs: Long,
        nowWallMs: Long
    ): ActiveWorkoutDraft {
        val effective = reanchorIfRebooted(draft, nowElapsedMs, nowWallMs)
        if (effective.paused) return effective
        return ActiveWorkoutDraft(
            effective.sessionId,
            effective.routineId,
            effective.sessionName,
            effective.category,
            effective.sessionStartTimestamp,
            effective.timerStartWallClockMs,
            effective.timerStartElapsedRealtimeMs,
            nowElapsedMs,
            effective.accumulatedPausedMs,
            true,
            nowElapsedMs,
            nowWallMs,
            effective.modifiedRoutine,
            effective.weightUnit,
            effective.exercises
        )
    }

    @JvmStatic
    fun withResumed(
        draft: ActiveWorkoutDraft,
        nowElapsedMs: Long,
        nowWallMs: Long
    ): ActiveWorkoutDraft {
        val effective = reanchorIfRebooted(draft, nowElapsedMs, nowWallMs)
        if (!effective.paused) return effective
        val pauseDeltaMs = if (effective.pausedAtElapsedRealtimeMs >= 0L) {
            max(0L, nowElapsedMs - effective.pausedAtElapsedRealtimeMs)
        } else {
            0L
        }
        return ActiveWorkoutDraft(
            effective.sessionId,
            effective.routineId,
            effective.sessionName,
            effective.category,
            effective.sessionStartTimestamp,
            effective.timerStartWallClockMs,
            effective.timerStartElapsedRealtimeMs,
            nowElapsedMs,
            effective.accumulatedPausedMs + pauseDeltaMs,
            false,
            -1L,
            -1L,
            effective.modifiedRoutine,
            effective.weightUnit,
            effective.exercises
        )
    }

    // ==================== PURE LIVE ROUTINE RECONCILIATION ====================

    @JvmStatic
    fun applyLiveRoutineEdits(
        draft: ActiveWorkoutDraft,
        updatedSessionName: String,
        editedItems: List<LiveEditItem>
    ): LiveEditResult {
        val existingById = draft.exercises.associateBy { it.blockId }
        val nextExercises = ArrayList<ExerciseDraft>(editedItems.size)
        val renamed = ArrayList<RenamedExercise>()
        val keptIds = HashSet<String>()

        for (item in editedItems) {
            if (item.name.isEmpty()) continue
            val existing = item.blockId?.let { existingById[it] }
            if (existing != null) {
                keptIds.add(existing.blockId)
                if (existing.name != item.name) {
                    renamed.add(RenamedExercise(existing.name, item.name))
                }
                nextExercises.add(
                    ExerciseDraft(
                        existing.blockId,
                        item.name,
                        if (item.restSeconds > 0) item.restSeconds else existing.restSeconds,
                        existing.rows
                    )
                )
            } else {
                nextExercises.add(
                    ExerciseDraft(
                        UUID.randomUUID().toString(),
                        item.name,
                        if (item.restSeconds > 0) item.restSeconds else 90,
                        emptyList()
                    )
                )
            }
        }

        val deletedSetIds = ArrayList<Long>()
        for (old in draft.exercises) {
            if (!keptIds.contains(old.blockId)) {
                for (row in old.rows) {
                    if (row.completed && row.setLogId > 0L) {
                        deletedSetIds.add(row.setLogId)
                    }
                }
            }
        }

        val cleanSessionName = updatedSessionName.trim().ifEmpty { draft.sessionName }
        var structureChanged = cleanSessionName != draft.sessionName ||
            nextExercises.size != draft.exercises.size
        if (!structureChanged) {
            for (i in nextExercises.indices) {
                val a = draft.exercises[i]
                val b = nextExercises[i]
                if (a.blockId != b.blockId || a.name != b.name) {
                    structureChanged = true
                    break
                }
            }
        }

        val updated = ActiveWorkoutDraft(
            draft.sessionId,
            draft.routineId,
            cleanSessionName,
            draft.category,
            draft.sessionStartTimestamp,
            draft.timerStartWallClockMs,
            draft.timerStartElapsedRealtimeMs,
            draft.lastSavedElapsedRealtimeMs,
            draft.accumulatedPausedMs,
            draft.paused,
            draft.pausedAtElapsedRealtimeMs,
            draft.pausedAtWallClockMs,
            draft.modifiedRoutine || structureChanged,
            draft.weightUnit,
            nextExercises
        )
        return LiveEditResult(updated, structureChanged, renamed, deletedSetIds)
    }

    // ==================== JSON SERIALIZATION ====================

    @JvmStatic
    @Throws(JSONException::class)
    fun toJson(draft: ActiveWorkoutDraft): String {
        val root = JSONObject().apply {
            put("sessionId", draft.sessionId)
            put("routineId", draft.routineId)
            put("sessionName", draft.sessionName)
            put("category", draft.category)
            put("sessionStartTimestamp", draft.sessionStartTimestamp)
            put("timerStartWallClockMs", draft.timerStartWallClockMs)
            put("timerStartElapsedRealtimeMs", draft.timerStartElapsedRealtimeMs)
            put("lastSavedElapsedRealtimeMs", draft.lastSavedElapsedRealtimeMs)
            put("accumulatedPausedMs", draft.accumulatedPausedMs)
            put("paused", draft.paused)
            put("pausedAtElapsedRealtimeMs", draft.pausedAtElapsedRealtimeMs)
            put("pausedAtWallClockMs", draft.pausedAtWallClockMs)
            put("modifiedRoutine", draft.modifiedRoutine)
            put("weightUnit", draft.weightUnit)
        }

        val exArray = JSONArray()
        for (ex in draft.exercises) {
            val exObj = JSONObject().apply {
                put("blockId", ex.blockId)
                put("name", ex.name)
                put("restSeconds", ex.restSeconds)
            }
            val rowsArr = JSONArray()
            for (row in ex.rows) {
                rowsArr.put(
                    JSONObject().apply {
                        put("setLogId", row.setLogId)
                        put("completed", row.completed)
                        put("weightText", row.weightText)
                        put("repsText", row.repsText)
                        put("setType", row.setType)
                        put("notes", row.notes)
                    }
                )
            }
            exObj.put("rows", rowsArr)
            exArray.put(exObj)
        }
        root.put("exercises", exArray)
        return root.toString()
    }

    @JvmStatic
    @Throws(JSONException::class)
    fun fromJson(raw: String?): ActiveWorkoutDraft? {
        if (raw.isNullOrBlank()) return null
        val root = JSONObject(raw)
        val sessionId = root.optLong("sessionId", -1L)
        if (sessionId <= 0L) return null

        val exercises = ArrayList<ExerciseDraft>()
        val exArray = root.optJSONArray("exercises")
        if (exArray != null) {
            for (i in 0 until exArray.length()) {
                val exObj = exArray.optJSONObject(i) ?: continue
                val name = exObj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val blockId = exObj.optString("blockId", "")
                val restSec = exObj.optInt("restSeconds", 90)
                val rows = ArrayList<SetRowDraft>()
                val rowsArr = exObj.optJSONArray("rows")
                if (rowsArr != null) {
                    for (j in 0 until rowsArr.length()) {
                        val rObj = rowsArr.optJSONObject(j) ?: continue
                        rows.add(
                            SetRowDraft(
                                rObj.optLong("setLogId", -1L),
                                rObj.optBoolean("completed", false),
                                rObj.optString("weightText", ""),
                                rObj.optString("repsText", ""),
                                rObj.optString("setType", SetType.NORMAL.name),
                                rObj.optString("notes", "")
                            )
                        )
                    }
                }
                exercises.add(ExerciseDraft(blockId, name, restSec, rows))
            }
        }

        return ActiveWorkoutDraft(
            sessionId,
            root.optLong("routineId", -1L),
            root.optString("sessionName", ""),
            root.optString("category", ""),
            root.optLong("sessionStartTimestamp", System.currentTimeMillis()),
            root.optLong("timerStartWallClockMs", System.currentTimeMillis()),
            root.optLong("timerStartElapsedRealtimeMs", 0L),
            root.optLong("lastSavedElapsedRealtimeMs", 0L),
            root.optLong("accumulatedPausedMs", 0L),
            root.optBoolean("paused", false),
            root.optLong("pausedAtElapsedRealtimeMs", -1L),
            root.optLong("pausedAtWallClockMs", -1L),
            root.optBoolean("modifiedRoutine", false),
            root.optString("weightUnit", "KG"),
            exercises
        )
    }
}
