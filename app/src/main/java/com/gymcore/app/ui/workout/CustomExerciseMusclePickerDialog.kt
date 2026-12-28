package com.gymcore.app.ui.workout

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.gymcore.app.R
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.utils.UiHelper
import java.util.EnumSet
import kotlin.math.roundToInt

/**
 * Reusable modal picker allowing the user to define full details for a custom exercise:
 * equipment/type, optional execution note, normalized primary [MuscleGroup],
 * and optional secondary [MuscleGroup]s (auto-excluding the primary).
 */
object CustomExerciseMusclePickerDialog {

    fun interface Callback {
        fun onAssigned(primary: MuscleGroup, secondary: List<MuscleGroup>)
    }

    fun interface FullCallback {
        fun onAssigned(
            primary: MuscleGroup,
            secondary: List<MuscleGroup>,
            equipmentKey: String,
            notes: String
        )
    }

    private val EQUIPMENT_KEYS = arrayOf(
        "BARBELL", "DUMBBELL", "CABLE", "MACHINE", "BODYWEIGHT", "OTHER"
    )

    private val EQUIPMENT_LABEL_RES = intArrayOf(
        R.string.custom_equip_barbell,
        R.string.custom_equip_dumbbell,
        R.string.custom_equip_cable,
        R.string.custom_equip_machine,
        R.string.custom_equip_bodyweight,
        R.string.custom_equip_other
    )

    @JvmStatic
    fun show(context: Context, exerciseName: String, callback: Callback?) {
        showFull(context, exerciseName) { primary, secondary, _, _ ->
            callback?.onAssigned(primary, secondary)
        }
    }

    @JvmStatic
    fun showFull(context: Context, exerciseName: String, callback: FullCallback?) {
        val stored = CustomExerciseMuscleStore.get(context, exerciseName)
        val existing = ExerciseMuscleResolver.resolve(context, exerciseName)

        var selectedPrimary = stored?.primary ?: existing?.primary ?: MuscleGroup.CHEST
        val selectedSecondary = EnumSet.noneOf(MuscleGroup::class.java)
        if (stored != null) {
            selectedSecondary.addAll(stored.secondary)
        } else if (existing != null) {
            selectedSecondary.addAll(existing.secondary)
        }
        selectedSecondary.remove(selectedPrimary)

        var selectedEquipment = stored?.equipmentKey ?: ""

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 8))
        }
        scroll.addView(root)

        val tvSubtitle = TextView(context).apply {
            text = context.getString(R.string.custom_muscle_picker_subtitle, exerciseName)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 13f
            setLineSpacing(0f, 1.15f)
            setPadding(0, 0, 0, dp(context, 12))
        }
        root.addView(tvSubtitle)

        // Equipment / category chips
        root.addView(
            createSectionHeader(context, context.getString(R.string.custom_exercise_equipment_header))
        )

        val chipGroupEquip = ChipGroup(context).apply {
            isSingleSelection = true
            chipSpacingHorizontal = dp(context, 6)
            chipSpacingVertical = dp(context, 4)
            setPadding(0, 0, 0, dp(context, 12))
        }
        for (i in EQUIPMENT_KEYS.indices) {
            val equipKey = EQUIPMENT_KEYS[i]
            val chip = Chip(context).apply {
                setText(EQUIPMENT_LABEL_RES[i])
                isCheckable = true
                isChecked = equipKey == selectedEquipment
                textSize = 12f
                setOnClickListener {
                    UiHelper.vibrateClick(context)
                    selectedEquipment = if (isChecked) equipKey else ""
                }
            }
            chipGroupEquip.addView(chip)
        }
        root.addView(chipGroupEquip)

        // Optional execution note / description
        root.addView(
            createSectionHeader(context, context.getString(R.string.custom_exercise_notes_header))
        )

        val themedNotesCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_AnalyticsInputs
        )
        val etNotes = EditText(themedNotesCtx).apply {
            setHint(R.string.custom_exercise_notes_hint)
            setText(stored?.notes ?: "")
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 3
            minLines = 2
            gravity = Gravity.TOP or Gravity.START
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(context, 14))
            }
            UiHelper.applyModuleEditTextTint(this, R.color.accent_analytics, R.drawable.cursor_analytics)
        }
        root.addView(etNotes)

        // Primary muscle section
        root.addView(
            createSectionHeader(context, context.getString(R.string.custom_muscle_picker_primary_header))
        )

        val radioButtons = mutableListOf<RadioButton>()
        val checkBoxes = mutableListOf<CheckBox>()
        val allGroups = MuscleGroup.values()

        val primaryList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
        }
        root.addView(primaryList)

        // Secondary muscles section
        val lblSecondary = createSectionHeader(
            context,
            context.getString(R.string.custom_muscle_picker_secondary_header)
        ).apply {
            setPadding(0, dp(context, 14), 0, dp(context, 6))
        }
        root.addView(lblSecondary)

        val secondaryList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
        }
        root.addView(secondaryList)

        fun syncUi() {
            for (i in allGroups.indices) {
                val g = allGroups[i]
                val isPrimary = g == selectedPrimary
                radioButtons[i].isChecked = isPrimary
                val cb = checkBoxes[i]
                cb.isEnabled = !isPrimary
                cb.alpha = if (isPrimary) 0.38f else 1f
                if (isPrimary) {
                    selectedSecondary.remove(g)
                }
                cb.isChecked = !isPrimary && selectedSecondary.contains(g)
            }
        }

        for (group in allGroups) {
            val rb = RadioButton(context).apply {
                setText(group.labelRes)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 13.5f
                minHeight = dp(context, 38)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener {
                    UiHelper.vibrateClick(context)
                    selectedPrimary = group
                    syncUi()
                }
            }
            radioButtons.add(rb)
            primaryList.addView(rb)

            val cb = CheckBox(context).apply {
                setText(group.labelRes)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 13.5f
                minHeight = dp(context, 38)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener {
                    UiHelper.vibrateClick(context)
                    if (isChecked) {
                        selectedSecondary.add(group)
                    } else {
                        selectedSecondary.remove(group)
                    }
                }
            }
            checkBoxes.add(cb)
            secondaryList.addView(cb)
        }
        syncUi()

        AlertDialog.Builder(context)
            .setTitle(R.string.custom_muscle_picker_title)
            .setView(scroll)
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
            .setPositiveButton(R.string.common_save) { _, _ ->
                UiHelper.vibrateSuccess(context)
                val secList = ArrayList(selectedSecondary)
                val equip = selectedEquipment.trim()
                val notes = etNotes.text?.toString()?.trim() ?: ""
                CustomExerciseMuscleStore.save(
                    context, exerciseName, selectedPrimary, secList, equip, notes
                )
                callback?.onAssigned(selectedPrimary, secList, equip, notes)
            }
            .show()
    }

    private fun createSectionHeader(context: Context, title: String): TextView =
        TextView(context).apply {
            text = title
            setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(context, 6))
        }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
