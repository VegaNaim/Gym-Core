package com.gymcore.app.ui.analytics;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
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
import com.gymcore.app.util.BodyMeasurementAnalytics;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.Locale;

/**
 * Dedicated full-screen detail view for a single {@link BodyMeasurementEntity}.
 * Organizes body composition, torso, bilateral limb symmetry (Left vs. Right + Δ), and notes
 * into clean cards with Edit &amp; Delete actions.
 */
public class BodyMeasurementDetailActivity extends AppCompatActivity {

    public static final String EXTRA_MEASUREMENT_ID = "extra_measurement_id";

    private GymRepository repository;
    private long measurementId;
    private String weightUnit;
    private String lengthUnit;
    @Nullable
    private BodyMeasurementEntity currentEntity;

    private TextView tvDateTime;
    private MaterialButton btnUnitToggle;
    private LinearLayout layoutCompositionRows;
    private LinearLayout layoutTorsoRows;
    private LinearLayout layoutLimbsRows;
    private View cardNotes;
    private TextView tvNotes;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_body_measurement_detail);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootBodyDetail));

        measurementId = getIntent().getLongExtra(EXTRA_MEASUREMENT_ID, -1L);
        if (measurementId <= 0L) {
            finish();
            return;
        }

        repository = new GymRepository(getApplication());
        weightUnit = UnitConverter.getPreferredUnit(this);
        lengthUnit = UnitConverter.getPreferredLengthUnit(this);

        MaterialButton btnBack = findViewById(R.id.btnDetailBack);
        tvDateTime = findViewById(R.id.tvDetailDateTime);
        btnUnitToggle = findViewById(R.id.btnDetailUnitToggle);
        layoutCompositionRows = findViewById(R.id.layoutDetailCompositionRows);
        layoutTorsoRows = findViewById(R.id.layoutDetailTorsoRows);
        layoutLimbsRows = findViewById(R.id.layoutDetailLimbsRows);
        cardNotes = findViewById(R.id.cardDetailNotes);
        tvNotes = findViewById(R.id.tvDetailNotes);
        MaterialButton btnDelete = findViewById(R.id.btnDetailDelete);
        MaterialButton btnEdit = findViewById(R.id.btnDetailEdit);

        UiHelper.attachPressAnimation(btnBack, btnUnitToggle, btnDelete, btnEdit);
        updateUnitButton();

        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            finish();
        });

        btnUnitToggle.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            lengthUnit = UnitConverter.UNIT_CM.equals(lengthUnit)
                    ? UnitConverter.UNIT_IN : UnitConverter.UNIT_CM;
            UnitConverter.setPreferredLengthUnit(this, lengthUnit);
            updateUnitButton();
            if (currentEntity != null) {
                renderEntity(currentEntity);
            }
        });

        btnEdit.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            Intent intent = new Intent(this, BodyMeasurementEditorActivity.class);
            intent.putExtra(BodyMeasurementEditorActivity.EXTRA_MEASUREMENT_ID, measurementId);
            startActivity(intent);
        });

        btnDelete.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            AlertDialog confirm = new AlertDialog.Builder(this)
                    .setTitle(R.string.body_measurements_delete_title)
                    .setMessage(R.string.body_measurements_delete_msg)
                    .setPositiveButton(R.string.common_delete, (d, w) -> {
                        UiHelper.vibrateSuccess(this);
                        repository.deleteBodyMeasurement(measurementId);
                        UiHelper.showToast(this, getString(R.string.body_measurements_deleted_toast));
                        finish();
                    })
                    .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(this))
                    .create();
            confirm.show();
            DialogInsetsHelper.configureCenteredAlertDialog(confirm);
        });

        repository.observeBodyMeasurementById(measurementId).observe(this, entity -> {
            if (entity == null) {
                if (currentEntity != null) {
                    finish();
                }
                return;
            }
            currentEntity = entity;
            renderEntity(entity);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        weightUnit = UnitConverter.getPreferredUnit(this);
        lengthUnit = UnitConverter.getPreferredLengthUnit(this);
        updateUnitButton();
        if (currentEntity != null) {
            renderEntity(currentEntity);
        }
    }

    private void updateUnitButton() {
        btnUnitToggle.setText(lengthUnit.toLowerCase(Locale.US));
    }

    private void renderEntity(@NonNull BodyMeasurementEntity entity) {
        tvDateTime.setText(DateTimeFormatHelper.formatDateTime(entity.dateEpochMillis));

        // 1. Body Composition
        layoutCompositionRows.removeAllViews();
        addKeyValueRow(layoutCompositionRows,
                getString(R.string.body_measurements_metric_weight),
                entity.weightKg != null ? UnitConverter.formatWeight(entity.weightKg, weightUnit) : "—");

        AnthropometricProfileStore.Profile profile = AnthropometricProfileStore.load(this);
        if (entity.weightKg != null && entity.weightKg > 0 && profile.heightCm >= 100.0) {
            double heightM = profile.heightCm / 100.0;
            double bmi = entity.weightKg / (heightM * heightM);
            addKeyValueRow(layoutCompositionRows,
                    getString(R.string.body_detail_bmi),
                    String.format(Locale.US, "%.1f", bmi));
        }

        addKeyValueRow(layoutCompositionRows,
                getString(R.string.body_fat_legend_navy),
                entity.navyBodyFatPercent != null
                        ? String.format(Locale.US, "%.1f %%", entity.navyBodyFatPercent) : "—");
        addKeyValueRow(layoutCompositionRows,
                getString(R.string.body_fat_legend_classic),
                entity.classicBodyFatPercent != null
                        ? String.format(Locale.US, "%.1f %%", entity.classicBodyFatPercent) : "—");
        addKeyValueRow(layoutCompositionRows,
                getString(R.string.body_fat_legend_manual),
                entity.bodyFatPercent != null
                        ? String.format(Locale.US, "%.1f %%", entity.bodyFatPercent) : "—");

        // 2. Torso
        layoutTorsoRows.removeAllViews();
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_neck), formatLen(entity.neckCm));
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_chest), formatLen(entity.chestCm));
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_waist), formatLen(entity.waistCm));
        addKeyValueRow(layoutTorsoRows, getString(R.string.body_measurements_metric_hip), formatLen(entity.hipCm));

        // 3. Limbs & bilateral symmetry
        layoutLimbsRows.removeAllViews();
        addLimbHeaderRow(layoutLimbsRows);
        addLimbSymmetryRow(layoutLimbsRows, R.string.body_measurements_metric_arm,
                entity.leftArmCm != null ? entity.leftArmCm : entity.armCm,
                entity.rightArmCm != null ? entity.rightArmCm : entity.armCm);
        addLimbSymmetryRow(layoutLimbsRows, R.string.body_measurements_metric_forearm,
                entity.leftForearmCm, entity.rightForearmCm);
        addLimbSymmetryRow(layoutLimbsRows, R.string.body_measurements_metric_thigh,
                entity.leftThighCm != null ? entity.leftThighCm : entity.thighCm,
                entity.rightThighCm != null ? entity.rightThighCm : entity.thighCm);
        addLimbSymmetryRow(layoutLimbsRows, R.string.body_measurements_metric_calf,
                entity.leftCalfCm, entity.rightCalfCm);

        // 4. Notes
        if (entity.notes != null && !entity.notes.trim().isEmpty()) {
            cardNotes.setVisibility(View.VISIBLE);
            tvNotes.setText(entity.notes.trim());
        } else {
            cardNotes.setVisibility(View.GONE);
        }
    }

    private String formatLen(@Nullable Double cm) {
        return cm != null && cm > 0 ? UnitConverter.formatLength(cm, lengthUnit) : "—";
    }

    private void addKeyValueRow(@NonNull LinearLayout container, @NonNull String label, @NonNull String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvLabel.setTextSize(13.5f);
        tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvVal = new TextView(this);
        tvVal.setText(value);
        tvVal.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvVal.setTextSize(14f);
        tvVal.setTypeface(tvVal.getTypeface(), Typeface.BOLD);

        row.addView(tvLabel);
        row.addView(tvVal);
        container.addView(row);
    }

    private void addLimbHeaderRow(@NonNull LinearLayout container) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, dp(6));

        row.addView(makeLimbCell(getString(R.string.body_detail_col_zone), 1.2f, Gravity.START, true, R.color.text_muted));
        row.addView(makeLimbCell(getString(R.string.body_measurements_abbr_left), 0.9f, Gravity.END, true, R.color.text_muted));
        row.addView(makeLimbCell(getString(R.string.body_measurements_abbr_right), 0.9f, Gravity.END, true, R.color.text_muted));
        row.addView(makeLimbCell("Δ", 1.0f, Gravity.END, true, R.color.text_muted));
        container.addView(row);
    }

    private void addLimbSymmetryRow(@NonNull LinearLayout container, int labelRes,
                                    @Nullable Double leftCm, @Nullable Double rightCm) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));

        Double deltaCm = BodyMeasurementAnalytics.computeSymmetryDelta(leftCm, rightCm);
        String deltaText = "—";
        int deltaColor = R.color.text_muted;
        if (deltaCm != null) {
            double displayDelta = UnitConverter.fromStorageCm(deltaCm, lengthUnit);
            String unitSuffix = UnitConverter.UNIT_IN.equals(lengthUnit) ? "in" : "cm";
            if (Math.abs(displayDelta) < 0.05) {
                deltaText = "0.0 " + unitSuffix;
                deltaColor = R.color.positive_gain;
            } else {
                deltaText = String.format(Locale.US, "%+.1f %s", displayDelta, unitSuffix);
                deltaColor = R.color.accent_analytics;
            }
        }

        row.addView(makeLimbCell(getString(labelRes), 1.2f, Gravity.START, false, R.color.text_secondary));
        row.addView(makeLimbCell(formatLen(leftCm), 0.9f, Gravity.END, true, R.color.text_primary));
        row.addView(makeLimbCell(formatLen(rightCm), 0.9f, Gravity.END, true, R.color.text_primary));
        row.addView(makeLimbCell(deltaText, 1.0f, Gravity.END, true, deltaColor));
        container.addView(row);
    }

    private TextView makeLimbCell(@NonNull String text, float weight, int gravity,
                                  boolean bold, int colorRes) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(gravity);
        tv.setTextSize(13f);
        tv.setTextColor(ContextCompat.getColor(this, colorRes));
        if (bold) {
            tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        }
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
