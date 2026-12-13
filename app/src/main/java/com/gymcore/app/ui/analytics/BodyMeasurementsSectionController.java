package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.AnalyticsViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.util.BodyMeasurementAnalytics;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Self-contained UI controller managing the Body Measurements card inside AnalyticsFragment:
 * - Unit-aware KPI summary (current weight, 7-day moving average, waist, body fat %)
 * - Interactive range chips (7D, 30D, 3M, 1Y, All) and metric chips
 * - MPAndroidChart LineChart with dual series for Weight (daily actual + smoothed 7-day moving average)
 * - Recent history cards with tap-to-edit and delete with confirmation
 */
public final class BodyMeasurementsSectionController {

    private static final int COLLAPSED_HISTORY_LIMIT = 5;

    private final Context context;
    private final AnalyticsViewModel viewModel;
    private final MaterialButton btnLengthUnitToggle;
    private final MaterialButton btnAddMeasurement;
    private final LinearLayout layoutKpiStrip;
    private final LinearLayout layoutRangeChips;
    private final LinearLayout layoutMetricChips;
    private final LineChart chartBodyMeasurement;
    private final TextView tvChartEmptyHint;
    private final TextView tvEmptyMeasurements;
    private final TextView tvHistoryHeader;
    private final LinearLayout layoutHistoryContainer;
    private final MaterialButton btnToggleFullHistory;

    private List<BodyMeasurementEntity> allRecords = Collections.emptyList();
    private BodyMeasurementAnalytics.Metric selectedMetric = BodyMeasurementAnalytics.Metric.WEIGHT;
    private BodyMeasurementAnalytics.TimeRange selectedRange = BodyMeasurementAnalytics.TimeRange.DAYS_30;
    private String weightUnit;
    private String lengthUnit;
    private boolean showFullHistory = false;

    public BodyMeasurementsSectionController(@NonNull Context context,
                                             @NonNull AnalyticsViewModel viewModel,
                                             @NonNull View sectionRoot) {
        this.context = context;
        this.viewModel = viewModel;
        this.weightUnit = UnitConverter.getPreferredUnit(context);
        this.lengthUnit = UnitConverter.getPreferredLengthUnit(context);

        btnLengthUnitToggle = sectionRoot.findViewById(R.id.btnBodyLengthUnit);
        btnAddMeasurement = sectionRoot.findViewById(R.id.btnAddBodyMeasurement);
        layoutKpiStrip = sectionRoot.findViewById(R.id.layoutBodyKpiStrip);
        layoutRangeChips = sectionRoot.findViewById(R.id.layoutBodyRangeChips);
        layoutMetricChips = sectionRoot.findViewById(R.id.layoutBodyMetricChips);
        chartBodyMeasurement = sectionRoot.findViewById(R.id.chartBodyMeasurement);
        tvChartEmptyHint = sectionRoot.findViewById(R.id.tvBodyChartEmptyHint);
        tvEmptyMeasurements = sectionRoot.findViewById(R.id.tvBodyMeasurementsEmpty);
        tvHistoryHeader = sectionRoot.findViewById(R.id.tvBodyHistoryHeader);
        layoutHistoryContainer = sectionRoot.findViewById(R.id.layoutBodyHistoryContainer);
        btnToggleFullHistory = sectionRoot.findViewById(R.id.btnBodyToggleHistory);

        UiHelper.attachPressAnimation(btnLengthUnitToggle, btnAddMeasurement, btnToggleFullHistory);
        UiHelper.enableSmoothLayoutTransitions(layoutHistoryContainer);

        updateLengthUnitButton();
        btnLengthUnitToggle.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            lengthUnit = UnitConverter.UNIT_CM.equals(lengthUnit)
                    ? UnitConverter.UNIT_IN : UnitConverter.UNIT_CM;
            UnitConverter.setPreferredLengthUnit(context, lengthUnit);
            updateLengthUnitButton();
            renderAll();
            UiHelper.showToast(context, context.getString(
                    R.string.body_measurements_length_unit_toast, lengthUnit.toLowerCase(Locale.US)));
        });

        btnAddMeasurement.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            openCreateDialog();
        });

        btnToggleFullHistory.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            showFullHistory = !showFullHistory;
            renderHistory();
        });

        renderRangeChips();
        renderMetricChips();
        renderAll();
    }

    public void openCreateDialog() {
        openEditorDialog(null);
    }

    public void onUnitsRefreshed() {
        String newWeight = UnitConverter.getPreferredUnit(context);
        String newLength = UnitConverter.getPreferredLengthUnit(context);
        if (!newWeight.equals(weightUnit) || !newLength.equals(lengthUnit)) {
            weightUnit = newWeight;
            lengthUnit = newLength;
            updateLengthUnitButton();
            renderAll();
        }
    }

    public void setRecords(@Nullable List<BodyMeasurementEntity> records) {
        allRecords = records == null ? Collections.emptyList() : records;
        renderAll();
    }

    private void updateLengthUnitButton() {
        btnLengthUnitToggle.setText(lengthUnit.toLowerCase(Locale.US));
    }

    private void renderAll() {
        boolean hasAny = !allRecords.isEmpty();
        tvEmptyMeasurements.setVisibility(hasAny ? View.GONE : View.VISIBLE);
        layoutKpiStrip.setVisibility(hasAny ? View.VISIBLE : View.GONE);
        renderKpiStrip();
        renderChart();
        renderHistory();
    }

    private void renderKpiStrip() {
        layoutKpiStrip.removeAllViews();
        if (allRecords.isEmpty()) {
            return;
        }
        BodyMeasurementAnalytics.Summary summary =
                BodyMeasurementAnalytics.computeSummary(allRecords, System.currentTimeMillis());

        String weightText = summary.latestWeightKg != null
                ? UnitConverter.formatWeight(summary.latestWeightKg, weightUnit) : "—";
        String ma7Text = summary.movingAvg7dKg != null
                ? UnitConverter.formatWeight(summary.movingAvg7dKg, weightUnit) : "—";
        String waistText = summary.latestWaistCm != null
                ? UnitConverter.formatLength(summary.latestWaistCm, lengthUnit) : "—";

        layoutKpiStrip.addView(createKpiCard(
                context.getString(R.string.body_measurements_kpi_weight),
                weightText,
                R.color.text_primary,
                true));
        layoutKpiStrip.addView(createKpiCard(
                context.getString(R.string.body_measurements_kpi_ma7),
                ma7Text,
                R.color.accent_analytics,
                true));
        if (summary.latestWaistCm != null || summary.latestBodyFatPercent == null) {
            layoutKpiStrip.addView(createKpiCard(
                    context.getString(R.string.body_measurements_kpi_waist),
                    waistText,
                    R.color.accent_nutrition,
                    false));
        } else {
            layoutKpiStrip.addView(createKpiCard(
                    context.getString(R.string.body_measurements_kpi_body_fat),
                    String.format(Locale.US, "%.1f %%", summary.latestBodyFatPercent),
                    R.color.accent_pro,
                    false));
        }
    }

    private LinearLayout createKpiCard(@NonNull String label, @NonNull String value,
                                       int valueColorRes, boolean addEndMargin) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        box.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (addEndMargin) {
            lp.setMargins(0, 0, dp(6), 0);
        }
        box.setLayoutParams(lp);

        TextView tvLbl = new TextView(context);
        tvLbl.setText(label);
        tvLbl.setGravity(Gravity.CENTER);
        tvLbl.setMaxLines(1);
        tvLbl.setTextSize(11f);
        tvLbl.setTextColor(ContextCompat.getColor(context, R.color.text_muted));

        TextView tvVal = new TextView(context);
        tvVal.setText(value);
        tvVal.setGravity(Gravity.CENTER);
        tvVal.setMaxLines(1);
        tvVal.setTextSize(13.5f);
        tvVal.setTypeface(tvVal.getTypeface(), Typeface.BOLD);
        tvVal.setTextColor(ContextCompat.getColor(context, valueColorRes));
        tvVal.setPadding(0, dp(3), 0, 0);

        box.addView(tvLbl);
        box.addView(tvVal);
        return box;
    }

    private void renderRangeChips() {
        layoutRangeChips.removeAllViews();
        BodyMeasurementAnalytics.TimeRange[] ranges = BodyMeasurementAnalytics.TimeRange.values();
        for (BodyMeasurementAnalytics.TimeRange range : ranges) {
            boolean active = range == selectedRange;
            MaterialButton chip = createChip(context.getString(rangeLabelRes(range)), active);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedRange = range;
                renderRangeChips();
                renderChart();
            });
            layoutRangeChips.addView(chip);
        }
    }

    private void renderMetricChips() {
        layoutMetricChips.removeAllViews();
        for (BodyMeasurementAnalytics.Metric metric : BodyMeasurementAnalytics.Metric.values()) {
            boolean active = metric == selectedMetric;
            MaterialButton chip = createChip(context.getString(metricLabelRes(metric)), active);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedMetric = metric;
                renderMetricChips();
                renderChart();
            });
            layoutMetricChips.addView(chip);
        }
    }

    private void renderChart() {
        List<BodyMeasurementAnalytics.SeriesPoint> series = BodyMeasurementAnalytics.computeSeries(
                allRecords, selectedMetric, selectedRange, System.currentTimeMillis());

        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        chartBodyMeasurement.setDescription(null);
        chartBodyMeasurement.setDrawGridBackground(false);
        chartBodyMeasurement.setDrawBorders(false);
        chartBodyMeasurement.setTouchEnabled(true);
        chartBodyMeasurement.setDragEnabled(false);
        chartBodyMeasurement.setScaleEnabled(false);
        chartBodyMeasurement.setPinchZoom(false);
        chartBodyMeasurement.getAxisRight().setEnabled(false);
        chartBodyMeasurement.getAxisLeft().setTextColor(labelColor);
        chartBodyMeasurement.getAxisLeft().setTextSize(10f);
        chartBodyMeasurement.getAxisLeft().setDrawGridLines(true);
        chartBodyMeasurement.getAxisLeft().setGridColor(
                ColorUtils.setAlphaComponent(labelColor, 40));
        chartBodyMeasurement.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.1f", value);
            }
        });

        XAxis xAxis = chartBodyMeasurement.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(labelColor);
        xAxis.setTextSize(9.5f);
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(1f);
        xAxis.setAvoidFirstLastClipping(true);

        Legend legend = chartBodyMeasurement.getLegend();
        legend.setEnabled(true);
        legend.setWordWrapEnabled(true);
        legend.setTextColor(labelColor);
        legend.setTextSize(10.5f);
        legend.setForm(Legend.LegendForm.CIRCLE);
        chartBodyMeasurement.setExtraOffsets(8f, 6f, 10f, 10f);

        if (series.size() < 2) {
            chartBodyMeasurement.clear();
            chartBodyMeasurement.setVisibility(View.GONE);
            tvChartEmptyHint.setVisibility(allRecords.isEmpty() ? View.GONE : View.VISIBLE);
            return;
        }

        chartBodyMeasurement.setVisibility(View.VISIBLE);
        tvChartEmptyHint.setVisibility(View.GONE);

        SimpleDateFormat dateFmt = new SimpleDateFormat("dd/MM", Locale.getDefault());
        List<String> xLabels = new ArrayList<>(series.size());
        List<Entry> dailyEntries = new ArrayList<>(series.size());
        List<Entry> ma7Entries = new ArrayList<>(series.size());

        for (int i = 0; i < series.size(); i++) {
            BodyMeasurementAnalytics.SeriesPoint pt = series.get(i);
            xLabels.add(dateFmt.format(new Date(pt.dateEpochMillis)));
            dailyEntries.add(new Entry(i, (float) toDisplayValue(pt.value, selectedMetric)));
            if (selectedMetric == BodyMeasurementAnalytics.Metric.WEIGHT && pt.movingAverage7d != null) {
                ma7Entries.add(new Entry(i, (float) toDisplayValue(pt.movingAverage7d, selectedMetric)));
            }
        }

        xAxis.setLabelCount(Math.max(2, Math.min(xLabels.size(), 5)), false);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int idx = Math.round(value);
                return idx >= 0 && idx < xLabels.size() ? xLabels.get(idx) : "";
            }
        });

        String unitSuffix = displayUnitSuffix(selectedMetric);
        if (selectedMetric == BodyMeasurementAnalytics.Metric.WEIGHT && ma7Entries.size() >= 2) {
            int rawColor = ColorUtils.setAlphaComponent(
                    ContextCompat.getColor(context, R.color.accent_workout), 170);
            int ma7Color = ContextCompat.getColor(context, R.color.accent_analytics);

            LineDataSet rawSet = new LineDataSet(dailyEntries,
                    context.getString(R.string.body_measurements_legend_daily, unitSuffix));
            rawSet.setColor(rawColor);
            rawSet.setLineWidth(1.5f);
            rawSet.enableDashedLine(10f, 6f, 0f);
            rawSet.setDrawCircles(true);
            rawSet.setCircleRadius(3.5f);
            rawSet.setCircleColor(ContextCompat.getColor(context, R.color.accent_workout));
            rawSet.setDrawCircleHole(false);
            rawSet.setDrawValues(false);

            LineDataSet ma7Set = new LineDataSet(ma7Entries,
                    context.getString(R.string.body_measurements_legend_ma7, unitSuffix));
            ma7Set.setColor(ma7Color);
            ma7Set.setLineWidth(2.8f);
            ma7Set.setMode(LineDataSet.Mode.CUBIC_BEZIER);
            ma7Set.setCubicIntensity(0.18f);
            ma7Set.setDrawCircles(false);
            ma7Set.setDrawValues(false);

            chartBodyMeasurement.setData(new LineData(rawSet, ma7Set));
        } else {
            int lineColor = selectedMetric == BodyMeasurementAnalytics.Metric.BODY_FAT
                    ? ContextCompat.getColor(context, R.color.accent_pro)
                    : ContextCompat.getColor(context, R.color.accent_nutrition);
            LineDataSet metricSet = new LineDataSet(dailyEntries,
                    context.getString(metricLabelRes(selectedMetric)) + " (" + unitSuffix + ")");
            metricSet.setColor(lineColor);
            metricSet.setLineWidth(2.4f);
            metricSet.setMode(LineDataSet.Mode.CUBIC_BEZIER);
            metricSet.setCubicIntensity(0.18f);
            metricSet.setDrawCircles(true);
            metricSet.setCircleRadius(3.8f);
            metricSet.setCircleColor(lineColor);
            metricSet.setDrawCircleHole(false);
            metricSet.setDrawValues(false);

            chartBodyMeasurement.setData(new LineData(metricSet));
        }

        chartBodyMeasurement.animateX(550, Easing.EaseInOutCubic);
        chartBodyMeasurement.invalidate();
    }

    private void renderHistory() {
        layoutHistoryContainer.removeAllViews();
        if (allRecords.isEmpty()) {
            tvHistoryHeader.setVisibility(View.GONE);
            btnToggleFullHistory.setVisibility(View.GONE);
            return;
        }
        tvHistoryHeader.setVisibility(View.VISIBLE);

        int limit = showFullHistory
                ? allRecords.size()
                : Math.min(allRecords.size(), COLLAPSED_HISTORY_LIMIT);

        for (int i = 0; i < limit; i++) {
            BodyMeasurementEntity entry = allRecords.get(i);
            layoutHistoryContainer.addView(createHistoryRowCard(entry));
        }

        if (allRecords.size() > COLLAPSED_HISTORY_LIMIT) {
            btnToggleFullHistory.setVisibility(View.VISIBLE);
            btnToggleFullHistory.setText(showFullHistory
                    ? context.getString(R.string.body_measurements_show_less)
                    : context.getString(R.string.body_measurements_show_all, allRecords.size()));
        } else {
            btnToggleFullHistory.setVisibility(View.GONE);
        }
    }

    private LinearLayout createHistoryRowCard(@NonNull BodyMeasurementEntity entry) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(8));
        row.setLayoutParams(lp);
        UiHelper.attachPressAnimation(row);
        row.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            openEditorDialog(entry);
        });

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvDate = new TextView(context);
        tvDate.setText(DateTimeFormatHelper.formatDateTime(entry.dateEpochMillis));
        tvDate.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvDate.setTextSize(13f);
        tvDate.setTypeface(tvDate.getTypeface(), Typeface.BOLD);
        tvDate.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvEditHint = new TextView(context);
        tvEditHint.setText(R.string.common_edit);
        tvEditHint.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        tvEditHint.setTextSize(12f);
        tvEditHint.setTypeface(tvEditHint.getTypeface(), Typeface.BOLD);

        topRow.addView(tvDate);
        topRow.addView(tvEditHint);
        row.addView(topRow);

        List<String> parts = new ArrayList<>();
        if (entry.weightKg != null) {
            parts.add(context.getString(R.string.body_measurements_metric_weight)
                    + ": " + UnitConverter.formatWeight(entry.weightKg, weightUnit));
        }
        if (entry.waistCm != null) {
            parts.add(context.getString(R.string.body_measurements_metric_waist)
                    + ": " + UnitConverter.formatLength(entry.waistCm, lengthUnit));
        }
        if (entry.chestCm != null) {
            parts.add(context.getString(R.string.body_measurements_metric_chest)
                    + ": " + UnitConverter.formatLength(entry.chestCm, lengthUnit));
        }
        if (entry.hipCm != null) {
            parts.add(context.getString(R.string.body_measurements_metric_hip)
                    + ": " + UnitConverter.formatLength(entry.hipCm, lengthUnit));
        }
        if (entry.armCm != null) {
            parts.add(context.getString(R.string.body_measurements_metric_arm)
                    + ": " + UnitConverter.formatLength(entry.armCm, lengthUnit));
        }
        if (entry.thighCm != null) {
            parts.add(context.getString(R.string.body_measurements_metric_thigh)
                    + ": " + UnitConverter.formatLength(entry.thighCm, lengthUnit));
        }
        if (entry.bodyFatPercent != null) {
            parts.add(context.getString(R.string.body_measurements_metric_body_fat)
                    + ": " + String.format(Locale.US, "%.1f %%", entry.bodyFatPercent));
        }

        TextView tvMetrics = new TextView(context);
        tvMetrics.setText(String.join("  ·  ", parts));
        tvMetrics.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvMetrics.setTextSize(12.5f);
        tvMetrics.setLineSpacing(0f, 1.15f);
        tvMetrics.setPadding(0, dp(5), 0, 0);
        row.addView(tvMetrics);

        if (entry.notes != null && !entry.notes.trim().isEmpty()) {
            TextView tvNotes = new TextView(context);
            tvNotes.setText(entry.notes.trim());
            tvNotes.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            tvNotes.setTextSize(12f);
            tvNotes.setLineSpacing(0f, 1.15f);
            tvNotes.setPadding(0, dp(4), 0, 0);
            row.addView(tvNotes);
        }

        return row;
    }

    private void openEditorDialog(@Nullable BodyMeasurementEntity existing) {
        BodyMeasurementEditorDialog.show(
                context,
                existing,
                weightUnit,
                lengthUnit,
                () -> {
                    lengthUnit = UnitConverter.getPreferredLengthUnit(context);
                    updateLengthUnitButton();
                    renderAll();
                },
                new BodyMeasurementEditorDialog.Callback() {
                    @Override
                    public void onSave(long dateEpochMillis,
                                       @Nullable Double weightKg,
                                       @Nullable Double waistCm,
                                       @Nullable Double chestCm,
                                       @Nullable Double hipCm,
                                       @Nullable Double armCm,
                                       @Nullable Double thighCm,
                                       @Nullable Double bodyFatPercent,
                                       @NonNull String notes) {
                        if (existing == null) {
                            viewModel.addBodyMeasurement(dateEpochMillis, weightKg, waistCm,
                                    chestCm, hipCm, armCm, thighCm, bodyFatPercent, notes);
                            UiHelper.showToast(context, context.getString(R.string.body_measurements_saved_toast));
                        } else {
                            viewModel.updateBodyMeasurement(existing.id, dateEpochMillis, weightKg,
                                    waistCm, chestCm, hipCm, armCm, thighCm, bodyFatPercent, notes);
                            UiHelper.showToast(context, context.getString(R.string.body_measurements_updated_toast));
                        }
                    }

                    @Override
                    public void onDelete(long id) {
                        viewModel.deleteBodyMeasurement(id);
                        UiHelper.showToast(context, context.getString(R.string.body_measurements_deleted_toast));
                    }
                }
        );
    }

    private double toDisplayValue(double canonicalValue, @NonNull BodyMeasurementAnalytics.Metric metric) {
        if (metric == BodyMeasurementAnalytics.Metric.WEIGHT) {
            return UnitConverter.fromStorageKg(canonicalValue, weightUnit);
        }
        if (metric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            return canonicalValue;
        }
        return UnitConverter.fromStorageCm(canonicalValue, lengthUnit);
    }

    private String displayUnitSuffix(@NonNull BodyMeasurementAnalytics.Metric metric) {
        if (metric == BodyMeasurementAnalytics.Metric.WEIGHT) {
            return UnitConverter.UNIT_LB.equals(weightUnit) ? "lb" : "kg";
        }
        if (metric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            return "%";
        }
        return UnitConverter.UNIT_IN.equals(lengthUnit) ? "in" : "cm";
    }

    private MaterialButton createChip(@NonNull String label, boolean active) {
        MaterialButton chip = new MaterialButton(context);
        chip.setAllCaps(false);
        chip.setText(label);
        chip.setTextSize(12f);
        chip.setSingleLine(true);
        chip.setInsetTop(0);
        chip.setInsetBottom(0);
        chip.setMinWidth(0);
        chip.setMinHeight(0);
        chip.setPadding(dp(12), 0, dp(12), 0);
        chip.setCornerRadius(dp(10));
        if (active) {
            chip.setTypeface(chip.getTypeface(), Typeface.BOLD);
            chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_analytics));
            chip.setTextColor(ContextCompat.getColor(context, R.color.bg_dark));
            chip.setStrokeWidth(0);
        } else {
            chip.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
            chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            chip.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            chip.setStrokeColorResource(R.color.btn_secondary_stroke);
            chip.setStrokeWidth(dp(1));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        lp.setMargins(0, 0, dp(6), 0);
        chip.setLayoutParams(lp);
        UiHelper.attachPressAnimation(chip);
        return chip;
    }

    private static int rangeLabelRes(@NonNull BodyMeasurementAnalytics.TimeRange range) {
        switch (range) {
            case DAYS_7:
                return R.string.body_measurements_range_7d;
            case DAYS_30:
                return R.string.body_measurements_range_30d;
            case MONTHS_3:
                return R.string.body_measurements_range_3m;
            case YEAR_1:
                return R.string.body_measurements_range_1y;
            case ALL:
            default:
                return R.string.body_measurements_range_all;
        }
    }

    private static int metricLabelRes(@NonNull BodyMeasurementAnalytics.Metric metric) {
        switch (metric) {
            case WEIGHT:
                return R.string.body_measurements_metric_weight;
            case WAIST:
                return R.string.body_measurements_metric_waist;
            case CHEST:
                return R.string.body_measurements_metric_chest;
            case HIP:
                return R.string.body_measurements_metric_hip;
            case ARM:
                return R.string.body_measurements_metric_arm;
            case THIGH:
                return R.string.body_measurements_metric_thigh;
            case BODY_FAT:
            default:
                return R.string.body_measurements_metric_body_fat;
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
