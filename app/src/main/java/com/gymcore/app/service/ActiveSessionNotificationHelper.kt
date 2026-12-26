package com.gymcore.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gymcore.app.R
import com.gymcore.app.WorkoutActivity
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.max

/**
 * Builds and manages independent Live Update notifications for:
 * 1) Active workout session chronometer ([NOTIFICATION_ID_WORKOUT])
 * 2) Rest countdown timer ([NOTIFICATION_ID_REST_TIMER])
 * 3) Stopwatch ([NOTIFICATION_ID_STOPWATCH])
 *
 * Compatible from minSdk 24 through Android 16+ (API 36+) Live Updates, Samsung Now Bar,
 * OPPO/OnePlus Fluid Cloud, and Xiaomi HyperOS HyperIsland.
 */
object ActiveSessionNotificationHelper {

    const val NOTIFICATION_ID_WORKOUT = 4100
    const val NOTIFICATION_ID_REST_TIMER = 4101
    const val NOTIFICATION_ID_STOPWATCH = 4102

    const val CHANNEL_WORKOUT_LIVE = "active_workout_live_updates"
    const val CHANNEL_REST_LIVE = "rest_timer_countdown"

    private const val COLOR_ACCENT_WORKOUT = 0xFF00B4FF.toInt()
    private const val COLOR_ACCENT_REST = 0xFFFF7A00.toInt()
    private const val COLOR_ACCENT_STOPWATCH = 0xFF00E5A0.toInt()

    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

    @JvmStatic
    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @JvmStatic
    fun ensureBaseChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val loc = LocaleHelper.localizedContext(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val workoutChannel = NotificationChannel(
            CHANNEL_WORKOUT_LIVE,
            loc.getString(R.string.notif_channel_workout_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = loc.getString(R.string.notif_channel_workout_desc)
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(workoutChannel)

        val restChannel = NotificationChannel(
            CHANNEL_REST_LIVE,
            loc.getString(R.string.notif_rest_title_running),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = loc.getString(R.string.notif_channel_timer_desc)
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(restChannel)
    }

    @JvmStatic
    fun ensureFinishedRestChannel(
        context: Context,
        channelId: String,
        sound: Uri?,
        vibrate: Boolean
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val loc = LocaleHelper.localizedContext(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val finishedChannel = NotificationChannel(
            channelId,
            loc.getString(R.string.notif_rest_title_finished),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = loc.getString(R.string.notif_channel_finished_desc)
            enableVibration(vibrate)
            if (vibrate) {
                vibrationPattern = longArrayOf(0L, 500L, 250L, 500L)
            }
            setSound(
                sound,
                if (sound == null) null else AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(finishedChannel)
    }

    @JvmStatic
    fun buildWorkoutNotification(
        context: Context,
        draft: ActiveWorkoutDraftStore.ActiveWorkoutDraft,
        nowElapsedRealtimeMs: Long,
        nowWallClockMs: Long
    ): Notification {
        val loc = LocaleHelper.localizedContext(context)
        val elapsedSeconds = ActiveWorkoutDraftStore.computeElapsedSeconds(
            draft, nowElapsedRealtimeMs, nowWallClockMs
        )
        val elapsedMs = elapsedSeconds * 1000L

        val title = draft.sessionName.trim().ifEmpty {
            loc.getString(R.string.workout_default_session)
        }

        val openIntent = Intent(context, WorkoutActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(WorkoutActivity.EXTRA_SESSION_ID, draft.sessionId)
        val contentIntent = PendingIntent.getActivity(
            context, 100, openIntent, pendingIntentFlags()
        )

        val togglePauseIntent = Intent(context, RestTimerService::class.java)
            .setAction(RestTimerService.ACTION_WORKOUT_TOGGLE_PAUSE)
        val togglePausePending = PendingIntent.getService(
            context, 101, togglePauseIntent, pendingIntentFlags()
        )

        val contentText = if (draft.paused) {
            "${UnitConverter.formatDuration(elapsedSeconds)} · ${loc.getString(R.string.minibar_paused_label)}"
        } else {
            loc.getString(R.string.notif_workout_in_progress)
        }

        val shortChipText = if (draft.paused) {
            loc.getString(R.string.minibar_paused_label)
        } else {
            UnitConverter.formatDuration(elapsedSeconds)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_WORKOUT_LIVE)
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
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (!draft.paused) {
            builder.setUsesChronometer(true)
            builder.setChronometerCountDown(false)
            builder.setWhen(max(0L, nowWallClockMs - elapsedMs))
        } else {
            builder.setUsesChronometer(false)
            builder.setWhen(nowWallClockMs)
        }

        val pauseResumeLabel = loc.getString(
            if (draft.paused) R.string.minibar_resume else R.string.minibar_pause
        )
        builder.addAction(
            if (draft.paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
            pauseResumeLabel,
            togglePausePending
        )
        builder.addAction(
            android.R.drawable.ic_menu_view,
            loc.getString(R.string.notif_workout_action_open),
            contentIntent
        )

        applyLiveUpdatePromotion(builder, shortChipText)
        return builder.build()
    }

    @JvmStatic
    fun buildRestTimerNotification(
        context: Context,
        channelId: String,
        exerciseName: String,
        remainingMillis: Long,
        paused: Boolean,
        finished: Boolean,
        legacySound: Uri?,
        legacyVibrate: Boolean
    ): Notification {
        val loc = LocaleHelper.localizedContext(context)
        val openIntent = Intent(context, WorkoutActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        ActiveWorkoutDraftStore.load(context)?.let { activeDraft ->
            openIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId)
        }
        val contentIntent = PendingIntent.getActivity(
            context, 200, openIntent, pendingIntentFlags()
        )

        val cleanExercise = exerciseName.trim().ifEmpty { loc.getString(R.string.timer_label) }
        val mmSs = formatRestMmSs(remainingMillis)

        val title = loc.getString(
            if (finished) R.string.notif_rest_title_finished else R.string.timer_label
        )
        val contentText = when {
            finished -> "$cleanExercise · 00:00"
            paused -> "$cleanExercise · $mmSs · ${loc.getString(R.string.minibar_paused_label)}"
            else -> cleanExercise
        }

        val builder = NotificationCompat.Builder(context, channelId)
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
            .setPriority(if (finished) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)

        val nowWall = System.currentTimeMillis()
        if (!finished && !paused) {
            builder.setUsesChronometer(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setChronometerCountDown(true)
            }
            builder.setWhen(nowWall + max(0L, remainingMillis))
        } else {
            builder.setUsesChronometer(false)
            builder.setWhen(nowWall)
        }

        if (!finished) {
            val pauseOrResume = serviceAction(
                context,
                if (paused) RestTimerService.ACTION_RESUME else RestTimerService.ACTION_PAUSE,
                0L,
                201
            )
            builder.addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                loc.getString(if (paused) R.string.minibar_resume else R.string.minibar_pause),
                pauseOrResume
            )
            builder.addAction(
                android.R.drawable.ic_input_add,
                loc.getString(R.string.notif_rest_action_plus_15),
                serviceAction(context, RestTimerService.ACTION_ADJUST, 15_000L, 202)
            )
            builder.addAction(
                android.R.drawable.ic_media_next,
                loc.getString(R.string.notif_rest_action_skip),
                serviceAction(context, RestTimerService.ACTION_SKIP, 0L, 203)
            )
            applyLiveUpdatePromotion(
                builder,
                if (paused) loc.getString(R.string.minibar_paused_label) else mmSs
            )
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            if (legacySound != null) {
                builder.setSound(legacySound, AudioManager.STREAM_ALARM)
            }
            if (legacyVibrate) {
                builder.setVibrate(longArrayOf(0L, 500L, 250L, 500L))
            }
        }

        return builder.build()
    }

    @JvmStatic
    fun cancelWorkoutNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID_WORKOUT)
    }

    @JvmStatic
    fun cancelRestNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID_REST_TIMER)
    }

    @JvmStatic
    fun cancelStopwatchNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID_STOPWATCH)
    }

    @JvmStatic
    fun cancelAll(context: Context) {
        cancelWorkoutNotification(context)
        cancelRestNotification(context)
        cancelStopwatchNotification(context)
    }

    @JvmStatic
    fun buildStopwatchNotification(
        context: Context,
        elapsedMillis: Long,
        running: Boolean,
        paused: Boolean,
        lapCount: Int
    ): Notification {
        val loc = LocaleHelper.localizedContext(context)
        val openIntent = Intent(context, WorkoutActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        ActiveWorkoutDraftStore.load(context)?.let { activeDraft ->
            openIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId)
        }
        val contentIntent = PendingIntent.getActivity(
            context, 300, openIntent, pendingIntentFlags()
        )

        val safeElapsed = max(0L, elapsedMillis)
        val title = loc.getString(R.string.timer_tab_stopwatch)
        val lapSuffix = if (lapCount > 0) " · ${loc.getString(R.string.stopwatch_lap_label, lapCount)}" else ""
        val contentText = if (paused) {
            "${formatStopwatchMmSs(safeElapsed)} · ${loc.getString(R.string.minibar_paused_label)}$lapSuffix"
        } else {
            "${loc.getString(R.string.workout_status_active)}$lapSuffix"
        }
        val shortChipText = if (paused) {
            loc.getString(R.string.minibar_paused_label)
        } else {
            formatStopwatchMmSs(safeElapsed)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_WORKOUT_LIVE)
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
            .setPriority(NotificationCompat.PRIORITY_LOW)

        val nowWall = System.currentTimeMillis()
        if (running) {
            builder.setUsesChronometer(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setChronometerCountDown(false)
            }
            builder.setWhen(computeAscendingChronometerBaseWallMs(nowWall, safeElapsed))
        } else {
            builder.setUsesChronometer(false)
            builder.setWhen(nowWall)
        }

        val pauseOrResume = serviceAction(
            context,
            if (running) RestTimerService.ACTION_SW_PAUSE else RestTimerService.ACTION_SW_RESUME,
            0L,
            301
        )
        builder.addAction(
            if (running) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            loc.getString(if (running) R.string.minibar_pause else R.string.minibar_resume),
            pauseOrResume
        )
        builder.addAction(
            android.R.drawable.ic_input_add,
            loc.getString(R.string.stopwatch_lap),
            serviceAction(context, RestTimerService.ACTION_SW_LAP, 0L, 302)
        )
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            loc.getString(R.string.stopwatch_reset),
            serviceAction(context, RestTimerService.ACTION_SW_RESET, 0L, 303)
        )

        applyLiveUpdatePromotion(builder, shortChipText)
        return builder.build()
    }

    @JvmStatic
    fun formatStopwatchMmSs(millis: Long): String {
        val totalSeconds = max(0L, millis / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    private fun applyLiveUpdatePromotion(
        builder: NotificationCompat.Builder,
        shortCriticalText: String
    ) {
        val extras = Bundle().apply {
            putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
        }
        builder.addExtras(extras)

        if (Build.VERSION.SDK_INT >= 36) {
            invokeOptionalBuilderMethod(builder, "setRequestPromotedOngoing", Boolean::class.javaPrimitiveType!!, true)
            invokeOptionalBuilderMethod(builder, "setShortCriticalText", CharSequence::class.java, shortCriticalText)
        }
    }

    private fun invokeOptionalBuilderMethod(
        builder: NotificationCompat.Builder,
        methodName: String,
        paramType: Class<*>,
        arg: Any
    ) {
        try {
            val method = builder.javaClass.getMethod(methodName, paramType)
            method.invoke(builder, arg)
        } catch (_: ReflectiveOperationException) {
            // Gracefully ignored on AndroidX Core versions prior to Live Updates API
        } catch (_: LinkageError) {
            // Gracefully ignored on AndroidX Core versions prior to Live Updates API
        }
    }

    private fun serviceAction(
        context: Context,
        action: String,
        adjustmentMillis: Long,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, RestTimerService::class.java).setAction(action)
        if (RestTimerService.ACTION_ADJUST == action) {
            intent.putExtra(RestTimerService.EXTRA_ADJUSTMENT_MILLIS, adjustmentMillis)
        }
        return PendingIntent.getService(context, requestCode, intent, pendingIntentFlags())
    }

    private fun pendingIntentFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)

    @JvmStatic
    fun formatRestMmSs(millis: Long): String {
        val totalSeconds = max(0L, (millis + 999L) / 1000L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    @JvmStatic
    fun computeAscendingChronometerBaseWallMs(nowWallClockMs: Long, elapsedMillis: Long): Long =
        max(0L, nowWallClockMs - max(0L, elapsedMillis))

    @JvmStatic
    fun computeCountdownChronometerTargetWallMs(nowWallClockMs: Long, remainingMillis: Long): Long =
        nowWallClockMs + max(0L, remainingMillis)

    @JvmStatic
    fun toggleDraftPause(
        rawDraft: ActiveWorkoutDraftStore.ActiveWorkoutDraft,
        nowElapsedRealtimeMs: Long,
        nowWallClockMs: Long
    ): ActiveWorkoutDraftStore.ActiveWorkoutDraft {
        val draft = ActiveWorkoutDraftStore.reanchorIfRebooted(rawDraft, nowElapsedRealtimeMs, nowWallClockMs)
        return if (draft.paused) {
            val extraPaused = if (draft.pausedAtElapsedRealtimeMs >= 0L) {
                max(0L, nowElapsedRealtimeMs - draft.pausedAtElapsedRealtimeMs)
            } else {
                0L
            }
            ActiveWorkoutDraftStore.ActiveWorkoutDraft(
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
            )
        } else {
            ActiveWorkoutDraftStore.ActiveWorkoutDraft(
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
            )
        }
    }

    @JvmStatic
    fun notifyIfAllowed(
        context: Context,
        notificationId: Int,
        notification: Notification
    ) {
        if (!canPostNotifications(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        try {
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }
}
