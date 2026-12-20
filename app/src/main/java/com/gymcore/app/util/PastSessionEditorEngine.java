package com.gymcore.app.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure JVM-testable engine backing the Full Past-Session Editor:
 * - Parses and formats session durations in hh:mm:ss, mm:ss, or plain minutes.
 * - Groups persisted {@link SetLogEntity} rows into editable exercise blocks.
 * - Computes exact atomic insert/update/soft-delete diffs preserving UUIDs and sync flags.
 * - Recalculates Personal Records (PRs) via {@link PrCalculator} for every affected exercise.
 */
public final class PastSessionEditorEngine {

    public static final long MAX_DURATION_SECONDS = 3L * 24L * 60L * 60L; // 72h safety cap

    private PastSessionEditorEngine() {
    }

    public static final class EditedSetItem {
        public long existingSetId; // >0 for existing SetLogEntity, <=0 for new set
        public double weightKg;
        public int reps;
        @NonNull
        public String setType;
        public boolean isCompleted;
        @NonNull
        public String notes;

        public EditedSetItem(long existingSetId,
                             double weightKg,
                             int reps,
                             @Nullable String setType,
                             boolean isCompleted,
                             @Nullable String notes) {
            this.existingSetId = existingSetId;
            this.weightKg = Math.max(0.0, weightKg);
            this.reps = Math.max(0, reps);
            this.setType = SetType.fromValue(setType).name();
            this.isCompleted = isCompleted;
            this.notes = notes == null ? "" : notes.trim();
        }
    }

    public static final class EditedExerciseBlock {
        @NonNull
        public String exerciseName;
        @NonNull
        public final List<EditedSetItem> sets;

        public EditedExerciseBlock(@NonNull String exerciseName, @Nullable List<EditedSetItem> sets) {
            this.exerciseName = exerciseName.trim();
            this.sets = sets == null ? new ArrayList<>() : new ArrayList<>(sets);
        }
    }

    public static final class EditedSessionPayload {
        public final long sessionId;
        @NonNull
        public final String sessionName;
        @NonNull
        public final String category;
        public final long startTimestamp;
        public final long durationSeconds;
        @NonNull
        public final List<EditedExerciseBlock> exercises;

        public EditedSessionPayload(long sessionId,
                                    @NonNull String sessionName,
                                    @NonNull String category,
                                    long startTimestamp,
                                    long durationSeconds,
                                    @NonNull List<EditedExerciseBlock> exercises) {
            this.sessionId = sessionId;
            this.sessionName = sessionName.trim();
            this.category = category == null ? "" : category.trim();
            this.startTimestamp = Math.max(0L, startTimestamp);
            this.durationSeconds = clampDuration(durationSeconds);
            this.exercises = Collections.unmodifiableList(new ArrayList<>(exercises));
        }
    }

    public static final class LoadedSession {
        @NonNull
        public final WorkoutSessionEntity session;
        @NonNull
        public final List<EditedExerciseBlock> exercises;

        public LoadedSession(@NonNull WorkoutSessionEntity session,
                             @NonNull List<EditedExerciseBlock> exercises) {
            this.session = session;
            this.exercises = exercises;
        }
    }

    public static final class PlannedSetUpdate {
        public final long setId;
        @NonNull
        public final String exerciseName;
        public final int setNumber;
        public final double weightKg;
        public final int reps;
        @NonNull
        public final String setType;
        public final boolean isCompleted;
        @NonNull
        public final String notes;

        public PlannedSetUpdate(long setId, @NonNull String exerciseName, int setNumber,
                                double weightKg, int reps, @NonNull String setType,
                                boolean isCompleted, @NonNull String notes) {
            this.setId = setId;
            this.exerciseName = exerciseName;
            this.setNumber = setNumber;
            this.weightKg = weightKg;
            this.reps = reps;
            this.setType = setType;
            this.isCompleted = isCompleted;
            this.notes = notes;
        }
    }

    public static final class PlannedSetInsert {
        @NonNull
        public final String exerciseName;
        public final int setNumber;
        public final double weightKg;
        public final int reps;
        @NonNull
        public final String setType;
        public final boolean isCompleted;
        @NonNull
        public final String notes;

        public PlannedSetInsert(@NonNull String exerciseName, int setNumber,
                                double weightKg, int reps, @NonNull String setType,
                                boolean isCompleted, @NonNull String notes) {
            this.exerciseName = exerciseName;
            this.setNumber = setNumber;
            this.weightKg = weightKg;
            this.reps = reps;
            this.setType = setType;
            this.isCompleted = isCompleted;
            this.notes = notes;
        }
    }

    public static final class SessionDiffPlan {
        @NonNull
        public final List<PlannedSetUpdate> updates;
        @NonNull
        public final List<PlannedSetInsert> inserts;
        @NonNull
        public final List<Long> softDeleteSetIds;
        @NonNull
        public final Set<String> affectedExercises;

        public SessionDiffPlan(@NonNull List<PlannedSetUpdate> updates,
                               @NonNull List<PlannedSetInsert> inserts,
                               @NonNull List<Long> softDeleteSetIds,
                               @NonNull Set<String> affectedExercises) {
            this.updates = Collections.unmodifiableList(updates);
            this.inserts = Collections.unmodifiableList(inserts);
            this.softDeleteSetIds = Collections.unmodifiableList(softDeleteSetIds);
            this.affectedExercises = Collections.unmodifiableSet(affectedExercises);
        }
    }

    public static final class ExercisePrSummary {
        @NonNull
        public final String exerciseName;
        public final double bestWeightKg;
        public final double bestEst1RmKg;
        public final double bestSetVolumeKg;
        public final boolean sessionHoldsPr;

        public ExercisePrSummary(@NonNull String exerciseName,
                                 double bestWeightKg,
                                 double bestEst1RmKg,
                                 double bestSetVolumeKg,
                                 boolean sessionHoldsPr) {
            this.exerciseName = exerciseName;
            this.bestWeightKg = bestWeightKg;
            this.bestEst1RmKg = bestEst1RmKg;
            this.bestSetVolumeKg = bestSetVolumeKg;
            this.sessionHoldsPr = sessionHoldsPr;
        }
    }

    public static final class SaveSummary {
        public final int updatedSets;
        public final int insertedSets;
        public final int deletedSets;
        public final int prCountInSession;
        @NonNull
        public final List<ExercisePrSummary> recalculatedPrs;

        public SaveSummary(int updatedSets, int insertedSets, int deletedSets,
                           int prCountInSession, @NonNull List<ExercisePrSummary> recalculatedPrs) {
            this.updatedSets = updatedSets;
            this.insertedSets = insertedSets;
            this.deletedSets = deletedSets;
            this.prCountInSession = prCountInSession;
            this.recalculatedPrs = Collections.unmodifiableList(recalculatedPrs);
        }
    }

    /**
     * Parses duration text in {@code hh:mm:ss}, {@code mm:ss}, or plain integer minutes (e.g. "55").
     */
    public static long parseDurationToSeconds(@Nullable String raw, long fallbackSeconds) {
        if (raw == null) {
            return clampDuration(fallbackSeconds);
        }
        String clean = raw.trim();
        if (clean.isEmpty()) {
            return clampDuration(fallbackSeconds);
        }
        try {
            if (clean.contains(":")) {
                String[] parts = clean.split(":");
                if (parts.length == 3) {
                    long h = Long.parseLong(parts[0].trim());
                    long m = Long.parseLong(parts[1].trim());
                    long s = Long.parseLong(parts[2].trim());
                    if (h < 0 || m < 0 || s < 0) return clampDuration(fallbackSeconds);
                    return clampDuration(h * 3600L + m * 60L + s);
                } else if (parts.length == 2) {
                    long m = Long.parseLong(parts[0].trim());
                    long s = Long.parseLong(parts[1].trim());
                    if (m < 0 || s < 0) return clampDuration(fallbackSeconds);
                    return clampDuration(m * 60L + s);
                }
                return clampDuration(fallbackSeconds);
            }
            // Plain numeric input represents minutes for quick correction of forgotten timers
            long minutes = Math.round(Double.parseDouble(clean.replace(',', '.')));
            if (minutes < 0) {
                return clampDuration(fallbackSeconds);
            }
            return clampDuration(minutes * 60L);
        } catch (NumberFormatException ignored) {
            return clampDuration(fallbackSeconds);
        }
    }

    @NonNull
    public static String formatDurationHms(long durationSeconds) {
        long clamped = clampDuration(durationSeconds);
        long h = clamped / 3600L;
        long m = (clamped % 3600L) / 60L;
        long s = clamped % 60L;
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s);
    }

    public static long computeDurationSecondsFromEnd(long startEpochMillis, long endEpochMillis) {
        if (endEpochMillis <= startEpochMillis) {
            return 0L;
        }
        return clampDuration((endEpochMillis - startEpochMillis) / 1000L);
    }

    public static long computeStartTimestampFromEnd(long endEpochMillis, long durationSeconds) {
        return endEpochMillis - (clampDuration(durationSeconds) * 1000L);
    }

    public static long computeEndTimestampFromStart(long startEpochMillis, long durationSeconds) {
        return startEpochMillis + (clampDuration(durationSeconds) * 1000L);
    }

    public static long clampDuration(long seconds) {
        return Math.max(0L, Math.min(MAX_DURATION_SECONDS, seconds));
    }

    @NonNull
    public static List<EditedExerciseBlock> groupSetsIntoExerciseBlocks(@Nullable List<SetLogEntity> sessionSets) {
        if (sessionSets == null || sessionSets.isEmpty()) {
            return new ArrayList<>();
        }
        LinkedHashMap<String, EditedExerciseBlock> byNormName = new LinkedHashMap<>();
        for (SetLogEntity entity : sessionSets) {
            if (entity == null || entity.isDeleted) continue;
            String cleanName = entity.exerciseName == null ? "" : entity.exerciseName.trim();
            if (cleanName.isEmpty()) continue;
            String key = cleanName.toLowerCase(Locale.US);
            EditedExerciseBlock block = byNormName.get(key);
            if (block == null) {
                block = new EditedExerciseBlock(cleanName, new ArrayList<>());
                byNormName.put(key, block);
            }
            block.sets.add(new EditedSetItem(
                    entity.id,
                    entity.weightKg,
                    entity.reps,
                    entity.setType,
                    entity.isCompleted,
                    entity.notes
            ));
        }
        return new ArrayList<>(byNormName.values());
    }

    @NonNull
    public static SessionDiffPlan planDiff(@Nullable List<SetLogEntity> existingSets,
                                           @NonNull EditedSessionPayload payload) {
        Map<Long, SetLogEntity> existingById = new HashMap<>();
        Set<String> affected = new LinkedHashSet<>();
        if (existingSets != null) {
            for (SetLogEntity e : existingSets) {
                if (e != null && !e.isDeleted) {
                    existingById.put(e.id, e);
                    if (e.exerciseName != null && !e.exerciseName.trim().isEmpty()) {
                        affected.add(e.exerciseName.trim());
                    }
                }
            }
        }

        List<PlannedSetUpdate> updates = new ArrayList<>();
        List<PlannedSetInsert> inserts = new ArrayList<>();
        Set<Long> retainedIds = new HashSet<>();

        for (EditedExerciseBlock block : payload.exercises) {
            if (block == null || block.exerciseName.trim().isEmpty()) {
                continue;
            }
            String cleanName = block.exerciseName.trim();
            affected.add(cleanName);

            int setNumber = 1;
            for (EditedSetItem item : block.sets) {
                if (item == null) continue;
                String cleanType = SetType.fromValue(item.setType).name();
                String cleanNotes = item.notes == null ? "" : item.notes.trim();
                if (item.existingSetId > 0L && existingById.containsKey(item.existingSetId)) {
                    retainedIds.add(item.existingSetId);
                    updates.add(new PlannedSetUpdate(
                            item.existingSetId, cleanName, setNumber,
                            Math.max(0.0, item.weightKg), Math.max(0, item.reps),
                            cleanType, item.isCompleted, cleanNotes));
                } else {
                    inserts.add(new PlannedSetInsert(
                            cleanName, setNumber,
                            Math.max(0.0, item.weightKg), Math.max(0, item.reps),
                            cleanType, item.isCompleted, cleanNotes));
                }
                setNumber++;
            }
        }

        List<Long> deletes = new ArrayList<>();
        for (Long existingId : existingById.keySet()) {
            if (!retainedIds.contains(existingId)) {
                deletes.add(existingId);
            }
        }

        return new SessionDiffPlan(updates, inserts, deletes, affected);
    }

    /**
     * Recomputes the best weight, estimated 1RM, and single-set volume PRs across all valid
     * completed non-warmup sets for {@code exerciseName}, and determines whether {@code targetSessionId}
     * currently holds any PR using {@link PrCalculator}.
     */
    @NonNull
    public static ExercisePrSummary recomputeExercisePrSummary(@NonNull String exerciseName,
                                                               long targetSessionId,
                                                               @Nullable List<SetLogEntity> allExerciseSets) {
        double bestWeight = 0.0;
        double best1Rm = 0.0;
        double bestVolume = 0.0;

        List<SetLogEntity> otherSessionSets = new ArrayList<>();
        List<SetLogEntity> targetSessionSets = new ArrayList<>();

        if (allExerciseSets != null) {
            for (SetLogEntity s : allExerciseSets) {
                if (s == null || s.isDeleted || !s.isCompleted) continue;
                if (SetType.fromValue(s.setType) == SetType.WARMUP) continue;
                if (s.weightKg <= 0.0 || s.reps <= 0) continue;

                double est1Rm = UnitConverter.calculateEpley1RMKg(s.weightKg, s.reps);
                double vol = UnitConverter.calculateVolumeKg(s.weightKg, s.reps);
                if (s.weightKg > bestWeight) bestWeight = s.weightKg;
                if (est1Rm > best1Rm) best1Rm = est1Rm;
                if (vol > bestVolume) bestVolume = vol;

                if (s.sessionId == targetSessionId) {
                    targetSessionSets.add(s);
                } else {
                    otherSessionSets.add(s);
                }
            }
        }

        boolean sessionHoldsPr = false;
        if (!targetSessionSets.isEmpty() && !otherSessionSets.isEmpty()) {
            for (SetLogEntity candidate : targetSessionSets) {
                PrCalculator.PersonalRecords pr = PrCalculator.detectPersonalRecords(
                        candidate, otherSessionSets);
                if (pr.hasAny()) {
                    sessionHoldsPr = true;
                    break;
                }
            }
        }

        return new ExercisePrSummary(exerciseName, bestWeight, best1Rm, bestVolume, sessionHoldsPr);
    }
}
