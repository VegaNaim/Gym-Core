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
