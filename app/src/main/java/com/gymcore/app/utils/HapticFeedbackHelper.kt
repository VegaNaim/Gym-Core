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
    private const val TOUCH_HAPTIC_DEBOUNCE_MS = 40L
    private const val TOUCH_HAPTIC_DURATION_MS = 12L
    private const val TOUCH_HAPTIC_AMPLITUDE = 80
    private var lastTouchHapticUptimeMs = 0L

    @JvmStatic
    fun enableGlobalTouchHaptics(rootView: View?) {
        if (rootView == null) return
        attachTouchHapticsRecursively(rootView)

        if (rootView.getTag(R.id.tag_global_haptic_observer) != true) {
            rootView.setTag(R.id.tag_global_haptic_observer, true)
            val observer = rootView.viewTreeObserver
            if (observer != null && observer.isAlive) {
                observer.addOnGlobalLayoutListener { attachTouchHapticsRecursively(rootView) }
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

    @Suppress("DEPRECATION")
    @JvmStatic
    fun triggerTouchFeedback(view: View?) {
        if (view == null || !view.isEnabled) return
        val now = SystemClock.uptimeMillis()
        if (now - lastTouchHapticUptimeMs < TOUCH_HAPTIC_DEBOUNCE_MS) return
        lastTouchHapticUptimeMs = now

        val context = view.context
        if (context != null) {
            try {
                val vibrator = getVibrator(context)
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val safeAmplitude = if (vibrator.hasAmplitudeControl()) {
                            TOUCH_HAPTIC_AMPLITUDE
                        } else {
                            VibrationEffect.DEFAULT_AMPLITUDE
                        }
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(TOUCH_HAPTIC_DURATION_MS, safeAmplitude)
                        )
                    } else {
                        vibrator.vibrate(TOUCH_HAPTIC_DURATION_MS)
                    }
                    return
                }
            } catch (_: Exception) {
                // Fall back to View haptic feedback below
            }
        }
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    @JvmStatic
    fun markTouchHaptic() {
        lastTouchHapticUptimeMs = SystemClock.uptimeMillis()
    }

    @JvmStatic
    fun wasRecentTouchHaptic(windowMs: Long): Boolean =
        SystemClock.uptimeMillis() - lastTouchHapticUptimeMs < windowMs

    @JvmStatic
    fun setCompleted(context: Context) = pulse(context, 35)

    @JvmStatic
    fun primaryAction(context: Context) = pulse(context, 28)

    @JvmStatic
    fun cardTap(context: Context) = pulse(context, 14)

    @JvmStatic
    fun chipSelected(context: Context) = pulse(context, 12)

    @JvmStatic
    fun personalRecord(context: Context) = vibrate(context, longArrayOf(0, 45, 70, 45))

    @JvmStatic
    fun timerAdjusted(context: Context) = pulse(context, 20)

    @JvmStatic
    fun tabChanged(context: Context) = pulse(context, 18)

    @JvmStatic
    fun dragStarted(context: Context) = pulse(context, 45)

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
