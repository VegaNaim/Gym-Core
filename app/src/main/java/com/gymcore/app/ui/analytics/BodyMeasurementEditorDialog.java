package com.gymcore.app.ui.analytics;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.util.AnthropometricProfileStore;
import com.gymcore.app.util.AnthropometricProfileStore.Gender;
import com.gymcore.app.util.BodyFatCalculator;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.Locale;

/**
 * Scrollable dialog for creating, editing, or deleting a {@link BodyMeasurementEntity}.
 *
 * Features:
 * - Bilateral left/right inputs (arms, forearms, thighs, calves) + neck, waist, chest, hip, weight.
 * - Inline editable anthropometric profile (gender, height in cm or ft/in, age) persisted via
 *   {@link AnthropometricProfileStore}.
 * - Live dual body-fat calculation preview using both U.S. Navy SEAL (log10) and Classical
 *   Deurenberg (BMI) equations, plus optional manual body-fat % entry.
 * - Live KG/LB and CM/IN unit awareness with seamless unit conversion.
 */
public final class BodyMeasurementEditorDialog {

    public interface Callback {
        void onSave(@NonNull GymRepository.BodyMeasurementInput input);

        void onDelete(long id);
    }

    private BodyMeasurementEditorDialog() {
    }

    public static void show(@NonNull Context context,
                            @Nullable BodyMeasurementEntity existing,
                            @NonNull String weightUnit,
                            @NonNull String initialLengthUnit,
                            @Nullable Runnable onLengthUnitToggled,
                            @NonNull Callback callback) {
        final String[] activeLengthUnit = {initialLengthUnit};
        final long[] epochHolder = {
                existing != null && existing.dateEpochMillis > 0L
                        ? existing.dateEpochMillis : System.currentTimeMillis()
        };

        AnthropometricProfileStore.Profile savedProfile = AnthropometricProfileStore.load(context);
        final Gender[] activeGender = {savedProfile.gender};

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 10));
        scroll.addView(root);

        TextView tvHint = new TextView(context);
        tvHint.setText(R.string.body_measurements_optional_hint);
        tvHint.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvHint.setTextSize(12.5f);
        tvHint.setLineSpacing(0f, 1.15f);
        tvHint.setPadding(0, 0, 0, dp(context, 12));
        root.addView(tvHint);

        // 1. Date, Time & Length Unit toggle row
        root.addView(createLabel(context, context.getString(R.string.datetime_label)));

        LinearLayout dtRow = new LinearLayout(context);
        dtRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dtRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtRowParams.setMargins(0, dp(context, 4), 0, dp(context, 12));
        dtRow.setLayoutParams(dtRowParams);

        MaterialButton btnDate = createSecondaryPill(context, DateTimeFormatHelper.formatDateOnly(epochHolder[0]));
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(0, dp(context, 40), 1.3f);
        dateLp.setMargins(0, 0, dp(context, 6), 0);
        btnDate.setLayoutParams(dateLp);

        MaterialButton btnTime = createSecondaryPill(context, DateTimeFormatHelper.formatTimeOnly(epochHolder[0]));
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(0, dp(context, 40), 0.8f);
        timeLp.setMargins(0, 0, dp(context, 6), 0);
        btnTime.setLayoutParams(timeLp);

        MaterialButton btnLengthUnit = createSecondaryPill(context,
                activeLengthUnit[0].toLowerCase(Locale.US));
        btnLengthUnit.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        btnLengthUnit.setStrokeColorResource(R.color.accent_analytics);
        btnLengthUnit.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 54), dp(context, 40)));

        btnDate.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            DateTimeFormatHelper.showDatePicker(
                    context, epochHolder[0], updated -> {
                        epochHolder[0] = updated;
                        btnDate.setText(DateTimeFormatHelper.formatDateOnly(updated));
                    });
        });
        btnTime.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            DateTimeFormatHelper.showTimePicker(
                    context, epochHolder[0], updated -> {
                        epochHolder[0] = updated;
                        btnTime.setText(DateTimeFormatHelper.formatTimeOnly(updated));
                    });
        });

        dtRow.addView(btnDate);
        dtRow.addView(btnTime);
        dtRow.addView(btnLengthUnit);
        root.addView(dtRow);

        // 2. Editable Anthropometric Profile card (Gender, Height cm or ft+in, Age)
        LinearLayout profileCard = new LinearLayout(context);
        profileCard.setOrientation(LinearLayout.VERTICAL);
        profileCard.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        profileCard.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        LinearLayout.LayoutParams profileLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        profileLp.setMargins(0, 0, 0, dp(context, 12));
        profileCard.setLayoutParams(profileLp);

        TextView tvProfileTitle = new TextView(context);
        tvProfileTitle.setText(R.string.anthro_profile_title);
        tvProfileTitle.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        tvProfileTitle.setTextSize(12.5f);
        tvProfileTitle.setTypeface(tvProfileTitle.getTypeface(), Typeface.BOLD);
        tvProfileTitle.setPadding(0, 0, 0, dp(context, 6));
        profileCard.addView(tvProfileTitle);

        // Gender pills
        LinearLayout genderRow = new LinearLayout(context);
        genderRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gLp.setMargins(0, 0, 0, dp(context, 8));
        genderRow.setLayoutParams(gLp);

        MaterialButton btnMale = createSecondaryPill(context, context.getString(R.string.anthro_gender_male));
        LinearLayout.LayoutParams maleLp = new LinearLayout.LayoutParams(0, dp(context, 36), 1f);
        maleLp.setMargins(0, 0, dp(context, 6), 0);
        btnMale.setLayoutParams(maleLp);

        MaterialButton btnFemale = createSecondaryPill(context, context.getString(R.string.anthro_gender_female));
        btnFemale.setLayoutParams(new LinearLayout.LayoutParams(0, dp(context, 36), 1f));
        genderRow.addView(btnMale);
        genderRow.addView(btnFemale);
        profileCard.addView(genderRow);

        // Height (cm OR ft/in) + Age row
        boolean initialImperial = UnitConverter.UNIT_IN.equals(activeLengthUnit[0]);
        TextView lblHeight = createLabel(context, context.getString(
                initialImperial ? R.string.anthro_height_ft_in : R.string.anthro_height_cm));
        EditText etHeightCm = createDecimalInput(context,
                savedProfile.hasValidHeight() ? formatOneDecimal(savedProfile.heightCm) : "");

        LinearLayout heightImperialRow = new LinearLayout(context);
        heightImperialRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText etHeightFt = createIntegerInput(context,
                savedProfile.hasValidHeight()
                        ? String.valueOf(AnthropometricProfileStore.cmToWholeFeet(savedProfile.heightCm)) : "");
        etHeightFt.setHint("ft");
        LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(0, dp(context, 42), 1f);
        ftLp.setMargins(0, 0, dp(context, 4), 0);
        etHeightFt.setLayoutParams(ftLp);

        EditText etHeightIn = createDecimalInput(context,
                savedProfile.hasValidHeight()
                        ? formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(savedProfile.heightCm)) : "");
        etHeightIn.setHint("in");
        etHeightIn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(context, 42), 1f));
        heightImperialRow.addView(etHeightFt);
        heightImperialRow.addView(etHeightIn);

        etHeightCm.setVisibility(initialImperial ? View.GONE : View.VISIBLE);
        heightImperialRow.setVisibility(initialImperial ? View.VISIBLE : View.GONE);

        TextView lblAge = createLabel(context, context.getString(R.string.anthro_age_years));
        EditText etAge = createIntegerInput(context,
                savedProfile.hasValidAge() ? String.valueOf(savedProfile.ageYears) : "");

        LinearLayout heightAgeRow = new LinearLayout(context);
        heightAgeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout leftHeightCol = new LinearLayout(context);
        leftHeightCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lhLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        lhLp.setMargins(0, 0, dp(context, 6), 0);
        leftHeightCol.setLayoutParams(lhLp);
        leftHeightCol.addView(lblHeight);
        leftHeightCol.addView(etHeightCm);
        leftHeightCol.addView(heightImperialRow);

        LinearLayout rightAgeCol = new LinearLayout(context);
        rightAgeCol.setOrientation(LinearLayout.VERTICAL);
        rightAgeCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        rightAgeCol.addView(lblAge);
        rightAgeCol.addView(etAge);

        heightAgeRow.addView(leftHeightCol);
        heightAgeRow.addView(rightAgeCol);
        profileCard.addView(heightAgeRow);
        root.addView(profileCard);

        // 3. Core measurements
        String wSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
        String lSuffix = UnitConverter.UNIT_IN.equals(activeLengthUnit[0]) ? "in" : "cm";

        // Row: Weight + Neck
        TextView lblWeight = createLabel(context, context.getString(R.string.body_measurements_field_weight, wSuffix));
        TextView lblNeck = createLabel(context, context.getString(R.string.body_measurements_field_neck, lSuffix));
        EditText etWeight = createDecimalInput(context,
                existing != null && existing.weightKg != null
                        ? formatOneDecimal(UnitConverter.fromStorageKg(existing.weightKg, weightUnit)) : "");
        EditText etNeck = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.neckCm : null, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblWeight, etWeight, lblNeck, etNeck));

        // Row: Waist + Chest
        TextView lblWaist = createLabel(context, context.getString(R.string.body_measurements_field_waist, lSuffix));
        TextView lblChest = createLabel(context, context.getString(R.string.body_measurements_field_chest, lSuffix));
        EditText etWaist = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.waistCm : null, activeLengthUnit[0]));
        EditText etChest = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.chestCm : null, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblWaist, etWaist, lblChest, etChest));

        // Row: Hip (single width)
        TextView lblHip = createLabel(context, context.getString(R.string.body_measurements_field_hip, lSuffix));
        EditText etHip = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.hipCm : null, activeLengthUnit[0]));
        root.addView(createSingleLabeledFieldRow(context, lblHip, etHip));

        // 4. Bilateral Limbs (Left / Right)
        TextView tvBilateralHeader = createSectionHeading(context,
                context.getString(R.string.body_measurements_bilateral_section));
        root.addView(tvBilateralHeader);

        // Pre-fill legacy armCm/thighCm into both sides when editing a v11 record without L/R
        Double initLeftArm = existing == null ? null
                : (existing.leftArmCm != null ? existing.leftArmCm : existing.armCm);
        Double initRightArm = existing == null ? null
                : (existing.rightArmCm != null ? existing.rightArmCm : existing.armCm);
        Double initLeftThigh = existing == null ? null
                : (existing.leftThighCm != null ? existing.leftThighCm : existing.thighCm);
        Double initRightThigh = existing == null ? null
                : (existing.rightThighCm != null ? existing.rightThighCm : existing.thighCm);

        TextView lblLeftArm = createLabel(context, context.getString(R.string.body_measurements_field_left_arm, lSuffix));
        TextView lblRightArm = createLabel(context, context.getString(R.string.body_measurements_field_right_arm, lSuffix));
        EditText etLeftArm = createDecimalInput(context, formatOptionalLength(initLeftArm, activeLengthUnit[0]));
        EditText etRightArm = createDecimalInput(context, formatOptionalLength(initRightArm, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblLeftArm, etLeftArm, lblRightArm, etRightArm));

        TextView lblLeftForearm = createLabel(context, context.getString(R.string.body_measurements_field_left_forearm, lSuffix));
        TextView lblRightForearm = createLabel(context, context.getString(R.string.body_measurements_field_right_forearm, lSuffix));
        EditText etLeftForearm = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.leftForearmCm : null, activeLengthUnit[0]));
        EditText etRightForearm = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.rightForearmCm : null, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblLeftForearm, etLeftForearm, lblRightForearm, etRightForearm));

        TextView lblLeftThigh = createLabel(context, context.getString(R.string.body_measurements_field_left_thigh, lSuffix));
        TextView lblRightThigh = createLabel(context, context.getString(R.string.body_measurements_field_right_thigh, lSuffix));
        EditText etLeftThigh = createDecimalInput(context, formatOptionalLength(initLeftThigh, activeLengthUnit[0]));
        EditText etRightThigh = createDecimalInput(context, formatOptionalLength(initRightThigh, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblLeftThigh, etLeftThigh, lblRightThigh, etRightThigh));

        TextView lblLeftCalf = createLabel(context, context.getString(R.string.body_measurements_field_left_calf, lSuffix));
        TextView lblRightCalf = createLabel(context, context.getString(R.string.body_measurements_field_right_calf, lSuffix));
        EditText etLeftCalf = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.leftCalfCm : null, activeLengthUnit[0]));
        EditText etRightCalf = createDecimalInput(context,
                formatOptionalLength(existing != null ? existing.rightCalfCm : null, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblLeftCalf, etLeftCalf, lblRightCalf, etRightCalf));

        // 5. Live Automatic Body Fat Calculation Card (Navy SEAL + Classical Deurenberg)
        LinearLayout bfCard = new LinearLayout(context);
        bfCard.setOrientation(LinearLayout.VERTICAL);
        bfCard.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        bfCard.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        LinearLayout.LayoutParams bfLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bfLp.setMargins(0, dp(context, 2), 0, dp(context, 10));
        bfCard.setLayoutParams(bfLp);

        TextView tvBfHeader = new TextView(context);
        tvBfHeader.setText(R.string.body_fat_auto_header);
        tvBfHeader.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        tvBfHeader.setTextSize(12.5f);
        tvBfHeader.setTypeface(tvBfHeader.getTypeface(), Typeface.BOLD);
        bfCard.addView(tvBfHeader);

        TextView tvNavyPreview = new TextView(context);
        tvNavyPreview.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvNavyPreview.setTextSize(12.5f);
        tvNavyPreview.setLineSpacing(0f, 1.15f);
        tvNavyPreview.setPadding(0, dp(context, 5), 0, 0);
        bfCard.addView(tvNavyPreview);

        TextView tvClassicPreview = new TextView(context);
        tvClassicPreview.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvClassicPreview.setTextSize(12.5f);
        tvClassicPreview.setLineSpacing(0f, 1.15f);
        tvClassicPreview.setPadding(0, dp(context, 4), 0, 0);
        bfCard.addView(tvClassicPreview);
        root.addView(bfCard);

        // Manual optional body fat %
        TextView lblBodyFat = createLabel(context, context.getString(R.string.body_measurements_field_body_fat_manual));
        EditText etBodyFat = createDecimalInput(context,
                existing != null && existing.bodyFatPercent != null
                        ? formatOneDecimal(existing.bodyFatPercent) : "");
        root.addView(createSingleLabeledFieldRow(context, lblBodyFat, etBodyFat));

        // Notes
        EditText etNotes = new EditText(context);
        etNotes.setHint(R.string.body_measurements_field_notes);
        etNotes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etNotes.setText(existing != null && existing.notes != null ? existing.notes : "");
        etNotes.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etNotes.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etNotes.setTextSize(13.5f);
        etNotes.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etNotes.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        LinearLayout.LayoutParams notesLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        notesLp.setMargins(0, dp(context, 6), 0, dp(context, 4));
        etNotes.setLayoutParams(notesLp);
        root.addView(etNotes);

        // Live body-fat preview updater
        Runnable refreshGenderButtons = () -> {
            styleGenderPill(context, btnMale, activeGender[0] == Gender.MALE);
            styleGenderPill(context, btnFemale, activeGender[0] == Gender.FEMALE);
        };

        Runnable refreshBodyFatPreview = () -> {
            double hCm = readHeightCm(activeLengthUnit[0], etHeightCm, etHeightFt, etHeightIn);
            int age = readAgeYears(etAge);
            AnthropometricProfileStore.Profile liveProfile =
                    new AnthropometricProfileStore.Profile(hCm, age, activeGender[0]);
            ParsedDouble w = parseField(etWeight);
            ParsedDouble n = parseField(etNeck);
            ParsedDouble wa = parseField(etWaist);
            ParsedDouble hi = parseField(etHip);

            Double wKg = (!w.invalid && w.value != null)
                    ? UnitConverter.toStorageKg(w.value, weightUnit) : null;
            Double nCm = (!n.invalid && n.value != null)
                    ? UnitConverter.toStorageCm(n.value, activeLengthUnit[0]) : null;
            Double waCm = (!wa.invalid && wa.value != null)
                    ? UnitConverter.toStorageCm(wa.value, activeLengthUnit[0]) : null;
            Double hiCm = (!hi.invalid && hi.value != null)
                    ? UnitConverter.toStorageCm(hi.value, activeLengthUnit[0]) : null;

            BodyFatCalculator.Estimate est = BodyFatCalculator.computeBoth(
                    liveProfile, wKg, nCm, waCm, hiCm);

            if (est.navySealPercent != null) {
                tvNavyPreview.setText(context.getString(
                        R.string.body_fat_navy_value, est.navySealPercent));
                tvNavyPreview.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            } else {
                tvNavyPreview.setText(activeGender[0] == Gender.FEMALE
                        ? R.string.body_fat_navy_missing_female
                        : R.string.body_fat_navy_missing_male);
                tvNavyPreview.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            }

            if (est.classicDeurenbergPercent != null && est.bmi != null) {
                tvClassicPreview.setText(context.getString(
                        R.string.body_fat_classic_value, est.classicDeurenbergPercent, est.bmi));
                tvClassicPreview.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            } else {
                tvClassicPreview.setText(R.string.body_fat_classic_missing);
                tvClassicPreview.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            }
        };

        refreshGenderButtons.run();
        refreshBodyFatPreview.run();

        btnMale.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            activeGender[0] = Gender.MALE;
            refreshGenderButtons.run();
            refreshBodyFatPreview.run();
        });
        btnFemale.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            activeGender[0] = Gender.FEMALE;
            refreshGenderButtons.run();
            refreshBodyFatPreview.run();
        });

        TextWatcher liveWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refreshBodyFatPreview.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };
        etHeightCm.addTextChangedListener(liveWatcher);
        etHeightFt.addTextChangedListener(liveWatcher);
        etHeightIn.addTextChangedListener(liveWatcher);
        etAge.addTextChangedListener(liveWatcher);
        etWeight.addTextChangedListener(liveWatcher);
        etNeck.addTextChangedListener(liveWatcher);
        etWaist.addTextChangedListener(liveWatcher);
        etHip.addTextChangedListener(liveWatcher);

        // Live CM / IN unit switcher converting all lengths AND height seamlessly
        EditText[] lengthInputs = {
                etNeck, etWaist, etChest, etHip,
                etLeftArm, etRightArm, etLeftForearm, etRightForearm,
                etLeftThigh, etRightThigh, etLeftCalf, etRightCalf
        };
        btnLengthUnit.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            String oldUnit = activeLengthUnit[0];
            String newUnit = UnitConverter.UNIT_CM.equals(oldUnit)
                    ? UnitConverter.UNIT_IN : UnitConverter.UNIT_CM;
            double currentHeightCm = readHeightCm(oldUnit, etHeightCm, etHeightFt, etHeightIn);

            activeLengthUnit[0] = newUnit;
            UnitConverter.setPreferredLengthUnit(context, newUnit);
            boolean nowImperial = UnitConverter.UNIT_IN.equals(newUnit);
            String newSuffix = nowImperial ? "in" : "cm";
            btnLengthUnit.setText(newSuffix);

            // Switch height display
            lblHeight.setText(nowImperial ? R.string.anthro_height_ft_in : R.string.anthro_height_cm);
            etHeightCm.setVisibility(nowImperial ? View.GONE : View.VISIBLE);
            heightImperialRow.setVisibility(nowImperial ? View.VISIBLE : View.GONE);
            if (currentHeightCm >= 100.0 && currentHeightCm <= 250.0) {
                if (nowImperial) {
                    etHeightFt.setText(String.valueOf(AnthropometricProfileStore.cmToWholeFeet(currentHeightCm)));
                    etHeightIn.setText(formatOneDecimal(AnthropometricProfileStore.cmToRemainingInches(currentHeightCm)));
                } else {
                    etHeightCm.setText(formatOneDecimal(currentHeightCm));
                }
            }

            lblNeck.setText(context.getString(R.string.body_measurements_field_neck, newSuffix));
            lblWaist.setText(context.getString(R.string.body_measurements_field_waist, newSuffix));
            lblChest.setText(context.getString(R.string.body_measurements_field_chest, newSuffix));
            lblHip.setText(context.getString(R.string.body_measurements_field_hip, newSuffix));
            lblLeftArm.setText(context.getString(R.string.body_measurements_field_left_arm, newSuffix));
            lblRightArm.setText(context.getString(R.string.body_measurements_field_right_arm, newSuffix));
            lblLeftForearm.setText(context.getString(R.string.body_measurements_field_left_forearm, newSuffix));
            lblRightForearm.setText(context.getString(R.string.body_measurements_field_right_forearm, newSuffix));
            lblLeftThigh.setText(context.getString(R.string.body_measurements_field_left_thigh, newSuffix));
            lblRightThigh.setText(context.getString(R.string.body_measurements_field_right_thigh, newSuffix));
            lblLeftCalf.setText(context.getString(R.string.body_measurements_field_left_calf, newSuffix));
            lblRightCalf.setText(context.getString(R.string.body_measurements_field_right_calf, newSuffix));

            for (EditText field : lengthInputs) {
                String raw = field.getText() == null ? "" : field.getText().toString().trim().replace(',', '.');
                if (!raw.isEmpty()) {
                    try {
                        double val = Double.parseDouble(raw);
                        if (val > 0) {
                            double cm = UnitConverter.toStorageCm(val, oldUnit);
                            field.setText(formatOneDecimal(UnitConverter.fromStorageCm(cm, newUnit)));
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            refreshBodyFatPreview.run();
            if (onLengthUnitToggled != null) {
                onLengthUnitToggled.run();
            }
        });

        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(existing == null
                        ? R.string.body_measurements_new_title
                        : R.string.body_measurements_edit_title)
                .setView(scroll)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .setPositiveButton(R.string.common_save, null);

        if (existing != null) {
            builder.setNeutralButton(R.string.common_delete, (d, w) -> {
                UiHelper.vibrateClick(context);
                new AlertDialog.Builder(context)
                        .setTitle(R.string.body_measurements_delete_title)
                        .setMessage(R.string.body_measurements_delete_msg)
                        .setPositiveButton(R.string.common_delete, (d2, w2) -> {
                            UiHelper.vibrateSuccess(context);
                            callback.onDelete(existing.id);
                        })
                        .setNegativeButton(R.string.common_cancel, (d2, w2) -> UiHelper.vibrateClick(context))
                        .show();
            });
        }

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    ParsedDouble weight = parseField(etWeight);
                    ParsedDouble neck = parseField(etNeck);
                    ParsedDouble waist = parseField(etWaist);
                    ParsedDouble chest = parseField(etChest);
                    ParsedDouble hip = parseField(etHip);
                    ParsedDouble leftArm = parseField(etLeftArm);
                    ParsedDouble rightArm = parseField(etRightArm);
                    ParsedDouble leftForearm = parseField(etLeftForearm);
                    ParsedDouble rightForearm = parseField(etRightForearm);
                    ParsedDouble leftThigh = parseField(etLeftThigh);
                    ParsedDouble rightThigh = parseField(etRightThigh);
                    ParsedDouble leftCalf = parseField(etLeftCalf);
                    ParsedDouble rightCalf = parseField(etRightCalf);
                    ParsedDouble bodyFat = parseField(etBodyFat);

                    if (weight.invalid || neck.invalid || waist.invalid || chest.invalid || hip.invalid
                            || leftArm.invalid || rightArm.invalid || leftForearm.invalid || rightForearm.invalid
                            || leftThigh.invalid || rightThigh.invalid || leftCalf.invalid || rightCalf.invalid
                            || bodyFat.invalid) {
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_error_positive));
                        return;
                    }
                    if (bodyFat.value != null && (bodyFat.value < 1.0 || bodyFat.value > 75.0)) {
                        etBodyFat.setError(context.getString(R.string.body_measurements_error_body_fat));
                        etBodyFat.requestFocus();
                        return;
                    }

                    // Persist updated anthropometric profile if user entered height/age/gender
                    double hCm = readHeightCm(activeLengthUnit[0], etHeightCm, etHeightFt, etHeightIn);
                    int age = readAgeYears(etAge);
                    AnthropometricProfileStore.Profile updatedProfile =
                            new AnthropometricProfileStore.Profile(hCm, age, activeGender[0]);
                    AnthropometricProfileStore.save(context, updatedProfile);

                    GymRepository.BodyMeasurementInput input = new GymRepository.BodyMeasurementInput();
                    input.dateEpochMillis = epochHolder[0];
                    input.weightKg = weight.value != null ? UnitConverter.toStorageKg(weight.value, weightUnit) : null;
                    input.neckCm = toCanonicalCm(neck.value, activeLengthUnit[0]);
                    input.waistCm = toCanonicalCm(waist.value, activeLengthUnit[0]);
                    input.chestCm = toCanonicalCm(chest.value, activeLengthUnit[0]);
                    input.hipCm = toCanonicalCm(hip.value, activeLengthUnit[0]);
                    input.leftArmCm = toCanonicalCm(leftArm.value, activeLengthUnit[0]);
                    input.rightArmCm = toCanonicalCm(rightArm.value, activeLengthUnit[0]);
                    input.leftForearmCm = toCanonicalCm(leftForearm.value, activeLengthUnit[0]);
                    input.rightForearmCm = toCanonicalCm(rightForearm.value, activeLengthUnit[0]);
                    input.leftThighCm = toCanonicalCm(leftThigh.value, activeLengthUnit[0]);
                    input.rightThighCm = toCanonicalCm(rightThigh.value, activeLengthUnit[0]);
                    input.leftCalfCm = toCanonicalCm(leftCalf.value, activeLengthUnit[0]);
                    input.rightCalfCm = toCanonicalCm(rightCalf.value, activeLengthUnit[0]);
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
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_error_empty));
                        return;
                    }

                    UiHelper.vibrateSuccess(context);
                    dialog.dismiss();
                    callback.onSave(input);
                }));
        dialog.show();
        DialogInsetsHelper.configureCenteredAlertDialog(dialog);
    }

    @Nullable
    private static Double toCanonicalCm(@Nullable Double val, @NonNull String unit) {
        return val == null ? null : UnitConverter.toStorageCm(val, unit);
    }

    private static double readHeightCm(@NonNull String lengthUnit,
                                       @NonNull EditText etHeightCm,
                                       @NonNull EditText etHeightFt,
                                       @NonNull EditText etHeightIn) {
        if (UnitConverter.UNIT_IN.equals(lengthUnit)) {
            int ft = readIntSafe(etHeightFt);
            double in = readDoubleSafe(etHeightIn);
            if (ft <= 0 && in <= 0.0) {
                return 0.0;
            }
            return AnthropometricProfileStore.feetInchesToCm(ft, in);
        }
        return readDoubleSafe(etHeightCm);
    }

    private static int readAgeYears(@NonNull EditText etAge) {
        return readIntSafe(etAge);
    }

    private static int readIntSafe(@NonNull EditText field) {
        String raw = field.getText() == null ? "" : field.getText().toString().trim();
        if (raw.isEmpty()) return 0;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static double readDoubleSafe(@NonNull EditText field) {
        String raw = field.getText() == null ? "" : field.getText().toString().trim().replace(',', '.');
        if (raw.isEmpty()) return 0.0;
        try {
            double v = Double.parseDouble(raw);
            return Double.isFinite(v) && v > 0.0 ? v : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static void styleGenderPill(@NonNull Context context, @NonNull MaterialButton btn, boolean active) {
        if (active) {
            btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_analytics));
            btn.setTextColor(ContextCompat.getColor(context, R.color.bg_dark));
            btn.setStrokeWidth(0);
        } else {
            btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            btn.setStrokeColorResource(R.color.btn_secondary_stroke);
            btn.setStrokeWidth(dp(context, 1));
        }
    }

    private static final class ParsedDouble {
        @Nullable
        final Double value;
        final boolean invalid;

        ParsedDouble(@Nullable Double value, boolean invalid) {
            this.value = value;
            this.invalid = invalid;
        }
    }

    private static ParsedDouble parseField(@NonNull EditText field) {
        String raw = field.getText() == null ? "" : field.getText().toString().trim().replace(',', '.');
        if (raw.isEmpty()) {
            return new ParsedDouble(null, false);
        }
        try {
            double v = Double.parseDouble(raw);
            if (!Double.isFinite(v) || v <= 0.0 || v >= 1000.0) {
                return new ParsedDouble(null, true);
            }
            return new ParsedDouble(v, false);
        } catch (NumberFormatException e) {
            return new ParsedDouble(null, true);
        }
    }

    private static String formatOptionalLength(@Nullable Double cm, @NonNull String unit) {
        return cm == null ? "" : formatOneDecimal(UnitConverter.fromStorageCm(cm, unit));
    }

    private static String formatOneDecimal(double val) {
        return String.format(Locale.US, "%.1f", val);
    }

    private static TextView createSectionHeading(@NonNull Context context, @NonNull String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tv.setTextSize(13f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setPadding(0, dp(context, 4), 0, dp(context, 8));
        return tv;
    }

    private static TextView createLabel(@NonNull Context context, @NonNull String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tv.setTextSize(11.5f);
        tv.setMaxLines(1);
        tv.setPadding(dp(context, 2), 0, 0, dp(context, 4));
        return tv;
    }

    private static EditText createDecimalInput(@NonNull Context context, @NonNull String initialValue) {
        EditText et = new EditText(context);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText(initialValue);
        et.setHint("—");
        et.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        et.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        et.setTextSize(14f);
        et.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        et.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
        et.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 42)));
        return et;
    }

    private static EditText createIntegerInput(@NonNull Context context, @NonNull String initialValue) {
        EditText et = createDecimalInput(context, initialValue);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        return et;
    }

    private static LinearLayout createTwoLabeledFieldRow(@NonNull Context context,
                                                         @NonNull TextView label1, @NonNull EditText input1,
                                                         @NonNull TextView label2, @NonNull EditText input2) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, 0, 0, dp(context, 10));
        row.setLayoutParams(rowLp);

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.setMargins(0, 0, dp(context, 6), 0);
        left.setLayoutParams(leftLp);
        left.addView(label1);
        left.addView(input1);

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.setMargins(dp(context, 6), 0, 0, 0);
        right.setLayoutParams(rightLp);
        right.addView(label2);
        right.addView(input2);

        row.addView(left);
        row.addView(right);
        return row;
    }

    private static LinearLayout createSingleLabeledFieldRow(@NonNull Context context,
                                                            @NonNull TextView label,
                                                            @NonNull EditText input) {
        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(context, 10));
        col.setLayoutParams(lp);
        col.addView(label);
        col.addView(input);
        return col;
    }

    private static MaterialButton createSecondaryPill(@NonNull Context context, @NonNull String label) {
        MaterialButton btn = new MaterialButton(context);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(12.5f);
        btn.setTypeface(btn.getTypeface(), Typeface.BOLD);
        btn.setSingleLine(true);
        btn.setInsetTop(0);
        btn.setInsetBottom(0);
        btn.setMinWidth(0);
        btn.setMinHeight(0);
        btn.setPadding(dp(context, 8), 0, dp(context, 8), 0);
        btn.setCornerRadius(dp(context, 10));
        btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        btn.setStrokeColorResource(R.color.btn_secondary_stroke);
        btn.setStrokeWidth(dp(context, 1));
        return btn;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
