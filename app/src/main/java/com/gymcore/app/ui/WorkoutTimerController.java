package com.gymcore.app.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.gymcore.app.R;
import com.gymcore.app.service.RestTimerService;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.Locale;

/**
 * Manages the Doze-immune workout session chronometer (backed by SystemClock.elapsedRealtime)
 * and the RestTimerService binding/controls for WorkoutActivity.
 */
public final class WorkoutTimerController {

    public static final long MIN_REST_MILLIS = 5_000L;
    public static final long MAX_REST_MILLIS = 600_000L;
    private static final long CHRONO_REFRESH_INTERVAL_MS = 500L;

    private final Context context;
    private final TextView tvChronometer;
    @Nullable
    private TextView tvCompactChronometer;
    @Nullable
    private android.view.View btnBottomStartRest;
    @Nullable
    private android.view.View layoutBottomRestGroup;
    @Nullable
    private TextView tvBottomRestTimer;
    private final TextView tvRestTimer;
    private final Button btnRestToggle;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private long sessionStartElapsedRealtime;
    private long sessionStartWallClockMillis;
    private long accumulatedPausedMillis;
    private long pauseStartedElapsedRealtime = -1L;
    private long pauseStartedWallClockMillis = -1L;
    private boolean chronometerRunning;

    private long defaultRestMillis = 90_000L;
    private long restRemainingMillis = 90_000L;
    private boolean isRestRunning = false;
    private boolean isRestPaused = false;
    private long localRestEndElapsedMs = -1L;
    private long pendingStartDurationMs = -1L;
    @Nullable
    private String pendingStartExerciseName = null;
    private String currentRestExerciseName;
    private RestTimerService restTimerService;
    private boolean isRestTimerBound;

    private final Runnable localRestFallbackRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRestRunning || isRestPaused || localRestEndElapsedMs <= 0L) {
                return;
            }
            long remaining = RestTimerService.computeRemainingMillis(
                    localRestEndElapsedMs, SystemClock.elapsedRealtime());
            restRemainingMillis = remaining;
            updateRestDisplay(remaining);
            if (remaining <= 0L) {
                isRestRunning = false;
                isRestPaused = false;
                localRestEndElapsedMs = -1L;
                applyRestButtonsUi();
                return;
            }
            handler.postDelayed(this, 250L);
        }
    };

    private final RestTimerService.Listener restTimerListener = this::onRestTimerStateChanged;
    private final ServiceConnection restTimerConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            RestTimerService.LocalBinder localBinder = (RestTimerService.LocalBinder) binder;
            restTimerService = localBinder.getService();
            restTimerService.addListener(restTimerListener);
            if (pendingStartDurationMs > 0L) {
                long dur = pendingStartDurationMs;
                String ex = pendingStartExerciseName;
                pendingStartDurationMs = -1L;
                pendingStartExerciseName = null;
                restTimerService.startTimerDirect(dur, ex);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            restTimerService = null;
        }
    };

    private final Runnable chronoRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (!chronometerRunning) {
                return;
            }
            refreshSessionChronometerNow();
            handler.postDelayed(this, CHRONO_REFRESH_INTERVAL_MS);
        }
    };

    public WorkoutTimerController(@NonNull Context context,
                                  @NonNull TextView tvChronometer,
                                  @NonNull TextView tvRestTimer,
                                  @NonNull Button btnRestToggle) {
        this.context = context;
        this.tvChronometer = tvChronometer;
        this.tvRestTimer = tvRestTimer;
        this.btnRestToggle = btnRestToggle;
        this.sessionStartElapsedRealtime = SystemClock.elapsedRealtime();
        this.sessionStartWallClockMillis = System.currentTimeMillis();
        this.currentRestExerciseName = context.getString(R.string.workout_rest_default_label);
    }

    public void setSecondaryChronometerView(@Nullable TextView compactChrono) {
        this.tvCompactChronometer = compactChrono;
        refreshSessionChronometerNow();
    }

    public void setBottomBarViews(@Nullable android.view.View bottomStartRestBtn,
                                  @Nullable android.view.View bottomRestGroup,
                                  @Nullable TextView bottomRestTimer) {
        this.btnBottomStartRest = bottomStartRestBtn;
        this.layoutBottomRestGroup = bottomRestGroup;
        this.tvBottomRestTimer = bottomRestTimer;
    }

    // ==================== PURE MONOTONIC TIME MATH (UNIT-TESTABLE) ====================

    public static long computeElapsedSeconds(long startElapsedRealtimeMs,
                                             long nowElapsedRealtimeMs,
                                             long accumulatedPausedMs) {
        long activeMillis = Math.max(0L,
                nowElapsedRealtimeMs - startElapsedRealtimeMs - Math.max(0L, accumulatedPausedMs));
        return activeMillis / 1000L;
    }

    public static long[] computeManualAdjustedClock(long desiredElapsedSeconds,
                                                    long nowElapsedMs,
                                                    long nowWallMs,
                                                    boolean paused) {
        long maxSeconds = 24L * 3600L - 1L;
        long clampedSeconds = Math.max(0L, Math.min(maxSeconds, desiredElapsedSeconds));
        long desiredMs = clampedSeconds * 1000L;
        long newStartElapsed = nowElapsedMs - desiredMs;
        long newStartWall = nowWallMs - desiredMs;
        long newPauseElapsed = paused ? nowElapsedMs : -1L;
        long newPauseWall = paused ? nowWallMs : -1L;
        return new long[]{newStartElapsed, newStartWall, 0L, newPauseElapsed, newPauseWall};
    }

    public static long computeFreshRestEndElapsed(long durationMillis, long nowElapsedMs) {
        long clamped = Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, durationMillis));
        return nowElapsedMs + clamped;
    }

    public static long computeActiveElapsedSeconds(long startElapsedRealtimeMs,
                                                   long nowElapsedRealtimeMs,
                                                   long accumulatedPausedMs,
                                                   boolean paused,
                                                   long pauseStartedElapsedMs) {
        long effectiveNow = (paused && pauseStartedElapsedMs >= 0L)
                ? pauseStartedElapsedMs
                : nowElapsedRealtimeMs;
        return computeElapsedSeconds(startElapsedRealtimeMs, effectiveNow, accumulatedPausedMs);
    }

    @NonNull
    public static String formatRestSecondsMmSs(int totalSeconds) {
        int clamped = Math.max(5, Math.min(600, totalSeconds));
        int mins = clamped / 60;
        int secs = clamped % 60;
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    @NonNull
    public static String formatRestMillisMmSs(long millis) {
        long clamped = Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, millis));
        int totalSec = (int) Math.round(clamped / 1000.0);
        return formatRestSecondsMmSs(totalSec);
    }

    public static int parseRestToSeconds(@Nullable String raw, int fallbackSeconds) {
        long millis = parseRestToMillis(raw, fallbackSeconds * 1000L);
        return (int) Math.max(5L, Math.min(600L, Math.round(millis / 1000.0)));
    }

    public static long computeStartElapsedFromWallClock(long wallStartTimestampMs,
                                                        long nowWallMs,
                                                        long nowElapsedRealtimeMs) {
        if (wallStartTimestampMs <= 0L) {
            return nowElapsedRealtimeMs;
        }
        long elapsedWallMs = Math.max(0L, nowWallMs - wallStartTimestampMs);
        // Clamp to 24h max in case of extreme wall-clock skew
        long clampedElapsedMs = Math.min(elapsedWallMs, 24L * 3600L * 1000L);
        return nowElapsedRealtimeMs - clampedElapsedMs;
    }

    public static long parseRestToMillis(@Nullable String raw, long fallbackMillis) {
        if (raw == null) return fallbackMillis;
        String clean = raw.trim().toLowerCase(Locale.US).replace(" ", "");
        if (clean.isEmpty()) return fallbackMillis;

        try {
            long totalSeconds;
            if (clean.contains(":")) {
                String[] parts = clean.split(":");
                long mins = parts.length > 0 && !parts[0].isEmpty() ? Long.parseLong(parts[0]) : 0;
                long secs = parts.length > 1 && !parts[1].isEmpty() ? Long.parseLong(parts[1]) : 0;
                totalSeconds = (mins * 60L) + secs;
            } else if (clean.endsWith("min")) {
                double mins = Double.parseDouble(clean.replace("min", ""));
                totalSeconds = Math.round(mins * 60.0);
            } else if (clean.endsWith("m")) {
                double mins = Double.parseDouble(clean.replace("m", ""));
                totalSeconds = Math.round(mins * 60.0);
            } else if (clean.endsWith("sec")) {
                totalSeconds = Math.round(Double.parseDouble(clean.replace("sec", "")));
            } else if (clean.endsWith("s")) {
                totalSeconds = Math.round(Double.parseDouble(clean.replace("s", "")));
            } else {
                totalSeconds = Math.round(Double.parseDouble(clean));
            }

            if (totalSeconds <= 0) return fallbackMillis;
            return Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, totalSeconds * 1000L));
        } catch (NumberFormatException e) {
            return fallbackMillis;
        }
    }

    // ==================== SESSION CHRONOMETER ====================

    public void restoreSessionStart(long startElapsedRealtimeMs, long pausedMillis) {
        restoreSessionClock(startElapsedRealtimeMs, System.currentTimeMillis(), pausedMillis, false, -1L, -1L);
    }

    public void restoreSessionClock(long startElapsedRealtimeMs,
                                    long startWallClockMs,
                                    long pausedMillis,
                                    boolean paused,
                                    long pauseStartedElapsedMs,
                                    long pauseStartedWallMs) {
        this.sessionStartElapsedRealtime = startElapsedRealtimeMs;
        if (startWallClockMs > 0L) {
            this.sessionStartWallClockMillis = startWallClockMs;
        }
        this.accumulatedPausedMillis = Math.max(0L, pausedMillis);
        this.pauseStartedElapsedRealtime = paused ? pauseStartedElapsedMs : -1L;
        this.pauseStartedWallClockMillis = paused ? pauseStartedWallMs : -1L;
        refreshSessionChronometerNow();
    }

    public void restoreSessionStartFromWallClock(@Nullable Long wallStartTimestampMs) {
        if (wallStartTimestampMs != null && wallStartTimestampMs > 0L) {
            long nowWall = System.currentTimeMillis();
            long nowElapsed = SystemClock.elapsedRealtime();
            this.sessionStartElapsedRealtime = computeStartElapsedFromWallClock(
                    wallStartTimestampMs, nowWall, nowElapsed);
            this.sessionStartWallClockMillis = wallStartTimestampMs;
            this.accumulatedPausedMillis = 0L;
            this.pauseStartedElapsedRealtime = -1L;
            this.pauseStartedWallClockMillis = -1L;
            refreshSessionChronometerNow();
        }
    }

    public void pauseSessionChronometer() {
        if (isSessionPaused()) {
            return;
        }
        pauseStartedElapsedRealtime = SystemClock.elapsedRealtime();
        pauseStartedWallClockMillis = System.currentTimeMillis();
        refreshSessionChronometerNow();
    }

    public void resumeSessionChronometer() {
        if (!isSessionPaused()) {
            return;
        }
        long nowElapsed = SystemClock.elapsedRealtime();
        long delta = Math.max(0L, nowElapsed - pauseStartedElapsedRealtime);
        accumulatedPausedMillis += delta;
        pauseStartedElapsedRealtime = -1L;
        pauseStartedWallClockMillis = -1L;
        refreshSessionChronometerNow();
    }

    public void setElapsedSecondsManually(long desiredElapsedSeconds) {
        long nowElapsed = SystemClock.elapsedRealtime();
        long nowWall = System.currentTimeMillis();
        boolean paused = isSessionPaused();
        long[] clock = computeManualAdjustedClock(desiredElapsedSeconds, nowElapsed, nowWall, paused);
        this.sessionStartElapsedRealtime = clock[0];
        this.sessionStartWallClockMillis = clock[1];
        this.accumulatedPausedMillis = clock[2];
        this.pauseStartedElapsedRealtime = clock[3];
        this.pauseStartedWallClockMillis = clock[4];
        refreshSessionChronometerNow();
    }

    public boolean isSessionPaused() {
        return pauseStartedElapsedRealtime >= 0L;
    }

    public long getSessionStartElapsedRealtime() {
        return sessionStartElapsedRealtime;
    }

    public long getSessionStartWallClockMillis() {
        return sessionStartWallClockMillis;
    }

    public long getRawAccumulatedPausedMillis() {
        return accumulatedPausedMillis;
    }

    public long getPausedAtElapsedRealtime() {
        return pauseStartedElapsedRealtime;
    }

    public long getPausedAtWallClockMillis() {
        return pauseStartedWallClockMillis;
    }

    public long getAccumulatedPausedMillis() {
        long extraPaused = pauseStartedElapsedRealtime >= 0L
                ? Math.max(0L, SystemClock.elapsedRealtime() - pauseStartedElapsedRealtime)
                : 0L;
        return accumulatedPausedMillis + extraPaused;
    }

    public long getElapsedSeconds() {
        return computeActiveElapsedSeconds(
                sessionStartElapsedRealtime,
                SystemClock.elapsedRealtime(),
                accumulatedPausedMillis,
                isSessionPaused(),
                pauseStartedElapsedRealtime
        );
    }

    public void startSessionChronometer() {
        chronometerRunning = true;
        refreshSessionChronometerNow();
        handler.removeCallbacks(chronoRefreshRunnable);
        handler.postDelayed(chronoRefreshRunnable, CHRONO_REFRESH_INTERVAL_MS);
    }

    public void stopSessionChronometer() {
        chronometerRunning = false;
        handler.removeCallbacks(chronoRefreshRunnable);
    }

    public void refreshSessionChronometerNow() {
        String formatted = UnitConverter.formatDuration(getElapsedSeconds());
        tvChronometer.setText(formatted);
        if (tvCompactChronometer != null) {
            tvCompactChronometer.setText(formatted);
        }
    }

    // ==================== REST TIMER CONTROLS & SERVICE ====================

    public void setupRestTimerControls(Button btnMinus30, Button btnMinus15, Button btnMinus5,
                                       Button btnPlus5, Button btnPlus15, Button btnPlus30) {
        updateRestDisplay(restRemainingMillis);

        btnMinus30.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(context);
            adjustRestTimer(-30_000L);
        });
        btnMinus15.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(context);
            adjustRestTimer(-15_000L);
        });
        btnMinus5.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(context);
            adjustRestTimer(-5_000L);
        });
        btnPlus5.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(context);
            adjustRestTimer(5_000L);
        });
        btnPlus15.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(context);
            adjustRestTimer(15_000L);
        });
        btnPlus30.setOnClickListener(v -> {
            HapticFeedbackHelper.timerAdjusted(context);
            adjustRestTimer(30_000L);
        });

        btnRestToggle.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            if (isRestRunning) {
                pauseRestTimer();
            } else {
                long toStart = restRemainingMillis <= 1000L ? defaultRestMillis : restRemainingMillis;
                boolean servicePaused = (restTimerService != null && restTimerService.getState().paused)
                        || isRestPaused;
                if (servicePaused && restRemainingMillis > 1000L) {
                    resumeRestTimer();
                } else {
                    startRestTimer(toStart, currentRestExerciseName);
                }
            }
        });
    }

    public void startRestForExercise(@Nullable String rawRestText, @Nullable String exerciseName) {
        long restMillis = parseRestToMillis(rawRestText, defaultRestMillis);
        defaultRestMillis = restMillis;
        startRestTimer(restMillis, exerciseName);
    }

    public void startRestTimer(long durationMillis, @Nullable String exerciseName) {
        long clamped = Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, durationMillis));
        defaultRestMillis = clamped;
        restRemainingMillis = clamped;
        isRestPaused = false;
        isRestRunning = true;
        localRestEndElapsedMs = computeFreshRestEndElapsed(clamped, SystemClock.elapsedRealtime());
        currentRestExerciseName = exerciseName == null || exerciseName.trim().isEmpty()
                ? context.getString(R.string.workout_rest_default_label) : exerciseName;

        // Immediate UI & local fallback tick so timer never freezes even before service binds
        updateRestDisplay(restRemainingMillis);
        applyRestButtonsUi();
        handler.removeCallbacks(localRestFallbackRunnable);
        handler.postDelayed(localRestFallbackRunnable, 250L);

        if (restTimerService != null) {
            pendingStartDurationMs = -1L;
            pendingStartExerciseName = null;
            restTimerService.startTimerDirect(clamped, currentRestExerciseName);
        } else {
            pendingStartDurationMs = clamped;
            pendingStartExerciseName = currentRestExerciseName;
        }
        sendRestTimerCommand(RestTimerService.ACTION_START, clamped, currentRestExerciseName);
    }

    public void pauseRestTimer() {
        isRestRunning = false;
        isRestPaused = restRemainingMillis > 0L;
        if (localRestEndElapsedMs > 0L) {
            restRemainingMillis = RestTimerService.computeRemainingMillis(
                    localRestEndElapsedMs, SystemClock.elapsedRealtime());
        }
        handler.removeCallbacks(localRestFallbackRunnable);
        updateRestDisplay(restRemainingMillis);
        applyRestButtonsUi();
        sendRestTimerCommand(RestTimerService.ACTION_PAUSE, 0L, null);
    }

    public void resumeRestTimer() {
        if (restRemainingMillis <= 0L) {
            startRestTimer(defaultRestMillis, currentRestExerciseName);
            return;
        }
        isRestPaused = false;
        isRestRunning = true;
        localRestEndElapsedMs = computeFreshRestEndElapsed(
                restRemainingMillis, SystemClock.elapsedRealtime());
        updateRestDisplay(restRemainingMillis);
        applyRestButtonsUi();
        handler.removeCallbacks(localRestFallbackRunnable);
        handler.postDelayed(localRestFallbackRunnable, 250L);
        sendRestTimerCommand(RestTimerService.ACTION_RESUME, 0L, null);
    }

    public void stopRestTimer() {
        isRestRunning = false;
        isRestPaused = false;
        localRestEndElapsedMs = -1L;
        pendingStartDurationMs = -1L;
        pendingStartExerciseName = null;
        restRemainingMillis = 0L;
        handler.removeCallbacks(localRestFallbackRunnable);
        updateRestDisplay(0L);
        applyRestButtonsUi();
        sendRestTimerCommand(RestTimerService.ACTION_STOP, 0L, null);
    }

    public void setRestTimerManually(long durationMillis) {
        startRestTimer(durationMillis, currentRestExerciseName);
    }

    public void adjustRestTimer(long deltaMillis) {
        long updated = Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, restRemainingMillis + deltaMillis));
        if (isRestRunning || isRestPaused
                || (restTimerService != null && restTimerService.getState().paused)) {
            restRemainingMillis = updated;
            if (isRestRunning) {
                localRestEndElapsedMs = computeFreshRestEndElapsed(updated, SystemClock.elapsedRealtime());
            }
            updateRestDisplay(updated);
            sendRestTimerCommand(RestTimerService.ACTION_ADJUST, deltaMillis, null);
        } else {
            restRemainingMillis = updated;
            defaultRestMillis = updated;
            updateRestDisplay(restRemainingMillis);
        }
    }

    public void bindRestService() {
        if (!isRestTimerBound) {
            isRestTimerBound = context.bindService(
                    new Intent(context, RestTimerService.class),
                    restTimerConnection,
                    Context.BIND_AUTO_CREATE
            );
        }
    }

    public void unbindRestService() {
        if (isRestTimerBound) {
            if (restTimerService != null) {
                restTimerService.removeListener(restTimerListener);
            }
            context.unbindService(restTimerConnection);
            isRestTimerBound = false;
            restTimerService = null;
        }
    }

    public void destroy() {
        stopSessionChronometer();
        handler.removeCallbacks(localRestFallbackRunnable);
    }

    private void updateRestDisplay(long millis) {
        long totalSec = (millis + 999L) / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        String formatted = String.format(Locale.US, "%02d:%02d", mins, secs);
        tvRestTimer.setText(formatted);
        if (tvBottomRestTimer != null) {
            tvBottomRestTimer.setText(formatted);
        }
    }

    private void applyRestButtonsUi() {
        boolean showBottomRest = (isRestRunning || isRestPaused) && restRemainingMillis > 0L;
        if (layoutBottomRestGroup != null) {
            layoutBottomRestGroup.setVisibility(showBottomRest
                    ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (btnBottomStartRest != null) {
            btnBottomStartRest.setVisibility(showBottomRest
                    ? android.view.View.GONE : android.view.View.VISIBLE);
        }
        if (isRestRunning) {
            btnRestToggle.setText(R.string.workout_rest_pause);
            tvRestTimer.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        } else if (isRestPaused) {
            btnRestToggle.setText(R.string.workout_rest_resume);
            tvRestTimer.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        } else {
            btnRestToggle.setText(R.string.workout_rest_start);
            tvRestTimer.setTextColor(ContextCompat.getColor(context,
                    restRemainingMillis == 0L ? R.color.positive_gain : R.color.text_secondary));
        }
    }

    private void sendRestTimerCommand(String action, long value, @Nullable String exerciseName) {
        Intent intent = new Intent(context, RestTimerService.class).setAction(action);
        try {
            if (RestTimerService.ACTION_START.equals(action)) {
                intent.putExtra(RestTimerService.EXTRA_DURATION_MILLIS, value);
                intent.putExtra(RestTimerService.EXTRA_EXERCISE_NAME, exerciseName);
                ContextCompat.startForegroundService(context, intent);
            } else {
                if (RestTimerService.ACTION_ADJUST.equals(action)) {
                    intent.putExtra(RestTimerService.EXTRA_ADJUSTMENT_MILLIS, value);
                }
                context.startService(intent);
            }
        } catch (Exception ignored) {
            try {
                context.startService(intent);
            } catch (Exception ignoredAgain) {
                // Local fallback countdown remains active and responsive
            }
        }
    }

    private void onRestTimerStateChanged(RestTimerService.TimerState state) {
        if (!state.active && !state.paused && state.remainingMillis == 0L && state.totalMillis == 0L) {
            return;
        }
        boolean wasRunning = isRestRunning;
        restRemainingMillis = state.remainingMillis;
        isRestRunning = state.active;
        isRestPaused = state.paused;
        currentRestExerciseName = state.exerciseName;
        if (isRestRunning && restRemainingMillis > 0L) {
            localRestEndElapsedMs = SystemClock.elapsedRealtime() + restRemainingMillis;
            handler.removeCallbacks(localRestFallbackRunnable);
            handler.postDelayed(localRestFallbackRunnable, 250L);
        } else {
            handler.removeCallbacks(localRestFallbackRunnable);
        }
        updateRestDisplay(restRemainingMillis);
        applyRestButtonsUi();
        if (wasRunning && restRemainingMillis == 0L) {
            Toast.makeText(context, context.getString(R.string.workout_rest_finished_toast),
                    Toast.LENGTH_SHORT).show();
        }
    }
}
