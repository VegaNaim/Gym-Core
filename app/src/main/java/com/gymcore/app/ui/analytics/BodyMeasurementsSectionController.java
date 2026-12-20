package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.content.Intent;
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
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.AnalyticsViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.repository.GymRepository;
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
 * - Unit-aware KPI summary (current weight, 7-day moving average, waist / % body fat)
 * - Interactive range chips (7D, 30D, 3M, 1Y, All) and 10 metric chips including bilateral limbs & neck
 * - MPAndroidChart LineChart supporting:
 *     * Weight: daily actual + 7-day calendar moving average
 *     * Bilateral limbs (Arm, Forearm, Thigh, Calf): dual Left vs Right lines + Δ symmetry badge
 *     * Body Fat %: Manual + U.S. Navy SEAL + Classical Deurenberg series
 * - Recent history cards with bilateral pairs, both body-fat formulas, tap-to-edit, and delete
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
    @Nullable
    private final TextView tvChartMetaBanner;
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
        tvChartMetaBanner = sectionRoot.findViewById(R.id.tvBodyChartMetaBanner);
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
        layoutKpiStrip.setOrientation(LinearLayout.VERTICAL);
        BodyMeasurementAnalytics.Summary summary =
                BodyMeasurementAnalytics.computeSummary(allRecords, System.currentTimeMillis());

        String weightText = summary.latestWeightKg != null
                ? UnitConverter.formatWeight(summary.latestWeightKg, weightUnit) : "—";
        String ma7Text = summary.movingAvg7dKg != null
                ? UnitConverter.formatWeight(summary.movingAvg7dKg, weightUnit) : "—";
        String waistText = summary.latestWaistCm != null
                ? UnitConverter.formatLength(summary.latestWaistCm, lengthUnit) : "—";
        String bodyFatText = summary.latestBodyFatPercent != null
                ? String.format(Locale.US, "%.1f %%", summary.latestBodyFatPercent) : "—";

        LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1p.setMargins(0, 0, 0, dp(8));
        row1.setLayoutParams(r1p);
        row1.addView(createKpiCard(
                context.getString(R.string.body_measurements_kpi_weight),
                weightText,
                R.color.text_primary,
                true));
        row1.addView(createKpiCard(
                context.getString(R.string.body_measurements_kpi_ma7),
                ma7Text,
                R.color.accent_analytics,
                false));

        LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row2.addView(createKpiCard(
                context.getString(R.string.body_measurements_kpi_waist),
                waistText,
                R.color.accent_nutrition,
                true));
        row2.addView(createKpiCard(
                context.getString(R.string.body_measurements_kpi_body_fat),
                bodyFatText,
                R.color.accent_pro,
                false));

        layoutKpiStrip.addView(row1);
        layoutKpiStrip.addView(row2);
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
        for (BodyMeasurementAnalytics.TimeRange range : BodyMeasurementAnalytics.TimeRange.values()) {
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
        configureBaseChartAppearance();
        long now = System.currentTimeMillis();

        if (selectedMetric.isBilateral()) {
            renderBilateralChart(now);
            return;
        }
        if (selectedMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            renderBodyFatChart(now);
            return;
        }

        hideMetaBanner();
        List<BodyMeasurementAnalytics.SeriesPoint> series = BodyMeasurementAnalytics.computeSeries(
                allRecords, selectedMetric, selectedRange, now);
        if (series.size() < 2) {
            showEmptyChartState();
            return;
        }
        showChartVisible();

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
        bindXAxisLabels(xLabels);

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
            int lineColor = ContextCompat.getColor(context, R.color.accent_nutrition);
            LineDataSet metricSet = createStyledLine(dailyEntries,
                    context.getString(metricLabelRes(selectedMetric)) + " (" + unitSuffix + ")",
                    lineColor, false);
            chartBodyMeasurement.setData(new LineData(metricSet));
        }

        chartBodyMeasurement.animateX(500, Easing.EaseInOutCubic);
        chartBodyMeasurement.invalidate();
    }

    private void renderBilateralChart(long now) {
        List<BodyMeasurementAnalytics.BilateralPoint> points =
                BodyMeasurementAnalytics.computeBilateralSeries(allRecords, selectedMetric, selectedRange, now);

        // Show latest Left vs Right comparison badge even if there is only 1 record!
        if (!points.isEmpty()) {
            BodyMeasurementAnalytics.BilateralPoint latest = points.get(points.size() - 1);
            if (latest.leftCm != null && latest.rightCm != null) {
                double diffCm = Math.abs(latest.leftCm - latest.rightCm);
                showMetaBanner(context.getString(
                        R.string.body_measurements_bilateral_delta_banner,
                        UnitConverter.formatLength(latest.leftCm, lengthUnit),
                        UnitConverter.formatLength(latest.rightCm, lengthUnit),
                        UnitConverter.formatLength(diffCm, lengthUnit)));
            } else {
                hideMetaBanner();
            }
        } else {
            hideMetaBanner();
        }

        if (points.size() < 2) {
            showEmptyChartState();
            return;
        }
        showChartVisible();

        SimpleDateFormat dateFmt = new SimpleDateFormat("dd/MM", Locale.getDefault());
        List<String> xLabels = new ArrayList<>(points.size());
        List<Entry> leftEntries = new ArrayList<>();
        List<Entry> rightEntries = new ArrayList<>();

        for (int i = 0; i < points.size(); i++) {
            BodyMeasurementAnalytics.BilateralPoint pt = points.get(i);
            xLabels.add(dateFmt.format(new Date(pt.dateEpochMillis)));
            if (pt.leftCm != null) {
                leftEntries.add(new Entry(i, (float) UnitConverter.fromStorageCm(pt.leftCm, lengthUnit)));
            }
            if (pt.rightCm != null) {
                rightEntries.add(new Entry(i, (float) UnitConverter.fromStorageCm(pt.rightCm, lengthUnit)));
            }
        }
        bindXAxisLabels(xLabels);

        String unitSuffix = displayUnitSuffix(selectedMetric);
        List<ILineDataSet> dataSets = new ArrayList<>();
        if (!leftEntries.isEmpty()) {
            dataSets.add(createStyledLine(leftEntries,
                    context.getString(R.string.body_measurements_legend_left, unitSuffix),
                    ContextCompat.getColor(context, R.color.accent_analytics), false));
        }
        if (!rightEntries.isEmpty()) {
            dataSets.add(createStyledLine(rightEntries,
                    context.getString(R.string.body_measurements_legend_right, unitSuffix),
                    ContextCompat.getColor(context, R.color.accent_nutrition), true));
        }
        if (dataSets.isEmpty()) {
            showEmptyChartState();
            return;
        }
        chartBodyMeasurement.setData(new LineData(dataSets));
        chartBodyMeasurement.animateX(500, Easing.EaseInOutCubic);
        chartBodyMeasurement.invalidate();
    }

    private void renderBodyFatChart(long now) {
        List<BodyMeasurementAnalytics.BodyFatSeriesPoint> points =
                BodyMeasurementAnalytics.computeBodyFatSeries(allRecords, selectedRange, now);

        if (!points.isEmpty()) {
            BodyMeasurementAnalytics.BodyFatSeriesPoint latest = points.get(points.size() - 1);
            List<String> badges = new ArrayList<>();
            if (latest.navyPercent != null) {
                badges.add(context.getString(R.string.body_fat_short_navy, latest.navyPercent));
            }
            if (latest.classicPercent != null) {
                badges.add(context.getString(R.string.body_fat_short_classic, latest.classicPercent));
            }
            if (latest.manualPercent != null) {
                badges.add(context.getString(R.string.body_fat_short_manual, latest.manualPercent));
            }
            if (!badges.isEmpty()) {
                showMetaBanner(String.join("  ·  ", badges));
            } else {
                hideMetaBanner();
            }
        } else {
            hideMetaBanner();
        }

        if (points.size() < 2) {
            showEmptyChartState();
            return;
        }
        showChartVisible();

        SimpleDateFormat dateFmt = new SimpleDateFormat("dd/MM", Locale.getDefault());
        List<String> xLabels = new ArrayList<>(points.size());
        List<Entry> manualEntries = new ArrayList<>();
        List<Entry> navyEntries = new ArrayList<>();
        List<Entry> classicEntries = new ArrayList<>();

        for (int i = 0; i < points.size(); i++) {
            BodyMeasurementAnalytics.BodyFatSeriesPoint pt = points.get(i);
            xLabels.add(dateFmt.format(new Date(pt.dateEpochMillis)));
            if (pt.manualPercent != null) {
                manualEntries.add(new Entry(i, pt.manualPercent.floatValue()));
            }
            if (pt.navyPercent != null) {
                navyEntries.add(new Entry(i, pt.navyPercent.floatValue()));
            }
            if (pt.classicPercent != null) {
                classicEntries.add(new Entry(i, pt.classicPercent.floatValue()));
            }
        }
        bindXAxisLabels(xLabels);

        List<ILineDataSet> dataSets = new ArrayList<>();
        if (navyEntries.size() >= 2) {
            dataSets.add(createStyledLine(navyEntries,
                    context.getString(R.string.body_fat_legend_navy),
                    ContextCompat.getColor(context, R.color.accent_analytics), false));
        }
        if (classicEntries.size() >= 2) {
            dataSets.add(createStyledLine(classicEntries,
                    context.getString(R.string.body_fat_legend_classic),
                    ContextCompat.getColor(context, R.color.accent_nutrition), true));
        }
        if (manualEntries.size() >= 2) {
            dataSets.add(createStyledLine(manualEntries,
                    context.getString(R.string.body_fat_legend_manual),
                    ContextCompat.getColor(context, R.color.accent_pro), false));
        }
        if (dataSets.isEmpty()) {
            showEmptyChartState();
            return;
        }
        chartBodyMeasurement.setData(new LineData(dataSets));
        chartBodyMeasurement.animateX(500, Easing.EaseInOutCubic);
        chartBodyMeasurement.invalidate();
    }

    private void configureBaseChartAppearance() {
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
    }

    private void bindXAxisLabels(@NonNull List<String> xLabels) {
        XAxis xAxis = chartBodyMeasurement.getXAxis();
        xAxis.setLabelCount(Math.max(2, Math.min(xLabels.size(), 5)), false);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int idx = Math.round(value);
                return idx >= 0 && idx < xLabels.size() ? xLabels.get(idx) : "";
            }
        });
    }

    private LineDataSet createStyledLine(@NonNull List<Entry> entries, @NonNull String label,
                                         int color, boolean dashed) {
        LineDataSet ds = new LineDataSet(entries, label);
        ds.setColor(color);
        ds.setLineWidth(2.3f);
        if (dashed) {
            ds.enableDashedLine(10f, 5f, 0f);
        } else {
            ds.setMode(LineDataSet.Mode.CUBIC_BEZIER);
            ds.setCubicIntensity(0.18f);
        }
        ds.setDrawCircles(true);
        ds.setCircleRadius(3.6f);
        ds.setCircleColor(color);
        ds.setDrawCircleHole(false);
        ds.setDrawValues(false);
        return ds;
    }

    private void showEmptyChartState() {
        chartBodyMeasurement.clear();
        chartBodyMeasurement.setVisibility(View.GONE);
        tvChartEmptyHint.setVisibility(allRecords.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showChartVisible() {
        chartBodyMeasurement.setVisibility(View.VISIBLE);
        tvChartEmptyHint.setVisibility(View.GONE);
    }

    private void showMetaBanner(@NonNull String text) {
        if (tvChartMetaBanner != null) {
            tvChartMetaBanner.setText(text);
            tvChartMetaBanner.setVisibility(View.VISIBLE);
        }
    }

    private void hideMetaBanner() {
        if (tvChartMetaBanner != null) {
            tvChartMetaBanner.setVisibility(View.GONE);
        }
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
            layoutHistoryContainer.addView(createHistoryRowCard(allRecords.get(i)));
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
            Intent intent = new Intent(context, BodyMeasurementDetailActivity.class);
            intent.putExtra(BodyMeasurementDetailActivity.EXTRA_MEASUREMENT_ID, entry.id);
            context.startActivity(intent);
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

        TextView tvDetailHint = new TextView(context);
        tvDetailHint.setText(R.string.body_measurements_view_detail);
        tvDetailHint.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        tvDetailHint.setTextSize(12f);
        tvDetailHint.setTypeface(tvDetailHint.getTypeface(), Typeface.BOLD);

        topRow.addView(tvDate);
        topRow.addView(tvDetailHint);
        row.addView(topRow);

        // 3 uniform compact metric columns: Weight · Waist · % Body Fat
        LinearLayout summaryRow = new LinearLayout(context);
        summaryRow.setOrientation(LinearLayout.HORIZONTAL);
        summaryRow.setPadding(0, dp(8), 0, 0);

        String wStr = entry.weightKg != null
                ? UnitConverter.formatWeight(entry.weightKg, weightUnit) : "—";
        String waistStr = entry.waistCm != null
                ? UnitConverter.formatLength(entry.waistCm, lengthUnit) : "—";
        Double bf = entry.effectiveBodyFatPercent();
        String bfStr = bf != null ? String.format(Locale.US, "%.1f %%", bf) : "—";

        summaryRow.addView(createCompactHistoryCell(
                context.getString(R.string.body_measurements_metric_weight), wStr, Gravity.START));
        summaryRow.addView(createCompactHistoryCell(
                context.getString(R.string.body_measurements_metric_waist), waistStr, Gravity.CENTER));
        summaryRow.addView(createCompactHistoryCell(
                context.getString(R.string.body_measurements_kpi_body_fat), bfStr, Gravity.END));

        row.addView(summaryRow);
        return row;
    }

    private LinearLayout createCompactHistoryCell(@NonNull String label, @NonNull String value, int gravity) {
        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(gravity);
        col.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLbl = new TextView(context);
        tvLbl.setText(label);
        tvLbl.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
        tvLbl.setTextSize(10.5f);
        tvLbl.setMaxLines(1);

        TextView tvVal = new TextView(context);
        tvVal.setText(value);
        tvVal.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvVal.setTextSize(13f);
        tvVal.setTypeface(tvVal.getTypeface(), Typeface.BOLD);
        tvVal.setMaxLines(1);
        tvVal.setPadding(0, dp(2), 0, 0);

        col.addView(tvLbl);
        col.addView(tvVal);
        return col;
    }

    private void appendBilateralPart(@NonNull List<String> parts, int labelRes,
                                     @Nullable Double leftCm, @Nullable Double rightCm,
                                     @Nullable Double legacyCm) {
        String label = context.getString(labelRes);
        if (leftCm != null && rightCm != null) {
            String leftLbl = context.getString(R.string.body_measurements_abbr_left);
            String rightLbl = context.getString(R.string.body_measurements_abbr_right);
            parts.add(label + ": " + leftLbl + " " + UnitConverter.formatLength(leftCm, lengthUnit)
                    + " / " + rightLbl + " " + UnitConverter.formatLength(rightCm, lengthUnit));
        } else if (leftCm != null) {
            parts.add(label + " (" + context.getString(R.string.body_measurements_abbr_left) + "): "
                    + UnitConverter.formatLength(leftCm, lengthUnit));
        } else if (rightCm != null) {
            parts.add(label + " (" + context.getString(R.string.body_measurements_abbr_right) + "): "
                    + UnitConverter.formatLength(rightCm, lengthUnit));
        } else if (legacyCm != null) {
            parts.add(label + ": " + UnitConverter.formatLength(legacyCm, lengthUnit));
        }
    }

    private void openEditorDialog(@Nullable BodyMeasurementEntity existing) {
        if (context instanceof android.app.Activity) {
            Intent intent = new Intent(context, BodyMeasurementEditorActivity.class);
            if (existing != null) {
                intent.putExtra(BodyMeasurementEditorActivity.EXTRA_MEASUREMENT_ID, existing.id);
            }
            context.startActivity(intent);
            return;
        }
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
                    public void onSave(@NonNull GymRepository.BodyMeasurementInput input) {
                        if (existing == null) {
                            viewModel.addBodyMeasurement(input);
                            UiHelper.showToast(context, context.getString(R.string.body_measurements_saved_toast));
                        } else {
                            viewModel.updateBodyMeasurement(existing.id, input);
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
        chip.setMaxLines(1);
        chip.setInsetTop(0);
        chip.setInsetBottom(0);
        chip.setMinWidth(0);
        chip.setMinHeight(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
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
            case NECK:
                return R.string.body_measurements_metric_neck;
            case WAIST:
                return R.string.body_measurements_metric_waist;
            case CHEST:
                return R.string.body_measurements_metric_chest;
            case HIP:
                return R.string.body_measurements_metric_hip;
            case ARM:
                return R.string.body_measurements_metric_arm;
            case FOREARM:
                return R.string.body_measurements_metric_forearm;
            case THIGH:
                return R.string.body_measurements_metric_thigh;
            case CALF:
                return R.string.body_measurements_metric_calf;
            case BODY_FAT:
            default:
                return R.string.body_measurements_metric_body_fat;
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
