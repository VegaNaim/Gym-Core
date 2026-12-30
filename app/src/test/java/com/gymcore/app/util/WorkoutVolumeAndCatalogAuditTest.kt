package com.gymcore.app.util

import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.models.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying the 4-front audit guarantees:
 * 1. Name normalization, legacy misspelling canonicalization & 24 master catalog exercises.
 * 2. exerciseId-first history linking with normalized-name fallback for legacy rows.
 * 3. Unified volume calculation (excluding warmups) & pre-subtotal PDF rounding (zero ±1 drift, clean 0.5 lb steps).
 * 4. Chronological nutrition meal ordering (Desayuno -> Comida -> Snack -> Cena) & consistent calorie calculation.
 */
class WorkoutVolumeAndCatalogAuditTest {

    @Test
    fun masterCatalogContainsAll24ExercisesWithValidMuscles() {
        val master = ExerciseCatalogSeeder.MASTER_EXERCISES
        assertEquals(24, master.size)

        val names = master.map { ExerciseMuscleResolver.normalizeName(it.name) }.toSet()
        assertEquals("All 24 master exercises must have unique normalized names", 24, names.size)

        val smith = master.first { it.name == "Sentadilla en máquina Smith" }
        assertEquals(MuscleGroup.QUADS, smith.primary)
        assertTrue(smith.secondary.contains(MuscleGroup.GLUTES))

        val calf = master.first { it.name == "Elevación de talones de pie en máquina" }
        assertEquals(MuscleGroup.CALVES, calf.primary)
    }

    @Test
    fun canonicalizesLegacyMisspelledExerciseNames() {
        assertEquals(
            "Sentadilla en máquina Smith",
            ExerciseCatalogSeeder.canonicalizeLegacyExerciseName("Sentadilla libre en máquina smith")
        )
        assertEquals(
            "Elevación de talones de pie en máquina",
            ExerciseCatalogSeeder.canonicalizeLegacyExerciseName("Elevacion de talones de pie en máquina")
        )
    }

    @Test
    fun exerciseHistoryKeyPrefersExerciseIdAndFallsBackToNormalizedName() {
        // Same exerciseId links renamed exercises together
        val k1 = WorkoutVolumeCalculator.exerciseHistoryKey(42L, "Press de banca")
        val k2 = WorkoutVolumeCalculator.exerciseHistoryKey(42L, "Press plano barra")
        assertEquals(k1, k2)

        // Legacy unlinked sets (exerciseId == 0) fall back to accent/case-insensitive name
        val legacy1 = WorkoutVolumeCalculator.exerciseHistoryKey(0L, "Elevación de Talones")
        val legacy2 = WorkoutVolumeCalculator.exerciseHistoryKey(0L, "  elevacion de talones  ")
        assertEquals(legacy1, legacy2)
    }

    @Test
    fun unifiedPeriodVolumeExcludesWarmupsAndMatchesAcrossViews() {
        val now = 1_750_000_000_000L
        val sevenDaysAgo = now - 7L * 24L * 3600L * 1000L

        val recentSession = WorkoutSessionEntity().apply {
            id = 1L
            startTimestamp = now - 2L * 24L * 3600L * 1000L
            isDeleted = false
        }
        val oldSession = WorkoutSessionEntity().apply {
            id = 2L
            startTimestamp = now - 14L * 24L * 3600L * 1000L
            isDeleted = false
        }

        val warmupSet = SetLogEntity().apply {
            sessionId = 1L
            weightKg = 40.0
            reps = 10
            setType = "WARMUP"
            isCompleted = true
        }
        val workSet1 = SetLogEntity().apply {
            sessionId = 1L
            weightKg = 80.0
            reps = 10
            setType = "NORMAL"
            isCompleted = true
        }
        val workSet2 = SetLogEntity().apply {
            sessionId = 1L
            weightKg = 85.0
            reps = 8
            setType = "FAILURE"
            isCompleted = true
        }
        val oldSet = SetLogEntity().apply {
            sessionId = 2L
            weightKg = 100.0
            reps = 10
            setType = "NORMAL"
            isCompleted = true
        }

        val total7d = WorkoutVolumeCalculator.computePeriodVolumeKg(
            listOf(recentSession, oldSession),
            listOf(warmupSet, workSet1, workSet2, oldSet),
            sevenDaysAgo,
            now,
            includeWarmups = false
        )
        // Expected: 80*10 + 85*8 = 800 + 680 = 1480 kg (warmup & old session excluded)
        assertEquals(1480.0, total7d, 0.001)
    }

    @Test
    fun preSubtotalRoundingEliminatesDriftAndProducesCleanLbSteps() {
        // 60 kg -> 132.277 lb -> clean 132.5 lb step
        val cleanLb = WorkoutVolumeCalculator.roundDisplayWeight(60.0, "LB")
        assertEquals(132.5, cleanLb, 0.001)

        val set1 = SetLogEntity().apply { weightKg = 60.0; reps = 10; setType = "NORMAL"; isCompleted = true }
        val set2 = SetLogEntity().apply { weightKg = 60.0; reps = 9; setType = "NORMAL"; isCompleted = true }
        val set3 = SetLogEntity().apply { weightKg = 40.0; reps = 10; setType = "WARMUP"; isCompleted = true }

        val vol1 = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(set1.weightKg, set1.reps, "LB")
        val vol2 = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(set2.weightKg, set2.reps, "LB")
        val sum = WorkoutVolumeCalculator.sumRoundedDisplayVolumes(listOf(set1, set2, set3), "LB", includeWarmups = false)

        // Exact equality: sum of displayed effective sets == subtotal (zero ±1 drift)
        assertEquals(vol1 + vol2, sum)
    }

    @Test
    fun sortsMealsChronologicallyAndComputesConsistentCalories() {
        val cena = MealLogEntity().apply { id = 1; mealType = "CENA"; dateEpochMillis = 1000L }
        val snack = MealLogEntity().apply { id = 2; mealType = "SNACK"; dateEpochMillis = 1000L }
        val comida = MealLogEntity().apply { id = 3; mealType = "COMIDA"; dateEpochMillis = 1000L }
        val desayuno = MealLogEntity().apply { id = 4; mealType = "DESAYUNO"; dateEpochMillis = 1000L }

        val sorted = WorkoutVolumeCalculator.sortMealsChronologically(listOf(cena, snack, comida, desayuno))
        assertEquals(listOf("DESAYUNO", "COMIDA", "SNACK", "CENA"), sorted.map { it.mealType })

        // Consistent calories corrects diverged stored kcal using 4P + 4C + 9F
        // 30g P (120) + 50g C (200) + 10g F (90) = 410 kcal
        val corrected = WorkoutVolumeCalculator.consistentCalories(
            calories = 320.0, proteinG = 30.0, carbsG = 50.0, fatG = 10.0
        )
        assertEquals(410.0, corrected, 0.001)
    }
}
