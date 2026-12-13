package com.gymcore.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.Observer;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.billing.EntitlementsManager;
import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.data.local.RoutineCategory;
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
    private static final String KEY_INITIAL_BACKUP_COMPLETE = "initial_backup_complete";
    private static final String KEY_LAST_SYNC_ROUTINES = "last_sync_routines";
    private static final String KEY_LAST_SYNC_SESSIONS = "last_sync_sessions";
    private static final String KEY_LAST_SYNC_SET_LOGS = "last_sync_set_logs";
    private static final String KEY_LAST_SYNC_MEALS = "last_sync_meals";
    private static final long INITIAL_EMPTY_WATERMARK_MARGIN_MS = 60_000L;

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

        final long lastRoutinesSync = getLastSyncTimestamp(KEY_LAST_SYNC_ROUTINES);
        final long lastSessionsSync = getLastSyncTimestamp(KEY_LAST_SYNC_SESSIONS);
        final long lastSetLogsSync = getLastSyncTimestamp(KEY_LAST_SYNC_SET_LOGS);
        final long lastMealsSync = getLastSyncTimestamp(KEY_LAST_SYNC_MEALS);

        Task<QuerySnapshot> routinesTask = queryIncremental(routines, lastRoutinesSync);
        Task<QuerySnapshot> sessionsTask = queryIncremental(sessions, lastSessionsSync);
        Task<QuerySnapshot> setLogsTask = queryIncremental(setLogs, lastSetLogsSync);
        Task<QuerySnapshot> mealsTask = queryIncremental(meals, lastMealsSync);

        // Aísla cada colección con Tasks.whenAllComplete para que un fallo parcial nunca bloquee a las demás
        Tasks.whenAllComplete(routinesTask, sessionsTask, setLogsTask, mealsTask)
                .addOnCompleteListener(ignored -> AppDatabase.databaseWriteExecutor.execute(() -> {
                    long syncStartMs = System.currentTimeMillis();
                    CollectionSyncResult routinesResult = syncCollectionSafely(
                            "routines", KEY_LAST_SYNC_ROUTINES, lastRoutinesSync, routinesTask,
                            (snapshot, writes) -> mergeRoutines(snapshot, lastRoutinesSync == 0L, writes));

                    CollectionSyncResult sessionsResult = syncCollectionSafely(
                            "sessions", KEY_LAST_SYNC_SESSIONS, lastSessionsSync, sessionsTask,
                            (snapshot, writes) -> mergeSessions(snapshot, lastSessionsSync == 0L, writes));

                    CollectionSyncResult setLogsResult = syncCollectionSafely(
                            "set_logs", KEY_LAST_SYNC_SET_LOGS, lastSetLogsSync, setLogsTask,
                            (snapshot, writes) -> mergeSetLogs(snapshot, lastSetLogsSync == 0L, writes));

                    CollectionSyncResult mealsResult = syncCollectionSafely(
                            "meals", KEY_LAST_SYNC_MEALS, lastMealsSync, mealsTask,
                            (snapshot, writes) -> mergeMeals(snapshot, lastMealsSync == 0L, writes));

                    List<CollectionSyncResult> results = new ArrayList<>(4);
                    results.add(routinesResult);
                    results.add(sessionsResult);
                    results.add(setLogsResult);
                    results.add(mealsResult);

                    List<Task<Void>> allWrites = new ArrayList<>();
                    for (CollectionSyncResult r : results) {
                        allWrites.addAll(r.writeTasks);
                    }

                    Tasks.whenAllComplete(allWrites).addOnCompleteListener(writeDone -> {
                        Exception firstError = null;
                        int succeededCollections = 0;

                        for (CollectionSyncResult r : results) {
                            Exception collectionError = r.readOrMergeError;
                            if (collectionError == null) {
                                for (Task<Void> writeTask : r.writeTasks) {
                                    if (!writeTask.isSuccessful()) {
                                        collectionError = writeTask.getException() != null
                                                ? writeTask.getException()
                                                : new IllegalStateException("Write failed in " + r.name);
                                        break;
                                    }
                                }
                            }

                            if (collectionError == null) {
                                succeededCollections++;
                                long nextWatermark = computeNextWatermark(
                                        r.previousWatermark,
                                        r.maxRemoteUpdatedAt,
                                        r.maxUploadedUpdatedAt,
                                        syncStartMs
                                );
                                persistLastSyncTimestamp(r.prefKey, nextWatermark);
                            } else {
                                Log.e(TAG, "Isolated sync failure in collection '" + r.name + "'", collectionError);
                                if (firstError == null) {
                                    firstError = collectionError;
                                }
                            }
                        }

                        boolean allCollectionsSucceeded = succeededCollections == results.size();
                        finishSync(firstError, allCollectionsSucceeded);
                    });
                }));
    }

    private interface CollectionMerger {
        MergeStats merge(@NonNull QuerySnapshot snapshot, @NonNull List<Task<Void>> writes);
    }

    private CollectionSyncResult syncCollectionSafely(
            String name,
            String prefKey,
            long previousWatermark,
            Task<QuerySnapshot> fetchTask,
            CollectionMerger merger
    ) {
        CollectionSyncResult result = new CollectionSyncResult(name, prefKey, previousWatermark);
        if (!fetchTask.isSuccessful() || fetchTask.getResult() == null) {
            result.readOrMergeError = fetchTask.getException() != null
                    ? fetchTask.getException()
                    : new IllegalStateException("Firestore query failed for " + name);
            return result;
        }
        try {
            MergeStats stats = merger.merge(fetchTask.getResult(), result.writeTasks);
            result.maxRemoteUpdatedAt = stats.maxRemoteUpdatedAt;
            result.maxUploadedUpdatedAt = stats.maxUploadedUpdatedAt;
        } catch (Exception exception) {
            result.readOrMergeError = exception;
        }
        return result;
    }

    private static Task<QuerySnapshot> queryIncremental(CollectionReference collection, long lastSyncMs) {
        if (lastSyncMs > 0L) {
            return collection.whereGreaterThan("updatedAt", lastSyncMs).get(Source.SERVER);
        }
        return collection.get(Source.SERVER);
    }

    private long getLastSyncTimestamp(String key) {
        return Math.max(0L, syncPreferences.getLong(key, 0L));
    }

    private void persistLastSyncTimestamp(String key, long timestamp) {
        if (timestamp > 0L) {
            syncPreferences.edit().putLong(key, timestamp).apply();
        }
    }

    /**
     * Pure deterministic watermark calculation for incremental Firestore queries.
     */
    public static long computeNextWatermark(
            long previousWatermark,
            long maxRemoteUpdatedAt,
            long maxUploadedUpdatedAt,
            long nowMillis
    ) {
        long observedMax = Math.max(previousWatermark, Math.max(maxRemoteUpdatedAt, maxUploadedUpdatedAt));
        if (observedMax > 0L) {
            return observedMax;
        }
        return Math.max(1L, nowMillis - INITIAL_EMPTY_WATERMARK_MARGIN_MS);
    }

    private boolean isCloudSyncAllowed() {
        boolean isPro = Boolean.TRUE.equals(billingManager.getIsProUser().getValue());
        boolean initialBackupComplete = syncPreferences.getBoolean(KEY_INITIAL_BACKUP_COMPLETE, false);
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
        routinesListener = incrementalListenerQuery(routines, KEY_LAST_SYNC_ROUTINES)
                .addSnapshotListener(this::onRemoteChange);
        sessionsListener = incrementalListenerQuery(sessions, KEY_LAST_SYNC_SESSIONS)
                .addSnapshotListener(this::onRemoteChange);
        setLogsListener = incrementalListenerQuery(setLogs, KEY_LAST_SYNC_SET_LOGS)
                .addSnapshotListener(this::onRemoteChange);
        mealsListener = incrementalListenerQuery(meals, KEY_LAST_SYNC_MEALS)
                .addSnapshotListener(this::onRemoteChange);
    }

    private Query incrementalListenerQuery(CollectionReference collection, String prefKey) {
        long lastSync = getLastSyncTimestamp(prefKey);
        return lastSync > 0L ? collection.whereGreaterThan("updatedAt", lastSync) : collection;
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
        } else if (snapshot != null && !snapshot.getDocumentChanges().isEmpty()) {
            syncAll(null);
        }
    }

    private static void removeListener(@Nullable ListenerRegistration listener) {
        if (listener != null) {
            listener.remove();
        }
    }

    private MergeStats mergeRoutines(QuerySnapshot snapshot, boolean isFullInitialSync,
                                     List<Task<Void>> writes) {
        MergeStats stats = new MergeStats();
        Map<String, RoutineEntity> localByUuid = new HashMap<>();
        for (RoutineEntity local : database.routineDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            RoutineEntity remote = document.toObject(RoutineEntity.class);
            if (remote == null) {
                Log.w(TAG, "Skipping invalid routine document: " + document.getId());
                continue;
            }
            remote.uuid = document.getId();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));
            remote.category = RoutineCategory.fromRaw(remote.category).getStorageValue();
            if (remote.scheduledOrCreatedAt <= 0) {
                remote.scheduledOrCreatedAt = remote.updatedAt;
            }
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

            RoutineEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.routineDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.routineDao().updateFromSync(remote);
            } else {
                writeRoutine(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (RoutineEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeRoutine(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private MergeStats mergeSessions(QuerySnapshot snapshot, boolean isFullInitialSync,
                                     List<Task<Void>> writes) {
        MergeStats stats = new MergeStats();
        Map<String, WorkoutSessionEntity> localByUuid = new HashMap<>();
        for (WorkoutSessionEntity local : database.workoutSessionDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            WorkoutSessionEntity remote = document.toObject(WorkoutSessionEntity.class);
            if (remote == null) {
                Log.w(TAG, "Skipping invalid session document: " + document.getId());
                continue;
            }
            remote.uuid = document.getId();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));
            remote.category = RoutineCategory.fromRaw(remote.category).getStorageValue();
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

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
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (WorkoutSessionEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeSession(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private MergeStats mergeSetLogs(QuerySnapshot snapshot, boolean isFullInitialSync,
                                    List<Task<Void>> writes) {
        MergeStats stats = new MergeStats();
        Map<String, SetLogEntity> localByUuid = new HashMap<>();
        for (SetLogEntity local : database.setLogDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            SetLogEntity remote = document.toObject(SetLogEntity.class);
            if (remote == null) {
                Log.w(TAG, "Skipping invalid set log document: " + document.getId());
                continue;
            }
            remote.uuid = document.getId();
            remote.setType = SetType.fromValue(remote.setType).name();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));

            WorkoutSessionEntity session = remote.sessionUuid == null
                    ? null
                    : database.workoutSessionDao().getByUuid(remote.sessionUuid);
            if (session == null) {
                Log.w(TAG, "Skipping orphaned Firestore set log without matching session: " + document.getId());
                continue;
            }
            remote.sessionId = session.id;
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

            SetLogEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.setLogDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.setLogDao().updateFromSync(remote);
            } else {
                writeSetLog(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (SetLogEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeSetLog(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private MergeStats mergeMeals(QuerySnapshot snapshot, boolean isFullInitialSync,
                                  List<Task<Void>> writes) {
        MergeStats stats = new MergeStats();
        Map<String, MealLogEntity> localByUuid = new HashMap<>();
        for (MealLogEntity local : database.mealLogDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            MealLogEntity remote = document.toObject(MealLogEntity.class);
            if (remote == null) {
                Log.w(TAG, "Skipping invalid meal document: " + document.getId());
                continue;
            }
            if (remote.mealType == null || remote.mealType.trim().isEmpty()) {
                Log.w(TAG, "Skipping meal with empty mealType: " + document.getId());
                continue;
            }
            String cleanType = remote.mealType.trim();
            try {
                remote.mealType = MealType.valueOf(cleanType.toUpperCase(java.util.Locale.US)).name();
            } catch (IllegalArgumentException ignored) {
                remote.mealType = cleanType;
            }
            remote.mealTag = MealTag.fromRaw(remote.mealTag).getStorageKey();
            if (remote.foodName == null || !Double.isFinite(remote.calories)
                    || !Double.isFinite(remote.proteinGrams) || !Double.isFinite(remote.carbsGrams)
                    || !Double.isFinite(remote.fatGrams)) {
                Log.w(TAG, "Skipping meal with invalid macro values: " + document.getId());
                continue;
            }
            remote.uuid = document.getId();
            remote.isSynced = true;
            remote.id = 0;
            remote.isDeleted = Boolean.TRUE.equals(document.getBoolean("isDeleted"));
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

            MealLogEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                remote.id = database.mealLogDao().insert(remote);
            } else if (remote.updatedAt >= local.updatedAt) {
                remote.id = local.id;
                database.mealLogDao().updateFromSync(remote);
            } else {
                writeMeal(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (MealLogEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeMeal(local, writes);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private void writeRoutine(RoutineEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = new HashMap<>();
        values.put("uuid", entity.uuid);
        values.put("name", entity.name);
        values.put("notes", entity.notes);
        values.put("exerciseNames", entity.exerciseNames);
        values.put("category", entity.category == null ? "" : entity.category);
        values.put("scheduledOrCreatedAt", entity.scheduledOrCreatedAt);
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
        values.put("category", entity.category == null ? "" : entity.category);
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
        values.put("mealTag", entity.mealTag == null ? "" : entity.mealTag);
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

    private void finishSync(@Nullable Exception error, boolean allCollectionsSucceeded) {
        if (allCollectionsSucceeded && !syncPreferences.getBoolean(KEY_INITIAL_BACKUP_COMPLETE, false)) {
            syncPreferences.edit().putBoolean(KEY_INITIAL_BACKUP_COMPLETE, true).apply();
        }
        if (error != null) {
            Log.e(TAG, "Firebase synchronization completed with partial/full error.", error);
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

    private static final class MergeStats {
        long maxRemoteUpdatedAt = 0L;
        long maxUploadedUpdatedAt = 0L;
    }

    private static final class CollectionSyncResult {
        final String name;
        final String prefKey;
        final long previousWatermark;
        final List<Task<Void>> writeTasks = new ArrayList<>();
        long maxRemoteUpdatedAt = 0L;
        long maxUploadedUpdatedAt = 0L;
        @Nullable
        Exception readOrMergeError;

        CollectionSyncResult(String name, String prefKey, long previousWatermark) {
            this.name = name;
            this.prefKey = prefKey;
            this.previousWatermark = previousWatermark;
        }
    }
}
