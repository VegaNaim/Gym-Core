package com.gymcore.app.service;


import android.media.AudioManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import com.gymcore.app.R;
import com.gymcore.app.WorkoutActivity;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.utils.LocaleHelper;

import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class RestTimerService extends Service {

    public static final String ACTION_START = "com.gymcore.app.action.REST_TIMER_START";
    public static final String ACTION_ADJUST = "com.gymcore.app.action.REST_TIMER_ADJUST";
    public static final String ACTION_PAUSE = "com.gymcore.app.action.REST_TIMER_PAUSE";
    public static final String ACTION_RESUME = "com.gymcore.app.action.REST_TIMER_RESUME";
    public static final String ACTION_SKIP = "com.gymcore.app.action.REST_TIMER_SKIP";
    public static final String ACTION_STOP = "com.gymcore.app.action.REST_TIMER_STOP";
    public static final String EXTRA_DURATION_MILLIS = "duration_millis";
    public static final String EXTRA_ADJUSTMENT_MILLIS = "adjustment_millis";
    public static final String EXTRA_EXERCISE_NAME = "exercise_name";

    private static final String CHANNEL_TIMER = "rest_timer_countdown";
    private static final String CHANNEL_FINISHED_PREFIX = "rest_timer_finished_";
    private static final int NOTIFICATION_ID = 4101;
    private static final long MIN_REST_MILLIS = 5_000L;
    private static final long MAX_REST_MILLIS = 600_000L;
    private static final long TICK_INTERVAL_MILLIS = 1_000L;

    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long remainingMillis;
    private long totalMillis;
    private long endElapsedRealtime;
    private boolean running;
    private boolean paused;
    private String exerciseName = "Descanso";
    private Listener listener;
    private boolean hasStartedForeground;

    public interface Listener {
        void onRestTimerStateChanged(TimerState state);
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
            updateOngoingNotification();
            long mod = remainingMillis % TICK_INTERVAL_MILLIS;
            long nextDelay = mod == 0L ? TICK_INTERVAL_MILLIS : mod;
            handler.postDelayed(this, Math.max(100L, nextDelay));
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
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
            stopTimer();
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
        listener = null;
        super.onDestroy();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
        notifyListener();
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
        } else {
            notifyListener();
            updateOngoingNotification();
        }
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
        startAsForeground();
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
        updateOngoingNotification();
    }

    private void resumeTimer() {
        if (!paused || remainingMillis <= 0L) {
            return;
        }
        running = true;
        paused = false;
        endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis;
        startAsForeground();
        handler.removeCallbacks(timerTick);
        handler.post(timerTick);
        notifyListener();
    }

    private void stopTimer() {
        handler.removeCallbacks(timerTick);
        running = false;
        paused = false;
        remainingMillis = 0L;
        notifyListener();
        if (hasStartedForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            hasStartedForeground = false;
        }
        getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        stopSelf();
    }

    private void completeTimer() {
        handler.removeCallbacks(timerTick);
        running = false;
        paused = false;
        remainingMillis = 0L;
        notifyListener();
        if (hasStartedForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            hasStartedForeground = false;
        }
        NotificationManager notificationManager = getSystemService(NotificationManager.class);
        String finishedChannel = getFinishedChannelId();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            createFinishedChannel(notificationManager, finishedChannel);
        }
        notificationManager.notify(NOTIFICATION_ID, buildNotification(finishedChannel, true));
        stopSelf();
    }

    private void startAsForeground() {
        Notification notification = buildNotification(CHANNEL_TIMER, false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                    NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            );
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        hasStartedForeground = true;
    }

    private void updateOngoingNotification() {
        if (!hasStartedForeground) {
            return;
        }
        getSystemService(NotificationManager.class).notify(
                NOTIFICATION_ID,
                buildNotification(CHANNEL_TIMER, false)
        );
    }

    private Notification buildNotification(String channelId, boolean finished) {
        Context loc = LocaleHelper.localizedContext(this);
        Intent activityIntent = new Intent(this, WorkoutActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ActiveWorkoutDraftStore.ActiveWorkoutDraft activeDraft = ActiveWorkoutDraftStore.load(this);
        if (activeDraft != null) {
            activityIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId);
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                this, 0, activityIntent, pendingIntentFlags());

        String content = finished
                ? exerciseName + " - 00:00"
                : exerciseName + " - " + formatTime(remainingMillis)
                + (paused ? loc.getString(R.string.notif_rest_paused_suffix) : "");

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(loc.getString(finished
                        ? R.string.notif_rest_title_finished : R.string.notif_rest_title_running))
                .setContentText(content)
                .setContentIntent(contentIntent)
                .setCategory(finished
                        ? NotificationCompat.CATEGORY_ALARM : NotificationCompat.CATEGORY_STOPWATCH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(!finished)
                .setOngoing(!finished)
                .setAutoCancel(finished);

        if (!finished) {
            builder.addAction(android.R.drawable.ic_media_rew, "-15s",
                    serviceAction(ACTION_ADJUST, -15_000L, 1));
            builder.addAction(android.R.drawable.ic_input_add, "+15s",
                    serviceAction(ACTION_ADJUST, 15_000L, 2));
            builder.addAction(android.R.drawable.ic_media_next,
                    loc.getString(R.string.notif_rest_action_skip),
                    serviceAction(ACTION_SKIP, 0L, 3));
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Uri sound = getFinishedSound();
            if (sound != null) {
                builder.setSound(sound, AudioManager.STREAM_ALARM);
            }
            if (isVibrationEnabled()) {
                builder.setVibrate(new long[]{0L, 500L, 250L, 500L});
            }
        }
        return builder.build();
    }

    private PendingIntent serviceAction(String action, long adjustmentMillis, int requestCode) {
        Intent intent = new Intent(this, RestTimerService.class).setAction(action);
        if (ACTION_ADJUST.equals(action)) {
            intent.putExtra(EXTRA_ADJUSTMENT_MILLIS, adjustmentMillis);
        }
        return PendingIntent.getService(this, requestCode, intent, pendingIntentFlags());
    }

    private int pendingIntentFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }

        Context loc = LocaleHelper.localizedContext(this);
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannel timerChannel = new NotificationChannel(
                CHANNEL_TIMER, loc.getString(R.string.notif_rest_title_running),
                NotificationManager.IMPORTANCE_LOW);
        timerChannel.setDescription(loc.getString(R.string.notif_channel_timer_desc));
        timerChannel.enableVibration(false);
        timerChannel.setSound(null, null);
        manager.createNotificationChannel(timerChannel);

        createFinishedChannel(manager, getFinishedChannelId());
    }

    private void createFinishedChannel(NotificationManager manager, String channelId) {
        Context loc = LocaleHelper.localizedContext(this);
        NotificationChannel finishedChannel = new NotificationChannel(
                channelId, loc.getString(R.string.notif_rest_title_finished),
                NotificationManager.IMPORTANCE_HIGH);
        finishedChannel.setDescription(loc.getString(R.string.notif_channel_finished_desc));
        boolean vibrate = isVibrationEnabled();
        finishedChannel.enableVibration(vibrate);
        if (vibrate) {
            finishedChannel.setVibrationPattern(new long[]{0L, 500L, 250L, 500L});
        }
        Uri sound = getFinishedSound();
        finishedChannel.setSound(sound, sound == null ? null : new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
        manager.createNotificationChannel(finishedChannel);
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
        if (listener != null) {
            listener.onRestTimerStateChanged(getState());
        }
    }

    private long clamp(long millis) {
        return Math.min(MAX_REST_MILLIS, Math.max(MIN_REST_MILLIS, millis));
    }

    private String formatTime(long millis) {
        long totalSeconds = Math.max(0L, (millis + 999L) / 1000L);
        return String.format(Locale.US, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }
}
