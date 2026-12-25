package com.gymcore.app.util;

import android.app.Application;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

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

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class BackupManager {
    public static final int SCHEMA_VERSION = 5;
    private static final String CSV_HEADER =
            "fecha,rutina,ejercicio,serie,tipo_serie,peso_kg,repeticiones,volumen_kg,notas";
    private static final String MEALS_CSV_HEADER =
            "fecha,comida,alimento,calorias,proteina_g,carbohidratos_g,grasas_g";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private final Application application;
    private final GymRepository repository;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public BackupManager(Application application) {
        this.application = application;
        repository = new GymRepository(application);
    }

    public void exportJson(Uri destination, ResultListener listener) {
        EXECUTOR.execute(() -> {
            try {
                GymRepository.BackupSnapshot snapshot = repository.getBackupSnapshot();
                Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMuscles =
                        CustomExerciseMuscleStore.loadAll(application);
                try (OutputStream stream = openOutput(destination);
                     BufferedWriter writer = new BufferedWriter(
                             new OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                    writer.write(serializeJson(snapshot, customMuscles));
                }
                postResult(listener, new Summary(
                        snapshot.routines.size(), snapshot.sessions.size(),
                        snapshot.meals.size(), snapshot.bodyMeasurements.size()), null);
            } catch (Exception exception) {
                postResult(listener, null, exception);
            }
        });
    }

    public void exportCsv(Uri destination, ResultListener listener) {
        EXECUTOR.execute(() -> {
            try {
                GymRepository.BackupSnapshot snapshot = repository.getBackupSnapshot();
                try (OutputStream stream = openOutput(destination);
                     BufferedWriter writer = new BufferedWriter(
                             new OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                    writer.write(serializeCsv(snapshot));
                }
                postResult(listener, new Summary(
                        snapshot.routines.size(), snapshot.sessions.size(),
                        snapshot.meals.size(), snapshot.bodyMeasurements.size()), null);
            } catch (Exception exception) {
                postResult(listener, null, exception);
            }
        });
    }

    public void importJson(Uri source, ResultListener listener) {
        EXECUTOR.execute(() -> {
            try (InputStream stream = openInput(source);
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                StringBuilder json = new StringBuilder();
                char[] buffer = new char[4096];
                int count;
                while ((count = reader.read(buffer)) != -1) {
                    json.append(buffer, 0, count);
                }
                GymRepository.BackupSnapshot backup = parseJson(json.toString());
                repository.importBackup(backup);
                CustomExerciseMuscleStore.mergeAll(
                        application, parseCustomExerciseMuscles(json.toString()));
                postResult(listener, new Summary(
                        backup.routines.size(), backup.sessions.size(),
                        backup.meals.size(), backup.bodyMeasurements.size()), null);
            } catch (Exception exception) {
                postResult(listener, null, exception);
            }
        });
    }

    public static String serializeJson(GymRepository.BackupSnapshot snapshot) throws JSONException {
        return serializeJson(snapshot, null);
    }

    public static String serializeJson(
            GymRepository.BackupSnapshot snapshot,
            Map<String, CustomExerciseMuscleStore.MuscleAssignment> customExerciseMuscles
    ) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("exportedAt", System.currentTimeMillis());
        JSONArray routines = new JSONArray();
        for (RoutineEntity routine : snapshot.routines) {
            JSONObject item = new JSONObject();
            item.put("uuid", routine.uuid);
            item.put("updatedAt", routine.updatedAt);
            item.put("name", routine.name);
            item.put("notes", nullable(routine.notes));
            JSONArray exercises = new JSONArray();
            if (routine.exerciseNames != null && !routine.exerciseNames.trim().isEmpty()) {
                for (String exercise : routine.exerciseNames.split(",")) {
                    String clean = exercise.trim();
                    if (!clean.isEmpty()) {
                        exercises.put(clean);
                    }
                }
            }
            item.put("exercises", exercises);
            item.put("exerciseConfigsJson", text(routine.exerciseConfigsJson));
            item.put("category", text(routine.category));
            item.put("scheduledOrCreatedAt", routine.scheduledOrCreatedAt);
            item.put("isDeleted", routine.isDeleted);
            routines.put(item);
        }
        root.put("routines", routines);

        JSONArray sessions = new JSONArray();
        for (WorkoutSessionEntity session : snapshot.sessions) {
            JSONObject item = new JSONObject();
            item.put("uuid", session.uuid);
            item.put("updatedAt", session.updatedAt);
            item.put("routineUuid", nullable(session.routineUuid));
            item.put("sessionName", nullable(session.sessionName));
            item.put("category", text(session.category));
            item.put("startTimestamp", nullable(session.startTimestamp));
            item.put("durationSeconds", session.durationSeconds);
            item.put("isFinished", session.isFinished);
            item.put("isDeleted", session.isDeleted);
            sessions.put(item);
        }
        root.put("sessions", sessions);

        JSONArray sets = new JSONArray();
        for (SetLogEntity set : snapshot.sets) {
            JSONObject item = new JSONObject();
            item.put("uuid", set.uuid);
            item.put("updatedAt", set.updatedAt);
            item.put("sessionUuid", set.sessionUuid);
            item.put("exerciseName", set.exerciseName);
            item.put("setNumber", set.setNumber);
            item.put("setType", set.setType);
            item.put("weightKg", set.weightKg);
            item.put("reps", set.reps);
            item.put("notes", set.notes);
            item.put("isCompleted", set.isCompleted);
            item.put("isDeleted", set.isDeleted);
            sets.put(item);
        }
        root.put("sets", sets);

        JSONArray meals = new JSONArray();
        if (snapshot.meals != null) {
            for (MealLogEntity meal : snapshot.meals) {
                JSONObject item = new JSONObject();
                item.put("uuid", meal.uuid);
                item.put("updatedAt", meal.updatedAt);
                item.put("dateEpochMillis", meal.dateEpochMillis);
                item.put("mealType", meal.mealType);
                item.put("foodName", meal.foodName);
                item.put("calories", meal.calories);
                item.put("proteinGrams", meal.proteinGrams);
                item.put("carbsGrams", meal.carbsGrams);
                item.put("fatGrams", meal.fatGrams);
                item.put("mealTag", text(meal.mealTag));
                item.put("isDeleted", meal.isDeleted);
                meals.put(item);
            }
        }
        root.put("meals", meals);

        JSONArray mealGroups = new JSONArray();
        if (snapshot.mealGroups != null) {
            for (MealGroupEntity group : snapshot.mealGroups) {
                JSONObject item = new JSONObject();
                item.put("uuid", group.uuid);
                item.put("name", group.name);
                item.put("sortOrder", group.sortOrder);
                item.put("updatedAt", group.updatedAt);
                item.put("isDeleted", group.isDeleted);
                mealGroups.put(item);
            }
        }
        root.put("mealGroups", mealGroups);

        JSONArray bodyMeasurements = new JSONArray();
        if (snapshot.bodyMeasurements != null) {
            for (BodyMeasurementEntity bm : snapshot.bodyMeasurements) {
                JSONObject item = new JSONObject();
                item.put("uuid", bm.uuid);
                item.put("dateEpochMillis", bm.dateEpochMillis);
                item.put("weightKg", nullable(bm.weightKg));
                item.put("neckCm", nullable(bm.neckCm));
                item.put("waistCm", nullable(bm.waistCm));
                item.put("chestCm", nullable(bm.chestCm));
                item.put("hipCm", nullable(bm.hipCm));
                item.put("armCm", nullable(bm.armCm));
                item.put("leftArmCm", nullable(bm.leftArmCm));
                item.put("rightArmCm", nullable(bm.rightArmCm));
                item.put("leftForearmCm", nullable(bm.leftForearmCm));
                item.put("rightForearmCm", nullable(bm.rightForearmCm));
                item.put("thighCm", nullable(bm.thighCm));
                item.put("leftThighCm", nullable(bm.leftThighCm));
                item.put("rightThighCm", nullable(bm.rightThighCm));
                item.put("leftCalfCm", nullable(bm.leftCalfCm));
                item.put("rightCalfCm", nullable(bm.rightCalfCm));
                item.put("bodyFatPercent", nullable(bm.bodyFatPercent));
                item.put("navyBodyFatPercent", nullable(bm.navyBodyFatPercent));
                item.put("classicBodyFatPercent", nullable(bm.classicBodyFatPercent));
                item.put("notes", text(bm.notes));
                item.put("updatedAt", bm.updatedAt);
                item.put("isDeleted", bm.isDeleted);
                bodyMeasurements.put(item);
            }
        }
        root.put("bodyMeasurements", bodyMeasurements);
        if (customExerciseMuscles != null && !customExerciseMuscles.isEmpty()) {
            root.put("customExerciseMuscles",
                    new JSONObject(CustomExerciseMuscleStore.toJson(customExerciseMuscles)));
        }
        return root.toString(2);
    }

    public static GymRepository.BackupSnapshot parseJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        int version = root.getInt("schemaVersion");
        if (version < 1 || version > SCHEMA_VERSION) {
            throw new JSONException("Versión de respaldo no compatible: " + version);
        }
        JSONArray routineItems = root.getJSONArray("routines");
        JSONArray sessionItems = root.getJSONArray("sessions");
        JSONArray setItems = root.getJSONArray("sets");
        List<RoutineEntity> routines = new ArrayList<>();
        for (int i = 0; i < routineItems.length(); i++) {
            JSONObject item = routineItems.getJSONObject(i);
            RoutineEntity routine = new RoutineEntity();
            routine.uuid = requiredString(item, "uuid");
            routine.updatedAt = item.getLong("updatedAt");
            routine.name = requiredString(item, "name");
            routine.notes = nullableString(item, "notes");
            JSONArray exercises = item.getJSONArray("exercises");
            List<String> names = new ArrayList<>();
            for (int exerciseIndex = 0; exerciseIndex < exercises.length(); exerciseIndex++) {
                names.add(exercises.getString(exerciseIndex));
            }
            routine.exerciseNames = String.join(", ", names);
            routine.exerciseConfigsJson = item.optString("exerciseConfigsJson", "");
            routine.category = RoutineCategory.fromRaw(item.optString("category", "")).getStorageValue();
            routine.scheduledOrCreatedAt = item.optLong("scheduledOrCreatedAt", routine.updatedAt);
            routine.isDeleted = item.optBoolean("isDeleted", false);
            routines.add(routine);
        }

        List<WorkoutSessionEntity> sessions = new ArrayList<>();
        for (int i = 0; i < sessionItems.length(); i++) {
            JSONObject item = sessionItems.getJSONObject(i);
            WorkoutSessionEntity session = new WorkoutSessionEntity();
            session.uuid = requiredString(item, "uuid");
            session.updatedAt = item.getLong("updatedAt");
            session.routineUuid = nullableString(item, "routineUuid");
            session.sessionName = nullableString(item, "sessionName");
            session.category = RoutineCategory.fromRaw(item.optString("category", "")).getStorageValue();
            session.startTimestamp = nullableLong(item, "startTimestamp");
            session.durationSeconds = item.optLong("durationSeconds", 0L);
            session.isFinished = item.optBoolean("isFinished", false);
            session.isDeleted = item.optBoolean("isDeleted", false);
            sessions.add(session);
        }

        List<SetLogEntity> sets = new ArrayList<>();
        for (int i = 0; i < setItems.length(); i++) {
            JSONObject item = setItems.getJSONObject(i);
            SetLogEntity set = new SetLogEntity();
            set.uuid = requiredString(item, "uuid");
            set.updatedAt = item.getLong("updatedAt");
            set.sessionUuid = requiredString(item, "sessionUuid");
            set.exerciseName = requiredString(item, "exerciseName");
            set.setNumber = item.getInt("setNumber");
            set.setType = requiredString(item, "setType");
            set.weightKg = item.getDouble("weightKg");
            set.reps = item.getInt("reps");
            set.notes = item.optString("notes", "");
            set.isCompleted = item.optBoolean("isCompleted", true);
            set.isDeleted = item.optBoolean("isDeleted", false);
            sets.add(set);
        }

        // Retrocompatible con respaldos v1 que no incluyen el arreglo "meals"
        List<MealLogEntity> meals = new ArrayList<>();
        JSONArray mealItems = root.optJSONArray("meals");
        if (mealItems != null) {
            for (int i = 0; i < mealItems.length(); i++) {
                JSONObject item = mealItems.getJSONObject(i);
                MealLogEntity meal = new MealLogEntity();
                meal.uuid = requiredString(item, "uuid");
                meal.updatedAt = item.getLong("updatedAt");
                meal.dateEpochMillis = item.getLong("dateEpochMillis");
                String rawMealType = requiredString(item, "mealType").trim();
                try {
                    meal.mealType = MealType.valueOf(rawMealType.toUpperCase(Locale.US)).name();
                } catch (IllegalArgumentException ignored) {
                    meal.mealType = rawMealType;
                }
                meal.foodName = requiredString(item, "foodName");
                meal.calories = nonNegativeDouble(item, "calories");
                meal.proteinGrams = nonNegativeDouble(item, "proteinGrams");
                meal.carbsGrams = nonNegativeDouble(item, "carbsGrams");
                meal.fatGrams = nonNegativeDouble(item, "fatGrams");
                meal.mealTag = MealTag.fromRaw(item.optString("mealTag", "")).getStorageKey();
                meal.isDeleted = item.optBoolean("isDeleted", false);
                meals.add(meal);
            }
        }

        List<MealGroupEntity> mealGroups = new ArrayList<>();
        JSONArray groupItems = root.optJSONArray("mealGroups");
        if (groupItems != null) {
            for (int i = 0; i < groupItems.length(); i++) {
                JSONObject item = groupItems.getJSONObject(i);
                MealGroupEntity group = new MealGroupEntity();
                group.uuid = requiredString(item, "uuid");
                group.name = requiredString(item, "name");
                group.sortOrder = item.optInt("sortOrder", i);
                group.updatedAt = item.optLong("updatedAt", System.currentTimeMillis());
                group.isDeleted = item.optBoolean("isDeleted", false);
                mealGroups.add(group);
            }
        }
        List<BodyMeasurementEntity> bodyMeasurements = new ArrayList<>();
        JSONArray bmItems = root.optJSONArray("bodyMeasurements");
        if (bmItems != null) {
            for (int i = 0; i < bmItems.length(); i++) {
                JSONObject item = bmItems.getJSONObject(i);
                BodyMeasurementEntity bm = new BodyMeasurementEntity();
                bm.uuid = requiredString(item, "uuid");
                bm.dateEpochMillis = item.getLong("dateEpochMillis");
                bm.weightKg = nullablePositiveDouble(item, "weightKg");
                bm.neckCm = nullablePositiveDouble(item, "neckCm");
                bm.waistCm = nullablePositiveDouble(item, "waistCm");
                bm.chestCm = nullablePositiveDouble(item, "chestCm");
                bm.hipCm = nullablePositiveDouble(item, "hipCm");
                bm.armCm = nullablePositiveDouble(item, "armCm");
                bm.leftArmCm = nullablePositiveDouble(item, "leftArmCm");
                bm.rightArmCm = nullablePositiveDouble(item, "rightArmCm");
                bm.leftForearmCm = nullablePositiveDouble(item, "leftForearmCm");
                bm.rightForearmCm = nullablePositiveDouble(item, "rightForearmCm");
                bm.thighCm = nullablePositiveDouble(item, "thighCm");
                bm.leftThighCm = nullablePositiveDouble(item, "leftThighCm");
                bm.rightThighCm = nullablePositiveDouble(item, "rightThighCm");
                bm.leftCalfCm = nullablePositiveDouble(item, "leftCalfCm");
                bm.rightCalfCm = nullablePositiveDouble(item, "rightCalfCm");
                bm.bodyFatPercent = nullableBodyFatDouble(item, "bodyFatPercent");
                bm.navyBodyFatPercent = nullableBodyFatDouble(item, "navyBodyFatPercent");
                bm.classicBodyFatPercent = nullableBodyFatDouble(item, "classicBodyFatPercent");
                bm.notes = item.optString("notes", "");
                bm.updatedAt = item.optLong("updatedAt", bm.dateEpochMillis);
                bm.isDeleted = item.optBoolean("isDeleted", false);
                if (bm.isDeleted || bm.hasAnyMeasurement()) {
                    bodyMeasurements.add(bm);
                }
            }
        }
        return new GymRepository.BackupSnapshot(
                routines, sessions, sets, meals, mealGroups, bodyMeasurements);
    }

    public static Map<String, CustomExerciseMuscleStore.MuscleAssignment> parseCustomExerciseMuscles(
            String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONObject mapObj = root.optJSONObject("customExerciseMuscles");
            if (mapObj == null) {
                return java.util.Collections.emptyMap();
            }
            return CustomExerciseMuscleStore.parseJson(mapObj.toString());
        } catch (JSONException ignored) {
            return java.util.Collections.emptyMap();
        }
    }

    public static String serializeCsv(GymRepository.BackupSnapshot snapshot) {
        Map<String, RoutineEntity> routinesByUuid = new HashMap<>();
        for (RoutineEntity routine : snapshot.routines) {
            routinesByUuid.put(routine.uuid, routine);
        }
        Map<String, WorkoutSessionEntity> sessionsByUuid = new HashMap<>();
        Map<String, String> sessionNames = new HashMap<>();
        for (WorkoutSessionEntity session : snapshot.sessions) {
            sessionsByUuid.put(session.uuid, session);
            RoutineEntity routine = routinesByUuid.get(session.routineUuid);
            sessionNames.put(session.uuid, routine == null
                    ? text(session.sessionName) : text(routine.name));
        }
        StringBuilder csv = new StringBuilder(CSV_HEADER).append('\n');
        for (SetLogEntity set : snapshot.sets) {
            WorkoutSessionEntity session = sessionsByUuid.get(set.sessionUuid);
            if (session == null || session.startTimestamp == null || set.isDeleted || session.isDeleted) {
                continue;
            }
            appendCsvRow(csv, new String[]{
                    formatTimestamp(session.startTimestamp),
                    sessionNames.get(set.sessionUuid),
                    set.exerciseName,
                    Integer.toString(set.setNumber),
                    set.setType,
                    Double.toString(set.weightKg),
                    Integer.toString(set.reps),
                    Double.toString(set.weightKg * set.reps),
                    set.notes
            });
        }
        if (snapshot.meals != null) {
            List<MealLogEntity> activeMeals = new ArrayList<>();
            for (MealLogEntity meal : snapshot.meals) {
                if (!meal.isDeleted) {
                    activeMeals.add(meal);
                }
            }
            if (!activeMeals.isEmpty()) {
                csv.append('\n').append(MEALS_CSV_HEADER).append('\n');
                for (MealLogEntity meal : activeMeals) {
                    appendCsvRow(csv, new String[]{
                            formatTimestamp(meal.dateEpochMillis),
                            meal.mealType,
                            meal.foodName,
                            Double.toString(meal.calories),
                            Double.toString(meal.proteinGrams),
                            Double.toString(meal.carbsGrams),
                            Double.toString(meal.fatGrams)
                    });
                }
            }
        }
        return csv.toString();
    }

    public static boolean sameMealSignature(MealLogEntity first, MealLogEntity second) {
        return GymRepository.mealSignature(first).equals(GymRepository.mealSignature(second));
    }

    public static boolean sameBodyMeasurementSignature(BodyMeasurementEntity first,
                                                       BodyMeasurementEntity second) {
        return GymRepository.bodyMeasurementSignature(first)
                .equals(GymRepository.bodyMeasurementSignature(second));
    }

    public static boolean sameRoutineSignature(RoutineEntity first, RoutineEntity second) {
        return GymRepository.routineSignature(first).equals(GymRepository.routineSignature(second));
    }

    public static boolean sameSessionSignature(WorkoutSessionEntity first, WorkoutSessionEntity second) {
        return GymRepository.sessionSignature(first).equals(GymRepository.sessionSignature(second));
    }

    public static boolean sameSetSignature(SetLogEntity first, SetLogEntity second) {
        return GymRepository.setSignature(first).equals(GymRepository.setSignature(second));
    }

    private OutputStream openOutput(Uri uri) throws IOException {
        OutputStream stream = application.getContentResolver().openOutputStream(uri);
        if (stream == null) {
            throw new IOException("No se pudo abrir el archivo de destino.");
        }
        return stream;
    }

    private InputStream openInput(Uri uri) throws IOException {
        InputStream stream = application.getContentResolver().openInputStream(uri);
        if (stream == null) {
            throw new IOException("No se pudo abrir el archivo seleccionado.");
        }
        return stream;
    }

    private void postResult(ResultListener listener, Summary summary, Exception error) {
        mainHandler.post(() -> listener.onComplete(summary, error));
    }

    private static String requiredString(JSONObject object, String key) throws JSONException {
        String value = object.getString(key);
        if (value.trim().isEmpty()) {
            throw new JSONException("El campo '" + key + "' no puede estar vacío.");
        }
        return value;
    }

    private static String nullableString(JSONObject object, String key) {
        return object.isNull(key) ? null : object.optString(key, null);
    }

    private static Long nullableLong(JSONObject object, String key) throws JSONException {
        return object.isNull(key) ? null : object.getLong(key);
    }

    private static double nonNegativeDouble(JSONObject object, String key) throws JSONException {
        double value = object.getDouble(key);
        if (!Double.isFinite(value) || value < 0.0) {
            throw new JSONException("El campo '" + key + "' debe ser un número no negativo.");
        }
        return value;
    }

    private static Double nullablePositiveDouble(JSONObject object, String key) throws JSONException {
        if (!object.has(key) || object.isNull(key)) {
            return null;
        }
        double value = object.getDouble(key);
        if (!Double.isFinite(value) || value <= 0.0 || value >= 1000.0) {
            throw new JSONException("El campo '" + key + "' debe ser un número positivo válido.");
        }
        return value;
    }

    private static Double nullableBodyFatDouble(JSONObject object, String key) throws JSONException {
        if (!object.has(key) || object.isNull(key)) {
            return null;
        }
        double value = object.getDouble(key);
        if (!Double.isFinite(value) || value < 1.0 || value > 75.0) {
            throw new JSONException("El campo '" + key + "' debe estar entre 1 y 75.");
        }
        return value;
    }

    private static Object nullable(Object value) {
        return value == null ? JSONObject.NULL : value;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String formatTimestamp(long timestamp) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(timestamp));
    }

    private static void appendCsvRow(StringBuilder csv, String[] fields) {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                csv.append(',');
            }
            String field = text(fields[i]);
            csv.append('"').append(field.replace("\"", "\"\"")).append('"');
        }
        csv.append('\n');
    }

    public interface ResultListener {
        void onComplete(Summary summary, Exception error);
    }

    public static final class Summary {
        public final int routines;
        public final int sessions;
        public final int meals;
        public final int bodyMeasurements;

        Summary(int routines, int sessions) {
            this(routines, sessions, 0, 0);
        }

        Summary(int routines, int sessions, int meals) {
            this(routines, sessions, meals, 0);
        }

        Summary(int routines, int sessions, int meals, int bodyMeasurements) {
            this.routines = routines;
            this.sessions = sessions;
            this.meals = meals;
            this.bodyMeasurements = bodyMeasurements;
        }
    }
}
