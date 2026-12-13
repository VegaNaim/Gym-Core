package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.FragmentManager;

import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.charts.HorizontalBarChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.view.BodyMuscleMapView;
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog;
import com.gymcore.app.util.CustomExerciseMuscleStore;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.MuscleVolumeCalculator;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Self-contained UI controller for the "Músculos trabajados" section inside AnalyticsFragment:
 * - Period filter chips (7D, 30D, 3M, All)
 * - Explicit effective-sets rule explanation (Primary 1.0 · Secondary 0.5 · Warmup 0)
 * - Interactive Front &amp; Back {@link BodyMuscleMapView} opening {@link MuscleDetailBottomSheet}
 * - Horizontal bar chart of effective sets per muscle group
 * - Quick-assign banner if any logged custom exercise has no assigned muscle group yet
 */
public final class MuscleAnalysisSectionController {

    private final Context context;
    private final FragmentManager fragmentManager;
    private final LinearLayout layoutRangeChips;
    private final BodyMuscleMapView bodyMuscleMapView;
    private final HorizontalBarChart chartMuscleSets;
    private final TextView tvMuscleEmpty;
    private final LinearLayout layoutUnmappedBanner;
    private final LinearLayout layoutUnmappedChips;

    private List<WorkoutSessionEntity> sessions = Collections.emptyList();
    private List<SetLogEntity> setLogs = Collections.emptyList();
    private MuscleVolumeCalculator.TimeRange selectedRange = MuscleVolumeCalculator.TimeRange.DAYS_30;
    @Nullable
    private MuscleVolumeCalculator.MuscleVolumeReport currentReport;
    private List<MuscleVolumeCalculator.MuscleBreakdown> chartOrderedBreakdowns = Collections.emptyList();

    public MuscleAnalysisSectionController(@NonNull Context context,
                                           @NonNull FragmentManager fragmentManager,
                                           @NonNull View sectionRoot) {
        this.context = context;
        this.fragmentManager = fragmentManager;
        this.layoutRangeChips = sectionRoot.findViewById(R.id.layoutMuscleRangeChips);
        this.bodyMuscleMapView = sectionRoot.findViewById(R.id.viewBodyMuscleMap);
        this.chartMuscleSets = sectionRoot.findViewById(R.id.chartMuscleEffectiveSets);
        this.tvMuscleEmpty = sectionRoot.findViewById(R.id.tvMuscleAnalysisEmpty);
        this.layoutUnmappedBanner = sectionRoot.findViewById(R.id.layoutMuscleUnmappedBanner);
        this.layoutUnmappedChips = sectionRoot.findViewById(R.id.layoutMuscleUnmappedChips);

        bodyMuscleMapView.setOnMuscleSelectedListener(this::openMuscleDetail);

        chartMuscleSets.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry e, Highlight h) {
                int idx = Math.round(e.getX());
                if (idx >= 0 && idx < chartOrderedBreakdowns.size()) {
                    UiHelper.vibrateClick(context);
                    MuscleGroup group = chartOrderedBreakdowns.get(idx).muscleGroup;
                    bodyMuscleMapView.setSelectedMuscle(group);
                    openMuscleDetail(group);
                }
            }

            @Override
            public void onNothingSelected() {
            }
        });

        renderRangeChips();
        recomputeAndRender();
    }

    public void setData(@Nullable List<WorkoutSessionEntity> sessions,
                        @Nullable List<SetLogEntity> setLogs) {
        this.sessions = sessions == null ? Collections.emptyList() : sessions;
        this.setLogs = setLogs == null ? Collections.emptyList() : setLogs;
        recomputeAndRender();
    }

    public void refreshCustomMappings() {
        recomputeAndRender();
    }

    private void renderRangeChips() {
        layoutRangeChips.removeAllViews();
        for (MuscleVolumeCalculator.TimeRange range : MuscleVolumeCalculator.TimeRange.values()) {
            boolean active = range == selectedRange;
            MaterialButton chip = createChip(context.getString(rangeLabelRes(range)), active);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedRange = range;
                renderRangeChips();
                recomputeAndRender();
            });
            layoutRangeChips.addView(chip);
        }
    }

    private void recomputeAndRender() {
        List<ExerciseGuide> catalog = ExerciseCatalogMatcher.getCatalog(context);
        Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMap =
                CustomExerciseMuscleStore.loadAll(context);
        currentReport = MuscleVolumeCalculator.compute(
                sessions, setLogs, catalog, customMap, selectedRange, System.currentTimeMillis());

        bodyMuscleMapView.setMuscleVolumes(
                currentReport.effectiveSetsByMuscle, currentReport.maxEffectiveSets);

        List<MuscleVolumeCalculator.MuscleBreakdown> sortedDesc =
                currentReport.getSortedNonZeroBreakdowns();
        if (sortedDesc.isEmpty()) {
            tvMuscleEmpty.setVisibility(View.VISIBLE);
            chartMuscleSets.setVisibility(View.GONE);
            chartMuscleSets.clear();
            chartOrderedBreakdowns = Collections.emptyList();
        } else {
            tvMuscleEmpty.setVisibility(View.GONE);
            chartMuscleSets.setVisibility(View.VISIBLE);
            renderEffectiveSetsChart(sortedDesc);
        }

        renderUnmappedExercisesBanner(currentReport.unmappedExercises);
    }

    private void renderEffectiveSetsChart(@NonNull List<MuscleVolumeCalculator.MuscleBreakdown> sortedDesc) {
        // HorizontalBarChart draws index 0 at bottom -> reverse so highest volume muscle appears at top!
        List<MuscleVolumeCalculator.MuscleBreakdown> reversed = new ArrayList<>(sortedDesc);
        Collections.reverse(reversed);
        chartOrderedBreakdowns = reversed;

        int barCount = reversed.size();
        int dynamicHeightDp = Math.max(175, Math.min(460, 44 + (barCount * 32)));
        ViewGroup.LayoutParams lp = chartMuscleSets.getLayoutParams();
        if (lp != null) {
            lp.height = dp(dynamicHeightDp);
            chartMuscleSets.setLayoutParams(lp);
        }

        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int barColor = ContextCompat.getColor(context, R.color.accent_analytics);

        chartMuscleSets.setDescription(null);
        chartMuscleSets.setDrawGridBackground(false);
        chartMuscleSets.setDrawBorders(false);
        chartMuscleSets.setDrawValueAboveBar(true);
        chartMuscleSets.setTouchEnabled(true);
        chartMuscleSets.setDragEnabled(false);
        chartMuscleSets.setScaleEnabled(false);
        chartMuscleSets.setPinchZoom(false);
        chartMuscleSets.getLegend().setEnabled(false);
        chartMuscleSets.setExtraOffsets(4f, 4f, 22f, 6f);

        List<String> labels = new ArrayList<>(barCount);
        List<BarEntry> entries = new ArrayList<>(barCount);
        for (int i = 0; i < barCount; i++) {
            MuscleVolumeCalculator.MuscleBreakdown b = reversed.get(i);
            labels.add(context.getString(b.muscleGroup.labelRes));
            entries.add(new BarEntry(i, (float) b.totalEffectiveSets));
        }

        XAxis xAxis = chartMuscleSets.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setDrawGridLines(false);
        xAxis.setDrawAxisLine(false);
        xAxis.setGranularity(1f);
        xAxis.setLabelCount(barCount);
        xAxis.setTextColor(textPrimary);
        xAxis.setTextSize(11f);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int idx = Math.round(value);
                return idx >= 0 && idx < labels.size() ? labels.get(idx) : "";
            }
        });

        chartMuscleSets.getAxisLeft().setEnabled(false);

        YAxis bottomValueAxis = chartMuscleSets.getAxisRight();
        bottomValueAxis.setEnabled(true);
        bottomValueAxis.setAxisMinimum(0f);
        bottomValueAxis.setDrawGridLines(true);
        bottomValueAxis.setGridColor(ColorUtils.setAlphaComponent(labelColor, 36));
        bottomValueAxis.setTextColor(labelColor);
        bottomValueAxis.setTextSize(10f);
        bottomValueAxis.setDrawAxisLine(false);

        BarDataSet ds = new BarDataSet(entries, "");
        ds.setColor(barColor);
        ds.setValueTextColor(textPrimary);
        ds.setValueTextSize(10.5f);
        ds.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return MuscleDetailBottomSheet.formatEffectiveSets(value);
            }
        });

        BarData data = new BarData(ds);
        data.setBarWidth(0.62f);
        chartMuscleSets.setData(data);
        chartMuscleSets.setFitBars(true);
        chartMuscleSets.animateY(420, Easing.EaseInOutCubic);
        chartMuscleSets.invalidate();
    }

    private void renderUnmappedExercisesBanner(@NonNull List<String> unmapped) {
        if (unmapped.isEmpty()) {
            layoutUnmappedBanner.setVisibility(View.GONE);
            return;
        }
        layoutUnmappedBanner.setVisibility(View.VISIBLE);
        layoutUnmappedChips.removeAllViews();
        for (String exerciseName : unmapped) {
            MaterialButton chip = createChip("+ " + exerciseName, false);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                CustomExerciseMusclePickerDialog.show(context, exerciseName, (primary, sec) -> {
                    UiHelper.showToast(context, context.getString(
                            R.string.custom_muscle_picker_saved_toast,
                            exerciseName, context.getString(primary.labelRes)));
                    recomputeAndRender();
                });
            });
            layoutUnmappedChips.addView(chip);
        }
    }

    private void openMuscleDetail(@NonNull MuscleGroup group) {
        MuscleVolumeCalculator.MuscleBreakdown breakdown = currentReport != null
                ? currentReport.breakdowns.get(group) : null;
        String rangeLabel = context.getString(rangeLabelRes(selectedRange));
        String weightUnit = UnitConverter.getPreferredUnit(context);
        MuscleDetailBottomSheet.newInstance(group, rangeLabel, weightUnit, breakdown)
                .show(fragmentManager, "muscle_detail_sheet");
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

    private static int rangeLabelRes(@NonNull MuscleVolumeCalculator.TimeRange range) {
        switch (range) {
            case DAYS_7:
                return R.string.body_measurements_range_7d;
            case DAYS_30:
                return R.string.body_measurements_range_30d;
            case MONTHS_3:
                return R.string.body_measurements_range_3m;
            case ALL:
            default:
                return R.string.body_measurements_range_all;
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
