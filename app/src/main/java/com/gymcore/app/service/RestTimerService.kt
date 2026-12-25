package com.gymcore.app.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.RingtoneManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.gymcore.app.R
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore
import com.gymcore.app.utils.LocaleHelper
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max
import kotlin.math.min

/**
 * Unified ForegroundService powering two independent Live Update notifications:
 * - [ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT]: Active workout chronometer
 *   while an [ActiveWorkoutDraftStore] draft exists (even when minimized or switching tabs).
 * - [ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER]: Rest timer countdown
 *   with Pause/Resume, +15 s, Skip, and alarm/vibration upon completion.
 */
class RestTimerService : Service() {

    fun interface Listener {
        fun onRestTimerStateChanged(state: TimerState)
    }

    fun interface StopwatchListener {
        fun onStopwatchStateChanged(state: StopwatchState)
    }

    fun interface WorkoutDraftListener {
        fun onWorkoutDraftUpdatedFromNotification(
            updatedDraft: ActiveWorkoutDraftStore.ActiveWorkoutDraft
        )
    }

    class TimerState internal constructor(
        @JvmField val remainingMillis: Long,
        @JvmField val totalMillis: Long,
        @JvmField val active: Boolean,
        @JvmField val paused: Boolean,
        @JvmField val exerciseName: String,
        @JvmField val endElapsedRealtimeMs: Long = 0L
    )

    data class StopwatchLap(
        @JvmField val lapNumber: Int,
        @JvmField val splitMs: Long,
        @JvmField val totalMs: Long
    )

    class StopwatchState(
        @JvmField val elapsedMs: Long,
        @JvmField val running: Boolean,
        @JvmField val paused: Boolean,
        @JvmField val startElapsedRealtimeMs: Long,
        @JvmField val accumulatedMs: Long,
        @JvmField val laps: List<StopwatchLap>
    ) {
        val isActive: Boolean get() = running || paused || elapsedMs > 0L
    }

    inner class LocalBinder : Binder() {
        val service: RestTimerService
            get() = this@RestTimerService
    }

    private val binder: IBinder = LocalBinder()
    private val handler = Handler(Looper.getMainLooper())
    private var remainingMillis = 0L
    private var totalMillis = 0L
    private var endElapsedRealtime = 0L
    private var running = false
    private var paused = false
    private var exerciseName = "Temporizador"
    private val listeners = CopyOnWriteArraySet<Listener>()
    private val stopwatchListeners = CopyOnWriteArraySet<StopwatchListener>()
    private var foregroundNotificationId = 0

    // Independent Stopwatch state persisted in foreground service
    private var swRunning = false
    private var swPaused = false
    private var swStartElapsedMs = 0L
    private var swAccumulatedMs = 0L
    private var swLastLapTotalMs = 0L
    private val swLaps = ArrayList<StopwatchLap>()

    private val timerTick = object : Runnable {
        override fun run() {
            if (!running) return
            remainingMillis = computeRemainingMillis(endElapsedRealtime, SystemClock.elapsedRealtime())
            if (remainingMillis == 0L) {
                completeTimer()
                return
            }
            notifyListener()
            val mod = remainingMillis % TICK_INTERVAL_MILLIS
            val nextDelay = if (mod == 0L) TICK_INTERVAL_MILLIS else mod
            handler.postDelayed(this, max(100L, nextDelay))
        }
    }

    override fun onCreate() {
        super.onCreate()
        ActiveSessionNotificationHelper.ensureBaseChannels(this)
        ActiveSessionNotificationHelper.ensureFinishedRestChannel(
            this, getFinishedChannelId(), getFinishedSound(), isVibrationEnabled()
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            syncWorkoutNotificationInternal()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_START -> startTimer(
                intent.getLongExtra(EXTRA_DURATION_MILLIS, MIN_REST_MILLIS),
                intent.getStringExtra(EXTRA_EXERCISE_NAME)
            )
            ACTION_ADJUST -> adjustTimer(intent.getLongExtra(EXTRA_ADJUSTMENT_MILLIS, 0L))
            ACTION_PAUSE -> pauseTimer()
            ACTION_RESUME -> resumeTimer()
            ACTION_SKIP, ACTION_STOP -> stopTimerOnly()
            ACTION_SW_START -> startStopwatchDirect()
            ACTION_SW_PAUSE -> pauseStopwatchDirect()
            ACTION_SW_RESUME -> resumeStopwatchDirect()
            ACTION_SW_LAP -> recordStopwatchLapDirect()
            ACTION_SW_RESET -> resetStopwatchDirect()
            ACTION_SYNC_WORKOUT -> syncWorkoutNotificationInternal()
            ACTION_WORKOUT_TOGGLE_PAUSE -> handleWorkoutTogglePauseFromNotification()
            ACTION_CLEAR_ALL -> clearAllAndStopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        handler.removeCallbacks(timerTick)
        listeners.clear()
        stopwatchListeners.clear()
        super.onDestroy()
    }

    fun addStopwatchListener(listener: StopwatchListener?) {
        if (listener == null) return
        stopwatchListeners.add(listener)
        listener.onStopwatchStateChanged(stopwatchState)
    }

    fun removeStopwatchListener(listener: StopwatchListener?) {
        if (listener == null) return
        stopwatchListeners.remove(listener)
    }

    val stopwatchState: StopwatchState
        get() {
            val elapsed = if (swRunning) {
                swAccumulatedMs + max(0L, SystemClock.elapsedRealtime() - swStartElapsedMs)
            } else {
                swAccumulatedMs
            }
            return StopwatchState(
                elapsedMs = elapsed,
                running = swRunning,
                paused = swPaused,
                startElapsedRealtimeMs = swStartElapsedMs,
                accumulatedMs = swAccumulatedMs,
                laps = ArrayList(swLaps)
            )
        }

    fun startStopwatchDirect() {
        if (swRunning) return
        swStartElapsedMs = SystemClock.elapsedRealtime()
        swRunning = true
        swPaused = false
        notifyStopwatchListeners()
        postStopwatchNotification()
    }

    fun pauseStopwatchDirect() {
        if (!swRunning) return
        swAccumulatedMs += max(0L, SystemClock.elapsedRealtime() - swStartElapsedMs)
        swRunning = false
        swPaused = swAccumulatedMs > 0L
        notifyStopwatchListeners()
        postStopwatchNotification()
    }

    fun resumeStopwatchDirect() {
        if (swRunning) return
        swStartElapsedMs = SystemClock.elapsedRealtime()
        swRunning = true
        swPaused = false
        notifyStopwatchListeners()
        postStopwatchNotification()
    }

    fun recordStopwatchLapDirect() {
        val current = stopwatchState
        if (current.elapsedMs <= 0L) return
        val split = max(0L, current.elapsedMs - swLastLapTotalMs)
        swLastLapTotalMs = current.elapsedMs
        swLaps.add(0, StopwatchLap(swLaps.size + 1, split, current.elapsedMs))
        notifyStopwatchListeners()
        if (swRunning || swPaused) {
            postStopwatchNotification()
        }
    }

    fun resetStopwatchDirect() {
        swRunning = false
        swPaused = false
        swStartElapsedMs = 0L
        swAccumulatedMs = 0L
        swLastLapTotalMs = 0L
        swLaps.clear()
        notifyStopwatchListeners()
        ActiveSessionNotificationHelper.cancelStopwatchNotification(this)
        if (!running && !paused && ActiveWorkoutDraftStore.load(this) == null) {
            stopForegroundAndSelf()
        } else if (foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_STOPWATCH) {
            if (ActiveWorkoutDraftStore.load(this) != null) {
                postWorkoutNotification(true)
            } else if (running || paused) {
                postRestNotification(false)
            }
        }
    }

    private fun postStopwatchNotification() {
        val st = stopwatchState
        val notif = ActiveSessionNotificationHelper.buildStopwatchNotification(
            this, st.elapsedMs, st.running, st.paused, st.laps.size
        )
        if (foregroundNotificationId == 0 ||
            foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_STOPWATCH
        ) {
            startAsForeground(ActiveSessionNotificationHelper.NOTIFICATION_ID_STOPWATCH, notif)
        } else {
            ActiveSessionNotificationHelper.notifyIfAllowed(
                this, ActiveSessionNotificationHelper.NOTIFICATION_ID_STOPWATCH, notif
            )
        }
    }

    private fun notifyStopwatchListeners() {
        val st = stopwatchState
        for (l in stopwatchListeners) {
            l.onStopwatchStateChanged(st)
        }
    }

    fun addListener(listener: Listener?) {
        if (listener == null) return
        listeners.add(listener)
        listener.onRestTimerStateChanged(state)
    }

    fun removeListener(listener: Listener?) {
        if (listener == null) return
        listeners.remove(listener)
    }

    fun setListener(listener: Listener?) {
        if (listener == null) return
        addListener(listener)
    }

    fun startTimerDirect(durationMillis: Long, exercise: String?) {
        startTimer(durationMillis, exercise)
    }

    val state: TimerState
        get() {
            val currentRemaining = if (running) {
                computeRemainingMillis(endElapsedRealtime, SystemClock.elapsedRealtime())
            } else {
                remainingMillis
            }
            return TimerState(
                currentRemaining,
                totalMillis,
                running,
                paused,
                exerciseName,
                if (running) endElapsedRealtime else 0L
            )
        }

    fun adjustTimer(adjustmentMillis: Long) {
        val currentRemaining = if (running) {
            computeRemainingMillis(endElapsedRealtime, SystemClock.elapsedRealtime())
        } else {
            remainingMillis
        }
        if (currentRemaining <= 0L) {
            if (running) completeTimer()
            return
        }
        val updated = clamp(currentRemaining + adjustmentMillis)
        totalMillis = max(totalMillis, updated)
        remainingMillis = updated
        if (running) {
            endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis
            handler.removeCallbacks(timerTick)
            handler.post(timerTick)
        }
        notifyListener()
        postRestNotification(false)
    }

    private fun startTimer(durationMillis: Long, exercise: String?) {
        val loc = LocaleHelper.localizedContext(this)
        remainingMillis = clamp(durationMillis)
        totalMillis = remainingMillis
        exerciseName = if (exercise.isNullOrBlank()) {
            loc.getString(R.string.workout_rest_default_label)
        } else {
            exercise.trim()
        }
        running = true
        paused = false
        endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis

        postRestNotification(false)
        if (ActiveWorkoutDraftStore.load(this) != null) {
            postWorkoutNotification(false)
        }

        handler.removeCallbacks(timerTick)
        notifyListener()
        handler.post(timerTick)
    }

    private fun pauseTimer() {
        if (!running) return
        remainingMillis = max(0L, endElapsedRealtime - SystemClock.elapsedRealtime())
        if (remainingMillis == 0L) {
            completeTimer()
            return
        }
        running = false
        paused = remainingMillis > 0L
        handler.removeCallbacks(timerTick)
        notifyListener()
        postRestNotification(false)
    }

    private fun resumeTimer() {
        if (!paused || remainingMillis <= 0L) return
        running = true
        paused = false
        endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis
        postRestNotification(false)
        handler.removeCallbacks(timerTick)
        handler.post(timerTick)
        notifyListener()
    }

    private fun stopTimerOnly() {
        handler.removeCallbacks(timerTick)
        running = false
        paused = false
        remainingMillis = 0L
        notifyListener()

        val draft = ActiveWorkoutDraftStore.load(this)
        if (draft != null) {
            postWorkoutNotification(true)
            ActiveSessionNotificationHelper.cancelRestNotification(this)
        } else {
            stopForegroundAndSelf()
        }
    }

    private fun completeTimer() {
        handler.removeCallbacks(timerTick)
        running = false
        paused = false
        remainingMillis = 0L
        notifyListener()

        val finishedChannel = getFinishedChannelId()
        ActiveSessionNotificationHelper.ensureFinishedRestChannel(
            this, finishedChannel, getFinishedSound(), isVibrationEnabled()
        )
        val finishedNotification = ActiveSessionNotificationHelper.buildRestTimerNotification(
            this, finishedChannel, exerciseName, 0L, false, true,
            getFinishedSound(), isVibrationEnabled()
        )

        val draft = ActiveWorkoutDraftStore.load(this)
        if (draft != null) {
            postWorkoutNotification(true)
            ActiveSessionNotificationHelper.notifyIfAllowed(
                this, ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, finishedNotification
            )
        } else {
            if (foregroundNotificationId != 0) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                foregroundNotificationId = 0
            }
            ActiveSessionNotificationHelper.notifyIfAllowed(
                this, ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, finishedNotification
            )
            stopSelf()
        }
    }

    private fun syncWorkoutNotificationInternal() {
        val draft = ActiveWorkoutDraftStore.load(this)
        if (draft == null) {
            ActiveSessionNotificationHelper.cancelWorkoutNotification(this)
            if (!running && !paused) {
                stopForegroundAndSelf()
            }
            return
        }
        postWorkoutNotification(
            foregroundNotificationId == 0 ||
                foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT
        )
    }

    private fun handleWorkoutTogglePauseFromNotification() {
        val rawDraft = ActiveWorkoutDraftStore.load(this)
        if (rawDraft == null) {
            ActiveSessionNotificationHelper.cancelWorkoutNotification(this)
            if (!running && !paused) {
                stopForegroundAndSelf()
            }
            return
        }
        val updated = ActiveSessionNotificationHelper.toggleDraftPause(
            rawDraft, SystemClock.elapsedRealtime(), System.currentTimeMillis()
        )
        ActiveWorkoutDraftStore.saveImmediate(this, updated)
        postWorkoutNotification(
            foregroundNotificationId == 0 ||
                foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT
        )

        handler.post {
            for (listener in WORKOUT_DRAFT_LISTENERS) {
                listener.onWorkoutDraftUpdatedFromNotification(updated)
            }
        }
    }

    private fun clearAllAndStopSelf() {
        handler.removeCallbacks(timerTick)
        running = false
        paused = false
        remainingMillis = 0L
        notifyListener()
        stopForegroundAndSelf()
    }

    private fun stopForegroundAndSelf() {
        if (foregroundNotificationId != 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foregroundNotificationId = 0
        }
        ActiveSessionNotificationHelper.cancelAll(this)
        stopSelf()
    }

    private fun postWorkoutNotification(promoteToForeground: Boolean) {
        val draft = ActiveWorkoutDraftStore.load(this) ?: return
        val notif = ActiveSessionNotificationHelper.buildWorkoutNotification(
            this, draft, SystemClock.elapsedRealtime(), System.currentTimeMillis()
        )
        if (promoteToForeground) {
            startAsForeground(ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT, notif)
        } else {
            ActiveSessionNotificationHelper.notifyIfAllowed(
                this, ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT, notif
            )
        }
    }

    private fun postRestNotification(finished: Boolean) {
        val channelId = if (finished) getFinishedChannelId() else ActiveSessionNotificationHelper.CHANNEL_REST_LIVE
        val notif = ActiveSessionNotificationHelper.buildRestTimerNotification(
            this, channelId, exerciseName, remainingMillis, paused, finished,
            getFinishedSound(), isVibrationEnabled()
        )
        if (!finished && (foregroundNotificationId == 0 ||
                foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER)
        ) {
            startAsForeground(ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, notif)
        } else {
            ActiveSessionNotificationHelper.notifyIfAllowed(
                this, ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, notif
            )
        }
    }

    private fun startAsForeground(notificationId: Int, notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    notificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(notificationId, notification)
            }
            foregroundNotificationId = notificationId
        } catch (_: IllegalStateException) {
            ActiveSessionNotificationHelper.notifyIfAllowed(this, notificationId, notification)
        } catch (_: SecurityException) {
            ActiveSessionNotificationHelper.notifyIfAllowed(this, notificationId, notification)
        }
    }

    private fun getFinishedChannelId(): String {
        val preferences = getSharedPreferences("rest_timer_preferences", MODE_PRIVATE)
        val selectedTone = getFinishedSound()
        val tone = selectedTone?.toString() ?: "silent"
        val silent = preferences.getBoolean("silent", false)
        val vibrate = preferences.getBoolean("vibrate", false)
        val channelIdentity = "$tone|$silent|$vibrate"
        return CHANNEL_FINISHED_PREFIX + UUID.nameUUIDFromBytes(
            channelIdentity.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun getFinishedSound(): Uri? {
        val preferences = getSharedPreferences("rest_timer_preferences", MODE_PRIVATE)
        if (preferences.getBoolean("silent", false)) return null
        val savedTone = preferences.getString("tone_uri", null)
        if (!savedTone.isNullOrBlank()) return Uri.parse(savedTone)
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun isVibrationEnabled(): Boolean =
        getSharedPreferences("rest_timer_preferences", MODE_PRIVATE).getBoolean("vibrate", false)

    private fun notifyListener() {
        val currentState = state
        for (l in listeners) {
            l.onRestTimerStateChanged(currentState)
        }
    }

    private fun clamp(millis: Long): Long = min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, millis))

    companion object {
        const val ACTION_START = "com.gymcore.app.action.REST_TIMER_START"
        const val ACTION_ADJUST = "com.gymcore.app.action.REST_TIMER_ADJUST"
        const val ACTION_PAUSE = "com.gymcore.app.action.REST_TIMER_PAUSE"
        const val ACTION_RESUME = "com.gymcore.app.action.REST_TIMER_RESUME"
        const val ACTION_SKIP = "com.gymcore.app.action.REST_TIMER_SKIP"
        const val ACTION_STOP = "com.gymcore.app.action.REST_TIMER_STOP"

        const val ACTION_SW_START = "com.gymcore.app.action.STOPWATCH_START"
        const val ACTION_SW_PAUSE = "com.gymcore.app.action.STOPWATCH_PAUSE"
        const val ACTION_SW_RESUME = "com.gymcore.app.action.STOPWATCH_RESUME"
        const val ACTION_SW_LAP = "com.gymcore.app.action.STOPWATCH_LAP"
        const val ACTION_SW_RESET = "com.gymcore.app.action.STOPWATCH_RESET"

        const val ACTION_SYNC_WORKOUT = "com.gymcore.app.action.WORKOUT_LIVE_SYNC"
        const val ACTION_WORKOUT_TOGGLE_PAUSE = "com.gymcore.app.action.WORKOUT_LIVE_TOGGLE_PAUSE"
        const val ACTION_CLEAR_ALL = "com.gymcore.app.action.WORKOUT_LIVE_CLEAR_ALL"

        const val EXTRA_DURATION_MILLIS = "duration_millis"
        const val EXTRA_ADJUSTMENT_MILLIS = "adjustment_millis"
        const val EXTRA_EXERCISE_NAME = "exercise_name"

        private const val CHANNEL_FINISHED_PREFIX = "rest_timer_finished_"
        private const val MIN_REST_MILLIS = 5_000L
        private const val MAX_REST_MILLIS = 600_000L
        private const val TICK_INTERVAL_MILLIS = 1_000L

        private val WORKOUT_DRAFT_LISTENERS = CopyOnWriteArraySet<WorkoutDraftListener>()

        @JvmStatic
        fun addWorkoutDraftListener(listener: WorkoutDraftListener?) {
            if (listener != null) WORKOUT_DRAFT_LISTENERS.add(listener)
        }

        @JvmStatic
        fun removeWorkoutDraftListener(listener: WorkoutDraftListener?) {
            if (listener != null) WORKOUT_DRAFT_LISTENERS.remove(listener)
        }

        @JvmStatic
        fun syncWorkoutNotification(context: Context) {
            val appCtx = context.applicationContext
            if (ActiveWorkoutDraftStore.load(appCtx) == null) {
                ActiveSessionNotificationHelper.cancelWorkoutNotification(appCtx)
                return
            }
            if (!ActiveSessionNotificationHelper.canPostNotifications(appCtx)) {
                return
            }
            val intent = Intent(appCtx, RestTimerService::class.java).setAction(ACTION_SYNC_WORKOUT)
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (_: Exception) {
                ActiveSessionNotificationHelper.ensureBaseChannels(appCtx)
                val draft = ActiveWorkoutDraftStore.load(appCtx)
                if (draft != null) {
                    val notif = ActiveSessionNotificationHelper.buildWorkoutNotification(
                        appCtx, draft, SystemClock.elapsedRealtime(), System.currentTimeMillis()
                    )
                    ActiveSessionNotificationHelper.notifyIfAllowed(
                        appCtx, ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT, notif
                    )
                }
            }
        }

        @JvmStatic
        fun clearAllLiveNotifications(context: Context) {
            val appCtx = context.applicationContext
            ActiveSessionNotificationHelper.cancelAll(appCtx)
            try {
                appCtx.startService(Intent(appCtx, RestTimerService::class.java).setAction(ACTION_CLEAR_ALL))
            } catch (_: Exception) {
                // Service not running or background restricted; notifications already canceled above
            }
        }

        @JvmStatic
        fun computeRemainingMillis(endElapsedRealtime: Long, nowElapsedRealtime: Long): Long =
            max(0L, endElapsedRealtime - nowElapsedRealtime)
    }
}
