package com.gymcore.app.util

import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.models.ExerciseGuide
import com.gymcore.app.models.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class MuscleVolumeCalculatorTest {

    companion object {
        private lateinit var catalog: List<ExerciseGuide>
        private const val NOW = 1_760_000_000_000L
        private const val DAY = MuscleVolumeCalculator.DAY_MILLIS

        @JvmStatic
        @BeforeClass
        fun loadCatalog() {
            var assets = Paths.get("src", "main", "assets")
            if (!Files.exists(assets)) {
                assets = Paths.get("app", "src", "main", "assets")
            }
            val raw = String(
                Files.readAllBytes(assets.resolve(ExerciseCatalogMatcher.ASSET_FILE_NAME)),
                StandardCharsets.UTF_8
            )
            catalog = ExerciseCatalogMatcher.parseJson(raw)
        }
    }

    @Test
    fun countsPrimaryAs1SecondaryAsHalfAndExcludesWarmupsAndIncompleteSets() {
        val session = makeSession(1L, NOW - 2L * DAY)

        val sets = listOf(
            makeSet(1L, "Press de banca plano", SetType.WARMUP, 40.0, 12, true, false),
            makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, true, false),
            makeSet(1L, "Press de banca plano", SetType.FAILURE, 85.0, 6, true, false),
            makeSet(1L, "Press de banca plano", SetType.DROPSET, 60.0, 10, true, false),
            makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, false, false),
            makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, true, true)
        )

        val report = MuscleVolumeCalculator.compute(
            listOf(session), sets, catalog, emptyMap(),
            MuscleVolumeCalculator.TimeRange.DAYS_7, NOW
        )

        assertEquals(3.0, report.effectiveSetsByMuscle[MuscleGroup.CHEST]!!, 0.0001)
        assertEquals(1.5, report.effectiveSetsByMuscle[MuscleGroup.TRICEPS]!!, 0.0001)
        assertEquals(1.5, report.effectiveSetsByMuscle[MuscleGroup.FRONT_DELTS]!!, 0.0001)
        assertEquals(0.0, report.effectiveSetsByMuscle[MuscleGroup.QUADS]!!, 0.0001)
        assertEquals(3.0, report.maxEffectiveSets, 0.0001)

        val chest = report.breakdowns[MuscleGroup.CHEST]
        assertNotNull(chest)
        assertEquals(3.0, chest!!.primaryEffectiveSets, 0.0001)
        assertEquals(0.0, chest.secondaryEffectiveSets, 0.0001)
        assertEquals(1, chest.exercises.size)
        assertEquals(3, chest.exercises[0].workingSets)
        assertEquals(85.0, chest.exercises[0].bestWeightKg, 0.0001)
    }

    @Test
    fun respectsTimeRangesAndTracksOrResolvesCustomExercises() {
        val recent = makeSession(1L, NOW - 3L * DAY)
        val older20d = makeSession(2L, NOW - 20L * DAY)
        val ancient120d = makeSession(3L, NOW - 120L * DAY)

        val sets = listOf(
            makeSet(1L, "Mi Ejercicio Secreto", SetType.NORMAL, 50.0, 10, true, false),
            makeSet(1L, "Mi Ejercicio Secreto", SetType.NORMAL, 55.0, 8, true, false),
            makeSet(2L, "Sentadilla trasera con barra", SetType.NORMAL, 100.0, 5, true, false),
            makeSet(3L, "Sentadilla trasera con barra", SetType.NORMAL, 90.0, 5, true, false)
        )

        val unmappedReport = MuscleVolumeCalculator.compute(
            listOf(recent, older20d, ancient120d), sets, catalog, emptyMap(),
            MuscleVolumeCalculator.TimeRange.DAYS_7, NOW
        )
        assertEquals(listOf("Mi Ejercicio Secreto"), unmappedReport.unmappedExercises)
        assertEquals(0.0, unmappedReport.effectiveSetsByMuscle[MuscleGroup.QUADS]!!, 0.0001)

        val normKey = ExerciseCatalogMatcher.normalize("Mi Ejercicio Secreto")
        val customMap = mapOf(
            normKey to CustomExerciseMuscleStore.MuscleAssignment(
                normKey, "Mi Ejercicio Secreto", MuscleGroup.CALVES, listOf(MuscleGroup.FOREARMS)
            )
        )

        val mapped30d = MuscleVolumeCalculator.compute(
            listOf(recent, older20d, ancient120d), sets, catalog, customMap,
            MuscleVolumeCalculator.TimeRange.DAYS_30, NOW
        )
        assertTrue(mapped30d.unmappedExercises.isEmpty())
        assertEquals(2.0, mapped30d.effectiveSetsByMuscle[MuscleGroup.CALVES]!!, 0.0001)
        assertEquals(1.0, mapped30d.effectiveSetsByMuscle[MuscleGroup.FOREARMS]!!, 0.0001)
        assertEquals(1.0, mapped30d.effectiveSetsByMuscle[MuscleGroup.QUADS]!!, 0.0001)

        val mappedAll = MuscleVolumeCalculator.compute(
            listOf(recent, older20d, ancient120d), sets, catalog, customMap,
            MuscleVolumeCalculator.TimeRange.ALL, NOW
        )
        assertEquals(2.0, mappedAll.effectiveSetsByMuscle[MuscleGroup.QUADS]!!, 0.0001)
        assertEquals(2, mappedAll.breakdowns[MuscleGroup.QUADS]!!.history.size)
        assertFalse(mappedAll.getSortedNonZeroBreakdowns().isEmpty())
    }

    @Test
    fun resolvesWristCurlsToForearmsInsteadOfBicepsAndRoundTripsCustomDetails() {
        val prono = ExerciseMuscleResolver.resolve("Curl de muñeca prono", catalog, emptyMap())
        assertNotNull(prono)
        assertEquals(MuscleGroup.FOREARMS, prono!!.primary)

        val supino = ExerciseMuscleResolver.resolve("Curl de muñeca supino", catalog, emptyMap())
        assertNotNull(supino)
        assertEquals(MuscleGroup.FOREARMS, supino!!.primary)

        val key = ExerciseCatalogMatcher.normalize("Curl Zottman Especial")
        val original = mapOf(
            key to CustomExerciseMuscleStore.MuscleAssignment(
                key,
                "Curl Zottman Especial",
                MuscleGroup.FOREARMS,
                listOf(MuscleGroup.BICEPS),
                "DUMBBELL",
                "Subida supina y bajada prona controlada"
            )
        )
        val json = CustomExerciseMuscleStore.toJson(original)
        val parsed = CustomExerciseMuscleStore.parseJson(json)
        assertTrue(parsed.containsKey(key))
        assertEquals("DUMBBELL", parsed[key]!!.equipmentKey)
        assertEquals("Subida supina y bajada prona controlada", parsed[key]!!.notes)
        assertEquals(MuscleGroup.FOREARMS, parsed[key]!!.primary)
        assertEquals(listOf(MuscleGroup.BICEPS), parsed[key]!!.secondary)

        val resolvedCustom = ExerciseMuscleResolver.resolve("Curl Zottman Especial", catalog, parsed)
        assertNotNull(resolvedCustom)
        assertTrue(resolvedCustom!!.fromCustomStore)
        assertEquals(MuscleGroup.FOREARMS, resolvedCustom.primary)
    }

    @Test
    fun groupsAllFifteenMusclesIntoSixRadarCategoriesForCurrentAndPreviousPeriods() {
        val curSession = makeSession(1L, NOW - 2L * DAY)
        val prevSession = makeSession(2L, NOW - 10L * DAY)

        val sets = listOf(
            makeSet(1L, "Press de banca plano", SetType.NORMAL, 80.0, 8, true, false),
            makeSet(1L, "Press de banca plano", SetType.WARMUP, 40.0, 12, true, false),
            makeSet(1L, "Sentadilla trasera con barra", SetType.NORMAL, 100.0, 6, true, false),
            makeSet(2L, "Press de banca plano", SetType.NORMAL, 75.0, 8, true, false),
            makeSet(2L, "Press de banca plano", SetType.NORMAL, 75.0, 8, true, false)
        )

        val cmp = MuscleVolumeCalculator.computeRadarComparison(
            listOf(curSession, prevSession), sets, catalog, emptyMap(),
            MuscleVolumeCalculator.TimeRange.DAYS_7, NOW
        )

        assertEquals(10, MuscleVolumeCalculator.RadarCategory.values().size)
        assertEquals(1.0, cmp.currentValues[MuscleVolumeCalculator.RadarCategory.CHEST]!!, 0.0001)
        assertEquals(0.5, cmp.currentValues[MuscleVolumeCalculator.RadarCategory.ARMS]!!, 0.0001)
        assertEquals(0.5, cmp.currentValues[MuscleVolumeCalculator.RadarCategory.SHOULDERS]!!, 0.0001)
        assertTrue(cmp.currentValues[MuscleVolumeCalculator.RadarCategory.LEGS]!! >= 1.0)
        assertEquals(0.5, cmp.currentValues[MuscleVolumeCalculator.RadarCategory.GLUTES]!!, 0.0001)

        assertEquals(2.0, cmp.previousValues[MuscleVolumeCalculator.RadarCategory.CHEST]!!, 0.0001)
        assertEquals(1.0, cmp.previousValues[MuscleVolumeCalculator.RadarCategory.ARMS]!!, 0.0001)
        assertEquals(1.0, cmp.previousValues[MuscleVolumeCalculator.RadarCategory.SHOULDERS]!!, 0.0001)
        assertEquals(0.0, cmp.previousValues[MuscleVolumeCalculator.RadarCategory.LEGS]!!, 0.0001)
        assertTrue(cmp.maxValue >= 2.0)
    }

    @Test
    fun computesDedicatedRadarAxesForForearmsNeckCalvesAndGlutes() {
        val session = makeSession(10L, NOW - DAY)
        val sets = listOf(
            makeSet(10L, "Curl de muñeca prono", SetType.NORMAL, 20.0, 12, true, false),
            makeSet(10L, "Flexión de cuello", SetType.NORMAL, 10.0, 15, true, false),
            makeSet(10L, "Elevación de talones de pie", SetType.NORMAL, 60.0, 15, true, false),
            makeSet(10L, "Hip thrust con barra", SetType.NORMAL, 100.0, 10, true, false)
        )

        val report = MuscleVolumeCalculator.compute(
            listOf(session), sets, catalog, emptyMap(),
            MuscleVolumeCalculator.TimeRange.DAYS_7, NOW
        )
        assertEquals(1.0, report.effectiveSetsByMuscle[MuscleGroup.FOREARMS]!!, 0.0001)
        assertEquals(1.0, report.effectiveSetsByMuscle[MuscleGroup.NECK]!!, 0.0001)
        assertEquals(1.0, report.effectiveSetsByMuscle[MuscleGroup.CALVES]!!, 0.0001)
        assertEquals(1.0, report.effectiveSetsByMuscle[MuscleGroup.GLUTES]!!, 0.0001)

        val radar = MuscleVolumeCalculator.computeRadarComparison(
            listOf(session), sets, catalog, emptyMap(),
            MuscleVolumeCalculator.TimeRange.DAYS_7, NOW
        )
        assertEquals(1.0, radar.currentValues[MuscleVolumeCalculator.RadarCategory.FOREARMS]!!, 0.0001)
        assertEquals(1.0, radar.currentValues[MuscleVolumeCalculator.RadarCategory.NECK]!!, 0.0001)
        assertEquals(1.0, radar.currentValues[MuscleVolumeCalculator.RadarCategory.CALVES]!!, 0.0001)
        assertEquals(1.0, radar.currentValues[MuscleVolumeCalculator.RadarCategory.GLUTES]!!, 0.0001)
        assertEquals(0.0, radar.currentValues[MuscleVolumeCalculator.RadarCategory.ARMS]!!, 0.0001)
    }

    @Test
    fun supportsSeparatedAbductorsTrapsLatsUpperBackObliquesAndLegacyAliases() {
        // Legacy aliases must resolve without breaking backups or old prefs
        assertEquals(MuscleGroup.LATS, MuscleGroup.fromKey("UPPER_BACK_LATS"))
        assertEquals(MuscleGroup.SIDE_DELTS, MuscleGroup.fromKey("SHOULDERS"))

        val legacyJson = """{"jalon legado":{"displayName":"Jalón legado","primary":"UPPER_BACK_LATS","secondary":["SHOULDERS"]}}"""
        val parsedLegacy = CustomExerciseMuscleStore.parseJson(legacyJson)
        val legacyEntry = parsedLegacy[ExerciseCatalogMatcher.normalize("jalon legado")]
        assertNotNull(legacyEntry)
        assertEquals(MuscleGroup.LATS, legacyEntry!!.primary)
        assertEquals(listOf(MuscleGroup.SIDE_DELTS), legacyEntry.secondary)

        val session = makeSession(20L, NOW - DAY)
        val sets = listOf(
            makeSet(20L, "Abductores en máquina", SetType.NORMAL, 45.0, 15, true, false),
            makeSet(20L, "Encogimientos de trapecio", SetType.NORMAL, 60.0, 12, true, false),
            makeSet(20L, "Jalón al pecho", SetType.NORMAL, 55.0, 10, true, false),
            makeSet(20L, "Remo en polea sentado", SetType.NORMAL, 50.0, 10, true, false)
        )

        val report = MuscleVolumeCalculator.compute(
            listOf(session), sets, catalog, emptyMap(),
            MuscleVolumeCalculator.TimeRange.DAYS_7, NOW
        )

        assertEquals(1.0, report.effectiveSetsByMuscle[MuscleGroup.ABDUCTORS]!!, 0.0001)
        assertEquals(1.0, report.effectiveSetsByMuscle[MuscleGroup.TRAPS]!!, 0.0001)
        assertEquals(1.5, report.effectiveSetsByMuscle[MuscleGroup.LATS]!!, 0.0001)
        assertEquals(2.0, report.effectiveSetsByMuscle[MuscleGroup.UPPER_BACK]!!, 0.0001)
    }

    private fun makeSession(id: Long, ts: Long): WorkoutSessionEntity =
        WorkoutSessionEntity().apply {
            this.id = id
            this.startTimestamp = ts
            this.updatedAt = ts
            this.isFinished = true
            this.isDeleted = false
        }

    private fun makeSet(
        sessionId: Long, name: String, type: SetType,
        weightKg: Double, reps: Int, completed: Boolean, deleted: Boolean
    ): SetLogEntity = SetLogEntity().apply {
        this.sessionId = sessionId
        this.exerciseName = name
        this.setType = type.name
        this.weightKg = weightKg
        this.reps = reps
        this.isCompleted = completed
        this.isDeleted = deleted
    }
}
