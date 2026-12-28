package com.gymcore.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.Observer
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.gymcore.app.billing.BillingManager
import com.gymcore.app.billing.EntitlementsManager
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer
import kotlin.math.max

class FirebaseSyncManager private constructor(context: Context, userId: String) {

    enum class SyncErrorReason {
        OFFLINE,
        TIMEOUT,
        PERMISSION_DENIED,
        UNAUTHENTICATED,
        PRO_REQUIRED,
        PAUSED,
        UNKNOWN
    }

    class SyncException : Exception {
        @JvmField
        val reason: SyncErrorReason

        constructor(reason: SyncErrorReason, message: String) : super(message) {
            this.reason = reason
        }

        constructor(reason: SyncErrorReason, message: String, cause: Throwable?) : super(message, cause) {
            this.reason = reason
        }
    }

    /**
     * Pure JVM-testable lifecycle gate guaranteeing that the syncing lock is always released
     * and the completion callback is invoked exactly once even on Throwable or timeout.
     */
    class SyncLifecycleGate {
        private val syncing = AtomicBoolean(false)

        val isSyncing: Boolean
            get() = syncing.get()

        fun tryAcquire(): Boolean = syncing.compareAndSet(false, true)

        fun runProtected(work: Runnable, onComplete: Consumer<Throwable?>) {
            if (!tryAcquire()) {
                onComplete.accept(SyncException(SyncErrorReason.UNKNOWN, "Sync already in progress"))
                return
            }
            val notified = AtomicBoolean(false)
            var caught: Throwable? = null
            try {
                work.run()
            } catch (t: Throwable) {
                caught = t
            } finally {
                syncing.set(false)
                if (notified.compareAndSet(false, true)) {
                    onComplete.accept(caught)
                }
            }
        }
    }

    private fun interface CollectionMerger {
        fun merge(snapshot: QuerySnapshot, writes: MutableList<Task<Void>>): MergeStats
    }

    private class MergeStats {
        var maxRemoteUpdatedAt = 0L
        var maxUploadedUpdatedAt = 0L
        val uploadedUuids = HashSet<String>()
    }

    private class CollectionSyncResult(
        val name: String,
        val prefKey: String,
        val previousWatermark: Long
    ) {
        val writeTasks = ArrayList<Task<Void>>()
        var maxRemoteUpdatedAt = 0L
        var maxUploadedUpdatedAt = 0L
        var maxServerUpdatedAtMs = 0L
        var readOrMergeError: Exception? = null
    }

    private val appContext: Context = context.applicationContext
    private val database: AppDatabase = AppDatabase.getInstance(appContext, userId)
    private val syncPreferences: SharedPreferences = context.getSharedPreferences(
        "cloud_sync_state_$userId",
        Context.MODE_PRIVATE
    )
    private val billingManager: BillingManager = BillingManager.getInstance(context)
    private val proObserver = Observer<Boolean> { _ -> updateContinuousSync(isEffectivePro()) }
    private val remoteEntitlementObserver = Observer<EntitlementsManager.RemoteProEntitlement> {
        updateContinuousSync(isEffectivePro())
    }
    private val entitlementDoc: DocumentReference
    private val routines: CollectionReference
    private val sessions: CollectionReference
    private val setLogs: CollectionReference
    private val meals: CollectionReference
    private val mealGroups: CollectionReference
    private val bodyMeasurements: CollectionReference
    private val mainHandler = Handler(Looper.getMainLooper())
    private val syncLock = Any()
    private val callbacks = ArrayList<Consumer<Exception?>>()
    private val isSyncing = AtomicBoolean(false)
    private var syncRequested = false

    @Volatile
    private var syncPaused = false

    private var routinesListener: ListenerRegistration? = null
    private var sessionsListener: ListenerRegistration? = null
    private var setLogsListener: ListenerRegistration? = null
    private var mealsListener: ListenerRegistration? = null
    private var mealGroupsListener: ListenerRegistration? = null
    private var bodyMeasurementsListener: ListenerRegistration? = null

    init {
        val user = FirebaseFirestore.getInstance().collection("users").document(userId)
        entitlementDoc = user.collection("account").document("entitlement")
        routines = user.collection("routines")
        sessions = user.collection("sessions")
        setLogs = user.collection("set_logs")
        meals = user.collection("meals")
        mealGroups = user.collection("meal_groups")
        bodyMeasurements = user.collection("body_measurements")
        billingManager.isProUser.observeForever(proObserver)
        EntitlementsManager.remoteProState.observeForever(remoteEntitlementObserver)
    }

    val lastSuccessfulSyncMillis: Long
        get() = max(0L, syncPreferences.getLong(KEY_LAST_SUCCESSFUL_SYNC_MS, 0L))

    private fun hasActiveNetwork(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active)
            caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            true
        }
    }

    private fun notifyImmediate(callback: Consumer<Exception?>?, error: Exception?) {
        if (callback == null) return
        mainHandler.post { callback.accept(error) }
    }

    fun syncAll(callback: Consumer<Exception?>?) {
        if (syncPaused) {
            val err = SyncException(SyncErrorReason.PAUSED, "Cloud sync is paused")
            Log.e(TAG, "Sync aborted: paused", err)
            notifyImmediate(callback, err)
            return
        }
        if (!isCloudSyncAllowed()) {
            val err = SyncException(
                SyncErrorReason.PRO_REQUIRED,
                "Continuous cloud sync requires Gym Core Pro after initial backup"
            )
            Log.e(TAG, "Sync blocked by entitlement (free initial backup already complete)", err)
            notifyImmediate(callback, err)
            return
        }
        if (!hasActiveNetwork()) {
            val err = SyncException(SyncErrorReason.OFFLINE, "No active internet connection")
            Log.e(TAG, "Sync aborted: offline", err)
            notifyImmediate(callback, err)
            return
        }

        synchronized(syncLock) {
            if (callback != null) {
                callbacks.add(callback)
            }
            if (!isSyncing.compareAndSet(false, true)) {
                syncRequested = true
                return
            }
        }

        val runCompleted = AtomicBoolean(false)
        val timeoutWatchdog = Runnable {
            if (runCompleted.compareAndSet(false, true)) {
                val timeoutErr = SyncException(
                    SyncErrorReason.TIMEOUT,
                    "Firestore sync timed out after ${SYNC_TIMEOUT_MS}ms",
                    TimeoutException("Sync timeout")
                )
                Log.e(TAG, "Sync watchdog triggered timeout", timeoutErr)
                finishSync(timeoutErr, false)
            }
        }
        mainHandler.postDelayed(timeoutWatchdog, SYNC_TIMEOUT_MS)

        try {
            // Server-timestamp cursors per collection (0 = full fetch, also the fallback for legacy docs
            // written before serverUpdatedAt existed).
            val lastRoutinesSync = getServerCursor(KEY_LAST_SYNC_ROUTINES)
            val lastSessionsSync = getServerCursor(KEY_LAST_SYNC_SESSIONS)
            val lastSetLogsSync = getServerCursor(KEY_LAST_SYNC_SET_LOGS)
            val lastMealsSync = getServerCursor(KEY_LAST_SYNC_MEALS)
            val lastMealGroupsSync = getServerCursor(KEY_LAST_SYNC_MEAL_GROUPS)
            val lastBodyMeasurementsSync = getServerCursor(KEY_LAST_SYNC_BODY_MEASUREMENTS)

            val routinesTask = queryIncremental(routines, lastRoutinesSync)
            val sessionsTask = queryIncremental(sessions, lastSessionsSync)
            val setLogsTask = queryIncremental(setLogs, lastSetLogsSync)
            val mealsTask = queryIncremental(meals, lastMealsSync)
            val mealGroupsTask = queryIncremental(mealGroups, lastMealGroupsSync)
            val bodyMeasurementsTask = queryIncremental(bodyMeasurements, lastBodyMeasurementsSync)

            // Aísla cada colección con Tasks.whenAllComplete para que un fallo parcial nunca bloquee a las demás
            Tasks.whenAllComplete(
                routinesTask, sessionsTask, setLogsTask,
                mealsTask, mealGroupsTask, bodyMeasurementsTask
            ).addOnCompleteListener {
                AppDatabase.databaseWriteExecutor.execute {
                    if (runCompleted.get()) return@execute
                    try {
                        // Meal groups first so synced meals keep their custom group on a second device.
                        val mealGroupsResult = syncCollectionSafely(
                            "meal_groups", KEY_LAST_SYNC_MEAL_GROUPS, lastMealGroupsSync, mealGroupsTask
                        ) { snapshot, writes -> mergeMealGroups(snapshot, lastMealGroupsSync == 0L, writes) }

                        val routinesResult = syncCollectionSafely(
                            "routines", KEY_LAST_SYNC_ROUTINES, lastRoutinesSync, routinesTask
                        ) { snapshot, writes -> mergeRoutines(snapshot, lastRoutinesSync == 0L, writes) }

                        val sessionsResult = syncCollectionSafely(
                            "sessions", KEY_LAST_SYNC_SESSIONS, lastSessionsSync, sessionsTask
                        ) { snapshot, writes -> mergeSessions(snapshot, lastSessionsSync == 0L, writes) }

                        val setLogsResult = syncCollectionSafely(
                            "set_logs", KEY_LAST_SYNC_SET_LOGS, lastSetLogsSync, setLogsTask
                        ) { snapshot, writes -> mergeSetLogs(snapshot, lastSetLogsSync == 0L, writes) }

                        val mealsResult = syncCollectionSafely(
                            "meals", KEY_LAST_SYNC_MEALS, lastMealsSync, mealsTask
                        ) { snapshot, writes -> mergeMeals(snapshot, lastMealsSync == 0L, writes) }

                        val bodyMeasurementsResult = syncCollectionSafely(
                            "body_measurements", KEY_LAST_SYNC_BODY_MEASUREMENTS,
                            lastBodyMeasurementsSync, bodyMeasurementsTask
                        ) { snapshot, writes ->
                            mergeBodyMeasurements(snapshot, lastBodyMeasurementsSync == 0L, writes)
                        }

                        val results = listOf(
                            mealGroupsResult,
                            routinesResult,
                            sessionsResult,
                            setLogsResult,
                            mealsResult,
                            bodyMeasurementsResult
                        )

                        val allWrites = ArrayList<Task<Void>>()
                        for (r in results) {
                            allWrites.addAll(r.writeTasks)
                        }

                        Tasks.whenAllComplete(allWrites).addOnCompleteListener {
                            var firstError: Exception? = null
                            var allCollectionsSucceeded = false
                            try {
                                var succeededCollections = 0
                                for (r in results) {
                                    var collectionError = r.readOrMergeError
                                    if (collectionError == null) {
                                        for (writeTask in r.writeTasks) {
                                            if (!writeTask.isSuccessful) {
                                                collectionError = writeTask.exception
                                                    ?: IllegalStateException("Write failed in ${r.name}")
                                                break
                                            }
                                        }
                                    }

                                    if (collectionError == null) {
                                        succeededCollections++
                                        persistServerCursor(
                                            r.prefKey,
                                            computeNextServerCursor(r.previousWatermark, r.maxServerUpdatedAtMs)
                                        )
                                    } else {
                                        Log.e(
                                            TAG,
                                            "Isolated sync failure in collection '${r.name}'",
                                            collectionError
                                        )
                                        if (firstError == null) {
                                            firstError = collectionError
                                        }
                                    }
                                }
                                allCollectionsSucceeded = succeededCollections == results.size
                            } catch (t: Throwable) {
                                Log.e(TAG, "Unexpected error finalizing sync writes", t)
                                firstError = t as? Exception ?: SyncException(
                                    SyncErrorReason.UNKNOWN,
                                    "Sync write finalization failed",
                                    t
                                )
                            } finally {
                                mainHandler.removeCallbacks(timeoutWatchdog)
                                if (runCompleted.compareAndSet(false, true)) {
                                    finishSync(firstError, allCollectionsSucceeded)
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Unexpected error during Room/Firestore merge", t)
                        mainHandler.removeCallbacks(timeoutWatchdog)
                        if (runCompleted.compareAndSet(false, true)) {
                            val wrapped = t as? Exception ?: SyncException(
                                SyncErrorReason.UNKNOWN,
                                "Sync merge failed",
                                t
                            )
                            finishSync(wrapped, false)
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error launching Firestore sync", t)
            mainHandler.removeCallbacks(timeoutWatchdog)
            if (runCompleted.compareAndSet(false, true)) {
                val wrapped = t as? Exception ?: SyncException(
                    SyncErrorReason.UNKNOWN,
                    "Sync launch failed",
                    t
                )
                finishSync(wrapped, false)
            }
        }
    }

    private fun syncCollectionSafely(
        name: String,
        prefKey: String,
        previousWatermark: Long,
        fetchTask: Task<QuerySnapshot>,
        merger: CollectionMerger
    ): CollectionSyncResult {
        val result = CollectionSyncResult(name, prefKey, previousWatermark)
        val snapshot = if (fetchTask.isSuccessful) fetchTask.result else null
        if (snapshot == null) {
            result.readOrMergeError = fetchTask.exception
                ?: IllegalStateException("Firestore query failed for $name")
            return result
        }
        try {
            val stats = merger.merge(snapshot, result.writeTasks)
            for (document in snapshot.documents) {
                val serverTs = document.getTimestamp(FIELD_SERVER_UPDATED_AT)
                if (serverTs != null) {
                    result.maxServerUpdatedAtMs = max(
                        result.maxServerUpdatedAtMs,
                        serverTs.toDate().time
                    )
                } else if (document.id !in stats.uploadedUuids) {
                    // Legacy document without serverUpdatedAt: backfill so future incremental queries see it.
                    result.writeTasks.add(
                        document.reference.update(FIELD_SERVER_UPDATED_AT, FieldValue.serverTimestamp())
                    )
                }
            }
            result.maxRemoteUpdatedAt = stats.maxRemoteUpdatedAt
            result.maxUploadedUpdatedAt = stats.maxUploadedUpdatedAt
        } catch (exception: Exception) {
            result.readOrMergeError = exception
        }
        return result
    }

    private fun getServerCursor(key: String): Long =
        max(0L, syncPreferences.getLong(SERVER_CURSOR_PREFIX + key, 0L))

    private fun persistServerCursor(key: String, serverMillis: Long) {
        if (serverMillis > 0L) {
            syncPreferences.edit().putLong(SERVER_CURSOR_PREFIX + key, serverMillis).apply()
        }
    }

    private fun isEffectivePro(): Boolean =
        EntitlementsManager.isEffectivePro(appContext, billingManager.isProUser.value == true)

    /**
     * Reads the server-controlled Pro override document at `users/{uid}/account/entitlement`
     * using Source.DEFAULT with a short timeout so the UI never blocks.
     * Does not alter Google Play Billing subscription state.
     */
    @JvmOverloads
    fun refreshRemoteEntitlement(onComplete: Consumer<Boolean>? = null) {
        if (!hasActiveNetwork()) {
            val cachedActive = EntitlementsManager.isRemoteProActive(appContext)
            mainHandler.post { onComplete?.accept(cachedActive) }
            return
        }
        val completed = AtomicBoolean(false)
        val timeoutRunnable = Runnable {
            if (completed.compareAndSet(false, true)) {
                Log.w(TAG, "Remote entitlement fetch timed out after ${ENTITLEMENT_TIMEOUT_MS}ms")
                val cachedActive = EntitlementsManager.isRemoteProActive(appContext)
                onComplete?.accept(cachedActive)
            }
        }
        mainHandler.postDelayed(timeoutRunnable, ENTITLEMENT_TIMEOUT_MS)

        try {
            entitlementDoc.get(Source.DEFAULT).addOnCompleteListener { task ->
                mainHandler.removeCallbacks(timeoutRunnable)
                if (!completed.compareAndSet(false, true)) {
                    return@addOnCompleteListener
                }
                if (task.isSuccessful && task.result != null) {
                    val snapshot = task.result
                    if (snapshot.exists()) {
                        val pro = snapshot.getBoolean("pro") == true
                        val planLabel = snapshot.getString("planLabel")?.trim()?.takeIf { it.isNotBlank() }
                        val rawExpires = snapshot.get("expiresAt")
                        val expiresAt = when (rawExpires) {
                            is Number -> rawExpires.toLong()
                            is Timestamp -> rawExpires.toDate().time
                            else -> 0L
                        }
                        if (pro) {
                            EntitlementsManager.setRemoteProOverride(appContext, true, planLabel, expiresAt)
                        } else {
                            EntitlementsManager.setRemoteProOverride(appContext, false, null, 0L)
                        }
                    } else {
                        EntitlementsManager.setRemoteProOverride(appContext, false, null, 0L)
                    }
                } else {
                    Log.w(TAG, "Unable to read remote entitlement", task.exception)
                }
                val active = EntitlementsManager.isRemoteProActive(appContext)
                mainHandler.post { onComplete?.accept(active) }
            }
        } catch (t: Throwable) {
            mainHandler.removeCallbacks(timeoutRunnable)
            if (completed.compareAndSet(false, true)) {
                Log.w(TAG, "Unexpected error reading remote entitlement", t)
                val cachedActive = EntitlementsManager.isRemoteProActive(appContext)
                mainHandler.post { onComplete?.accept(cachedActive) }
            }
        }
    }

    private fun isCloudSyncAllowed(): Boolean {
        val isPro = isEffectivePro()
        val initialBackupComplete = syncPreferences.getBoolean(KEY_INITIAL_BACKUP_COMPLETE, false)
        return EntitlementsManager.hasAccess(
            EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP,
            isPro,
            initialBackupComplete
        ) || EntitlementsManager.hasAccess(
            EntitlementsManager.Feature.CONTINUOUS_CLOUD_SYNC,
            isPro,
            initialBackupComplete
        )
    }

    private fun updateContinuousSync(isPro: Boolean?) {
        if (syncPaused) {
            stopContinuousListeners()
            return
        }
        if (isPro == true) {
            startContinuousListeners()
            syncAll(null)
        } else {
            stopContinuousListeners()
        }
    }

    fun pauseSync() {
        syncPaused = true
        stopContinuousListeners()
    }

    fun resumeSync() {
        syncPaused = false
        if (billingManager.isProUser.value == true) {
            startContinuousListeners()
        }
    }

    @Synchronized
    private fun startContinuousListeners() {
        if (routinesListener != null) {
            return
        }
        routinesListener = incrementalListenerQuery(routines, KEY_LAST_SYNC_ROUTINES)
            .addSnapshotListener { snapshot, error -> onRemoteChange(snapshot, error) }
        sessionsListener = incrementalListenerQuery(sessions, KEY_LAST_SYNC_SESSIONS)
            .addSnapshotListener { snapshot, error -> onRemoteChange(snapshot, error) }
        setLogsListener = incrementalListenerQuery(setLogs, KEY_LAST_SYNC_SET_LOGS)
            .addSnapshotListener { snapshot, error -> onRemoteChange(snapshot, error) }
        mealsListener = incrementalListenerQuery(meals, KEY_LAST_SYNC_MEALS)
            .addSnapshotListener { snapshot, error -> onRemoteChange(snapshot, error) }
        mealGroupsListener = incrementalListenerQuery(mealGroups, KEY_LAST_SYNC_MEAL_GROUPS)
            .addSnapshotListener { snapshot, error -> onRemoteChange(snapshot, error) }
        bodyMeasurementsListener = incrementalListenerQuery(bodyMeasurements, KEY_LAST_SYNC_BODY_MEASUREMENTS)
            .addSnapshotListener { snapshot, error -> onRemoteChange(snapshot, error) }
    }

    private fun incrementalListenerQuery(collection: CollectionReference, prefKey: String): Query =
        incrementalQuery(collection, getServerCursor(prefKey))

    @Synchronized
    private fun stopContinuousListeners() {
        removeListener(routinesListener)
        removeListener(sessionsListener)
        removeListener(setLogsListener)
        removeListener(mealsListener)
        removeListener(mealGroupsListener)
        removeListener(bodyMeasurementsListener)
        bodyMeasurementsListener = null
        mealGroupsListener = null
        routinesListener = null
        sessionsListener = null
        setLogsListener = null
        mealsListener = null
    }

    private fun onRemoteChange(snapshot: QuerySnapshot?, error: Exception?) {
        if (error != null) {
            Log.e(TAG, "Continuous cloud synchronization listener failed.", error)
        } else if (snapshot != null && snapshot.documentChanges.isNotEmpty()) {
            syncAll(null)
        }
    }

    private fun mergeRoutines(
        snapshot: QuerySnapshot,
        isFullInitialSync: Boolean,
        writes: MutableList<Task<Void>>
    ): MergeStats {
        val stats = MergeStats()
        val localByUuid = HashMap<String, RoutineEntity>()
        for (local in database.routineDao().getAllForSync()) {
            localByUuid[local.uuid] = local
        }

        val remoteUuids = HashSet<String>()
        for (document in snapshot.documents) {
            val remote = document.toObject(RoutineEntity::class.java)
            if (remote == null) {
                Log.w(TAG, "Skipping invalid routine document: ${document.id}")
                continue
            }
            remote.uuid = document.id
            remote.isSynced = true
            remote.id = 0
            remote.isDeleted = document.getBoolean("isDeleted") == true
            remote.category = RoutineCategory.fromRaw(remote.category).storageValue
            if (remote.exerciseConfigsJson == null) {
                remote.exerciseConfigsJson = ""
            }
            if (remote.scheduledOrCreatedAt <= 0) {
                remote.scheduledOrCreatedAt = remote.updatedAt
            }
            stats.maxRemoteUpdatedAt = max(stats.maxRemoteUpdatedAt, remote.updatedAt)

            val local = localByUuid.remove(remote.uuid)
            when {
                local == null -> database.routineDao().insert(remote)
                remote.updatedAt > local.updatedAt -> {
                    remote.id = local.id
                    database.routineDao().updateFromSync(remote)
                }
                remote.updatedAt < local.updatedAt -> {
                    writeRoutine(local, writes)
                    stats.uploadedUuids.add(local.uuid)
                    stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
                }
                !local.isSynced -> database.routineDao().markSynced(local.uuid, local.updatedAt)
            }
            remoteUuids.add(remote.uuid)
        }

        for (local in localByUuid.values) {
            if (!local.isSynced || (isFullInitialSync && local.uuid !in remoteUuids)) {
                writeRoutine(local, writes)
                stats.uploadedUuids.add(local.uuid)
                stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
            }
        }
        return stats
    }

    private fun mergeSessions(
        snapshot: QuerySnapshot,
        isFullInitialSync: Boolean,
        writes: MutableList<Task<Void>>
    ): MergeStats {
        val stats = MergeStats()
        val localByUuid = HashMap<String, WorkoutSessionEntity>()
        for (local in database.workoutSessionDao().getAllForSync()) {
            localByUuid[local.uuid] = local
        }

        val remoteUuids = HashSet<String>()
        for (document in snapshot.documents) {
            val remote = document.toObject(WorkoutSessionEntity::class.java)
            if (remote == null) {
                Log.w(TAG, "Skipping invalid session document: ${document.id}")
                continue
            }
            remote.uuid = document.id
            remote.isSynced = true
            remote.id = 0
            remote.isDeleted = document.getBoolean("isDeleted") == true
            remote.category = RoutineCategory.fromRaw(remote.category).storageValue
            stats.maxRemoteUpdatedAt = max(stats.maxRemoteUpdatedAt, remote.updatedAt)

            val routine = remote.routineUuid?.let { database.routineDao().getByUuid(it) }
            remote.routineId = routine?.id

            val local = localByUuid.remove(remote.uuid)
            when {
                local == null -> database.workoutSessionDao().insert(remote)
                remote.updatedAt > local.updatedAt -> {
                    remote.id = local.id
                    database.workoutSessionDao().updateFromSync(remote)
                }
                remote.updatedAt < local.updatedAt -> {
                    writeSession(local, writes)
                    stats.uploadedUuids.add(local.uuid)
                    stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
                }
                !local.isSynced -> database.workoutSessionDao().markSynced(local.uuid, local.updatedAt)
            }
            remoteUuids.add(remote.uuid)
        }

        for (local in localByUuid.values) {
            if (!local.isSynced || (isFullInitialSync && local.uuid !in remoteUuids)) {
                writeSession(local, writes)
                stats.uploadedUuids.add(local.uuid)
                stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
            }
        }
        return stats
    }

    private fun mergeSetLogs(
        snapshot: QuerySnapshot,
        isFullInitialSync: Boolean,
        writes: MutableList<Task<Void>>
    ): MergeStats {
        val stats = MergeStats()
        val localByUuid = HashMap<String, SetLogEntity>()
        for (local in database.setLogDao().getAllForSync()) {
            localByUuid[local.uuid] = local
        }

        val remoteUuids = HashSet<String>()
        for (document in snapshot.documents) {
            val remote = document.toObject(SetLogEntity::class.java)
            if (remote == null) {
                Log.w(TAG, "Skipping invalid set log document: ${document.id}")
                continue
            }
            remote.uuid = document.id
            remote.setType = SetType.fromValue(remote.setType).name
            remote.isSynced = true
            remote.id = 0
            remote.isDeleted = document.getBoolean("isDeleted") == true

            val session = remote.sessionUuid?.let { database.workoutSessionDao().getByUuid(it) }
            if (session == null) {
                Log.w(TAG, "Skipping orphaned Firestore set log without matching session: ${document.id}")
                continue
            }
            remote.sessionId = session.id
            stats.maxRemoteUpdatedAt = max(stats.maxRemoteUpdatedAt, remote.updatedAt)

            val local = localByUuid.remove(remote.uuid)
            when {
                local == null -> database.setLogDao().insert(remote)
                remote.updatedAt > local.updatedAt -> {
                    remote.id = local.id
                    database.setLogDao().updateFromSync(remote)
                }
                remote.updatedAt < local.updatedAt -> {
                    writeSetLog(local, writes)
                    stats.uploadedUuids.add(local.uuid)
                    stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
                }
                !local.isSynced -> database.setLogDao().markSynced(local.uuid, local.updatedAt)
            }
            remoteUuids.add(remote.uuid)
        }

        for (local in localByUuid.values) {
            if (!local.isSynced || (isFullInitialSync && local.uuid !in remoteUuids)) {
                writeSetLog(local, writes)
                stats.uploadedUuids.add(local.uuid)
                stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
            }
        }
        return stats
    }

    private fun mergeMeals(
        snapshot: QuerySnapshot,
        isFullInitialSync: Boolean,
        writes: MutableList<Task<Void>>
    ): MergeStats {
        val stats = MergeStats()
        val localByUuid = HashMap<String, MealLogEntity>()
        for (local in database.mealLogDao().getAllForSync()) {
            localByUuid[local.uuid] = local
        }

        val remoteUuids = HashSet<String>()
        for (document in snapshot.documents) {
            val remote = document.toObject(MealLogEntity::class.java)
            if (remote == null) {
                Log.w(TAG, "Skipping invalid meal document: ${document.id}")
                continue
            }
            if (remote.mealType.isNullOrBlank()) {
                Log.w(TAG, "Skipping meal with empty mealType: ${document.id}")
                continue
            }
            val cleanType = remote.mealType.trim()
            remote.mealType = try {
                MealType.valueOf(cleanType.uppercase(Locale.US)).name
            } catch (_: IllegalArgumentException) {
                cleanType
            }
            remote.mealTag = MealTag.fromRaw(remote.mealTag).storageKey
            if (remote.foodName == null ||
                !remote.calories.isFinite() ||
                !remote.proteinGrams.isFinite() ||
                !remote.carbsGrams.isFinite() ||
                !remote.fatGrams.isFinite()
            ) {
                Log.w(TAG, "Skipping meal with invalid macro values: ${document.id}")
                continue
            }
            remote.uuid = document.id
            remote.isSynced = true
            remote.id = 0
            remote.isDeleted = document.getBoolean("isDeleted") == true
            stats.maxRemoteUpdatedAt = max(stats.maxRemoteUpdatedAt, remote.updatedAt)

            val local = localByUuid.remove(remote.uuid)
            when {
                local == null -> remote.id = database.mealLogDao().insert(remote)
                remote.updatedAt > local.updatedAt -> {
                    remote.id = local.id
                    database.mealLogDao().updateFromSync(remote)
                }
                remote.updatedAt < local.updatedAt -> {
                    writeMeal(local, writes)
                    stats.uploadedUuids.add(local.uuid)
                    stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
                }
                !local.isSynced -> database.mealLogDao().markSynced(local.uuid, local.updatedAt)
            }
            remoteUuids.add(remote.uuid)
        }

        for (local in localByUuid.values) {
            if (!local.isSynced || (isFullInitialSync && local.uuid !in remoteUuids)) {
                writeMeal(local, writes)
                stats.uploadedUuids.add(local.uuid)
                stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
            }
        }
        return stats
    }

    private fun mergeMealGroups(
        snapshot: QuerySnapshot,
        isFullInitialSync: Boolean,
        writes: MutableList<Task<Void>>
    ): MergeStats {
        val stats = MergeStats()
        val localByUuid = HashMap<String, MealGroupEntity>()
        for (local in database.mealGroupDao().getAllForSync()) {
            localByUuid[local.uuid] = local
        }

        val remoteUuids = HashSet<String>()
        for (document in snapshot.documents) {
            val remote = MealGroupFirestoreMapper.fromMap(document.id, document.data)
            if (remote == null) {
                Log.w(TAG, "Skipping invalid meal group document: ${document.id}")
                continue
            }
            stats.maxRemoteUpdatedAt = max(stats.maxRemoteUpdatedAt, remote.updatedAt)

            val local = localByUuid.remove(remote.uuid)
            when {
                local == null -> database.mealGroupDao().insertIgnore(remote)
                remote.updatedAt > local.updatedAt -> {
                    remote.id = local.id
                    database.mealGroupDao().updateFromSync(remote)
                }
                remote.updatedAt < local.updatedAt -> {
                    writeMealGroup(local, writes)
                    stats.uploadedUuids.add(local.uuid)
                    stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
                }
                !local.isSynced -> database.mealGroupDao().markSynced(local.uuid, local.updatedAt)
            }
            remoteUuids.add(remote.uuid)
        }

        for (local in localByUuid.values) {
            if (!local.isSynced || (isFullInitialSync && local.uuid !in remoteUuids)) {
                writeMealGroup(local, writes)
                stats.uploadedUuids.add(local.uuid)
                stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
            }
        }
        return stats
    }

    private fun writeMealGroup(entity: MealGroupEntity, writes: MutableList<Task<Void>>) {
        val values: MutableMap<String, Any?> = MealGroupFirestoreMapper.toMap(entity)
        values[FIELD_SERVER_UPDATED_AT] = FieldValue.serverTimestamp()
        val write = mealGroups.document(entity.uuid).set(values)
        markSyncedAfterWrite(write) {
            database.mealGroupDao().markSynced(entity.uuid, entity.updatedAt)
        }
        writes.add(write)
    }

    private fun mergeBodyMeasurements(
        snapshot: QuerySnapshot,
        isFullInitialSync: Boolean,
        writes: MutableList<Task<Void>>
    ): MergeStats {
        val stats = MergeStats()
        val localByUuid = HashMap<String, BodyMeasurementEntity>()
        for (local in database.bodyMeasurementDao().getAllForSync()) {
            localByUuid[local.uuid] = local
        }

        val remoteUuids = HashSet<String>()
        for (document in snapshot.documents) {
            val serverTs = document.getTimestamp(FIELD_SERVER_UPDATED_AT)
            val serverMillis = serverTs?.toDate()?.time ?: 0L
            val remote = BodyMeasurementFirestoreMapper.fromMap(
                document.id,
                document.data,
                serverMillis
            )
            if (remote == null) {
                Log.w(TAG, "Skipping invalid body measurement document: ${document.id}")
                continue
            }
            stats.maxRemoteUpdatedAt = max(stats.maxRemoteUpdatedAt, remote.updatedAt)

            val local = localByUuid.remove(remote.uuid)
            when {
                local == null -> database.bodyMeasurementDao().insertIgnore(remote)
                remote.updatedAt > local.updatedAt -> {
                    remote.id = local.id
                    database.bodyMeasurementDao().updateFromSync(remote)
                }
                remote.updatedAt < local.updatedAt -> {
                    writeBodyMeasurement(local, writes)
                    stats.uploadedUuids.add(local.uuid)
                    stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
                }
                !local.isSynced -> database.bodyMeasurementDao().markSynced(local.uuid, local.updatedAt)
            }
            remoteUuids.add(remote.uuid)
        }

        for (local in localByUuid.values) {
            if (!local.isSynced || (isFullInitialSync && local.uuid !in remoteUuids)) {
                writeBodyMeasurement(local, writes)
                stats.uploadedUuids.add(local.uuid)
                stats.maxUploadedUpdatedAt = max(stats.maxUploadedUpdatedAt, local.updatedAt)
            }
        }
        return stats
    }

    private fun writeBodyMeasurement(entity: BodyMeasurementEntity, writes: MutableList<Task<Void>>) {
        val values: MutableMap<String, Any?> = BodyMeasurementFirestoreMapper.toMap(entity)
        values[FIELD_SERVER_UPDATED_AT] = FieldValue.serverTimestamp()
        val write = bodyMeasurements.document(entity.uuid).set(values)
        markSyncedAfterWrite(write) {
            database.bodyMeasurementDao().markSynced(entity.uuid, entity.updatedAt)
        }
        writes.add(write)
    }

    private fun writeRoutine(entity: RoutineEntity, writes: MutableList<Task<Void>>) {
        val values = HashMap<String, Any?>()
        values["uuid"] = entity.uuid
        values["name"] = entity.name
        values["notes"] = entity.notes
        values["exerciseNames"] = entity.exerciseNames
        values["exerciseConfigsJson"] = entity.exerciseConfigsJson ?: ""
        values["category"] = entity.category ?: ""
        values["scheduledOrCreatedAt"] = entity.scheduledOrCreatedAt
        values["updatedAt"] = entity.updatedAt
        values["isDeleted"] = entity.isDeleted
        values[FIELD_SERVER_UPDATED_AT] = FieldValue.serverTimestamp()
        val write = routines.document(entity.uuid).set(values)
        markSyncedAfterWrite(write) {
            database.routineDao().markSynced(entity.uuid, entity.updatedAt)
        }
        writes.add(write)
    }

    private fun writeSession(entity: WorkoutSessionEntity, writes: MutableList<Task<Void>>) {
        val values = HashMap<String, Any?>()
        values["uuid"] = entity.uuid
        values["routineUuid"] = entity.routineUuid
        values["sessionName"] = entity.sessionName
        values["category"] = entity.category ?: ""
        values["startTimestamp"] = entity.startTimestamp
        values["durationSeconds"] = entity.durationSeconds
        values["isFinished"] = entity.isFinished
        values["updatedAt"] = entity.updatedAt
        values["isDeleted"] = entity.isDeleted
        values[FIELD_SERVER_UPDATED_AT] = FieldValue.serverTimestamp()
        val write = sessions.document(entity.uuid).set(values)
        markSyncedAfterWrite(write) {
            database.workoutSessionDao().markSynced(entity.uuid, entity.updatedAt)
        }
        writes.add(write)
    }

    private fun writeSetLog(entity: SetLogEntity, writes: MutableList<Task<Void>>) {
        val values = HashMap<String, Any?>()
        values["uuid"] = entity.uuid
        values["sessionUuid"] = entity.sessionUuid
        values["exerciseName"] = entity.exerciseName
        values["setNumber"] = entity.setNumber
        values["weightKg"] = entity.weightKg
        values["reps"] = entity.reps
        values["setType"] = SetType.fromValue(entity.setType).name
        values["isCompleted"] = entity.isCompleted
        values["notes"] = entity.notes
        values["updatedAt"] = entity.updatedAt
        values["isDeleted"] = entity.isDeleted
        values[FIELD_SERVER_UPDATED_AT] = FieldValue.serverTimestamp()
        val write = setLogs.document(entity.uuid).set(values)
        markSyncedAfterWrite(write) {
            database.setLogDao().markSynced(entity.uuid, entity.updatedAt)
        }
        writes.add(write)
    }

    private fun writeMeal(entity: MealLogEntity, writes: MutableList<Task<Void>>) {
        val values = HashMap<String, Any?>()
        values["uuid"] = entity.uuid
        values["dateEpochMillis"] = entity.dateEpochMillis
        values["mealType"] = entity.mealType
        values["foodName"] = entity.foodName
        values["calories"] = entity.calories
        values["proteinGrams"] = entity.proteinGrams
        values["carbsGrams"] = entity.carbsGrams
        values["fatGrams"] = entity.fatGrams
        values["mealTag"] = entity.mealTag ?: ""
        values["updatedAt"] = entity.updatedAt
        values["isDeleted"] = entity.isDeleted
        values[FIELD_SERVER_UPDATED_AT] = FieldValue.serverTimestamp()
        val write = meals.document(entity.uuid).set(values)
        markSyncedAfterWrite(write) {
            database.mealLogDao().markSynced(entity.uuid, entity.updatedAt)
        }
        writes.add(write)
    }

    /**
     * Permanently deletes every Firestore document belonging to the signed-in user
     * across all 6 subcollections, `account/entitlement`, and the root user document.
     * If any read or delete fails, sync is re-enabled and the error is propagated so
     * the caller MUST abort Firebase Auth deletion (preventing orphaned cloud data).
     */
    fun deleteAllUserCloudData(callback: Consumer<Exception?>) {
        syncPaused = true
        stopContinuousListeners()
        val allCollections = arrayOf(
            routines, sessions, setLogs, meals, mealGroups, bodyMeasurements
        )
        val fetchTasks = allCollections.map { it.get() }
        Tasks.whenAllComplete(fetchTasks).addOnCompleteListener {
            var fetchError: Exception? = null
            for (snapTask in fetchTasks) {
                if (!snapTask.isSuccessful) {
                    fetchError = snapTask.exception
                        ?: IllegalStateException("Failed to read cloud collection before deletion.")
                    break
                }
            }
            if (fetchError != null) {
                syncPaused = false
                val err = fetchError
                mainHandler.post { callback.accept(err) }
                return@addOnCompleteListener
            }

            val deleteTasks = ArrayList<Task<Void>>()
            for (snapTask in fetchTasks) {
                val snap = snapTask.result ?: continue
                for (doc in snap.documents) {
                    deleteTasks.add(doc.reference.delete())
                }
            }
            routines.parent?.let { userDoc ->
                deleteTasks.add(userDoc.collection("account").document("entitlement").delete())
                deleteTasks.add(userDoc.delete())
            }
            Tasks.whenAllComplete(deleteTasks).addOnCompleteListener {
                var firstError: Exception? = null
                for (dt in deleteTasks) {
                    if (!dt.isSuccessful) {
                        firstError = dt.exception
                            ?: IllegalStateException("Failed to delete cloud document.")
                        break
                    }
                }
                if (firstError == null) {
                    syncPreferences.edit().clear().apply()
                } else {
                    syncPaused = false
                }
                val finalError = firstError
                mainHandler.post { callback.accept(finalError) }
            }
        }
    }

    sealed interface AccountDeletionResult {
        data object Success : AccountDeletionResult
        data class CloudDeleteFailed(val error: Exception) : AccountDeletionResult
        data class RecentLoginRequired(val error: Exception) : AccountDeletionResult
        data class AuthDeleteFailed(val error: Exception) : AccountDeletionResult
    }

    /**
     * Pure, JVM-testable coordinator guaranteeing that Firebase Auth deletion is NEVER
     * invoked if Firestore cloud data deletion fails (zero orphaned cloud data).
     */
    class AccountDeletionCoordinator {
        fun execute(
            deleteCloudData: (onDone: (Exception?) -> Unit) -> Unit,
            deleteAuthAccount: (onDone: (Exception?) -> Unit) -> Unit,
            isRecentLoginError: (Exception) -> Boolean = { err ->
                err.javaClass.simpleName.contains("RecentLoginRequired", ignoreCase = true) ||
                    (err.message?.contains("RECENT_LOGIN_REQUIRED", ignoreCase = true) == true)
            },
            onComplete: (AccountDeletionResult) -> Unit
        ) {
            deleteCloudData { cloudError ->
                if (cloudError != null) {
                    onComplete(AccountDeletionResult.CloudDeleteFailed(cloudError))
                    return@deleteCloudData
                }
                deleteAuthAccount { authError ->
                    when {
                        authError == null -> onComplete(AccountDeletionResult.Success)
                        isRecentLoginError(authError) ->
                            onComplete(AccountDeletionResult.RecentLoginRequired(authError))
                        else -> onComplete(AccountDeletionResult.AuthDeleteFailed(authError))
                    }
                }
            }
        }
    }

    private fun finishSync(error: Exception?, allCollectionsSucceeded: Boolean) {
        try {
            if (allCollectionsSucceeded) {
                val editor = syncPreferences.edit()
                    .putLong(KEY_LAST_SUCCESSFUL_SYNC_MS, System.currentTimeMillis())
                if (!syncPreferences.getBoolean(KEY_INITIAL_BACKUP_COMPLETE, false)) {
                    editor.putBoolean(KEY_INITIAL_BACKUP_COMPLETE, true)
                }
                editor.apply()
            }
            if (error != null) {
                Log.e(TAG, "Firebase synchronization completed with error.", error)
            }
        } finally {
            val completedCallbacks: List<Consumer<Exception?>>
            val runAgain: Boolean
            synchronized(syncLock) {
                completedCallbacks = ArrayList(callbacks)
                callbacks.clear()
                isSyncing.set(false)
                runAgain = syncRequested && error == null
                syncRequested = false
            }

            for (callback in completedCallbacks) {
                mainHandler.post { callback.accept(error) }
            }
            if (runAgain) {
                syncAll(null)
            }
        }
    }

    companion object {
        private const val TAG = "GymCoreSync"
        const val SYNC_TIMEOUT_MS = 18_000L
        const val ENTITLEMENT_TIMEOUT_MS = 5_000L
        private const val KEY_INITIAL_BACKUP_COMPLETE = "initial_backup_complete"
        private const val KEY_LAST_SUCCESSFUL_SYNC_MS = "last_successful_sync_ms"
        private const val KEY_LAST_SYNC_ROUTINES = "last_sync_routines"
        private const val KEY_LAST_SYNC_SESSIONS = "last_sync_sessions"
        private const val KEY_LAST_SYNC_SET_LOGS = "last_sync_set_logs"
        private const val KEY_LAST_SYNC_MEALS = "last_sync_meals"
        private const val KEY_LAST_SYNC_MEAL_GROUPS = "last_sync_meal_groups"
        private const val KEY_LAST_SYNC_BODY_MEASUREMENTS = "last_sync_body_measurements"

        /** Server-authoritative cursors (FieldValue.serverTimestamp), independent of device clocks. */
        private const val SERVER_CURSOR_PREFIX = "server_cursor_"
        const val FIELD_SERVER_UPDATED_AT = "serverUpdatedAt"

        /** Small overlap re-reads documents committed concurrently around the cursor; merges are idempotent. */
        const val SERVER_CURSOR_OVERLAP_MS = 2_000L
        private const val INITIAL_EMPTY_WATERMARK_MARGIN_MS = 60_000L

        private val INSTANCES = HashMap<String, FirebaseSyncManager>()

        @JvmStatic
        @Synchronized
        fun getInstance(context: Context, userId: String): FirebaseSyncManager {
            return INSTANCES.getOrPut(userId) {
                FirebaseSyncManager(context.applicationContext, userId)
            }
        }

        @JvmStatic
        fun classifyError(error: Throwable?): SyncErrorReason {
            if (error == null) {
                return SyncErrorReason.UNKNOWN
            }
            if (error is SyncException) {
                return error.reason
            }
            if (error is TimeoutException) {
                return SyncErrorReason.TIMEOUT
            }
            if (error is FirebaseFirestoreException) {
                when (error.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> return SyncErrorReason.PERMISSION_DENIED
                    FirebaseFirestoreException.Code.UNAUTHENTICATED -> return SyncErrorReason.UNAUTHENTICATED
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> return SyncErrorReason.TIMEOUT
                    FirebaseFirestoreException.Code.UNAVAILABLE -> return SyncErrorReason.OFFLINE
                    else -> {}
                }
            }
            val cause = error.cause
            if (cause != null && cause !== error) {
                val causeReason = classifyError(cause)
                if (causeReason != SyncErrorReason.UNKNOWN) {
                    return causeReason
                }
            }
            val msg = (error.message ?: "").uppercase(Locale.US)
            return when {
                msg.contains("PERMISSION_DENIED") || msg.contains("MISSING OR INSUFFICIENT PERMISSIONS") ->
                    SyncErrorReason.PERMISSION_DENIED
                msg.contains("UNAUTHENTICATED") || msg.contains("AUTH") ->
                    SyncErrorReason.UNAUTHENTICATED
                msg.contains("TIMEOUT") || msg.contains("DEADLINE_EXCEEDED") ->
                    SyncErrorReason.TIMEOUT
                msg.contains("OFFLINE") || msg.contains("UNAVAILABLE") || msg.contains("UNABLE TO RESOLVE HOST") ->
                    SyncErrorReason.OFFLINE
                else -> SyncErrorReason.UNKNOWN
            }
        }

        /**
         * Next server cursor = max server timestamp ever received (never moves backwards,
         * never derived from the local device clock).
         */
        @JvmStatic
        fun computeNextServerCursor(previousCursor: Long, maxReceivedServerMillis: Long): Long =
            max(max(0L, previousCursor), max(0L, maxReceivedServerMillis))

        /**
         * Legacy (client-clock) watermark kept for backward compatibility of tests/tools.
         * Pure deterministic watermark calculation for incremental Firestore queries.
         */
        @JvmStatic
        fun computeNextWatermark(
            previousWatermark: Long,
            maxRemoteUpdatedAt: Long,
            maxUploadedUpdatedAt: Long,
            nowMillis: Long
        ): Long {
            val observedMax = max(previousWatermark, max(maxRemoteUpdatedAt, maxUploadedUpdatedAt))
            return if (observedMax > 0L) {
                observedMax
            } else {
                max(1L, nowMillis - INITIAL_EMPTY_WATERMARK_MARGIN_MS)
            }
        }

        private fun queryIncremental(
            collection: CollectionReference,
            lastServerSyncMs: Long
        ): Task<QuerySnapshot> = incrementalQuery(collection, lastServerSyncMs).get(Source.SERVER)

        private fun incrementalQuery(
            collection: CollectionReference,
            lastServerSyncMs: Long
        ): Query {
            return if (lastServerSyncMs > 0L) {
                collection
                    .whereGreaterThan(FIELD_SERVER_UPDATED_AT, Timestamp(Date(lastServerSyncMs)))
                    .orderBy(FIELD_SERVER_UPDATED_AT, Query.Direction.ASCENDING)
            } else {
                collection
            }
        }

        private fun removeListener(listener: ListenerRegistration?) {
            listener?.remove()
        }

        private fun markSyncedAfterWrite(write: Task<Void>, markSynced: Runnable) {
            write.addOnSuccessListener {
                AppDatabase.databaseWriteExecutor.execute(markSynced)
            }
        }
    }
}
