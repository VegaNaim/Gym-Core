package com.gymcore.app.data.repository;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.data.local.BodyMeasurementDao;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealGroupDao;
import com.gymcore.app.data.local.MealGroupEntity;
import com.gymcore.app.data.local.MealLogDao;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.RoutineDao;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogDao;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.local.WorkoutSessionDao;
import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.AnalyticsData;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.util.PrCalculator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicReference;

public class GymRepository {
    private final RoutineDao routineDao;
    private final WorkoutSessionDao workoutSessionDao;
    private final SetLogDao setLogDao;
    private final MealLogDao mealLogDao;
    private final MealGroupDao mealGroupDao;
    private final BodyMeasurementDao bodyMeasurementDao;
    private final AppDatabase database;
    private final FirebaseSyncManager syncManager;
    private final ExecutorService writeExecutor = AppDatabase.databaseWriteExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SharedPreferences nutritionPreferences;

    private static final String NUTRITION_PREFERENCES_PREFIX = "nutrition_goals_";
    private static final double DEFAULT_CALORIES_GOAL = 2000;
    private static final double DEFAULT_PROTEIN_GOAL = 150;
    private static final double DEFAULT_CARBS_GOAL = 250;
    private static final double DEFAULT_FAT_GOAL = 70;

    public GymRepository(Application application) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            throw new IllegalStateException("A signed-in Firebase user is required.");
        }
        database = AppDatabase.getInstance(application, currentUser.getUid());
        nutritionPreferences = application.getSharedPreferences(
                NUTRITION_PREFERENCES_PREFIX + currentUser.getUid(), Application.MODE_PRIVATE
        );
        routineDao = database.routineDao();
        workoutSessionDao = database.workoutSessionDao();
        setLogDao = database.setLogDao();
        mealLogDao = database.mealLogDao();
        mealGroupDao = database.mealGroupDao();
        bodyMeasurementDao = database.bodyMeasurementDao();
        syncManager = FirebaseSyncManager.getInstance(application, currentUser.getUid());
        ensureDefaultMealGroups();
    }

    private void ensureDefaultMealGroups() {
        writeExecutor.execute(() -> {
            if (mealGroupDao.countAll() > 0) {
                return;
            }
            long now = System.currentTimeMillis();
            insertDefaultMealGroup(MealType.DESAYUNO.name(), "Desayuno", 0, now);
            insertDefaultMealGroup(MealType.COMIDA.name(), "Comida", 1, now);
            insertDefaultMealGroup(MealType.CENA.name(), "Cena", 2, now);
            insertDefaultMealGroup(MealType.SNACK.name(), "Snack", 3, now);
        });
    }

    private void insertDefaultMealGroup(String uuid, String name, int sortOrder, long now) {
        MealGroupEntity group = new MealGroupEntity();
        group.uuid = uuid;
        group.name = name;
        group.sortOrder = sortOrder;
        group.updatedAt = now;
        group.isDeleted = false;
        mealGroupDao.insertIgnore(group);
    }

    public BackupSnapshot getBackupSnapshot() {
        return new BackupSnapshot(
                routineDao.getAllForSync(),
                workoutSessionDao.getAllForSync(),
                setLogDao.getAllForSync(),
                mealLogDao.getAllForSync(),
                mealGroupDao.getAllForSync(),
                bodyMeasurementDao.getAllForSync()
        );
    }

    public void importBackup(BackupSnapshot backup) {
        database.runInTransaction(() -> {
            List<RoutineEntity> routines = routineDao.getAllForSync();
            List<WorkoutSessionEntity> sessions = workoutSessionDao.getAllForSync();
            List<SetLogEntity> sets = setLogDao.getAllForSync();
            List<MealLogEntity> meals = mealLogDao.getAllForSync();
            Map<String, RoutineEntity> routinesByUuid = new HashMap<>();
            Map<String, RoutineEntity> routinesBySignature = new HashMap<>();
            Map<String, WorkoutSessionEntity> sessionsByUuid = new HashMap<>();
            Map<String, WorkoutSessionEntity> sessionsBySignature = new HashMap<>();
            Map<String, SetLogEntity> setsByUuid = new HashMap<>();
            Map<String, SetLogEntity> setsBySignature = new HashMap<>();
            Map<String, MealLogEntity> mealsByUuid = new HashMap<>();
            Map<String, MealLogEntity> mealsBySignature = new HashMap<>();
            for (RoutineEntity routine : routines) {
                routinesByUuid.put(routine.uuid, routine);
                routinesBySignature.put(routineSignature(routine), routine);
            }
            for (WorkoutSessionEntity session : sessions) {
                sessionsByUuid.put(session.uuid, session);
                sessionsBySignature.put(sessionSignature(session), session);
            }
            for (SetLogEntity set : sets) {
                setsByUuid.put(set.uuid, set);
                setsBySignature.put(setSignature(set), set);
            }
            for (MealLogEntity meal : meals) {
                mealsByUuid.put(meal.uuid, meal);
                mealsBySignature.put(mealSignature(meal), meal);
            }

            for (RoutineEntity incoming : backup.routines) {
                String importedUuid = incoming.uuid;
                RoutineEntity existing = nonEmpty(incoming.uuid) ? routinesByUuid.get(incoming.uuid) : null;
                if (existing == null) {
                    existing = routinesBySignature.get(routineSignature(incoming));
                }
                incoming.isSynced = false;
                if (existing == null) {
                    incoming.id = routineDao.insert(incoming);
                    routinesByUuid.put(incoming.uuid, incoming);
                    routinesBySignature.put(routineSignature(incoming), incoming);
                } else if (existing.updatedAt > incoming.updatedAt) {
                    routinesByUuid.put(importedUuid, existing);
                    routinesByUuid.put(existing.uuid, existing);
                    routinesBySignature.put(routineSignature(existing), existing);
                } else {
                    incoming.id = existing.id;
                    incoming.uuid = existing.uuid;
                    routineDao.updateFromSync(incoming);
                    routinesByUuid.put(importedUuid, incoming);
                    routinesByUuid.put(incoming.uuid, incoming);
                    routinesBySignature.put(routineSignature(incoming), incoming);
                }
            }

            for (WorkoutSessionEntity incoming : backup.sessions) {
                String importedUuid = incoming.uuid;
                RoutineEntity routine = incoming.routineUuid == null
                        ? null : routinesByUuid.get(incoming.routineUuid);
                if (routine != null) {
                    incoming.routineId = routine.id;
                    incoming.routineUuid = routine.uuid;
                } else {
                    incoming.routineId = null;
                }
                WorkoutSessionEntity existing = nonEmpty(incoming.uuid)
                        ? sessionsByUuid.get(incoming.uuid) : null;
                if (existing == null) {
                    existing = sessionsBySignature.get(sessionSignature(incoming));
                }
                incoming.isSynced = false;
                if (existing == null) {
                    incoming.id = workoutSessionDao.insert(incoming);
                    sessionsByUuid.put(incoming.uuid, incoming);
                    sessionsBySignature.put(sessionSignature(incoming), incoming);
                } else if (existing.updatedAt > incoming.updatedAt) {
                    sessionsByUuid.put(importedUuid, existing);
                    sessionsByUuid.put(existing.uuid, existing);
                    sessionsBySignature.put(sessionSignature(existing), existing);
                } else {
                    incoming.id = existing.id;
                    incoming.uuid = existing.uuid;
                    workoutSessionDao.updateFromSync(incoming);
                    sessionsByUuid.put(importedUuid, incoming);
                    sessionsByUuid.put(incoming.uuid, incoming);
                    sessionsBySignature.put(sessionSignature(incoming), incoming);
                }
            }

            for (SetLogEntity incoming : backup.sets) {
                WorkoutSessionEntity session = sessionsByUuid.get(incoming.sessionUuid);
                if (session == null) {
                    throw new IllegalArgumentException("La serie referencia una sesión inexistente.");
                }
                incoming.sessionId = session.id;
                incoming.sessionUuid = session.uuid;
                SetLogEntity existing = nonEmpty(incoming.uuid) ? setsByUuid.get(incoming.uuid) : null;
                if (existing == null) {
                    existing = setsBySignature.get(setSignature(incoming));
                }
                incoming.isSynced = false;
                if (existing == null) {
                    incoming.id = setLogDao.insert(incoming);
                    setsByUuid.put(incoming.uuid, incoming);
                    setsBySignature.put(setSignature(incoming), incoming);
                } else if (existing.updatedAt > incoming.updatedAt) {
                    incoming = existing;
                } else {
                    incoming.id = existing.id;
                    incoming.uuid = existing.uuid;
                    setLogDao.updateFromSync(incoming);
                    setsByUuid.put(incoming.uuid, incoming);
                    setsBySignature.put(setSignature(incoming), incoming);
                }
            }

            if (backup.mealGroups != null && !backup.mealGroups.isEmpty()) {
                Map<String, MealGroupEntity> groupsByUuid = new HashMap<>();
                for (MealGroupEntity existingGroup : mealGroupDao.getAllForSync()) {
                    groupsByUuid.put(existingGroup.uuid, existingGroup);
                }
                for (MealGroupEntity incoming : backup.mealGroups) {
                    if (!nonEmpty(incoming.uuid) || !nonEmpty(incoming.name)) {
                        continue;
                    }
                    MealGroupEntity existing = groupsByUuid.get(incoming.uuid);
                    incoming.isSynced = false;
                    if (existing == null) {
                        incoming.id = mealGroupDao.insertIgnore(incoming);
                        groupsByUuid.put(incoming.uuid, incoming);
                    } else if (incoming.updatedAt >= existing.updatedAt) {
                        incoming.id = existing.id;
                        mealGroupDao.updateFromSync(incoming);
                        groupsByUuid.put(incoming.uuid, incoming);
                    }
                }
            }

            if (backup.meals != null) {
                for (MealLogEntity incoming : backup.meals) {
                    MealLogEntity existing = nonEmpty(incoming.uuid)
                            ? mealsByUuid.get(incoming.uuid) : null;
                    if (existing == null) {
                        existing = mealsBySignature.get(mealSignature(incoming));
                    }
                    incoming.isSynced = false;
                    if (existing == null) {
                        incoming.id = mealLogDao.insert(incoming);
                        mealsByUuid.put(incoming.uuid, incoming);
                        mealsBySignature.put(mealSignature(incoming), incoming);
                    } else if (existing.updatedAt > incoming.updatedAt) {
                        mealsByUuid.put(incoming.uuid, existing);
                        mealsByUuid.put(existing.uuid, existing);
                        mealsBySignature.put(mealSignature(existing), existing);
                    } else {
                        incoming.id = existing.id;
                        incoming.uuid = existing.uuid;
                        mealLogDao.updateFromSync(incoming);
                        mealsByUuid.put(incoming.uuid, incoming);
                        mealsBySignature.put(mealSignature(incoming), incoming);
                    }
                }
            }

            if (backup.bodyMeasurements != null && !backup.bodyMeasurements.isEmpty()) {
                Map<String, BodyMeasurementEntity> bmByUuid = new HashMap<>();
                Map<String, BodyMeasurementEntity> bmBySignature = new HashMap<>();
                for (BodyMeasurementEntity existingBm : bodyMeasurementDao.getAllForSync()) {
                    bmByUuid.put(existingBm.uuid, existingBm);
                    bmBySignature.put(bodyMeasurementSignature(existingBm), existingBm);
                }
                for (BodyMeasurementEntity incoming : backup.bodyMeasurements) {
                    if (incoming == null || incoming.dateEpochMillis <= 0L) {
                        continue;
                    }
                    BodyMeasurementEntity existing = nonEmpty(incoming.uuid)
                            ? bmByUuid.get(incoming.uuid) : null;
                    if (existing == null) {
                        existing = bmBySignature.get(bodyMeasurementSignature(incoming));
                    }
                    incoming.isSynced = false;
                    if (existing == null) {
                        incoming.id = bodyMeasurementDao.insert(incoming);
                        bmByUuid.put(incoming.uuid, incoming);
                        bmBySignature.put(bodyMeasurementSignature(incoming), incoming);
                    } else if (existing.updatedAt > incoming.updatedAt) {
                        bmByUuid.put(incoming.uuid, existing);
                        bmByUuid.put(existing.uuid, existing);
                        bmBySignature.put(bodyMeasurementSignature(existing), existing);
                    } else {
                        incoming.id = existing.id;
                        incoming.uuid = existing.uuid;
                        bodyMeasurementDao.updateFromSync(incoming);
                        bmByUuid.put(incoming.uuid, incoming);
                        bmBySignature.put(bodyMeasurementSignature(incoming), incoming);
                    }
                }
            }
        });
        syncManager.syncAll(null);
    }

    private static boolean nonEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public static String routineSignature(RoutineEntity routine) {
        return normalized(routine.name) + "|" + normalized(routine.exerciseNames);
    }

    public static String sessionSignature(WorkoutSessionEntity session) {
        return normalized(session.routineUuid) + "|" + normalized(session.sessionName)
                + "|" + (session.startTimestamp == null ? "" : session.startTimestamp);
    }

    public static String setSignature(SetLogEntity set) {
        return normalized(set.sessionUuid) + "|" + normalized(set.exerciseName)
                + "|" + set.setNumber;
    }

    public static String mealSignature(MealLogEntity meal) {
        return meal.dateEpochMillis + "|" + normalized(meal.mealType)
                + "|" + normalized(meal.foodName)
                + "|" + Math.round(meal.calories * 10.0);
    }

    public static String bodyMeasurementSignature(BodyMeasurementEntity entity) {
        return entity.dateEpochMillis
                + "|" + roundedTenth(entity.weightKg)
                + "|" + roundedTenth(entity.neckCm)
                + "|" + roundedTenth(entity.waistCm)
                + "|" + roundedTenth(entity.chestCm)
                + "|" + roundedTenth(entity.hipCm)
                + "|" + roundedTenth(entity.armCm)
                + "|" + roundedTenth(entity.leftArmCm)
                + "|" + roundedTenth(entity.rightArmCm)
                + "|" + roundedTenth(entity.leftForearmCm)
                + "|" + roundedTenth(entity.rightForearmCm)
                + "|" + roundedTenth(entity.thighCm)
                + "|" + roundedTenth(entity.leftThighCm)
                + "|" + roundedTenth(entity.rightThighCm)
                + "|" + roundedTenth(entity.leftCalfCm)
                + "|" + roundedTenth(entity.rightCalfCm)
                + "|" + roundedTenth(entity.bodyFatPercent);
    }

    private static String roundedTenth(Double value) {
        return value == null ? "" : Long.toString(Math.round(value * 10.0));
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.US);
    }

    public static final class BackupSnapshot {
        public final List<RoutineEntity> routines;
        public final List<WorkoutSessionEntity> sessions;
        public final List<SetLogEntity> sets;
        public final List<MealLogEntity> meals;
        public final List<MealGroupEntity> mealGroups;
        public final List<BodyMeasurementEntity> bodyMeasurements;

        public BackupSnapshot(List<RoutineEntity> routines, List<WorkoutSessionEntity> sessions,
                              List<SetLogEntity> sets) {
            this(routines, sessions, sets, Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
        }

        public BackupSnapshot(List<RoutineEntity> routines, List<WorkoutSessionEntity> sessions,
                              List<SetLogEntity> sets, List<MealLogEntity> meals) {
            this(routines, sessions, sets, meals,
                    Collections.emptyList(), Collections.emptyList());
        }

        public BackupSnapshot(List<RoutineEntity> routines, List<WorkoutSessionEntity> sessions,
                              List<SetLogEntity> sets, List<MealLogEntity> meals,
                              List<MealGroupEntity> mealGroups) {
            this(routines, sessions, sets, meals, mealGroups, Collections.emptyList());
        }

        public BackupSnapshot(List<RoutineEntity> routines, List<WorkoutSessionEntity> sessions,
                              List<SetLogEntity> sets, List<MealLogEntity> meals,
                              List<MealGroupEntity> mealGroups,
                              List<BodyMeasurementEntity> bodyMeasurements) {
            this.routines = routines == null ? Collections.emptyList() : routines;
            this.sessions = sessions == null ? Collections.emptyList() : sessions;
            this.sets = sets == null ? Collections.emptyList() : sets;
            this.meals = meals == null ? Collections.emptyList() : meals;
            this.mealGroups = mealGroups == null ? Collections.emptyList() : mealGroups;
            this.bodyMeasurements = bodyMeasurements == null ? Collections.emptyList() : bodyMeasurements;
        }
    }

    public LiveData<List<BodyMeasurementEntity>> observeBodyMeasurements() {
        return bodyMeasurementDao.observeActiveAll();
    }

    public LiveData<List<SetLogEntity>> observeAllSetLogs() {
        return setLogDao.observeAll();
    }

    public LiveData<List<MealLogEntity>> observeMealsSince(long sinceEpochMillis) {
        return mealLogDao.observeActiveSince(sinceEpochMillis);
    }

    public static final class BodyMeasurementInput {
        public long dateEpochMillis;
        public Double weightKg;
        public Double neckCm;
        public Double waistCm;
        public Double chestCm;
        public Double hipCm;
        public Double leftArmCm;
        public Double rightArmCm;
        public Double leftForearmCm;
        public Double rightForearmCm;
        public Double leftThighCm;
        public Double rightThighCm;
        public Double leftCalfCm;
        public Double rightCalfCm;
        public Double bodyFatPercent;
        public Double navyBodyFatPercent;
        public Double classicBodyFatPercent;
        public String notes;
    }

    public void addBodyMeasurement(BodyMeasurementInput input) {
        BodyMeasurementEntity entity = new BodyMeasurementEntity();
        entity.dateEpochMillis = input.dateEpochMillis > 0L
                ? input.dateEpochMillis : System.currentTimeMillis();
        entity.weightKg = sanitizePositive(input.weightKg);
        entity.neckCm = sanitizePositive(input.neckCm);
        entity.waistCm = sanitizePositive(input.waistCm);
        entity.chestCm = sanitizePositive(input.chestCm);
        entity.hipCm = sanitizePositive(input.hipCm);
        entity.leftArmCm = sanitizePositive(input.leftArmCm);
        entity.rightArmCm = sanitizePositive(input.rightArmCm);
        entity.armCm = averageOrSingle(entity.leftArmCm, entity.rightArmCm);
        entity.leftForearmCm = sanitizePositive(input.leftForearmCm);
        entity.rightForearmCm = sanitizePositive(input.rightForearmCm);
        entity.leftThighCm = sanitizePositive(input.leftThighCm);
        entity.rightThighCm = sanitizePositive(input.rightThighCm);
        entity.thighCm = averageOrSingle(entity.leftThighCm, entity.rightThighCm);
        entity.leftCalfCm = sanitizePositive(input.leftCalfCm);
        entity.rightCalfCm = sanitizePositive(input.rightCalfCm);
        entity.bodyFatPercent = sanitizeBodyFat(input.bodyFatPercent);
        entity.navyBodyFatPercent = sanitizeBodyFat(input.navyBodyFatPercent);
        entity.classicBodyFatPercent = sanitizeBodyFat(input.classicBodyFatPercent);
        if (!entity.hasAnyMeasurement()) {
            throw new IllegalArgumentException("At least one valid measurement is required.");
        }
        entity.notes = input.notes == null ? "" : input.notes.trim();
        entity.updatedAt = System.currentTimeMillis();
        entity.isSynced = false;
        entity.isDeleted = false;
        writeExecutor.execute(() -> {
            bodyMeasurementDao.insert(entity);
            syncManager.syncAll(null);
        });
    }

    public void updateBodyMeasurement(long id, BodyMeasurementInput input) {
        Double weight = sanitizePositive(input.weightKg);
        Double neck = sanitizePositive(input.neckCm);
        Double waist = sanitizePositive(input.waistCm);
        Double chest = sanitizePositive(input.chestCm);
        Double hip = sanitizePositive(input.hipCm);
        Double leftArm = sanitizePositive(input.leftArmCm);
        Double rightArm = sanitizePositive(input.rightArmCm);
        Double avgArm = averageOrSingle(leftArm, rightArm);
        Double leftForearm = sanitizePositive(input.leftForearmCm);
        Double rightForearm = sanitizePositive(input.rightForearmCm);
        Double leftThigh = sanitizePositive(input.leftThighCm);
        Double rightThigh = sanitizePositive(input.rightThighCm);
        Double avgThigh = averageOrSingle(leftThigh, rightThigh);
        Double leftCalf = sanitizePositive(input.leftCalfCm);
        Double rightCalf = sanitizePositive(input.rightCalfCm);
        Double bf = sanitizeBodyFat(input.bodyFatPercent);
        Double navyBf = sanitizeBodyFat(input.navyBodyFatPercent);
        Double classicBf = sanitizeBodyFat(input.classicBodyFatPercent);

        if (weight == null && neck == null && waist == null && chest == null && hip == null
                && leftArm == null && rightArm == null && leftForearm == null && rightForearm == null
                && leftThigh == null && rightThigh == null && leftCalf == null && rightCalf == null
                && bf == null && navyBf == null && classicBf == null) {
            throw new IllegalArgumentException("At least one valid measurement is required.");
        }
        long safeDate = input.dateEpochMillis > 0L
                ? input.dateEpochMillis : System.currentTimeMillis();
        String cleanNotes = input.notes == null ? "" : input.notes.trim();
        writeExecutor.execute(() -> {
            bodyMeasurementDao.updateFields(
                    id, safeDate, weight, neck, waist, chest, hip,
                    avgArm, leftArm, rightArm, leftForearm, rightForearm,
                    avgThigh, leftThigh, rightThigh, leftCalf, rightCalf,
                    bf, navyBf, classicBf, cleanNotes, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    private static Double averageOrSingle(Double left, Double right) {
        if (left != null && right != null) {
            return (left + right) / 2.0;
        }
        return left != null ? left : right;
    }

    public void deleteBodyMeasurement(long id) {
        writeExecutor.execute(() -> {
            bodyMeasurementDao.markDeleted(id, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    private static Double sanitizePositive(Double value) {
        if (value == null || !Double.isFinite(value) || value <= 0.0 || value >= 1000.0) {
            return null;
        }
        return value;
    }

    private static Double sanitizeBodyFat(Double value) {
        if (value == null || !Double.isFinite(value) || value < 1.0 || value > 75.0) {
            return null;
        }
        return value;
    }

    public LiveData<List<RoutineEntity>> observeRoutines() {
        return routineDao.observeAll();
    }

    public LiveData<List<WorkoutSessionEntity>> observeFinishedSessions() {
        return workoutSessionDao.observeFinishedSessions();
    }

    public LiveData<List<MealGroupEntity>> observeMealGroups() {
        return mealGroupDao.observeActive();
    }

    public void createMealGroup(String name, Consumer<Long> onCreated) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Escribe un nombre para el grupo.");
        }
        writeExecutor.execute(() -> {
            MealGroupEntity group = new MealGroupEntity();
            group.name = clean;
            group.sortOrder = mealGroupDao.getMaxSortOrder() + 1;
            group.updatedAt = System.currentTimeMillis();
            group.isDeleted = false;
            long id = mealGroupDao.insert(group);
            syncManager.syncAll(null);
            if (onCreated != null) {
                mainHandler.post(() -> onCreated.accept(id));
            }
        });
    }

    public void renameMealGroup(long groupId, String newName) {
        String clean = newName == null ? "" : newName.trim();
        if (clean.isEmpty()) {
            return;
        }
        writeExecutor.execute(() -> {
            mealGroupDao.updateName(groupId, clean, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void countMealsInGroup(String groupUuid, Consumer<Integer> callback) {
        writeExecutor.execute(() -> {
            int count = mealLogDao.countActiveByMealType(groupUuid);
            mainHandler.post(() -> callback.accept(count));
        });
    }

    public void deleteMealGroup(long groupId) {
        writeExecutor.execute(() -> {
            mealGroupDao.markDeleted(groupId, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void deleteMealGroupAndMoveMeals(long groupId, String oldGroupUuid, String targetGroupUuid) {
        writeExecutor.execute(() -> {
            long now = System.currentTimeMillis();
            database.runInTransaction(() -> {
                mealLogDao.reassignMealType(oldGroupUuid, targetGroupUuid, now);
                mealGroupDao.markDeleted(groupId, now);
            });
            syncManager.syncAll(null);
        });
    }

    public void deleteMealGroupAndMeals(long groupId, String groupUuid) {
        writeExecutor.execute(() -> {
            long now = System.currentTimeMillis();
            database.runInTransaction(() -> {
                mealLogDao.markDeletedByMealType(groupUuid, now);
                mealGroupDao.markDeleted(groupId, now);
            });
            syncManager.syncAll(null);
        });
    }

    public LiveData<List<MealLogEntity>> observeMealsForDay(long dayEpochMillis) {
        long startOfDay = startOfDay(dayEpochMillis);
        return mealLogDao.observeForDay(startOfDay, startOfNextDay(startOfDay));
    }

    public LiveData<MealLogDao.DailyTotals> observeMealTotalsForDay(long dayEpochMillis) {
        long startOfDay = startOfDay(dayEpochMillis);
        return mealLogDao.observeTotalsForDay(startOfDay, startOfNextDay(startOfDay));
    }

    public NutritionGoals getNutritionGoals() {
        return new NutritionGoals(
                getPreferenceDouble("calories", DEFAULT_CALORIES_GOAL),
                getPreferenceDouble("proteinGrams", DEFAULT_PROTEIN_GOAL),
                getPreferenceDouble("carbsGrams", DEFAULT_CARBS_GOAL),
                getPreferenceDouble("fatGrams", DEFAULT_FAT_GOAL)
        );
    }

    public void saveNutritionGoals(NutritionGoals goals) {
        if (goals == null || !isPositiveFinite(goals.calories)
                || !isPositiveFinite(goals.proteinGrams)
                || !isPositiveFinite(goals.carbsGrams)
                || !isPositiveFinite(goals.fatGrams)) {
            throw new IllegalArgumentException("Todas las metas deben ser mayores que cero.");
        }
        boolean saved = nutritionPreferences.edit()
                .putString("calories", Double.toString(goals.calories))
                .putString("proteinGrams", Double.toString(goals.proteinGrams))
                .putString("carbsGrams", Double.toString(goals.carbsGrams))
                .putString("fatGrams", Double.toString(goals.fatGrams))
                .commit();
        if (!saved) {
            throw new IllegalStateException("No se pudieron guardar las metas nutricionales.");
        }
    }

    public void addMeal(String mealType, String foodName, double calories, double proteinGrams,
                        double carbsGrams, double fatGrams, long dateEpochMillis) {
        addMeal(mealType, foodName, calories, proteinGrams, carbsGrams, fatGrams,
                dateEpochMillis, "");
    }

    public void addMeal(String mealType, String foodName, double calories, double proteinGrams,
                        double carbsGrams, double fatGrams, long dateEpochMillis, String mealTag) {
        MealLogEntity meal = new MealLogEntity();
        meal.mealType = requireMealType(mealType);
        meal.foodName = requireFoodName(foodName);
        meal.calories = calories;
        meal.proteinGrams = proteinGrams;
        meal.carbsGrams = carbsGrams;
        meal.fatGrams = fatGrams;
        validateNutrients(calories, proteinGrams, carbsGrams, fatGrams);
        meal.dateEpochMillis = dateEpochMillis;
        meal.mealTag = MealTag.fromRaw(mealTag).getStorageKey();
        meal.updatedAt = System.currentTimeMillis();
        writeExecutor.execute(() -> {
            mealLogDao.insert(meal);
            syncManager.syncAll(null);
        });
    }

    public void addMealsBatch(List<MealLogEntity> mealsToInsert, Runnable onCompleted) {
        if (mealsToInsert == null || mealsToInsert.isEmpty()) {
            if (onCompleted != null) {
                mainHandler.post(onCompleted);
            }
            return;
        }
        List<MealLogEntity> prepared = new ArrayList<>(mealsToInsert.size());
        long now = System.currentTimeMillis();
        for (MealLogEntity item : mealsToInsert) {
            MealLogEntity copy = new MealLogEntity();
            copy.mealType = requireMealType(item.mealType);
            copy.foodName = requireFoodName(item.foodName);
            validateNutrients(item.calories, item.proteinGrams, item.carbsGrams, item.fatGrams);
            copy.calories = item.calories;
            copy.proteinGrams = item.proteinGrams;
            copy.carbsGrams = item.carbsGrams;
            copy.fatGrams = item.fatGrams;
            copy.dateEpochMillis = item.dateEpochMillis;
            copy.mealTag = MealTag.fromRaw(item.mealTag).getStorageKey();
            copy.updatedAt = now;
            prepared.add(copy);
        }
        writeExecutor.execute(() -> {
            database.runInTransaction(() -> {
                for (MealLogEntity meal : prepared) {
                    mealLogDao.insert(meal);
                }
            });
            syncManager.syncAll(null);
            if (onCompleted != null) {
                mainHandler.post(onCompleted);
            }
        });
    }

    public void updateMeal(long id, String foodName, double calories, double proteinGrams,
                           double carbsGrams, double fatGrams) {
        String cleanFoodName = requireFoodName(foodName);
        validateNutrients(calories, proteinGrams, carbsGrams, fatGrams);
        writeExecutor.execute(() -> {
            mealLogDao.update(id, cleanFoodName, calories, proteinGrams, carbsGrams, fatGrams,
                    System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void updateMeal(long id, String mealType, String foodName, double calories,
                           double proteinGrams, double carbsGrams, double fatGrams,
                           long dateEpochMillis, String mealTag) {
        String cleanType = requireMealType(mealType);
        String cleanFoodName = requireFoodName(foodName);
        validateNutrients(calories, proteinGrams, carbsGrams, fatGrams);
        String cleanTag = MealTag.fromRaw(mealTag).getStorageKey();
        writeExecutor.execute(() -> {
            mealLogDao.updateFull(id, cleanType, cleanFoodName, calories, proteinGrams,
                    carbsGrams, fatGrams, dateEpochMillis, cleanTag, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void deleteMeal(long id) {
        writeExecutor.execute(() -> {
            mealLogDao.markDeleted(id, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    private static long startOfDay(long epochMillis) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTimeInMillis(epochMillis);
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0);
        calendar.set(java.util.Calendar.MINUTE, 0);
        calendar.set(java.util.Calendar.SECOND, 0);
        calendar.set(java.util.Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private static long startOfNextDay(long startOfDay) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTimeInMillis(startOfDay);
        calendar.add(java.util.Calendar.DAY_OF_MONTH, 1);
        return calendar.getTimeInMillis();
    }

    private static boolean isPositiveFinite(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private double getPreferenceDouble(String key, double defaultValue) {
        String value = nutritionPreferences.getString(key, null);
        return value == null ? defaultValue : Double.parseDouble(value);
    }

    private static void validateNutrients(double calories, double protein, double carbs, double fat) {
        if (!Double.isFinite(calories) || !Double.isFinite(protein) || !Double.isFinite(carbs)
                || !Double.isFinite(fat) || calories < 0 || protein < 0 || carbs < 0 || fat < 0) {
            throw new IllegalArgumentException("Los valores nutricionales deben ser válidos y no negativos.");
        }
    }

    private static String requireMealType(String mealType) {
        if (mealType == null || mealType.trim().isEmpty()) {
            throw new IllegalArgumentException("Tipo de comida no válido.");
        }
        String clean = mealType.trim();
        try {
            return MealType.valueOf(clean.toUpperCase(Locale.US)).name();
        } catch (IllegalArgumentException ignored) {
            return clean;
        }
    }

    private static String requireFoodName(String foodName) {
        if (foodName == null || foodName.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre del alimento es obligatorio.");
        }
        return foodName.trim();
    }

    public LiveData<List<SetLogEntity>> observeSessionSets(long sessionId) {
        return setLogDao.observeForSession(sessionId);
    }

    public LiveData<List<SetLog>> observePreviousSessionSets(String exerciseName, long currentSessionId) {
        MediatorLiveData<List<SetLog>> result = new MediatorLiveData<>();
        writeExecutor.execute(() -> {
            String cleanName = exerciseName.trim();
            Long previousSessionId = setLogDao.getPreviousFinishedSessionId(cleanName, currentSessionId);
            if (previousSessionId == null) {
                previousSessionId = setLogDao.getPreviousSessionId(cleanName, currentSessionId);
            }

            if (previousSessionId == null) {
                result.postValue(new ArrayList<>());
                return;
            }

            LiveData<List<SetLogEntity>> previousSetLogs =
                    setLogDao.observeForExercise(previousSessionId, cleanName);
            mainHandler.post(() -> result.addSource(previousSetLogs,
                    entities -> result.setValue(mapSetLogs(entities))));
        });
        return result;
    }

    public LiveData<AnalyticsData> observeAnalyticsData(String period) {
        MediatorLiveData<AnalyticsData> result = new MediatorLiveData<>();
        LiveData<List<WorkoutSessionEntity>> sessions = workoutSessionDao.observeAll();
        LiveData<List<SetLogEntity>> setLogs = setLogDao.observeAll();
        AtomicReference<List<WorkoutSessionEntity>> latestSessions = new AtomicReference<>();
        AtomicReference<List<SetLogEntity>> latestSetLogs = new AtomicReference<>();

        Runnable recompute = () -> {
            if (latestSessions.get() == null || latestSetLogs.get() == null) {
                return;
            }
            List<WorkoutSessionEntity> sessionSnapshot = new ArrayList<>(latestSessions.get());
            List<SetLogEntity> setLogSnapshot = new ArrayList<>(latestSetLogs.get());
            writeExecutor.execute(() -> result.postValue(
                    calculateAnalyticsData(period, sessionSnapshot, setLogSnapshot)
            ));
        };

        result.addSource(sessions, value -> {
            latestSessions.set(value);
            recompute.run();
        });
        result.addSource(setLogs, value -> {
            latestSetLogs.set(value);
            recompute.run();
        });
        return result;
    }

    public void createRoutine(String name, String notes, List<String> exercises, Consumer<Long> onCreated) {
        createRoutine(name, notes, exercises, "", System.currentTimeMillis(), onCreated);
    }

    public void createRoutine(String name, String notes, List<String> exercises,
                              String category, long scheduledOrCreatedAt, Consumer<Long> onCreated) {
        long now = System.currentTimeMillis();
        RoutineEntity routine = new RoutineEntity();
        routine.name = name;
        routine.notes = notes != null ? notes : "";
        routine.exerciseNames = String.join(", ", exercises);
        routine.exerciseConfigsJson = RoutineExerciseConfig.toJson(RoutineExerciseConfig.fromNames(exercises));
        routine.category = RoutineCategory.fromRaw(category).getStorageValue();
        routine.scheduledOrCreatedAt = scheduledOrCreatedAt > 0 ? scheduledOrCreatedAt : now;
        routine.updatedAt = now;
        writeExecutor.execute(() -> {
            long id = routineDao.insert(routine);
            syncManager.syncAll(null);
            mainHandler.post(() -> onCreated.accept(id));
        });
    }

    public void createRoutineWithConfigs(String name, String notes,
                                         List<RoutineExerciseConfig> configs,
                                         String category, long scheduledOrCreatedAt,
                                         Consumer<Long> onCreated) {
        long now = System.currentTimeMillis();
        RoutineEntity routine = new RoutineEntity();
        routine.name = name == null ? "" : name.trim();
        routine.notes = notes != null ? notes : "";
        routine.exerciseNames = RoutineExerciseConfig.toCsvNames(configs);
        routine.exerciseConfigsJson = RoutineExerciseConfig.toJson(configs);
        routine.category = RoutineCategory.fromRaw(category).getStorageValue();
        routine.scheduledOrCreatedAt = scheduledOrCreatedAt > 0 ? scheduledOrCreatedAt : now;
        routine.updatedAt = now;
        writeExecutor.execute(() -> {
            long id = routineDao.insert(routine);
            syncManager.syncAll(null);
            if (onCreated != null) {
                mainHandler.post(() -> onCreated.accept(id));
            }
        });
    }

    public void loadFreshRoutineById(long routineId, Consumer<RoutineEntity> onLoaded) {
        if (onLoaded == null) {
            return;
        }
        writeExecutor.execute(() -> {
            RoutineEntity entity = routineId > 0L ? routineDao.getById(routineId) : null;
            mainHandler.post(() -> onLoaded.accept(entity));
        });
    }

    public LiveData<BodyMeasurementEntity> observeBodyMeasurementById(long id) {
        return bodyMeasurementDao.observeById(id);
    }

    public void updateRoutineName(long routineId, String name) {
        writeExecutor.execute(() -> {
            long updatedAt = System.currentTimeMillis();
            database.runInTransaction(() -> {
                routineDao.updateName(routineId, name, updatedAt);
                workoutSessionDao.updateNamesForRoutine(routineId, name, updatedAt);
            });
            syncManager.syncAll(null);
        });
    }

    public void updateRoutine(long routineId, String name, List<String> exercises) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            return;
        }
        String joinedExercises = joinCleanExercises(exercises);
        writeExecutor.execute(() -> {
            long updatedAt = System.currentTimeMillis();
            database.runInTransaction(() -> {
                routineDao.update(routineId, cleanName, joinedExercises, updatedAt);
                workoutSessionDao.updateNamesForRoutine(routineId, cleanName, updatedAt);
            });
            syncManager.syncAll(null);
        });
    }

    public void updateRoutine(long routineId, String name, List<String> exercises,
                              String category, long scheduledOrCreatedAt) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            return;
        }
        String joinedExercises = joinCleanExercises(exercises);
        String cleanCategory = RoutineCategory.fromRaw(category).getStorageValue();
        writeExecutor.execute(() -> {
            long updatedAt = System.currentTimeMillis();
            long targetTimestamp = scheduledOrCreatedAt > 0 ? scheduledOrCreatedAt : updatedAt;
            database.runInTransaction(() -> {
                routineDao.updateFull(routineId, cleanName, joinedExercises, cleanCategory,
                        targetTimestamp, updatedAt);
                workoutSessionDao.updateNamesForRoutine(routineId, cleanName, updatedAt);
            });
            syncManager.syncAll(null);
        });
    }

    public void updateRoutineWithConfigs(long routineId, String name,
                                         List<RoutineExerciseConfig> configs,
                                         String category, long scheduledOrCreatedAt) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            return;
        }
        String joinedExercises = RoutineExerciseConfig.toCsvNames(configs);
        String configsJson = RoutineExerciseConfig.toJson(configs);
        String cleanCategory = RoutineCategory.fromRaw(category).getStorageValue();
        writeExecutor.execute(() -> {
            long updatedAt = System.currentTimeMillis();
            long targetTimestamp = scheduledOrCreatedAt > 0 ? scheduledOrCreatedAt : updatedAt;
            database.runInTransaction(() -> {
                routineDao.updateFullWithConfigs(routineId, cleanName, joinedExercises, configsJson,
                        cleanCategory, targetTimestamp, updatedAt);
                workoutSessionDao.updateNamesForRoutine(routineId, cleanName, updatedAt);
            });
            syncManager.syncAll(null);
        });
    }

    public void updateRoutineExerciseConfigs(long routineId, List<RoutineExerciseConfig> configs) {
        String joinedExercises = RoutineExerciseConfig.toCsvNames(configs);
        String configsJson = RoutineExerciseConfig.toJson(configs);
        writeExecutor.execute(() -> {
            long updatedAt = System.currentTimeMillis();
            routineDao.updateExerciseConfigs(routineId, joinedExercises, configsJson, updatedAt);
            syncManager.syncAll(null);
        });
    }

    public void updateRoutineExercises(long routineId, List<String> exercises) {
        String joinedExercises = joinCleanExercises(exercises);
        writeExecutor.execute(() -> {
            long updatedAt = System.currentTimeMillis();
            routineDao.updateExerciseNames(routineId, joinedExercises, updatedAt);
            syncManager.syncAll(null);
        });
    }

    private static String joinCleanExercises(List<String> exercises) {
        List<String> cleanList = new ArrayList<>();
        if (exercises != null) {
            for (String exercise : exercises) {
                if (exercise != null) {
                    String clean = exercise.trim();
                    if (!clean.isEmpty()) {
                        cleanList.add(clean);
                    }
                }
            }
        }
        return String.join(", ", cleanList);
    }

    public void renameRoutineExercise(long routineId, String oldName, String newName) {
        writeExecutor.execute(() -> {
            RoutineEntity routine = routineDao.getById(routineId);
            if (routine == null) {
                return;
            }
            List<String> names = new ArrayList<>();
            boolean replaced = false;
            if (routine.exerciseNames != null && !routine.exerciseNames.trim().isEmpty()) {
                for (String value : routine.exerciseNames.split(",")) {
                    String exercise = value.trim();
                    if (exercise.equalsIgnoreCase(oldName.trim())) {
                        if (!replaced) {
                            names.add(newName.trim());
                            replaced = true;
                        }
                    } else if (!exercise.isEmpty()) {
                        names.add(exercise);
                    }
                }
            }
            if (!replaced) {
                names.add(newName.trim());
            }
            long updatedAt = System.currentTimeMillis();
            database.runInTransaction(() -> {
                routineDao.updateExerciseNames(routineId, String.join(", ", names), updatedAt);
                setLogDao.renameExerciseForRoutine(routineId, oldName, newName, updatedAt);
            });
            syncManager.syncAll(null);
        });
    }

    public void renameSessionExercise(long sessionId, String oldName, String newName) {
        writeExecutor.execute(() -> {
            setLogDao.renameExerciseForSession(
                    sessionId, oldName, newName, System.currentTimeMillis()
            );
            syncManager.syncAll(null);
        });
    }

    public void updateWorkoutSessionName(long sessionId, String name) {
        writeExecutor.execute(() -> {
            workoutSessionDao.updateSessionName(sessionId, name, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void updateWorkoutSessionMetadata(long sessionId, String sessionName,
                                             String category, long startTimestamp) {
        String cleanName = sessionName == null ? "" : sessionName.trim();
        String cleanCategory = RoutineCategory.fromRaw(category).getStorageValue();
        long safeStart = startTimestamp > 0 ? startTimestamp : System.currentTimeMillis();
        writeExecutor.execute(() -> {
            workoutSessionDao.updateSessionMetadata(sessionId, cleanName, cleanCategory,
                    safeStart, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void loadSessionForEdit(
            long sessionId,
            Consumer<com.gymcore.app.util.PastSessionEditorEngine.LoadedSession> onLoaded) {
        writeExecutor.execute(() -> {
            WorkoutSessionEntity session = workoutSessionDao.getById(sessionId);
            if (session == null || session.isDeleted) {
                if (onLoaded != null) {
                    mainHandler.post(() -> onLoaded.accept(null));
                }
                return;
            }
            List<SetLogEntity> sets = setLogDao.getForSessionSync(sessionId);
            List<com.gymcore.app.util.PastSessionEditorEngine.EditedExerciseBlock> blocks =
                    com.gymcore.app.util.PastSessionEditorEngine.groupSetsIntoExerciseBlocks(sets);
            com.gymcore.app.util.PastSessionEditorEngine.LoadedSession loaded =
                    new com.gymcore.app.util.PastSessionEditorEngine.LoadedSession(session, blocks);
            if (onLoaded != null) {
                mainHandler.post(() -> onLoaded.accept(loaded));
            }
        });
    }

    public void saveEditedPastSession(
            com.gymcore.app.util.PastSessionEditorEngine.EditedSessionPayload payload,
            Consumer<com.gymcore.app.util.PastSessionEditorEngine.SaveSummary> onSaved) {
        if (payload == null || payload.sessionId <= 0L) {
            return;
        }
        writeExecutor.execute(() -> {
            long now = System.currentTimeMillis();
            WorkoutSessionEntity existingSession = workoutSessionDao.getById(payload.sessionId);
            if (existingSession == null || existingSession.isDeleted) {
                if (onSaved != null) {
                    mainHandler.post(() -> onSaved.accept(null));
                }
                return;
            }
            String cleanName = payload.sessionName.isEmpty() ? existingSession.sessionName : payload.sessionName;
            String cleanCategory = RoutineCategory.fromRaw(payload.category).getStorageValue();
            long safeStart = payload.startTimestamp > 0L ? payload.startTimestamp
                    : (existingSession.startTimestamp != null && existingSession.startTimestamp > 0L
                    ? existingSession.startTimestamp : now);
            long safeDuration = com.gymcore.app.util.PastSessionEditorEngine.clampDuration(payload.durationSeconds);

            List<SetLogEntity> existingSets = setLogDao.getForSessionSync(payload.sessionId);
            com.gymcore.app.util.PastSessionEditorEngine.SessionDiffPlan plan =
                    com.gymcore.app.util.PastSessionEditorEngine.planDiff(existingSets, payload);

            database.runInTransaction(() -> {
                workoutSessionDao.updateFullSessionMetadata(
                        payload.sessionId, cleanName, cleanCategory, safeStart, safeDuration, now);

                for (Long delId : plan.softDeleteSetIds) {
                    setLogDao.markDeleted(delId, now);
                }
                for (com.gymcore.app.util.PastSessionEditorEngine.PlannedSetUpdate upd : plan.updates) {
                    setLogDao.updateFullSet(
                            upd.setId, upd.exerciseName, upd.setNumber,
                            upd.weightKg, upd.reps, upd.setType, upd.isCompleted, upd.notes, now);
                }
                for (com.gymcore.app.util.PastSessionEditorEngine.PlannedSetInsert ins : plan.inserts) {
                    SetLogEntity entity = new SetLogEntity();
                    entity.sessionId = payload.sessionId;
                    entity.sessionUuid = existingSession.uuid;
                    entity.exerciseName = ins.exerciseName;
                    entity.setNumber = ins.setNumber;
                    entity.weightKg = ins.weightKg;
                    entity.reps = ins.reps;
                    entity.setType = ins.setType;
                    entity.isCompleted = ins.isCompleted;
                    entity.notes = ins.notes;
                    entity.updatedAt = now;
                    entity.isSynced = false;
                    entity.isDeleted = false;
                    setLogDao.insert(entity);
                }
            });

            // Recalculate PRs for every affected exercise across all finished sessions
            List<com.gymcore.app.util.PastSessionEditorEngine.ExercisePrSummary> prSummaries = new ArrayList<>();
            int prsInSession = 0;
            for (String exName : plan.affectedExercises) {
                List<SetLogEntity> historySets = setLogDao.getCompletedSetsForPrComparison(
                        exName, payload.sessionId);
                com.gymcore.app.util.PastSessionEditorEngine.ExercisePrSummary summary =
                        com.gymcore.app.util.PastSessionEditorEngine.recomputeExercisePrSummary(
                                exName, payload.sessionId, historySets);
                prSummaries.add(summary);
                if (summary.sessionHoldsPr) {
                    prsInSession++;
                }
            }

            syncManager.syncAll(null);

            com.gymcore.app.util.PastSessionEditorEngine.SaveSummary result =
                    new com.gymcore.app.util.PastSessionEditorEngine.SaveSummary(
                            plan.updates.size(),
                            plan.inserts.size(),
                            plan.softDeleteSetIds.size(),
                            prsInSession,
                            prSummaries
                    );
            if (onSaved != null) {
                mainHandler.post(() -> onSaved.accept(result));
            }
        });
    }

    public void deleteRoutine(long routineId) {
        writeExecutor.execute(() -> {
            routineDao.markDeleted(routineId, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void startWorkoutSession(Long routineId, String sessionName, Consumer<Long> onStarted) {
        startWorkoutSession(routineId, sessionName, "", System.currentTimeMillis(), onStarted);
    }

    public void startWorkoutSession(Long routineId, String sessionName, String category,
                                    long startTimestamp, Consumer<Long> onStarted) {
        WorkoutSessionEntity session = new WorkoutSessionEntity();
        session.routineId = routineId != null && routineId > 0 ? routineId : null;
        session.sessionName = sessionName;
        session.category = RoutineCategory.fromRaw(category).getStorageValue();
        session.startTimestamp = startTimestamp > 0 ? startTimestamp : System.currentTimeMillis();
        session.updatedAt = System.currentTimeMillis();
        writeExecutor.execute(() -> {
            if (session.routineId != null) {
                RoutineEntity routine = routineDao.getById(session.routineId);
                session.routineUuid = routine == null ? null : routine.uuid;
                if (session.category.isEmpty() && routine != null && routine.category != null) {
                    session.category = RoutineCategory.fromRaw(routine.category).getStorageValue();
                }
            }
            long id = workoutSessionDao.insert(session);
            mainHandler.post(() -> onStarted.accept(id));
        });
    }

    public void finishWorkoutSession(long sessionId, long durationSeconds) {
        writeExecutor.execute(() -> {
            workoutSessionDao.finish(sessionId, durationSeconds, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void discardWorkoutSession(long sessionId) {
        if (sessionId <= 0) {
            return;
        }
        writeExecutor.execute(() -> {
            workoutSessionDao.markDeleted(sessionId, System.currentTimeMillis());
            syncManager.syncAll(null);
        });
    }

    public void loadWorkoutSessionWithSets(long sessionId, Consumer<ActiveSessionSnapshot> callback) {
        writeExecutor.execute(() -> {
            WorkoutSessionEntity session = workoutSessionDao.getById(sessionId);
            if (session == null || session.isDeleted) {
                mainHandler.post(() -> callback.accept(null));
                return;
            }
            List<SetLogEntity> sets = setLogDao.getForSessionSync(session.id);
            ActiveSessionSnapshot snapshot = new ActiveSessionSnapshot(session, sets);
            mainHandler.post(() -> callback.accept(snapshot));
        });
    }

    public void findActiveUnfinishedSession(Long expectedRoutineId, boolean allowAnyRoutine,
                                            Consumer<ActiveSessionSnapshot> callback) {
        writeExecutor.execute(() -> {
            WorkoutSessionEntity session = workoutSessionDao.getLatestUnfinishedSession();
            if (session == null || session.isDeleted || session.isFinished) {
                mainHandler.post(() -> callback.accept(null));
                return;
            }
            boolean matches = allowAnyRoutine;
            if (!matches) {
                if (expectedRoutineId != null && expectedRoutineId > 0) {
                    matches = expectedRoutineId.equals(session.routineId);
                } else {
                    matches = session.routineId == null || session.routineId <= 0;
                }
            }
            if (!matches) {
                mainHandler.post(() -> callback.accept(null));
                return;
            }
            List<SetLogEntity> sets = setLogDao.getForSessionSync(session.id);
            ActiveSessionSnapshot snapshot = new ActiveSessionSnapshot(session, sets);
            mainHandler.post(() -> callback.accept(snapshot));
        });
    }

    public static final class ActiveSessionSnapshot {
        public final WorkoutSessionEntity session;
        public final List<SetLogEntity> sets;

        public ActiveSessionSnapshot(WorkoutSessionEntity session, List<SetLogEntity> sets) {
            this.session = session;
            this.sets = sets == null ? new ArrayList<>() : new ArrayList<>(sets);
        }
    }

    public void logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps,
                       Consumer<Long> onLogged) {
        logSet(sessionId, exerciseName, setNumber, weightKg, reps, SetType.NORMAL.name(),
                result -> onLogged.accept(result.id));
    }

    public void logSet(long sessionId, String exerciseName, int setNumber, double weightKg, int reps,
                       String setType, Consumer<LoggedSetResult> onLogged) {
        SetLogEntity setLog = new SetLogEntity();
        setLog.sessionId = sessionId;
        setLog.exerciseName = exerciseName;
        setLog.setNumber = setNumber;
        setLog.weightKg = weightKg;
        setLog.reps = reps;
        setLog.setType = SetType.fromValue(setType).name();
        setLog.isCompleted = true;
        writeExecutor.execute(() -> {
            WorkoutSessionEntity session = workoutSessionDao.getById(sessionId);
            if (session == null) {
                Log.e("GymRepository", "Cannot log a set for a missing workout session.");
                mainHandler.post(() -> onLogged.accept(
                        new LoggedSetResult(-1L, PrCalculator.PersonalRecords.NONE)
                ));
                return;
            }
            setLog.sessionUuid = session.uuid;
            List<SetLogEntity> historicalSets =
                    setLogDao.getCompletedSetsForPrComparison(exerciseName, sessionId);
            PrCalculator.PersonalRecords personalRecords =
                    PrCalculator.detectPersonalRecords(setLog, historicalSets);
            long id = setLogDao.insert(setLog);
            mainHandler.post(() -> onLogged.accept(new LoggedSetResult(id, personalRecords)));
        });
    }

    public void updateSet(long setId, double weightKg, int reps, int setNumber) {
        writeExecutor.execute(() -> {
            setLogDao.update(setId, weightKg, reps, setNumber, System.currentTimeMillis());
        });
    }

    public void updateSetWithNotes(long setId, double weightKg, int reps, int setNumber, String notes) {
        String cleanNotes = notes == null ? "" : notes.trim();
        writeExecutor.execute(() -> {
            setLogDao.updateWithNotes(setId, weightKg, reps, setNumber, cleanNotes, System.currentTimeMillis());
        });
    }

    public void updateSetType(long setId, String setType) {
        writeExecutor.execute(() -> setLogDao.updateSetType(
                setId, SetType.fromValue(setType).name(), System.currentTimeMillis()
        ));
    }

    public void deleteSet(long setId) {
        writeExecutor.execute(() -> {
            setLogDao.markDeleted(setId, System.currentTimeMillis());
        });
    }

    public void deleteExerciseRecords(String exerciseName) {
        writeExecutor.execute(() -> {
            setLogDao.markExerciseDeleted(exerciseName.trim(), System.currentTimeMillis());
        });
    }

    private static AnalyticsData calculateAnalyticsData(
            String period,
            List<WorkoutSessionEntity> sessions,
            List<SetLogEntity> setLogs
    ) {
        long now = System.currentTimeMillis();
        long cutoffTime = periodCutoffTime(period, now);
        Map<Long, WorkoutSessionEntity> sessionsById = new HashMap<>();
        for (WorkoutSessionEntity session : sessions) {
            sessionsById.put(session.id, session);
        }

        AnalyticsData analyticsData = new AnalyticsData();
        Map<Long, AnalyticsData.SessionVolume> volumeBySession = new HashMap<>();
        SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        for (SetLogEntity setLog : setLogs) {
            WorkoutSessionEntity session = sessionsById.get(setLog.sessionId);
            if (setLog.isDeleted || !setLog.isCompleted || isWarmup(setLog)
                    || session == null || session.startTimestamp == null
                    || session.startTimestamp < cutoffTime || setLog.weightKg <= 0 || setLog.reps <= 0) {
                continue;
            }
            AnalyticsData.SessionVolume volume = volumeBySession.get(session.id);
            if (volume == null) {
                volume = new AnalyticsData.SessionVolume();
                volume.sessionId = session.id;
                volume.timestamp = session.startTimestamp;
                volume.date = dateFormat.format(session.startTimestamp);
                volumeBySession.put(session.id, volume);
            }
            volume.volumeKg += setLog.weightKg * setLog.reps;
        }
        analyticsData.sessionVolumes.addAll(volumeBySession.values());
        analyticsData.sessionVolumes.sort((left, right) -> {
            int timestampOrder = Long.compare(left.timestamp, right.timestamp);
            return timestampOrder != 0 ? timestampOrder : Long.compare(left.sessionId, right.sessionId);
        });

        Set<String> exerciseNames = new LinkedHashSet<>();
        for (SetLogEntity setLog : setLogs) {
            WorkoutSessionEntity session = sessionsById.get(setLog.sessionId);
            if (!setLog.isDeleted && session != null && session.startTimestamp != null
                    && session.startTimestamp >= cutoffTime && setLog.exerciseName != null) {
                exerciseNames.add(setLog.exerciseName);
            }
        }
        // Preserve exact execution order (LinkedHashSet from ORDER BY id ASC), never alphabetical.
        for (String exerciseName : exerciseNames) {
            List<WorkoutSessionEntity> matchingSessions = new ArrayList<>();
            for (SetLogEntity setLog : setLogs) {
                WorkoutSessionEntity session = sessionsById.get(setLog.sessionId);
                if (!setLog.isDeleted && session != null && session.startTimestamp != null
                        && setLog.exerciseName != null
                        && setLog.exerciseName.equalsIgnoreCase(exerciseName)
                        && !matchingSessions.contains(session)) {
                    matchingSessions.add(session);
                }
            }
            matchingSessions.sort((left, right) -> {
                int timestampOrder = Long.compare(right.startTimestamp, left.startTimestamp);
                return timestampOrder != 0 ? timestampOrder : Long.compare(right.id, left.id);
            });
            if (matchingSessions.isEmpty()) {
                continue;
            }

            ExerciseProgress progress = new ExerciseProgress();
            progress.exerciseName = exerciseName;
            WorkoutSessionEntity latest = matchingSessions.get(0);
            progress.latestDate = dateFormat.format(latest.startTimestamp);
            progress.latestSets = getSessionSets(setLogs, latest.id, exerciseName);
            addLatestStats(progress);

            if (matchingSessions.size() > 1) {
                WorkoutSessionEntity previous = matchingSessions.get(1);
                progress.previousDate = dateFormat.format(previous.startTimestamp);
                progress.previousSets = getSessionSets(setLogs, previous.id, exerciseName);
                addPreviousStats(progress);
            } else {
                progress.previousDate = "";
            }

            for (WorkoutSessionEntity session : matchingSessions) {
                if (session.startTimestamp >= cutoffTime) {
                    AnalyticsData.ProgressPoint point = getProgressPoint(
                            setLogs, session, exerciseName, dateFormat
                    );
                    if (point != null) {
                        progress.history.add(point);
                    }
                }
            }
            Collections.reverse(progress.history);
            analyticsData.exerciseProgress.add(progress);
        }
        return analyticsData;
    }

    private static AnalyticsData.ProgressPoint getProgressPoint(
            List<SetLogEntity> setLogs,
            WorkoutSessionEntity session,
            String exerciseName,
            SimpleDateFormat dateFormat
    ) {
        AnalyticsData.ProgressPoint point = new AnalyticsData.ProgressPoint();
        point.sessionId = session.id;
        point.timestamp = session.startTimestamp;
        point.date = dateFormat.format(session.startTimestamp);
        for (SetLogEntity setLog : setLogs) {
            if (setLog.isDeleted || !setLog.isCompleted || isWarmup(setLog)
                    || setLog.sessionId != session.id || setLog.exerciseName == null
                    || !setLog.exerciseName.equalsIgnoreCase(exerciseName)
                    || setLog.weightKg <= 0 || setLog.reps <= 0) {
                continue;
            }
            point.maxWeightKg = Math.max(point.maxWeightKg, setLog.weightKg);
            point.estimated1RMKg = Math.max(point.estimated1RMKg,
                    com.gymcore.app.utils.UnitConverter.calculateEpley1RMKg(
                            setLog.weightKg, setLog.reps
                    ));
        }
        return point.maxWeightKg > 0 ? point : null;
    }

    private static boolean isWarmup(SetLogEntity setLog) {
        return "WARMUP".equalsIgnoreCase(setLog.setType);
    }

    private static long periodCutoffTime(String period, long now) {
        switch (period != null ? period.toUpperCase(Locale.US) : "DAY") {
            case "WEEK":
                return now - 7L * 24L * 3600L * 1000L;
            case "MONTH":
                return now - 30L * 24L * 3600L * 1000L;
            case "MONTHS_3":
                return now - 90L * 24L * 3600L * 1000L;
            case "YEAR":
                return now - 365L * 24L * 3600L * 1000L;
            case "DAY":
                return now - 24L * 3600L * 1000L;
            default:
                return 0L;
        }
    }

    private static List<SetLog> getSessionSets(List<SetLogEntity> entities, long sessionId, String exerciseName) {
        List<SetLogEntity> matching = new ArrayList<>();
        for (SetLogEntity entity : entities) {
            if (!entity.isDeleted && entity.sessionId == sessionId && entity.exerciseName != null
                    && entity.exerciseName.equalsIgnoreCase(exerciseName)) {
                matching.add(entity);
            }
        }
        matching.sort((left, right) -> {
            int setOrder = Integer.compare(left.setNumber, right.setNumber);
            return setOrder != 0 ? setOrder : Long.compare(left.id, right.id);
        });
        return mapSetLogs(matching);
    }

    private static List<SetLog> mapSetLogs(List<SetLogEntity> entities) {
        List<SetLog> setLogs = new ArrayList<>();
        for (SetLogEntity entity : entities) {
            setLogs.add(new SetLog(
                    entity.id,
                    entity.sessionId,
                    entity.exerciseName,
                    entity.setNumber,
                    entity.weightKg,
                    entity.reps,
                    entity.isCompleted
            ));
        }
        return setLogs;
    }

    private static void addLatestStats(ExerciseProgress progress) {
        for (SetLog set : progress.latestSets) {
            progress.latestVolumeKg += set.weightKg * set.reps;
            progress.latestMaxWeightKg = Math.max(progress.latestMaxWeightKg, set.weightKg);
            progress.latestTotalReps += set.reps;
        }
        progress.latestSetCount = progress.latestSets.size();
    }

    private static void addPreviousStats(ExerciseProgress progress) {
        for (SetLog set : progress.previousSets) {
            progress.previousVolumeKg += set.weightKg * set.reps;
            progress.previousMaxWeightKg = Math.max(progress.previousMaxWeightKg, set.weightKg);
            progress.previousTotalReps += set.reps;
        }
        progress.previousSetCount = progress.previousSets.size();
    }

    public static final class LoggedSetResult {
        public final long id;
        public final PrCalculator.PersonalRecords personalRecords;

        public LoggedSetResult(long id, PrCalculator.PersonalRecords personalRecords) {
            this.id = id;
            this.personalRecords = personalRecords;
        }
    }
}
