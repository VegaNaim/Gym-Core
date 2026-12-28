package com.gymcore.app.ui.analytics

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.util.AnthropometricProfileStore
import com.gymcore.app.util.AnthropometricProfileStore.Gender
import com.gymcore.app.util.BodyFatCalculator
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Scrollable dialog for creating, editing, or deleting a [BodyMeasurementEntity].
 *
 * Features:
 * - Bilateral left/right inputs (arms, forearms, thighs, calves) + neck, waist, chest, hip, weight.
 * - Inline editable anthropometric profile (gender, height in cm or ft/in, age) persisted via
 *   [AnthropometricProfileStore].
 * - Live dual body-fat calculation preview using both U.S. Navy SEAL (log10) and Classical
 *   Deurenberg (BMI) equations, plus optional manual body-fat % entry.
 * - Live KG/LB and CM/IN unit awareness with seamless unit conversion.
 */
object BodyMeasurementEditorDialog {

    interface Callback {
        fun onSave(input: GymRepository.BodyMeasurementInput)
        fun onDelete(id: Long)
    }

    private data class ParsedDouble(val value: Double?, val invalid: Boolean)

    @JvmStatic
    @JvmOverloads
    fun show(
        context: Context,
        existing: BodyMeasurementEntity?,
        weightUnit: String,
        initialLengthUnit: String,
        onLengthUnitToggled: Runnable?,
        callback: Callback,
        previous: BodyMeasurementEntity? = null
    ) {
        var activeWeightUnit = weightUnit
        var activeLengthUnit = initialLengthUnit
        var epochHolder = if (existing != null && existing.dateEpochMillis > 0L) {
            existing.dateEpochMillis
        } else {
            System.currentTimeMillis()
        }

        val savedProfile = AnthropometricProfileStore.load(context)
        var activeGender = savedProfile.gender

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 10))
        }
        scroll.addView(root)

        val tvHint = TextView(context).apply {
            setText(R.string.body_measurements_optional_hint)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12.5f
            setLineSpacing(0f, 1.15f)
            setPadding(0, 0, 0, dp(context, 12))
        }
        root.addView(tvHint)

        // 1. Date, Time & Length Unit toggle row
        root.addView(createLabel(context, context.getString(R.string.datetime_label)))

        val dtRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(context, 4), 0, dp(context, 12))
            }
        }

        val btnDate = createSecondaryPill(context, DateTimeFormatHelper.formatDateOnly(epochHolder)).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 40), 1.3f).apply {
                setMargins(0, 0, dp(context, 6), 0)
            }
        }

        val btnTime = createSecondaryPill(context, DateTimeFormatHelper.formatTimeOnly(epochHolder)).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 40), 0.8f).apply {
                setMargins(0, 0, dp(context, 6), 0)
            }
        }

        val btnLengthUnit = createSecondaryPill(context, activeLengthUnit.lowercase(Locale.US)).apply {
            setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            setStrokeColorResource(R.color.accent_analytics)
            layoutParams = LinearLayout.LayoutParams(dp(context, 54), dp(context, 40))
        }

        btnDate.setOnClickListener {
            UiHelper.vibrateClick(context)
            DateTimeFormatHelper.showDatePicker(
                context, epochHolder, com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
            ) { updated ->
                epochHolder = updated
                btnDate.text = DateTimeFormatHelper.formatDateOnly(updated)
            }
        }
        btnTime.setOnClickListener {
            UiHelper.vibrateClick(context)
            DateTimeFormatHelper.showTimePicker(
                context, epochHolder, com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
            ) { updated ->
                epochHolder = updated
                btnTime.text = DateTimeFormatHelper.formatTimeOnly(updated)
            }
        }

        dtRow.addView(btnDate)
        dtRow.addView(btnTime)
        dtRow.addView(btnLengthUnit)
        root.addView(dtRow)

        // 2. Editable Anthropometric Profile card (Gender, Height cm or ft+in, Age)
        val profileCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(context, 12))
            }
        }

        val tvProfileTitle = TextView(context).apply {
            setText(R.string.anthro_profile_title)
            setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(context, 6))
        }
        profileCard.addView(tvProfileTitle)

        // Gender pills
        val genderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(context, 8))
            }
        }

        val btnMale = createSecondaryPill(context, context.getString(R.string.anthro_gender_male)).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 36), 1f).apply {
                setMargins(0, 0, dp(context, 6), 0)
            }
        }
        val btnFemale = createSecondaryPill(context, context.getString(R.string.anthro_gender_female)).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 36), 1f)
        }
        genderRow.addView(btnMale)
        genderRow.addView(btnFemale)
        profileCard.addView(genderRow)

        // Height (cm OR ft/in) + Age row
        val initialImperial = UnitConverter.UNIT_IN == activeLengthUnit
        val lblHeight = createLabel(
            context,
            context.getString(if (initialImperial) R.string.anthro_height_ft_in else R.string.anthro_height_cm)
        )
        val etHeightCm = createDecimalInput(
            context,
            if (savedProfile.hasValidHeight()) formatOneDecimal(savedProfile.heightCm) else ""
        )

        val heightImperialRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val etHeightFt = createIntegerInput(
            context,
            if (savedProfile.hasValidHeight()) AnthropometricProfileStore.cmToWholeFeet(savedProfile.heightCm).toString() else ""
        ).apply {
            hint = ""
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 42), 1f).apply {
                setMargins(0, 0, dp(context, 4), 0)
            }
        }
        val etHeightIn = createDecimalInput(
            context,
            if (savedProfile.hasValidHeight()) formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(savedProfile.heightCm)) else ""
        ).apply {
            hint = ""
            layoutParams = LinearLayout.LayoutParams(0, dp(context, 42), 1f)
        }
        heightImperialRow.addView(etHeightFt)
        heightImperialRow.addView(etHeightIn)

        etHeightCm.visibility = if (initialImperial) View.GONE else View.VISIBLE
        heightImperialRow.visibility = if (initialImperial) View.VISIBLE else View.GONE

        val lblAge = createLabel(context, context.getString(R.string.anthro_age_years))
        val etAge = createIntegerInput(
            context,
            if (savedProfile.hasValidAge()) savedProfile.ageYears.toString() else ""
        )

        val heightAgeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val leftHeightCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                setMargins(0, 0, dp(context, 6), 0)
            }
            addView(lblHeight)
            addView(etHeightCm)
            addView(heightImperialRow)
        }
        val rightAgeCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
            addView(lblAge)
            addView(etAge)
        }
        heightAgeRow.addView(leftHeightCol)
        heightAgeRow.addView(rightAgeCol)
        profileCard.addView(heightAgeRow)
        root.addView(profileCard)

        // 3. Core measurements
        val wSuffix = if (UnitConverter.UNIT_LB == activeWeightUnit) "lb" else "kg"
        val lSuffix = if (UnitConverter.UNIT_IN == activeLengthUnit) "in" else "cm"

        val lblWeight = createLabel(context, context.getString(R.string.body_measurements_field_weight, wSuffix))
        val btnWeightKg = createSecondaryPill(context, "kg").apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 42), dp(context, 28)).apply {
                setMargins(0, 0, dp(context, 4), 0)
            }
            textSize = 11.5f
        }
        val btnWeightLb = createSecondaryPill(context, "lb").apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 42), dp(context, 28))
            textSize = 11.5f
        }
        val weightHeaderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(context, 4))
            }
            lblWeight.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(lblWeight)
            addView(btnWeightKg)
            addView(btnWeightLb)
        }
        val etWeight = createDecimalInput(
            context,
            if (existing?.weightKg != null) {
                formatOneDecimal(UnitConverter.fromStorageKg(existing.weightKg!!, activeWeightUnit))
            } else {
                ""
            }
        )
        root.addView(weightHeaderRow)
        root.addView(etWeight.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 42)
            ).apply {
                setMargins(0, 0, 0, dp(context, 10))
            }
        })

        val lblNeck = createLabel(context, context.getString(R.string.body_measurements_field_neck, lSuffix))
        val etNeck = createDecimalInput(context, formatOptionalLength(existing?.neckCm, activeLengthUnit))
        root.addView(createSingleLabeledFieldRow(context, lblNeck, etNeck))

        val lblWaist = createLabel(context, context.getString(R.string.body_measurements_field_waist, lSuffix))
        val lblChest = createLabel(context, context.getString(R.string.body_measurements_field_chest, lSuffix))
        val etWaist = createDecimalInput(context, formatOptionalLength(existing?.waistCm, activeLengthUnit))
        val etChest = createDecimalInput(context, formatOptionalLength(existing?.chestCm, activeLengthUnit))
        root.addView(createTwoLabeledFieldRow(context, lblWaist, etWaist, lblChest, etChest))

        val lblHip = createLabel(context, context.getString(R.string.body_measurements_field_hip, lSuffix))
        val etHip = createDecimalInput(context, formatOptionalLength(existing?.hipCm, activeLengthUnit))
        root.addView(createSingleLabeledFieldRow(context, lblHip, etHip))

        // 4. Bilateral Limbs (Left / Right)
        root.addView(createSectionHeading(context, context.getString(R.string.body_measurements_bilateral_section)))

        val initLeftArm = existing?.let { it.leftArmCm ?: it.armCm }
        val initRightArm = existing?.let { it.rightArmCm ?: it.armCm }
        val initLeftThigh = existing?.let { it.leftThighCm ?: it.thighCm }
        val initRightThigh = existing?.let { it.rightThighCm ?: it.thighCm }

        val lblLeftArm = createLabel(context, context.getString(R.string.body_measurements_field_left_arm, lSuffix))
        val lblRightArm = createLabel(context, context.getString(R.string.body_measurements_field_right_arm, lSuffix))
        val etLeftArm = createDecimalInput(context, formatOptionalLength(initLeftArm, activeLengthUnit))
        val etRightArm = createDecimalInput(context, formatOptionalLength(initRightArm, activeLengthUnit))
        root.addView(createTwoLabeledFieldRow(context, lblLeftArm, etLeftArm, lblRightArm, etRightArm))

        val lblLeftForearm = createLabel(context, context.getString(R.string.body_measurements_field_left_forearm, lSuffix))
        val lblRightForearm = createLabel(context, context.getString(R.string.body_measurements_field_right_forearm, lSuffix))
        val etLeftForearm = createDecimalInput(context, formatOptionalLength(existing?.leftForearmCm, activeLengthUnit))
        val etRightForearm = createDecimalInput(context, formatOptionalLength(existing?.rightForearmCm, activeLengthUnit))
        root.addView(createTwoLabeledFieldRow(context, lblLeftForearm, etLeftForearm, lblRightForearm, etRightForearm))

        val lblLeftThigh = createLabel(context, context.getString(R.string.body_measurements_field_left_thigh, lSuffix))
        val lblRightThigh = createLabel(context, context.getString(R.string.body_measurements_field_right_thigh, lSuffix))
        val etLeftThigh = createDecimalInput(context, formatOptionalLength(initLeftThigh, activeLengthUnit))
        val etRightThigh = createDecimalInput(context, formatOptionalLength(initRightThigh, activeLengthUnit))
        root.addView(createTwoLabeledFieldRow(context, lblLeftThigh, etLeftThigh, lblRightThigh, etRightThigh))

        val lblLeftCalf = createLabel(context, context.getString(R.string.body_measurements_field_left_calf, lSuffix))
        val lblRightCalf = createLabel(context, context.getString(R.string.body_measurements_field_right_calf, lSuffix))
        val etLeftCalf = createDecimalInput(context, formatOptionalLength(existing?.leftCalfCm, activeLengthUnit))
        val etRightCalf = createDecimalInput(context, formatOptionalLength(existing?.rightCalfCm, activeLengthUnit))
        root.addView(createTwoLabeledFieldRow(context, lblLeftCalf, etLeftCalf, lblRightCalf, etRightCalf))

        // 5. Live Automatic Body Fat Calculation Card (Navy SEAL + Classical Deurenberg)
        val bfCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(context, 2), 0, dp(context, 10))
            }
        }

        val tvBfHeader = TextView(context).apply {
            setText(R.string.body_fat_auto_header)
            setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
        }
        bfCard.addView(tvBfHeader)

        val tvNavyPreview = TextView(context).apply {
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 12.5f
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(context, 5), 0, 0)
        }
        bfCard.addView(tvNavyPreview)

        val tvClassicPreview = TextView(context).apply {
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 12.5f
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(context, 4), 0, 0)
        }
        bfCard.addView(tvClassicPreview)
        root.addView(bfCard)

        // Manual optional body fat %
        val lblBodyFat = createLabel(context, context.getString(R.string.body_measurements_field_body_fat_manual))
        val etBodyFat = createDecimalInput(
            context,
            if (existing?.bodyFatPercent != null) formatOneDecimal(existing.bodyFatPercent!!) else ""
        )
        root.addView(createSingleLabeledFieldRow(context, lblBodyFat, etBodyFat))

        // Notes
        val themedNotesCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_AnalyticsInputs
        )
        val etNotes = EditText(themedNotesCtx).apply {
            hint = ""
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(existing?.notes ?: "")
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            textSize = 13.5f
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_analytics, R.drawable.cursor_analytics)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(context, 6), 0, dp(context, 4))
            }
        }
        root.addView(etNotes)

        fun refreshGenderButtons() {
            styleGenderPill(context, btnMale, activeGender == Gender.MALE)
            styleGenderPill(context, btnFemale, activeGender == Gender.FEMALE)
        }

        fun refreshBodyFatPreview() {
            val hCm = readHeightCm(activeLengthUnit, etHeightCm, etHeightFt, etHeightIn)
            val age = readAgeYears(etAge)
            val liveProfile = AnthropometricProfileStore.Profile(hCm, age, activeGender)
            val w = parseField(etWeight)
            val n = parseField(etNeck)
            val wa = parseField(etWaist)
            val hi = parseField(etHip)

            val wKg = if (!w.invalid && w.value != null) UnitConverter.toStorageKg(w.value, activeWeightUnit) else null
            val nCm = if (!n.invalid && n.value != null) UnitConverter.toStorageCm(n.value, activeLengthUnit) else null
            val waCm = if (!wa.invalid && wa.value != null) UnitConverter.toStorageCm(wa.value, activeLengthUnit) else null
            val hiCm = if (!hi.invalid && hi.value != null) UnitConverter.toStorageCm(hi.value, activeLengthUnit) else null

            val est = BodyFatCalculator.computeBoth(liveProfile, wKg, nCm, waCm, hiCm)

            if (est.navySealPercent != null) {
                tvNavyPreview.text = context.getString(R.string.body_fat_navy_value, est.navySealPercent)
                tvNavyPreview.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            } else {
                tvNavyPreview.setText(
                    if (activeGender == Gender.FEMALE) R.string.body_fat_navy_missing_female
                    else R.string.body_fat_navy_missing_male
                )
                tvNavyPreview.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            }

            if (est.classicDeurenbergPercent != null && est.bmi != null) {
                tvClassicPreview.text = context.getString(
                    R.string.body_fat_classic_value, est.classicDeurenbergPercent, est.bmi
                )
                tvClassicPreview.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            } else {
                tvClassicPreview.setText(R.string.body_fat_classic_missing)
                tvClassicPreview.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            }
        }

        fun refreshWeightUnitButtons() {
            styleGenderPill(context, btnWeightKg, UnitConverter.UNIT_KG == activeWeightUnit)
            styleGenderPill(context, btnWeightLb, UnitConverter.UNIT_LB == activeWeightUnit)
        }

        fun applyPreviousHints() {
            etWeight.hint = previous?.weightKg?.let {
                formatOneDecimal(UnitConverter.fromStorageKg(it, activeWeightUnit))
            } ?: ""
            etBodyFat.hint = previous?.bodyFatPercent?.let { formatOneDecimal(it) } ?: ""
            etNeck.hint = formatOptionalLength(previous?.neckCm, activeLengthUnit)
            etWaist.hint = formatOptionalLength(previous?.waistCm, activeLengthUnit)
            etChest.hint = formatOptionalLength(previous?.chestCm, activeLengthUnit)
            etHip.hint = formatOptionalLength(previous?.hipCm, activeLengthUnit)
            etLeftArm.hint = formatOptionalLength(previous?.let { it.leftArmCm ?: it.armCm }, activeLengthUnit)
            etRightArm.hint = formatOptionalLength(previous?.let { it.rightArmCm ?: it.armCm }, activeLengthUnit)
            etLeftForearm.hint = formatOptionalLength(previous?.leftForearmCm, activeLengthUnit)
            etRightForearm.hint = formatOptionalLength(previous?.rightForearmCm, activeLengthUnit)
            etLeftThigh.hint = formatOptionalLength(previous?.let { it.leftThighCm ?: it.thighCm }, activeLengthUnit)
            etRightThigh.hint = formatOptionalLength(previous?.let { it.rightThighCm ?: it.thighCm }, activeLengthUnit)
            etLeftCalf.hint = formatOptionalLength(previous?.leftCalfCm, activeLengthUnit)
            etRightCalf.hint = formatOptionalLength(previous?.rightCalfCm, activeLengthUnit)
        }

        refreshGenderButtons()
        refreshWeightUnitButtons()
        applyPreviousHints()
        refreshBodyFatPreview()

        fun switchWeightUnit(newUnit: String) {
            if (newUnit == activeWeightUnit) return
            UiHelper.vibrateClick(context)
            val oldUnit = activeWeightUnit
            activeWeightUnit = newUnit
            UnitConverter.setPreferredUnit(context, newUnit)
            val raw = etWeight.text?.toString()?.trim()?.replace(',', '.') ?: ""
            if (raw.isNotEmpty()) {
                val oldVal = raw.toDoubleOrNull()
                if (oldVal != null && oldVal.isFinite() && oldVal > 0.0) {
                    val kgVal = UnitConverter.toStorageKg(oldVal, oldUnit)
                    val converted = UnitConverter.fromStorageKg(kgVal, newUnit)
                    val rounded = formatOneDecimal(converted)
                    etWeight.setText(if (rounded.endsWith(".0")) rounded.dropLast(2) else rounded)
                    etWeight.setSelection(etWeight.length())
                }
            }
            val newWSuffix = if (UnitConverter.UNIT_LB == newUnit) "lb" else "kg"
            lblWeight.text = context.getString(R.string.body_measurements_field_weight, newWSuffix)
            refreshWeightUnitButtons()
            applyPreviousHints()
            refreshBodyFatPreview()
        }

        btnWeightKg.setOnClickListener { switchWeightUnit(UnitConverter.UNIT_KG) }
        btnWeightLb.setOnClickListener { switchWeightUnit(UnitConverter.UNIT_LB) }

        btnMale.setOnClickListener {
            UiHelper.vibrateClick(context)
            activeGender = Gender.MALE
            refreshGenderButtons()
            refreshBodyFatPreview()
        }
        btnFemale.setOnClickListener {
            UiHelper.vibrateClick(context)
            activeGender = Gender.FEMALE
            refreshGenderButtons()
            refreshBodyFatPreview()
        }

        val liveWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshBodyFatPreview()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        listOf(etHeightCm, etHeightFt, etHeightIn, etAge, etWeight, etNeck, etWaist, etHip)
            .forEach { it.addTextChangedListener(liveWatcher) }

        val lengthInputs = arrayOf(
            etNeck, etWaist, etChest, etHip,
            etLeftArm, etRightArm, etLeftForearm, etRightForearm,
            etLeftThigh, etRightThigh, etLeftCalf, etRightCalf
        )
        btnLengthUnit.setOnClickListener {
            UiHelper.vibrateClick(context)
            val oldUnit = activeLengthUnit
            val newUnit = if (UnitConverter.UNIT_CM == oldUnit) UnitConverter.UNIT_IN else UnitConverter.UNIT_CM
            val currentHeightCm = readHeightCm(oldUnit, etHeightCm, etHeightFt, etHeightIn)

            activeLengthUnit = newUnit
            UnitConverter.setPreferredLengthUnit(context, newUnit)
            val nowImperial = UnitConverter.UNIT_IN == newUnit
            val newSuffix = if (nowImperial) "in" else "cm"
            btnLengthUnit.text = newSuffix

            lblHeight.setText(if (nowImperial) R.string.anthro_height_ft_in else R.string.anthro_height_cm)
            etHeightCm.visibility = if (nowImperial) View.GONE else View.VISIBLE
            heightImperialRow.visibility = if (nowImperial) View.VISIBLE else View.GONE
            if (currentHeightCm in 100.0..250.0) {
                if (nowImperial) {
                    etHeightFt.setText(AnthropometricProfileStore.cmToWholeFeet(currentHeightCm).toString())
                    etHeightIn.setText(formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(currentHeightCm)))
                } else {
                    etHeightCm.setText(formatOneDecimal(currentHeightCm))
                }
            }

            lblNeck.text = context.getString(R.string.body_measurements_field_neck, newSuffix)
            lblWaist.text = context.getString(R.string.body_measurements_field_waist, newSuffix)
            lblChest.text = context.getString(R.string.body_measurements_field_chest, newSuffix)
            lblHip.text = context.getString(R.string.body_measurements_field_hip, newSuffix)
            lblLeftArm.text = context.getString(R.string.body_measurements_field_left_arm, newSuffix)
            lblRightArm.text = context.getString(R.string.body_measurements_field_right_arm, newSuffix)
            lblLeftForearm.text = context.getString(R.string.body_measurements_field_left_forearm, newSuffix)
            lblRightForearm.text = context.getString(R.string.body_measurements_field_right_forearm, newSuffix)
            lblLeftThigh.text = context.getString(R.string.body_measurements_field_left_thigh, newSuffix)
            lblRightThigh.text = context.getString(R.string.body_measurements_field_right_thigh, newSuffix)
            lblLeftCalf.text = context.getString(R.string.body_measurements_field_left_calf, newSuffix)
            lblRightCalf.text = context.getString(R.string.body_measurements_field_right_calf, newSuffix)

            for (field in lengthInputs) {
                val raw = field.text?.toString()?.trim()?.replace(',', '.') ?: ""
                if (raw.isNotEmpty()) {
                    val v = raw.toDoubleOrNull()
                    if (v != null && v > 0) {
                        val cm = UnitConverter.toStorageCm(v, oldUnit)
                        field.setText(formatOneDecimal(UnitConverter.fromStorageCm(cm, newUnit)))
                    }
                }
            }
            refreshBodyFatPreview()
            applyPreviousHints()
            onLengthUnitToggled?.run()
        }

        val builder = AlertDialog.Builder(context)
            .setTitle(
                if (existing == null) R.string.body_measurements_new_title
                else R.string.body_measurements_edit_title
            )
            .setView(scroll)
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
            .setPositiveButton(R.string.common_save, null)

        if (existing != null) {
            builder.setNeutralButton(R.string.common_delete) { _, _ ->
                UiHelper.vibrateClick(context)
                AlertDialog.Builder(context)
                    .setTitle(R.string.body_measurements_delete_title)
                    .setMessage(R.string.body_measurements_delete_msg)
                    .setPositiveButton(R.string.common_delete) { _, _ ->
                        UiHelper.vibrateSuccess(context)
                        callback.onDelete(existing.id)
                    }
                    .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
                    .show()
            }
        }

        val dialog = builder.create()
        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveBtn.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            positiveBtn.setOnClickListener {
                val weight = parseField(etWeight)
                val neck = parseField(etNeck)
                val waist = parseField(etWaist)
                val chest = parseField(etChest)
                val hip = parseField(etHip)
                val leftArm = parseField(etLeftArm)
                val rightArm = parseField(etRightArm)
                val leftForearm = parseField(etLeftForearm)
                val rightForearm = parseField(etRightForearm)
                val leftThigh = parseField(etLeftThigh)
                val rightThigh = parseField(etRightThigh)
                val leftCalf = parseField(etLeftCalf)
                val rightCalf = parseField(etRightCalf)
                val bodyFat = parseField(etBodyFat)

                if (weight.invalid || neck.invalid || waist.invalid || chest.invalid || hip.invalid ||
                    leftArm.invalid || rightArm.invalid || leftForearm.invalid || rightForearm.invalid ||
                    leftThigh.invalid || rightThigh.invalid || leftCalf.invalid || rightCalf.invalid ||
                    bodyFat.invalid
                ) {
                    UiHelper.showToast(context, context.getString(R.string.body_measurements_error_positive))
                    return@setOnClickListener
                }
                if (bodyFat.value != null && (bodyFat.value < 1.0 || bodyFat.value > 75.0)) {
                    etBodyFat.error = context.getString(R.string.body_measurements_error_body_fat)
                    etBodyFat.requestFocus()
                    return@setOnClickListener
                }

                val hCm = readHeightCm(activeLengthUnit, etHeightCm, etHeightFt, etHeightIn)
                val age = readAgeYears(etAge)
                val updatedProfile = AnthropometricProfileStore.Profile(hCm, age, activeGender)
                AnthropometricProfileStore.save(context, updatedProfile)

                val input = GymRepository.BodyMeasurementInput().apply {
                    dateEpochMillis = epochHolder
                    weightKg = weight.value?.let { UnitConverter.toStorageKg(it, activeWeightUnit) }
                    neckCm = toCanonicalCm(neck.value, activeLengthUnit)
                    waistCm = toCanonicalCm(waist.value, activeLengthUnit)
                    chestCm = toCanonicalCm(chest.value, activeLengthUnit)
                    hipCm = toCanonicalCm(hip.value, activeLengthUnit)
                    leftArmCm = toCanonicalCm(leftArm.value, activeLengthUnit)
                    rightArmCm = toCanonicalCm(rightArm.value, activeLengthUnit)
                    leftForearmCm = toCanonicalCm(leftForearm.value, activeLengthUnit)
                    rightForearmCm = toCanonicalCm(rightForearm.value, activeLengthUnit)
                    leftThighCm = toCanonicalCm(leftThigh.value, activeLengthUnit)
                    rightThighCm = toCanonicalCm(rightThigh.value, activeLengthUnit)
                    leftCalfCm = toCanonicalCm(leftCalf.value, activeLengthUnit)
                    rightCalfCm = toCanonicalCm(rightCalf.value, activeLengthUnit)
                    bodyFatPercent = bodyFat.value
                    notes = etNotes.text?.toString()?.trim() ?: ""
                }

                val est = BodyFatCalculator.computeBoth(
                    updatedProfile, input.weightKg, input.neckCm, input.waistCm, input.hipCm
                )
                input.navyBodyFatPercent = est.navySealPercent
                input.classicBodyFatPercent = est.classicDeurenbergPercent

                if (input.weightKg == null && input.neckCm == null && input.waistCm == null &&
                    input.chestCm == null && input.hipCm == null &&
                    input.leftArmCm == null && input.rightArmCm == null &&
                    input.leftForearmCm == null && input.rightForearmCm == null &&
                    input.leftThighCm == null && input.rightThighCm == null &&
                    input.leftCalfCm == null && input.rightCalfCm == null &&
                    input.bodyFatPercent == null
                ) {
                    UiHelper.showToast(context, context.getString(R.string.body_measurements_error_empty))
                    return@setOnClickListener
                }

                UiHelper.vibrateSuccess(context)
                dialog.dismiss()
                callback.onSave(input)
            }
        }
        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun toCanonicalCm(value: Double?, unit: String): Double? =
        value?.let { UnitConverter.toStorageCm(it, unit) }

    private fun readHeightCm(
        lengthUnit: String,
        etHeightCm: EditText,
        etHeightFt: EditText,
        etHeightIn: EditText
    ): Double {
        if (UnitConverter.UNIT_IN == lengthUnit) {
            val ft = readIntSafe(etHeightFt)
            val inches = readDoubleSafe(etHeightIn)
            if (ft <= 0 && inches <= 0.0) return 0.0
            return AnthropometricProfileStore.feetInchesToCm(ft, inches)
        }
        return readDoubleSafe(etHeightCm)
    }

    private fun readAgeYears(etAge: EditText): Int = readIntSafe(etAge)

    private fun readIntSafe(field: EditText): Int =
        field.text?.toString()?.trim()?.toIntOrNull() ?: 0

    private fun readDoubleSafe(field: EditText): Double {
        val v = field.text?.toString()?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: return 0.0
        return if (v.isFinite() && v > 0.0) v else 0.0
    }

    private fun styleGenderPill(context: Context, btn: MaterialButton, active: Boolean) {
        if (active) {
            btn.backgroundTintList = ContextCompat.getColorStateList(context, R.color.accent_analytics)
            btn.setTextColor(ContextCompat.getColor(context, R.color.bg_dark))
            btn.strokeWidth = 0
        } else {
            btn.backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            btn.setStrokeColorResource(R.color.btn_secondary_stroke)
            btn.strokeWidth = dp(context, 1)
        }
    }

    private fun parseField(field: EditText): ParsedDouble {
        val raw = field.text?.toString()?.trim()?.replace(',', '.') ?: ""
        if (raw.isEmpty()) return ParsedDouble(null, false)
        val v = raw.toDoubleOrNull() ?: return ParsedDouble(null, true)
        return if (!v.isFinite() || v <= 0.0 || v >= 1000.0) {
            ParsedDouble(null, true)
        } else {
            ParsedDouble(v, false)
        }
    }

    private fun formatOptionalLength(cm: Double?, unit: String): String =
        if (cm == null) "" else formatOneDecimal(UnitConverter.fromStorageCm(cm, unit))

    private fun formatOneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    private fun createSectionHeading(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(context, 4), 0, dp(context, 8))
        }

    private fun createLabel(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 11.5f
            maxLines = 1
            setPadding(dp(context, 2), 0, 0, dp(context, 4))
        }

    private fun createDecimalInput(context: Context, initialValue: String): EditText {
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_AnalyticsInputs
        )
        return EditText(themedCtx).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(initialValue)
            hint = ""
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            textSize = 14f
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 42))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_analytics, R.drawable.cursor_analytics)
        }
    }

    private fun createIntegerInput(context: Context, initialValue: String): EditText =
        createDecimalInput(context, initialValue).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }

    private fun createTwoLabeledFieldRow(
        context: Context,
        label1: TextView,
        input1: EditText,
        label2: TextView,
        input2: EditText
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(context, 10))
            }
        }
        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, dp(context, 6), 0)
            }
            addView(label1)
            addView(input1)
        }
        val right = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(context, 6), 0, 0, 0)
            }
            addView(label2)
            addView(input2)
        }
        row.addView(left)
        row.addView(right)
        return row
    }

    private fun createSingleLabeledFieldRow(
        context: Context,
        label: TextView,
        input: EditText
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, 0, 0, dp(context, 10))
        }
        addView(label)
        addView(input)
    }

    private fun createSecondaryPill(context: Context, label: String): MaterialButton =
        MaterialButton(context).apply {
            isAllCaps = false
            text = label
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(dp(context, 8), 0, dp(context, 8), 0)
            cornerRadius = dp(context, 10)
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(context, 1)
        }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
