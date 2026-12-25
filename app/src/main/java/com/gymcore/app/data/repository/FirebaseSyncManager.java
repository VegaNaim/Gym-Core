package com.gymcore.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.Observer;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.billing.EntitlementsManager;
import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealGroupEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.data.local.WorkoutSessionEntity;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class FirebaseSyncManager {
    private static final String TAG = "GymCoreSync";
    public static final long SYNC_TIMEOUT_MS = 18_000L;
    private static final String KEY_INITIAL_BACKUP_COMPLETE = "initial_backup_complete";
    private static final String KEY_LAST_SUCCESSFUL_SYNC_MS = "last_successful_sync_ms";

    public enum SyncErrorReason {
        OFFLINE,
        TIMEOUT,
        PERMISSION_DENIED,
        UNAUTHENTICATED,
        PRO_REQUIRED,
        PAUSED,
        UNKNOWN
    }

    public static final class SyncException extends Exception {
        @NonNull
        public final SyncErrorReason reason;

        public SyncException(@NonNull SyncErrorReason reason, @NonNull String message) {
            super(message);
            this.reason = reason;
        }

        public SyncException(@NonNull SyncErrorReason reason, @NonNull String message, @Nullable Throwable cause) {
            super(message, cause);
            this.reason = reason;
        }
    }

    /**
     * Pure JVM-testable lifecycle gate guaranteeing that the syncing lock is always released
     * and the completion callback is invoked exactly once even on Throwable or timeout.
     */
    public static final class SyncLifecycleGate {
        private final AtomicBoolean syncing = new AtomicBoolean(false);

        public boolean isSyncing() {
            return syncing.get();
        }

        public boolean tryAcquire() {
            return syncing.compareAndSet(false, true);
        }

        public void runProtected(@NonNull Runnable work, @NonNull Consumer<Throwable> onComplete) {
            if (!tryAcquire()) {
                onComplete.accept(new SyncException(SyncErrorReason.UNKNOWN, "Sync already in progress"));
                return;
            }
            AtomicBoolean notified = new AtomicBoolean(false);
            Throwable caught = null;
            try {
                work.run();
            } catch (Throwable t) {
                caught = t;
            } finally {
                syncing.set(false);
                if (notified.compareAndSet(false, true)) {
                    onComplete.accept(caught);
                }
            }
        }
    }

    @NonNull
    public static SyncErrorReason classifyError(@Nullable Throwable error) {
        if (error == null) {
            return SyncErrorReason.UNKNOWN;
        }
        if (error instanceof SyncException) {
            return ((SyncException) error).reason;
        }
        if (error instanceof TimeoutException) {
            return SyncErrorReason.TIMEOUT;
        }
        if (error instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) error).getCode();
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return SyncErrorReason.PERMISSION_DENIED;
            }
            if (code == FirebaseFirestoreException.Code.UNAUTHENTICATED) {
                return SyncErrorReason.UNAUTHENTICATED;
            }
            if (code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) {
                return SyncErrorReason.TIMEOUT;
            }
            if (code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                return SyncErrorReason.OFFLINE;
            }
        }
        Throwable cause = error.getCause();
        if (cause != null && cause != error) {
            SyncErrorReason causeReason = classifyError(cause);
            if (causeReason != SyncErrorReason.UNKNOWN) {
                return causeReason;
            }
        }
        String msg = error.getMessage() == null ? "" : error.getMessage().toUpperCase(java.util.Locale.US);
        if (msg.contains("PERMISSION_DENIED") || msg.contains("MISSING OR INSUFFICIENT PERMISSIONS")) {
            return SyncErrorReason.PERMISSION_DENIED;
        }
        if (msg.contains("UNAUTHENTICATED") || msg.contains("AUTH")) {
            return SyncErrorReason.UNAUTHENTICATED;
        }
        if (msg.contains("TIMEOUT") || msg.contains("DEADLINE_EXCEEDED")) {
            return SyncErrorReason.TIMEOUT;
        }
        if (msg.contains("OFFLINE") || msg.contains("UNAVAILABLE") || msg.contains("UNABLE TO RESOLVE HOST")) {
            return SyncErrorReason.OFFLINE;
        }
        return SyncErrorReason.UNKNOWN;
    }
    private static final String KEY_LAST_SYNC_ROUTINES = "last_sync_routines";
    private static final String KEY_LAST_SYNC_SESSIONS = "last_sync_sessions";
    private static final String KEY_LAST_SYNC_SET_LOGS = "last_sync_set_logs";
    private static final String KEY_LAST_SYNC_MEALS = "last_sync_meals";
    private static final String KEY_LAST_SYNC_MEAL_GROUPS = "last_sync_meal_groups";
    private static final String KEY_LAST_SYNC_BODY_MEASUREMENTS = "last_sync_body_measurements";
    /** Server-authoritative cursors (FieldValue.serverTimestamp), independent of device clocks. */
    private static final String SERVER_CURSOR_PREFIX = "server_cursor_";
    public static final String FIELD_SERVER_UPDATED_AT = "serverUpdatedAt";
    /** Small overlap re-reads documents committed concurrently around the cursor; merges are idempotent. */
    public static final long SERVER_CURSOR_OVERLAP_MS = 2_000L;
    private static final long INITIAL_EMPTY_WATERMARK_MARGIN_MS = 60_000L;

    private static final Map<String, FirebaseSyncManager> INSTANCES = new HashMap<>();

    private final Context appContext;
    private final AppDatabase database;
    private final SharedPreferences syncPreferences;
    private final BillingManager billingManager;
    private final Observer<Boolean> proObserver = this::updateContinuousSync;
    private final CollectionReference routines;
    private final CollectionReference sessions;
    private final CollectionReference setLogs;
    private final CollectionReference meals;
    private final CollectionReference mealGroups;
    private final CollectionReference bodyMeasurements;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object syncLock = new Object();
    private final List<Consumer<Exception>> callbacks = new ArrayList<>();
    private final AtomicBoolean isSyncing = new AtomicBoolean(false);
    private boolean syncRequested;
    private volatile boolean syncPaused;
    private ListenerRegistration routinesListener;
    private ListenerRegistration sessionsListener;
    private ListenerRegistration setLogsListener;
    private ListenerRegistration mealsListener;
    private ListenerRegistration mealGroupsListener;
    private ListenerRegistration bodyMeasurementsListener;

    private FirebaseSyncManager(Context context, String userId) {
        appContext = context.getApplicationContext();
        database = AppDatabase.getInstance(appContext, userId);
        syncPreferences = context.getSharedPreferences(
                "cloud_sync_state_" + userId, Context.MODE_PRIVATE);
        billingManager = BillingManager.getInstance(context);
        com.google.firebase.firestore.DocumentReference user =
                FirebaseFirestore.getInstance().collection("users").document(userId);
        routines = user.collection("routines");
        sessions = user.collection("sessions");
        setLogs = user.collection("set_logs");
        meals = user.collection("meals");
        mealGroups = user.collection("meal_groups");
        bodyMeasurements = user.collection("body_measurements");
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

    public long getLastSuccessfulSyncMillis() {
        return Math.max(0L, syncPreferences.getLong(KEY_LAST_SUCCESSFUL_SYNC_MS, 0L));
    }

    private boolean hasActiveNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network active = cm.getActiveNetwork();
            if (active == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void notifyImmediate(@Nullable Consumer<Exception> callback, @Nullable Exception error) {
        if (callback == null) return;
        mainHandler.post(() -> callback.accept(error));
    }

    public void syncAll(@Nullable Consumer<Exception> callback) {
        if (syncPaused) {
            Exception err = new SyncException(SyncErrorReason.PAUSED, "Cloud sync is paused");
            Log.e(TAG, "Sync aborted: paused", err);
            notifyImmediate(callback, err);
            return;
        }
        if (!isCloudSyncAllowed()) {
            Exception err = new SyncException(SyncErrorReason.PRO_REQUIRED,
                    "Continuous cloud sync requires Gym Core Pro after initial backup");
            Log.e(TAG, "Sync blocked by entitlement (free initial backup already complete)", err);
            notifyImmediate(callback, err);
            return;
        }
        if (!hasActiveNetwork()) {
            Exception err = new SyncException(SyncErrorReason.OFFLINE, "No active internet connection");
            Log.e(TAG, "Sync aborted: offline", err);
            notifyImmediate(callback, err);
            return;
        }

        synchronized (syncLock) {
            if (callback != null) {
                callbacks.add(callback);
            }
            if (!isSyncing.compareAndSet(false, true)) {
                syncRequested = true;
                return;
            }
        }

        final AtomicBoolean runCompleted = new AtomicBoolean(false);
        final Runnable timeoutWatchdog = () -> {
            if (runCompleted.compareAndSet(false, true)) {
                Exception timeoutErr = new SyncException(
                        SyncErrorReason.TIMEOUT,
                        "Firestore sync timed out after " + SYNC_TIMEOUT_MS + "ms",
                        new TimeoutException("Sync timeout"));
                Log.e(TAG, "Sync watchdog triggered timeout", timeoutErr);
                finishSync(timeoutErr, false);
            }
        };
        mainHandler.postDelayed(timeoutWatchdog, SYNC_TIMEOUT_MS);

        try {
            // Server-timestamp cursors per collection (0 = full fetch, also the fallback for legacy docs
            // written before serverUpdatedAt existed).
            final long lastRoutinesSync = getServerCursor(KEY_LAST_SYNC_ROUTINES);
            final long lastSessionsSync = getServerCursor(KEY_LAST_SYNC_SESSIONS);
            final long lastSetLogsSync = getServerCursor(KEY_LAST_SYNC_SET_LOGS);
            final long lastMealsSync = getServerCursor(KEY_LAST_SYNC_MEALS);
            final long lastMealGroupsSync = getServerCursor(KEY_LAST_SYNC_MEAL_GROUPS);
            final long lastBodyMeasurementsSync = getServerCursor(KEY_LAST_SYNC_BODY_MEASUREMENTS);

            Task<QuerySnapshot> routinesTask = queryIncremental(routines, lastRoutinesSync);
            Task<QuerySnapshot> sessionsTask = queryIncremental(sessions, lastSessionsSync);
            Task<QuerySnapshot> setLogsTask = queryIncremental(setLogs, lastSetLogsSync);
            Task<QuerySnapshot> mealsTask = queryIncremental(meals, lastMealsSync);
            Task<QuerySnapshot> mealGroupsTask = queryIncremental(mealGroups, lastMealGroupsSync);
            Task<QuerySnapshot> bodyMeasurementsTask = queryIncremental(bodyMeasurements, lastBodyMeasurementsSync);

            // Aísla cada colección con Tasks.whenAllComplete para que un fallo parcial nunca bloquee a las demás
            Tasks.whenAllComplete(
                            routinesTask, sessionsTask, setLogsTask,
                            mealsTask, mealGroupsTask, bodyMeasurementsTask)
                    .addOnCompleteListener(ignored -> AppDatabase.databaseWriteExecutor.execute(() -> {
                        if (runCompleted.get()) return;
                        try {
                            // Meal groups first so synced meals keep their custom group on a second device.
                            CollectionSyncResult mealGroupsResult = syncCollectionSafely(
                                    "meal_groups", KEY_LAST_SYNC_MEAL_GROUPS, lastMealGroupsSync, mealGroupsTask,
                                    (snapshot, writes) -> mergeMealGroups(snapshot, lastMealGroupsSync == 0L, writes));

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

                            CollectionSyncResult bodyMeasurementsResult = syncCollectionSafely(
                                    "body_measurements", KEY_LAST_SYNC_BODY_MEASUREMENTS,
                                    lastBodyMeasurementsSync, bodyMeasurementsTask,
                                    (snapshot, writes) -> mergeBodyMeasurements(
                                            snapshot, lastBodyMeasurementsSync == 0L, writes));

                            List<CollectionSyncResult> results = new ArrayList<>(6);
                            results.add(mealGroupsResult);
                            results.add(routinesResult);
                            results.add(sessionsResult);
                            results.add(setLogsResult);
                            results.add(mealsResult);
                            results.add(bodyMeasurementsResult);

                            List<Task<Void>> allWrites = new ArrayList<>();
                            for (CollectionSyncResult r : results) {
                                allWrites.addAll(r.writeTasks);
                            }

                            Tasks.whenAllComplete(allWrites).addOnCompleteListener(writeDone -> {
                                Exception firstError = null;
                                boolean allCollectionsSucceeded = false;
                                try {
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
                                            persistServerCursor(r.prefKey,
                                                    computeNextServerCursor(r.previousWatermark, r.maxServerUpdatedAtMs));
                                        } else {
                                            Log.e(TAG, "Isolated sync failure in collection '" + r.name + "'", collectionError);
                                            if (firstError == null) {
                                                firstError = collectionError;
                                            }
                                        }
                                    }

                                    allCollectionsSucceeded = succeededCollections == results.size();
                                } catch (Throwable t) {
                                    Log.e(TAG, "Unexpected error finalizing sync writes", t);
                                    firstError = t instanceof Exception
                                            ? (Exception) t
                                            : new SyncException(SyncErrorReason.UNKNOWN, "Sync write finalization failed", t);
                                } finally {
                                    mainHandler.removeCallbacks(timeoutWatchdog);
                                    if (runCompleted.compareAndSet(false, true)) {
                                        finishSync(firstError, allCollectionsSucceeded);
                                    }
                                }
                            });
                        } catch (Throwable t) {
                            Log.e(TAG, "Unexpected error during Room/Firestore merge", t);
                            mainHandler.removeCallbacks(timeoutWatchdog);
                            if (runCompleted.compareAndSet(false, true)) {
                                Exception wrapped = t instanceof Exception
                                        ? (Exception) t
                                        : new SyncException(SyncErrorReason.UNKNOWN, "Sync merge failed", t);
                                finishSync(wrapped, false);
                            }
                        }
                    }));
        } catch (Throwable t) {
            Log.e(TAG, "Unexpected error launching Firestore sync", t);
            mainHandler.removeCallbacks(timeoutWatchdog);
            if (runCompleted.compareAndSet(false, true)) {
                Exception wrapped = t instanceof Exception
                        ? (Exception) t
                        : new SyncException(SyncErrorReason.UNKNOWN, "Sync launch failed", t);
                finishSync(wrapped, false);
            }
        }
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
            QuerySnapshot snapshot = fetchTask.getResult();
            MergeStats stats = merger.merge(snapshot, result.writeTasks);
            for (DocumentSnapshot document : snapshot.getDocuments()) {
                Timestamp serverTs = document.getTimestamp(FIELD_SERVER_UPDATED_AT);
                if (serverTs != null) {
                    result.maxServerUpdatedAtMs = Math.max(
                            result.maxServerUpdatedAtMs, serverTs.toDate().getTime());
                } else if (!stats.uploadedUuids.contains(document.getId())) {
                    // Legacy document without serverUpdatedAt: backfill so future incremental queries see it.
                    result.writeTasks.add(document.getReference()
                            .update(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp()));
                }
            }
            result.maxRemoteUpdatedAt = stats.maxRemoteUpdatedAt;
            result.maxUploadedUpdatedAt = stats.maxUploadedUpdatedAt;
        } catch (Exception exception) {
            result.readOrMergeError = exception;
        }
        return result;
    }

    private static Task<QuerySnapshot> queryIncremental(CollectionReference collection, long lastServerSyncMs) {
        return incrementalQuery(collection, lastServerSyncMs).get(Source.SERVER);
    }

    private static Query incrementalQuery(CollectionReference collection, long lastServerSyncMs) {
        if (lastServerSyncMs > 0L) {
            return collection
                    .whereGreaterThan(FIELD_SERVER_UPDATED_AT, new Timestamp(new Date(lastServerSyncMs)))
                    .orderBy(FIELD_SERVER_UPDATED_AT, Query.Direction.ASCENDING);
        }
        return collection;
    }

    private long getServerCursor(String key) {
        return Math.max(0L, syncPreferences.getLong(SERVER_CURSOR_PREFIX + key, 0L));
    }

    private void persistServerCursor(String key, long serverMillis) {
        if (serverMillis > 0L) {
            syncPreferences.edit().putLong(SERVER_CURSOR_PREFIX + key, serverMillis).apply();
        }
    }

    /**
     * Next server cursor = max server timestamp ever received (never moves backwards,
     * never derived from the local device clock).
     */
    public static long computeNextServerCursor(long previousCursor, long maxReceivedServerMillis) {
        return Math.max(Math.max(0L, previousCursor), Math.max(0L, maxReceivedServerMillis));
    }

    /**
     * Legacy (client-clock) watermark kept for backward compatibility of tests/tools.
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
        mealGroupsListener = incrementalListenerQuery(mealGroups, KEY_LAST_SYNC_MEAL_GROUPS)
                .addSnapshotListener(this::onRemoteChange);
        bodyMeasurementsListener = incrementalListenerQuery(bodyMeasurements, KEY_LAST_SYNC_BODY_MEASUREMENTS)
                .addSnapshotListener(this::onRemoteChange);
    }

    private Query incrementalListenerQuery(CollectionReference collection, String prefKey) {
        return incrementalQuery(collection, getServerCursor(prefKey));
    }

    private synchronized void stopContinuousListeners() {
        removeListener(routinesListener);
        removeListener(sessionsListener);
        removeListener(setLogsListener);
        removeListener(mealsListener);
        removeListener(mealGroupsListener);
        removeListener(bodyMeasurementsListener);
        bodyMeasurementsListener = null;
        mealGroupsListener = null;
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
            if (remote.exerciseConfigsJson == null) {
                remote.exerciseConfigsJson = "";
            }
            if (remote.scheduledOrCreatedAt <= 0) {
                remote.scheduledOrCreatedAt = remote.updatedAt;
            }
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

            RoutineEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.routineDao().insert(remote);
            } else if (remote.updatedAt > local.updatedAt) {
                remote.id = local.id;
                database.routineDao().updateFromSync(remote);
            } else if (remote.updatedAt < local.updatedAt) {
                writeRoutine(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            } else if (!local.isSynced) {
                database.routineDao().markSynced(local.uuid, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (RoutineEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeRoutine(local, writes);
                stats.uploadedUuids.add(local.uuid);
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
            } else if (remote.updatedAt > local.updatedAt) {
                remote.id = local.id;
                database.workoutSessionDao().updateFromSync(remote);
            } else if (remote.updatedAt < local.updatedAt) {
                writeSession(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            } else if (!local.isSynced) {
                database.workoutSessionDao().markSynced(local.uuid, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (WorkoutSessionEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeSession(local, writes);
                stats.uploadedUuids.add(local.uuid);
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
            } else if (remote.updatedAt > local.updatedAt) {
                remote.id = local.id;
                database.setLogDao().updateFromSync(remote);
            } else if (remote.updatedAt < local.updatedAt) {
                writeSetLog(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            } else if (!local.isSynced) {
                database.setLogDao().markSynced(local.uuid, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (SetLogEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeSetLog(local, writes);
                stats.uploadedUuids.add(local.uuid);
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
            } else if (remote.updatedAt > local.updatedAt) {
                remote.id = local.id;
                database.mealLogDao().updateFromSync(remote);
            } else if (remote.updatedAt < local.updatedAt) {
                writeMeal(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            } else if (!local.isSynced) {
                database.mealLogDao().markSynced(local.uuid, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (MealLogEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeMeal(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private MergeStats mergeMealGroups(QuerySnapshot snapshot, boolean isFullInitialSync,
                                       List<Task<Void>> writes) {
        MergeStats stats = new MergeStats();
        Map<String, MealGroupEntity> localByUuid = new HashMap<>();
        for (MealGroupEntity local : database.mealGroupDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            MealGroupEntity remote = MealGroupFirestoreMapper.fromMap(document.getId(), document.getData());
            if (remote == null) {
                Log.w(TAG, "Skipping invalid meal group document: " + document.getId());
                continue;
            }
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

            MealGroupEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.mealGroupDao().insertIgnore(remote);
            } else if (remote.updatedAt > local.updatedAt) {
                remote.id = local.id;
                database.mealGroupDao().updateFromSync(remote);
            } else if (remote.updatedAt < local.updatedAt) {
                writeMealGroup(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            } else if (!local.isSynced) {
                database.mealGroupDao().markSynced(local.uuid, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (MealGroupEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeMealGroup(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private void writeMealGroup(MealGroupEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = MealGroupFirestoreMapper.toMap(entity);
        values.put(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp());
        Task<Void> write = mealGroups.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.mealGroupDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private MergeStats mergeBodyMeasurements(QuerySnapshot snapshot, boolean isFullInitialSync,
                                             List<Task<Void>> writes) {
        MergeStats stats = new MergeStats();
        Map<String, BodyMeasurementEntity> localByUuid = new HashMap<>();
        for (BodyMeasurementEntity local : database.bodyMeasurementDao().getAllForSync()) {
            localByUuid.put(local.uuid, local);
        }

        Set<String> remoteUuids = new HashSet<>();
        for (DocumentSnapshot document : snapshot.getDocuments()) {
            Timestamp serverTs = document.getTimestamp(FIELD_SERVER_UPDATED_AT);
            long serverMillis = serverTs != null ? serverTs.toDate().getTime() : 0L;
            BodyMeasurementEntity remote = BodyMeasurementFirestoreMapper.fromMap(
                    document.getId(), document.getData(), serverMillis);
            if (remote == null) {
                Log.w(TAG, "Skipping invalid body measurement document: " + document.getId());
                continue;
            }
            stats.maxRemoteUpdatedAt = Math.max(stats.maxRemoteUpdatedAt, remote.updatedAt);

            BodyMeasurementEntity local = localByUuid.remove(remote.uuid);
            if (local == null) {
                database.bodyMeasurementDao().insertIgnore(remote);
            } else if (remote.updatedAt > local.updatedAt) {
                remote.id = local.id;
                database.bodyMeasurementDao().updateFromSync(remote);
            } else if (remote.updatedAt < local.updatedAt) {
                writeBodyMeasurement(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            } else if (!local.isSynced) {
                database.bodyMeasurementDao().markSynced(local.uuid, local.updatedAt);
            }
            remoteUuids.add(remote.uuid);
        }

        for (BodyMeasurementEntity local : localByUuid.values()) {
            if (!local.isSynced || (isFullInitialSync && !remoteUuids.contains(local.uuid))) {
                writeBodyMeasurement(local, writes);
                stats.uploadedUuids.add(local.uuid);
                stats.maxUploadedUpdatedAt = Math.max(stats.maxUploadedUpdatedAt, local.updatedAt);
            }
        }
        return stats;
    }

    private void writeBodyMeasurement(BodyMeasurementEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = BodyMeasurementFirestoreMapper.toMap(entity);
        values.put(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp());
        Task<Void> write = bodyMeasurements.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.bodyMeasurementDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private void writeRoutine(RoutineEntity entity, List<Task<Void>> writes) {
        Map<String, Object> values = new HashMap<>();
        values.put("uuid", entity.uuid);
        values.put("name", entity.name);
        values.put("notes", entity.notes);
        values.put("exerciseNames", entity.exerciseNames);
        values.put("exerciseConfigsJson", entity.exerciseConfigsJson == null ? "" : entity.exerciseConfigsJson);
        values.put("category", entity.category == null ? "" : entity.category);
        values.put("scheduledOrCreatedAt", entity.scheduledOrCreatedAt);
        values.put("updatedAt", entity.updatedAt);
        values.put("isDeleted", entity.isDeleted);
        values.put(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp());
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
        values.put(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp());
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
        values.put(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp());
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
        values.put(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp());
        Task<Void> write = meals.document(entity.uuid).set(values);
        markSyncedAfterWrite(write, () ->
                database.mealLogDao().markSynced(entity.uuid, entity.updatedAt));
        writes.add(write);
    }

    private static void markSyncedAfterWrite(Task<Void> write, Runnable markSynced) {
        write.addOnSuccessListener(ignored ->
                AppDatabase.databaseWriteExecutor.execute(markSynced));
    }

    /**
     * Permanently deletes every Firestore document belonging to the signed-in user
     * across all 6 subcollections plus the root user document, pauses continuous sync,
     * and clears local sync watermarks.
     */
    public void deleteAllUserCloudData(@NonNull Consumer<Exception> callback) {
        syncPaused = true;
        stopContinuousListeners();
        CollectionReference[] allCollections = {
                routines, sessions, setLogs, meals, mealGroups, bodyMeasurements
        };
        List<Task<QuerySnapshot>> fetchTasks = new ArrayList<>(allCollections.length);
        for (CollectionReference col : allCollections) {
            fetchTasks.add(col.get());
        }
        Tasks.whenAllComplete(fetchTasks).addOnCompleteListener(allSnapshotsTask -> {
            List<Task<Void>> deleteTasks = new ArrayList<>();
            for (Task<QuerySnapshot> snapTask : fetchTasks) {
                if (snapTask.isSuccessful() && snapTask.getResult() != null) {
                    for (DocumentSnapshot doc : snapTask.getResult().getDocuments()) {
                        deleteTasks.add(doc.getReference().delete());
                    }
                }
            }
            deleteTasks.add(routines.getParent().delete());
            Tasks.whenAllComplete(deleteTasks).addOnCompleteListener(deleteAllTask -> {
                syncPreferences.edit().clear().apply();
                Exception firstError = null;
                for (Task<Void> dt : deleteTasks) {
                    if (!dt.isSuccessful() && dt.getException() != null) {
                        firstError = dt.getException();
                        break;
                    }
                }
                final Exception finalError = firstError;
                mainHandler.post(() -> callback.accept(finalError));
            });
        });
    }

    private void finishSync(@Nullable Exception error, boolean allCollectionsSucceeded) {
        try {
            if (allCollectionsSucceeded) {
                SharedPreferences.Editor editor = syncPreferences.edit()
                        .putLong(KEY_LAST_SUCCESSFUL_SYNC_MS, System.currentTimeMillis());
                if (!syncPreferences.getBoolean(KEY_INITIAL_BACKUP_COMPLETE, false)) {
                    editor.putBoolean(KEY_INITIAL_BACKUP_COMPLETE, true);
                }
                editor.apply();
            }
            if (error != null) {
                Log.e(TAG, "Firebase synchronization completed with error.", error);
            }
        } finally {
            List<Consumer<Exception>> completedCallbacks;
            boolean runAgain;
            synchronized (syncLock) {
                completedCallbacks = new ArrayList<>(callbacks);
                callbacks.clear();
                isSyncing.set(false);
                runAgain = syncRequested && error == null;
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

    private static final class MergeStats {
        long maxRemoteUpdatedAt = 0L;
        long maxUploadedUpdatedAt = 0L;
        final Set<String> uploadedUuids = new HashSet<>();
    }

    private static final class CollectionSyncResult {
        final String name;
        final String prefKey;
        final long previousWatermark;
        final List<Task<Void>> writeTasks = new ArrayList<>();
        long maxRemoteUpdatedAt = 0L;
        long maxUploadedUpdatedAt = 0L;
        long maxServerUpdatedAtMs = 0L;
        @Nullable
        Exception readOrMergeError;

        CollectionSyncResult(String name, String prefKey, long previousWatermark) {
            this.name = name;
            this.prefKey = prefKey;
            this.previousWatermark = previousWatermark;
        }
    }
}
