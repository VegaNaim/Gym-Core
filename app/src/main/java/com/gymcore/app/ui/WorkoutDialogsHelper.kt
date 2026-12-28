package com.gymcore.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.SetType
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.util.PlateCalculator
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.IntConsumer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dedicated helper encapsulating all WorkoutActivity modal dialogs without altering UI styling.
 */
object WorkoutDialogsHelper {

    interface CompletedSetEditCallback {
        fun onSave(newWeightDisplay: Double, newReps: Int, newNotes: String)
        fun onDelete()
    }

    @JvmStatic
    fun showDiscardWorkoutConfirmation(activity: Activity, onDiscard: Runnable) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.workout_discard_confirm_title)
            .setMessage(R.string.workout_discard_confirm_msg)
            .setPositiveButton(R.string.workout_discard_btn) { _, _ ->
                UiHelper.vibrateSuccess(activity)
                onDiscard.run()
            }
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(activity) }
            .show()
    }

    @JvmStatic
    fun showSessionElapsedTimePickerDialog(
        activity: Activity,
        initialElapsedSeconds: Long,
        onPicked: Consumer<Long>
    ) {
        val clamped = max(0L, min(24L * 3600L - 1L, initialElapsedSeconds))
        val initHours = (clamped / 3600L).toInt()
        val initMins = ((clamped % 3600L) / 60L).toInt()
        val initSecs = (clamped % 60L).toInt()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8))
        }

        val pickersRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val tickTone = createSoftTickToneGenerator(activity)

        val npHours = NumberPicker(activity).apply {
            minValue = 0
            maxValue = 23
            value = initHours
            setFormatter { value -> String.format(Locale.US, "%02d", value) }
            wrapSelectorWheel = false
            setOnValueChangedListener { picker, _, _ -> playWheelTickFeedback(activity, picker, tickTone) }
        }

        val npMins = NumberPicker(activity).apply {
            minValue = 0
            maxValue = 59
            value = initMins
            setFormatter { value -> String.format(Locale.US, "%02d", value) }
            wrapSelectorWheel = true
            setOnValueChangedListener { picker, _, _ -> playWheelTickFeedback(activity, picker, tickTone) }
        }

        val npSecs = NumberPicker(activity).apply {
            minValue = 0
            maxValue = 59
            value = initSecs
            setFormatter { value -> String.format(Locale.US, "%02d", value) }
            wrapSelectorWheel = true
            setOnValueChangedListener { picker, _, _ -> playWheelTickFeedback(activity, picker, tickTone) }
        }

        pickersRow.addView(buildPickerColumn(activity, activity.getString(R.string.workout_timer_picker_hours), npHours))
        pickersRow.addView(buildPickerColon(activity))
        pickersRow.addView(buildPickerColumn(activity, activity.getString(R.string.workout_rest_picker_minutes), npMins))
        pickersRow.addView(buildPickerColon(activity))
        pickersRow.addView(buildPickerColumn(activity, activity.getString(R.string.workout_rest_picker_seconds), npSecs))
        root.addView(pickersRow)

        val shortcutsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(activity, 12), 0, 0) }
        }

        for (deltaSec in intArrayOf(-15, -5, 5, 15, 30)) {
            val chip = MaterialButton(activity).apply {
                isAllCaps = false
                text = if (deltaSec > 0) "+$deltaSec" else deltaSec.toString()
                textSize = 12f
                isSingleLine = true
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                minHeight = 0
                setPadding(dp(activity, 4), 0, dp(activity, 4), 0)
                cornerRadius = dp(activity, 10)
                backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
                setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
                setStrokeColorResource(R.color.btn_secondary_stroke)
                strokeWidth = dp(activity, 1)
                layoutParams = LinearLayout.LayoutParams(0, dp(activity, 36), 1f).apply {
                    setMargins(dp(activity, 2), 0, dp(activity, 2), 0)
                }
                setOnClickListener { btn ->
                    playWheelTickFeedback(activity, btn, tickTone)
                    val curTotal = npHours.value * 3600L + npMins.value * 60L + npSecs.value
                    val nextTotal = max(0L, min(24L * 3600L - 1L, curTotal + deltaSec))
                    npHours.value = (nextTotal / 3600L).toInt()
                    npMins.value = ((nextTotal % 3600L) / 60L).toInt()
                    npSecs.value = (nextTotal % 60L).toInt()
                }
            }
            shortcutsRow.addView(chip)
        }
        root.addView(shortcutsRow)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.workout_timer_picker_title)
            .setView(root)
            .setNegativeButton(R.string.common_cancel) { _, _ -> HapticFeedbackHelper.timeControlPulse(activity) }
            .setPositiveButton(R.string.common_save) { _, _ ->
                val total = npHours.value * 3600L + npMins.value * 60L + npSecs.value
                HapticFeedbackHelper.timeControlPulse(activity)
                onPicked.accept(total)
            }
            .create()
        dialog.setOnDismissListener { releaseToneQuietly(tickTone) }
        dialog.show()
    }

    private fun isTimerSoundEnabled(context: Context): Boolean =
        !context.getSharedPreferences("rest_timer_preferences", Context.MODE_PRIVATE)
            .getBoolean("silent", false)

    private fun createSoftTickToneGenerator(context: Context): ToneGenerator? {
        if (!isTimerSoundEnabled(context)) return null
        return try {
            ToneGenerator(AudioManager.STREAM_SYSTEM, 28)
        } catch (_: Exception) {
            null
        }
    }

    private fun playWheelTickFeedback(activity: Activity, view: View?, toneGenerator: ToneGenerator?) {
        HapticFeedbackHelper.timeControlPulse(activity, view)
        if (toneGenerator != null && isTimerSoundEnabled(activity)) {
            try {
                toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 18)
            } catch (_: Exception) {
            }
        }
    }

    private fun releaseToneQuietly(toneGenerator: ToneGenerator?) {
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
    }

    private fun buildPickerColumn(activity: Activity, label: String, picker: NumberPicker): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                dp(activity, 94),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(
                TextView(activity).apply {
                    text = label
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER_HORIZONTAL
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(activity, 4))
                    }
                }
            )
            picker.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(picker)
        }

    private fun buildPickerColon(activity: Activity): TextView =
        TextView(activity).apply {
            text = ":"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setPadding(dp(activity, 6), dp(activity, 20), dp(activity, 6), 0)
        }

    private fun formatStopwatchDisplay(elapsedMs: Long): String =
        WorkoutTimerController.formatStopwatchCentiseconds(elapsedMs)

    @JvmStatic
    fun showRestDurationPickerDialog(
        activity: Activity,
        initialSeconds: Int,
        onPicked: IntConsumer
    ) {
        showRestDurationPickerDialog(activity, initialSeconds, null, false, false, onPicked)
    }

    @JvmStatic
    @JvmOverloads
    fun showRestDurationPickerDialog(
        activity: Activity,
        initialSeconds: Int,
        timerController: WorkoutTimerController?,
        initialTabStopwatch: Boolean = false,
        showStopwatchTab: Boolean = (timerController != null),
        onPicked: IntConsumer
    ) {
        val isLiveTimerInitially = timerController?.isRestTimerActiveOrPaused() == true
        val startSeconds = if (isLiveTimerInitially) {
            max(5, min(600, ((timerController.getRestRemainingMillis() + 999L) / 1000L).toInt()))
        } else {
            max(5, min(600, initialSeconds))
        }
        val initMins = startSeconds / 60
        val initSecs = startSeconds % 60
        val tickTone = createSoftTickToneGenerator(activity)
        val syncHandler = Handler(Looper.getMainLooper())

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 8))
        }

        // Top segmented selector: Temporizador | Cronómetro (no redundant title above)
        val segmentedTrack = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(activity, 14).toFloat()
                setColor(ContextCompat.getColor(activity, R.color.btn_secondary_bg))
                setStroke(dp(activity, 1), ContextCompat.getColor(activity, R.color.btn_secondary_stroke))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 42)
            ).apply {
                setMargins(0, 0, 0, dp(activity, 14))
            }
        }

        val btnTabTimer = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.timer_tab_timer)
            textSize = 13f
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            cornerRadius = dp(activity, 11)
            strokeWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }

        val btnTabStopwatch = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.timer_tab_stopwatch)
            textSize = 13f
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            cornerRadius = dp(activity, 11)
            strokeWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }

        segmentedTrack.addView(btnTabTimer)
        segmentedTrack.addView(btnTabStopwatch)
        segmentedTrack.visibility = if (showStopwatchTab) View.VISIBLE else View.GONE
        root.addView(segmentedTrack)

        // --- TAB 1: Temporizador ---
        val timerContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val pickersRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val npMin = NumberPicker(activity).apply {
            minValue = 0
            maxValue = 10
            value = initMins
            wrapSelectorWheel = false
        }
        val minCol = buildPickerColumn(activity, activity.getString(R.string.workout_rest_picker_minutes), npMin)

        val tvColon = buildPickerColon(activity)

        val npSec = NumberPicker(activity).apply {
            minValue = 0
            maxValue = 59
            value = initSecs
            setFormatter { value -> String.format(Locale.US, "%02d", value) }
            wrapSelectorWheel = true
        }
        val secCol = buildPickerColumn(activity, activity.getString(R.string.workout_rest_picker_seconds), npSec)

        var userDraggingWheel = false
        var lastUserWheelInteractionMs = 0L
        var isProgrammaticWheelUpdate = false

        fun applyWheelSecondsProgrammatically(totalSeconds: Int) {
            val clampedSec = max(0, min(600, totalSeconds))
            val targetM = clampedSec / 60
            val targetS = clampedSec % 60
            if (npMin.value == targetM && npSec.value == targetS) return
            isProgrammaticWheelUpdate = true
            npMin.value = targetM
            npSec.value = targetS
            isProgrammaticWheelUpdate = false
        }

        fun commitWheelToLiveTimerIfActive() {
            val tc = timerController ?: return
            if (!tc.isRestTimerRunning() && !tc.isRestTimerPaused()) return
            val total = max(5, min(600, npMin.value * 60 + npSec.value))
            tc.setRestTimerManually(total * 1000L)
        }

        val wheelScrollListener = NumberPicker.OnScrollListener { _, scrollState ->
            if (scrollState == NumberPicker.OnScrollListener.SCROLL_STATE_IDLE) {
                userDraggingWheel = false
                lastUserWheelInteractionMs = SystemClock.elapsedRealtime()
                if (timerController?.isRestTimerRunning() == true) {
                    commitWheelToLiveTimerIfActive()
                }
            } else {
                userDraggingWheel = true
                lastUserWheelInteractionMs = SystemClock.elapsedRealtime()
            }
        }
        npMin.setOnScrollListener(wheelScrollListener)
        npSec.setOnScrollListener(wheelScrollListener)

        npMin.setOnValueChangedListener { picker, _, newVal ->
            if (isProgrammaticWheelUpdate) return@setOnValueChangedListener
            lastUserWheelInteractionMs = SystemClock.elapsedRealtime()
            if (newVal == 10 && npSec.value > 0) npSec.value = 0
            playWheelTickFeedback(activity, picker, tickTone)
            if (!userDraggingWheel && timerController?.isRestTimerRunning() == true) {
                commitWheelToLiveTimerIfActive()
            }
        }
        npSec.setOnValueChangedListener { picker, _, newVal ->
            if (isProgrammaticWheelUpdate) return@setOnValueChangedListener
            lastUserWheelInteractionMs = SystemClock.elapsedRealtime()
            if (npMin.value == 10 && newVal > 0) npSec.value = 0
            playWheelTickFeedback(activity, picker, tickTone)
            if (!userDraggingWheel && timerController?.isRestTimerRunning() == true) {
                commitWheelToLiveTimerIfActive()
            }
        }

        pickersRow.addView(minCol)
        pickersRow.addView(tvColon)
        pickersRow.addView(secCol)
        timerContainer.addView(pickersRow)

        val presetsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(activity, 12), 0, 0) }
        }

        for (deltaSec in intArrayOf(-15, -5, 5, 15, 30)) {
            val chip = MaterialButton(activity).apply {
                isAllCaps = false
                text = if (deltaSec > 0) "+$deltaSec" else deltaSec.toString()
                textSize = 12f
                isSingleLine = true
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                minHeight = 0
                setPadding(dp(activity, 4), 0, dp(activity, 4), 0)
                cornerRadius = dp(activity, 10)
                backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
                setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
                setStrokeColorResource(R.color.btn_secondary_stroke)
                strokeWidth = dp(activity, 1)
                layoutParams = LinearLayout.LayoutParams(0, dp(activity, 36), 1f).apply {
                    setMargins(dp(activity, 2), 0, dp(activity, 2), 0)
                }
                setOnClickListener { btn ->
                    playWheelTickFeedback(activity, btn, tickTone)
                    if (timerController != null && timerController.isRestTimerActiveOrPaused()) {
                        timerController.adjustRestTimer(deltaSec * 1000L)
                        val newSec = ((timerController.getRestRemainingMillis() + 999L) / 1000L).toInt()
                        applyWheelSecondsProgrammatically(newSec)
                    } else {
                        val curTotal = npMin.value * 60 + npSec.value
                        val nextTotal = max(5, min(600, curTotal + deltaSec))
                        applyWheelSecondsProgrammatically(nextTotal)
                    }
                }
            }
            presetsRow.addView(chip)
        }
        timerContainer.addView(presetsRow)

        // In-tab live controls (Pause/Resume + Reset) when bound to active workout timerController
        var btnTimerPauseResume: MaterialButton? = null
        var btnTimerReset: MaterialButton? = null
        fun updateTimerControls() {
            val tc = timerController ?: return
            val isRunning = tc.isRestTimerRunning()
            val isPaused = tc.isRestTimerPaused()
            val isActiveOrPaused = tc.isRestTimerActiveOrPaused()
            btnTimerPauseResume?.apply {
                setText(if (isPaused && !isRunning) R.string.stopwatch_resume else R.string.stopwatch_pause)
                isEnabled = isActiveOrPaused
                alpha = if (isActiveOrPaused) 1f else 0.45f
            }
            btnTimerReset?.apply {
                isEnabled = isActiveOrPaused
                alpha = if (isActiveOrPaused) 1f else 0.45f
            }
        }

        if (timerController != null) {
            val timerControlsRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(activity, 10), 0, 0) }
            }

            btnTimerPauseResume = MaterialButton(activity).apply {
                isAllCaps = false
                setText(R.string.stopwatch_pause)
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                isSingleLine = true
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                cornerRadius = dp(activity, 12)
                backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
                setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
                setStrokeColorResource(R.color.btn_secondary_stroke)
                strokeWidth = dp(activity, 1)
                layoutParams = LinearLayout.LayoutParams(0, dp(activity, 40), 1f).apply {
                    setMargins(0, 0, dp(activity, 6), 0)
                }
                setOnClickListener { btn ->
                    playWheelTickFeedback(activity, btn, tickTone)
                    if (timerController.isRestTimerRunning()) {
                        timerController.pauseRestTimer()
                    } else if (timerController.isRestTimerPaused()) {
                        timerController.resumeRestTimer()
                    }
                    updateTimerControls()
                }
            }

            btnTimerReset = MaterialButton(activity).apply {
                isAllCaps = false
                setText(R.string.stopwatch_reset)
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                isSingleLine = true
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                cornerRadius = dp(activity, 12)
                backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
                setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
                setStrokeColorResource(R.color.btn_secondary_stroke)
                strokeWidth = dp(activity, 1)
                layoutParams = LinearLayout.LayoutParams(0, dp(activity, 40), 1f)
                setOnClickListener { btn ->
                    playWheelTickFeedback(activity, btn, tickTone)
                    timerController.stopRestTimer()
                    applyWheelSecondsProgrammatically(max(5, min(600, initialSeconds)))
                    updateTimerControls()
                }
            }

            timerControlsRow.addView(btnTimerPauseResume)
            timerControlsRow.addView(btnTimerReset)
            timerContainer.addView(timerControlsRow)
            updateTimerControls()
        }

        root.addView(timerContainer)

        // --- TAB 2: Cronómetro ---
        val stopwatchContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val tvStopwatchTime = TextView(activity).apply {
            text = formatStopwatchDisplay(timerController?.getStopwatchState()?.elapsedMs ?: 0L)
            textSize = 36f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setPadding(0, dp(activity, 12), 0, dp(activity, 16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        stopwatchContainer.addView(tvStopwatchTime)

        val swActionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val btnSwStartPause = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.stopwatch_start)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            cornerRadius = dp(activity, 12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.pastel_blue)
            setTextColor(ContextCompat.getColor(activity, R.color.bg_dark))
            layoutParams = LinearLayout.LayoutParams(0, dp(activity, 42), 1.3f).apply {
                setMargins(0, 0, dp(activity, 6), 0)
            }
        }

        val btnSwLap = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.stopwatch_lap)
            textSize = 12.5f
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            cornerRadius = dp(activity, 12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            isEnabled = false
            alpha = 0.45f
            layoutParams = LinearLayout.LayoutParams(0, dp(activity, 42), 1f).apply {
                setMargins(0, 0, dp(activity, 6), 0)
            }
        }

        val btnSwReset = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.stopwatch_reset)
            textSize = 12.5f
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            cornerRadius = dp(activity, 12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            isEnabled = false
            alpha = 0.45f
            layoutParams = LinearLayout.LayoutParams(0, dp(activity, 42), 1f)
        }

        swActionsRow.addView(btnSwStartPause)
        swActionsRow.addView(btnSwLap)
        swActionsRow.addView(btnSwReset)
        stopwatchContainer.addView(swActionsRow)

        val lapsScroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 132)
            ).apply {
                setMargins(0, dp(activity, 12), 0, 0)
            }
        }
        val lapsList = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        lapsScroll.addView(lapsList)
        stopwatchContainer.addView(lapsScroll)
        root.addView(stopwatchContainer)

        // Fallback local stopwatch state (used only when timerController == null)
        var fbRunning = false
        var fbAccumulatedMs = 0L
        var fbStartUptimeMs = 0L
        var fbLastLapTotalMs = 0L
        val fbLaps = ArrayList<com.gymcore.app.service.RestTimerService.StopwatchLap>()

        fun getSwState(): com.gymcore.app.service.RestTimerService.StopwatchState {
            if (timerController != null) {
                return timerController.getStopwatchState()
            }
            val elapsed = if (fbRunning) {
                fbAccumulatedMs + max(0L, SystemClock.elapsedRealtime() - fbStartUptimeMs)
            } else {
                fbAccumulatedMs
            }
            return com.gymcore.app.service.RestTimerService.StopwatchState(
                elapsed, fbRunning, !fbRunning && elapsed > 0L, fbStartUptimeMs, fbAccumulatedMs, fbLaps
            )
        }

        fun renderStopwatchLaps(laps: List<com.gymcore.app.service.RestTimerService.StopwatchLap>) {
            lapsList.removeAllViews()
            if (laps.isEmpty()) {
                lapsScroll.visibility = View.GONE
                return
            }
            lapsScroll.visibility = View.VISIBLE
            for (lap in laps) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 4), dp(activity, 6))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                val tvLapNum = TextView(activity).apply {
                    text = activity.getString(R.string.stopwatch_lap_label, lap.lapNumber)
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvLapSplit = TextView(activity).apply {
                    text = "+${formatStopwatchDisplay(lap.splitMs)}"
                    textSize = 11.5f
                    fontFeatureSettings = "tnum"
                    setTextColor(ContextCompat.getColor(activity, R.color.text_muted))
                    setPadding(0, 0, dp(activity, 10), 0)
                }
                val tvLapTotal = TextView(activity).apply {
                    text = formatStopwatchDisplay(lap.totalMs)
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    fontFeatureSettings = "tnum"
                    setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                }
                row.addView(tvLapNum)
                row.addView(tvLapSplit)
                row.addView(tvLapTotal)
                lapsList.addView(row)
            }
        }

        fun updateStopwatchControls(st: com.gymcore.app.service.RestTimerService.StopwatchState) {
            btnSwStartPause.setText(
                when {
                    st.running -> R.string.stopwatch_pause
                    st.elapsedMs > 0L -> R.string.stopwatch_resume
                    else -> R.string.stopwatch_start
                }
            )
            val hasTime = st.running || st.elapsedMs > 0L
            btnSwLap.isEnabled = hasTime
            btnSwLap.alpha = if (hasTime) 1f else 0.45f
            btnSwReset.isEnabled = hasTime
            btnSwReset.alpha = if (hasTime) 1f else 0.45f
        }

        val liveUiTickRunnable = object : Runnable {
            override fun run() {
                // Live sync wheels & control state with running/paused rest timer
                if (timerController != null) {
                    if (timerController.isRestTimerRunning() && !userDraggingWheel) {
                        val sinceTouch = SystemClock.elapsedRealtime() - lastUserWheelInteractionMs
                        if (sinceTouch > 600L) {
                            val remSec = ((timerController.getRestRemainingMillis() + 999L) / 1000L).toInt()
                            applyWheelSecondsProgrammatically(remSec)
                        }
                    }
                    updateTimerControls()
                }
                // Live centiseconds update for stopwatch
                val sw = getSwState()
                tvStopwatchTime.text = formatStopwatchDisplay(sw.elapsedMs)
                val nextDelay = if (sw.running) 40L else 250L
                syncHandler.postDelayed(this, nextDelay)
            }
        }

        val swListener = com.gymcore.app.service.RestTimerService.StopwatchListener { st ->
            tvStopwatchTime.text = formatStopwatchDisplay(st.elapsedMs)
            updateStopwatchControls(st)
            renderStopwatchLaps(st.laps)
        }

        val initialSw = getSwState()
        updateStopwatchControls(initialSw)
        renderStopwatchLaps(initialSw.laps)

        btnSwStartPause.setOnClickListener { btn ->
            playWheelTickFeedback(activity, btn, tickTone)
            val cur = getSwState()
            if (timerController != null) {
                if (cur.running) timerController.pauseStopwatch()
                else if (cur.elapsedMs > 0L) timerController.resumeStopwatch()
                else timerController.startStopwatch()
            } else {
                if (fbRunning) {
                    fbAccumulatedMs = cur.elapsedMs
                    fbRunning = false
                } else {
                    fbStartUptimeMs = SystemClock.elapsedRealtime()
                    fbRunning = true
                }
                val updated = getSwState()
                updateStopwatchControls(updated)
                tvStopwatchTime.text = formatStopwatchDisplay(updated.elapsedMs)
            }
        }

        btnSwLap.setOnClickListener { btn ->
            val cur = getSwState()
            if (cur.elapsedMs <= 0L) return@setOnClickListener
            playWheelTickFeedback(activity, btn, tickTone)
            if (timerController != null) {
                timerController.lapStopwatch()
            } else {
                val split = max(0L, cur.elapsedMs - fbLastLapTotalMs)
                fbLastLapTotalMs = cur.elapsedMs
                fbLaps.add(0, com.gymcore.app.service.RestTimerService.StopwatchLap(fbLaps.size + 1, split, cur.elapsedMs))
                renderStopwatchLaps(fbLaps)
            }
        }

        btnSwReset.setOnClickListener { btn ->
            playWheelTickFeedback(activity, btn, tickTone)
            if (timerController != null) {
                timerController.resetStopwatch()
            } else {
                fbRunning = false
                fbAccumulatedMs = 0L
                fbLastLapTotalMs = 0L
                fbLaps.clear()
                val updated = getSwState()
                tvStopwatchTime.text = formatStopwatchDisplay(0L)
                updateStopwatchControls(updated)
                renderStopwatchLaps(fbLaps)
            }
        }

        // No .setTitle(...) — segmented selector already indicates active mode and saves vertical space
        val positiveLabelRes = if (timerController != null) {
            R.string.workout_rest_start
        } else {
            R.string.common_save
        }
        val dialog = AlertDialog.Builder(activity)
            .setView(root)
            .setNegativeButton(R.string.common_cancel) { _, _ -> HapticFeedbackHelper.timeControlPulse(activity) }
            .setPositiveButton(positiveLabelRes) { _, _ ->
                val total = max(5, min(600, npMin.value * 60 + npSec.value))
                HapticFeedbackHelper.timeControlPulse(activity)
                onPicked.accept(total)
            }
            .create()

        var showingStopwatch = showStopwatchTab && initialTabStopwatch
        fun styleModeTabs() {
            val activeBg = ContextCompat.getColorStateList(activity, R.color.pastel_blue)
            val activeFg = ContextCompat.getColor(activity, R.color.bg_dark)
            val inactiveBg = ContextCompat.getColorStateList(activity, android.R.color.transparent)
            val inactiveFg = ContextCompat.getColor(activity, R.color.text_secondary)

            btnTabTimer.backgroundTintList = if (!showingStopwatch) activeBg else inactiveBg
            btnTabTimer.setTextColor(if (!showingStopwatch) activeFg else inactiveFg)
            btnTabTimer.setTypeface(null, if (!showingStopwatch) Typeface.BOLD else Typeface.NORMAL)

            btnTabStopwatch.backgroundTintList = if (showingStopwatch) activeBg else inactiveBg
            btnTabStopwatch.setTextColor(if (showingStopwatch) activeFg else inactiveFg)
            btnTabStopwatch.setTypeface(null, if (showingStopwatch) Typeface.BOLD else Typeface.NORMAL)

            timerContainer.visibility = if (!showingStopwatch) View.VISIBLE else View.GONE
            stopwatchContainer.visibility = if (showingStopwatch) View.VISIBLE else View.GONE
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.visibility =
                if (!showingStopwatch) View.VISIBLE else View.GONE
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setText(
                if (!showingStopwatch) R.string.common_cancel else R.string.common_close
            )
        }

        btnTabTimer.setOnClickListener { btn ->
            if (!showingStopwatch) return@setOnClickListener
            showingStopwatch = false
            playWheelTickFeedback(activity, btn, tickTone)
            styleModeTabs()
        }
        btnTabStopwatch.setOnClickListener { btn ->
            if (showingStopwatch) return@setOnClickListener
            showingStopwatch = true
            playWheelTickFeedback(activity, btn, tickTone)
            styleModeTabs()
        }

        dialog.setOnShowListener {
            val primaryColor = ContextCompat.getColor(activity, R.color.text_primary)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(primaryColor)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(primaryColor)
            styleModeTabs()
            timerController?.addStopwatchListener(swListener)
            syncHandler.post(liveUiTickRunnable)
        }
        dialog.setOnDismissListener {
            syncHandler.removeCallbacks(liveUiTickRunnable)
            timerController?.removeStopwatchListener(swListener)
            releaseToneQuietly(tickTone)
        }
        dialog.show()
    }

    @JvmStatic
    fun showExitConfirmation(activity: Activity, onSaveAndExit: Runnable, onDiscard: Runnable) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_exit_workout_title)
            .setMessage(R.string.dialog_exit_workout_message)
            .setPositiveButton(R.string.dialog_save_and_exit) { _, _ ->
                UiHelper.vibrateSuccess(activity)
                onSaveAndExit.run()
            }
            .setNeutralButton(R.string.common_continue) { _, _ -> UiHelper.vibrateClick(activity) }
            .setNegativeButton(R.string.common_discard) { _, _ ->
                UiHelper.vibrateClick(activity)
                onDiscard.run()
            }
            .show()
    }

    @JvmStatic
    fun showUpdateRoutineOnFinishDialog(
        activity: Activity,
        onUpdateAndFinish: Runnable,
        onFinishOnly: Runnable
    ) {
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 18))
        }

        val tvMessage = TextView(activity).apply {
            setText(R.string.dialog_finish_workout_modified_message)
            setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray))
            textSize = 13.5f
            setPadding(0, 0, 0, dp(activity, 16))
        }
        content.addView(tvMessage)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_finish_workout_title)
            .setView(content)
            .create()

        val btnUpdateAndFinish = createDialogOptionButton(
            activity,
            activity.getString(R.string.btn_update_routine_and_finish),
            R.color.pastel_blue, R.color.bg_dark, true
        ).apply {
            setOnClickListener {
                UiHelper.vibrateSuccess(activity)
                dialog.dismiss()
                onUpdateAndFinish.run()
            }
        }

        val btnFinishOnly = createDialogOptionButton(
            activity,
            activity.getString(R.string.btn_finish_only),
            R.color.btn_secondary_bg, R.color.btn_secondary_text, false
        ).apply {
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            setOnClickListener {
                UiHelper.vibrateSuccess(activity)
                dialog.dismiss()
                onFinishOnly.run()
            }
        }

        val btnCancel = createDialogOptionButton(
            activity,
            activity.getString(R.string.common_cancel),
            R.color.surface_elevated, R.color.pastel_gray, false
        ).apply {
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                dialog.dismiss()
            }
        }

        content.addView(btnUpdateAndFinish)
        content.addView(btnFinishOnly)
        content.addView(btnCancel)

        dialog.show()
    }

    @JvmStatic
    fun showAddExerciseDialog(activity: Activity, onAdded: BiConsumer<String, String>) {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 6))
        }

        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            activity, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val etExercise = EditText(themedCtx).apply {
            setHint(R.string.hint_example_exercise)
            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
            setOnClickListener { UiHelper.vibrateClick(activity) }
        }

        val restInputRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(activity, 10), 0, 0) }
        }

        val etRest = EditText(themedCtx).apply {
            setHint(R.string.hint_rest_seconds)
            setText("1:30")
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
            keyListener = DigitsKeyListener.getInstance("0123456789:")
            filters = arrayOf(InputFilter.LengthFilter(5))
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, dp(activity, 8), 0)
            }
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
            setOnClickListener { UiHelper.vibrateClick(activity) }
        }

        val btnPickRest = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.workout_rest_picker_short_btn)
            textSize = 12f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(dp(activity, 10), 0, dp(activity, 10), 0)
            cornerRadius = dp(activity, 12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            contentDescription = activity.getString(R.string.workout_rest_picker_cd)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 44))
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                val curSec = WorkoutTimerController.parseRestToSeconds(etRest.text.toString(), 90)
                showRestDurationPickerDialog(activity, curSec) { pickedSec ->
                    etRest.setText(WorkoutTimerController.formatRestSecondsMmSs(pickedSec))
                }
            }
        }

        restInputRow.addView(etRest)
        restInputRow.addView(btnPickRest)

        var chosenPrimary: MuscleGroup? = null
        val chosenSecondary = mutableListOf<MuscleGroup>()
        var chosenEquipment = ""
        var chosenNotes = ""

        val tvMuscleStatus = TextView(activity).apply {
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            setLineSpacing(0f, 1.15f)
            setPadding(dp(activity, 2), dp(activity, 10), dp(activity, 2), dp(activity, 4))
            setText(R.string.custom_muscle_picker_auto_hint)
        }

        val btnPickMuscles = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.custom_muscle_picker_button)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(activity, 10)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.accent_analytics))
            setStrokeColorResource(R.color.accent_analytics)
            strokeWidth = dp(activity, 1)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 38))
        }

        fun refreshMuscleLabel() {
            val candidate = etExercise.text?.toString()?.trim() ?: ""
            val primary = chosenPrimary
            if (primary != null) {
                tvMuscleStatus.text = formatMuscleSummary(activity, primary, chosenSecondary)
                return
            }
            if (candidate.isEmpty()) {
                tvMuscleStatus.setText(R.string.custom_muscle_picker_auto_hint)
                return
            }
            val resolved = ExerciseMuscleResolver.resolve(activity, candidate)
            if (resolved != null) {
                tvMuscleStatus.text = formatMuscleSummary(activity, resolved.primary, resolved.secondary)
            } else {
                tvMuscleStatus.setText(R.string.custom_muscle_picker_unmapped_hint)
            }
        }

        etExercise.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshMuscleLabel()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        btnPickMuscles.setOnClickListener {
            UiHelper.vibrateClick(activity)
            val candidate = etExercise.text?.toString()?.trim() ?: ""
            val labelForPicker = candidate.ifEmpty { activity.getString(R.string.dialog_new_exercise_title) }
            CustomExerciseMusclePickerDialog.showFull(activity, labelForPicker) { primary, secondary, equipmentKey, notes ->
                chosenPrimary = primary
                chosenSecondary.clear()
                chosenSecondary.addAll(secondary)
                chosenEquipment = equipmentKey
                chosenNotes = notes
                refreshMuscleLabel()
            }
        }

        container.addView(etExercise)
        container.addView(restInputRow)
        container.addView(tvMuscleStatus)
        container.addView(btnPickMuscles)

        AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_new_exercise_title)
            .setView(container)
            .setPositiveButton(R.string.common_add) { _, _ ->
                UiHelper.vibrateSuccess(activity)
                val name = etExercise.text.toString().trim()
                val sec = WorkoutTimerController.parseRestToSeconds(etRest.text.toString(), 90)
                val formattedRest = WorkoutTimerController.formatRestSecondsMmSs(sec)
                if (name.isNotEmpty()) {
                    chosenPrimary?.let { primary ->
                        CustomExerciseMuscleStore.save(
                            activity, name, primary, chosenSecondary, chosenEquipment, chosenNotes
                        )
                    }
                    onAdded.accept(name, formattedRest)
                }
            }
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(activity) }
            .show()
    }

    private fun formatMuscleSummary(
        context: Context,
        primary: MuscleGroup,
        secondary: List<MuscleGroup>
    ): String {
        val sb = StringBuilder()
            .append(context.getString(R.string.custom_muscle_picker_selected_prefix))
            .append(" ")
            .append(context.getString(primary.labelRes))
        if (secondary.isNotEmpty()) {
            val secLabels = secondary.map { context.getString(it.labelRes) }
            sb.append("  ·  ").append(secLabels.joinToString(", "))
        }
        return sb.toString()
    }

    @JvmStatic
    fun showEditNameDialog(
        activity: Activity,
        title: String,
        currentName: String,
        onSave: Consumer<String>
    ) {
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            activity, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val input = EditText(themedCtx).apply {
            isSingleLine = true
            setText(currentName)
            setSelection(length())
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }
        val container = LinearLayout(activity).apply {
            setPadding(dp(activity, 24), dp(activity, 8), dp(activity, 24), dp(activity, 4))
            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            input.requestFocus()
            input.postDelayed({
                if (!activity.isFinishing && dialog.isShowing) {
                    val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
                }
            }, 150)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updatedName = input.text.toString().trim()
                if (updatedName.isEmpty()) {
                    input.error = activity.getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                onSave.accept(updatedName)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    @JvmStatic
    fun showRemoveExerciseDialog(activity: Activity, exerciseName: String, onConfirmed: Runnable) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_remove_exercise_title)
            .setMessage(activity.getString(R.string.dialog_remove_exercise_message, exerciseName))
            .setPositiveButton(R.string.common_remove) { _, _ ->
                UiHelper.vibrateSuccess(activity)
                onConfirmed.run()
            }
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(activity) }
            .show()
    }

    @JvmStatic
    fun showSetTypePickerDialog(
        activity: Activity,
        currentType: SetType,
        onSelected: Consumer<SetType>
    ) {
        val types = SetType.values()
        val labels = Array(types.size) { i -> activity.getString(types[i].labelRes) }
        val checkedIndex = types.indexOf(currentType).coerceAtLeast(0)
        AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_set_type_title)
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                UiHelper.vibrateClick(activity)
                onSelected.accept(types[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    @JvmStatic
    fun showEditOrDeleteCompletedSetDialog(
        activity: Activity,
        currentUnit: String,
        exerciseName: String,
        setNum: Int,
        initialWeight: String,
        initialReps: String,
        initialNotes: String,
        callback: CompletedSetEditCallback
    ) {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 6))
        }

        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            activity, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val editW = EditText(themedCtx).apply {
            setText(initialWeight)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = activity.getString(R.string.hint_weight_unit, currentUnit)
            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }

        val editR = EditText(themedCtx).apply {
            setText(initialReps)
            inputType = InputType.TYPE_CLASS_NUMBER
            setHint(R.string.hint_reps)
            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(activity, 10), 0, 0) }
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }

        val editNotes = EditText(themedCtx).apply {
            setText(initialNotes)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setHint(R.string.hint_set_notes)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(activity, 10), 0, 0) }
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }

        box.addView(editW)
        box.addView(editR)
        box.addView(editNotes)

        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.dialog_edit_set_title, setNum, exerciseName))
            .setView(box)
            .setPositiveButton(R.string.common_save) { _, _ ->
                val newW = editW.text.toString().trim().toDoubleOrNull()
                val newR = editR.text.toString().trim().toIntOrNull()
                if (newW != null && newR != null && newW > 0 && newR > 0) {
                    UiHelper.vibrateSuccess(activity)
                    callback.onSave(newW, newR, editNotes.text.toString().trim())
                }
            }
            .setNeutralButton(R.string.btn_delete_set) { _, _ ->
                UiHelper.vibrateSuccess(activity)
                callback.onDelete()
            }
            .setNegativeButton(R.string.common_close) { _, _ -> UiHelper.vibrateClick(activity) }
            .show()
    }

    @JvmStatic
    fun showTimerSoundOptionsDialog(
        activity: Activity,
        timerPreferences: SharedPreferences,
        ringTonePicker: ActivityResultLauncher<Intent>
    ) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_timer_sound_title)
            .setItems(
                arrayOf(
                    activity.getString(R.string.timer_sound_pick),
                    activity.getString(R.string.timer_sound_default_alarm),
                    activity.getString(R.string.timer_sound_silent_vibrate),
                    activity.getString(R.string.timer_sound_silent)
                )
            ) { _, selected ->
                val preferences = timerPreferences.edit()
                when (selected) {
                    0 -> {
                        val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                            .putExtra(
                                RingtoneManager.EXTRA_RINGTONE_TITLE,
                                activity.getString(R.string.timer_sound_picker_title)
                            )
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            .putExtra(
                                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            )
                        val savedTone = timerPreferences.getString("tone_uri", null)
                        if (savedTone != null) {
                            picker.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(savedTone))
                        }
                        ringTonePicker.launch(picker)
                    }
                    1 -> {
                        preferences.remove("tone_uri")
                            .putBoolean("silent", false)
                            .putBoolean("vibrate", false)
                            .apply()
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.timer_sound_default_selected),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    else -> {
                        preferences.putBoolean("silent", true)
                            .putBoolean("vibrate", selected == 2)
                            .apply()
                        Toast.makeText(
                            activity,
                            if (selected == 2) activity.getString(R.string.timer_sound_silent_vibrate_toast)
                            else activity.getString(R.string.timer_sound_silent_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton(R.string.common_close, null)
            .show()
    }

    @JvmStatic
    @JvmOverloads
    fun showPlateCalculatorDialog(
        activity: Activity,
        currentUnit: String,
        initialTargetWeight: Double,
        onUnitChanged: Consumer<String>? = null
    ) {
        var activeUnitCode = if (UnitConverter.UNIT_LB.equals(currentUnit, ignoreCase = true)) {
            UnitConverter.UNIT_LB
        } else {
            UnitConverter.UNIT_KG
        }
        var activeUnit = if (UnitConverter.UNIT_LB == activeUnitCode) {
            PlateCalculator.Unit.LB
        } else {
            PlateCalculator.Unit.KG
        }

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), dp(activity, 4))
        }
        val dialogScroll = ScrollView(activity).apply { addView(content) }

        val unitToggleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(activity, 8))
        }

        fun makeUnitPill(label: String): MaterialButton = MaterialButton(activity).apply {
            isAllCaps = false
            text = label
            textSize = 12f
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = dp(activity, 44)
            minHeight = 0
            setPadding(dp(activity, 12), 0, dp(activity, 12), 0)
            cornerRadius = dp(activity, 10)
        }

        val btnKg = makeUnitPill("kg").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32)
            ).apply { setMargins(0, 0, dp(activity, 6), 0) }
        }
        val btnLb = makeUnitPill("lb").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32)
            )
        }
        unitToggleRow.addView(btnKg)
        unitToggleRow.addView(btnLb)
        content.addView(unitToggleRow)

        fun styleUnitPills() {
            val isKg = UnitConverter.UNIT_KG == activeUnitCode
            stylePlateUnitPill(activity, btnKg, isKg)
            stylePlateUnitPill(activity, btnLb, !isKg)
        }
        styleUnitPills()

        val targetLabel = createPlateLabel(
            activity, activity.getString(R.string.plate_calc_target_weight, activeUnit.label)
        )
        content.addView(targetLabel)
        val targetInput = createPlateInput(activity, initialTargetWeight)
        content.addView(targetInput)

        val quickAdjustments = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(activity, 6), 0, dp(activity, 10))
        }
        for (adjustment in doubleArrayOf(-10.0, -5.0, -2.5, 2.5, 5.0, 10.0)) {
            val button = MaterialButton(activity).apply {
                text = (if (adjustment > 0) "+" else "") + formatPlateWeight(adjustment)
                textSize = 10f
                minWidth = 0
                minHeight = 0
                setPadding(dp(activity, 2), 0, dp(activity, 2), 0)
                backgroundTintList = ContextCompat.getColorStateList(activity, R.color.surface_elevated)
                setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray))
                layoutParams = LinearLayout.LayoutParams(0, dp(activity, 38), 1f).apply {
                    setMargins(dp(activity, 2), 0, dp(activity, 2), 0)
                }
                setOnClickListener {
                    val target = parsePlateInput(targetInput, 0.0)
                    targetInput.setText(formatPlateWeight(max(0.0, target + adjustment)))
                    targetInput.setSelection(targetInput.length())
                }
            }
            quickAdjustments.addView(button)
        }
        content.addView(quickAdjustments)

        val barLabel = createPlateLabel(
            activity, activity.getString(R.string.plate_calc_bar_weight, activeUnit.label)
        )
        content.addView(barLabel)
        val barInput = createPlateInput(activity, activeUnit.defaultBarWeight)
        content.addView(barInput)

        val combinationLabel = createPlateLabel(
            activity, activity.getString(R.string.plate_calc_per_side)
        ).apply {
            setPadding(0, dp(activity, 14), 0, dp(activity, 4))
        }
        content.addView(combinationLabel)

        val plateDisplay = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        content.addView(plateDisplay)

        val achievedText = createPlateLabel(activity, "").apply {
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(activity, R.color.pastel_blue))
            setPadding(0, dp(activity, 12), 0, dp(activity, 2))
        }
        content.addView(achievedText)

        val residualText = createPlateLabel(activity, "").apply { textSize = 12f }
        content.addView(residualText)

        fun updateResult() {
            val unit = activeUnit
            try {
                val target = targetInput.text.toString().trim().toDouble()
                val bar = barInput.text.toString().trim().toDouble()
                val result = PlateCalculator.calculate(target, bar, unit)
                plateDisplay.removeAllViews()
                if (result.platesPerSide.isEmpty()) {
                    val noPlates = createPlateLabel(
                        activity, activity.getString(R.string.plate_calc_bar_only)
                    ).apply {
                        setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray))
                    }
                    plateDisplay.addView(noPlates)
                } else {
                    for (plate in result.platesPerSide) {
                        val plateView = createPlateLabel(
                            activity,
                            "●  ${formatPlateWeight(plate.weight)} ${unit.label}  ×  ${plate.count}"
                        ).apply {
                            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
                            setPadding(dp(activity, 10), dp(activity, 7), dp(activity, 10), dp(activity, 7))
                            background = GradientDrawable().apply {
                                setColor(ContextCompat.getColor(activity, R.color.surface_elevated))
                                cornerRadius = dp(activity, 8).toFloat()
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { setMargins(0, dp(activity, 3), 0, dp(activity, 3)) }
                        }
                        plateDisplay.addView(plateView)
                    }
                }

                achievedText.text = activity.getString(
                    R.string.plate_calc_achieved, formatPlateWeight(result.achievedWeight), unit.label
                )
                when {
                    !result.hasResidual() -> {
                        residualText.setText(R.string.plate_calc_no_residual)
                        residualText.setTextColor(ContextCompat.getColor(activity, R.color.positive_gain))
                    }
                    result.residualWeight < 0 -> {
                        residualText.text = activity.getString(
                            R.string.plate_calc_bar_exceeds,
                            formatPlateWeight(abs(result.residualWeight)),
                            unit.label
                        )
                        residualText.setTextColor(ContextCompat.getColor(activity, R.color.negative_drop))
                    }
                    else -> {
                        residualText.text = activity.getString(
                            R.string.plate_calc_residual,
                            formatPlateWeight(result.residualWeight),
                            unit.label
                        )
                        residualText.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray))
                    }
                }
            } catch (_: IllegalArgumentException) {
                plateDisplay.removeAllViews()
                achievedText.setText(R.string.plate_calc_invalid)
                residualText.text = ""
            }
        }

        fun switchPlateUnit(targetCode: String) {
            if (targetCode == activeUnitCode) return
            UiHelper.vibrateClick(activity)
            val oldCode = activeUnitCode
            val oldUnit = activeUnit
            val newUnit = if (UnitConverter.UNIT_LB == targetCode) {
                PlateCalculator.Unit.LB
            } else {
                PlateCalculator.Unit.KG
            }

            activeUnitCode = targetCode
            activeUnit = newUnit
            UnitConverter.setPreferredUnit(activity, targetCode)

            val currentTarget = parsePlateInput(targetInput, 0.0)
            if (currentTarget > 0.0) {
                val convertedTarget = UnitConverter.fromStorageKg(
                    UnitConverter.toStorageKg(currentTarget, oldCode), targetCode
                )
                targetInput.setText(formatPlateWeight(convertedTarget))
            }
            val currentBar = parsePlateInput(barInput, oldUnit.defaultBarWeight)
            if (abs(currentBar - oldUnit.defaultBarWeight) < 0.05) {
                barInput.setText(formatPlateWeight(newUnit.defaultBarWeight))
            } else if (currentBar > 0.0) {
                val convertedBar = UnitConverter.fromStorageKg(
                    UnitConverter.toStorageKg(currentBar, oldCode), targetCode
                )
                barInput.setText(formatPlateWeight(convertedBar))
            }

            targetLabel.text = activity.getString(R.string.plate_calc_target_weight, newUnit.label)
            barLabel.text = activity.getString(R.string.plate_calc_bar_weight, newUnit.label)
            styleUnitPills()
            updateResult()
            onUnitChanged?.accept(targetCode)
        }
        btnKg.setOnClickListener { switchPlateUnit(UnitConverter.UNIT_KG) }
        btnLb.setOnClickListener { switchPlateUnit(UnitConverter.UNIT_LB) }

        val resultWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateResult()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        targetInput.addTextChangedListener(resultWatcher)
        barInput.addTextChangedListener(resultWatcher)
        updateResult()

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.plate_calc_title)
            .setView(dialogScroll)
            .setNegativeButton(R.string.common_close) { _, _ -> UiHelper.vibrateClick(activity) }
            .setPositiveButton(R.string.common_done, null)
            .create()
        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun stylePlateUnitPill(activity: Activity, pill: MaterialButton, active: Boolean) {
        if (active) {
            pill.typeface = Typeface.DEFAULT_BOLD
            pill.backgroundTintList = ContextCompat.getColorStateList(activity, R.color.pastel_blue)
            pill.setTextColor(ContextCompat.getColor(activity, R.color.bg_dark))
            pill.strokeWidth = 0
        } else {
            pill.typeface = Typeface.DEFAULT
            pill.backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            pill.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            pill.setStrokeColorResource(R.color.btn_secondary_stroke)
            pill.strokeWidth = dp(activity, 1)
        }
    }

    private fun createDialogOptionButton(
        activity: Activity,
        label: String,
        bgColorRes: Int,
        textColorRes: Int,
        bold: Boolean
    ): MaterialButton = MaterialButton(activity).apply {
        isAllCaps = false
        text = label
        textSize = 14f
        if (bold) setTypeface(typeface, Typeface.BOLD)
        cornerRadius = dp(activity, 12)
        insetTop = 0
        insetBottom = 0
        backgroundTintList = ContextCompat.getColorStateList(activity, bgColorRes)
        setTextColor(ContextCompat.getColor(activity, textColorRes))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 44)
        ).apply { setMargins(0, 0, 0, dp(activity, 8)) }
    }

    private fun createPlateLabel(activity: Activity, text: String): TextView =
        TextView(activity).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray))
            textSize = 12f
        }

    private fun createPlateInput(activity: Activity, value: Double): EditText {
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            activity, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        return EditText(themedCtx).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(formatPlateWeight(value))
            setTextColor(ContextCompat.getColor(activity, R.color.text_white))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), 0, dp(activity, 12), 0)
            setSelectAllOnFocus(true)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 46))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }
    }

    private fun parsePlateInput(input: EditText, fallback: Double): Double =
        input.text.toString().trim().toDoubleOrNull() ?: fallback

    private fun formatPlateWeight(weight: Double): String = String.format(Locale.US, "%.2f", weight)

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
