package com.gymcore.app.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineExerciseConfigTest {

    @Test
    fun roundTripsJsonWithSetsRepsAndMmSsRest() {
        val input = listOf(
            RoutineExerciseConfig("Press de banca", 4, "6-8", 120),
            RoutineExerciseConfig("Remo con barra", 3, "10", 90)
        )

        val json = RoutineExerciseConfig.toJson(input)
        val csv = RoutineExerciseConfig.toCsvNames(input)
        val parsed = RoutineExerciseConfig.fromEntity(csv, json)

        assertEquals(2, parsed.size)
        assertEquals("Press de banca", parsed[0].name)
        assertEquals(4, parsed[0].targetSets)
        assertEquals("6-8", parsed[0].targetReps)
        assertEquals(120, parsed[0].restSeconds)
        assertEquals("2:00", parsed[0].formattedRestMmSs)
        assertEquals(6, parsed[0].getSuggestedNumericReps(8))

        assertEquals("Remo con barra", parsed[1].name)
        assertEquals(3, parsed[1].targetSets)
        assertEquals("10", parsed[1].targetReps)
        assertEquals(90, parsed[1].restSeconds)
        assertEquals("1:30", parsed[1].formattedRestMmSs)
        assertEquals(10, parsed[1].getSuggestedNumericReps(8))
    }

    @Test
    fun fallsBackCleanlyForLegacyRoutinesWithoutConfigJson() {
        val parsed = RoutineExerciseConfig.fromEntity("Sentadilla, Peso muerto", "")

        assertEquals(2, parsed.size)
        assertEquals("Sentadilla", parsed[0].name)
        assertEquals(RoutineExerciseConfig.DEFAULT_TARGET_SETS, parsed[0].targetSets)
        assertEquals(RoutineExerciseConfig.DEFAULT_TARGET_REPS, parsed[0].targetReps)
        assertEquals(RoutineExerciseConfig.DEFAULT_REST_SECONDS, parsed[0].restSeconds)
    }

    @Test
    fun reconcilesRenamedOrAddedCsvExercisesPreservingExistingConfigs() {
        val existingJson = RoutineExerciseConfig.toJson(listOf(RoutineExerciseConfig("Press de banca", 5, "5", 180)))
        val reconciled = RoutineExerciseConfig.fromEntity("Press de banca, Aperturas con mancuernas", existingJson)

        assertEquals(2, reconciled.size)
        assertEquals(5, reconciled[0].targetSets)
        assertEquals("5", reconciled[0].targetReps)
        assertEquals(180, reconciled[0].restSeconds)

        assertEquals("Aperturas con mancuernas", reconciled[1].name)
        assertEquals(3, reconciled[1].targetSets)
        assertEquals("8-12", reconciled[1].targetReps)
        assertTrue(reconciled[1].restSeconds == 90)
        assertEquals(0.0, reconciled[1].targetWeightKg, 0.001)
    }

    @Test
    fun roundTripsTargetWeightKgAndSanitizesInvalidValues() {
        val input = listOf(
            RoutineExerciseConfig("Press militar", 4, "6-8", 120, 62.5),
            RoutineExerciseConfig("Elevaciones laterales", 3, "12-15", 60, -10.0),
            RoutineExerciseConfig("Face pull", 3, "15", 60, Double.NaN)
        )

        val json = RoutineExerciseConfig.toJson(input)
        val csv = RoutineExerciseConfig.toCsvNames(input)
        val parsed = RoutineExerciseConfig.fromEntity(csv, json)

        assertEquals(3, parsed.size)
        assertEquals(62.5, parsed[0].targetWeightKg, 0.001)
        assertEquals(0.0, parsed[1].targetWeightKg, 0.001)
        assertEquals(0.0, parsed[2].targetWeightKg, 0.001)

        val legacyJson = "[{\"name\":\"Sentadilla\",\"sets\":4,\"reps\":\"8\",\"rest\":150}]"
        val legacyParsed = RoutineExerciseConfig.parseJsonArray(legacyJson)
        assertEquals(1, legacyParsed.size)
        assertEquals("Sentadilla", legacyParsed[0].name)
        assertEquals(0.0, legacyParsed[0].targetWeightKg, 0.001)
    }
}
