package com.gymcore.app.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.gymcore.app.R;
import com.gymcore.app.WorkoutActivity;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UnitConverter;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Builds and manages independent Live Update notifications for:
 * 1) Active workout session chronometer ({@link #NOTIFICATION_ID_WORKOUT})
 * 2) Rest countdown timer ({@link #NOTIFICATION_ID_REST_TIMER})
 *
 * Compatible from minSdk 24 through Android 16+ (API 36+) Live Updates, Samsung Now Bar,
 * OPPO/OnePlus Fluid Cloud, and Xiaomi HyperOS HyperIsland.
 *
 * Extension point for Xiaomi HyperIsland (miui.focus.param):
 * If com.gymcore.app is registered in Xiaomi's HyperOS Focus Notification developer portal
 * in the future, attach the signed JSON payload into {@code extras.putString("miui.focus.param", json)}
 * inside {@link #applyLiveUpdatePromotion(NotificationCompat.Builder, String)}.
 */
public final class ActiveSessionNotificationHelper {

    public static final int NOTIFICATION_ID_WORKOUT = 4100;
    public static final int NOTIFICATION_ID_REST_TIMER = 4101;
    public static final int NOTIFICATION_ID_STOPWATCH = 4102;

    public static final String CHANNEL_WORKOUT_LIVE = "active_workout_live_updates";
    public static final String CHANNEL_REST_LIVE = "rest_timer_countdown";

    private static final int COLOR_ACCENT_WORKOUT = 0xFF00B4FF;
    private static final int COLOR_ACCENT_REST = 0xFFFF7A00;
    private static final int COLOR_ACCENT_STOPWATCH = 0xFF00E5A0;

    private static final String EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing";

    private ActiveSessionNotificationHelper() {
    }

    public static boolean canPostNotifications(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static void ensureBaseChannels(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        Context loc = LocaleHelper.localizedContext(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }

        NotificationChannel workoutChannel = new NotificationChannel(
                CHANNEL_WORKOUT_LIVE,
                loc.getString(R.string.notif_channel_workout_name),
                NotificationManager.IMPORTANCE_LOW
        );
        workoutChannel.setDescription(loc.getString(R.string.notif_channel_workout_desc));
        workoutChannel.enableVibration(false);
        workoutChannel.setSound(null, null);
        workoutChannel.setShowBadge(false);
        workoutChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(workoutChannel);

        NotificationChannel restChannel = new NotificationChannel(
                CHANNEL_REST_LIVE,
                loc.getString(R.string.notif_rest_title_running),
                NotificationManager.IMPORTANCE_LOW
        );
        restChannel.setDescription(loc.getString(R.string.notif_channel_timer_desc));
        restChannel.enableVibration(false);
        restChannel.setSound(null, null);
        restChannel.setShowBadge(false);
        restChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(restChannel);
    }

    public static void ensureFinishedRestChannel(@NonNull Context context,
                                                 @NonNull String channelId,
                                                 @Nullable Uri sound,
                                                 boolean vibrate) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        Context loc = LocaleHelper.localizedContext(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel finishedChannel = new NotificationChannel(
                channelId,
                loc.getString(R.string.notif_rest_title_finished),
                NotificationManager.IMPORTANCE_HIGH
        );
        finishedChannel.setDescription(loc.getString(R.string.notif_channel_finished_desc));
        finishedChannel.enableVibration(vibrate);
        if (vibrate) {
            finishedChannel.setVibrationPattern(new long[]{0L, 500L, 250L, 500L});
        }
        finishedChannel.setSound(sound, sound == null ? null : new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
        finishedChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(finishedChannel);
    }

    @NonNull
    public static Notification buildWorkoutNotification(
            @NonNull Context context,
            @NonNull ActiveWorkoutDraftStore.ActiveWorkoutDraft draft,
            long nowElapsedRealtimeMs,
            long nowWallClockMs
    ) {
        Context loc = LocaleHelper.localizedContext(context);
        long elapsedSeconds = ActiveWorkoutDraftStore.computeElapsedSeconds(
                draft, nowElapsedRealtimeMs, nowWallClockMs);
        long elapsedMs = elapsedSeconds * 1000L;

        String title = draft.sessionName.trim().isEmpty()
                ? loc.getString(R.string.workout_default_session)
                : draft.sessionName.trim();

        Intent openIntent = new Intent(context, WorkoutActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, draft.sessionId);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 100, openIntent, pendingIntentFlags());

        Intent togglePauseIntent = new Intent(context, RestTimerService.class)
                .setAction(RestTimerService.ACTION_WORKOUT_TOGGLE_PAUSE);
        PendingIntent togglePausePending = PendingIntent.getService(
                context, 101, togglePauseIntent, pendingIntentFlags());

        String contentText = draft.paused
                ? UnitConverter.formatDuration(elapsedSeconds) + " · "
                        + loc.getString(R.string.minibar_paused_label)
                : loc.getString(R.string.notif_workout_in_progress);

        String shortChipText = draft.paused
                ? loc.getString(R.string.minibar_paused_label)
                : UnitConverter.formatDuration(elapsedSeconds);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_WORKOUT_LIVE)
                .setSmallIcon(R.drawable.ic_gym_core_logo)
                .setColor(COLOR_ACCENT_WORKOUT)
                .setSubText(loc.getString(R.string.app_name))
                .setContentTitle(title)
                .setContentText(contentText)
                .setContentIntent(contentIntent)
                .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_LOW);

        if (!draft.paused) {
            builder.setUsesChronometer(true);
            builder.setChronometerCountDown(false);
            builder.setWhen(Math.max(0L, nowWallClockMs - elapsedMs));
        } else {
            builder.setUsesChronometer(false);
            builder.setWhen(nowWallClockMs);
        }

        String pauseResumeLabel = loc.getString(
                draft.paused ? R.string.minibar_resume : R.string.minibar_pause);
        builder.addAction(
                draft.paused ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause,
                pauseResumeLabel,
                togglePausePending
        );
        builder.addAction(
                android.R.drawable.ic_menu_view,
                loc.getString(R.string.notif_workout_action_open),
                contentIntent
        );

        applyLiveUpdatePromotion(builder, shortChipText);
        return builder.build();
    }

    @NonNull
    public static Notification buildRestTimerNotification(
            @NonNull Context context,
            @NonNull String channelId,
            @NonNull String exerciseName,
            long remainingMillis,
            boolean paused,
            boolean finished,
            @Nullable Uri legacySound,
            boolean legacyVibrate
    ) {
        Context loc = LocaleHelper.localizedContext(context);
        Intent openIntent = new Intent(context, WorkoutActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ActiveWorkoutDraftStore.ActiveWorkoutDraft activeDraft = ActiveWorkoutDraftStore.load(context);
        if (activeDraft != null) {
            openIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId);
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 200, openIntent, pendingIntentFlags());

        String cleanExercise = exerciseName.trim().isEmpty()
                ? loc.getString(R.string.timer_label)
                : exerciseName.trim();
        String mmSs = formatRestMmSs(remainingMillis);

        String title = loc.getString(finished
                ? R.string.notif_rest_title_finished
                : R.string.timer_label);
        String contentText;
        if (finished) {
            contentText = cleanExercise + " · 00:00";
        } else if (paused) {
            contentText = cleanExercise + " · " + mmSs + " · "
                    + loc.getString(R.string.minibar_paused_label);
        } else {
            contentText = cleanExercise;
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer)
                .setColor(COLOR_ACCENT_REST)
                .setSubText(loc.getString(R.string.app_name))
                .setContentTitle(title)
                .setContentText(contentText)
                .setContentIntent(contentIntent)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(!finished)
                .setOngoing(!finished)
                .setAutoCancel(finished)
                .setShowWhen(true)
                .setPriority(finished ? NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_LOW);

        long nowWall = System.currentTimeMillis();
        if (!finished && !paused) {
            builder.setUsesChronometer(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setChronometerCountDown(true);
            }
            builder.setWhen(nowWall + Math.max(0L, remainingMillis));
        } else {
            builder.setUsesChronometer(false);
            builder.setWhen(nowWall);
        }

        if (!finished) {
            PendingIntent pauseOrResume = serviceAction(
                    context,
                    paused ? RestTimerService.ACTION_RESUME : RestTimerService.ACTION_PAUSE,
                    0L,
                    201
            );
            builder.addAction(
                    paused ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause,
                    loc.getString(paused ? R.string.minibar_resume : R.string.minibar_pause),
                    pauseOrResume
            );
            builder.addAction(
                    android.R.drawable.ic_input_add,
                    loc.getString(R.string.notif_rest_action_plus_15),
                    serviceAction(context, RestTimerService.ACTION_ADJUST, 15_000L, 202)
            );
            builder.addAction(
                    android.R.drawable.ic_media_next,
                    loc.getString(R.string.notif_rest_action_skip),
                    serviceAction(context, RestTimerService.ACTION_SKIP, 0L, 203)
            );
            applyLiveUpdatePromotion(builder, paused ? loc.getString(R.string.minibar_paused_label) : mmSs);
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            if (legacySound != null) {
                builder.setSound(legacySound, AudioManager.STREAM_ALARM);
            }
            if (legacyVibrate) {
                builder.setVibrate(new long[]{0L, 500L, 250L, 500L});
            }
        }

        return builder.build();
    }

    public static void cancelWorkoutNotification(@NonNull Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID_WORKOUT);
        }
    }

    public static void cancelRestNotification(@NonNull Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID_REST_TIMER);
        }
    }

    public static void cancelStopwatchNotification(@NonNull Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID_STOPWATCH);
        }
    }

    public static void cancelAll(@NonNull Context context) {
        cancelWorkoutNotification(context);
        cancelRestNotification(context);
        cancelStopwatchNotification(context);
    }

    @NonNull
    public static Notification buildStopwatchNotification(
            @NonNull Context context,
            long elapsedMillis,
            boolean running,
            boolean paused,
            int lapCount
    ) {
        Context loc = LocaleHelper.localizedContext(context);
        Intent openIntent = new Intent(context, WorkoutActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ActiveWorkoutDraftStore.ActiveWorkoutDraft activeDraft = ActiveWorkoutDraftStore.load(context);
        if (activeDraft != null) {
            openIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId);
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 300, openIntent, pendingIntentFlags());

        long safeElapsed = Math.max(0L, elapsedMillis);
        String title = loc.getString(R.string.timer_tab_stopwatch);
        String lapSuffix = lapCount > 0 ? " · " + loc.getString(R.string.stopwatch_lap_label, lapCount) : "";
        String contentText = paused
                ? formatStopwatchMmSs(safeElapsed) + " · " + loc.getString(R.string.minibar_paused_label) + lapSuffix
                : loc.getString(R.string.workout_status_active) + lapSuffix;
        String shortChipText = paused
                ? loc.getString(R.string.minibar_paused_label)
                : formatStopwatchMmSs(safeElapsed);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_WORKOUT_LIVE)
                .setSmallIcon(R.drawable.ic_timer)
                .setColor(COLOR_ACCENT_STOPWATCH)
                .setSubText(loc.getString(R.string.app_name))
                .setContentTitle(title)
                .setContentText(contentText)
                .setContentIntent(contentIntent)
                .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_LOW);

        long nowWall = System.currentTimeMillis();
        if (running) {
            builder.setUsesChronometer(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setChronometerCountDown(false);
            }
            builder.setWhen(computeAscendingChronometerBaseWallMs(nowWall, safeElapsed));
        } else {
            builder.setUsesChronometer(false);
            builder.setWhen(nowWall);
        }

        PendingIntent pauseOrResume = serviceAction(
                context,
                running ? RestTimerService.ACTION_SW_PAUSE : RestTimerService.ACTION_SW_RESUME,
                0L,
                301
        );
        builder.addAction(
                running ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                loc.getString(running ? R.string.minibar_pause : R.string.minibar_resume),
                pauseOrResume
        );
        builder.addAction(
                android.R.drawable.ic_input_add,
                loc.getString(R.string.stopwatch_lap),
                serviceAction(context, RestTimerService.ACTION_SW_LAP, 0L, 302)
        );
        builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                loc.getString(R.string.stopwatch_reset),
                serviceAction(context, RestTimerService.ACTION_SW_RESET, 0L, 303)
        );

        applyLiveUpdatePromotion(builder, shortChipText);
        return builder.build();
    }

    @NonNull
    public static String formatStopwatchMmSs(long millis) {
        long totalSeconds = Math.max(0L, millis / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    /**
     * Marks ongoing workout/timer notifications for Android 16+ (API 36+) Live Updates promotion
     * safely without crashing on older Android versions (minSdk 24–35).
     */
    private static void applyLiveUpdatePromotion(@NonNull NotificationCompat.Builder builder,
                                                 @NonNull String shortCriticalText) {
        Bundle extras = new Bundle();
        extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true);
        builder.addExtras(extras);

        if (Build.VERSION.SDK_INT >= 36) {
            invokeOptionalBuilderMethod(builder, "setRequestPromotedOngoing", boolean.class, true);
            invokeOptionalBuilderMethod(builder, "setShortCriticalText", CharSequence.class, shortCriticalText);
        }
    }

    private static void invokeOptionalBuilderMethod(@NonNull NotificationCompat.Builder builder,
                                                    @NonNull String methodName,
                                                    @NonNull Class<?> paramType,
                                                    @NonNull Object arg) {
        try {
            Method method = builder.getClass().getMethod(methodName, paramType);
            method.invoke(builder, arg);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Gracefully ignored on AndroidX Core versions prior to Live Updates API
        }
    }

    private static PendingIntent serviceAction(@NonNull Context context,
                                               @NonNull String action,
                                               long adjustmentMillis,
                                               int requestCode) {
        Intent intent = new Intent(context, RestTimerService.class).setAction(action);
        if (RestTimerService.ACTION_ADJUST.equals(action)) {
            intent.putExtra(RestTimerService.EXTRA_ADJUSTMENT_MILLIS, adjustmentMillis);
        }
        return PendingIntent.getService(context, requestCode, intent, pendingIntentFlags());
    }

    private static int pendingIntentFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    @NonNull
    public static String formatRestMmSs(long millis) {
        long totalSeconds = Math.max(0L, (millis + 999L) / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    /** Computes the chronometer base wall-clock timestamp for an ascending workout timer. */
    public static long computeAscendingChronometerBaseWallMs(long nowWallClockMs, long elapsedMillis) {
        return Math.max(0L, nowWallClockMs - Math.max(0L, elapsedMillis));
    }

    /** Computes the chronometer target wall-clock timestamp for a descending rest timer. */
    public static long computeCountdownChronometerTargetWallMs(long nowWallClockMs, long remainingMillis) {
        return nowWallClockMs + Math.max(0L, remainingMillis);
    }

    /** Safely toggles pause/resume on a persisted ActiveWorkoutDraft and returns the updated draft. */
    @NonNull
    public static ActiveWorkoutDraftStore.ActiveWorkoutDraft toggleDraftPause(
            @NonNull ActiveWorkoutDraftStore.ActiveWorkoutDraft rawDraft,
            long nowElapsedRealtimeMs,
            long nowWallClockMs
    ) {
        ActiveWorkoutDraftStore.ActiveWorkoutDraft draft =
                ActiveWorkoutDraftStore.reanchorIfRebooted(rawDraft, nowElapsedRealtimeMs, nowWallClockMs);
        if (draft.paused) {
            long extraPaused = draft.pausedAtElapsedRealtimeMs >= 0L
                    ? Math.max(0L, nowElapsedRealtimeMs - draft.pausedAtElapsedRealtimeMs)
                    : 0L;
            return new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                    draft.sessionId,
                    draft.routineId,
                    draft.sessionName,
                    draft.category,
                    draft.sessionStartTimestamp,
                    draft.timerStartWallClockMs,
                    draft.timerStartElapsedRealtimeMs,
                    nowElapsedRealtimeMs,
                    draft.accumulatedPausedMs + extraPaused,
                    false,
                    -1L,
                    -1L,
                    draft.modifiedRoutine,
                    draft.weightUnit,
                    draft.exercises
            );
        } else {
            return new ActiveWorkoutDraftStore.ActiveWorkoutDraft(
                    draft.sessionId,
                    draft.routineId,
                    draft.sessionName,
                    draft.category,
                    draft.sessionStartTimestamp,
                    draft.timerStartWallClockMs,
                    draft.timerStartElapsedRealtimeMs,
                    nowElapsedRealtimeMs,
                    draft.accumulatedPausedMs,
                    true,
                    nowElapsedRealtimeMs,
                    nowWallClockMs,
                    draft.modifiedRoutine,
                    draft.weightUnit,
                    draft.exercises
            );
        }
    }

    public static void notifyIfAllowed(@NonNull Context context, int notificationId,
                                       @NonNull Notification notification) {
        if (!canPostNotifications(context)) {
            return;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            try {
                manager.notify(notificationId, notification);
            } catch (SecurityException ignored) {
                // Permission revoked concurrently
            }
        }
    }
}
