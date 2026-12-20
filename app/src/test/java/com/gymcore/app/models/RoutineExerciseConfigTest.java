package com.gymcore.app.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class RoutineExerciseConfigTest {

    @Test
    public void roundTripsJsonWithSetsRepsAndMmSsRest() {
        List<RoutineExerciseConfig> input = Arrays.asList(
                new RoutineExerciseConfig("Press de banca", 4, "6-8", 120),
                new RoutineExerciseConfig("Remo con barra", 3, "10", 90)
        );

        String json = RoutineExerciseConfig.toJson(input);
        String csv = RoutineExerciseConfig.toCsvNames(input);
        List<RoutineExerciseConfig> parsed = RoutineExerciseConfig.fromEntity(csv, json);

        assertEquals(2, parsed.size());
        assertEquals("Press de banca", parsed.get(0).name);
        assertEquals(4, parsed.get(0).targetSets);
        assertEquals("6-8", parsed.get(0).targetReps);
        assertEquals(120, parsed.get(0).restSeconds);
        assertEquals("2:00", parsed.get(0).getFormattedRestMmSs());
        assertEquals(6, parsed.get(0).getSuggestedNumericReps(8));

        assertEquals("Remo con barra", parsed.get(1).name);
        assertEquals(3, parsed.get(1).targetSets);
        assertEquals("10", parsed.get(1).targetReps);
        assertEquals(90, parsed.get(1).restSeconds);
        assertEquals("1:30", parsed.get(1).getFormattedRestMmSs());
        assertEquals(10, parsed.get(1).getSuggestedNumericReps(8));
    }

    @Test
    public void fallsBackCleanlyForLegacyRoutinesWithoutConfigJson() {
        List<RoutineExerciseConfig> parsed = RoutineExerciseConfig.fromEntity(
                "Sentadilla, Peso muerto", "");

        assertEquals(2, parsed.size());
        assertEquals("Sentadilla", parsed.get(0).name);
        assertEquals(RoutineExerciseConfig.DEFAULT_TARGET_SETS, parsed.get(0).targetSets);
        assertEquals(RoutineExerciseConfig.DEFAULT_TARGET_REPS, parsed.get(0).targetReps);
        assertEquals(RoutineExerciseConfig.DEFAULT_REST_SECONDS, parsed.get(0).restSeconds);
    }

    @Test
    public void reconcilesRenamedOrAddedCsvExercisesPreservingExistingConfigs() {
        String existingJson = RoutineExerciseConfig.toJson(Arrays.asList(
                new RoutineExerciseConfig("Press de banca", 5, "5", 180)
        ));
        List<RoutineExerciseConfig> reconciled = RoutineExerciseConfig.fromEntity(
                "Press de banca, Aperturas con mancuernas", existingJson);

        assertEquals(2, reconciled.size());
        assertEquals(5, reconciled.get(0).targetSets);
        assertEquals("5", reconciled.get(0).targetReps);
        assertEquals(180, reconciled.get(0).restSeconds);

        assertEquals("Aperturas con mancuernas", reconciled.get(1).name);
        assertEquals(3, reconciled.get(1).targetSets);
        assertEquals("8-12", reconciled.get(1).targetReps);
        assertTrue(reconciled.get(1).restSeconds == 90);
        assertEquals(0.0, reconciled.get(1).targetWeightKg, 0.001);
    }

    @Test
    public void roundTripsTargetWeightKgAndSanitizesInvalidValues() {
        List<RoutineExerciseConfig> input = Arrays.asList(
                new RoutineExerciseConfig("Press militar", 4, "6-8", 120, 62.5),
                new RoutineExerciseConfig("Elevaciones laterales", 3, "12-15", 60, -10.0),
                new RoutineExerciseConfig("Face pull", 3, "15", 60, Double.NaN)
        );

        String json = RoutineExerciseConfig.toJson(input);
        String csv = RoutineExerciseConfig.toCsvNames(input);
        List<RoutineExerciseConfig> parsed = RoutineExerciseConfig.fromEntity(csv, json);

        assertEquals(3, parsed.size());
        assertEquals(62.5, parsed.get(0).targetWeightKg, 0.001);
        assertEquals(0.0, parsed.get(1).targetWeightKg, 0.001);
        assertEquals(0.0, parsed.get(2).targetWeightKg, 0.001);

        // Legacy JSON without weightKg field remains backward-compatible
        String legacyJson = "[{\"name\":\"Sentadilla\",\"sets\":4,\"reps\":\"8\",\"rest\":150}]";
        List<RoutineExerciseConfig> legacyParsed = RoutineExerciseConfig.parseJsonArray(legacyJson);
        assertEquals(1, legacyParsed.size());
        assertEquals("Sentadilla", legacyParsed.get(0).name);
        assertEquals(0.0, legacyParsed.get(0).targetWeightKg, 0.001);
    }
}
