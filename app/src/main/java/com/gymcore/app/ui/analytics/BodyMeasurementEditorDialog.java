package com.gymcore.app.ui.analytics;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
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
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.Locale;

/**
 * Scrollable dialog for creating, editing, or deleting a {@link BodyMeasurementEntity}.
 * All fields are optional individually (at least one valid measurement required), inputs accept
 * active KG/LB and CM/IN units with live unit switching, and canonical kg/cm values are returned.
 */
public final class BodyMeasurementEditorDialog {

    public interface Callback {
        void onSave(long dateEpochMillis,
                    @Nullable Double weightKg,
                    @Nullable Double waistCm,
                    @Nullable Double chestCm,
                    @Nullable Double hipCm,
                    @Nullable Double armCm,
                    @Nullable Double thighCm,
                    @Nullable Double bodyFatPercent,
                    @NonNull String notes);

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

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 8));
        scroll.addView(root);

        TextView tvHint = new TextView(context);
        tvHint.setText(R.string.body_measurements_optional_hint);
        tvHint.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvHint.setTextSize(12.5f);
        tvHint.setLineSpacing(0f, 1.15f);
        tvHint.setPadding(0, 0, 0, dp(context, 12));
        root.addView(tvHint);

        // Date & Time row
        TextView lblDateTime = createLabel(context, context.getString(R.string.datetime_label));
        root.addView(lblDateTime);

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

        btnDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                context, epochHolder[0], updated -> {
                    epochHolder[0] = updated;
                    btnDate.setText(DateTimeFormatHelper.formatDateOnly(updated));
                }));
        btnTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                context, epochHolder[0], updated -> {
                    epochHolder[0] = updated;
                    btnTime.setText(DateTimeFormatHelper.formatTimeOnly(updated));
                }));

        dtRow.addView(btnDate);
        dtRow.addView(btnTime);
        dtRow.addView(btnLengthUnit);
        root.addView(dtRow);

        String wSuffix = UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
        String lSuffix = UnitConverter.UNIT_IN.equals(activeLengthUnit[0]) ? "in" : "cm";

        // Row 1: Weight + Body Fat %
        EditText etWeight = createDecimalInput(context,
                existing != null && existing.weightKg != null
                        ? formatOneDecimal(UnitConverter.fromStorageKg(existing.weightKg, weightUnit)) : "");
        EditText etBodyFat = createDecimalInput(context,
                existing != null && existing.bodyFatPercent != null
                        ? formatOneDecimal(existing.bodyFatPercent) : "");
        root.addView(createTwoFieldRow(context,
                context.getString(R.string.body_measurements_field_weight, wSuffix), etWeight,
                context.getString(R.string.body_measurements_field_body_fat), etBodyFat));

        // Row 2: Waist + Chest
        TextView lblWaist = createLabel(context, context.getString(R.string.body_measurements_field_waist, lSuffix));
        TextView lblChest = createLabel(context, context.getString(R.string.body_measurements_field_chest, lSuffix));
        EditText etWaist = createDecimalInput(context, formatOptionalLength(existing != null ? existing.waistCm : null, activeLengthUnit[0]));
        EditText etChest = createDecimalInput(context, formatOptionalLength(existing != null ? existing.chestCm : null, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblWaist, etWaist, lblChest, etChest));

        // Row 3: Hip + Arm
        TextView lblHip = createLabel(context, context.getString(R.string.body_measurements_field_hip, lSuffix));
        TextView lblArm = createLabel(context, context.getString(R.string.body_measurements_field_arm, lSuffix));
        EditText etHip = createDecimalInput(context, formatOptionalLength(existing != null ? existing.hipCm : null, activeLengthUnit[0]));
        EditText etArm = createDecimalInput(context, formatOptionalLength(existing != null ? existing.armCm : null, activeLengthUnit[0]));
        root.addView(createTwoLabeledFieldRow(context, lblHip, etHip, lblArm, etArm));

        // Row 4: Thigh (single left column + spacer for clean grid)
        TextView lblThigh = createLabel(context, context.getString(R.string.body_measurements_field_thigh, lSuffix));
        EditText etThigh = createDecimalInput(context, formatOptionalLength(existing != null ? existing.thighCm : null, activeLengthUnit[0]));
        root.addView(createSingleLabeledFieldRow(context, lblThigh, etThigh));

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
        notesLp.setMargins(0, dp(context, 10), 0, dp(context, 4));
        etNotes.setLayoutParams(notesLp);
        root.addView(etNotes);

        // Live CM / IN toggle converting any currently entered values seamlessly
        EditText[] lengthInputs = {etWaist, etChest, etHip, etArm, etThigh};
        btnLengthUnit.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            String oldUnit = activeLengthUnit[0];
            String newUnit = UnitConverter.UNIT_CM.equals(oldUnit)
                    ? UnitConverter.UNIT_IN : UnitConverter.UNIT_CM;
            activeLengthUnit[0] = newUnit;
            UnitConverter.setPreferredLengthUnit(context, newUnit);
            String newSuffix = UnitConverter.UNIT_IN.equals(newUnit) ? "in" : "cm";
            btnLengthUnit.setText(newSuffix);
            lblWaist.setText(context.getString(R.string.body_measurements_field_waist, newSuffix));
            lblChest.setText(context.getString(R.string.body_measurements_field_chest, newSuffix));
            lblHip.setText(context.getString(R.string.body_measurements_field_hip, newSuffix));
            lblArm.setText(context.getString(R.string.body_measurements_field_arm, newSuffix));
            lblThigh.setText(context.getString(R.string.body_measurements_field_thigh, newSuffix));
            for (EditText field : lengthInputs) {
                String raw = field.getText().toString().trim();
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
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
            });
        }

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    ParsedDouble weight = parseField(etWeight);
                    ParsedDouble waist = parseField(etWaist);
                    ParsedDouble chest = parseField(etChest);
                    ParsedDouble hip = parseField(etHip);
                    ParsedDouble arm = parseField(etArm);
                    ParsedDouble thigh = parseField(etThigh);
                    ParsedDouble bodyFat = parseField(etBodyFat);

                    if (weight.invalid || waist.invalid || chest.invalid
                            || hip.invalid || arm.invalid || thigh.invalid || bodyFat.invalid) {
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_error_positive));
                        return;
                    }
                    if (bodyFat.value != null && (bodyFat.value < 1.0 || bodyFat.value > 75.0)) {
                        etBodyFat.setError(context.getString(R.string.body_measurements_error_body_fat));
                        etBodyFat.requestFocus();
                        return;
                    }
                    Double weightKg = weight.value != null
                            ? UnitConverter.toStorageKg(weight.value, weightUnit) : null;
                    Double waistCm = waist.value != null
                            ? UnitConverter.toStorageCm(waist.value, activeLengthUnit[0]) : null;
                    Double chestCm = chest.value != null
                            ? UnitConverter.toStorageCm(chest.value, activeLengthUnit[0]) : null;
                    Double hipCm = hip.value != null
                            ? UnitConverter.toStorageCm(hip.value, activeLengthUnit[0]) : null;
                    Double armCm = arm.value != null
                            ? UnitConverter.toStorageCm(arm.value, activeLengthUnit[0]) : null;
                    Double thighCm = thigh.value != null
                            ? UnitConverter.toStorageCm(thigh.value, activeLengthUnit[0]) : null;

                    if (weightKg == null && waistCm == null && chestCm == null && hipCm == null
                            && armCm == null && thighCm == null && bodyFat.value == null) {
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_error_empty));
                        return;
                    }

                    UiHelper.vibrateSuccess(context);
                    dialog.dismiss();
                    callback.onSave(
                            epochHolder[0],
                            weightKg, waistCm, chestCm, hipCm, armCm, thighCm,
                            bodyFat.value,
                            etNotes.getText().toString().trim()
                    );
                }));
        dialog.show();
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

    private static TextView createLabel(@NonNull Context context, @NonNull String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tv.setTextSize(12f);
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

    private static LinearLayout createTwoFieldRow(@NonNull Context context,
                                                  @NonNull String label1, @NonNull EditText input1,
                                                  @NonNull String label2, @NonNull EditText input2) {
        return createTwoLabeledFieldRow(context,
                createLabel(context, label1), input1,
                createLabel(context, label2), input2);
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
        lp.setMargins(0, 0, 0, dp(context, 6));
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
