package com.gymcore.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.lifecycle.Observer;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.billing.EntitlementsManager;
import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class FirebaseSyncManager {
    private static final String TAG = "FirebaseSyncManager";
    private static final Map<String, FirebaseSyncManager> INSTANCES = new HashMap<>();

    private final AppDatabase database;
    private final SharedPreferences syncPreferences;
    private final BillingManager billingManager;
    private final Observer<Boolean> proObserver = this::updateContinuousSync;
    private final CollectionReference routines;
    private final CollectionReference sessions;
    private final CollectionReference setLogs;
    private final CollectionReference meals;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object syncLock = new Object();
    private final List<Consumer<Exception>> callbacks = new ArrayList<>();
    private boolean syncing;
    private boolean syncRequested;
    private volatile boolean syncPaused;
    private ListenerRegistration routinesListener;
    private ListenerRegistration sessionsListener;
    private ListenerRegistration setLogsListener;
    private ListenerRegistration mealsListener;

    private FirebaseSyncManager(Context context, String userId) {
        database = AppDatabase.getInstance(context, userId);
        syncPreferences = context.getSharedPreferences(
                "cloud_sync_state_" + userId, Context.MODE_PRIVATE);
        billingManager = BillingManager.getInstance(context);
        com.google.firebase.firestore.DocumentReference user =
                FirebaseFirestore.getInstance().collection("users").document(userId);
        routines = user.collection("routines");
        sessions = user.collection("sessions");
        setLogs = user.collection("set_logs");
        meals = user.collection("meals");
        billingManager.getIsProUser().observeForever(proObserver);
    }

    public static synchronized FirebaseSyncManager getInstance(Context context, String userId) {
        FirebaseSyncManager manager = INSTANCES.get(userId);
        if (manager == null) {
            manager = new FirebaseSyncManager(context.getApplicationContext(), userId);
            INSTANCES.put(userId, manager);
        }
        return manager;
    }

    public void syncAll(@Nullable Consumer<Exception> callback) {
        if (syncPaused || !isCloudSyncAllowed()) {
            return;
        }
        synchronized (syncLock) {
            if (callback != null) {
                callbacks.add(callback);
            }
            if (syncing) {
                syncRequested = true;
                return;
            }
            syncing = true;
        }

        Task<QuerySnapshot> routinesTask = routines.get(Source.SERVER);
        Task<QuerySnapshot> sessionsTask = sessions.get(Source.SERVER);
        Task<QuerySnapshot> setLogsTask = setLogs.get(Source.SERVER);
        Task<QuerySnapshot> mealsTask = meals.get(Source.SERVER);
        Tasks.whenAll(routinesTask, sessionsTask, setLogsTask, mealsTask)
                .addOnSuccessListener(ignored -> AppDatabase.databaseWriteExecutor.execute(() -> {
                    try {
                        List<Task<Void>> writes = new ArrayList<>();
                        mergeRoutines(routinesTask.getResult(), writes);
                        mergeSessions(sessionsTask.getResult(), writes);
                        mergeSetLogs(setLogsTask.getResult(), writes);
                        mergeMeals(mealsTask.getResult(), writes);
                        Tasks.whenAll(writes).addOnCompleteListener(task ->
                                finishSync(task.isSuccessful() ? null : task.getException()));
                    } catch (Exception exception) {
                        finishSync(exception);
                    }
                }))
                .addOnFailureListener(this::finishSync);
    }

    private boolean isCloudSyncAllowed() {
        boolean isPro = Boolean.TRUE.equals(billingManager.getIsProUser().getValue());
        boolean initialBackupComplete = syncPreferences.getBoolean("initial_backup_complete", false);
        return EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP,
                isPro,
                initialBackupComplete
        ) || EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.CONTINUOUS_CLOUD_SYNC,
                isPro,
                initialBackupComplete
        );
    }

    private void updateContinuousSync(Boolean isPro) {
        if (syncPaused) {
            stopContinuousListeners();
            return;
        }
        if (Boolean.TRUE.equals(isPro)) {
            startContinuousListeners();
            syncAll(null);
        } else {
            stopContinuousListeners();
        }
    }

    public void pauseSync() {
        syncPaused = true;
        stopContinuousListeners();
    }

    public void resumeSync() {
        syncPaused = false;
        if (Boolean.TRUE.equals(billingManager.getIsProUser().getValue())) {
            startContinuousListeners();
        }
    }

    private synchronized void startContinuousListeners() {
        if (routinesListener != null) {
            return;
        }
        routinesListener = routines.addSnapshotListener(this::onRemoteChange);
        sessionsListener = sessions.addSnapshotListener(this::onRemoteChange);
        setLogsListener = setLogs.addSnapshotListener(this::onRemoteChange);
        mealsListener = meals.addSnapshotListener(this::onRemoteChange);
    }

    private synchronized void stopContinuousListeners() {
        removeListener(routinesListener);
        removeListener(sessionsListener);
        removeListener(setLogsListener);
        removeListener(mealsListener);
        routinesListener = null;
        sessionsListener = null;
        setLogsListener = null;
        mealsListener = null;
    }

    private void onRemoteChange(QuerySnapshot snapshot, Exception error) {
        if (error != null) {
            Log.e(TAG, "Continuous cloud synchronization listener failed.", error);
        } else if (snapshot != null) {
            syncAll(null);
        }
    }

    private static void removeListener(@Nullable ListenerRegistration listener) {
        if (listener != null) {
            listener.remove();
        }
    }

    private void mergeRoutines(QuerySnapshot snapshot, List<Task<Void>> writes) {
        Map<String, RoutineEntity> localByUuid = new HashMap<>();
        for (RoutineEntity local : database.routineDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            RoutineEntity remote = document.toObject(RoutineEntity.class);
            if (remote == null) {
                throw invalidDocument("routine", document.getId());
            }
            remote.uuid = document.getId();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));

            RoutineEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.routineDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.routineDao().updateFromSync(remote);
            } else {
                writeRoutine(local, writes);
            }
            remoteUuids.add(remote.uuid);
        }

        for (RoutineEntity local : localByUuid.values()) {
            if (!remoteUuids.contains(local.uuid)) {
                writeRoutine(local, writes);
            }
        }
    }

    private void mergeSessions(QuerySnapshot snapshot, List<Task<Void>> writes) {
        Map<String, WorkoutSessionEntity> localByUuid = new HashMap<>();
        for (WorkoutSessionEntity local : database.workoutSessionDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            WorkoutSessionEntity remote = document.toObject(WorkoutSessionEntity.class);
            if (remote == null) {
                throw invalidDocument("session", document.getId());
            }
            remote.uuid = document.getId();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));
            RoutineEntity routine = remote.routineUuid == null
                    ? null
                    : database.routineDao().getByUuid(remote.routineUuid);
            remote.routineId = routine == null ? null : routine.id;

            WorkoutSessionEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.workoutSessionDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.workoutSessionDao().updateFromSync(remote);
            } else {
                writeSession(local, writes);
            }
            remoteUuids.add(remote.uuid);
        }

        for (WorkoutSessionEntity local : localByUuid.values()) {
            if (!remoteUuids.contains(local.uuid)) {
                writeSession(local, writes);
            }
        }
    }

    private void mergeSetLogs(QuerySnapshot snapshot, List<Task<Void>> writes) {
        Map<String, SetLogEntity> localByUuid = new HashMap<>();
        for (SetLogEntity local : database.setLogDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            SetLogEntity remote = document.toObject(SetLogEntity.class);
            if (remote == null) {
                throw invalidDocument("set log", document.getId());
            }
            remote.uuid = document.getId();
            remote.setType = SetType.fromValue(remote.setType).name();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));

            WorkoutSessionEntity session = database.workoutSessionDao().getByUuid(remote.sessionUuid);
            if (session == null) {
                throw new IllegalStateException(
                        "Firestore set log " + document.getId() + " has no matching session."
                );
            }
            remote.sessionId = session.id;

            SetLogEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.setLogDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.setLogDao().updateFromSync(remote);
            } else {
                writeSetLog(local, writes);
            }
            remoteUuids.add(remote.uuid);
        }

        for (SetLogEntity local : localByUuid.values()) {
            if (!remoteUuids.contains(local.uuid)) {
                writeSetLog(local, writes);
            }
        }
    }

    private void mergeMeals(QuerySnapshot snapshot, List<Task<Void>> writes) {
        Map<String, MealLogEntity> localByUuid = new HashMap<>();
        for (MealLogEntity local : database.mealLogDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            MealLogEntity remote = document.toObject(MealLogEntity.class);
            if (remote == null) {
                throw invalidDocument("meal", document.getId());
            }
            try {
                remote.mealType = MealType.valueOf(remote.mealType).name();
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw invalidDocument("meal", document.getId());
            }
            if (remote.foodName == null || !Double.isFinite(remote.calories)
                    || !Double.isFinite(remote.proteinGrams) || !Double.isFinite(remote.carbsGrams)
                    || !Double.isFinite(remote.fatGrams)) {
                throw invalidDocument("meal", document.getId());
            }
            remote.uuid = document.getId();
            remote.isSynced = true;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));

            MealLogEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                remote.id = database.mealLogDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.mealLogDao().updateFromSync(remote);
            } else {
                writeMeal(local, writes);
            }
            remoteUuids.add(remote.uuid);
        }

        for (MealLogEntity local : localByUuid.values()) {
            if (!remoteUuids.contains(local.uuid)) {
                writeMeal(local, writes);
            }
        }
    }

    private void writeRoutine(RoutineEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = new HashMap<>();
        values.put("uuid", entity.uuid);
        values.put("name", entity.name);
        values.put("notes", entity.notes);
        values.put("exerciseNames", entity.exerciseNames);
        values.put("updatedAt", entity.updatedAt);
        values.put("isDeleted", entity.isDeleted);
        Task<Void> write = routines.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.routineDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private void writeSession(WorkoutSessionEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = new HashMap<>();
        values.put("uuid", entity.uuid);
        values.put("routineUuid", entity.routineUuid);
        values.put("sessionName", entity.sessionName);
        values.put("startTimestamp", entity.startTimestamp);
        values.put("durationSeconds", entity.durationSeconds);
        values.put("isFinished", entity.isFinished);
        values.put("updatedAt", entity.updatedAt);
        values.put("isDeleted", entity.isDeleted);
        Task<Void> write = sessions.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.workoutSessionDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private void writeSetLog(SetLogEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = new HashMap<>();
        values.put("uuid", entity.uuid);
        values.put("sessionUuid", entity.sessionUuid);
        values.put("exerciseName", entity.exerciseName);
        values.put("setNumber", entity.setNumber);
        values.put("weightKg", entity.weightKg);
        values.put("reps", entity.reps);
        values.put("setType", SetType.fromValue(entity.setType).name());
        values.put("isCompleted", entity.isCompleted);
        values.put("notes", entity.notes);
        values.put("updatedAt", entity.updatedAt);
        values.put("isDeleted", entity.isDeleted);
        Task<Void> write = setLogs.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.setLogDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private void writeMeal(MealLogEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = new HashMap<>();
        values.put("uuid", entity.uuid);
        values.put("dateEpochMillis", entity.dateEpochMillis);
        values.put("mealType", entity.mealType);
        values.put("foodName", entity.foodName);
        values.put("calories", entity.calories);
        values.put("proteinGrams", entity.proteinGrams);
        values.put("carbsGrams", entity.carbsGrams);
        values.put("fatGrams", entity.fatGrams);
        values.put("updatedAt", entity.updatedAt);
        values.put("isDeleted", entity.isDeleted);
        Task<Void> write = meals.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.mealLogDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private static void markSyncedAfterWrite(Task<Void> write, Runnable markSynced) {
        write.addOnSuccessListener(ignored ->
                AppDatabase.databaseWriteExecutor.execute(markSynced));
    }

    private static IllegalStateException invalidDocument(String type, String id) {
        return new IllegalStateException(
                "Firestore returned an invalid " + type + " document: " + id
        );
    }

    private void finishSync(@Nullable Exception error) {
        if (error == null && !syncPreferences.getBoolean("initial_backup_complete", false)) {
            syncPreferences.edit().putBoolean("initial_backup_complete", true).apply();
        }
        if (error != null) {
            Log.e(TAG, "Firebase synchronization failed.", error);
        }

        List<Consumer<Exception>> completedCallbacks;
        boolean runAgain;
        synchronized (syncLock) {
            completedCallbacks = new ArrayList<>(callbacks);
            callbacks.clear();
            syncing = false;
            runAgain = syncRequested;
            syncRequested = false;
        }

        Exception syncError = error;
        for (Consumer<Exception> callback : completedCallbacks) {
            mainHandler.post(() -> callback.accept(syncError));
        }
        if (runAgain) {
            syncAll(null);
        }
    }
}
