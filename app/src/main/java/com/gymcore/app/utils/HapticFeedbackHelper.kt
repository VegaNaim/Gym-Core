package com.gymcore.app.utils

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageButton
import androidx.core.content.ContextCompat
import com.gymcore.app.R

object HapticFeedbackHelper {
    private const val TOUCH_HAPTIC_DEBOUNCE_MS = 55L
    private const val TIME_HAPTIC_DURATION_MS = 10L
    private const val TIME_HAPTIC_AMPLITUDE = 75
    private var lastTouchHapticUptimeMs = 0L

    @JvmStatic
    fun enableGlobalTouchHaptics(rootView: View?) {
        // General touch haptics are disabled across the app; haptics are reserved
        // exclusively for Stopwatch, Timer, Time, and Date controls.
        disableNativeHapticsRecursively(rootView)
    }

    private fun disableNativeHapticsRecursively(view: View?) {
        if (view == null) return
        view.isHapticFeedbackEnabled = false
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                disableNativeHapticsRecursively(view.getChildAt(i))
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouchHapticsRecursively(view: View?) {
        if (view == null) return
        if (shouldAttachTouchHaptic(view) && view.getTag(R.id.tag_global_haptic_attached) != true) {
            view.setTag(R.id.tag_global_haptic_attached, true)
            view.setOnTouchListener { v, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    triggerTouchFeedback(v)
                }
                false
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                attachTouchHapticsRecursively(view.getChildAt(i))
            }
        }
    }

    private fun shouldAttachTouchHaptic(view: View): Boolean {
        if (view is EditText) return false
        return view.hasOnClickListeners() ||
            view is Button ||
            view is ImageButton ||
            view is CompoundButton
    }

    /**
     * Exclusive haptic pulse reserved ONLY for Stopwatch, Timer, Time, and Date controls.
     */
    @Suppress("DEPRECATION")
    @JvmStatic
    @JvmOverloads
    fun timeControlPulse(context: Context?, fallbackView: View? = null) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTouchHapticUptimeMs < TOUCH_HAPTIC_DEBOUNCE_MS) return
        lastTouchHapticUptimeMs = now

        if (context != null) {
            try {
                val vibrator = getVibrator(context)
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val safeAmplitude = if (vibrator.hasAmplitudeControl()) {
                            TIME_HAPTIC_AMPLITUDE
                        } else {
                            VibrationEffect.DEFAULT_AMPLITUDE
                        }
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(TIME_HAPTIC_DURATION_MS, safeAmplitude)
                        )
                    } else {
                        vibrator.vibrate(TIME_HAPTIC_DURATION_MS)
                    }
                    return
                }
            } catch (_: Exception) {
            }
        }
        fallbackView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    @JvmStatic
    fun triggerTouchFeedback(@Suppress("UNUSED_PARAMETER") view: View?) = Unit

    @JvmStatic
    @JvmOverloads
    fun standardClick(
        @Suppress("UNUSED_PARAMETER") context: Context?,
        @Suppress("UNUSED_PARAMETER") fallbackView: View? = null
    ) = Unit

    @JvmStatic
    fun markTouchHaptic() {
        lastTouchHapticUptimeMs = SystemClock.uptimeMillis()
    }

    @JvmStatic
    fun wasRecentTouchHaptic(windowMs: Long): Boolean =
        SystemClock.uptimeMillis() - lastTouchHapticUptimeMs < windowMs

    @JvmStatic
    fun setCompleted(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    @JvmStatic
    fun primaryAction(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    @JvmStatic
    fun cardTap(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    @JvmStatic
    fun chipSelected(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    @JvmStatic
    fun personalRecord(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    @JvmStatic
    fun timerAdjusted(context: Context) = timeControlPulse(context)

    @JvmStatic
    fun tabChanged(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    @JvmStatic
    fun dragStarted(@Suppress("UNUSED_PARAMETER") context: Context) = Unit

    private fun pulse(context: Context, durationMillis: Long) {
        vibrate(context, longArrayOf(0, durationMillis))
    }

    private fun getVibrator(context: Context): Vibrator? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            if (manager != null) return manager.defaultVibrator
        }
        return ContextCompat.getSystemService(context, Vibrator::class.java)
    }

    @Suppress("DEPRECATION")
    private fun vibrate(context: Context, pattern: LongArray) {
        val vibrator = getVibrator(context)
        if (vibrator == null || !vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val timings = pattern.clone()
            val amplitudes = IntArray(timings.size) { i ->
                if (i % 2 == 0) 0 else VibrationEffect.DEFAULT_AMPLITUDE
            }
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } else {
            vibrator.vibrate(pattern, -1)
        }
    }
}
