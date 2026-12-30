package com.gymcore.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.gymcore.app.R
import com.gymcore.app.service.RestTimerService
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Manages the Doze-immune workout session chronometer (backed by SystemClock.elapsedRealtime)
 * and the RestTimerService binding/controls for WorkoutActivity.
 */
class WorkoutTimerController(
    private val context: Context,
    private val tvChronometer: TextView,
    private val tvRestTimer: TextView,
    private val btnRestToggle: Button
) {
    private var tvCompactChronometer: TextView? = null
    private var btnBottomStartRest: View? = null
    private var layoutBottomRestGroup: View? = null
    private var tvBottomRestTimer: TextView? = null
    private val handler = Handler(Looper.getMainLooper())

    private var sessionStartElapsedRealtime: Long = SystemClock.elapsedRealtime()
    private var sessionStartWallClockMillis: Long = System.currentTimeMillis()
    private var accumulatedPausedMillis: Long = 0L
    private var pauseStartedElapsedRealtime: Long = -1L
    private var pauseStartedWallClockMillis: Long = -1L
    private var chronometerRunning = false

    private var defaultRestMillis = 90_000L
    private var restRemainingMillis = 90_000L
    private var isRestRunning = false
    private var isRestPaused = false
    private var localRestEndElapsedMs = -1L
    private var pendingStartDurationMs = -1L
    private var pendingStartExerciseName: String? = null
    private var currentRestExerciseName: String = context.getString(R.string.workout_rest_default_label)
    private var restTimerService: RestTimerService? = null
    private var isRestTimerBound = false
    private val restStateListeners = java.util.concurrent.CopyOnWriteArraySet<RestTimerService.Listener>()
    private val stopwatchListeners = java.util.concurrent.CopyOnWriteArraySet<RestTimerService.StopwatchListener>()

    // Local stopwatch fallback state (mirrors RestTimerService once bound)
    private var localSwRunning = false
    private var localSwPaused = false
    private var localSwStartElapsedMs = 0L
    private var localSwAccumulatedMs = 0L
    private var localSwLastLapTotalMs = 0L
    private val localSwLaps = ArrayList<RestTimerService.StopwatchLap>()

    private val localRestFallbackRunnable = object : Runnable {
        override fun run() {
            if (!isRestRunning || isRestPaused || localRestEndElapsedMs <= 0L) {
                return
            }
            val remaining = RestTimerService.computeRemainingMillis(
                localRestEndElapsedMs, SystemClock.elapsedRealtime()
            )
            restRemainingMillis = remaining
            updateRestDisplay(remaining)
            if (remaining <= 0L) {
                isRestRunning = false
                isRestPaused = false
                localRestEndElapsedMs = -1L
                applyRestButtonsUi()
                return
            }
            handler.postDelayed(this, 250L)
        }
    }

    private val restTimerListener = RestTimerService.Listener { onRestTimerStateChanged(it) }
    private val serviceStopwatchListener = RestTimerService.StopwatchListener { onServiceStopwatchStateChanged(it) }

    private val restTimerConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val localBinder = binder as RestTimerService.LocalBinder
            val svc = localBinder.service
            restTimerService = svc
            svc.addListener(restTimerListener)
            svc.addStopwatchListener(serviceStopwatchListener)
            if (pendingStartDurationMs > 0L) {
                val dur = pendingStartDurationMs
                val ex = pendingStartExerciseName
                pendingStartDurationMs = -1L
                pendingStartExerciseName = null
                svc.startTimerDirect(dur, ex)
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            restTimerService = null
        }
    }

    private val chronoRefreshRunnable = object : Runnable {
        override fun run() {
            if (!chronometerRunning) {
                return
            }
            refreshSessionChronometerNow()
            handler.postDelayed(this, CHRONO_REFRESH_INTERVAL_MS)
        }
    }

    fun setSecondaryChronometerView(compactChrono: TextView?) {
        this.tvCompactChronometer = compactChrono
        refreshSessionChronometerNow()
    }

    fun setBottomBarViews(
        bottomStartRestBtn: View?,
        bottomRestGroup: View?,
        bottomRestTimer: TextView?
    ) {
        this.btnBottomStartRest = bottomStartRestBtn
        this.layoutBottomRestGroup = bottomRestGroup
        this.tvBottomRestTimer = bottomRestTimer
    }

    // ==================== SESSION CHRONOMETER ====================

    fun restoreSessionStart(startElapsedRealtimeMs: Long, pausedMillis: Long) {
        restoreSessionClock(
            startElapsedRealtimeMs, System.currentTimeMillis(), pausedMillis, false, -1L, -1L
        )
    }

    fun restoreSessionClock(
        startElapsedRealtimeMs: Long,
        startWallClockMs: Long,
        pausedMillis: Long,
        paused: Boolean,
        pauseStartedElapsedMs: Long,
        pauseStartedWallMs: Long
    ) {
        sessionStartElapsedRealtime = startElapsedRealtimeMs
        if (startWallClockMs > 0L) {
            sessionStartWallClockMillis = startWallClockMs
        }
        accumulatedPausedMillis = max(0L, pausedMillis)
        pauseStartedElapsedRealtime = if (paused) pauseStartedElapsedMs else -1L
        pauseStartedWallClockMillis = if (paused) pauseStartedWallMs else -1L
        refreshSessionChronometerNow()
    }

    fun restoreSessionStartFromWallClock(wallStartTimestampMs: Long?) {
        if (wallStartTimestampMs != null && wallStartTimestampMs > 0L) {
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            sessionStartElapsedRealtime = computeStartElapsedFromWallClock(
                wallStartTimestampMs, nowWall, nowElapsed
            )
            sessionStartWallClockMillis = wallStartTimestampMs
            accumulatedPausedMillis = 0L
            pauseStartedElapsedRealtime = -1L
            pauseStartedWallClockMillis = -1L
            refreshSessionChronometerNow()
        }
    }

    fun pauseSessionChronometer() {
        if (isSessionPaused) return
        pauseStartedElapsedRealtime = SystemClock.elapsedRealtime()
        pauseStartedWallClockMillis = System.currentTimeMillis()
        refreshSessionChronometerNow()
    }

    fun resumeSessionChronometer() {
        if (!isSessionPaused) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val delta = max(0L, nowElapsed - pauseStartedElapsedRealtime)
        accumulatedPausedMillis += delta
        pauseStartedElapsedRealtime = -1L
        pauseStartedWallClockMillis = -1L
        refreshSessionChronometerNow()
    }

    fun setElapsedSecondsManually(desiredElapsedSeconds: Long) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val paused = isSessionPaused
        val clock = computeManualAdjustedClock(desiredElapsedSeconds, nowElapsed, nowWall, paused)
        sessionStartElapsedRealtime = clock[0]
        sessionStartWallClockMillis = clock[1]
        accumulatedPausedMillis = clock[2]
        pauseStartedElapsedRealtime = clock[3]
        pauseStartedWallClockMillis = clock[4]
        refreshSessionChronometerNow()
    }

    val isSessionPaused: Boolean
        get() = pauseStartedElapsedRealtime >= 0L

    fun getSessionStartElapsedRealtime(): Long = sessionStartElapsedRealtime

    fun getSessionStartWallClockMillis(): Long = sessionStartWallClockMillis

    fun getRawAccumulatedPausedMillis(): Long = accumulatedPausedMillis

    fun getPausedAtElapsedRealtime(): Long = pauseStartedElapsedRealtime

    fun getPausedAtWallClockMillis(): Long = pauseStartedWallClockMillis

    fun getAccumulatedPausedMillis(): Long {
        val extraPaused = if (pauseStartedElapsedRealtime >= 0L) {
            max(0L, SystemClock.elapsedRealtime() - pauseStartedElapsedRealtime)
        } else {
            0L
        }
        return accumulatedPausedMillis + extraPaused
    }

    fun getElapsedSeconds(): Long = computeActiveElapsedSeconds(
        sessionStartElapsedRealtime,
        SystemClock.elapsedRealtime(),
        accumulatedPausedMillis,
        isSessionPaused,
        pauseStartedElapsedRealtime
    )

    fun startSessionChronometer() {
        chronometerRunning = true
        refreshSessionChronometerNow()
        handler.removeCallbacks(chronoRefreshRunnable)
        handler.postDelayed(chronoRefreshRunnable, CHRONO_REFRESH_INTERVAL_MS)
    }

    fun stopSessionChronometer() {
        chronometerRunning = false
        handler.removeCallbacks(chronoRefreshRunnable)
    }

    fun refreshSessionChronometerNow() {
        val formatted = UnitConverter.formatDuration(getElapsedSeconds())
        tvChronometer.text = formatted
        tvCompactChronometer?.text = formatted
    }

    // ==================== REST TIMER CONTROLS & SERVICE ====================

    fun setupRestTimerControls(
        btnMinus30: Button,
        btnMinus15: Button,
        btnMinus5: Button,
        btnPlus5: Button,
        btnPlus15: Button,
        btnPlus30: Button
    ) {
        updateRestDisplay(restRemainingMillis)

        btnMinus30.setOnClickListener {
            HapticFeedbackHelper.timerAdjusted(context)
            adjustRestTimer(-30_000L)
        }
        btnMinus15.setOnClickListener {
            HapticFeedbackHelper.timerAdjusted(context)
            adjustRestTimer(-15_000L)
        }
        btnMinus5.setOnClickListener {
            HapticFeedbackHelper.timerAdjusted(context)
            adjustRestTimer(-5_000L)
        }
        btnPlus5.setOnClickListener {
            HapticFeedbackHelper.timerAdjusted(context)
            adjustRestTimer(5_000L)
        }
        btnPlus15.setOnClickListener {
            HapticFeedbackHelper.timerAdjusted(context)
            adjustRestTimer(15_000L)
        }
        btnPlus30.setOnClickListener {
            HapticFeedbackHelper.timerAdjusted(context)
            adjustRestTimer(30_000L)
        }

        btnRestToggle.setOnClickListener {
            UiHelper.vibrateClick(context)
            if (isRestRunning) {
                pauseRestTimer()
            } else {
                val toStart = if (restRemainingMillis <= 1000L) defaultRestMillis else restRemainingMillis
                val servicePaused = (restTimerService?.state?.paused == true) || isRestPaused
                if (servicePaused && restRemainingMillis > 1000L) {
                    resumeRestTimer()
                } else {
                    startRestTimer(toStart, currentRestExerciseName)
                }
            }
        }
    }

    fun startRestForExercise(rawRestText: String?, exerciseName: String?) {
        val restMillis = parseRestToMillis(rawRestText, defaultRestMillis)
        defaultRestMillis = restMillis
        startRestTimer(restMillis, exerciseName)
    }

    /**
     * Syncs the displayed default rest duration to match the active exercise's configured rest
     * when the timer is currently idle (neither running nor paused).
     */
    fun previewRestForExercise(restSeconds: Int, exerciseName: String?) {
        val clamped = min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, restSeconds * 1000L))
        defaultRestMillis = clamped
        if (!isRestRunning && !isRestPaused && restTimerService?.state?.paused != true) {
            restRemainingMillis = clamped
            if (!exerciseName.isNullOrBlank()) {
                currentRestExerciseName = exerciseName
            }
            updateRestDisplay(restRemainingMillis)
        }
    }

    fun startRestTimer(durationMillis: Long, exerciseName: String?) {
        val clamped = min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, durationMillis))
        defaultRestMillis = clamped
        restRemainingMillis = clamped
        isRestPaused = false
        isRestRunning = true
        localRestEndElapsedMs = computeFreshRestEndElapsed(clamped, SystemClock.elapsedRealtime())
        currentRestExerciseName = if (exerciseName.isNullOrBlank()) {
            context.getString(R.string.workout_rest_default_label)
        } else {
            exerciseName
        }

        // Immediate UI & local fallback tick so timer never freezes even before service binds
        updateRestDisplay(restRemainingMillis)
        applyRestButtonsUi()
        handler.removeCallbacks(localRestFallbackRunnable)
        handler.postDelayed(localRestFallbackRunnable, 250L)

        val svc = restTimerService
        if (svc != null) {
            pendingStartDurationMs = -1L
            pendingStartExerciseName = null
            svc.startTimerDirect(clamped, currentRestExerciseName)
        } else {
            pendingStartDurationMs = clamped
            pendingStartExerciseName = currentRestExerciseName
        }
        sendRestTimerCommand(RestTimerService.ACTION_START, clamped, currentRestExerciseName)
    }

    fun pauseRestTimer() {
        isRestRunning = false
        isRestPaused = restRemainingMillis > 0L
        if (localRestEndElapsedMs > 0L) {
            restRemainingMillis = RestTimerService.computeRemainingMillis(
                localRestEndElapsedMs, SystemClock.elapsedRealtime()
            )
        }
        handler.removeCallbacks(localRestFallbackRunnable)
        updateRestDisplay(restRemainingMillis)
        applyRestButtonsUi()
        sendRestTimerCommand(RestTimerService.ACTION_PAUSE, 0L, null)
    }

    fun resumeRestTimer() {
        if (restRemainingMillis <= 0L) {
            startRestTimer(defaultRestMillis, currentRestExerciseName)
            return
        }
        isRestPaused = false
        isRestRunning = true
        localRestEndElapsedMs = computeFreshRestEndElapsed(
            restRemainingMillis, SystemClock.elapsedRealtime()
        )
        updateRestDisplay(restRemainingMillis)
        applyRestButtonsUi()
        handler.removeCallbacks(localRestFallbackRunnable)
        handler.postDelayed(localRestFallbackRunnable, 250L)
        sendRestTimerCommand(RestTimerService.ACTION_RESUME, 0L, null)
    }

    fun stopRestTimer() {
        isRestRunning = false
        isRestPaused = false
        localRestEndElapsedMs = -1L
        pendingStartDurationMs = -1L
        pendingStartExerciseName = null
        restRemainingMillis = 0L
        handler.removeCallbacks(localRestFallbackRunnable)
        updateRestDisplay(0L)
        applyRestButtonsUi()
        sendRestTimerCommand(RestTimerService.ACTION_STOP, 0L, null)
    }

    fun setRestTimerManually(durationMillis: Long) {
        startRestTimer(durationMillis, currentRestExerciseName)
    }

    fun adjustRestTimer(deltaMillis: Long) {
        val updated = min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, restRemainingMillis + deltaMillis))
        if (isRestRunning || isRestPaused || restTimerService?.state?.paused == true) {
            restRemainingMillis = updated
            if (isRestRunning) {
                localRestEndElapsedMs = computeFreshRestEndElapsed(updated, SystemClock.elapsedRealtime())
            }
            updateRestDisplay(updated)
            sendRestTimerCommand(RestTimerService.ACTION_ADJUST, deltaMillis, null)
        } else {
            restRemainingMillis = updated
            defaultRestMillis = updated
            updateRestDisplay(restRemainingMillis)
        }
    }

    fun bindRestService() {
        if (!isRestTimerBound) {
            isRestTimerBound = context.bindService(
                Intent(context, RestTimerService::class.java),
                restTimerConnection,
                Context.BIND_AUTO_CREATE
            )
        }
    }

    fun unbindRestService() {
        if (isRestTimerBound) {
            restTimerService?.removeListener(restTimerListener)
            restTimerService?.removeStopwatchListener(serviceStopwatchListener)
            context.unbindService(restTimerConnection)
            isRestTimerBound = false
            restTimerService = null
        }
    }

    // ==================== LIVE TIMER & STOPWATCH API ====================

    fun isRestTimerRunning(): Boolean = isRestRunning

    fun isRestTimerPaused(): Boolean = isRestPaused

    fun isRestTimerActiveOrPaused(): Boolean =
        (isRestRunning || isRestPaused) && getRestRemainingMillis() > 0L

    fun getRestRemainingMillis(): Long {
        if (isRestRunning && localRestEndElapsedMs > 0L) {
            return RestTimerService.computeRemainingMillis(
                localRestEndElapsedMs, SystemClock.elapsedRealtime()
            )
        }
        return max(0L, restRemainingMillis)
    }

    fun getRestEndElapsedRealtimeMs(): Long = if (isRestRunning) localRestEndElapsedMs else 0L

    fun addRestStateListener(listener: RestTimerService.Listener?) {
        if (listener == null) return
        restStateListeners.add(listener)
        listener.onRestTimerStateChanged(
            RestTimerService.TimerState(
                getRestRemainingMillis(),
                defaultRestMillis,
                isRestRunning,
                isRestPaused,
                currentRestExerciseName,
                getRestEndElapsedRealtimeMs()
            )
        )
    }

    fun removeRestStateListener(listener: RestTimerService.Listener?) {
        if (listener == null) return
        restStateListeners.remove(listener)
    }

    fun addStopwatchListener(listener: RestTimerService.StopwatchListener?) {
        if (listener == null) return
        stopwatchListeners.add(listener)
        listener.onStopwatchStateChanged(getStopwatchState())
    }

    fun removeStopwatchListener(listener: RestTimerService.StopwatchListener?) {
        if (listener == null) return
        stopwatchListeners.remove(listener)
    }

    fun getStopwatchState(): RestTimerService.StopwatchState {
        val svc = restTimerService
        if (svc != null) {
            return svc.stopwatchState
        }
        val elapsed = if (localSwRunning) {
            localSwAccumulatedMs + max(0L, SystemClock.elapsedRealtime() - localSwStartElapsedMs)
        } else {
            localSwAccumulatedMs
        }
        return RestTimerService.StopwatchState(
            elapsed, localSwRunning, localSwPaused,
            localSwStartElapsedMs, localSwAccumulatedMs, ArrayList(localSwLaps)
        )
    }

    fun startStopwatch() {
        val svc = restTimerService
        if (svc != null) {
            svc.startStopwatchDirect()
        } else {
            localSwStartElapsedMs = SystemClock.elapsedRealtime()
            localSwRunning = true
            localSwPaused = false
            notifyStopwatchListeners()
        }
        sendStopwatchCommand(RestTimerService.ACTION_SW_START)
    }

    fun pauseStopwatch() {
        val svc = restTimerService
        if (svc != null) {
            svc.pauseStopwatchDirect()
        } else if (localSwRunning) {
            localSwAccumulatedMs += max(0L, SystemClock.elapsedRealtime() - localSwStartElapsedMs)
            localSwRunning = false
            localSwPaused = localSwAccumulatedMs > 0L
            notifyStopwatchListeners()
        }
        sendStopwatchCommand(RestTimerService.ACTION_SW_PAUSE)
    }

    fun resumeStopwatch() {
        val svc = restTimerService
        if (svc != null) {
            svc.resumeStopwatchDirect()
        } else {
            localSwStartElapsedMs = SystemClock.elapsedRealtime()
            localSwRunning = true
            localSwPaused = false
            notifyStopwatchListeners()
        }
        sendStopwatchCommand(RestTimerService.ACTION_SW_RESUME)
    }

    fun lapStopwatch() {
        val svc = restTimerService
        if (svc != null) {
            svc.recordStopwatchLapDirect()
        } else {
            val st = getStopwatchState()
            if (st.elapsedMs > 0L) {
                val split = max(0L, st.elapsedMs - localSwLastLapTotalMs)
                localSwLastLapTotalMs = st.elapsedMs
                localSwLaps.add(0, RestTimerService.StopwatchLap(localSwLaps.size + 1, split, st.elapsedMs))
                notifyStopwatchListeners()
            }
        }
        sendStopwatchCommand(RestTimerService.ACTION_SW_LAP)
    }

    fun resetStopwatch() {
        val svc = restTimerService
        if (svc != null) {
            svc.resetStopwatchDirect()
        } else {
            localSwRunning = false
            localSwPaused = false
            localSwStartElapsedMs = 0L
            localSwAccumulatedMs = 0L
            localSwLastLapTotalMs = 0L
            localSwLaps.clear()
            notifyStopwatchListeners()
        }
        sendStopwatchCommand(RestTimerService.ACTION_SW_RESET)
    }

    private fun sendStopwatchCommand(action: String) {
        val intent = Intent(context, RestTimerService::class.java).setAction(action)
        try {
            if (action == RestTimerService.ACTION_SW_START || action == RestTimerService.ACTION_SW_RESUME) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    private fun onServiceStopwatchStateChanged(state: RestTimerService.StopwatchState) {
        localSwRunning = state.running
        localSwPaused = state.paused
        localSwStartElapsedMs = state.startElapsedRealtimeMs
        localSwAccumulatedMs = state.accumulatedMs
        localSwLaps.clear()
        localSwLaps.addAll(state.laps)
        for (l in stopwatchListeners) {
            l.onStopwatchStateChanged(state)
        }
    }

    private fun notifyStopwatchListeners() {
        val st = getStopwatchState()
        for (l in stopwatchListeners) {
            l.onStopwatchStateChanged(st)
        }
    }

    fun destroy() {
        stopSessionChronometer()
        handler.removeCallbacks(localRestFallbackRunnable)
    }

    private fun updateRestDisplay(millis: Long) {
        val totalSec = (millis + 999L) / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val formatted = String.format(Locale.US, "%02d:%02d", mins, secs)
        tvRestTimer.text = formatted
        tvBottomRestTimer?.text = formatted
    }

    private fun applyRestButtonsUi() {
        val showBottomRest = (isRestRunning || isRestPaused) && restRemainingMillis > 0L
        layoutBottomRestGroup?.visibility = if (showBottomRest) View.VISIBLE else View.GONE
        btnBottomStartRest?.visibility = if (showBottomRest) View.GONE else View.VISIBLE
        when {
            isRestRunning -> {
                btnRestToggle.setText(R.string.workout_rest_pause)
                tvRestTimer.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            }
            isRestPaused -> {
                btnRestToggle.setText(R.string.workout_rest_resume)
                tvRestTimer.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }
            else -> {
                btnRestToggle.setText(R.string.workout_rest_start)
                tvRestTimer.setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (restRemainingMillis == 0L) R.color.positive_gain else R.color.text_secondary
                    )
                )
            }
        }
    }

    private fun sendRestTimerCommand(action: String, value: Long, exerciseName: String?) {
        val intent = Intent(context, RestTimerService::class.java).setAction(action)
        try {
            if (RestTimerService.ACTION_START == action) {
                intent.putExtra(RestTimerService.EXTRA_DURATION_MILLIS, value)
                intent.putExtra(RestTimerService.EXTRA_EXERCISE_NAME, exerciseName)
                ContextCompat.startForegroundService(context, intent)
            } else {
                if (RestTimerService.ACTION_ADJUST == action) {
                    intent.putExtra(RestTimerService.EXTRA_ADJUSTMENT_MILLIS, value)
                }
                context.startService(intent)
            }
        } catch (_: Exception) {
            try {
                context.startService(intent)
            } catch (_: Exception) {
                // Local fallback countdown remains active and responsive
            }
        }
    }

    private fun onRestTimerStateChanged(state: RestTimerService.TimerState) {
        if (!state.active && !state.paused && state.remainingMillis == 0L && state.totalMillis == 0L) {
            return
        }
        val wasRunning = isRestRunning
        restRemainingMillis = state.remainingMillis
        isRestRunning = state.active
        isRestPaused = state.paused
        currentRestExerciseName = state.exerciseName
        if (isRestRunning && restRemainingMillis > 0L) {
            localRestEndElapsedMs = SystemClock.elapsedRealtime() + restRemainingMillis
            handler.removeCallbacks(localRestFallbackRunnable)
            handler.postDelayed(localRestFallbackRunnable, 250L)
        } else {
            handler.removeCallbacks(localRestFallbackRunnable)
        }
        updateRestDisplay(restRemainingMillis)
        applyRestButtonsUi()
        for (l in restStateListeners) {
            l.onRestTimerStateChanged(state)
        }
        if (wasRunning && restRemainingMillis == 0L) {
            Toast.makeText(
                context,
                context.getString(R.string.workout_rest_finished_toast),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    companion object {
        const val MIN_REST_MILLIS = 5_000L
        const val MAX_REST_MILLIS = 600_000L
        private const val CHRONO_REFRESH_INTERVAL_MS = 500L

        @JvmStatic
        fun computeElapsedSeconds(
            startElapsedRealtimeMs: Long,
            nowElapsedRealtimeMs: Long,
            accumulatedPausedMs: Long
        ): Long {
            val activeMillis = max(
                0L,
                nowElapsedRealtimeMs - startElapsedRealtimeMs - max(0L, accumulatedPausedMs)
            )
            return activeMillis / 1000L
        }

        @JvmStatic
        fun computeManualAdjustedClock(
            desiredElapsedSeconds: Long,
            nowElapsedMs: Long,
            nowWallMs: Long,
            paused: Boolean
        ): LongArray {
            val maxSeconds = 24L * 3600L - 1L
            val clampedSeconds = max(0L, min(maxSeconds, desiredElapsedSeconds))
            val desiredMs = clampedSeconds * 1000L
            val newStartElapsed = nowElapsedMs - desiredMs
            val newStartWall = nowWallMs - desiredMs
            val newPauseElapsed = if (paused) nowElapsedMs else -1L
            val newPauseWall = if (paused) nowWallMs else -1L
            return longArrayOf(newStartElapsed, newStartWall, 0L, newPauseElapsed, newPauseWall)
        }

        @JvmStatic
        fun computeFreshRestEndElapsed(durationMillis: Long, nowElapsedMs: Long): Long {
            val clamped = min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, durationMillis))
            return nowElapsedMs + clamped
        }

        @JvmStatic
        fun computeActiveElapsedSeconds(
            startElapsedRealtimeMs: Long,
            nowElapsedRealtimeMs: Long,
            accumulatedPausedMs: Long,
            paused: Boolean,
            pauseStartedElapsedMs: Long
        ): Long {
            val effectiveNow = if (paused && pauseStartedElapsedMs >= 0L) {
                pauseStartedElapsedMs
            } else {
                nowElapsedRealtimeMs
            }
            return computeElapsedSeconds(startElapsedRealtimeMs, effectiveNow, accumulatedPausedMs)
        }

        @JvmStatic
        fun formatStopwatchCentiseconds(elapsedMs: Long): String {
            val safeMs = max(0L, elapsedMs)
            val totalSeconds = safeMs / 1000L
            val centiseconds = (safeMs % 1000L) / 10L
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%02d:%02d:%02d.%02d", hours, minutes, seconds, centiseconds)
            } else {
                String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centiseconds)
            }
        }

        @JvmStatic
        fun formatRestSecondsMmSs(totalSeconds: Int): String {
            val clamped = max(5, min(600, totalSeconds))
            val mins = clamped / 60
            val secs = clamped % 60
            return String.format(Locale.US, "%d:%02d", mins, secs)
        }

        @JvmStatic
        fun formatRestMillisMmSs(millis: Long): String {
            val clamped = min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, millis))
            val totalSec = (clamped / 1000.0).roundToInt()
            return formatRestSecondsMmSs(totalSec)
        }

        @JvmStatic
        fun parseRestToSeconds(raw: String?, fallbackSeconds: Int): Int {
            val millis = parseRestToMillis(raw, fallbackSeconds * 1000L)
            return max(5L, min(600L, (millis / 1000.0).roundToLong())).toInt()
        }

        @JvmStatic
        fun computeStartElapsedFromWallClock(
            wallStartTimestampMs: Long,
            nowWallMs: Long,
            nowElapsedRealtimeMs: Long
        ): Long {
            if (wallStartTimestampMs <= 0L) {
                return nowElapsedRealtimeMs
            }
            val elapsedWallMs = max(0L, nowWallMs - wallStartTimestampMs)
            // Clamp to 24h max in case of extreme wall-clock skew
            val clampedElapsedMs = min(elapsedWallMs, 24L * 3600L * 1000L)
            return nowElapsedRealtimeMs - clampedElapsedMs
        }

        @JvmStatic
        fun parseRestToMillis(raw: String?, fallbackMillis: Long): Long {
            if (raw == null) return fallbackMillis
            val clean = raw.trim().lowercase(Locale.US).replace(" ", "")
            if (clean.isEmpty()) return fallbackMillis

            return try {
                val totalSeconds = when {
                    clean.contains(":") -> {
                        val parts = clean.split(":")
                        val mins = if (parts.isNotEmpty() && parts[0].isNotEmpty()) parts[0].toLong() else 0L
                        val secs = if (parts.size > 1 && parts[1].isNotEmpty()) parts[1].toLong() else 0L
                        (mins * 60L) + secs
                    }
                    clean.endsWith("min") -> (clean.replace("min", "").toDouble() * 60.0).roundToLong()
                    clean.endsWith("m") -> (clean.replace("m", "").toDouble() * 60.0).roundToLong()
                    clean.endsWith("sec") -> clean.replace("sec", "").toDouble().roundToLong()
                    clean.endsWith("s") -> clean.replace("s", "").toDouble().roundToLong()
                    else -> clean.toDouble().roundToLong()
                }

                if (totalSeconds <= 0L) fallbackMillis
                else min(MAX_REST_MILLIS, max(MIN_REST_MILLIS, totalSeconds * 1000L))
            } catch (_: NumberFormatException) {
                fallbackMillis
            }
        }
    }
}
