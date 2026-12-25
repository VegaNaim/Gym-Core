package com.gymcore.app.util;

import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealGroupEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.MuscleGroup;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class BackupManagerTest {

    @Test
    public void jsonExportAndImportPreserveTrainingRecordsMealsAndStableIdentities() throws Exception {
        GymRepository.BackupSnapshot original = snapshotWithMeals();

        Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMuscles = Collections.singletonMap(
                "mi press custom",
                new CustomExerciseMuscleStore.MuscleAssignment(
                        "mi press custom", "Mi Press Custom",
                        MuscleGroup.CHEST, Collections.singletonList(MuscleGroup.TRICEPS)));
        String json = BackupManager.serializeJson(original, customMuscles);
        GymRepository.BackupSnapshot imported = BackupManager.parseJson(json);
        GymRepository.BackupSnapshot importedAgain = BackupManager.parseJson(json);
        Map<String, CustomExerciseMuscleStore.MuscleAssignment> importedCustomMuscles =
                BackupManager.parseCustomExerciseMuscles(json);

        RoutineEntity routineWithNewUuid = new RoutineEntity();
        routineWithNewUuid.name = imported.routines.get(0).name;
        routineWithNewUuid.exerciseNames = imported.routines.get(0).exerciseNames;
        routineWithNewUuid.uuid = "restored-routine-uuid";

        WorkoutSessionEntity sessionWithNewUuid = new WorkoutSessionEntity();
        sessionWithNewUuid.routineUuid = imported.sessions.get(0).routineUuid;
        sessionWithNewUuid.sessionName = imported.sessions.get(0).sessionName;
        sessionWithNewUuid.startTimestamp = imported.sessions.get(0).startTimestamp;
        sessionWithNewUuid.uuid = "restored-session-uuid";

        SetLogEntity setWithNewUuid = new SetLogEntity();
        setWithNewUuid.sessionUuid = imported.sets.get(0).sessionUuid;
        setWithNewUuid.exerciseName = imported.sets.get(0).exerciseName;
        setWithNewUuid.setNumber = imported.sets.get(0).setNumber;
        setWithNewUuid.uuid = "restored-set-uuid";

        MealLogEntity mealWithNewUuid = new MealLogEntity();
        mealWithNewUuid.dateEpochMillis = imported.meals.get(0).dateEpochMillis;
        mealWithNewUuid.mealType = imported.meals.get(0).mealType;
        mealWithNewUuid.foodName = imported.meals.get(0).foodName;
        mealWithNewUuid.calories = imported.meals.get(0).calories;
        mealWithNewUuid.uuid = "restored-meal-uuid";

        assertEquals(1, imported.routines.size());
        assertEquals(1, imported.sessions.size());
        assertEquals(1, imported.sets.size());
        assertEquals(1, imported.meals.size());

        assertEquals("routine-uuid", imported.routines.get(0).uuid);
        assertEquals(1234L, imported.routines.get(0).updatedAt);
        assertEquals("Fuerza", imported.routines.get(0).category);
        assertEquals(1_700_000_100_000L, imported.routines.get(0).scheduledOrCreatedAt);
        assertEquals("Press, \"inclinado\"", imported.routines.get(0).exerciseNames);
        assertEquals("Fuerza", imported.sessions.get(0).category);
        assertEquals("set-uuid", imported.sets.get(0).uuid);
        assertEquals("DROPSET", imported.sets.get(0).setType);
        assertEquals(72.5, imported.sets.get(0).weightKg, 0.0001);
        assertEquals("Última serie, \"fuerte\"", imported.sets.get(0).notes);

        MealLogEntity importedMeal = imported.meals.get(0);
        assertEquals("meal-uuid", importedMeal.uuid);
        assertEquals(4567L, importedMeal.updatedAt);
        assertEquals(1_700_000_500_000L, importedMeal.dateEpochMillis);
        assertEquals(MealType.COMIDA.name(), importedMeal.mealType);
        assertEquals(MealTag.HIGH_PROTEIN.getStorageKey(), importedMeal.mealTag);
        assertEquals("Pollo, arroz y \"aguacate\"", importedMeal.foodName);
        assertEquals(645.0, importedMeal.calories, 0.001);
        assertEquals(52.5, importedMeal.proteinGrams, 0.001);
        assertEquals(58.0, importedMeal.carbsGrams, 0.001);
        assertEquals(19.5, importedMeal.fatGrams, 0.001);
        assertEquals(1, imported.mealGroups.size());
        assertEquals("Pre-entreno", imported.mealGroups.get(0).name);
        assertEquals(1, imported.bodyMeasurements.size());
        BodyMeasurementEntity importedBm = imported.bodyMeasurements.get(0);
        assertEquals("bm-uuid", importedBm.uuid);
        assertEquals(79.5, importedBm.weightKg, 0.001);
        assertEquals(39.0, importedBm.neckCm, 0.001);
        assertEquals(83.0, importedBm.waistCm, 0.001);
        assertEquals(38.2, importedBm.leftArmCm, 0.001);
        assertEquals(38.6, importedBm.rightArmCm, 0.001);
        assertEquals(30.1, importedBm.leftForearmCm, 0.001);
        assertEquals(30.4, importedBm.rightForearmCm, 0.001);
        assertEquals(58.0, importedBm.leftThighCm, 0.001);
        assertEquals(58.5, importedBm.rightThighCm, 0.001);
        assertEquals(37.5, importedBm.leftCalfCm, 0.001);
        assertEquals(37.8, importedBm.rightCalfCm, 0.001);
        assertEquals(15.2, importedBm.bodyFatPercent, 0.001);
        assertEquals(15.9, importedBm.navyBodyFatPercent, 0.001);
        assertEquals(17.1, importedBm.classicBodyFatPercent, 0.001);
        assertEquals("En ayunas", importedBm.notes);
        assertEquals(5, new JSONObject(json).getInt("schemaVersion"));
        assertTrue(importedCustomMuscles.containsKey("mi press custom"));
        assertEquals(MuscleGroup.CHEST, importedCustomMuscles.get("mi press custom").primary);
        assertEquals(Collections.singletonList(MuscleGroup.TRICEPS),
                importedCustomMuscles.get("mi press custom").secondary);

        BodyMeasurementEntity bmWithNewUuid = new BodyMeasurementEntity();
        bmWithNewUuid.uuid = "restored-bm-uuid";
        bmWithNewUuid.dateEpochMillis = importedBm.dateEpochMillis;
        bmWithNewUuid.weightKg = importedBm.weightKg;
        bmWithNewUuid.neckCm = importedBm.neckCm;
        bmWithNewUuid.waistCm = importedBm.waistCm;
        bmWithNewUuid.leftArmCm = importedBm.leftArmCm;
        bmWithNewUuid.rightArmCm = importedBm.rightArmCm;
        bmWithNewUuid.leftForearmCm = importedBm.leftForearmCm;
        bmWithNewUuid.rightForearmCm = importedBm.rightForearmCm;
        bmWithNewUuid.leftThighCm = importedBm.leftThighCm;
        bmWithNewUuid.rightThighCm = importedBm.rightThighCm;
        bmWithNewUuid.leftCalfCm = importedBm.leftCalfCm;
        bmWithNewUuid.rightCalfCm = importedBm.rightCalfCm;
        bmWithNewUuid.bodyFatPercent = importedBm.bodyFatPercent;
        bmWithNewUuid.navyBodyFatPercent = importedBm.navyBodyFatPercent;
        bmWithNewUuid.classicBodyFatPercent = importedBm.classicBodyFatPercent;

        assertTrue(BackupManager.sameBodyMeasurementSignature(
                importedBm, importedAgain.bodyMeasurements.get(0)));
        assertTrue(BackupManager.sameBodyMeasurementSignature(importedBm, bmWithNewUuid));

        assertTrue(BackupManager.sameRoutineSignature(
                imported.routines.get(0), importedAgain.routines.get(0)));
        assertTrue(BackupManager.sameRoutineSignature(
                imported.routines.get(0), routineWithNewUuid));
        assertTrue(BackupManager.sameSessionSignature(
                imported.sessions.get(0), importedAgain.sessions.get(0)));
        assertTrue(BackupManager.sameSessionSignature(
                imported.sessions.get(0), sessionWithNewUuid));
        assertTrue(BackupManager.sameSetSignature(
                imported.sets.get(0), importedAgain.sets.get(0)));
        assertTrue(BackupManager.sameSetSignature(imported.sets.get(0), setWithNewUuid));
        assertTrue(BackupManager.sameMealSignature(
                imported.meals.get(0), importedAgain.meals.get(0)));
        assertTrue(BackupManager.sameMealSignature(imported.meals.get(0), mealWithNewUuid));
    }

    @Test
    public void parsesLegacyV1BackupWithoutMealsKeyBackwardCompatibly() throws Exception {
        String currentJson = BackupManager.serializeJson(snapshotWithMeals());
        JSONObject legacyRoot = new JSONObject(currentJson);
        legacyRoot.put("schemaVersion", 1);
        legacyRoot.remove("meals");
        legacyRoot.remove("mealGroups");
        legacyRoot.remove("bodyMeasurements");

        GymRepository.BackupSnapshot imported = BackupManager.parseJson(legacyRoot.toString());
        assertEquals(1, imported.routines.size());
        assertEquals(1, imported.sessions.size());
        assertEquals(1, imported.sets.size());
        assertTrue(imported.meals.isEmpty());
        assertTrue(imported.bodyMeasurements.isEmpty());
    }

    @Test
    public void parsesLegacyV3BackupWithoutBodyMeasurementsBackwardCompatibly() throws Exception {
        String currentJson = BackupManager.serializeJson(snapshotWithMeals());
        JSONObject legacyRoot = new JSONObject(currentJson);
        legacyRoot.put("schemaVersion", 3);
        legacyRoot.remove("bodyMeasurements");

        GymRepository.BackupSnapshot imported = BackupManager.parseJson(legacyRoot.toString());
        assertEquals(1, imported.routines.size());
        assertEquals(1, imported.meals.size());
        assertEquals(1, imported.mealGroups.size());
        assertTrue(imported.bodyMeasurements.isEmpty());
    }

    @Test
    public void csvUsesStandardColumnsEscapesQuotesAndIncludesMealsSection() {
        String csv = BackupManager.serializeCsv(snapshotWithMeals());

        assertTrue(csv.startsWith(
                "fecha,rutina,ejercicio,serie,tipo_serie,peso_kg,repeticiones,volumen_kg,notas\n"));
        assertTrue(csv.contains("\"Press, \"\"inclinado\"\"\""));
        assertTrue(csv.contains("\"Última serie, \"\"fuerte\"\"\""));
        assertTrue(csv.contains("\"72.5\",\"8\",\"580.0\""));
        assertTrue(csv.contains("fecha,comida,alimento,calorias,proteina_g,carbohidratos_g,grasas_g\n"));
        assertTrue(csv.contains("\"COMIDA\",\"Pollo, arroz y \"\"aguacate\"\"\",\"645.0\",\"52.5\",\"58.0\",\"19.5\""));
    }

    private static GymRepository.BackupSnapshot snapshotWithMeals() {
        RoutineEntity routine = new RoutineEntity();
        routine.uuid = "routine-uuid";
        routine.updatedAt = 1234L;
        routine.name = "Torso";
        routine.notes = "Rutina semanal";
        routine.category = RoutineCategory.FUERZA.getStorageValue();
        routine.scheduledOrCreatedAt = 1_700_000_100_000L;
        routine.exerciseNames = "Press, \"inclinado\"";

        WorkoutSessionEntity session = new WorkoutSessionEntity();
        session.uuid = "session-uuid";
        session.routineUuid = routine.uuid;
        session.sessionName = "Torso";
        session.category = RoutineCategory.FUERZA.getStorageValue();
        session.startTimestamp = 1_700_000_000_000L;
        session.updatedAt = 2345L;
        session.isFinished = true;

        SetLogEntity set = new SetLogEntity();
        set.uuid = "set-uuid";
        set.sessionUuid = session.uuid;
        set.exerciseName = "Press, \"inclinado\"";
        set.setNumber = 3;
        set.setType = "DROPSET";
        set.weightKg = 72.5;
        set.reps = 8;
        set.notes = "Última serie, \"fuerte\"";
        set.updatedAt = 3456L;
        set.isCompleted = true;

        MealLogEntity meal = new MealLogEntity();
        meal.uuid = "meal-uuid";
        meal.dateEpochMillis = 1_700_000_500_000L;
        meal.mealType = MealType.COMIDA.name();
        meal.mealTag = MealTag.HIGH_PROTEIN.getStorageKey();
        meal.foodName = "Pollo, arroz y \"aguacate\"";
        meal.calories = 645.0;
        meal.proteinGrams = 52.5;
        meal.carbsGrams = 58.0;
        meal.fatGrams = 19.5;
        meal.updatedAt = 4567L;
        meal.isDeleted = false;

        MealGroupEntity customGroup = new MealGroupEntity();
        customGroup.uuid = "group-pre-uuid";
        customGroup.name = "Pre-entreno";
        customGroup.sortOrder = 4;
        customGroup.updatedAt = 5678L;
        customGroup.isDeleted = false;

        BodyMeasurementEntity bm = new BodyMeasurementEntity();
        bm.uuid = "bm-uuid";
        bm.dateEpochMillis = 1_700_000_800_000L;
        bm.weightKg = 79.5;
        bm.neckCm = 39.0;
        bm.waistCm = 83.0;
        bm.leftArmCm = 38.2;
        bm.rightArmCm = 38.6;
        bm.leftForearmCm = 30.1;
        bm.rightForearmCm = 30.4;
        bm.leftThighCm = 58.0;
        bm.rightThighCm = 58.5;
        bm.leftCalfCm = 37.5;
        bm.rightCalfCm = 37.8;
        bm.bodyFatPercent = 15.2;
        bm.navyBodyFatPercent = 15.9;
        bm.classicBodyFatPercent = 17.1;
        bm.notes = "En ayunas";
        bm.updatedAt = 6789L;
        bm.isDeleted = false;

        return new GymRepository.BackupSnapshot(
                Collections.singletonList(routine),
                Collections.singletonList(session),
                Arrays.asList(set),
                Collections.singletonList(meal),
                Collections.singletonList(customGroup),
                Collections.singletonList(bm)
        );
    }
}
