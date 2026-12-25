package com.gymcore.app.ui.workout;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.SetType;
import com.gymcore.app.ui.WorkoutTimerController;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent local draft store for an active workout session.
 *
 * Guarantees:
 * - Preserves active session metadata, chronometer pause/resume state, ordered exercises,
 *   per-exercise rest durations (seconds), and ALL unmarked typed set values (weight, reps,
 *   set type, notes) across minimize, Android background process kill, and full device reboot.
 * - Uses {@code SystemClock.elapsedRealtime()} for Doze-immune precision within the same boot,
 *   and automatically re-anchors from persisted wall-clock timestamps if a reboot resets
 *   {@code elapsedRealtime}.
 * - Pure serialization, live-edit reconciliation, and timer math are 100% JVM unit-testable.
 */
public final class ActiveWorkoutDraftStore {

    private static final String PREFS_NAME = "active_workout_draft_store";
    private static final String KEY_DRAFT_JSON = "active_draft_v1";
    private static final long MAX_SESSION_SPAN_MS = 24L * 3600L * 1000L;

    private ActiveWorkoutDraftStore() {
    }

    public static final class SetRowDraft {
        public final long setLogId;
        public final boolean completed;
        @NonNull
        public final String weightText;
        @NonNull
        public final String repsText;
        @NonNull
        public final String setType;
        @NonNull
        public final String notes;

        public SetRowDraft(long setLogId, boolean completed,
                           @Nullable String weightText, @Nullable String repsText,
                           @Nullable String setType, @Nullable String notes) {
            this.setLogId = setLogId;
            this.completed = completed;
            this.weightText = weightText == null ? "" : weightText;
            this.repsText = repsText == null ? "" : repsText;
            this.setType = SetType.fromValue(setType).name();
            this.notes = notes == null ? "" : notes;
        }

        public boolean hasTypedValues() {
            String w = weightText.trim();
            String r = repsText.trim();
            return (!w.isEmpty() && !"0".equals(w) && !"0.0".equals(w))
                    || (!r.isEmpty() && !"0".equals(r))
                    || !notes.trim().isEmpty();
        }
    }

    public static final class ExerciseDraft {
        @NonNull
        public final String blockId;
        @NonNull
        public final String name;
        public final int restSeconds;
        @NonNull
        public final List<SetRowDraft> rows;

        public ExerciseDraft(@Nullable String blockId, @NonNull String name,
                             int restSeconds, @Nullable List<SetRowDraft> rows) {
            this.blockId = (blockId == null || blockId.trim().isEmpty())
                    ? UUID.randomUUID().toString() : blockId.trim();
            this.name = name.trim();
            this.restSeconds = Math.max(5, Math.min(600, restSeconds));
            this.rows = Collections.unmodifiableList(new ArrayList<>(
                    rows == null ? Collections.emptyList() : rows));
        }

        public int countCompletedSets() {
            int count = 0;
            for (SetRowDraft row : rows) {
                if (row.completed) {
                    count++;
                }
            }
            return count;
        }
    }

    public static final class ActiveWorkoutDraft {
        public final long sessionId;
        public final long routineId;
        @NonNull
        public final String sessionName;
        @NonNull
        public final String category;
        public final long sessionStartTimestamp;
        public final long timerStartWallClockMs;
        public final long timerStartElapsedRealtimeMs;
        public final long lastSavedElapsedRealtimeMs;
        public final long accumulatedPausedMs;
        public final boolean paused;
        public final long pausedAtElapsedRealtimeMs;
        public final long pausedAtWallClockMs;
        public final boolean modifiedRoutine;
        @NonNull
        public final String weightUnit;
        @NonNull
        public final List<ExerciseDraft> exercises;

        public ActiveWorkoutDraft(
                long sessionId,
                long routineId,
                @NonNull String sessionName,
                @Nullable String category,
                long sessionStartTimestamp,
                long timerStartWallClockMs,
                long timerStartElapsedRealtimeMs,
                long lastSavedElapsedRealtimeMs,
                long accumulatedPausedMs,
                boolean paused,
                long pausedAtElapsedRealtimeMs,
                long pausedAtWallClockMs,
                boolean modifiedRoutine,
                @Nullable String weightUnit,
                @Nullable List<ExerciseDraft> exercises
        ) {
            this.sessionId = sessionId;
            this.routineId = routineId;
            this.sessionName = sessionName == null ? "" : sessionName.trim();
            this.category = category == null ? "" : category.trim();
            this.sessionStartTimestamp = sessionStartTimestamp;
            this.timerStartWallClockMs = timerStartWallClockMs;
            this.timerStartElapsedRealtimeMs = timerStartElapsedRealtimeMs;
            this.lastSavedElapsedRealtimeMs = lastSavedElapsedRealtimeMs;
            this.accumulatedPausedMs = Math.max(0L, accumulatedPausedMs);
            this.paused = paused;
            this.pausedAtElapsedRealtimeMs = paused ? pausedAtElapsedRealtimeMs : -1L;
            this.pausedAtWallClockMs = paused ? pausedAtWallClockMs : -1L;
            this.modifiedRoutine = modifiedRoutine;
            this.weightUnit = (weightUnit == null || weightUnit.trim().isEmpty()) ? "KG" : weightUnit.trim();
            this.exercises = Collections.unmodifiableList(new ArrayList<>(
                    exercises == null ? Collections.emptyList() : exercises));
        }

        @NonNull
        public List<String> getExerciseNames() {
            List<String> names = new ArrayList<>(exercises.size());
            for (ExerciseDraft ex : exercises) {
                if (!ex.name.isEmpty()) {
                    names.add(ex.name);
                }
            }
            return names;
        }
    }

    public static final class LiveEditItem {
        @Nullable
        public final String blockId;
        @NonNull
        public final String name;
        public final int restSeconds;

        public LiveEditItem(@Nullable String blockId, @NonNull String name, int restSeconds) {
            this.blockId = blockId;
            this.name = name.trim();
            this.restSeconds = Math.max(5, Math.min(600, restSeconds));
        }
    }

    public static final class RenamedExercise {
        @NonNull
        public final String oldName;
        @NonNull
        public final String newName;

        public RenamedExercise(@NonNull String oldName, @NonNull String newName) {
            this.oldName = oldName;
            this.newName = newName;
        }
    }

    public static final class LiveEditResult {
        @NonNull
        public final ActiveWorkoutDraft updatedDraft;
        public final boolean structureChanged;
        @NonNull
        public final List<RenamedExercise> renamedExercises;
        @NonNull
        public final List<Long> deletedCompletedSetIds;

        public LiveEditResult(@NonNull ActiveWorkoutDraft updatedDraft,
                              boolean structureChanged,
                              @NonNull List<RenamedExercise> renamedExercises,
                              @NonNull List<Long> deletedCompletedSetIds) {
            this.updatedDraft = updatedDraft;
            this.structureChanged = structureChanged;
            this.renamedExercises = Collections.unmodifiableList(renamedExercises);
            this.deletedCompletedSetIds = Collections.unmodifiableList(deletedCompletedSetIds);
        }
    }

    // ==================== ANDROID PREFERENCES PERSISTENCE ====================

    public static boolean hasActiveDraft(@NonNull Context context) {
        return load(context) != null;
    }

    @Nullable
    public static ActiveWorkoutDraft load(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_DRAFT_JSON, null);
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            ActiveWorkoutDraft parsed = fromJson(raw);
            if (parsed == null || parsed.sessionId <= 0L) {
                return null;
            }
            return parsed;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static void save(@NonNull Context context, @NonNull ActiveWorkoutDraft draft) {
        if (draft.sessionId <= 0L) {
            return;
        }
        try {
            String json = toJson(draft);
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_DRAFT_JSON, json)
                    .apply();
        } catch (JSONException ignored) {
        }
    }

    public static void saveImmediate(@NonNull Context context, @NonNull ActiveWorkoutDraft draft) {
        if (draft.sessionId <= 0L) {
            return;
        }
        try {
            String json = toJson(draft);
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_DRAFT_JSON, json)
                    .commit();
        } catch (JSONException ignored) {
        }
    }

    public static void clear(@NonNull Context context) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_DRAFT_JSON)
                .commit();
    }

    @Nullable
    public static ActiveWorkoutDraft togglePause(@NonNull Context context) {
        ActiveWorkoutDraft current = load(context);
        if (current == null) {
            return null;
        }
        long nowElapsed = SystemClock.elapsedRealtime();
        long nowWall = System.currentTimeMillis();
        ActiveWorkoutDraft updated = current.paused
                ? withResumed(current, nowElapsed, nowWall)
                : withPaused(current, nowElapsed, nowWall);
        saveImmediate(context, updated);
        return updated;
    }

    // ==================== PURE TIMER & REBOOT SURVIVAL MATH ====================

    public static boolean didDeviceReboot(@NonNull ActiveWorkoutDraft draft, long nowElapsedMs) {
        if (draft.lastSavedElapsedRealtimeMs > 0L && nowElapsedMs < draft.lastSavedElapsedRealtimeMs) {
            return true;
        }
        return draft.timerStartElapsedRealtimeMs > 0L && nowElapsedMs < draft.timerStartElapsedRealtimeMs;
    }

    /**
     * Re-anchors elapsedRealtime timestamps if a device reboot reset {@code SystemClock.elapsedRealtime()}
     * back to zero, preserving exact active elapsed duration and pause state via wall-clock anchors.
     */
    @NonNull
    public static ActiveWorkoutDraft reanchorIfRebooted(@NonNull ActiveWorkoutDraft draft,
                                                        long nowElapsedMs,
                                                        long nowWallMs) {
        if (!didDeviceReboot(draft, nowElapsedMs)) {
            return draft;
        }
        long referenceWall = (draft.paused && draft.pausedAtWallClockMs > 0L)
                ? draft.pausedAtWallClockMs
                : nowWallMs;
        long activeMs = Math.max(0L,
                referenceWall - draft.timerStartWallClockMs - draft.accumulatedPausedMs);
        activeMs = Math.min(activeMs, MAX_SESSION_SPAN_MS);

        long reanchoredStartElapsed = nowElapsedMs - activeMs;
        long reanchoredStartWall = nowWallMs - activeMs;
        return new ActiveWorkoutDraft(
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
                draft.paused ? nowElapsedMs : -1L,
                draft.paused ? nowWallMs : -1L,
                draft.modifiedRoutine,
                draft.weightUnit,
                draft.exercises
        );
    }

    public static long computeElapsedSeconds(@NonNull ActiveWorkoutDraft draft,
                                             long nowElapsedMs,
                                             long nowWallMs) {
        ActiveWorkoutDraft effective = reanchorIfRebooted(draft, nowElapsedMs, nowWallMs);
        return WorkoutTimerController.computeActiveElapsedSeconds(
                effective.timerStartElapsedRealtimeMs,
                nowElapsedMs,
                effective.accumulatedPausedMs,
                effective.paused,
                effective.pausedAtElapsedRealtimeMs
        );
    }

    @NonNull
    public static ActiveWorkoutDraft withPaused(@NonNull ActiveWorkoutDraft draft,
                                                long nowElapsedMs,
                                                long nowWallMs) {
        ActiveWorkoutDraft effective = reanchorIfRebooted(draft, nowElapsedMs, nowWallMs);
        if (effective.paused) {
            return effective;
        }
        return new ActiveWorkoutDraft(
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
        );
    }

    @NonNull
    public static ActiveWorkoutDraft withResumed(@NonNull ActiveWorkoutDraft draft,
                                                 long nowElapsedMs,
                                                 long nowWallMs) {
        ActiveWorkoutDraft effective = reanchorIfRebooted(draft, nowElapsedMs, nowWallMs);
        if (!effective.paused) {
            return effective;
        }
        long pauseDeltaMs = effective.pausedAtElapsedRealtimeMs >= 0L
                ? Math.max(0L, nowElapsedMs - effective.pausedAtElapsedRealtimeMs)
                : 0L;
        return new ActiveWorkoutDraft(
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
        );
    }

    // ==================== PURE LIVE ROUTINE RECONCILIATION ====================

    /**
     * Applies live routine edits (rename session, rename exercises, reorder, add, remove) while
     * strictly preserving every {@link SetRowDraft} (completed OR typed unmarked values) by {@code blockId}.
     */
    @NonNull
    public static LiveEditResult applyLiveRoutineEdits(@NonNull ActiveWorkoutDraft draft,
                                                       @NonNull String updatedSessionName,
                                                       @NonNull List<LiveEditItem> editedItems) {
        Map<String, ExerciseDraft> existingById = new HashMap<>();
        for (ExerciseDraft ex : draft.exercises) {
            existingById.put(ex.blockId, ex);
        }

        List<ExerciseDraft> nextExercises = new ArrayList<>(editedItems.size());
        List<RenamedExercise> renamed = new ArrayList<>();
        Map<String, Boolean> keptIds = new HashMap<>();

        for (LiveEditItem item : editedItems) {
            if (item.name.isEmpty()) {
                continue;
            }
            ExerciseDraft existing = item.blockId != null ? existingById.get(item.blockId) : null;
            if (existing != null) {
                keptIds.put(existing.blockId, Boolean.TRUE);
                if (!existing.name.equals(item.name)) {
                    renamed.add(new RenamedExercise(existing.name, item.name));
                }
                nextExercises.add(new ExerciseDraft(
                        existing.blockId,
                        item.name,
                        item.restSeconds > 0 ? item.restSeconds : existing.restSeconds,
                        existing.rows
                ));
            } else {
                nextExercises.add(new ExerciseDraft(
                        UUID.randomUUID().toString(),
                        item.name,
                        item.restSeconds > 0 ? item.restSeconds : 90,
                        Collections.emptyList()
                ));
            }
        }

        List<Long> deletedSetIds = new ArrayList<>();
        for (ExerciseDraft old : draft.exercises) {
            if (!keptIds.containsKey(old.blockId)) {
                for (SetRowDraft row : old.rows) {
                    if (row.completed && row.setLogId > 0L) {
                        deletedSetIds.add(row.setLogId);
                    }
                }
            }
        }

        String cleanSessionName = updatedSessionName.trim().isEmpty()
                ? draft.sessionName : updatedSessionName.trim();
        boolean structureChanged = !cleanSessionName.equals(draft.sessionName)
                || nextExercises.size() != draft.exercises.size();
        if (!structureChanged) {
            for (int i = 0; i < nextExercises.size(); i++) {
                ExerciseDraft a = draft.exercises.get(i);
                ExerciseDraft b = nextExercises.get(i);
                if (!a.blockId.equals(b.blockId) || !a.name.equals(b.name)) {
                    structureChanged = true;
                    break;
                }
            }
        }

        ActiveWorkoutDraft updated = new ActiveWorkoutDraft(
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
        );
        return new LiveEditResult(updated, structureChanged, renamed, deletedSetIds);
    }

    // ==================== JSON SERIALIZATION ====================

    @NonNull
    public static String toJson(@NonNull ActiveWorkoutDraft draft) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("sessionId", draft.sessionId);
        root.put("routineId", draft.routineId);
        root.put("sessionName", draft.sessionName);
        root.put("category", draft.category);
        root.put("sessionStartTimestamp", draft.sessionStartTimestamp);
        root.put("timerStartWallClockMs", draft.timerStartWallClockMs);
        root.put("timerStartElapsedRealtimeMs", draft.timerStartElapsedRealtimeMs);
        root.put("lastSavedElapsedRealtimeMs", draft.lastSavedElapsedRealtimeMs);
        root.put("accumulatedPausedMs", draft.accumulatedPausedMs);
        root.put("paused", draft.paused);
        root.put("pausedAtElapsedRealtimeMs", draft.pausedAtElapsedRealtimeMs);
        root.put("pausedAtWallClockMs", draft.pausedAtWallClockMs);
        root.put("modifiedRoutine", draft.modifiedRoutine);
        root.put("weightUnit", draft.weightUnit);

        JSONArray exArray = new JSONArray();
        for (ExerciseDraft ex : draft.exercises) {
            JSONObject exObj = new JSONObject();
            exObj.put("blockId", ex.blockId);
            exObj.put("name", ex.name);
            exObj.put("restSeconds", ex.restSeconds);
            JSONArray rowsArr = new JSONArray();
            for (SetRowDraft row : ex.rows) {
                JSONObject rObj = new JSONObject();
                rObj.put("setLogId", row.setLogId);
                rObj.put("completed", row.completed);
                rObj.put("weightText", row.weightText);
                rObj.put("repsText", row.repsText);
                rObj.put("setType", row.setType);
                rObj.put("notes", row.notes);
                rowsArr.put(rObj);
            }
            exObj.put("rows", rowsArr);
            exArray.put(exObj);
        }
        root.put("exercises", exArray);
        return root.toString();
    }

    @Nullable
    public static ActiveWorkoutDraft fromJson(@Nullable String raw) throws JSONException {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        JSONObject root = new JSONObject(raw);
        long sessionId = root.optLong("sessionId", -1L);
        if (sessionId <= 0L) {
            return null;
        }
        List<ExerciseDraft> exercises = new ArrayList<>();
        JSONArray exArray = root.optJSONArray("exercises");
        if (exArray != null) {
            for (int i = 0; i < exArray.length(); i++) {
                JSONObject exObj = exArray.optJSONObject(i);
                if (exObj == null) continue;
                String name = exObj.optString("name", "").trim();
                if (name.isEmpty()) continue;
                String blockId = exObj.optString("blockId", "");
                int restSec = exObj.optInt("restSeconds", 90);
                List<SetRowDraft> rows = new ArrayList<>();
                JSONArray rowsArr = exObj.optJSONArray("rows");
                if (rowsArr != null) {
                    for (int j = 0; j < rowsArr.length(); j++) {
                        JSONObject rObj = rowsArr.optJSONObject(j);
                        if (rObj == null) continue;
                        rows.add(new SetRowDraft(
                                rObj.optLong("setLogId", -1L),
                                rObj.optBoolean("completed", false),
                                rObj.optString("weightText", ""),
                                rObj.optString("repsText", ""),
                                rObj.optString("setType", SetType.NORMAL.name()),
                                rObj.optString("notes", "")
                        ));
                    }
                }
                exercises.add(new ExerciseDraft(blockId, name, restSec, rows));
            }
        }

        return new ActiveWorkoutDraft(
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
        );
    }
}
