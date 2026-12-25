package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;

import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MuscleVolumeCalculatorTest {

    private static List<ExerciseGuide> catalog;
    private static final long NOW = 1_760_000_000_000L;
    private static final long DAY = MuscleVolumeCalculator.DAY_MILLIS;

    @BeforeClass
    public static void loadCatalog() throws Exception {
        Path assets = Paths.get("src", "main", "assets");
        if (!Files.exists(assets)) {
            assets = Paths.get("app", "src", "main", "assets");
        }
        String raw = new String(
                Files.readAllBytes(assets.resolve(ExerciseCatalogMatcher.ASSET_FILE_NAME)),
                StandardCharsets.UTF_8);
        catalog = ExerciseCatalogMatcher.parseJson(raw);
    }

    @Test
    public void countsPrimaryAs1SecondaryAsHalfAndExcludesWarmupsAndIncompleteSets() {
        WorkoutSessionEntity session = makeSession(1L, NOW - 2L * DAY);

        // Press de banca plano -> Primary: CHEST, Secondary: TRICEPS, FRONT_DELTS
        List<SetLogEntity> sets = Arrays.asList(
                makeSet(1L, "Press de banca plano", SetType.WARMUP, 40.0, 12, true, false), // 0.0
                makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, true, false),  // +1 CHEST, +0.5 TRICEPS, +0.5 FRONT_DELTS
                makeSet(1L, "Press de banca plano", SetType.FAILURE, 85.0, 6, true, false), // +1 CHEST, +0.5 TRICEPS, +0.5 FRONT_DELTS
                makeSet(1L, "Press de banca plano", SetType.DROPSET, 60.0, 10, true, false),// +1 CHEST, +0.5 TRICEPS, +0.5 FRONT_DELTS
                makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, false, false), // incomplete -> 0.0
                makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, true, true)    // deleted -> 0.0
        );

        MuscleVolumeCalculator.MuscleVolumeReport report = MuscleVolumeCalculator.compute(
                Collections.singletonList(session), sets, catalog, Collections.emptyMap(),
                MuscleVolumeCalculator.TimeRange.DAYS_7, NOW);

        assertEquals(3.0, report.effectiveSetsByMuscle.get(MuscleGroup.CHEST), 0.0001);
        assertEquals(1.5, report.effectiveSetsByMuscle.get(MuscleGroup.TRICEPS), 0.0001);
        assertEquals(1.5, report.effectiveSetsByMuscle.get(MuscleGroup.FRONT_DELTS), 0.0001);
        assertEquals(0.0, report.effectiveSetsByMuscle.get(MuscleGroup.QUADS), 0.0001);
        assertEquals(3.0, report.maxEffectiveSets, 0.0001);

        MuscleVolumeCalculator.MuscleBreakdown chest = report.breakdowns.get(MuscleGroup.CHEST);
        assertNotNull(chest);
        assertEquals(3.0, chest.primaryEffectiveSets, 0.0001);
        assertEquals(0.0, chest.secondaryEffectiveSets, 0.0001);
        assertEquals(1, chest.exercises.size());
        assertEquals(3, chest.exercises.get(0).workingSets);
        assertEquals(85.0, chest.exercises.get(0).bestWeightKg, 0.0001);
    }

    @Test
    public void respectsTimeRangesAndTracksOrResolvesCustomExercises() {
        WorkoutSessionEntity recent = makeSession(1L, NOW - 3L * DAY);
        WorkoutSessionEntity older20d = makeSession(2L, NOW - 20L * DAY);
        WorkoutSessionEntity ancient120d = makeSession(3L, NOW - 120L * DAY);

        List<SetLogEntity> sets = Arrays.asList(
                makeSet(1L, "Mi Ejercicio Secreto", SetType.NORMAL, 50.0, 10, true, false),
                makeSet(1L, "Mi Ejercicio Secreto", SetType.NORMAL, 55.0, 8, true, false),
                makeSet(2L, "Sentadilla trasera con barra", SetType.NORMAL, 100.0, 5, true, false),
                makeSet(3L, "Sentadilla trasera con barra", SetType.NORMAL, 90.0, 5, true, false)
        );

        // Without custom mapping -> "Mi Ejercicio Secreto" appears in unmappedExercises
        MuscleVolumeCalculator.MuscleVolumeReport unmappedReport = MuscleVolumeCalculator.compute(
                Arrays.asList(recent, older20d, ancient120d), sets, catalog, Collections.emptyMap(),
                MuscleVolumeCalculator.TimeRange.DAYS_7, NOW);
        assertEquals(Collections.singletonList("Mi Ejercicio Secreto"), unmappedReport.unmappedExercises);
        assertEquals(0.0, unmappedReport.effectiveSetsByMuscle.get(MuscleGroup.QUADS), 0.0001);

        // With custom mapping -> counts 2.0 primary CALVES + 1.0 secondary FOREARMS
        String normKey = ExerciseCatalogMatcher.normalize("Mi Ejercicio Secreto");
        Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMap = new HashMap<>();
        customMap.put(normKey,
                new CustomExerciseMuscleStore.MuscleAssignment(
                        normKey, "Mi Ejercicio Secreto",
                        MuscleGroup.CALVES, Collections.singletonList(MuscleGroup.FOREARMS)));

        MuscleVolumeCalculator.MuscleVolumeReport mapped30d = MuscleVolumeCalculator.compute(
                Arrays.asList(recent, older20d, ancient120d), sets, catalog, customMap,
                MuscleVolumeCalculator.TimeRange.DAYS_30, NOW);
        assertTrue(mapped30d.unmappedExercises.isEmpty());
        assertEquals(2.0, mapped30d.effectiveSetsByMuscle.get(MuscleGroup.CALVES), 0.0001);
        assertEquals(1.0, mapped30d.effectiveSetsByMuscle.get(MuscleGroup.FOREARMS), 0.0001);
        assertEquals(1.0, mapped30d.effectiveSetsByMuscle.get(MuscleGroup.QUADS), 0.0001);

        // ALL range includes ancient 120d session -> QUADS = 2.0 across 2 history points
        MuscleVolumeCalculator.MuscleVolumeReport mappedAll = MuscleVolumeCalculator.compute(
                Arrays.asList(recent, older20d, ancient120d), sets, catalog, customMap,
                MuscleVolumeCalculator.TimeRange.ALL, NOW);
        assertEquals(2.0, mappedAll.effectiveSetsByMuscle.get(MuscleGroup.QUADS), 0.0001);
        assertEquals(2, mappedAll.breakdowns.get(MuscleGroup.QUADS).history.size());
        assertFalse(mappedAll.getSortedNonZeroBreakdowns().isEmpty());
    }

    @Test
    public void resolvesWristCurlsToForearmsInsteadOfBicepsAndRoundTripsCustomDetails() throws Exception {
        ExerciseMuscleResolver.ResolvedMuscles prono = ExerciseMuscleResolver.resolve(
                "Curl de muñeca prono", catalog, Collections.emptyMap());
        assertNotNull(prono);
        assertEquals(MuscleGroup.FOREARMS, prono.primary);

        ExerciseMuscleResolver.ResolvedMuscles supino = ExerciseMuscleResolver.resolve(
                "Curl de muñeca supino", catalog, Collections.emptyMap());
        assertNotNull(supino);
        assertEquals(MuscleGroup.FOREARMS, supino.primary);

        // Verify custom exercise store preserves equipment & notes and prioritizes custom override
        String key = ExerciseCatalogMatcher.normalize("Curl Zottman Especial");
        Map<String, CustomExerciseMuscleStore.MuscleAssignment> original = new HashMap<>();
        original.put(key, new CustomExerciseMuscleStore.MuscleAssignment(
                key,
                "Curl Zottman Especial",
                MuscleGroup.FOREARMS,
                Collections.singletonList(MuscleGroup.BICEPS),
                "DUMBBELL",
                "Subida supina y bajada prona controlada"
        ));
        String json = CustomExerciseMuscleStore.toJson(original);
        Map<String, CustomExerciseMuscleStore.MuscleAssignment> parsed =
                CustomExerciseMuscleStore.parseJson(json);
        assertTrue(parsed.containsKey(key));
        assertEquals("DUMBBELL", parsed.get(key).equipmentKey);
        assertEquals("Subida supina y bajada prona controlada", parsed.get(key).notes);
        assertEquals(MuscleGroup.FOREARMS, parsed.get(key).primary);
        assertEquals(Collections.singletonList(MuscleGroup.BICEPS), parsed.get(key).secondary);

        ExerciseMuscleResolver.ResolvedMuscles resolvedCustom =
                ExerciseMuscleResolver.resolve("Curl Zottman Especial", catalog, parsed);
        assertNotNull(resolvedCustom);
        assertTrue(resolvedCustom.fromCustomStore);
        assertEquals(MuscleGroup.FOREARMS, resolvedCustom.primary);
    }

    @Test
    public void groupsAllFifteenMusclesIntoSixRadarCategoriesForCurrentAndPreviousPeriods() {
        WorkoutSessionEntity curSession = makeSession(1L, NOW - 2L * DAY);
        WorkoutSessionEntity prevSession = makeSession(2L, NOW - 10L * DAY);

        // Press de banca plano -> Primary: CHEST (+1.0), Secondary: TRICEPS (+0.5 ARMS), FRONT_DELTS (+0.5 SHOULDERS)
        // Sentadilla trasera con barra -> Primary: QUADS (+1.0 LEGS), Secondary: GLUTES (+0.5 LEGS), LOWER_BACK (+0.5 BACK)
        // Plancha abdominal -> Primary: ABS_CORE (+1.0 CORE)
        List<SetLogEntity> sets = Arrays.asList(
                makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, true, false),
                makeSet(1L, "Press de banca plano", SetType.WARMUP, 40.0, 12, true, false), // excluded (0.0)
                makeSet(1L, "Sentadilla trasera con barra", SetType.NORMAL, 100.0, 6, true, false),
                makeSet(2L, "Press de banca plano", SetType.NORMAL, 75.0, 8, true, false),
                makeSet(2L, "Press de banca plano", SetType.NORMAL, 75.0, 8, true, false)
        );

        MuscleVolumeCalculator.RadarComparison cmp = MuscleVolumeCalculator.computeRadarComparison(
                Arrays.asList(curSession, prevSession), sets, catalog, Collections.emptyMap(),
                MuscleVolumeCalculator.TimeRange.DAYS_7, NOW);

        assertEquals(10, MuscleVolumeCalculator.RadarCategory.values().length);
        // Current (last 7 days): 1 bench + 1 squat
        assertEquals(1.0, cmp.currentValues.get(MuscleVolumeCalculator.RadarCategory.CHEST), 0.0001);
        assertEquals(0.5, cmp.currentValues.get(MuscleVolumeCalculator.RadarCategory.ARMS), 0.0001);
        assertEquals(0.5, cmp.currentValues.get(MuscleVolumeCalculator.RadarCategory.SHOULDERS), 0.0001);
        assertTrue(cmp.currentValues.get(MuscleVolumeCalculator.RadarCategory.LEGS) >= 1.0);
        assertEquals(0.5, cmp.currentValues.get(MuscleVolumeCalculator.RadarCategory.GLUTES), 0.0001);
        // Previous (7 to 14 days ago): 2 bench sets
        assertEquals(2.0, cmp.previousValues.get(MuscleVolumeCalculator.RadarCategory.CHEST), 0.0001);
        assertEquals(1.0, cmp.previousValues.get(MuscleVolumeCalculator.RadarCategory.ARMS), 0.0001);
        assertEquals(1.0, cmp.previousValues.get(MuscleVolumeCalculator.RadarCategory.SHOULDERS), 0.0001);
        assertEquals(0.0, cmp.previousValues.get(MuscleVolumeCalculator.RadarCategory.LEGS), 0.0001);
        assertTrue(cmp.maxValue >= 2.0);
    }

    @Test
    public void computesDedicatedRadarAxesForForearmsNeckCalvesAndGlutes() {
        WorkoutSessionEntity session = makeSession(10L, NOW - DAY);
        List<SetLogEntity> sets = Arrays.asList(
                makeSet(10L, "Curl de muñeca prono", SetType.NORMAL, 20.0, 12, true, false),
                makeSet(10L, "Flexión de cuello", SetType.NORMAL, 10.0, 15, true, false),
                makeSet(10L, "Elevación de talones de pie", SetType.NORMAL, 60.0, 15, true, false),
                makeSet(10L, "Hip thrust con barra", SetType.NORMAL, 100.0, 10, true, false)
        );

        MuscleVolumeCalculator.MuscleVolumeReport report = MuscleVolumeCalculator.compute(
                Collections.singletonList(session), sets, catalog, Collections.emptyMap(),
                MuscleVolumeCalculator.TimeRange.DAYS_7, NOW);
        assertEquals(1.0, report.effectiveSetsByMuscle.get(MuscleGroup.FOREARMS), 0.0001);
        assertEquals(1.0, report.effectiveSetsByMuscle.get(MuscleGroup.NECK), 0.0001);
        assertEquals(1.0, report.effectiveSetsByMuscle.get(MuscleGroup.CALVES), 0.0001);
        assertEquals(1.0, report.effectiveSetsByMuscle.get(MuscleGroup.GLUTES), 0.0001);

        MuscleVolumeCalculator.RadarComparison radar = MuscleVolumeCalculator.computeRadarComparison(
                Collections.singletonList(session), sets, catalog, Collections.emptyMap(),
                MuscleVolumeCalculator.TimeRange.DAYS_7, NOW);
        assertEquals(1.0, radar.currentValues.get(MuscleVolumeCalculator.RadarCategory.FOREARMS), 0.0001);
        assertEquals(1.0, radar.currentValues.get(MuscleVolumeCalculator.RadarCategory.NECK), 0.0001);
        assertEquals(1.0, radar.currentValues.get(MuscleVolumeCalculator.RadarCategory.CALVES), 0.0001);
        assertEquals(1.0, radar.currentValues.get(MuscleVolumeCalculator.RadarCategory.GLUTES), 0.0001);
        // Forearms must NOT be merged into Arms; Calves & Glutes must NOT be merged into Legs
        assertEquals(0.0, radar.currentValues.get(MuscleVolumeCalculator.RadarCategory.ARMS), 0.0001);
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
                                        double weightKg, int reps,
                                        boolean completed, boolean deleted) {
        SetLogEntity e = new SetLogEntity();
        e.sessionId = sessionId;
        e.exerciseName = name;
        e.setType = type.name();
        e.weightKg = weightKg;
        e.reps = reps;
        e.isCompleted = completed;
        e.isDeleted = deleted;
        return e;
    }
}
