package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.util.AnthropometricProfileStore;
import com.gymcore.app.util.AnthropometricProfileStore.Gender;
import com.gymcore.app.util.BodyFatCalculator;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.Locale;

/**
 * Spacious 3-section internal screen for creating or editing a {@link BodyMeasurementEntity}:
 * - Section 1: Anthropometric profile, Weight, Manual Body Fat %, Notes
 * - Section 2: Torso (Neck, Chest, Waist, Hip)
 * - Section 3: Bilateral Limbs (Left/Right Arms, Forearms, Thighs, Calves)
 */
public class BodyMeasurementEditorActivity extends AppCompatActivity {

    public static final String EXTRA_MEASUREMENT_ID = "extra_measurement_id";

    private GymRepository repository;
    private long editingId = -1L;
    private String weightUnit;
    private String lengthUnit;
    private long dateEpochMillis = System.currentTimeMillis();
    private Gender activeGender = Gender.MALE;
    private int currentStep = 0;
    @Nullable
    private BodyMeasurementEntity previousRecord;

    private MaterialButton btnLengthUnit;
    private MaterialButton btnDate;
    private MaterialButton btnTime;
    private TextView tvBodyFatPreview;
    private MaterialButton btnStep1;
    private MaterialButton btnStep2;
    private MaterialButton btnStep3;
    private View layoutStep1;
    private View layoutStep2;
    private View layoutStep3;
    private MaterialButton btnNextStep;

    private MaterialButton btnMale;
    private MaterialButton btnFemale;
    private TextView lblHeight;
    private EditText etHeightCm;
    private View layoutHeightImperial;
    private EditText etHeightFt;
    private EditText etHeightIn;
    private EditText etAge;
    private TextView lblWeight;
    private EditText etWeight;
    private EditText etBodyFat;
    private EditText etNotes;

    private TextView lblNeck;
    private EditText etNeck;
    private TextView lblChest;
    private EditText etChest;
    private TextView lblWaist;
    private EditText etWaist;
    private TextView lblHip;
    private EditText etHip;

    private TextView lblArms;
    private EditText etLeftArm;
    private EditText etRightArm;
    private TextView lblForearms;
    private EditText etLeftForearm;
    private EditText etRightForearm;
    private TextView lblThighs;
    private EditText etLeftThigh;
    private EditText etRightThigh;
    private TextView lblCalves;
    private EditText etLeftCalf;
    private EditText etRightCalf;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_body_measurement_editor);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootBodyEditor));

        repository = new GymRepository(getApplication());
        editingId = getIntent().getLongExtra(EXTRA_MEASUREMENT_ID, -1L);
        weightUnit = UnitConverter.getPreferredUnit(this);
        lengthUnit = UnitConverter.getPreferredLengthUnit(this);

        AnthropometricProfileStore.Profile profile = AnthropometricProfileStore.load(this);
        activeGender = profile.gender;

        bindViews();
        populateProfile(profile);
        refreshDateTimeLabels();
        refreshUnitLabels();
        refreshGenderButtons();
        showStep(0);
        attachLiveWatchers();

        if (editingId > 0L) {
            TextView tvTitle = findViewById(R.id.tvEditorTitle);
            tvTitle.setText(R.string.body_measurements_edit_title);
            repository.observeBodyMeasurementById(editingId).observe(this, entity -> {
                if (entity != null) {
                    populateEntity(entity);
                }
            });
        }

        repository.observeBodyMeasurements().observe(this, records -> {
            previousRecord = findLatestPrevious(records, editingId);
            refreshPreviousHints();
        });
    }

    private void bindViews() {
        MaterialButton btnBack = findViewById(R.id.btnEditorBack);
        btnLengthUnit = findViewById(R.id.btnEditorLengthUnit);
        btnDate = findViewById(R.id.btnEditorDate);
        btnTime = findViewById(R.id.btnEditorTime);
        tvBodyFatPreview = findViewById(R.id.tvEditorBodyFatPreview);

        btnStep1 = findViewById(R.id.btnEditorStep1);
        btnStep2 = findViewById(R.id.btnEditorStep2);
        btnStep3 = findViewById(R.id.btnEditorStep3);
        layoutStep1 = findViewById(R.id.layoutEditorStep1);
        layoutStep2 = findViewById(R.id.layoutEditorStep2);
        layoutStep3 = findViewById(R.id.layoutEditorStep3);
        btnNextStep = findViewById(R.id.btnEditorNextStep);
        MaterialButton btnSave = findViewById(R.id.btnEditorSave);

        btnMale = findViewById(R.id.btnEditorGenderMale);
        btnFemale = findViewById(R.id.btnEditorGenderFemale);
        lblHeight = findViewById(R.id.lblEditorHeight);
        etHeightCm = findViewById(R.id.etEditorHeightCm);
        layoutHeightImperial = findViewById(R.id.layoutEditorHeightImperial);
        etHeightFt = findViewById(R.id.etEditorHeightFt);
        etHeightIn = findViewById(R.id.etEditorHeightIn);
        etAge = findViewById(R.id.etEditorAge);
        lblWeight = findViewById(R.id.lblEditorWeight);
        etWeight = findViewById(R.id.etEditorWeight);
        etBodyFat = findViewById(R.id.etEditorBodyFat);
        etNotes = findViewById(R.id.etEditorNotes);

        lblNeck = findViewById(R.id.lblEditorNeck);
        etNeck = findViewById(R.id.etEditorNeck);
        lblChest = findViewById(R.id.lblEditorChest);
        etChest = findViewById(R.id.etEditorChest);
        lblWaist = findViewById(R.id.lblEditorWaist);
        etWaist = findViewById(R.id.etEditorWaist);
        lblHip = findViewById(R.id.lblEditorHip);
        etHip = findViewById(R.id.etEditorHip);

        lblArms = findViewById(R.id.lblEditorArms);
        etLeftArm = findViewById(R.id.etEditorLeftArm);
        etRightArm = findViewById(R.id.etEditorRightArm);
        lblForearms = findViewById(R.id.lblEditorForearms);
        etLeftForearm = findViewById(R.id.etEditorLeftForearm);
        etRightForearm = findViewById(R.id.etEditorRightForearm);
        lblThighs = findViewById(R.id.lblEditorThighs);
        etLeftThigh = findViewById(R.id.etEditorLeftThigh);
        etRightThigh = findViewById(R.id.etEditorRightThigh);
        lblCalves = findViewById(R.id.lblEditorCalves);
        etLeftCalf = findViewById(R.id.etEditorLeftCalf);
        etRightCalf = findViewById(R.id.etEditorRightCalf);

        UiHelper.attachPressAnimation(btnBack, btnLengthUnit, btnDate, btnTime,
                btnStep1, btnStep2, btnStep3, btnMale, btnFemale, btnNextStep, btnSave);

        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            finish();
        });

        btnDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                this, dateEpochMillis, updated -> {
                    dateEpochMillis = updated;
                    refreshDateTimeLabels();
                }));
        btnTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                this, dateEpochMillis, updated -> {
                    dateEpochMillis = updated;
                    refreshDateTimeLabels();
                }));

        btnLengthUnit.setOnClickListener(v -> toggleLengthUnit());

        btnStep1.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showStep(0);
        });
        btnStep2.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showStep(1);
        });
        btnStep3.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showStep(2);
        });
        btnNextStep.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showStep((currentStep + 1) % 3);
        });

        btnMale.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            activeGender = Gender.MALE;
            refreshGenderButtons();
            refreshBodyFatPreview();
        });
        btnFemale.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            activeGender = Gender.FEMALE;
            refreshGenderButtons();
            refreshBodyFatPreview();
        });

        btnSave.setOnClickListener(v -> attemptSave());
    }

    private void populateProfile(@NonNull AnthropometricProfileStore.Profile profile) {
        if (profile.heightCm > 0) {
            etHeightCm.setText(formatOneDecimal(profile.heightCm));
            etHeightFt.setText(String.valueOf(AnthropometricProfileStore.cmToWholeFeet(profile.heightCm)));
            etHeightIn.setText(formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(profile.heightCm)));
        }
        if (profile.ageYears > 0) {
            etAge.setText(String.valueOf(profile.ageYears));
        }
    }

    private void populateEntity(@NonNull BodyMeasurementEntity existing) {
        if (existing.dateEpochMillis > 0L) {
            dateEpochMillis = existing.dateEpochMillis;
            refreshDateTimeLabels();
        }
        if (existing.weightKg != null) {
            etWeight.setText(formatOneDecimal(UnitConverter.fromStorageKg(existing.weightKg, weightUnit)));
        }
        setLengthText(etNeck, existing.neckCm);
        setLengthText(etChest, existing.chestCm);
        setLengthText(etWaist, existing.waistCm);
        setLengthText(etHip, existing.hipCm);

        Double initLArm = existing.leftArmCm != null ? existing.leftArmCm : existing.armCm;
        Double initRArm = existing.rightArmCm != null ? existing.rightArmCm : existing.armCm;
        setLengthText(etLeftArm, initLArm);
        setLengthText(etRightArm, initRArm);
        setLengthText(etLeftForearm, existing.leftForearmCm);
        setLengthText(etRightForearm, existing.rightForearmCm);

        Double initLThigh = existing.leftThighCm != null ? existing.leftThighCm : existing.thighCm;
        Double initRThigh = existing.rightThighCm != null ? existing.rightThighCm : existing.thighCm;
        setLengthText(etLeftThigh, initLThigh);
        setLengthText(etRightThigh, initRThigh);
        setLengthText(etLeftCalf, existing.leftCalfCm);
        setLengthText(etRightCalf, existing.rightCalfCm);

        if (existing.bodyFatPercent != null) {
            etBodyFat.setText(formatOneDecimal(existing.bodyFatPercent));
        }
        if (existing.notes != null) {
            etNotes.setText(existing.notes);
        }
        refreshBodyFatPreview();
    }

    private void setLengthText(@NonNull EditText et, @Nullable Double canonicalCm) {
        if (canonicalCm != null && canonicalCm > 0) {
            et.setText(formatOneDecimal(UnitConverter.fromStorageCm(canonicalCm, lengthUnit)));
        }
    }

    private void refreshDateTimeLabels() {
        btnDate.setText(DateTimeFormatHelper.formatDateOnly(dateEpochMillis));
        btnTime.setText(DateTimeFormatHelper.formatTimeOnly(dateEpochMillis));
    }

    private void refreshUnitLabels() {
        boolean isImperial = UnitConverter.UNIT_IN.equals(lengthUnit);
        String lenSuffix = isImperial ? "in" : "cm";
        String wSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
        btnLengthUnit.setText(lenSuffix);

        lblHeight.setText(isImperial ? R.string.anthro_height_ft_in : R.string.anthro_height_cm);
        etHeightCm.setVisibility(isImperial ? View.GONE : View.VISIBLE);
        layoutHeightImperial.setVisibility(isImperial ? View.VISIBLE : View.GONE);

        lblWeight.setText(getString(R.string.body_measurements_field_weight, wSuffix));
        lblNeck.setText(getString(R.string.body_measurements_field_neck, lenSuffix));
        lblChest.setText(getString(R.string.body_measurements_field_chest, lenSuffix));
        lblWaist.setText(getString(R.string.body_measurements_field_waist, lenSuffix));
        lblHip.setText(getString(R.string.body_measurements_field_hip, lenSuffix));

        lblArms.setText(getString(R.string.body_measurements_field_arm, lenSuffix));
        lblForearms.setText(getString(R.string.body_measurements_metric_forearm) + " (" + lenSuffix + ")");
        lblThighs.setText(getString(R.string.body_measurements_field_thigh, lenSuffix));
        lblCalves.setText(getString(R.string.body_measurements_metric_calf) + " (" + lenSuffix + ")");

        refreshPreviousHints();
    }

    @Nullable
    private static BodyMeasurementEntity findLatestPrevious(
            @Nullable java.util.List<BodyMeasurementEntity> records,
            long excludeId
    ) {
        if (records == null) return null;
        for (BodyMeasurementEntity record : records) {
            if (record != null && !record.isDeleted && record.id != excludeId) {
                return record;
            }
        }
        return null;
    }

    private void refreshPreviousHints() {
        BodyMeasurementEntity prev = previousRecord;
        etWeight.setHint(prev != null && prev.weightKg != null
                ? formatOneDecimal(UnitConverter.fromStorageKg(prev.weightKg, weightUnit)) : "");
        etBodyFat.setHint(prev != null && prev.bodyFatPercent != null
                ? formatOneDecimal(prev.bodyFatPercent) : "");
        etNeck.setHint(formatLengthHint(prev != null ? prev.neckCm : null));
        etChest.setHint(formatLengthHint(prev != null ? prev.chestCm : null));
        etWaist.setHint(formatLengthHint(prev != null ? prev.waistCm : null));
        etHip.setHint(formatLengthHint(prev != null ? prev.hipCm : null));
        Double prevLArm = prev != null ? (prev.leftArmCm != null ? prev.leftArmCm : prev.armCm) : null;
        Double prevRArm = prev != null ? (prev.rightArmCm != null ? prev.rightArmCm : prev.armCm) : null;
        Double prevLThigh = prev != null ? (prev.leftThighCm != null ? prev.leftThighCm : prev.thighCm) : null;
        Double prevRThigh = prev != null ? (prev.rightThighCm != null ? prev.rightThighCm : prev.thighCm) : null;
        etLeftArm.setHint(formatLengthHint(prevLArm));
        etRightArm.setHint(formatLengthHint(prevRArm));
        etLeftForearm.setHint(formatLengthHint(prev != null ? prev.leftForearmCm : null));
        etRightForearm.setHint(formatLengthHint(prev != null ? prev.rightForearmCm : null));
        etLeftThigh.setHint(formatLengthHint(prevLThigh));
        etRightThigh.setHint(formatLengthHint(prevRThigh));
        etLeftCalf.setHint(formatLengthHint(prev != null ? prev.leftCalfCm : null));
        etRightCalf.setHint(formatLengthHint(prev != null ? prev.rightCalfCm : null));
    }

    @NonNull
    private String formatLengthHint(@Nullable Double canonicalCm) {
        if (canonicalCm == null || canonicalCm <= 0) {
            return "";
        }
        return formatOneDecimal(UnitConverter.fromStorageCm(canonicalCm, lengthUnit));
    }

    private void toggleLengthUnit() {
        UiHelper.vibrateClick(this);
        String oldUnit = lengthUnit;
        String newUnit = UnitConverter.UNIT_CM.equals(oldUnit)
                ? UnitConverter.UNIT_IN : UnitConverter.UNIT_CM;
        double currentHeightCm = readHeightCm(oldUnit);

        lengthUnit = newUnit;
        UnitConverter.setPreferredLengthUnit(this, newUnit);
        refreshUnitLabels();

        if (currentHeightCm >= 100.0 && currentHeightCm <= 250.0) {
            if (UnitConverter.UNIT_IN.equals(newUnit)) {
                etHeightFt.setText(String.valueOf(AnthropometricProfileStore.cmToWholeFeet(currentHeightCm)));
                etHeightIn.setText(formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(currentHeightCm)));
            } else {
                etHeightCm.setText(formatOneDecimal(currentHeightCm));
            }
        }

        EditText[] lengthInputs = {
                etNeck, etWaist, etChest, etHip,
                etLeftArm, etRightArm, etLeftForearm, etRightForearm,
                etLeftThigh, etRightThigh, etLeftCalf, etRightCalf
        };
        for (EditText et : lengthInputs) {
            String raw = et.getText() == null ? "" : et.getText().toString().trim().replace(',', '.');
            if (!raw.isEmpty()) {
                try {
                    double oldVal = Double.parseDouble(raw);
                    if (oldVal > 0) {
                        double cmVal = UnitConverter.toStorageCm(oldVal, oldUnit);
                        et.setText(formatOneDecimal(UnitConverter.fromStorageCm(cmVal, newUnit)));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        refreshBodyFatPreview();
    }

    private void showStep(int step) {
        currentStep = Math.max(0, Math.min(2, step));
        layoutStep1.setVisibility(currentStep == 0 ? View.VISIBLE : View.GONE);
        layoutStep2.setVisibility(currentStep == 1 ? View.VISIBLE : View.GONE);
        layoutStep3.setVisibility(currentStep == 2 ? View.VISIBLE : View.GONE);

        styleStepTab(btnStep1, currentStep == 0);
        styleStepTab(btnStep2, currentStep == 1);
        styleStepTab(btnStep3, currentStep == 2);
        btnNextStep.setText(currentStep == 2
                ? R.string.body_editor_back_to_start
                : R.string.body_editor_next_section);
    }

    private void styleStepTab(@NonNull MaterialButton btn, boolean active) {
        if (active) {
            btn.setTypeface(btn.getTypeface(), Typeface.BOLD);
            btn.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.accent_analytics));
            btn.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
            btn.setStrokeWidth(0);
        } else {
            btn.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
            btn.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
            btn.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text));
            btn.setStrokeColorResource(R.color.btn_secondary_stroke);
            btn.setStrokeWidth(dp(1));
        }
    }

    private void refreshGenderButtons() {
        styleStepTab(btnMale, activeGender == Gender.MALE);
        styleStepTab(btnFemale, activeGender == Gender.FEMALE);
    }

    private void attachLiveWatchers() {
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refreshBodyFatPreview();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };
        etHeightCm.addTextChangedListener(watcher);
        etHeightFt.addTextChangedListener(watcher);
        etHeightIn.addTextChangedListener(watcher);
        etAge.addTextChangedListener(watcher);
        etWeight.addTextChangedListener(watcher);
        etNeck.addTextChangedListener(watcher);
        etWaist.addTextChangedListener(watcher);
        etHip.addTextChangedListener(watcher);
        refreshBodyFatPreview();
    }

    private void refreshBodyFatPreview() {
        double hCm = readHeightCm(lengthUnit);
        int age = readIntSafe(etAge);
        AnthropometricProfileStore.Profile liveProfile =
                new AnthropometricProfileStore.Profile(hCm, age, activeGender);
        Double wKg = parsePositiveOrNull(etWeight) != null
                ? UnitConverter.toStorageKg(parsePositiveOrNull(etWeight), weightUnit) : null;
        Double neckCm = toCanonicalCm(parsePositiveOrNull(etNeck));
        Double waistCm = toCanonicalCm(parsePositiveOrNull(etWaist));
        Double hipCm = toCanonicalCm(parsePositiveOrNull(etHip));

        BodyFatCalculator.Estimate est = BodyFatCalculator.computeBoth(
                liveProfile, wKg, neckCm, waistCm, hipCm);
        String navyStr = est.navySealPercent != null
                ? getString(R.string.body_fat_short_navy, est.navySealPercent)
                : getString(R.string.body_fat_legend_navy) + ": —";
        String classicStr = est.classicDeurenbergPercent != null
                ? getString(R.string.body_fat_short_classic, est.classicDeurenbergPercent)
                : getString(R.string.body_fat_legend_classic) + ": —";
        tvBodyFatPreview.setText(navyStr + "   ·   " + classicStr);
    }

    private void attemptSave() {
        ParsedField weight = parseField(etWeight);
        ParsedField neck = parseField(etNeck);
        ParsedField waist = parseField(etWaist);
        ParsedField chest = parseField(etChest);
        ParsedField hip = parseField(etHip);
        ParsedField leftArm = parseField(etLeftArm);
        ParsedField rightArm = parseField(etRightArm);
        ParsedField leftForearm = parseField(etLeftForearm);
        ParsedField rightForearm = parseField(etRightForearm);
        ParsedField leftThigh = parseField(etLeftThigh);
        ParsedField rightThigh = parseField(etRightThigh);
        ParsedField leftCalf = parseField(etLeftCalf);
        ParsedField rightCalf = parseField(etRightCalf);
        ParsedField bodyFat = parseField(etBodyFat);

        if (weight.invalid || neck.invalid || waist.invalid || chest.invalid || hip.invalid
                || leftArm.invalid || rightArm.invalid || leftForearm.invalid || rightForearm.invalid
                || leftThigh.invalid || rightThigh.invalid || leftCalf.invalid || rightCalf.invalid
                || bodyFat.invalid) {
            UiHelper.showToast(this, getString(R.string.body_measurements_error_positive));
            return;
        }
        if (bodyFat.value != null && (bodyFat.value < 1.0 || bodyFat.value > 75.0)) {
            showStep(0);
            etBodyFat.setError(getString(R.string.body_measurements_error_body_fat));
            etBodyFat.requestFocus();
            return;
        }

        double hCm = readHeightCm(lengthUnit);
        int age = readIntSafe(etAge);
        AnthropometricProfileStore.Profile updatedProfile =
                new AnthropometricProfileStore.Profile(hCm, age, activeGender);
        AnthropometricProfileStore.save(this, updatedProfile);

        GymRepository.BodyMeasurementInput input = new GymRepository.BodyMeasurementInput();
        input.dateEpochMillis = dateEpochMillis;
        input.weightKg = weight.value != null ? UnitConverter.toStorageKg(weight.value, weightUnit) : null;
        input.neckCm = toCanonicalCm(neck.value);
        input.waistCm = toCanonicalCm(waist.value);
        input.chestCm = toCanonicalCm(chest.value);
        input.hipCm = toCanonicalCm(hip.value);
        input.leftArmCm = toCanonicalCm(leftArm.value);
        input.rightArmCm = toCanonicalCm(rightArm.value);
        input.leftForearmCm = toCanonicalCm(leftForearm.value);
        input.rightForearmCm = toCanonicalCm(rightForearm.value);
        input.leftThighCm = toCanonicalCm(leftThigh.value);
        input.rightThighCm = toCanonicalCm(rightThigh.value);
        input.leftCalfCm = toCanonicalCm(leftCalf.value);
        input.rightCalfCm = toCanonicalCm(rightCalf.value);
        input.bodyFatPercent = bodyFat.value;
        input.notes = etNotes.getText() == null ? "" : etNotes.getText().toString().trim();

        BodyFatCalculator.Estimate est = BodyFatCalculator.computeBoth(
                updatedProfile, input.weightKg, input.neckCm, input.waistCm, input.hipCm);
        input.navyBodyFatPercent = est.navySealPercent;
        input.classicBodyFatPercent = est.classicDeurenbergPercent;

        if (input.weightKg == null && input.neckCm == null && input.waistCm == null
                && input.chestCm == null && input.hipCm == null
                && input.leftArmCm == null && input.rightArmCm == null
                && input.leftForearmCm == null && input.rightForearmCm == null
                && input.leftThighCm == null && input.rightThighCm == null
                && input.leftCalfCm == null && input.rightCalfCm == null
                && input.bodyFatPercent == null) {
            UiHelper.showToast(this, getString(R.string.body_measurements_error_empty));
            return;
        }

        UiHelper.vibrateSuccess(this);
        if (editingId > 0L) {
            repository.updateBodyMeasurement(editingId, input);
            UiHelper.showToast(this, getString(R.string.body_measurements_updated_toast));
        } else {
            repository.addBodyMeasurement(input);
            UiHelper.showToast(this, getString(R.string.body_measurements_saved_toast));
        }
        finish();
    }

    @Nullable
    private Double toCanonicalCm(@Nullable Double val) {
        return val == null ? null : UnitConverter.toStorageCm(val, lengthUnit);
    }

    private double readHeightCm(@NonNull String activeUnit) {
        if (UnitConverter.UNIT_IN.equals(activeUnit)) {
            int ft = readIntSafe(etHeightFt);
            double in = readDoubleSafe(etHeightIn);
            if (ft <= 0 && in <= 0.0) {
                return 0.0;
            }
            return AnthropometricProfileStore.feetInchesToCm(ft, in);
        }
        return readDoubleSafe(etHeightCm);
    }

    @Nullable
    private static Double parsePositiveOrNull(@NonNull EditText et) {
        ParsedField pf = parseField(et);
        return pf.invalid ? null : pf.value;
    }

    private static final class ParsedField {
        @Nullable
        final Double value;
        final boolean invalid;

        ParsedField(@Nullable Double value, boolean invalid) {
            this.value = value;
            this.invalid = invalid;
        }
    }

    private static ParsedField parseField(@NonNull EditText input) {
        String raw = input.getText() == null ? "" : input.getText().toString().trim().replace(',', '.');
        if (raw.isEmpty()) {
            return new ParsedField(null, false);
        }
        try {
            double v = Double.parseDouble(raw);
            if (!Double.isFinite(v) || v <= 0.0 || v >= 1000.0) {
                return new ParsedField(null, true);
            }
            return new ParsedField(v, false);
        } catch (NumberFormatException ignored) {
            return new ParsedField(null, true);
        }
    }

    private static int readIntSafe(@NonNull EditText et) {
        String raw = et.getText() == null ? "" : et.getText().toString().trim();
        if (raw.isEmpty()) return 0;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static double readDoubleSafe(@NonNull EditText et) {
        String raw = et.getText() == null ? "" : et.getText().toString().trim().replace(',', '.');
        if (raw.isEmpty()) return 0.0;
        try {
            double v = Double.parseDouble(raw);
            return Double.isFinite(v) ? v : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static String formatOneDecimal(double val) {
        return String.format(Locale.US, "%.1f", val);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
