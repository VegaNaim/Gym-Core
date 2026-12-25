package com.gymcore.app.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Pure JVM-testable engine computing effective working sets per canonical {@link MuscleGroup}.
 *
 * Explicit rules:
 * - Completed non-deleted working set ({@code setType != WARMUP}):
 *     +1.0 effective set to the exercise's primary muscle group
 *     +0.5 effective set to each secondary muscle group
 * - Warmup set ({@code setType == WARMUP}): 0.0 effective sets
 */
public final class MuscleVolumeCalculator {

    public static final double PRIMARY_WEIGHT = 1.0;
    public static final double SECONDARY_WEIGHT = 0.5;
    public static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;

    private MuscleVolumeCalculator() {
    }

    public enum RadarCategory {
        BACK,
        CHEST,
        CORE,
        SHOULDERS,
        ARMS,
        LEGS;

        @NonNull
        public static RadarCategory fromMuscleGroup(@NonNull MuscleGroup group) {
            switch (group) {
                case UPPER_BACK_LATS:
                case LOWER_BACK:
                    return BACK;
                case CHEST:
                    return CHEST;
                case ABS_CORE:
                    return CORE;
                case FRONT_DELTS:
                case SIDE_DELTS:
                case REAR_DELTS:
                    return SHOULDERS;
                case BICEPS:
                case TRICEPS:
                case FOREARMS:
                    return ARMS;
                case QUADS:
                case HAMSTRINGS:
                case GLUTES:
                case CALVES:
                case ADDUCTORS:
                default:
                    return LEGS;
            }
        }
    }

    public static final class RadarComparison {
        @NonNull
        public final Map<RadarCategory, Double> currentValues;
        @NonNull
        public final Map<RadarCategory, Double> previousValues;
        public final double maxValue;

        public RadarComparison(@NonNull Map<RadarCategory, Double> currentValues,
                               @NonNull Map<RadarCategory, Double> previousValues,
                               double maxValue) {
            this.currentValues = Collections.unmodifiableMap(currentValues);
            this.previousValues = Collections.unmodifiableMap(previousValues);
            this.maxValue = maxValue;
        }
    }

    public enum TimeRange {
        DAYS_7(7),
        DAYS_30(30),
        MONTHS_3(90),
        ALL(0);

        public final int days;

        TimeRange(int days) {
            this.days = days;
        }

        public long cutoffEpochMillis(long nowEpochMillis) {
            return days <= 0 ? Long.MIN_VALUE : nowEpochMillis - (days * DAY_MILLIS);
        }
    }

    public static final class ExerciseContribution {
        @NonNull
        public final String exerciseName;
        public final boolean isPrimary;
        public final int workingSets;
        public final double effectiveSets;
        public final double bestWeightKg;
        public final double bestEst1RmKg;

        public ExerciseContribution(@NonNull String exerciseName,
                                    boolean isPrimary,
                                    int workingSets,
                                    double effectiveSets,
                                    double bestWeightKg,
                                    double bestEst1RmKg) {
            this.exerciseName = exerciseName;
            this.isPrimary = isPrimary;
            this.workingSets = workingSets;
            this.effectiveSets = effectiveSets;
            this.bestWeightKg = bestWeightKg;
            this.bestEst1RmKg = bestEst1RmKg;
        }
    }

    public static final class MuscleSessionPoint {
        public final long dateEpochMillis;
        public final double effectiveSets;
        public final double volumeKg;
        public final double bestEst1RmKg;

        public MuscleSessionPoint(long dateEpochMillis,
                                  double effectiveSets,
                                  double volumeKg,
                                  double bestEst1RmKg) {
            this.dateEpochMillis = dateEpochMillis;
            this.effectiveSets = effectiveSets;
            this.volumeKg = volumeKg;
            this.bestEst1RmKg = bestEst1RmKg;
        }
    }

    public static final class MuscleBreakdown {
        @NonNull
        public final MuscleGroup muscleGroup;
        public final double totalEffectiveSets;
        public final double primaryEffectiveSets;
        public final double secondaryEffectiveSets;
        @NonNull
        public final List<ExerciseContribution> exercises;
        @NonNull
        public final List<MuscleSessionPoint> history;

        public MuscleBreakdown(@NonNull MuscleGroup muscleGroup,
                               double totalEffectiveSets,
                               double primaryEffectiveSets,
                               double secondaryEffectiveSets,
                               @NonNull List<ExerciseContribution> exercises,
                               @NonNull List<MuscleSessionPoint> history) {
            this.muscleGroup = muscleGroup;
            this.totalEffectiveSets = totalEffectiveSets;
            this.primaryEffectiveSets = primaryEffectiveSets;
            this.secondaryEffectiveSets = secondaryEffectiveSets;
            this.exercises = Collections.unmodifiableList(exercises);
            this.history = Collections.unmodifiableList(history);
        }
    }

    public static final class MuscleVolumeReport {
        @NonNull
        public final Map<MuscleGroup, Double> effectiveSetsByMuscle;
        @NonNull
        public final Map<MuscleGroup, MuscleBreakdown> breakdowns;
        public final double maxEffectiveSets;
        public final double totalPrimaryWorkingSets;
        @NonNull
        public final List<String> unmappedExercises;

        public MuscleVolumeReport(@NonNull Map<MuscleGroup, Double> effectiveSetsByMuscle,
                                  @NonNull Map<MuscleGroup, MuscleBreakdown> breakdowns,
                                  double maxEffectiveSets,
                                  double totalPrimaryWorkingSets,
                                  @NonNull List<String> unmappedExercises) {
            this.effectiveSetsByMuscle = Collections.unmodifiableMap(effectiveSetsByMuscle);
            this.breakdowns = Collections.unmodifiableMap(breakdowns);
            this.maxEffectiveSets = maxEffectiveSets;
            this.totalPrimaryWorkingSets = totalPrimaryWorkingSets;
            this.unmappedExercises = Collections.unmodifiableList(unmappedExercises);
        }

        @NonNull
        public List<MuscleBreakdown> getSortedNonZeroBreakdowns() {
            List<MuscleBreakdown> list = new ArrayList<>();
            for (MuscleBreakdown b : breakdowns.values()) {
                if (b.totalEffectiveSets > 0.0) {
                    list.add(b);
                }
            }
            list.sort((a, b) -> Double.compare(b.totalEffectiveSets, a.totalEffectiveSets));
            return list;
        }
    }

    private static final class MutableExerciseAcc {
        final String displayName;
        boolean everPrimary;
        int workingSets;
        double effectiveSets;
        double bestWeightKg;
        double bestEst1RmKg;

        MutableExerciseAcc(String displayName) {
            this.displayName = displayName;
        }
    }

    private static final class MutableSessionAcc {
        final long sessionTimestamp;
        double effectiveSets;
        double volumeKg;
        double bestEst1RmKg;

        MutableSessionAcc(long sessionTimestamp) {
            this.sessionTimestamp = sessionTimestamp;
        }
    }

    private static final class MutableMuscleAcc {
        double primaryEffectiveSets;
        double secondaryEffectiveSets;
        final Map<String, MutableExerciseAcc> byExercise = new LinkedHashMap<>();
        final Map<Long, MutableSessionAcc> bySession = new HashMap<>();
    }

    @NonNull
    public static RadarComparison computeRadarComparison(
            @Nullable List<WorkoutSessionEntity> sessions,
            @Nullable List<SetLogEntity> sets,
            @Nullable List<ExerciseGuide> catalog,
            @Nullable Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMap,
            @NonNull TimeRange range,
            long nowEpochMillis) {
        Map<RadarCategory, Double> current = new EnumMap<>(RadarCategory.class);
        Map<RadarCategory, Double> previous = new EnumMap<>(RadarCategory.class);
        for (RadarCategory cat : RadarCategory.values()) {
            current.put(cat, 0.0);
            previous.put(cat, 0.0);
        }
        if (sessions == null || sets == null || sessions.isEmpty() || sets.isEmpty()) {
            return new RadarComparison(current, previous, 0.0);
        }

        long currentCutoff = range.cutoffEpochMillis(nowEpochMillis);
        long prevStart = range.days > 0 ? currentCutoff - (range.days * DAY_MILLIS) : Long.MIN_VALUE;

        Map<Long, Integer> sessionBucket = new HashMap<>();
        for (WorkoutSessionEntity session : sessions) {
            if (session == null || session.isDeleted) continue;
            long ts = sessionTimestamp(session);
            if (ts >= currentCutoff && ts <= nowEpochMillis) {
                sessionBucket.put(session.id, 1); // current
            } else if (range.days > 0 && ts >= prevStart && ts < currentCutoff) {
                sessionBucket.put(session.id, 0); // previous
            }
        }

        Map<String, ExerciseMuscleResolver.ResolvedMuscles> cache = new HashMap<>();
        for (SetLogEntity set : sets) {
            if (set == null || set.isDeleted || !set.isCompleted) continue;
            if (SetType.fromValue(set.setType) == SetType.WARMUP) continue;
            Integer bucket = sessionBucket.get(set.sessionId);
            if (bucket == null) continue;
            String rawName = set.exerciseName == null ? "" : set.exerciseName.trim();
            if (rawName.isEmpty()) continue;

            String normKey = ExerciseCatalogMatcher.normalize(rawName);
            ExerciseMuscleResolver.ResolvedMuscles resolved;
            if (cache.containsKey(normKey)) {
                resolved = cache.get(normKey);
            } else {
                resolved = ExerciseMuscleResolver.resolve(rawName, catalog, customMap);
                cache.put(normKey, resolved);
            }
            if (resolved == null) continue;

            Map<RadarCategory, Double> target = (bucket == 1) ? current : previous;
            RadarCategory primaryCat = RadarCategory.fromMuscleGroup(resolved.primary);
            target.put(primaryCat, target.get(primaryCat) + PRIMARY_WEIGHT);
            for (MuscleGroup sec : resolved.secondary) {
                if (sec == resolved.primary) continue;
                RadarCategory secCat = RadarCategory.fromMuscleGroup(sec);
                target.put(secCat, target.get(secCat) + SECONDARY_WEIGHT);
            }
        }

        double maxVal = 0.0;
        for (RadarCategory cat : RadarCategory.values()) {
            maxVal = Math.max(maxVal, Math.max(current.get(cat), previous.get(cat)));
        }
        return new RadarComparison(current, previous, maxVal);
    }

    @NonNull
    public static MuscleVolumeReport compute(@Nullable List<WorkoutSessionEntity> sessions,
                                             @Nullable List<SetLogEntity> sets,
                                             @Nullable List<ExerciseGuide> catalog,
                                             @Nullable Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMap,
                                             @NonNull TimeRange range,
                                             long nowEpochMillis) {
        Map<MuscleGroup, MutableMuscleAcc> accByMuscle = new EnumMap<>(MuscleGroup.class);
        for (MuscleGroup group : MuscleGroup.values()) {
            accByMuscle.put(group, new MutableMuscleAcc());
        }

        if (sessions == null || sets == null || sessions.isEmpty() || sets.isEmpty()) {
            return buildEmptyReport();
        }

        long cutoff = range.cutoffEpochMillis(nowEpochMillis);
        Map<Long, WorkoutSessionEntity> validSessions = new HashMap<>();
        for (WorkoutSessionEntity session : sessions) {
            if (session == null || session.isDeleted) {
                continue;
            }
            long ts = sessionTimestamp(session);
            if (ts >= cutoff) {
                validSessions.put(session.id, session);
            }
        }

        Map<String, ExerciseMuscleResolver.ResolvedMuscles> resolveCache = new HashMap<>();
        Set<String> unmapped = new LinkedHashSet<>();
        double totalPrimarySets = 0.0;

        for (SetLogEntity set : sets) {
            if (set == null || set.isDeleted || !set.isCompleted) {
                continue;
            }
            if (SetType.fromValue(set.setType) == SetType.WARMUP) {
                continue; // Warmup sets count 0.0
            }
            WorkoutSessionEntity session = validSessions.get(set.sessionId);
            if (session == null) {
                continue;
            }
            String rawName = set.exerciseName == null ? "" : set.exerciseName.trim();
            if (rawName.isEmpty()) {
                continue;
            }
            String normKey = ExerciseCatalogMatcher.normalize(rawName);
            ExerciseMuscleResolver.ResolvedMuscles resolved;
            if (resolveCache.containsKey(normKey)) {
                resolved = resolveCache.get(normKey);
            } else {
                resolved = ExerciseMuscleResolver.resolve(rawName, catalog, customMap);
                resolveCache.put(normKey, resolved);
            }
            if (resolved == null) {
                unmapped.add(rawName);
                continue;
            }

            long ts = sessionTimestamp(session);
            double vol = UnitConverter.calculateVolumeKg(set.weightKg, set.reps);
            double est1Rm = UnitConverter.calculateEpley1RMKg(set.weightKg, set.reps);

            totalPrimarySets += PRIMARY_WEIGHT;
            recordContribution(accByMuscle.get(resolved.primary), rawName, normKey,
                    session.id, ts, true, PRIMARY_WEIGHT, set.weightKg, vol, est1Rm);

            for (MuscleGroup sec : resolved.secondary) {
                if (sec == resolved.primary) {
                    continue;
                }
                recordContribution(accByMuscle.get(sec), rawName, normKey,
                        session.id, ts, false, SECONDARY_WEIGHT, set.weightKg, vol * SECONDARY_WEIGHT, est1Rm);
            }
        }

        Map<MuscleGroup, Double> totals = new EnumMap<>(MuscleGroup.class);
        Map<MuscleGroup, MuscleBreakdown> breakdowns = new EnumMap<>(MuscleGroup.class);
        double maxEff = 0.0;

        for (MuscleGroup group : MuscleGroup.values()) {
            MutableMuscleAcc acc = accByMuscle.get(group);
            double total = acc.primaryEffectiveSets + acc.secondaryEffectiveSets;
            totals.put(group, total);
            if (total > maxEff) {
                maxEff = total;
            }

            List<ExerciseContribution> exList = new ArrayList<>(acc.byExercise.size());
            for (MutableExerciseAcc ex : acc.byExercise.values()) {
                exList.add(new ExerciseContribution(
                        ex.displayName, ex.everPrimary, ex.workingSets,
                        ex.effectiveSets, ex.bestWeightKg, ex.bestEst1RmKg));
            }
            exList.sort((a, b) -> {
                int cmp = Double.compare(b.effectiveSets, a.effectiveSets);
                if (cmp != 0) return cmp;
                return a.exerciseName.toLowerCase(Locale.US)
                        .compareTo(b.exerciseName.toLowerCase(Locale.US));
            });

            TreeMap<Long, List<MutableSessionAcc>> byTime = new TreeMap<>();
            for (MutableSessionAcc sAcc : acc.bySession.values()) {
                byTime.computeIfAbsent(sAcc.sessionTimestamp, k -> new ArrayList<>()).add(sAcc);
            }
            List<MuscleSessionPoint> history = new ArrayList<>(acc.bySession.size());
            for (List<MutableSessionAcc> bucket : byTime.values()) {
                for (MutableSessionAcc sAcc : bucket) {
                    history.add(new MuscleSessionPoint(
                            sAcc.sessionTimestamp, sAcc.effectiveSets, sAcc.volumeKg, sAcc.bestEst1RmKg));
                }
            }
            history.sort(Comparator.comparingLong(p -> p.dateEpochMillis));

            breakdowns.put(group, new MuscleBreakdown(
                    group, total, acc.primaryEffectiveSets, acc.secondaryEffectiveSets, exList, history));
        }

        return new MuscleVolumeReport(totals, breakdowns, maxEff, totalPrimarySets,
                new ArrayList<>(unmapped));
    }

    private static void recordContribution(@Nullable MutableMuscleAcc muscleAcc,
                                           @NonNull String displayName,
                                           @NonNull String normKey,
                                           long sessionId,
                                           long sessionTs,
                                           boolean isPrimary,
                                           double weight,
                                           double weightKg,
                                           double volumeKg,
                                           double est1RmKg) {
        if (muscleAcc == null) {
            return;
        }
        if (isPrimary) {
            muscleAcc.primaryEffectiveSets += weight;
        } else {
            muscleAcc.secondaryEffectiveSets += weight;
        }

        MutableExerciseAcc exAcc = muscleAcc.byExercise.get(normKey);
        if (exAcc == null) {
            exAcc = new MutableExerciseAcc(displayName);
            muscleAcc.byExercise.put(normKey, exAcc);
        }
        if (isPrimary) {
            exAcc.everPrimary = true;
        }
        exAcc.workingSets++;
        exAcc.effectiveSets += weight;
        if (weightKg > exAcc.bestWeightKg) {
            exAcc.bestWeightKg = weightKg;
        }
        if (est1RmKg > exAcc.bestEst1RmKg) {
            exAcc.bestEst1RmKg = est1RmKg;
        }

        MutableSessionAcc sAcc = muscleAcc.bySession.get(sessionId);
        if (sAcc == null) {
            sAcc = new MutableSessionAcc(sessionTs);
            muscleAcc.bySession.put(sessionId, sAcc);
        }
        sAcc.effectiveSets += weight;
        sAcc.volumeKg += volumeKg;
        if (est1RmKg > sAcc.bestEst1RmKg) {
            sAcc.bestEst1RmKg = est1RmKg;
        }
    }

    private static long sessionTimestamp(@NonNull WorkoutSessionEntity session) {
        if (session.startTimestamp != null && session.startTimestamp > 0L) {
            return session.startTimestamp;
        }
        return session.updatedAt;
    }

    @NonNull
    private static MuscleVolumeReport buildEmptyReport() {
        Map<MuscleGroup, Double> totals = new EnumMap<>(MuscleGroup.class);
        Map<MuscleGroup, MuscleBreakdown> breakdowns = new EnumMap<>(MuscleGroup.class);
        for (MuscleGroup g : MuscleGroup.values()) {
            totals.put(g, 0.0);
            breakdowns.put(g, new MuscleBreakdown(
                    g, 0.0, 0.0, 0.0, Collections.emptyList(), Collections.emptyList()));
        }
        return new MuscleVolumeReport(totals, breakdowns, 0.0, 0.0, Collections.emptyList());
    }
}
