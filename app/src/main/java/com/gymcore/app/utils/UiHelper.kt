package com.gymcore.app.utils

import android.animation.LayoutTransition
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.gymcore.app.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object UiHelper {

    @JvmStatic
    fun applyNotchSafePadding(activity: AppCompatActivity?, rootView: View?) {
        if (activity == null || rootView == null) return

        val isNightMode = (activity.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val barStyle = if (isNightMode) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        activity.enableEdgeToEdge(barStyle, barStyle)

        WindowCompat.getInsetsController(activity.window, activity.window.decorView)?.let { controller ->
            controller.isAppearanceLightStatusBars = !isNightMode
            controller.isAppearanceLightNavigationBars = !isNightMode
        }

        val baseLeft = rootView.paddingLeft
        val baseTop = rootView.paddingTop
        val baseRight = rootView.paddingRight
        val baseBottom = rootView.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(
                baseLeft + insets.left,
                baseTop + insets.top,
                baseRight + insets.right,
                baseBottom + insets.bottom
            )
            WindowInsetsCompat.CONSUMED
        }

        HapticFeedbackHelper.enableGlobalTouchHaptics(rootView)
    }

    @JvmStatic
    fun applyModuleEditTextTint(
        editText: EditText?,
        @ColorRes accentColorRes: Int,
        @DrawableRes cursorDrawableRes: Int
    ) {
        if (editText == null) return
        val ctx = editText.context
        val accent = ContextCompat.getColor(ctx, accentColorRes)
        editText.highlightColor = ColorUtils.setAlphaComponent(accent, 72)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                editText.textCursorDrawable = ContextCompat.getDrawable(ctx, cursorDrawableRes)
                editText.textSelectHandle?.mutate()?.let { d ->
                    DrawableCompat.setTint(d, accent)
                    editText.setTextSelectHandle(d)
                }
                editText.textSelectHandleLeft?.mutate()?.let { d ->
                    DrawableCompat.setTint(d, accent)
                    editText.setTextSelectHandleLeft(d)
                }
                editText.textSelectHandleRight?.mutate()?.let { d ->
                    DrawableCompat.setTint(d, accent)
                    editText.setTextSelectHandleRight(d)
                }
            } catch (_: Exception) {
            }
        }
    }

    @JvmStatic
    fun enableSmoothLayoutTransitions(container: ViewGroup?) {
        if (container == null) return
        val transition = LayoutTransition().apply {
            setDuration(220L)
            setInterpolator(LayoutTransition.APPEARING, OvershootInterpolator(0.75f))
            setInterpolator(LayoutTransition.DISAPPEARING, FastOutSlowInInterpolator())
            setInterpolator(LayoutTransition.CHANGE_APPEARING, FastOutSlowInInterpolator())
            setInterpolator(LayoutTransition.CHANGE_DISAPPEARING, FastOutSlowInInterpolator())
        }
        container.layoutTransition = transition
    }

    @JvmStatic
    @SuppressLint("ClickableViewAccessibility")
    fun attachPressAnimation(vararg views: View?) {
        for (view in views) {
            if (view == null) continue
            view.setTag(R.id.tag_global_haptic_attached, true)
            view.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        HapticFeedbackHelper.triggerTouchFeedback(v)
                        v.animate()
                            .scaleX(0.96f)
                            .scaleY(0.96f)
                            .setDuration(90L)
                            .setInterpolator(FastOutSlowInInterpolator())
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(160L)
                            .setInterpolator(OvershootInterpolator(1.25f))
                            .start()
                    }
                }
                false
            }
        }
    }

    @JvmStatic
    fun animateProgressBar(bar: ProgressBar?, targetProgress: Int) {
        if (bar == null) return
        val clamped = max(0, min(bar.max, targetProgress))
        ObjectAnimator.ofInt(bar, "progress", bar.progress, clamped).apply {
            duration = 420L
            interpolator = FastOutSlowInInterpolator()
            start()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun showToast(context: Context?, message: String?, duration: Int = Toast.LENGTH_SHORT) {
        if (context == null || message == null) return
        try {
            val layout = LayoutInflater.from(context).inflate(R.layout.layout_custom_toast, null)
            layout.findViewById<TextView>(R.id.tvToastMessage).text = message
            val yOffset = (132 * context.resources.displayMetrics.density).roundToInt()
            Toast(context.applicationContext).apply {
                this.duration = duration
                setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, yOffset)
                @Suppress("DEPRECATION")
                view = layout
                show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, message, duration).show()
        }
    }

    @JvmStatic
    fun showTopToast(context: Context?, message: String?) {
        if (context == null || message == null) return
        try {
            val layout = LayoutInflater.from(context).inflate(R.layout.layout_custom_toast, null)
            layout.findViewById<TextView>(R.id.tvToastMessage).text = message
            val yOffset = (16 * context.resources.displayMetrics.density).roundToInt()
            Toast(context.applicationContext).apply {
                duration = Toast.LENGTH_SHORT
                setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, yOffset)
                @Suppress("DEPRECATION")
                view = layout
                show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    @JvmStatic
    fun vibrateClick(@Suppress("UNUSED_PARAMETER") context: Context?) = Unit

    @JvmStatic
    fun vibrateSuccess(@Suppress("UNUSED_PARAMETER") context: Context?) = Unit

    @JvmStatic
    fun vibrateTimerEnd(context: Context?) {
        if (context == null) return
        try {
            val vibrator = getVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = longArrayOf(
                0, 100, 80, 100, 80, 100, 80, 100,
                360,
                100, 80, 100, 80, 100, 80, 100,
                360,
                100, 80, 100, 80, 100, 80, 100
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        } catch (_: Exception) {
        }
    }

    private fun triggerVibration(context: Context, durationMs: Long, amplitude: Int) {
        try {
            val vibrator = getVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val safeAmp = if (vibrator.hasAmplitudeControl()) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, safeAmp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) {
        }
    }

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    // Temporizador clásico: 3 secuencias seguidas de 4 bips
    @JvmStatic
    fun playTimerFinishedSound(context: Context?) {
        vibrateTimerEnd(context)
        try {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            val handler = Handler(Looper.getMainLooper())
            val beepDelays = longArrayOf(
                0L, 180L, 360L, 540L,
                1000L, 1180L, 1360L, 1540L,
                2000L, 2180L, 2360L, 2540L
            )
            for (delayMs in beepDelays) {
                handler.postDelayed({
                    try {
                        tg.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
                    } catch (_: Exception) {
                    }
                }, delayMs)
            }
            handler.postDelayed({
                try {
                    tg.release()
                } catch (_: Exception) {
                }
            }, 2900L)
        } catch (_: Exception) {
        }
    }
}
