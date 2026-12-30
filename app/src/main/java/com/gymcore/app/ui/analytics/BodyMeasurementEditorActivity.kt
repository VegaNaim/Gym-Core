package com.gymcore.app.ui.analytics

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.util.AnthropometricProfileStore
import com.gymcore.app.util.AnthropometricProfileStore.Gender
import com.gymcore.app.util.BodyFatCalculator
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Spacious 3-section internal screen for creating or editing a [BodyMeasurementEntity]:
 * - Section 1: Anthropometric profile, Weight, Manual Body Fat %, Notes
 * - Section 2: Torso (Neck, Chest, Waist, Hip)
 * - Section 3: Bilateral Limbs (Left/Right Arms, Forearms, Thighs, Calves)
 */
class BodyMeasurementEditorActivity : AppCompatActivity() {

    private lateinit var repository: GymRepository
    private var editingId = -1L
    private var weightUnit = UnitConverter.UNIT_KG
    private var lengthUnit = UnitConverter.UNIT_CM
    private var dateEpochMillis = System.currentTimeMillis()
    private var activeGender = Gender.MALE
    private var currentStep = 0
    private var previousRecord: BodyMeasurementEntity? = null

    private lateinit var btnLengthUnit: MaterialButton
    private lateinit var btnDate: MaterialButton
    private lateinit var btnTime: MaterialButton
    private lateinit var tvBodyFatPreview: TextView
    private lateinit var btnStep1: MaterialButton
    private lateinit var btnStep2: MaterialButton
    private lateinit var btnStep3: MaterialButton
    private lateinit var layoutStep1: View
    private lateinit var layoutStep2: View
    private lateinit var layoutStep3: View
    private lateinit var btnNextStep: MaterialButton

    private lateinit var btnMale: MaterialButton
    private lateinit var btnFemale: MaterialButton
    private lateinit var lblHeight: TextView
    private lateinit var etHeightCm: EditText
    private lateinit var layoutHeightImperial: View
    private lateinit var etHeightFt: EditText
    private lateinit var etHeightIn: EditText
    private lateinit var etAge: EditText
    private lateinit var lblWeight: TextView
    private lateinit var btnWeightKg: MaterialButton
    private lateinit var btnWeightLb: MaterialButton
    private lateinit var etWeight: EditText
    private lateinit var etBodyFat: EditText
    private lateinit var etNotes: EditText

    private lateinit var lblNeck: TextView
    private lateinit var etNeck: EditText
    private lateinit var lblChest: TextView
    private lateinit var etChest: EditText
    private lateinit var lblWaist: TextView
    private lateinit var etWaist: EditText
    private lateinit var lblHip: TextView
    private lateinit var etHip: EditText

    private lateinit var lblArms: TextView
    private lateinit var etLeftArm: EditText
    private lateinit var etRightArm: EditText
    private lateinit var lblForearms: TextView
    private lateinit var etLeftForearm: EditText
    private lateinit var etRightForearm: EditText
    private lateinit var lblThighs: TextView
    private lateinit var etLeftThigh: EditText
    private lateinit var etRightThigh: EditText
    private lateinit var lblCalves: TextView
    private lateinit var etLeftCalf: EditText
    private lateinit var etRightCalf: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_body_measurement_editor)
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootBodyEditor))

        repository = GymRepository(application)
        editingId = intent.getLongExtra(EXTRA_MEASUREMENT_ID, -1L)
        weightUnit = UnitConverter.getPreferredUnit(this)
        lengthUnit = UnitConverter.getPreferredLengthUnit(this)

        val profile = AnthropometricProfileStore.load(this)
        activeGender = profile.gender

        bindViews()
        populateProfile(profile)
        refreshDateTimeLabels()
        refreshUnitLabels()
        refreshGenderButtons()
        showStep(0)
        attachLiveWatchers()

        if (editingId > 0L) {
            findViewById<TextView>(R.id.tvEditorTitle).setText(R.string.body_measurements_edit_title)
            repository.observeBodyMeasurementById(editingId).observe(this) { entity ->
                if (entity != null) populateEntity(entity)
            }
        }

        repository.observeBodyMeasurements().observe(this) { records ->
            previousRecord = findLatestPrevious(records, editingId)
            refreshPreviousHints()
        }
    }

    private fun bindViews() {
        val btnBack = findViewById<MaterialButton>(R.id.btnEditorBack)
        btnLengthUnit = findViewById(R.id.btnEditorLengthUnit)
        btnDate = findViewById(R.id.btnEditorDate)
        btnTime = findViewById(R.id.btnEditorTime)
        tvBodyFatPreview = findViewById(R.id.tvEditorBodyFatPreview)

        btnStep1 = findViewById(R.id.btnEditorStep1)
        btnStep2 = findViewById(R.id.btnEditorStep2)
        btnStep3 = findViewById(R.id.btnEditorStep3)
        layoutStep1 = findViewById(R.id.layoutEditorStep1)
        layoutStep2 = findViewById(R.id.layoutEditorStep2)
        layoutStep3 = findViewById(R.id.layoutEditorStep3)
        btnNextStep = findViewById(R.id.btnEditorNextStep)
        val btnSave = findViewById<MaterialButton>(R.id.btnEditorSave)

        btnMale = findViewById(R.id.btnEditorGenderMale)
        btnFemale = findViewById(R.id.btnEditorGenderFemale)
        lblHeight = findViewById(R.id.lblEditorHeight)
        etHeightCm = findViewById(R.id.etEditorHeightCm)
        layoutHeightImperial = findViewById(R.id.layoutEditorHeightImperial)
        etHeightFt = findViewById(R.id.etEditorHeightFt)
        etHeightIn = findViewById(R.id.etEditorHeightIn)
        etAge = findViewById(R.id.etEditorAge)
        lblWeight = findViewById(R.id.lblEditorWeight)
        btnWeightKg = findViewById(R.id.btnEditorWeightKg)
        btnWeightLb = findViewById(R.id.btnEditorWeightLb)
        etWeight = findViewById(R.id.etEditorWeight)
        etBodyFat = findViewById(R.id.etEditorBodyFat)
        etNotes = findViewById(R.id.etEditorNotes)

        lblNeck = findViewById(R.id.lblEditorNeck)
        etNeck = findViewById(R.id.etEditorNeck)
        lblChest = findViewById(R.id.lblEditorChest)
        etChest = findViewById(R.id.etEditorChest)
        lblWaist = findViewById(R.id.lblEditorWaist)
        etWaist = findViewById(R.id.etEditorWaist)
        lblHip = findViewById(R.id.lblEditorHip)
        etHip = findViewById(R.id.etEditorHip)

        lblArms = findViewById(R.id.lblEditorArms)
        etLeftArm = findViewById(R.id.etEditorLeftArm)
        etRightArm = findViewById(R.id.etEditorRightArm)
        lblForearms = findViewById(R.id.lblEditorForearms)
        etLeftForearm = findViewById(R.id.etEditorLeftForearm)
        etRightForearm = findViewById(R.id.etEditorRightForearm)
        lblThighs = findViewById(R.id.lblEditorThighs)
        etLeftThigh = findViewById(R.id.etEditorLeftThigh)
        etRightThigh = findViewById(R.id.etEditorRightThigh)
        lblCalves = findViewById(R.id.lblEditorCalves)
        etLeftCalf = findViewById(R.id.etEditorLeftCalf)
        etRightCalf = findViewById(R.id.etEditorRightCalf)

        listOf(
            etHeightCm, etHeightFt, etHeightIn, etAge, etWeight, etBodyFat, etNotes,
            etNeck, etChest, etWaist, etHip,
            etLeftArm, etRightArm, etLeftForearm, etRightForearm,
            etLeftThigh, etRightThigh, etLeftCalf, etRightCalf
        ).forEach { et ->
            UiHelper.applyModuleEditTextTint(et, R.color.accent_analytics, R.drawable.cursor_analytics)
        }

        UiHelper.attachPressAnimation(
            btnBack, btnLengthUnit, btnWeightKg, btnWeightLb, btnDate, btnTime,
            btnStep1, btnStep2, btnStep3, btnMale, btnFemale, btnNextStep, btnSave
        )

        btnBack.setOnClickListener {
            UiHelper.vibrateClick(this)
            finish()
        }

        btnDate.setOnClickListener {
            DateTimeFormatHelper.showDatePicker(
                this, dateEpochMillis, com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
            ) { updated ->
                dateEpochMillis = updated
                refreshDateTimeLabels()
            }
        }
        btnTime.setOnClickListener {
            DateTimeFormatHelper.showTimePicker(
                this, dateEpochMillis, com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
            ) { updated ->
                dateEpochMillis = updated
                refreshDateTimeLabels()
            }
        }

        btnLengthUnit.setOnClickListener { toggleLengthUnit() }
        btnWeightKg.setOnClickListener { switchWeightUnit(UnitConverter.UNIT_KG) }
        btnWeightLb.setOnClickListener { switchWeightUnit(UnitConverter.UNIT_LB) }

        btnStep1.setOnClickListener {
            UiHelper.vibrateClick(this)
            showStep(0)
        }
        btnStep2.setOnClickListener {
            UiHelper.vibrateClick(this)
            showStep(1)
        }
        btnStep3.setOnClickListener {
            UiHelper.vibrateClick(this)
            showStep(2)
        }
        btnNextStep.setOnClickListener {
            UiHelper.vibrateClick(this)
            showStep((currentStep + 1) % 3)
        }

        btnMale.setOnClickListener {
            UiHelper.vibrateClick(this)
            activeGender = Gender.MALE
            refreshGenderButtons()
            refreshBodyFatPreview()
        }
        btnFemale.setOnClickListener {
            UiHelper.vibrateClick(this)
            activeGender = Gender.FEMALE
            refreshGenderButtons()
            refreshBodyFatPreview()
        }

        btnSave.setOnClickListener { attemptSave() }
    }

    private fun populateProfile(profile: AnthropometricProfileStore.Profile) {
        if (profile.heightCm > 0) {
            etHeightCm.setText(formatOneDecimal(profile.heightCm))
            etHeightFt.setText(AnthropometricProfileStore.cmToWholeFeet(profile.heightCm).toString())
            etHeightIn.setText(formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(profile.heightCm)))
        }
        if (profile.ageYears > 0) {
            etAge.setText(profile.ageYears.toString())
        }
    }

    private fun populateEntity(existing: BodyMeasurementEntity) {
        if (existing.dateEpochMillis > 0L) {
            dateEpochMillis = existing.dateEpochMillis
            refreshDateTimeLabels()
        }
        existing.weightKg?.let {
            etWeight.setText(formatOneDecimal(UnitConverter.fromStorageKg(it, weightUnit)))
        }
        setLengthText(etNeck, existing.neckCm)
        setLengthText(etChest, existing.chestCm)
        setLengthText(etWaist, existing.waistCm)
        setLengthText(etHip, existing.hipCm)

        setLengthText(etLeftArm, existing.leftArmCm ?: existing.armCm)
        setLengthText(etRightArm, existing.rightArmCm ?: existing.armCm)
        setLengthText(etLeftForearm, existing.leftForearmCm)
        setLengthText(etRightForearm, existing.rightForearmCm)

        setLengthText(etLeftThigh, existing.leftThighCm ?: existing.thighCm)
        setLengthText(etRightThigh, existing.rightThighCm ?: existing.thighCm)
        setLengthText(etLeftCalf, existing.leftCalfCm)
        setLengthText(etRightCalf, existing.rightCalfCm)

        existing.bodyFatPercent?.let {
            etBodyFat.setText(formatOneDecimal(it))
        }
        existing.notes?.let {
            etNotes.setText(it)
        }
        refreshBodyFatPreview()
    }

    private fun setLengthText(et: EditText, canonicalCm: Double?) {
        if (canonicalCm != null && canonicalCm > 0) {
            et.setText(formatOneDecimal(UnitConverter.fromStorageCm(canonicalCm, lengthUnit)))
        }
    }

    private fun refreshDateTimeLabels() {
        btnDate.text = DateTimeFormatHelper.formatDateOnly(dateEpochMillis)
        btnTime.text = DateTimeFormatHelper.formatTimeOnly(dateEpochMillis)
    }

    private fun refreshUnitLabels() {
        val isImperial = UnitConverter.UNIT_IN == lengthUnit
        val lenSuffix = if (isImperial) "in" else "cm"
        val wSuffix = if (UnitConverter.UNIT_LB == weightUnit) "lb" else "kg"
        btnLengthUnit.text = lenSuffix

        lblHeight.setText(if (isImperial) R.string.anthro_height_ft_in else R.string.anthro_height_cm)
        etHeightCm.visibility = if (isImperial) View.GONE else View.VISIBLE
        layoutHeightImperial.visibility = if (isImperial) View.VISIBLE else View.GONE

        lblWeight.text = getString(R.string.body_measurements_field_weight, wSuffix)
        refreshWeightUnitButtons()
        lblNeck.text = getString(R.string.body_measurements_field_neck, lenSuffix)
        lblChest.text = getString(R.string.body_measurements_field_chest, lenSuffix)
        lblWaist.text = getString(R.string.body_measurements_field_waist, lenSuffix)
        lblHip.text = getString(R.string.body_measurements_field_hip, lenSuffix)

        lblArms.text = getString(R.string.body_measurements_field_arm, lenSuffix)
        lblForearms.text = "${getString(R.string.body_measurements_metric_forearm)} ($lenSuffix)"
        lblThighs.text = getString(R.string.body_measurements_field_thigh, lenSuffix)
        lblCalves.text = "${getString(R.string.body_measurements_metric_calf)} ($lenSuffix)"

        refreshPreviousHints()
    }

    private fun refreshPreviousHints() {
        val prev = previousRecord
        etWeight.hint = if (prev?.weightKg != null) {
            formatOneDecimal(UnitConverter.fromStorageKg(prev.weightKg!!, weightUnit))
        } else ""
        etBodyFat.hint = if (prev?.bodyFatPercent != null) {
            formatOneDecimal(prev.bodyFatPercent!!)
        } else ""
        etNeck.hint = formatLengthHint(prev?.neckCm)
        etChest.hint = formatLengthHint(prev?.chestCm)
        etWaist.hint = formatLengthHint(prev?.waistCm)
        etHip.hint = formatLengthHint(prev?.hipCm)
        etLeftArm.hint = formatSideLengthHint(true, prev?.let { it.leftArmCm ?: it.armCm })
        etRightArm.hint = formatSideLengthHint(false, prev?.let { it.rightArmCm ?: it.armCm })
        etLeftForearm.hint = formatSideLengthHint(true, prev?.leftForearmCm)
        etRightForearm.hint = formatSideLengthHint(false, prev?.rightForearmCm)
        etLeftThigh.hint = formatSideLengthHint(true, prev?.let { it.leftThighCm ?: it.thighCm })
        etRightThigh.hint = formatSideLengthHint(false, prev?.let { it.rightThighCm ?: it.thighCm })
        etLeftCalf.hint = formatSideLengthHint(true, prev?.leftCalfCm)
        etRightCalf.hint = formatSideLengthHint(false, prev?.rightCalfCm)

        // Accessibility content descriptions for TalkBack
        val leftLbl = getString(R.string.body_measurements_side_left)
        val rightLbl = getString(R.string.body_measurements_side_right)
        etLeftArm.contentDescription = "${getString(R.string.body_measurements_metric_arm)} $leftLbl"
        etRightArm.contentDescription = "${getString(R.string.body_measurements_metric_arm)} $rightLbl"
        etLeftForearm.contentDescription = "${getString(R.string.body_measurements_metric_forearm)} $leftLbl"
        etRightForearm.contentDescription = "${getString(R.string.body_measurements_metric_forearm)} $rightLbl"
        etLeftThigh.contentDescription = "${getString(R.string.body_measurements_metric_thigh)} $leftLbl"
        etRightThigh.contentDescription = "${getString(R.string.body_measurements_metric_thigh)} $rightLbl"
        etLeftCalf.contentDescription = "${getString(R.string.body_measurements_metric_calf)} $leftLbl"
        etRightCalf.contentDescription = "${getString(R.string.body_measurements_metric_calf)} $rightLbl"
    }

    private fun formatSideLengthHint(isLeft: Boolean, canonicalCm: Double?): String {
        val lenSuffix = if (UnitConverter.UNIT_IN == lengthUnit) "in" else "cm"
        val sideShort = getString(
            if (isLeft) R.string.body_measurements_side_left_short
            else R.string.body_measurements_side_right_short
        )
        val prevText = formatLengthHint(canonicalCm)
        return if (prevText.isNotEmpty()) "$sideShort · $prevText" else "$sideShort ($lenSuffix)"
    }

    private fun formatLengthHint(canonicalCm: Double?): String {
        if (canonicalCm == null || canonicalCm <= 0) return ""
        return formatOneDecimal(UnitConverter.fromStorageCm(canonicalCm, lengthUnit))
    }

    private fun refreshWeightUnitButtons() {
        styleStepTab(btnWeightKg, UnitConverter.UNIT_KG == weightUnit)
        styleStepTab(btnWeightLb, UnitConverter.UNIT_LB == weightUnit)
    }

    private fun switchWeightUnit(newUnit: String) {
        if (newUnit == weightUnit) return
        UiHelper.vibrateClick(this)
        val oldUnit = weightUnit
        weightUnit = newUnit
        UnitConverter.setPreferredUnit(this, newUnit)

        val raw = etWeight.text?.toString()?.trim()?.replace(',', '.') ?: ""
        if (raw.isNotEmpty()) {
            val oldVal = raw.toDoubleOrNull()
            if (oldVal != null && oldVal.isFinite() && oldVal > 0.0) {
                val kgVal = UnitConverter.toStorageKg(oldVal, oldUnit)
                val converted = UnitConverter.fromStorageKg(kgVal, newUnit)
                etWeight.setText(formatCleanWeight(converted))
                etWeight.setSelection(etWeight.length())
            }
        }
        refreshUnitLabels()
        refreshBodyFatPreview()
    }

    private fun toggleLengthUnit() {
        UiHelper.vibrateClick(this)
        val oldUnit = lengthUnit
        val newUnit = if (UnitConverter.UNIT_CM == oldUnit) UnitConverter.UNIT_IN else UnitConverter.UNIT_CM
        val currentHeightCm = readHeightCm(oldUnit)

        lengthUnit = newUnit
        UnitConverter.setPreferredLengthUnit(this, newUnit)
        refreshUnitLabels()

        if (currentHeightCm in 100.0..250.0) {
            if (UnitConverter.UNIT_IN == newUnit) {
                etHeightFt.setText(AnthropometricProfileStore.cmToWholeFeet(currentHeightCm).toString())
                etHeightIn.setText(formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(currentHeightCm)))
            } else {
                etHeightCm.setText(formatOneDecimal(currentHeightCm))
            }
        }

        val lengthInputs = arrayOf(
            etNeck, etWaist, etChest, etHip,
            etLeftArm, etRightArm, etLeftForearm, etRightForearm,
            etLeftThigh, etRightThigh, etLeftCalf, etRightCalf
        )
        for (et in lengthInputs) {
            val raw = et.text?.toString()?.trim()?.replace(',', '.') ?: ""
            if (raw.isNotEmpty()) {
                try {
                    val oldVal = raw.toDouble()
                    if (oldVal > 0) {
                        val cmVal = UnitConverter.toStorageCm(oldVal, oldUnit)
                        et.setText(formatOneDecimal(UnitConverter.fromStorageCm(cmVal, newUnit)))
                    }
                } catch (_: NumberFormatException) {
                }
            }
        }
        refreshBodyFatPreview()
    }

    private fun showStep(step: Int) {
        currentStep = max(0, min(2, step))
        layoutStep1.visibility = if (currentStep == 0) View.VISIBLE else View.GONE
        layoutStep2.visibility = if (currentStep == 1) View.VISIBLE else View.GONE
        layoutStep3.visibility = if (currentStep == 2) View.VISIBLE else View.GONE

        styleStepTab(btnStep1, currentStep == 0)
        styleStepTab(btnStep2, currentStep == 1)
        styleStepTab(btnStep3, currentStep == 2)
        btnNextStep.setText(
            if (currentStep == 2) R.string.body_editor_back_to_start
            else R.string.body_editor_next_section
        )
    }

    private fun styleStepTab(btn: MaterialButton, active: Boolean) {
        if (active) {
            btn.setTypeface(btn.typeface, Typeface.BOLD)
            btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.accent_analytics)
            btn.setTextColor(ContextCompat.getColor(this, R.color.bg_dark))
            btn.strokeWidth = 0
        } else {
            btn.setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
            btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.btn_secondary_bg)
            btn.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text))
            btn.setStrokeColorResource(R.color.btn_secondary_stroke)
            btn.strokeWidth = dp(1)
        }
    }

    private fun refreshGenderButtons() {
        styleStepTab(btnMale, activeGender == Gender.MALE)
        styleStepTab(btnFemale, activeGender == Gender.FEMALE)
    }

    private fun attachLiveWatchers() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshBodyFatPreview()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        etHeightCm.addTextChangedListener(watcher)
        etHeightFt.addTextChangedListener(watcher)
        etHeightIn.addTextChangedListener(watcher)
        etAge.addTextChangedListener(watcher)
        etWeight.addTextChangedListener(watcher)
        etNeck.addTextChangedListener(watcher)
        etWaist.addTextChangedListener(watcher)
        etHip.addTextChangedListener(watcher)
        refreshBodyFatPreview()
    }

    private fun refreshBodyFatPreview() {
        val hCm = readHeightCm(lengthUnit)
        val age = readIntSafe(etAge)
        val liveProfile = AnthropometricProfileStore.Profile(hCm, age, activeGender)
        val wKg = parsePositiveOrNull(etWeight)?.let { UnitConverter.toStorageKg(it, weightUnit) }
        val neckCm = toCanonicalCm(parsePositiveOrNull(etNeck))
        val waistCm = toCanonicalCm(parsePositiveOrNull(etWaist))
        val hipCm = toCanonicalCm(parsePositiveOrNull(etHip))

        val est = BodyFatCalculator.computeBoth(liveProfile, wKg, neckCm, waistCm, hipCm)
        val navyStr = est.navySealPercent?.let { getString(R.string.body_fat_short_navy, it) }
            ?: "${getString(R.string.body_fat_legend_navy)}: —"
        val classicStr = est.classicDeurenbergPercent?.let { getString(R.string.body_fat_short_classic, it) }
            ?: "${getString(R.string.body_fat_legend_classic)}: —"
        tvBodyFatPreview.text = "$navyStr   ·   $classicStr"
    }

    private fun attemptSave() {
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

        if (listOf(
                weight, neck, waist, chest, hip,
                leftArm, rightArm, leftForearm, rightForearm,
                leftThigh, rightThigh, leftCalf, rightCalf, bodyFat
            ).any { it.invalid }
        ) {
            UiHelper.showToast(this, getString(R.string.body_measurements_error_positive))
            return
        }
        val bfVal = bodyFat.value
        if (bfVal != null && (bfVal < 1.0 || bfVal > 75.0)) {
            showStep(0)
            etBodyFat.error = getString(R.string.body_measurements_error_body_fat)
            etBodyFat.requestFocus()
            return
        }

        val hCm = readHeightCm(lengthUnit)
        val age = readIntSafe(etAge)
        val updatedProfile = AnthropometricProfileStore.Profile(hCm, age, activeGender)
        AnthropometricProfileStore.save(this, updatedProfile)

        val input = GymRepository.BodyMeasurementInput().apply {
            this.dateEpochMillis = this@BodyMeasurementEditorActivity.dateEpochMillis
            weightKg = weight.value?.let { UnitConverter.toStorageKg(it, weightUnit) }
            neckCm = toCanonicalCm(neck.value)
            waistCm = toCanonicalCm(waist.value)
            chestCm = toCanonicalCm(chest.value)
            hipCm = toCanonicalCm(hip.value)
            leftArmCm = toCanonicalCm(leftArm.value)
            rightArmCm = toCanonicalCm(rightArm.value)
            leftForearmCm = toCanonicalCm(leftForearm.value)
            rightForearmCm = toCanonicalCm(rightForearm.value)
            leftThighCm = toCanonicalCm(leftThigh.value)
            rightThighCm = toCanonicalCm(rightThigh.value)
            leftCalfCm = toCanonicalCm(leftCalf.value)
            rightCalfCm = toCanonicalCm(rightCalf.value)
            bodyFatPercent = bfVal
            notes = etNotes.text?.toString()?.trim() ?: ""
        }

        val est = BodyFatCalculator.computeBoth(
            updatedProfile, input.weightKg, input.neckCm, input.waistCm, input.hipCm
        )
        input.navyBodyFatPercent = est.navySealPercent
        input.classicBodyFatPercent = est.classicDeurenbergPercent

        if (listOf(
                input.weightKg, input.neckCm, input.waistCm, input.chestCm, input.hipCm,
                input.leftArmCm, input.rightArmCm, input.leftForearmCm, input.rightForearmCm,
                input.leftThighCm, input.rightThighCm, input.leftCalfCm, input.rightCalfCm,
                input.bodyFatPercent
            ).all { it == null }
        ) {
            UiHelper.showToast(this, getString(R.string.body_measurements_error_empty))
            return
        }

        UiHelper.vibrateSuccess(this)
        if (editingId > 0L) {
            repository.updateBodyMeasurement(editingId, input)
            UiHelper.showToast(this, getString(R.string.body_measurements_updated_toast))
        } else {
            repository.addBodyMeasurement(input)
            UiHelper.showToast(this, getString(R.string.body_measurements_saved_toast))
        }
        finish()
    }

    private fun toCanonicalCm(value: Double?): Double? =
        value?.let { UnitConverter.toStorageCm(it, lengthUnit) }

    private fun readHeightCm(activeUnit: String): Double {
        if (UnitConverter.UNIT_IN == activeUnit) {
            val ft = readIntSafe(etHeightFt)
            val inches = readDoubleSafe(etHeightIn)
            if (ft <= 0 && inches <= 0.0) return 0.0
            return AnthropometricProfileStore.feetInchesToCm(ft, inches)
        }
        return readDoubleSafe(etHeightCm)
    }

    private class ParsedField(val value: Double?, val invalid: Boolean)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_MEASUREMENT_ID = "extra_measurement_id"

        private fun findLatestPrevious(
            records: List<BodyMeasurementEntity>?,
            excludeId: Long
        ): BodyMeasurementEntity? = records?.firstOrNull { !it.isDeleted && it.id != excludeId }

        private fun parsePositiveOrNull(et: EditText): Double? {
            val pf = parseField(et)
            return if (pf.invalid) null else pf.value
        }

        private fun parseField(input: EditText): ParsedField {
            val raw = input.text?.toString()?.trim()?.replace(',', '.') ?: ""
            if (raw.isEmpty()) return ParsedField(null, false)
            return try {
                val v = raw.toDouble()
                if (!v.isFinite() || v <= 0.0 || v >= 1000.0) ParsedField(null, true)
                else ParsedField(v, false)
            } catch (_: NumberFormatException) {
                ParsedField(null, true)
            }
        }

        private fun readIntSafe(et: EditText): Int {
            val raw = et.text?.toString()?.trim() ?: ""
            if (raw.isEmpty()) return 0
            return try {
                raw.toInt()
            } catch (_: NumberFormatException) {
                0
            }
        }

        private fun readDoubleSafe(et: EditText): Double {
            val raw = et.text?.toString()?.trim()?.replace(',', '.') ?: ""
            if (raw.isEmpty()) return 0.0
            return try {
                val v = raw.toDouble()
                if (v.isFinite()) v else 0.0
            } catch (_: NumberFormatException) {
                0.0
            }
        }

        private fun formatOneDecimal(value: Double): String =
            String.format(Locale.US, "%.1f", value)

        private fun formatCleanWeight(value: Double): String {
            val rounded = String.format(Locale.US, "%.1f", value)
            return if (rounded.endsWith(".0")) rounded.dropLast(2) else rounded
        }
    }
}
