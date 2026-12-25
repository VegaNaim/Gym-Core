package com.gymcore.app.util

import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.MuscleGroup
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {

    @Test
    fun jsonExportAndImportPreserveTrainingRecordsMealsAndStableIdentities() {
        val original = snapshotWithMeals()

        val customMuscles = mapOf(
            "mi press custom" to CustomExerciseMuscleStore.MuscleAssignment(
                "mi press custom",
                "Mi Press Custom",
                MuscleGroup.CHEST,
                listOf(MuscleGroup.TRICEPS)
            )
        )
        val json = BackupManager.serializeJson(original, customMuscles)
        val imported = BackupManager.parseJson(json)
        val importedAgain = BackupManager.parseJson(json)
        val importedCustomMuscles = BackupManager.parseCustomExerciseMuscles(json)

        val routineWithNewUuid = RoutineEntity().apply {
            name = imported.routines[0].name
            exerciseNames = imported.routines[0].exerciseNames
            uuid = "restored-routine-uuid"
        }

        val sessionWithNewUuid = WorkoutSessionEntity().apply {
            routineUuid = imported.sessions[0].routineUuid
            sessionName = imported.sessions[0].sessionName
            startTimestamp = imported.sessions[0].startTimestamp
            uuid = "restored-session-uuid"
        }

        val setWithNewUuid = SetLogEntity().apply {
            sessionUuid = imported.sets[0].sessionUuid
            exerciseName = imported.sets[0].exerciseName
            setNumber = imported.sets[0].setNumber
            uuid = "restored-set-uuid"
        }

        val mealWithNewUuid = MealLogEntity().apply {
            dateEpochMillis = imported.meals[0].dateEpochMillis
            mealType = imported.meals[0].mealType
            foodName = imported.meals[0].foodName
            calories = imported.meals[0].calories
            uuid = "restored-meal-uuid"
        }

        assertEquals(1, imported.routines.size)
        assertEquals(1, imported.sessions.size)
        assertEquals(1, imported.sets.size)
        assertEquals(1, imported.meals.size)

        assertEquals("routine-uuid", imported.routines[0].uuid)
        assertEquals(1234L, imported.routines[0].updatedAt)
        assertEquals("Fuerza", imported.routines[0].category)
        assertEquals(1_700_000_100_000L, imported.routines[0].scheduledOrCreatedAt)
        assertEquals("Press, \"inclinado\"", imported.routines[0].exerciseNames)
        assertEquals("Fuerza", imported.sessions[0].category)
        assertEquals("set-uuid", imported.sets[0].uuid)
        assertEquals("DROPSET", imported.sets[0].setType)
        assertEquals(72.5, imported.sets[0].weightKg, 0.0001)
        assertEquals("Última serie, \"fuerte\"", imported.sets[0].notes)

        val importedMeal = imported.meals[0]
        assertEquals("meal-uuid", importedMeal.uuid)
        assertEquals(4567L, importedMeal.updatedAt)
        assertEquals(1_700_000_500_000L, importedMeal.dateEpochMillis)
        assertEquals(MealType.COMIDA.name, importedMeal.mealType)
        assertEquals(MealTag.HIGH_PROTEIN.storageKey, importedMeal.mealTag)
        assertEquals("Pollo, arroz y \"aguacate\"", importedMeal.foodName)
        assertEquals(645.0, importedMeal.calories, 0.001)
        assertEquals(52.5, importedMeal.proteinGrams, 0.001)
        assertEquals(58.0, importedMeal.carbsGrams, 0.001)
        assertEquals(19.5, importedMeal.fatGrams, 0.001)
        assertEquals(1, imported.mealGroups.size)
        assertEquals("Pre-entreno", imported.mealGroups[0].name)
        assertEquals(1, imported.bodyMeasurements.size)

        val importedBm = imported.bodyMeasurements[0]
        assertEquals("bm-uuid", importedBm.uuid)
        assertEquals(79.5, importedBm.weightKg!!, 0.001)
        assertEquals(39.0, importedBm.neckCm!!, 0.001)
        assertEquals(83.0, importedBm.waistCm!!, 0.001)
        assertEquals(38.2, importedBm.leftArmCm!!, 0.001)
        assertEquals(38.6, importedBm.rightArmCm!!, 0.001)
        assertEquals(30.1, importedBm.leftForearmCm!!, 0.001)
        assertEquals(30.4, importedBm.rightForearmCm!!, 0.001)
        assertEquals(58.0, importedBm.leftThighCm!!, 0.001)
        assertEquals(58.5, importedBm.rightThighCm!!, 0.001)
        assertEquals(37.5, importedBm.leftCalfCm!!, 0.001)
        assertEquals(37.8, importedBm.rightCalfCm!!, 0.001)
        assertEquals(15.2, importedBm.bodyFatPercent!!, 0.001)
        assertEquals(15.9, importedBm.navyBodyFatPercent!!, 0.001)
        assertEquals(17.1, importedBm.classicBodyFatPercent!!, 0.001)
        assertEquals("En ayunas", importedBm.notes)
        assertEquals(5, JSONObject(json).getInt("schemaVersion"))
        assertTrue(importedCustomMuscles.containsKey("mi press custom"))
        assertEquals(MuscleGroup.CHEST, importedCustomMuscles["mi press custom"]!!.primary)
        assertEquals(listOf(MuscleGroup.TRICEPS), importedCustomMuscles["mi press custom"]!!.secondary)

        val bmWithNewUuid = BodyMeasurementEntity().apply {
            uuid = "restored-bm-uuid"
            dateEpochMillis = importedBm.dateEpochMillis
            weightKg = importedBm.weightKg
            neckCm = importedBm.neckCm
            waistCm = importedBm.waistCm
            leftArmCm = importedBm.leftArmCm
            rightArmCm = importedBm.rightArmCm
            leftForearmCm = importedBm.leftForearmCm
            rightForearmCm = importedBm.rightForearmCm
            leftThighCm = importedBm.leftThighCm
            rightThighCm = importedBm.rightThighCm
            leftCalfCm = importedBm.leftCalfCm
            rightCalfCm = importedBm.rightCalfCm
            bodyFatPercent = importedBm.bodyFatPercent
            navyBodyFatPercent = importedBm.navyBodyFatPercent
            classicBodyFatPercent = importedBm.classicBodyFatPercent
        }

        assertTrue(
            BackupManager.sameBodyMeasurementSignature(
                importedBm, importedAgain.bodyMeasurements[0]
            )
        )
        assertTrue(BackupManager.sameBodyMeasurementSignature(importedBm, bmWithNewUuid))

        assertTrue(
            BackupManager.sameRoutineSignature(
                imported.routines[0], importedAgain.routines[0]
            )
        )
        assertTrue(BackupManager.sameRoutineSignature(imported.routines[0], routineWithNewUuid))
        assertTrue(
            BackupManager.sameSessionSignature(
                imported.sessions[0], importedAgain.sessions[0]
            )
        )
        assertTrue(BackupManager.sameSessionSignature(imported.sessions[0], sessionWithNewUuid))
        assertTrue(
            BackupManager.sameSetSignature(
                imported.sets[0], importedAgain.sets[0]
            )
        )
        assertTrue(BackupManager.sameSetSignature(imported.sets[0], setWithNewUuid))
        assertTrue(
            BackupManager.sameMealSignature(
                imported.meals[0], importedAgain.meals[0]
            )
        )
        assertTrue(BackupManager.sameMealSignature(imported.meals[0], mealWithNewUuid))
    }

    @Test
    fun parsesLegacyV1BackupWithoutMealsKeyBackwardCompatibly() {
        val currentJson = BackupManager.serializeJson(snapshotWithMeals())
        val legacyRoot = JSONObject(currentJson).apply {
            put("schemaVersion", 1)
            remove("meals")
            remove("mealGroups")
            remove("bodyMeasurements")
        }

        val imported = BackupManager.parseJson(legacyRoot.toString())
        assertEquals(1, imported.routines.size)
        assertEquals(1, imported.sessions.size)
        assertEquals(1, imported.sets.size)
        assertTrue(imported.meals.isEmpty())
        assertTrue(imported.bodyMeasurements.isEmpty())
    }

    @Test
    fun parsesLegacyV3BackupWithoutBodyMeasurementsBackwardCompatibly() {
        val currentJson = BackupManager.serializeJson(snapshotWithMeals())
        val legacyRoot = JSONObject(currentJson).apply {
            put("schemaVersion", 3)
            remove("bodyMeasurements")
        }

        val imported = BackupManager.parseJson(legacyRoot.toString())
        assertEquals(1, imported.routines.size)
        assertEquals(1, imported.meals.size)
        assertEquals(1, imported.mealGroups.size)
        assertTrue(imported.bodyMeasurements.isEmpty())
    }

    @Test
    fun csvUsesStandardColumnsEscapesQuotesAndIncludesMealsSection() {
        val csv = BackupManager.serializeCsv(snapshotWithMeals())

        assertTrue(
            csv.startsWith(
                "fecha,rutina,ejercicio,serie,tipo_serie,peso_kg,repeticiones,volumen_kg,notas\n"
            )
        )
        assertTrue(csv.contains("\"Press, \"\"inclinado\"\"\""))
        assertTrue(csv.contains("\"Última serie, \"\"fuerte\"\"\""))
        assertTrue(csv.contains("\"72.5\",\"8\",\"580.0\""))
        assertTrue(csv.contains("fecha,comida,alimento,calorias,proteina_g,carbohidratos_g,grasas_g\n"))
        assertTrue(
            csv.contains("\"COMIDA\",\"Pollo, arroz y \"\"aguacate\"\"\",\"645.0\",\"52.5\",\"58.0\",\"19.5\"")
        )
    }

    companion object {
        private fun snapshotWithMeals(): GymRepository.BackupSnapshot {
            val routine = RoutineEntity().apply {
                uuid = "routine-uuid"
                updatedAt = 1234L
                name = "Torso"
                notes = "Rutina semanal"
                category = RoutineCategory.FUERZA.storageValue
                scheduledOrCreatedAt = 1_700_000_100_000L
                exerciseNames = "Press, \"inclinado\""
            }

            val session = WorkoutSessionEntity().apply {
                uuid = "session-uuid"
                routineUuid = routine.uuid
                sessionName = "Torso"
                category = RoutineCategory.FUERZA.storageValue
                startTimestamp = 1_700_000_000_000L
                updatedAt = 2345L
                isFinished = true
            }

            val set = SetLogEntity().apply {
                uuid = "set-uuid"
                sessionUuid = session.uuid
                exerciseName = "Press, \"inclinado\""
                setNumber = 3
                setType = "DROPSET"
                weightKg = 72.5
                reps = 8
                notes = "Última serie, \"fuerte\""
                updatedAt = 3456L
                isCompleted = true
            }

            val meal = MealLogEntity().apply {
                uuid = "meal-uuid"
                dateEpochMillis = 1_700_000_500_000L
                mealType = MealType.COMIDA.name
                mealTag = MealTag.HIGH_PROTEIN.storageKey
                foodName = "Pollo, arroz y \"aguacate\""
                calories = 645.0
                proteinGrams = 52.5
                carbsGrams = 58.0
                fatGrams = 19.5
                updatedAt = 4567L
                isDeleted = false
            }

            val customGroup = MealGroupEntity().apply {
                uuid = "group-pre-uuid"
                name = "Pre-entreno"
                sortOrder = 4
                updatedAt = 5678L
                isDeleted = false
            }

            val bm = BodyMeasurementEntity().apply {
                uuid = "bm-uuid"
                dateEpochMillis = 1_700_000_800_000L
                weightKg = 79.5
                neckCm = 39.0
                waistCm = 83.0
                leftArmCm = 38.2
                rightArmCm = 38.6
                leftForearmCm = 30.1
                rightForearmCm = 30.4
                leftThighCm = 58.0
                rightThighCm = 58.5
                leftCalfCm = 37.5
                rightCalfCm = 37.8
                bodyFatPercent = 15.2
                navyBodyFatPercent = 15.9
                classicBodyFatPercent = 17.1
                notes = "En ayunas"
                updatedAt = 6789L
                isDeleted = false
            }

            return GymRepository.BackupSnapshot(
                listOf(routine),
                listOf(session),
                listOf(set),
                listOf(meal),
                listOf(customGroup),
                listOf(bm)
            )
        }
    }
}
