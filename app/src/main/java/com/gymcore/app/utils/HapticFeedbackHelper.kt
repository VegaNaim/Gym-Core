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
    private const val STANDARD_HAPTIC_DURATION_MS = 10L
    private const val STANDARD_HAPTIC_AMPLITUDE = 75
    private const val TAB_HAPTIC_DURATION_MS = 22L
    private const val TAB_HAPTIC_AMPLITUDE = 195
    private const val TAB_HAPTIC_DEBOUNCE_MS = 150L
    private var lastTouchHapticUptimeMs = 0L
    private var lastTabHapticUptimeMs = 0L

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
        standardClick(view.context, view)
    }

    /**
     * Profile 1: Uniform standard haptic used across EVERY interactive control in the app.
     */
    @Suppress("DEPRECATION")
    @JvmStatic
    @JvmOverloads
    fun standardClick(context: Context?, fallbackView: View? = null) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTouchHapticUptimeMs < TOUCH_HAPTIC_DEBOUNCE_MS) return
        if (now - lastTabHapticUptimeMs < TAB_HAPTIC_DEBOUNCE_MS) return
        lastTouchHapticUptimeMs = now

        if (context != null) {
            try {
                val vibrator = getVibrator(context)
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val safeAmplitude = if (vibrator.hasAmplitudeControl()) {
                            STANDARD_HAPTIC_AMPLITUDE
                        } else {
                            VibrationEffect.DEFAULT_AMPLITUDE
                        }
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(STANDARD_HAPTIC_DURATION_MS, safeAmplitude)
                        )
                    } else {
                        vibrator.vibrate(STANDARD_HAPTIC_DURATION_MS)
                    }
                    return
                }
            } catch (_: Exception) {
            }
        }
        fallbackView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    @JvmStatic
    fun markTouchHaptic() {
        lastTouchHapticUptimeMs = SystemClock.uptimeMillis()
    }

    @JvmStatic
    fun wasRecentTouchHaptic(windowMs: Long): Boolean {
        val now = SystemClock.uptimeMillis()
        return (now - lastTouchHapticUptimeMs < windowMs) || (now - lastTabHapticUptimeMs < TAB_HAPTIC_DEBOUNCE_MS)
    }

    @JvmStatic
    fun setCompleted(context: Context) = standardClick(context)

    @JvmStatic
    fun primaryAction(context: Context) = standardClick(context)

    @JvmStatic
    fun cardTap(context: Context) = standardClick(context)

    @JvmStatic
    fun chipSelected(context: Context) = standardClick(context)

    @JvmStatic
    fun personalRecord(context: Context) = standardClick(context)

    @JvmStatic
    fun timerAdjusted(context: Context) = standardClick(context)

    /**
     * Profile 2: Stronger distinct haptic reserved EXCLUSIVELY for bottom navigation tab switches.
     */
    @Suppress("DEPRECATION")
    @JvmStatic
    fun tabChanged(context: Context) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTabHapticUptimeMs < TAB_HAPTIC_DEBOUNCE_MS) return
        lastTabHapticUptimeMs = now
        lastTouchHapticUptimeMs = now
        try {
            val vibrator = getVibrator(context)
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val safeAmplitude = if (vibrator.hasAmplitudeControl()) {
                        TAB_HAPTIC_AMPLITUDE
                    } else {
                        VibrationEffect.DEFAULT_AMPLITUDE
                    }
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(TAB_HAPTIC_DURATION_MS, safeAmplitude)
                    )
                } else {
                    vibrator.vibrate(TAB_HAPTIC_DURATION_MS)
                }
            }
        } catch (_: Exception) {
        }
    }

    @JvmStatic
    fun dragStarted(context: Context) = standardClick(context)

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
