package com.gymcore.app.service;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.gymcore.app.R;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.utils.LocaleHelper;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Unified ForegroundService powering two independent Live Update notifications:
 * - {@link ActiveSessionNotificationHelper#NOTIFICATION_ID_WORKOUT}: Active workout chronometer
 *   while an {@link ActiveWorkoutDraftStore} draft exists (even when minimized or switching tabs).
 * - {@link ActiveSessionNotificationHelper#NOTIFICATION_ID_REST_TIMER}: Rest timer countdown
 *   with Pause/Resume, +15 s, Skip, and alarm/vibration upon completion.
 */
public class RestTimerService extends Service {

    public static final String ACTION_START = "com.gymcore.app.action.REST_TIMER_START";
    public static final String ACTION_ADJUST = "com.gymcore.app.action.REST_TIMER_ADJUST";
    public static final String ACTION_PAUSE = "com.gymcore.app.action.REST_TIMER_PAUSE";
    public static final String ACTION_RESUME = "com.gymcore.app.action.REST_TIMER_RESUME";
    public static final String ACTION_SKIP = "com.gymcore.app.action.REST_TIMER_SKIP";
    public static final String ACTION_STOP = "com.gymcore.app.action.REST_TIMER_STOP";

    public static final String ACTION_SYNC_WORKOUT = "com.gymcore.app.action.WORKOUT_LIVE_SYNC";
    public static final String ACTION_WORKOUT_TOGGLE_PAUSE = "com.gymcore.app.action.WORKOUT_LIVE_TOGGLE_PAUSE";
    public static final String ACTION_CLEAR_ALL = "com.gymcore.app.action.WORKOUT_LIVE_CLEAR_ALL";

    public static final String EXTRA_DURATION_MILLIS = "duration_millis";
    public static final String EXTRA_ADJUSTMENT_MILLIS = "adjustment_millis";
    public static final String EXTRA_EXERCISE_NAME = "exercise_name";

    private static final String CHANNEL_FINISHED_PREFIX = "rest_timer_finished_";
    private static final long MIN_REST_MILLIS = 5_000L;
    private static final long MAX_REST_MILLIS = 600_000L;
    private static final long TICK_INTERVAL_MILLIS = 1_000L;

    public interface Listener {
        void onRestTimerStateChanged(TimerState state);
    }

    public interface WorkoutDraftListener {
        void onWorkoutDraftUpdatedFromNotification(
                @NonNull ActiveWorkoutDraftStore.ActiveWorkoutDraft updatedDraft);
    }

    private static final Set<WorkoutDraftListener> WORKOUT_DRAFT_LISTENERS =
            new CopyOnWriteArraySet<>();

    public static void addWorkoutDraftListener(@Nullable WorkoutDraftListener listener) {
        if (listener != null) {
            WORKOUT_DRAFT_LISTENERS.add(listener);
        }
    }

    public static void removeWorkoutDraftListener(@Nullable WorkoutDraftListener listener) {
        if (listener != null) {
            WORKOUT_DRAFT_LISTENERS.remove(listener);
        }
    }

    /** Starts or updates the active workout Live Update notification safely (no crash if denied). */
    public static void syncWorkoutNotification(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        if (ActiveWorkoutDraftStore.load(appCtx) == null) {
            ActiveSessionNotificationHelper.cancelWorkoutNotification(appCtx);
            return;
        }
        if (!ActiveSessionNotificationHelper.canPostNotifications(appCtx)) {
            return;
        }
        Intent intent = new Intent(appCtx, RestTimerService.class).setAction(ACTION_SYNC_WORKOUT);
        try {
            ContextCompat.startForegroundService(appCtx, intent);
        } catch (IllegalStateException | SecurityException ignored) {
            // Fall back to direct notify if foreground start is temporarily blocked
            ActiveSessionNotificationHelper.ensureBaseChannels(appCtx);
            ActiveWorkoutDraftStore.ActiveWorkoutDraft draft = ActiveWorkoutDraftStore.load(appCtx);
            if (draft != null) {
                Notification notif = ActiveSessionNotificationHelper.buildWorkoutNotification(
                        appCtx, draft, SystemClock.elapsedRealtime(), System.currentTimeMillis());
                ActiveSessionNotificationHelper.notifyIfAllowed(
                        appCtx, ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT, notif);
            }
        }
    }

    /** Cancels both active workout and rest timer notifications and stops the service cleanly. */
    public static void clearAllLiveNotifications(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        ActiveSessionNotificationHelper.cancelAll(appCtx);
        try {
            appCtx.startService(new Intent(appCtx, RestTimerService.class).setAction(ACTION_CLEAR_ALL));
        } catch (IllegalStateException | SecurityException ignored) {
            // Service not running or background restricted; notifications already canceled above
        }
    }

    public static final class TimerState {
        public final long remainingMillis;
        public final long totalMillis;
        public final boolean active;
        public final boolean paused;
        public final String exerciseName;

        private TimerState(long remainingMillis, long totalMillis, boolean active,
                           boolean paused, String exerciseName) {
            this.remainingMillis = remainingMillis;
            this.totalMillis = totalMillis;
            this.active = active;
            this.paused = paused;
            this.exerciseName = exerciseName;
        }
    }

    public class LocalBinder extends Binder {
        public RestTimerService getService() {
            return RestTimerService.this;
        }
    }

    public static long computeRemainingMillis(long endElapsedRealtime, long nowElapsedRealtime) {
        return Math.max(0L, endElapsedRealtime - nowElapsedRealtime);
    }

    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long remainingMillis;
    private long totalMillis;
    private long endElapsedRealtime;
    private boolean running;
    private boolean paused;
    private String exerciseName = "Temporizador";
    private final Set<Listener> listeners = new CopyOnWriteArraySet<>();
    private int foregroundNotificationId = 0;

    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            remainingMillis = computeRemainingMillis(endElapsedRealtime, SystemClock.elapsedRealtime());
            if (remainingMillis == 0L) {
                completeTimer();
                return;
            }
            notifyListener();
            long mod = remainingMillis % TICK_INTERVAL_MILLIS;
            long nextDelay = mod == 0L ? TICK_INTERVAL_MILLIS : mod;
            handler.postDelayed(this, Math.max(100L, nextDelay));
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        ActiveSessionNotificationHelper.ensureBaseChannels(this);
        ActiveSessionNotificationHelper.ensureFinishedRestChannel(
                this, getFinishedChannelId(), getFinishedSound(), isVibrationEnabled());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            syncWorkoutNotificationInternal();
            return START_NOT_STICKY;
        }

        String action = intent.getAction();
        if (ACTION_START.equals(action)) {
            startTimer(
                    intent.getLongExtra(EXTRA_DURATION_MILLIS, MIN_REST_MILLIS),
                    intent.getStringExtra(EXTRA_EXERCISE_NAME)
            );
        } else if (ACTION_ADJUST.equals(action)) {
            adjustTimer(intent.getLongExtra(EXTRA_ADJUSTMENT_MILLIS, 0L));
        } else if (ACTION_PAUSE.equals(action)) {
            pauseTimer();
        } else if (ACTION_RESUME.equals(action)) {
            resumeTimer();
        } else if (ACTION_SKIP.equals(action) || ACTION_STOP.equals(action)) {
            stopTimerOnly();
        } else if (ACTION_SYNC_WORKOUT.equals(action)) {
            syncWorkoutNotificationInternal();
        } else if (ACTION_WORKOUT_TOGGLE_PAUSE.equals(action)) {
            handleWorkoutTogglePauseFromNotification();
        } else if (ACTION_CLEAR_ALL.equals(action)) {
            clearAllAndStopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(timerTick);
        listeners.clear();
        super.onDestroy();
    }

    public void addListener(Listener listener) {
        if (listener == null) return;
        listeners.add(listener);
        listener.onRestTimerStateChanged(getState());
    }

    public void removeListener(Listener listener) {
        if (listener == null) return;
        listeners.remove(listener);
    }

    public void setListener(Listener listener) {
        if (listener == null) return;
        addListener(listener);
    }

    public void startTimerDirect(long durationMillis, String exercise) {
        startTimer(durationMillis, exercise);
    }

    public TimerState getState() {
        long currentRemaining = running
                ? computeRemainingMillis(endElapsedRealtime, SystemClock.elapsedRealtime())
                : remainingMillis;
        return new TimerState(currentRemaining, totalMillis, running, paused, exerciseName);
    }

    public void adjustTimer(long adjustmentMillis) {
        long currentRemaining = running
                ? computeRemainingMillis(endElapsedRealtime, SystemClock.elapsedRealtime())
                : remainingMillis;
        if (currentRemaining <= 0L) {
            if (running) {
                completeTimer();
            }
            return;
        }
        long updated = clamp(currentRemaining + adjustmentMillis);
        totalMillis = Math.max(totalMillis, updated);
        remainingMillis = updated;
        if (running) {
            endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis;
            handler.removeCallbacks(timerTick);
            handler.post(timerTick);
        }
        notifyListener();
        postRestNotification(false);
    }

    private void startTimer(long durationMillis, String exercise) {
        Context loc = LocaleHelper.localizedContext(this);
        remainingMillis = clamp(durationMillis);
        totalMillis = remainingMillis;
        exerciseName = exercise == null || exercise.trim().isEmpty()
                ? loc.getString(R.string.workout_rest_default_label)
                : exercise.trim();
        running = true;
        paused = false;
        endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis;

        postRestNotification(false);
        // Keep active workout notification synced alongside rest timer if draft exists
        if (ActiveWorkoutDraftStore.load(this) != null) {
            postWorkoutNotification(false);
        }

        handler.removeCallbacks(timerTick);
        notifyListener();
        handler.post(timerTick);
    }

    private void pauseTimer() {
        if (!running) {
            return;
        }
        remainingMillis = Math.max(0L, endElapsedRealtime - SystemClock.elapsedRealtime());
        if (remainingMillis == 0L) {
            completeTimer();
            return;
        }
        running = false;
        paused = remainingMillis > 0L;
        handler.removeCallbacks(timerTick);
        notifyListener();
        postRestNotification(false);
    }

    private void resumeTimer() {
        if (!paused || remainingMillis <= 0L) {
            return;
        }
        running = true;
        paused = false;
        endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis;
        postRestNotification(false);
        handler.removeCallbacks(timerTick);
        handler.post(timerTick);
        notifyListener();
    }

    private void stopTimerOnly() {
        handler.removeCallbacks(timerTick);
        running = false;
        paused = false;
        remainingMillis = 0L;
        notifyListener();

        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft = ActiveWorkoutDraftStore.load(this);
        if (draft != null) {
            // Promote workout notification to foreground before cancelling rest timer notification
            postWorkoutNotification(true);
            ActiveSessionNotificationHelper.cancelRestNotification(this);
        } else {
            stopForegroundAndSelf();
        }
    }

    private void completeTimer() {
        handler.removeCallbacks(timerTick);
        running = false;
        paused = false;
        remainingMillis = 0L;
        notifyListener();

        String finishedChannel = getFinishedChannelId();
        ActiveSessionNotificationHelper.ensureFinishedRestChannel(
                this, finishedChannel, getFinishedSound(), isVibrationEnabled());
        Notification finishedNotification = ActiveSessionNotificationHelper.buildRestTimerNotification(
                this, finishedChannel, exerciseName, 0L, false, true,
                getFinishedSound(), isVibrationEnabled());

        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft = ActiveWorkoutDraftStore.load(this);
        if (draft != null) {
            // Keep workout notification alive in foreground and post finished alarm independently
            postWorkoutNotification(true);
            ActiveSessionNotificationHelper.notifyIfAllowed(
                    this, ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, finishedNotification);
        } else {
            if (foregroundNotificationId != 0) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH);
                foregroundNotificationId = 0;
            }
            ActiveSessionNotificationHelper.notifyIfAllowed(
                    this, ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, finishedNotification);
            stopSelf();
        }
    }

    private void syncWorkoutNotificationInternal() {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft = ActiveWorkoutDraftStore.load(this);
        if (draft == null) {
            ActiveSessionNotificationHelper.cancelWorkoutNotification(this);
            if (!running && !paused) {
                stopForegroundAndSelf();
            }
            return;
        }
        postWorkoutNotification(foregroundNotificationId == 0
                || foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT);
    }

    private void handleWorkoutTogglePauseFromNotification() {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft rawDraft = ActiveWorkoutDraftStore.load(this);
        if (rawDraft == null) {
            ActiveSessionNotificationHelper.cancelWorkoutNotification(this);
            if (!running && !paused) {
                stopForegroundAndSelf();
            }
            return;
        }
        ActiveWorkoutDraftStore.ActiveWorkoutDraft updated =
                ActiveSessionNotificationHelper.toggleDraftPause(
                        rawDraft, SystemClock.elapsedRealtime(), System.currentTimeMillis());
        ActiveWorkoutDraftStore.saveImmediate(this, updated);
        postWorkoutNotification(foregroundNotificationId == 0
                || foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT);

        handler.post(() -> {
            for (WorkoutDraftListener listener : WORKOUT_DRAFT_LISTENERS) {
                listener.onWorkoutDraftUpdatedFromNotification(updated);
            }
        });
    }

    private void clearAllAndStopSelf() {
        handler.removeCallbacks(timerTick);
        running = false;
        paused = false;
        remainingMillis = 0L;
        notifyListener();
        stopForegroundAndSelf();
    }

    private void stopForegroundAndSelf() {
        if (foregroundNotificationId != 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            foregroundNotificationId = 0;
        }
        ActiveSessionNotificationHelper.cancelAll(this);
        stopSelf();
    }

    private void postWorkoutNotification(boolean promoteToForeground) {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft = ActiveWorkoutDraftStore.load(this);
        if (draft == null) {
            return;
        }
        Notification notif = ActiveSessionNotificationHelper.buildWorkoutNotification(
                this, draft, SystemClock.elapsedRealtime(), System.currentTimeMillis());
        if (promoteToForeground) {
            startAsForeground(ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT, notif);
        } else {
            ActiveSessionNotificationHelper.notifyIfAllowed(
                    this, ActiveSessionNotificationHelper.NOTIFICATION_ID_WORKOUT, notif);
        }
    }

    private void postRestNotification(boolean finished) {
        String channelId = finished
                ? getFinishedChannelId()
                : ActiveSessionNotificationHelper.CHANNEL_REST_LIVE;
        Notification notif = ActiveSessionNotificationHelper.buildRestTimerNotification(
                this, channelId, exerciseName, remainingMillis, paused, finished,
                getFinishedSound(), isVibrationEnabled());
        if (!finished && (foregroundNotificationId == 0
                || foregroundNotificationId == ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER)) {
            startAsForeground(ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, notif);
        } else {
            ActiveSessionNotificationHelper.notifyIfAllowed(
                    this, ActiveSessionNotificationHelper.NOTIFICATION_ID_REST_TIMER, notif);
        }
    }

    private void startAsForeground(int notificationId, @NonNull Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                        notificationId,
                        notification,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                );
            } else {
                startForeground(notificationId, notification);
            }
            foregroundNotificationId = notificationId;
        } catch (IllegalStateException | SecurityException ignored) {
            ActiveSessionNotificationHelper.notifyIfAllowed(this, notificationId, notification);
        }
    }

    private String getFinishedChannelId() {
        SharedPreferences preferences = getSharedPreferences("rest_timer_preferences", MODE_PRIVATE);
        Uri selectedTone = getFinishedSound();
        String tone = selectedTone == null ? "silent" : selectedTone.toString();
        boolean silent = preferences.getBoolean("silent", false);
        boolean vibrate = preferences.getBoolean("vibrate", false);
        String channelIdentity = tone + "|" + silent + "|" + vibrate;
        return CHANNEL_FINISHED_PREFIX + UUID.nameUUIDFromBytes(
                channelIdentity.getBytes(StandardCharsets.UTF_8));
    }

    private Uri getFinishedSound() {
        SharedPreferences preferences = getSharedPreferences("rest_timer_preferences", MODE_PRIVATE);
        if (preferences.getBoolean("silent", false)) {
            return null;
        }
        String savedTone = preferences.getString("tone_uri", null);
        if (savedTone != null && !savedTone.trim().isEmpty()) {
            return Uri.parse(savedTone);
        }
        Uri alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        return alarm != null ? alarm : RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
    }

    private boolean isVibrationEnabled() {
        return getSharedPreferences("rest_timer_preferences", MODE_PRIVATE)
                .getBoolean("vibrate", false);
    }

    private void notifyListener() {
        TimerState state = getState();
        for (Listener l : listeners) {
            l.onRestTimerStateChanged(state);
        }
    }

    private long clamp(long millis) {
        return Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, millis));
    }
}
