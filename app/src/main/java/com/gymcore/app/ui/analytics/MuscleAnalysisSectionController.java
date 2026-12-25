package com.gymcore.app.ui.analytics;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.FragmentManager;

import com.github.mikephil.charting.charts.RadarChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.RadarData;
import com.github.mikephil.charting.data.RadarDataSet;
import com.github.mikephil.charting.data.RadarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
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

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Self-contained UI controller for the "Músculos trabajados" section inside AnalyticsFragment:
 * - Equidistant 4-button period selector (7D, 30D, 3M, Todo — zero clipping)
 * - Concise effective-sets rule note (Primary 1.0 · Secondary 0.5 · Warmup 0)
 * - Responsive layout (2 columns on wide screens / compact vertical stack on phones):
 *     Left/Top: Interactive Front &amp; Back {@link BodyMuscleMapView} with 3-tier semantic heat
 *     Right/Bottom: Styled ranked list with semantic circular badge, volume + %, tier pill
 *                   (Primario / Secundario / Bajo), and rounded progress bar
 * - Tapping either any muscle on the map or any row in the list opens {@link MuscleDetailBottomSheet}
 */
public final class MuscleAnalysisSectionController {

    private static final int COLOR_PRIMARY_EMERALD = 0xFF10B981;
    private static final int COLOR_SECONDARY_AMBER = 0xFFF59E0B;
    private static final int COLOR_LOW_INDIGO = 0xFF6366F1;

    private final Context context;
    private final FragmentManager fragmentManager;
    private final LinearLayout layoutRangeChips;
    private final MaterialButton btnModeMap;
    private final MaterialButton btnModeRadar;
    private final LinearLayout layoutContentSplit;
    private final View frameMapWrapper;
    private final BodyMuscleMapView bodyMuscleMapView;
    private final MaterialButton btnExpandMap;
    private final View layoutRadarContainer;
    private final RadarChart radarChart;
    private final LinearLayout layoutMuscleRankedList;
    private final View layoutMuscleEmpty;
    private final MaterialButton btnEmptyGoWorkout;
    private final MaterialButton btnEmptyShowAll;
    private final LinearLayout layoutUnmappedBanner;
    private final LinearLayout layoutUnmappedChips;
    @Nullable
    private final Runnable onGoToWorkout;

    private List<WorkoutSessionEntity> sessions = Collections.emptyList();
    private List<SetLogEntity> setLogs = Collections.emptyList();
    private MuscleVolumeCalculator.TimeRange selectedRange = MuscleVolumeCalculator.TimeRange.DAYS_30;
    private boolean showRadarMode = false;
    @Nullable
    private MuscleVolumeCalculator.MuscleVolumeReport currentReport;
    @Nullable
    private MuscleVolumeCalculator.RadarComparison currentRadarComparison;

    public MuscleAnalysisSectionController(@NonNull Context context,
                                           @NonNull FragmentManager fragmentManager,
                                           @NonNull View sectionRoot) {
        this(context, fragmentManager, sectionRoot, null);
    }

    public MuscleAnalysisSectionController(@NonNull Context context,
                                           @NonNull FragmentManager fragmentManager,
                                           @NonNull View sectionRoot,
                                           @Nullable Runnable onGoToWorkout) {
        this.context = context;
        this.fragmentManager = fragmentManager;
        this.onGoToWorkout = onGoToWorkout;
        this.layoutRangeChips = sectionRoot.findViewById(R.id.layoutMuscleRangeChips);
        this.btnModeMap = sectionRoot.findViewById(R.id.btnMuscleModeMap);
        this.btnModeRadar = sectionRoot.findViewById(R.id.btnMuscleModeRadar);
        this.layoutContentSplit = sectionRoot.findViewById(R.id.layoutMuscleContentSplit);
        this.frameMapWrapper = sectionRoot.findViewById(R.id.frameMuscleMapWrapper);
        this.bodyMuscleMapView = sectionRoot.findViewById(R.id.viewBodyMuscleMap);
        this.btnExpandMap = sectionRoot.findViewById(R.id.btnExpandMuscleMap);
        this.layoutRadarContainer = sectionRoot.findViewById(R.id.layoutMuscleRadarContainer);
        this.radarChart = sectionRoot.findViewById(R.id.chartMuscleRadar);
        this.layoutMuscleRankedList = sectionRoot.findViewById(R.id.layoutMuscleRankedList);
        this.layoutMuscleEmpty = sectionRoot.findViewById(R.id.layoutMuscleAnalysisEmpty);
        this.btnEmptyGoWorkout = sectionRoot.findViewById(R.id.btnMuscleEmptyGoWorkout);
        this.btnEmptyShowAll = sectionRoot.findViewById(R.id.btnMuscleEmptyShowAll);
        this.layoutUnmappedBanner = sectionRoot.findViewById(R.id.layoutMuscleUnmappedBanner);
        this.layoutUnmappedChips = sectionRoot.findViewById(R.id.layoutMuscleUnmappedChips);

        if (btnModeMap != null) {
            UiHelper.attachPressAnimation(btnModeMap);
            btnModeMap.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                showRadarMode = false;
                updateModeToggleUi();
            });
        }
        if (btnModeRadar != null) {
            UiHelper.attachPressAnimation(btnModeRadar);
            btnModeRadar.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                showRadarMode = true;
                updateModeToggleUi();
                renderRadarChart();
            });
        }
        if (btnExpandMap != null) {
            UiHelper.attachPressAnimation(btnExpandMap);
            btnExpandMap.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                showExpandedMuscleMapDialog();
            });
        }

        if (btnEmptyGoWorkout != null) {
            UiHelper.attachPressAnimation(btnEmptyGoWorkout);
            btnEmptyGoWorkout.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                if (this.onGoToWorkout != null) {
                    this.onGoToWorkout.run();
                }
            });
        }
        if (btnEmptyShowAll != null) {
            UiHelper.attachPressAnimation(btnEmptyShowAll);
            btnEmptyShowAll.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedRange = MuscleVolumeCalculator.TimeRange.ALL;
                renderRangeChips();
                recomputeAndRender();
            });
        }

        bodyMuscleMapView.setOnMuscleSelectedListener(this::openMuscleDetail);

        configureRadarChartStyle();
        updateModeToggleUi();
        renderRangeChips();
        recomputeAndRender();
    }

    private void updateModeToggleUi() {
        styleModePill(btnModeMap, !showRadarMode);
        styleModePill(btnModeRadar, showRadarMode);
        if (frameMapWrapper != null) {
            frameMapWrapper.setVisibility(showRadarMode ? View.GONE : View.VISIBLE);
        }
        if (layoutRadarContainer != null) {
            layoutRadarContainer.setVisibility(showRadarMode ? View.VISIBLE : View.GONE);
        }
    }

    private void styleModePill(@Nullable MaterialButton btn, boolean active) {
        if (btn == null) return;
        if (active) {
            btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_analytics));
            btn.setTextColor(ContextCompat.getColor(context, R.color.bg_dark));
            btn.setStrokeWidth(0);
        } else {
            btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            btn.setStrokeColorResource(R.color.btn_secondary_stroke);
            btn.setStrokeWidth(dp(1));
        }
    }

    private void applyResponsiveSplitLayout(boolean hasData) {
        // Always keep horizontal bars list at 100% width so labels never truncate.
        if (layoutContentSplit == null || frameMapWrapper == null || layoutMuscleRankedList == null) {
            return;
        }
        layoutContentSplit.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frameMapWrapper.setLayoutParams(mapLp);

        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        listLp.setMargins(0, dp(10), 0, 0);
        layoutMuscleRankedList.setLayoutParams(listLp);
    }

    private void configureRadarChartStyle() {
        if (radarChart == null) return;
        int border = ColorUtils.setAlphaComponent(
                ContextCompat.getColor(context, R.color.border_subtle), 190);
        int textSecondary = ContextCompat.getColor(context, R.color.text_secondary);

        radarChart.getDescription().setEnabled(false);
        radarChart.getLegend().setEnabled(false);
        radarChart.setRotationEnabled(false);
        radarChart.setHighlightPerTapEnabled(false);
        radarChart.setWebLineWidth(1f);
        radarChart.setWebColor(border);
        radarChart.setWebLineWidthInner(0.8f);
        radarChart.setWebColorInner(border);
        radarChart.setWebAlpha(210);
        radarChart.setExtraOffsets(24f, 16f, 24f, 16f);

        XAxis xAxis = radarChart.getXAxis();
        xAxis.setTextSize(10f);
        xAxis.setTextColor(textSecondary);
        xAxis.setYOffset(0f);
        xAxis.setXOffset(0f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(new String[]{
                context.getString(R.string.muscle_radar_back),
                context.getString(R.string.muscle_radar_chest),
                context.getString(R.string.muscle_radar_core),
                context.getString(R.string.muscle_radar_shoulders),
                context.getString(R.string.muscle_radar_neck),
                context.getString(R.string.muscle_radar_arms),
                context.getString(R.string.muscle_radar_forearms),
                context.getString(R.string.muscle_radar_glutes),
                context.getString(R.string.muscle_radar_legs),
                context.getString(R.string.muscle_radar_calves)
        }));

        YAxis yAxis = radarChart.getYAxis();
        yAxis.setLabelCount(4, true);
        yAxis.setAxisMinimum(0f);
        yAxis.setDrawLabels(false);
    }

    private void renderRadarChart() {
        if (radarChart == null || currentRadarComparison == null) return;
        MuscleVolumeCalculator.RadarCategory[] cats = MuscleVolumeCalculator.RadarCategory.values();
        List<RadarEntry> prevEntries = new java.util.ArrayList<>(cats.length);
        List<RadarEntry> curEntries = new java.util.ArrayList<>(cats.length);
        for (MuscleVolumeCalculator.RadarCategory cat : cats) {
            Double pv = currentRadarComparison.previousValues.get(cat);
            Double cv = currentRadarComparison.currentValues.get(cat);
            prevEntries.add(new RadarEntry(pv == null ? 0f : pv.floatValue()));
            curEntries.add(new RadarEntry(cv == null ? 0f : cv.floatValue()));
        }

        int accentColor = ContextCompat.getColor(context, R.color.accent_analytics);
        int mutedColor = ContextCompat.getColor(context, R.color.text_muted);

        RadarDataSet prevSet = new RadarDataSet(prevEntries, context.getString(R.string.muscle_radar_prev_period));
        prevSet.setColor(ColorUtils.setAlphaComponent(mutedColor, 180));
        prevSet.setFillColor(mutedColor);
        prevSet.setDrawFilled(true);
        prevSet.setFillAlpha(55);
        prevSet.setLineWidth(1.6f);
        prevSet.setDrawValues(false);

        RadarDataSet curSet = new RadarDataSet(curEntries, context.getString(R.string.muscle_radar_curr_period));
        curSet.setColor(accentColor);
        curSet.setFillColor(accentColor);
        curSet.setDrawFilled(true);
        curSet.setFillAlpha(95);
        curSet.setLineWidth(2.4f);
        curSet.setDrawValues(false);

        float axisMax = (float) Math.max(4.0, Math.ceil(currentRadarComparison.maxValue * 1.15));
        radarChart.getYAxis().setAxisMaximum(axisMax);
        RadarData data = new RadarData(prevSet, curSet);
        data.setDrawValues(false);
        radarChart.setData(data);
        radarChart.invalidate();
    }

    private void showExpandedMuscleMapDialog() {
        BodyMuscleMapView largeMap = new BodyMuscleMapView(context);
        if (currentReport != null) {
            largeMap.setMuscleVolumes(
                    currentReport.effectiveSetsByMuscle, currentReport.maxEffectiveSets);
        }
        largeMap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(420)));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(12), dp(10), dp(12), dp(8));
        container.addView(largeMap);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.muscle_analysis_title)
                .setView(container)
                .setNegativeButton(R.string.common_close, null)
                .create();

        largeMap.setOnMuscleSelectedListener(group -> {
            dialog.dismiss();
            openMuscleDetail(group);
        });
        dialog.show();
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
        MuscleVolumeCalculator.TimeRange[] ranges = MuscleVolumeCalculator.TimeRange.values();
        for (int i = 0; i < ranges.length; i++) {
            final MuscleVolumeCalculator.TimeRange range = ranges[i];
            boolean active = range == selectedRange;
            MaterialButton chip = createRangeButton(
                    context.getString(rangeLabelRes(range)), active, i < ranges.length - 1);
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
        long now = System.currentTimeMillis();
        currentReport = MuscleVolumeCalculator.compute(
                sessions, setLogs, catalog, customMap, selectedRange, now);
        currentRadarComparison = MuscleVolumeCalculator.computeRadarComparison(
                sessions, setLogs, catalog, customMap, selectedRange, now);

        bodyMuscleMapView.setMuscleVolumes(
                currentReport.effectiveSetsByMuscle, currentReport.maxEffectiveSets);
        renderRadarChart();

        List<MuscleVolumeCalculator.MuscleBreakdown> sortedDesc =
                currentReport.getSortedNonZeroBreakdowns();
        boolean hasData = !sortedDesc.isEmpty();
        applyResponsiveSplitLayout(hasData);

        if (!hasData) {
            if (layoutMuscleEmpty != null) {
                layoutMuscleEmpty.setVisibility(View.VISIBLE);
            }
            if (btnEmptyShowAll != null) {
                btnEmptyShowAll.setVisibility(
                        selectedRange != MuscleVolumeCalculator.TimeRange.ALL ? View.VISIBLE : View.GONE);
            }
            if (layoutMuscleRankedList != null) {
                layoutMuscleRankedList.removeAllViews();
                layoutMuscleRankedList.setVisibility(View.GONE);
            }
        } else {
            if (layoutMuscleEmpty != null) {
                layoutMuscleEmpty.setVisibility(View.GONE);
            }
            renderRankedMuscleList(sortedDesc, currentReport.maxEffectiveSets);
        }

        renderUnmappedExercisesBanner(currentReport.unmappedExercises);
    }

    private void renderRankedMuscleList(@NonNull List<MuscleVolumeCalculator.MuscleBreakdown> sortedDesc,
                                        double maxEffectiveSets) {
        if (layoutMuscleRankedList == null) {
            return;
        }
        layoutMuscleRankedList.removeAllViews();
        layoutMuscleRankedList.setVisibility(View.VISIBLE);

        double totalAllMuscles = 0.0;
        for (MuscleVolumeCalculator.MuscleBreakdown b : sortedDesc) {
            totalAllMuscles += Math.max(0.0, b.totalEffectiveSets);
        }
        double safeMax = Math.max(0.5, maxEffectiveSets);

        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int textSecondary = ContextCompat.getColor(context, R.color.text_secondary);
        int textMuted = ContextCompat.getColor(context, R.color.text_muted);
        int trackBg = ContextCompat.getColor(context, R.color.border_subtle);

        for (int i = 0; i < sortedDesc.size(); i++) {
            final MuscleVolumeCalculator.MuscleBreakdown b = sortedDesc.get(i);
            final double sets = Math.max(0.0, b.totalEffectiveSets);
            final float ratio = (float) Math.min(1.0, sets / safeMax);
            final int pct = totalAllMuscles > 0.0
                    ? Math.max(1, (int) Math.round((sets / totalAllMuscles) * 100.0))
                    : 0;

            final int tierColor;
            final int tierLabelRes;
            if (ratio >= 0.65f) {
                tierColor = COLOR_PRIMARY_EMERALD;
                tierLabelRes = R.string.muscle_tier_primary;
            } else if (ratio >= 0.30f) {
                tierColor = COLOR_SECONDARY_AMBER;
                tierLabelRes = R.string.muscle_tier_secondary;
            } else {
                tierColor = textMuted;
                tierLabelRes = R.string.muscle_tier_low;
            }
            final int barAccentColor = ratio >= 0.65f
                    ? COLOR_PRIMARY_EMERALD
                    : (ratio >= 0.30f ? COLOR_SECONDARY_AMBER : COLOR_LOW_INDIGO);

            LinearLayout rowCard = new LinearLayout(context);
            rowCard.setOrientation(LinearLayout.VERTICAL);
            rowCard.setPadding(dp(4), dp(8), dp(4), dp(8));
            rowCard.setClickable(true);
            rowCard.setFocusable(true);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowCard.setLayoutParams(cardLp);

            // Top row: circular badge + name/subtitle + tier pill
            LinearLayout topRow = new LinearLayout(context);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            String muscleName = context.getString(b.muscleGroup.labelRes);
            TextView tvBadgeIcon = new TextView(context);
            String initial = muscleName.isEmpty() ? "•"
                    : muscleName.substring(0, 1).toUpperCase(Locale.getDefault());
            tvBadgeIcon.setText(initial);
            tvBadgeIcon.setGravity(Gravity.CENTER);
            tvBadgeIcon.setTextSize(11.5f);
            tvBadgeIcon.setTypeface(Typeface.DEFAULT_BOLD);
            tvBadgeIcon.setTextColor(barAccentColor);
            GradientDrawable circleBg = new GradientDrawable();
            circleBg.setShape(GradientDrawable.OVAL);
            circleBg.setColor(ColorUtils.setAlphaComponent(barAccentColor, 36));
            tvBadgeIcon.setBackground(circleBg);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            iconLp.setMargins(0, 0, dp(8), 0);
            tvBadgeIcon.setLayoutParams(iconLp);

            LinearLayout textCol = new LinearLayout(context);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            colLp.setMargins(0, 0, dp(6), 0);
            textCol.setLayoutParams(colLp);

            TextView tvName = new TextView(context);
            tvName.setText(muscleName);
            tvName.setTextColor(textPrimary);
            tvName.setTextSize(13f);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            tvName.setMaxLines(1);
            tvName.setEllipsize(TextUtils.TruncateAt.END);

            TextView tvSub = new TextView(context);
            tvSub.setText(context.getString(
                    R.string.muscle_row_sets_percent,
                    MuscleDetailBottomSheet.formatEffectiveSets(sets),
                    pct));
            tvSub.setFontFeatureSettings("tnum");
            tvSub.setTextColor(textSecondary);
            tvSub.setTextSize(11.5f);
            tvSub.setMaxLines(1);
            tvSub.setEllipsize(TextUtils.TruncateAt.END);
            tvSub.setPadding(0, dp(1), 0, 0);

            textCol.addView(tvName);
            textCol.addView(tvSub);

            TextView tvTierPill = new TextView(context);
            tvTierPill.setText(tierLabelRes);
            tvTierPill.setTextSize(10f);
            tvTierPill.setTypeface(Typeface.DEFAULT_BOLD);
            tvTierPill.setMaxLines(1);
            tvTierPill.setTextColor(tierColor);
            tvTierPill.setPadding(dp(7), dp(2), dp(7), dp(2));
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(dp(99));
            pillBg.setColor(ColorUtils.setAlphaComponent(tierColor, 30));
            tvTierPill.setBackground(pillBg);

            topRow.addView(tvBadgeIcon);
            topRow.addView(textCol);
            topRow.addView(tvTierPill);
            rowCard.addView(topRow);

            // Bottom rounded 6dp horizontal progress bar proportional to max sets
            FrameLayout barTrack = new FrameLayout(context);
            LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
            trackLp.setMargins(0, dp(7), 0, 0);
            barTrack.setLayoutParams(trackLp);
            GradientDrawable trackDrawable = new GradientDrawable();
            trackDrawable.setCornerRadius(dp(99));
            trackDrawable.setColor(ColorUtils.setAlphaComponent(trackBg, 130));
            barTrack.setBackground(trackDrawable);

            LinearLayout barFillRow = new LinearLayout(context);
            barFillRow.setOrientation(LinearLayout.HORIZONTAL);
            barFillRow.setWeightSum(1f);
            barFillRow.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View barFill = new View(context);
            float fillWeight = Math.max(0.06f, ratio);
            barFill.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, fillWeight));
            GradientDrawable fillDrawable = new GradientDrawable();
            fillDrawable.setCornerRadius(dp(99));
            fillDrawable.setColor(barAccentColor);
            barFill.setBackground(fillDrawable);
            barFillRow.addView(barFill);

            if (fillWeight < 1f) {
                View spacer = new View(context);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - fillWeight));
                barFillRow.addView(spacer);
            }
            barTrack.addView(barFillRow);
            rowCard.addView(barTrack);

            UiHelper.attachPressAnimation(rowCard);
            rowCard.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                bodyMuscleMapView.setSelectedMuscle(b.muscleGroup);
                openMuscleDetail(b.muscleGroup);
            });

            layoutMuscleRankedList.addView(rowCard);

            if (i < sortedDesc.size() - 1) {
                View divider = new View(context);
                divider.setBackgroundColor(ColorUtils.setAlphaComponent(trackBg, 110));
                divider.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
                layoutMuscleRankedList.addView(divider);
            }
        }
    }

    private void renderUnmappedExercisesBanner(@NonNull List<String> unmapped) {
        if (unmapped.isEmpty()) {
            layoutUnmappedBanner.setVisibility(View.GONE);
            return;
        }
        layoutUnmappedBanner.setVisibility(View.VISIBLE);
        layoutUnmappedChips.removeAllViews();
        for (String exerciseName : unmapped) {
            MaterialButton chip = createUnmappedChip(exerciseName);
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

    private MaterialButton createRangeButton(@NonNull String label, boolean active, boolean addEndMargin) {
        MaterialButton chip = new MaterialButton(context);
        chip.setAllCaps(false);
        chip.setText(label);
        chip.setTextSize(12f);
        chip.setSingleLine(true);
        chip.setMaxLines(1);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setGravity(Gravity.CENTER);
        chip.setInsetTop(0);
        chip.setInsetBottom(0);
        chip.setMinWidth(0);
        chip.setMinHeight(0);
        chip.setPadding(dp(4), 0, dp(4), 0);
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        if (addEndMargin) {
            lp.setMargins(0, 0, dp(6), 0);
        }
        chip.setLayoutParams(lp);
        UiHelper.attachPressAnimation(chip);
        return chip;
    }

    private MaterialButton createUnmappedChip(@NonNull String label) {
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
        chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        chip.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        chip.setStrokeColorResource(R.color.btn_secondary_stroke);
        chip.setStrokeWidth(dp(1));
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
