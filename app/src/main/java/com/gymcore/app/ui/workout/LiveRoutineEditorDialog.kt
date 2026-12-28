package com.gymcore.app.ui.workout

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.UiHelper
import kotlin.math.roundToInt

/**
 * Live routine editor shown during an active workout session.
 * Mirrors the UX of "Editar rutina" in WorkoutFragment (rename session & exercises, reorder ↑/↓,
 * add and remove exercises) while preserving stable `blockId`s so neither registered sets
 * nor typed unmarked values are lost, and requiring explicit confirmation before removing any
 * exercise that already has completed sets.
 */
object LiveRoutineEditorDialog {

    fun interface Callback {
        fun onSaved(
            updatedSessionName: String,
            items: List<ActiveWorkoutDraftStore.LiveEditItem>
        )
    }

    private class EditableRow(
        val blockId: String?,
        val restSeconds: Int,
        val completedSetsCount: Int,
        val rowView: LinearLayout,
        val input: EditText
    )

    @JvmStatic
    fun show(
        activity: Activity,
        currentSessionName: String,
        currentExercises: List<ActiveWorkoutDraftStore.ExerciseDraft>,
        callback: Callback
    ) {
        val scrollView = ScrollView(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8))
        }
        scrollView.addView(root)

        val lblName = TextView(activity).apply {
            setText(R.string.label_routine_name)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            setPadding(0, 0, 0, dp(activity, 4))
        }
        root.addView(lblName)

        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            activity, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val etSessionName = EditText(themedCtx).apply {
            isSingleLine = true
            setText(currentSessionName)
            setSelection(length())
            setHint(R.string.label_routine_name)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }
        root.addView(
            etSessionName,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val lblExercises = TextView(activity).apply {
            setText(R.string.label_routine_exercises_reorder)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            setPadding(0, dp(activity, 12), 0, dp(activity, 6))
        }
        root.addView(lblExercises)

        val exercisesListContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        UiHelper.enableSmoothLayoutTransitions(exercisesListContainer)
        root.addView(exercisesListContainer)

        val rows = mutableListOf<EditableRow>()

        fun refreshOrderControls() {
            val count = exercisesListContainer.childCount
            for (i in 0 until count) {
                val row = exercisesListContainer.getChildAt(i) as LinearLayout
                row.findViewWithTag<Button?>("btn_up")?.apply {
                    isEnabled = i > 0
                    alpha = if (i > 0) 1f else 0.35f
                }
                row.findViewWithTag<Button?>("btn_down")?.apply {
                    isEnabled = i < count - 1
                    alpha = if (i < count - 1) 1f else 0.35f
                }
            }
        }

        fun addRow(blockId: String?, initialName: String, restSeconds: Int, completedCount: Int) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(activity, 8))
                }
            }

            val etExercise = EditText(themedCtx).apply {
                isSingleLine = false
                setHorizontallyScrolling(false)
                maxLines = 2
                setText(initialName)
                setHint(R.string.hint_exercise_name)
                setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
                textSize = 13.5f
                background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
                setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
                minHeight = dp(activity, 40)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply {
                    setMargins(0, 0, dp(activity, 6), 0)
                }
                UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
            }

            val editableRow = EditableRow(blockId, restSeconds, completedCount, row, etExercise)
            rows.add(editableRow)

            val btnUp = createSmallIconButton(
                activity, "↑", R.color.btn_secondary_bg, R.color.btn_secondary_text
            ).apply {
                tag = "btn_up"
                setOnClickListener {
                    UiHelper.vibrateClick(activity)
                    val idx = exercisesListContainer.indexOfChild(row)
                    if (idx > 0) {
                        exercisesListContainer.removeViewAt(idx)
                        exercisesListContainer.addView(row, idx - 1)
                        val moved = rows.removeAt(idx)
                        rows.add(idx - 1, moved)
                        refreshOrderControls()
                    }
                }
            }

            val btnDown = createSmallIconButton(
                activity, "↓", R.color.btn_secondary_bg, R.color.btn_secondary_text
            ).apply {
                tag = "btn_down"
                setOnClickListener {
                    UiHelper.vibrateClick(activity)
                    val idx = exercisesListContainer.indexOfChild(row)
                    if (idx >= 0 && idx < exercisesListContainer.childCount - 1) {
                        exercisesListContainer.removeViewAt(idx)
                        exercisesListContainer.addView(row, idx + 1)
                        val moved = rows.removeAt(idx)
                        rows.add(idx + 1, moved)
                        refreshOrderControls()
                    }
                }
            }

            val btnRemove = createSmallIconButton(
                activity, "✕", R.color.surface_elevated, R.color.negative_drop
            ).apply {
                setOnClickListener {
                    UiHelper.vibrateClick(activity)
                    val performRemoval = {
                        val idx = exercisesListContainer.indexOfChild(row)
                        if (idx >= 0) {
                            exercisesListContainer.removeViewAt(idx)
                            rows.removeAt(idx)
                            refreshOrderControls()
                        }
                    }
                    if (editableRow.completedSetsCount > 0) {
                        val display = etExercise.text.toString().trim().ifEmpty { initialName }
                        AlertDialog.Builder(activity)
                            .setTitle(R.string.workout_live_edit_remove_logged_title)
                            .setMessage(
                                activity.getString(
                                    R.string.workout_live_edit_remove_logged_msg,
                                    display,
                                    editableRow.completedSetsCount
                                )
                            )
                            .setPositiveButton(R.string.common_remove) { _, _ ->
                                UiHelper.vibrateSuccess(activity)
                                performRemoval()
                            }
                            .setNegativeButton(R.string.common_cancel) { _, _ ->
                                UiHelper.vibrateClick(activity)
                            }
                            .show()
                    } else {
                        performRemoval()
                    }
                }
            }

            row.addView(etExercise)
            row.addView(btnUp)
            row.addView(btnDown)
            row.addView(btnRemove)
            exercisesListContainer.addView(row)
            refreshOrderControls()
        }

        for (ex in currentExercises) {
            addRow(ex.blockId, ex.name, ex.restSeconds, ex.countCompletedSets())
        }

        val addNewRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(activity, 4), 0, 0)
            }
        }

        val etNewExercise = EditText(themedCtx).apply {
            isSingleLine = true
            setHint(R.string.hint_new_exercise)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted))
            textSize = 13.5f
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8))
            layoutParams = LinearLayout.LayoutParams(0, dp(activity, 40), 1f).apply {
                setMargins(0, 0, dp(activity, 6), 0)
            }
            UiHelper.applyModuleEditTextTint(this, R.color.accent_workout, R.drawable.cursor_workout)
        }

        val btnAddEx = MaterialButton(activity).apply {
            isAllCaps = false
            setText(R.string.btn_add_exercise_short)
            textSize = 12f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            setPadding(dp(activity, 12), 0, dp(activity, 12), 0)
            cornerRadius = dp(activity, 12)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(activity, 40)
            )
            setOnClickListener {
                UiHelper.vibrateClick(activity)
                val candidate = etNewExercise.text.toString().trim()
                if (candidate.isEmpty()) {
                    etNewExercise.error = activity.getString(R.string.error_enter_exercise)
                    return@setOnClickListener
                }
                addRow(null, candidate, 90, 0)
                etNewExercise.setText("")
                etNewExercise.error = null
            }
        }

        addNewRow.addView(etNewExercise)
        addNewRow.addView(btnAddEx)
        root.addView(addNewRow)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.workout_live_edit_title)
            .setView(scrollView)
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(activity) }
            .setPositiveButton(R.string.common_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updatedName = etSessionName.text.toString().trim()
                if (updatedName.isEmpty()) {
                    etSessionName.error = activity.getString(R.string.error_enter_name)
                    return@setOnClickListener
                }

                val result = mutableListOf<ActiveWorkoutDraftStore.LiveEditItem>()
                for (row in rows) {
                    val clean = row.input.text.toString().trim()
                    if (clean.isEmpty()) {
                        if (row.completedSetsCount > 0) {
                            row.input.error = activity.getString(R.string.error_enter_exercise)
                            row.input.requestFocus()
                            return@setOnClickListener
                        }
                        continue
                    }
                    result.add(ActiveWorkoutDraftStore.LiveEditItem(row.blockId, clean, row.restSeconds))
                }

                val pendingNew = etNewExercise.text.toString().trim()
                if (pendingNew.isNotEmpty()) {
                    result.add(ActiveWorkoutDraftStore.LiveEditItem(null, pendingNew, 90))
                }

                UiHelper.vibrateSuccess(activity)
                dialog.dismiss()
                callback.onSaved(updatedName, result)
            }
        }

        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun createSmallIconButton(
        context: Context,
        label: String,
        bgColorRes: Int,
        textColorRes: Int
    ): MaterialButton = MaterialButton(context).apply {
        isAllCaps = false
        text = label
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        insetTop = 0
        insetBottom = 0
        minWidth = 0
        minHeight = 0
        setPadding(0, 0, 0, 0)
        cornerRadius = dp(context, 10)
        backgroundTintList = ContextCompat.getColorStateList(context, bgColorRes)
        setTextColor(ContextCompat.getColor(context, textColorRes))
        setStrokeColorResource(R.color.btn_secondary_stroke)
        strokeWidth = dp(context, 1)
        layoutParams = LinearLayout.LayoutParams(dp(context, 32), dp(context, 32)).apply {
            setMargins(0, 0, dp(context, 4), 0)
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
