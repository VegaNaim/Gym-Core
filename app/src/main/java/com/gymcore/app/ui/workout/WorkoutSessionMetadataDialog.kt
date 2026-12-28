package com.gymcore.app.ui.workout

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.util.DateTimeFormatHelper
import kotlin.math.roundToInt

/** Dialog to edit an active session's name, category and date/time. */
object WorkoutSessionMetadataDialog {

    fun interface Callback {
        fun onSaved(name: String, categoryStorageValue: String, startTimestamp: Long)
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).roundToInt()

    @JvmStatic
    fun show(
        activity: Activity,
        currentName: String,
        currentCategory: String?,
        currentTimestamp: Long,
        callback: Callback
    ) {
        val scroll = ScrollView(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8))
        }
        scroll.addView(root)

        var selectedCat = RoutineCategory.fromRaw(currentCategory)
        var pickedTs = if (currentTimestamp > 0) currentTimestamp else System.currentTimeMillis()

        val lblName = TextView(activity).apply {
            setText(R.string.common_name)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            setPadding(0, 0, 0, dp(activity, 4))
        }
        root.addView(lblName)

        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            activity, R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val etName = EditText(themedCtx).apply {
            isSingleLine = true
            setText(currentName)
            setSelection(length())
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            background = ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            com.gymcore.app.utils.UiHelper.applyModuleEditTextTint(
                this, R.color.accent_workout, R.drawable.cursor_workout
            )
        }
        root.addView(
            etName,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val lblCat = TextView(activity).apply {
            setText(R.string.routine_category_label)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            setPadding(0, dp(activity, 12), 0, dp(activity, 6))
        }
        root.addView(lblCat)

        val catScroll = HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
        val catPills = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        catScroll.addView(catPills)
        root.addView(catScroll)

        lateinit var renderCats: () -> Unit
        renderCats = {
            catPills.removeAllViews()
            for (cat in RoutineCategory.selectableCategories()) {
                val active = selectedCat == cat
                val pill = MaterialButton(activity).apply {
                    isAllCaps = false
                    setText(cat.labelRes)
                    textSize = 12f
                    isSingleLine = true
                    insetTop = 0
                    insetBottom = 0
                    minWidth = 0
                    setPadding(dp(activity, 10), 0, dp(activity, 10), 0)
                    cornerRadius = dp(activity, 10)
                    if (active) {
                        setTypeface(typeface, Typeface.BOLD)
                        backgroundTintList = ContextCompat.getColorStateList(activity, R.color.pastel_blue)
                        setTextColor(ContextCompat.getColor(activity, R.color.bg_dark))
                        strokeWidth = 0
                    } else {
                        backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
                        setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
                        setStrokeColorResource(R.color.btn_secondary_stroke)
                        strokeWidth = dp(activity, 1)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32)
                    ).apply { setMargins(0, 0, dp(activity, 6), 0) }
                    setOnClickListener {
                        selectedCat = if (selectedCat == cat) RoutineCategory.NONE else cat
                        renderCats()
                    }
                }
                catPills.addView(pill)
            }
        }
        renderCats()

        val lblDate = TextView(activity).apply {
            setText(R.string.datetime_label)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
            setPadding(0, dp(activity, 12), 0, dp(activity, 6))
        }
        root.addView(lblDate)

        val dtRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val btnDate = MaterialButton(activity).apply {
            isAllCaps = false
            text = DateTimeFormatHelper.formatDateOnly(pickedTs)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(activity, 10)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            layoutParams = LinearLayout.LayoutParams(0, dp(activity, 36), 1.3f).apply {
                setMargins(0, 0, dp(activity, 6), 0)
            }
        }
        val btnTime = MaterialButton(activity).apply {
            isAllCaps = false
            text = DateTimeFormatHelper.formatTimeOnly(pickedTs)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(activity, 10)
            backgroundTintList = ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(activity, 1)
            layoutParams = LinearLayout.LayoutParams(0, dp(activity, 36), 0.8f)
        }

        btnDate.setOnClickListener {
            DateTimeFormatHelper.showDatePicker(activity, pickedTs) { updated ->
                pickedTs = updated
                btnDate.text = DateTimeFormatHelper.formatDateOnly(updated)
            }
        }
        btnTime.setOnClickListener {
            DateTimeFormatHelper.showTimePicker(activity, pickedTs) { updated ->
                pickedTs = updated
                btnTime.text = DateTimeFormatHelper.formatTimeOnly(updated)
            }
        }

        dtRow.addView(btnDate)
        dtRow.addView(btnTime)
        root.addView(dtRow)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.dialog_edit_session_title)
            .setView(scroll)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updatedName = etName.text.toString().trim()
                if (updatedName.isEmpty()) {
                    etName.error = activity.getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                callback.onSaved(updatedName, selectedCat.storageValue, pickedTs)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
