package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.AnalyticsViewModel;
import com.gymcore.app.MainActivity;
import com.gymcore.app.ProUpgradeActivity;
import com.gymcore.app.R;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.billing.EntitlementsManager;
import com.gymcore.app.data.local.BodyMeasurementEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.models.AnalyticsData;
import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.analytics.BodyMeasurementsSectionController;
import com.gymcore.app.ui.analytics.MuscleAnalysisSectionController;
import com.gymcore.app.ui.workout.EditPastSessionBottomSheet;
import com.gymcore.app.util.BodyMeasurementAnalytics;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.WeeklyCrossSummaryEngine;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AnalyticsFragment extends Fragment {

    private AnalyticsViewModel viewModel;
    private LinearLayout layoutStatsContainer;
    private TextView tvAnalyticsUnit;
    private TextView tvSessionVolumeUnit;
    private Button btnPeriodToggle;
    private BarChart chartSessionVolume;
    private View layoutProAnalyticsLock;
    private View layoutWorkoutAnalyticsContent;
    private NestedScrollView scrollAnalytics;
    private View cardMuscleAnalysis;
    private View cardAnalyticsSessionHistory;
    private LinearLayout layoutAnalyticsSessionsContainer;
    private MaterialButton btnAnalyticsToggleSessions;
    private boolean showAllAnalyticsSessions = false;
    private View cardBodyMeasurements;
    private TextView tvWeeklySessionsSummary;
    private TextView tvWeeklyWeightSummary;
    private LinearLayout layoutWeeklyMetricsGrid;
    private TextView tvWeeklyCompactHighlight;
    private View cardWeeklySummary;
    private MaterialButton btnWeeklySummaryDetail;
    private String lastWeeklySessionsText = "";
    private String lastWeeklyWeightText = "";
    private final ArrayList<String> lastWeeklyInsightTexts = new ArrayList<>();
    private int[] lastWeeklyInsightColors = new int[0];
    private final ArrayList<String> lastWeeklyMissingItems = new ArrayList<>();
    private MuscleAnalysisSectionController muscleAnalysisController;
    private BodyMeasurementsSectionController bodyMeasurementsController;
    private List<BodyMeasurementEntity> latestBodyMeasurements = new ArrayList<>();
    private List<WorkoutSessionEntity> latestFinishedSessions = new ArrayList<>();
    private List<SetLogEntity> latestAllSetLogs = new ArrayList<>();
    private List<MealLogEntity> latestRecentMeals = new ArrayList<>();
    private String currentUnit;
    private String currentLengthUnit;
    private boolean isProUser;
    private AnalyticsData latestAnalyticsData;

    private final String[] periods = {"DAY", "WEEK", "MONTH", "YEAR"};
    private final int[] periodLabelRes = {
            R.string.analytics_period_day,
            R.string.analytics_period_week,
            R.string.analytics_period_month,
            R.string.analytics_period_year
    };
    private int currentPeriodIndex = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_analytics, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(this).get(AnalyticsViewModel.class);
        currentUnit = UnitConverter.getPreferredUnit(requireContext());
        currentLengthUnit = UnitConverter.getPreferredLengthUnit(requireContext());

        tvAnalyticsUnit = view.findViewById(R.id.tvAnalyticsUnit);
        tvSessionVolumeUnit = view.findViewById(R.id.tvSessionVolumeUnit);
        layoutStatsContainer = view.findViewById(R.id.layoutStatsContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutStatsContainer);

        chartSessionVolume = view.findViewById(R.id.chartSessionVolume);
        btnPeriodToggle = view.findViewById(R.id.btnPeriodToggle);
        layoutProAnalyticsLock = view.findViewById(R.id.layoutProAnalyticsLock);
        layoutWorkoutAnalyticsContent = view.findViewById(R.id.layoutWorkoutAnalyticsContent);
        scrollAnalytics = view.findViewById(R.id.scrollAnalytics);
        cardMuscleAnalysis = view.findViewById(R.id.cardMuscleAnalysis);
        cardAnalyticsSessionHistory = view.findViewById(R.id.cardAnalyticsSessionHistory);
        layoutAnalyticsSessionsContainer = view.findViewById(R.id.layoutAnalyticsSessionsContainer);
        btnAnalyticsToggleSessions = view.findViewById(R.id.btnAnalyticsToggleSessions);
        cardBodyMeasurements = view.findViewById(R.id.cardBodyMeasurements);
        if (btnAnalyticsToggleSessions != null) {
            UiHelper.attachPressAnimation(btnAnalyticsToggleSessions);
            btnAnalyticsToggleSessions.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                showAllAnalyticsSessions = !showAllAnalyticsSessions;
                renderAnalyticsSessionHistory();
            });
        }
        cardWeeklySummary = view.findViewById(R.id.cardWeeklySummary);
        btnWeeklySummaryDetail = view.findViewById(R.id.btnWeeklySummaryDetail);
        tvWeeklySessionsSummary = view.findViewById(R.id.tvWeeklySessionsSummary);
        tvWeeklyWeightSummary = view.findViewById(R.id.tvWeeklyWeightSummary);
        layoutWeeklyMetricsGrid = view.findViewById(R.id.layoutWeeklyMetricsGrid);
        tvWeeklyCompactHighlight = view.findViewById(R.id.tvWeeklyCompactHighlight);
        MaterialButton btnWeeklyGoToMuscles = view.findViewById(R.id.btnWeeklyGoToMuscles);
        MaterialButton btnWeeklyGoToMeasurements = view.findViewById(R.id.btnWeeklyGoToMeasurements);
        Button btnUnlock = view.findViewById(R.id.btnUnlockAnalytics);
        Button btnShareAnalytics = view.findViewById(R.id.btnShareAnalytics);
        UiHelper.attachPressAnimation(btnPeriodToggle, btnUnlock, btnShareAnalytics,
                btnWeeklySummaryDetail, btnWeeklyGoToMuscles, btnWeeklyGoToMeasurements);

        View.OnClickListener openWeeklyDetail = v -> {
            UiHelper.vibrateClick(requireContext());
            com.gymcore.app.ui.analytics.WeeklySummaryDetailBottomSheet.newInstance(
                    lastWeeklySessionsText,
                    lastWeeklyWeightText,
                    new ArrayList<>(lastWeeklyInsightTexts),
                    lastWeeklyInsightColors.clone(),
                    new ArrayList<>(lastWeeklyMissingItems)
            ).show(getChildFragmentManager(), "weekly_summary_detail");
        };
        if (cardWeeklySummary != null) {
            cardWeeklySummary.setOnClickListener(openWeeklyDetail);
        }
        if (btnWeeklySummaryDetail != null) {
            btnWeeklySummaryDetail.setOnClickListener(openWeeklyDetail);
        }

        muscleAnalysisController = new MuscleAnalysisSectionController(
                requireContext(), getChildFragmentManager(), cardMuscleAnalysis);
        bodyMeasurementsController = new BodyMeasurementsSectionController(
                requireContext(), viewModel, cardBodyMeasurements);

        if (btnWeeklyGoToMuscles != null) {
            btnWeeklyGoToMuscles.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                if (scrollAnalytics != null && cardMuscleAnalysis != null) {
                    scrollAnalytics.smoothScrollTo(0, cardMuscleAnalysis.getTop());
                }
            });
        }
        if (btnWeeklyGoToMeasurements != null) {
            btnWeeklyGoToMeasurements.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                if (scrollAnalytics != null && cardBodyMeasurements != null) {
                    scrollAnalytics.smoothScrollTo(0, cardBodyMeasurements.getTop());
                }
            });
        }

        viewModel.getAnalyticsData().observe(getViewLifecycleOwner(), data -> {
            latestAnalyticsData = data;
            renderAnalyticsData(data);
        });
        viewModel.getBodyMeasurements().observe(getViewLifecycleOwner(), measurements -> {
            latestBodyMeasurements = measurements == null ? new ArrayList<>() : measurements;
            if (bodyMeasurementsController != null) {
                bodyMeasurementsController.setRecords(latestBodyMeasurements);
            }
            renderWeeklySummaryCard();
        });
        viewModel.getFinishedSessions().observe(getViewLifecycleOwner(), sessions -> {
            latestFinishedSessions = sessions == null ? new ArrayList<>() : sessions;
            if (muscleAnalysisController != null) {
                muscleAnalysisController.setData(latestFinishedSessions, latestAllSetLogs);
            }
            renderAnalyticsSessionHistory();
            renderWeeklySummaryCard();
        });
        viewModel.getAllSetLogs().observe(getViewLifecycleOwner(), sets -> {
            latestAllSetLogs = sets == null ? new ArrayList<>() : sets;
            if (muscleAnalysisController != null) {
                muscleAnalysisController.setData(latestFinishedSessions, latestAllSetLogs);
            }
            renderWeeklySummaryCard();
        });
        viewModel.getRecentMeals().observe(getViewLifecycleOwner(), meals -> {
            latestRecentMeals = meals == null ? new ArrayList<>() : meals;
            renderWeeklySummaryCard();
        });
        BillingManager billingManager = BillingManager.getInstance(requireContext().getApplicationContext());
        billingManager.getIsProUser().observe(getViewLifecycleOwner(), isPro -> {
            isProUser = Boolean.TRUE.equals(isPro);
            updatePeriodView();
        });

        tvAnalyticsUnit.setText(getString(R.string.analytics_unit_header, currentUnit));

        btnPeriodToggle.setOnClickListener(v -> {
            UiHelper.vibrateClick(requireContext());
            currentPeriodIndex = (currentPeriodIndex + 1) % periods.length;
            updatePeriodView();
        });
        btnUnlock.setOnClickListener(v -> openProUpgrade());
        if (btnShareAnalytics != null) {
            btnShareAnalytics.setOnClickListener(v -> openShareAnalyticsSheet());
        }

        updatePeriodView();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getContext() != null && tvAnalyticsUnit != null) {
            String preferred = UnitConverter.getPreferredUnit(requireContext());
            String preferredLen = UnitConverter.getPreferredLengthUnit(requireContext());
            boolean unitChanged = !preferred.equals(currentUnit) || !preferredLen.equals(currentLengthUnit);
            if (unitChanged) {
                currentUnit = preferred;
                currentLengthUnit = preferredLen;
                tvAnalyticsUnit.setText(getString(R.string.analytics_unit_header, currentUnit));
                if (latestAnalyticsData != null) {
                    renderAnalyticsData(latestAnalyticsData);
                }
                renderWeeklySummaryCard();
            }
            if (bodyMeasurementsController != null) {
                bodyMeasurementsController.onUnitsRefreshed();
            }
            if (muscleAnalysisController != null) {
                muscleAnalysisController.refreshCustomMappings();
            }
        }
    }

    private void renderAnalyticsSessionHistory() {
        if (!isAdded() || cardAnalyticsSessionHistory == null || layoutAnalyticsSessionsContainer == null) {
            return;
        }
        Context context = requireContext();
        layoutAnalyticsSessionsContainer.removeAllViews();
        if (latestFinishedSessions.isEmpty()) {
            cardAnalyticsSessionHistory.setVisibility(View.GONE);
            return;
        }
        cardAnalyticsSessionHistory.setVisibility(View.VISIBLE);

        int limit = showAllAnalyticsSessions
                ? Math.min(latestFinishedSessions.size(), 30)
                : Math.min(latestFinishedSessions.size(), 5);

        for (int i = 0; i < limit; i++) {
            final WorkoutSessionEntity session = latestFinishedSessions.get(i);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(8));
            row.setLayoutParams(lp);
            UiHelper.attachPressAnimation(row);

            LinearLayout info = new LinearLayout(context);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(context);
            tvName.setText(session.sessionName != null && !session.sessionName.trim().isEmpty()
                    ? session.sessionName : getString(R.string.workout_default_session));
            tvName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvName.setTextSize(13.5f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);

            long ts = session.startTimestamp != null && session.startTimestamp > 0L
                    ? session.startTimestamp : session.updatedAt;
            String dur = UnitConverter.formatDuration(Math.max(0L, session.durationSeconds));
            TextView tvMeta = new TextView(context);
            tvMeta.setText(DateTimeFormatHelper.formatDateTime(ts) + " · " + dur);
            tvMeta.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvMeta.setTextSize(11.5f);
            tvMeta.setPadding(0, dp(3), 0, 0);

            info.addView(tvName);
            info.addView(tvMeta);

            MaterialButton btnEdit = new MaterialButton(context);
            btnEdit.setAllCaps(false);
            btnEdit.setText(R.string.common_edit);
            btnEdit.setTextSize(12f);
            btnEdit.setInsetTop(0);
            btnEdit.setInsetBottom(0);
            btnEdit.setMinWidth(0);
            btnEdit.setMinHeight(0);
            btnEdit.setPadding(dp(12), 0, dp(12), 0);
            btnEdit.setCornerRadius(dp(10));
            btnEdit.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnEdit.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
            btnEdit.setStrokeColorResource(R.color.accent_analytics);
            btnEdit.setStrokeWidth(dp(1));
            LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            editLp.setMargins(dp(8), 0, 0, 0);
            btnEdit.setLayoutParams(editLp);

            View.OnClickListener openEditor = v -> {
                UiHelper.vibrateClick(context);
                EditPastSessionBottomSheet.newInstance(session.id)
                        .show(getChildFragmentManager(), "edit_past_session");
            };
            row.setOnClickListener(openEditor);
            btnEdit.setOnClickListener(openEditor);

            row.addView(info);
            row.addView(btnEdit);
            layoutAnalyticsSessionsContainer.addView(row);
        }

        if (btnAnalyticsToggleSessions != null) {
            if (latestFinishedSessions.size() > 5) {
                btnAnalyticsToggleSessions.setVisibility(View.VISIBLE);
                btnAnalyticsToggleSessions.setText(showAllAnalyticsSessions
                        ? getString(R.string.body_measurements_show_less)
                        : getString(R.string.body_measurements_show_all, latestFinishedSessions.size()));
            } else {
                btnAnalyticsToggleSessions.setVisibility(View.GONE);
            }
        }
    }

    private void renderWeeklySummaryCard() {
        if (!isAdded() || tvWeeklySessionsSummary == null || tvWeeklyWeightSummary == null) {
            return;
        }
        Context context = requireContext();
        long now = System.currentTimeMillis();
        WeeklyCrossSummaryEngine.WeeklyCrossReport report = WeeklyCrossSummaryEngine.evaluate(
                latestFinishedSessions, latestAllSetLogs, latestBodyMeasurements, latestRecentMeals, now);

        lastWeeklySessionsText = report.currentSessionsCount > 0
                ? getString(R.string.weekly_summary_sessions, report.currentSessionsCount)
                : getString(R.string.weekly_summary_no_sessions);
        tvWeeklySessionsSummary.setText(lastWeeklySessionsText);

        BodyMeasurementAnalytics.Summary bmSummary =
                BodyMeasurementAnalytics.computeSummary(latestBodyMeasurements, now);
        List<String[]> metrics = new ArrayList<>();
        String lenUnit = UnitConverter.getPreferredLengthUnit(context);
        String wSuffix = UnitConverter.UNIT_LB.equals(currentUnit) ? "lb" : "kg";

        if (bmSummary.latestWeightKg != null) {
            metrics.add(new String[]{
                    getString(R.string.weekly_metric_current_weight),
                    UnitConverter.formatWeight(bmSummary.latestWeightKg, currentUnit)
            });
        }
        if (bmSummary.movingAvg7dKg != null) {
            metrics.add(new String[]{
                    getString(R.string.weekly_metric_avg_7d),
                    UnitConverter.formatWeight(bmSummary.movingAvg7dKg, currentUnit)
            });
        }
        if (report.currentWaistCm != null) {
            metrics.add(new String[]{
                    getString(R.string.weekly_metric_waist),
                    UnitConverter.formatLength(report.currentWaistCm, lenUnit)
            });
        }
        if (report.currentVolumeKg > 0.0) {
            metrics.add(new String[]{
                    getString(R.string.weekly_metric_volume_7d),
                    String.format(Locale.US, "%.0f %s",
                            UnitConverter.fromStorageKg(report.currentVolumeKg, currentUnit), wSuffix)
            });
        }
        if (report.currentAvgDailyCalories != null) {
            metrics.add(new String[]{
                    getString(R.string.weekly_metric_calories_day),
                    Math.round(report.currentAvgDailyCalories) + " kcal"
            });
        }
        if (report.currentAvgDailyProteinG != null) {
            metrics.add(new String[]{
                    getString(R.string.weekly_metric_protein_day),
                    Math.round(report.currentAvgDailyProteinG) + " g"
            });
        }

        if (metrics.isEmpty()) {
            lastWeeklyWeightText = getString(R.string.weekly_summary_no_weight);
            tvWeeklyWeightSummary.setText(lastWeeklyWeightText);
            tvWeeklyWeightSummary.setVisibility(View.VISIBLE);
            if (layoutWeeklyMetricsGrid != null) {
                layoutWeeklyMetricsGrid.removeAllViews();
                layoutWeeklyMetricsGrid.setVisibility(View.GONE);
            }
        } else {
            StringBuilder detailSummary = new StringBuilder();
            for (int i = 0; i < metrics.size(); i++) {
                if (i > 0) detailSummary.append("\n");
                detailSummary.append(metrics.get(i)[0]).append(": ").append(metrics.get(i)[1]);
            }
            lastWeeklyWeightText = detailSummary.toString();
            tvWeeklyWeightSummary.setVisibility(View.GONE);
            renderWeeklyMetricsGrid(context, metrics);
        }

        lastWeeklyInsightTexts.clear();
        List<Integer> colorList = new ArrayList<>();
        for (WeeklyCrossSummaryEngine.CrossInsight insight : report.insights) {
            String line = formatWeeklyInsight(insight);
            if (line == null || line.isEmpty()) continue;
            lastWeeklyInsightTexts.add(line);
            colorList.add(colorForInsight(insight.kind));
        }
        lastWeeklyInsightColors = new int[colorList.size()];
        for (int i = 0; i < colorList.size(); i++) {
            lastWeeklyInsightColors[i] = colorList.get(i);
        }

        lastWeeklyMissingItems.clear();
        for (WeeklyCrossSummaryEngine.MissingDomain domain : report.missingDomains) {
            lastWeeklyMissingItems.add(getString(missingDomainLabelRes(domain)));
        }

        if (tvWeeklyCompactHighlight != null) {
            if (!lastWeeklyInsightTexts.isEmpty()) {
                tvWeeklyCompactHighlight.setText(lastWeeklyInsightTexts.get(0));
                tvWeeklyCompactHighlight.setTextColor(
                        ContextCompat.getColor(context, lastWeeklyInsightColors[0]));
                tvWeeklyCompactHighlight.setVisibility(View.VISIBLE);
            } else if (!lastWeeklyMissingItems.isEmpty()) {
                int missingCount = lastWeeklyMissingItems.size();
                tvWeeklyCompactHighlight.setText(missingCount == 1
                        ? getString(R.string.weekly_summary_missing_compact_one)
                        : getString(R.string.weekly_summary_missing_compact, missingCount));
                tvWeeklyCompactHighlight.setTextColor(
                        ContextCompat.getColor(context, R.color.text_muted));
                tvWeeklyCompactHighlight.setVisibility(View.VISIBLE);
            } else {
                tvWeeklyCompactHighlight.setVisibility(View.GONE);
            }
        }
    }

    private void renderWeeklyMetricsGrid(@NonNull Context context, @NonNull List<String[]> metrics) {
        if (layoutWeeklyMetricsGrid == null) {
            return;
        }
        layoutWeeklyMetricsGrid.removeAllViews();
        layoutWeeklyMetricsGrid.setVisibility(View.VISIBLE);

        int textMuted = ContextCompat.getColor(context, R.color.text_muted);
        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int gapHalf = dp(4);
        int rowGap = dp(8);

        for (int i = 0; i < metrics.size(); i += 2) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum(2f);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rowLp.setMargins(0, rowGap, 0, 0);
            }
            row.setLayoutParams(rowLp);

            row.addView(createWeeklyMetricCell(context, metrics.get(i)[0], metrics.get(i)[1],
                    textMuted, textPrimary, 0, gapHalf));

            if (i + 1 < metrics.size()) {
                row.addView(createWeeklyMetricCell(context, metrics.get(i + 1)[0], metrics.get(i + 1)[1],
                        textMuted, textPrimary, gapHalf, 0));
            } else {
                View spacer = new View(context);
                LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, 1, 1f);
                spLp.setMargins(gapHalf, 0, 0, 0);
                spacer.setLayoutParams(spLp);
                row.addView(spacer);
            }
            layoutWeeklyMetricsGrid.addView(row);
        }
    }

    private LinearLayout createWeeklyMetricCell(@NonNull Context context,
                                                @NonNull String label,
                                                @NonNull String value,
                                                int labelColor,
                                                int valueColor,
                                                int marginStart,
                                                int marginEnd) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        cell.setPadding(dp(11), dp(8), dp(11), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(marginStart, 0, marginEnd, 0);
        cell.setLayoutParams(lp);

        TextView tvLabel = new TextView(context);
        tvLabel.setText(label);
        tvLabel.setTextColor(labelColor);
        tvLabel.setTextSize(11.5f);
        tvLabel.setMaxLines(1);
        tvLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView tvValue = new TextView(context);
        tvValue.setText(value);
        tvValue.setTextColor(valueColor);
        tvValue.setTextSize(14f);
        tvValue.setTypeface(Typeface.DEFAULT_BOLD);
        tvValue.setMaxLines(1);
        tvValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tvValue.setPadding(0, dp(2), 0, 0);

        cell.addView(tvLabel);
        cell.addView(tvValue);
        return cell;
    }

    @Nullable
    private String formatWeeklyInsight(@NonNull WeeklyCrossSummaryEngine.CrossInsight insight) {
        String lenUnit = UnitConverter.getPreferredLengthUnit(requireContext());
        String wSuffix = UnitConverter.UNIT_LB.equals(currentUnit) ? "lb" : "kg";
        switch (insight.kind) {
            case RECOMP_WAIST_DOWN_STRENGTH_UP:
                return getString(R.string.weekly_insight_recomp,
                        UnitConverter.formatLength(insight.primaryValue, lenUnit),
                        insight.exerciseName != null ? insight.exerciseName : "",
                        UnitConverter.formatWeight(insight.secondaryValue, currentUnit));
            case LEAN_GAIN_WEIGHT_UP_STRENGTH_UP:
                return getString(R.string.weekly_insight_lean_gain,
                        UnitConverter.formatWeight(insight.primaryValue, currentUnit),
                        insight.exerciseName != null ? insight.exerciseName : "",
                        UnitConverter.formatWeight(insight.secondaryValue, currentUnit));
            case CUT_WEIGHT_DOWN_CALORIES_TRACKED:
                return getString(R.string.weekly_insight_cut_tracked,
                        UnitConverter.formatWeight(insight.primaryValue, currentUnit),
                        Math.round(insight.secondaryValue));
            case STRENGTH_PROGRESSION:
                return getString(R.string.weekly_insight_strength_up,
                        insight.exerciseName != null ? insight.exerciseName : "",
                        UnitConverter.formatWeight(insight.primaryValue, currentUnit));
            case STRENGTH_DROP:
                return getString(R.string.weekly_insight_strength_down,
                        insight.exerciseName != null ? insight.exerciseName : "",
                        UnitConverter.formatWeight(insight.primaryValue, currentUnit));
            case VOLUME_UP:
                return getString(R.string.weekly_insight_volume_up,
                        Math.round(insight.primaryValue),
                        String.format(Locale.US, "%.0f %s",
                                UnitConverter.fromStorageKg(insight.secondaryValue, currentUnit), wSuffix));
            case VOLUME_DOWN:
                return getString(R.string.weekly_insight_volume_down,
                        Math.round(insight.primaryValue),
                        String.format(Locale.US, "%.0f %s",
                                UnitConverter.fromStorageKg(insight.secondaryValue, currentUnit), wSuffix));
            case WAIST_DOWN:
                return getString(R.string.weekly_insight_waist_down,
                        UnitConverter.formatLength(insight.primaryValue, lenUnit));
            case WAIST_UP:
                return getString(R.string.weekly_insight_waist_up,
                        UnitConverter.formatLength(insight.primaryValue, lenUnit));
            case WEIGHT_TREND:
                String sign = insight.primaryValue >= 0 ? "+" : "-";
                return getString(R.string.weekly_insight_weight_trend,
                        sign + UnitConverter.formatWeight(Math.abs(insight.primaryValue), currentUnit));
            case NUTRITION_SUMMARY:
                return getString(R.string.weekly_insight_nutrition_avg,
                        Math.round(insight.primaryValue),
                        Math.round(insight.secondaryValue));
            default:
                return null;
        }
    }

    private static int colorForInsight(@NonNull WeeklyCrossSummaryEngine.InsightKind kind) {
        switch (kind) {
            case RECOMP_WAIST_DOWN_STRENGTH_UP:
            case LEAN_GAIN_WEIGHT_UP_STRENGTH_UP:
            case STRENGTH_PROGRESSION:
            case VOLUME_UP:
            case WAIST_DOWN:
                return R.color.positive_gain;
            case STRENGTH_DROP:
            case WAIST_UP:
                return R.color.accent_pro;
            default:
                return R.color.text_primary;
        }
    }

    private static int missingDomainLabelRes(@NonNull WeeklyCrossSummaryEngine.MissingDomain domain) {
        switch (domain) {
            case TRAINING_CURRENT_WEEK:
                return R.string.weekly_missing_training_current;
            case TRAINING_PREVIOUS_WEEK:
                return R.string.weekly_missing_training_previous;
            case STRENGTH_COMPARISON:
                return R.string.weekly_missing_strength_overlap;
            case BODY_WEIGHT:
                return R.string.weekly_missing_weight;
            case WAIST:
                return R.string.weekly_missing_waist;
            case NUTRITION:
            default:
                return R.string.weekly_missing_nutrition;
        }
    }

    private void updatePeriodView() {
        String period = periods[currentPeriodIndex];
        boolean periodAvailable = EntitlementsManager.hasAccess(
                featureForPeriod(period), isProUser, false);
        btnPeriodToggle.setText(getString(R.string.analytics_period_label,
                getString(periodLabelRes[currentPeriodIndex]),
                periodAvailable ? "  ↻" : "  🔒"));
        layoutProAnalyticsLock.setVisibility(periodAvailable ? View.GONE : View.VISIBLE);
        if (layoutWorkoutAnalyticsContent != null) {
            layoutWorkoutAnalyticsContent.setVisibility(periodAvailable ? View.VISIBLE : View.GONE);
        }
        if (periodAvailable) {
            viewModel.setPeriod(period);
        }
    }

    private static EntitlementsManager.Feature featureForPeriod(String period) {
        switch (period) {
            case "DAY":
                return EntitlementsManager.Feature.DAY_ANALYTICS;
            case "WEEK":
                return EntitlementsManager.Feature.WEEK_ANALYTICS;
            case "MONTH":
                return EntitlementsManager.Feature.MONTH_ANALYTICS;
            case "YEAR":
                return EntitlementsManager.Feature.YEAR_ANALYTICS;
            default:
                throw new IllegalArgumentException("Unknown analytics period: " + period);
        }
    }

    private void openProUpgrade() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToTab(3);
        } else if (getContext() != null) {
            startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
        }
    }

    private void renderAnalyticsData(AnalyticsData data) {
        if (data == null || !isAdded()) {
            return;
        }
        String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";
        tvSessionVolumeUnit.setText(getString(R.string.analytics_session_volume_title, unitSuffix));
        renderSessionVolumeChart(data.sessionVolumes, unitSuffix);
        renderExerciseProgress(data.exerciseProgress);
    }

    private void renderSessionVolumeChart(List<AnalyticsData.SessionVolume> volumes, String unitSuffix) {
        Context context = requireContext();
        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        chartSessionVolume.setNoDataText(getString(R.string.analytics_chart_no_data));
        chartSessionVolume.setNoDataTextColor(labelColor);
        chartSessionVolume.setDescription(null);
        chartSessionVolume.setDrawGridBackground(false);
        chartSessionVolume.setDrawBorders(false);
        chartSessionVolume.setTouchEnabled(true);
        chartSessionVolume.setScaleEnabled(false);
        chartSessionVolume.setPinchZoom(false);
        chartSessionVolume.getAxisRight().setEnabled(false);
        chartSessionVolume.getAxisLeft().setTextColor(labelColor);
        chartSessionVolume.getAxisLeft().setTextSize(10f);
        chartSessionVolume.getAxisLeft().setDrawGridLines(false);
        chartSessionVolume.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });
        chartSessionVolume.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
        chartSessionVolume.getXAxis().setTextColor(labelColor);
        chartSessionVolume.getXAxis().setTextSize(9f);
        chartSessionVolume.getXAxis().setDrawGridLines(false);
        chartSessionVolume.getXAxis().setGranularity(1f);
        chartSessionVolume.getXAxis().setLabelCount(Math.max(1, Math.min(volumes.size(), 4)), false);
        chartSessionVolume.getXAxis().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int index = Math.round(value);
                return index >= 0 && index < volumes.size() ? volumes.get(index).date : "";
            }
        });
        chartSessionVolume.getLegend().setEnabled(false);
        chartSessionVolume.setExtraOffsets(8f, 4f, 8f, 8f);

        if (volumes.size() < 2) {
            chartSessionVolume.clear();
            chartSessionVolume.invalidate();
            return;
        }

        List<BarEntry> entries = new ArrayList<>();
        for (int i = 0; i < volumes.size(); i++) {
            double displayVolume = UnitConverter.fromStorageKg(volumes.get(i).volumeKg, currentUnit);
            entries.add(new BarEntry(i, (float) displayVolume));
        }
        BarDataSet dataSet = new BarDataSet(entries,
                getString(R.string.analytics_chart_volume_legend, unitSuffix));
        dataSet.setColor(ContextCompat.getColor(context, R.color.accent_analytics));
        dataSet.setValueTextColor(ContextCompat.getColor(context, R.color.text_primary));
        dataSet.setValueTextSize(9f);
        dataSet.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });
        chartSessionVolume.setData(new BarData(dataSet));
        chartSessionVolume.setFitBars(true);
        chartSessionVolume.animateY(650, Easing.EaseInOutCubic);
        chartSessionVolume.invalidate();
    }

    private void renderExerciseProgress(List<ExerciseProgress> list) {
        Context context = requireContext();
        layoutStatsContainer.removeAllViews();

        if (list.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(R.string.analytics_empty_exercises);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            empty.setTextSize(14f);
            empty.setPadding(dp(12), dp(32), dp(12), dp(32));
            layoutStatsContainer.addView(empty);
            return;
        }

        String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";

        for (ExerciseProgress item : list) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            card.setElevation(dp(2));
            card.setPadding(dp(16), dp(16), dp(16), dp(16));

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            cardParams.setMargins(0, 0, 0, dp(12));
            card.setLayoutParams(cardParams);

            LinearLayout headerTitleRow = new LinearLayout(context);
            headerTitleRow.setOrientation(LinearLayout.HORIZONTAL);
            headerTitleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvName = new TextView(context);
            tvName.setText(item.exerciseName);
            tvName.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
            tvName.setTextSize(16f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);
            tvName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            MaterialButton btnSharePr = new MaterialButton(context);
            btnSharePr.setText("");
            btnSharePr.setContentDescription(getString(R.string.cd_share_pr, item.exerciseName));
            btnSharePr.setIconResource(R.drawable.ic_share);
            btnSharePr.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
            btnSharePr.setIconPadding(0);
            btnSharePr.setIconSize(dp(15));
            btnSharePr.setIconTint(ContextCompat.getColorStateList(context, R.color.accent_pro));
            btnSharePr.setInsetTop(0);
            btnSharePr.setInsetBottom(0);
            btnSharePr.setMinWidth(0);
            btnSharePr.setMinHeight(0);
            btnSharePr.setPadding(0, 0, 0, 0);
            btnSharePr.setCornerRadius(dp(10));
            btnSharePr.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnSharePr.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnSharePr.setStrokeWidth(dp(1));
            LinearLayout.LayoutParams sharePrParams = new LinearLayout.LayoutParams(dp(32), dp(32));
            sharePrParams.setMargins(0, 0, dp(6), 0);
            btnSharePr.setLayoutParams(sharePrParams);
            btnSharePr.setOnClickListener(v -> openShareExercisePrSheet(item));

            MaterialButton btnDeleteExerciseLogs = new MaterialButton(context);
            btnDeleteExerciseLogs.setAllCaps(false);
            btnDeleteExerciseLogs.setText(R.string.analytics_delete_logs_btn);
            btnDeleteExerciseLogs.setTextSize(12f);
            btnDeleteExerciseLogs.setPadding(dp(8), 0, dp(8), 0);
            btnDeleteExerciseLogs.setCornerRadius(dp(12));
            btnDeleteExerciseLogs.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnDeleteExerciseLogs.setTextColor(ContextCompat.getColor(context, R.color.negative_drop));
            btnDeleteExerciseLogs.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnDeleteExerciseLogs.setStrokeWidth(dp(1));
            btnDeleteExerciseLogs.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
            btnDeleteExerciseLogs.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                new AlertDialog.Builder(context)
                        .setTitle(R.string.analytics_delete_logs_title)
                        .setMessage(getString(R.string.analytics_delete_logs_message, item.exerciseName))
                        .setPositiveButton(R.string.analytics_delete_logs_confirm, (d, w) -> {
                            UiHelper.vibrateSuccess(context);
                            viewModel.deleteExerciseRecords(item.exerciseName);
                            UiHelper.showToast(context, getString(R.string.analytics_logs_deleted_toast));
                        })
                        .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                        .show();
            });
            UiHelper.attachPressAnimation(btnSharePr, btnDeleteExerciseLogs);

            headerTitleRow.addView(tvName);
            headerTitleRow.addView(btnSharePr);
            headerTitleRow.addView(btnDeleteExerciseLogs);
            card.addView(headerTitleRow);

            TextView tvDates = new TextView(context);
            tvDates.setGravity(Gravity.CENTER);
            tvDates.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            tvDates.setTextSize(11.5f);
            tvDates.setPadding(0, dp(4), 0, dp(6));
            if (item.hasPreviousSession()) {
                tvDates.setText(item.previousDate + "  →  " + item.latestDate);
            } else {
                tvDates.setText(getString(R.string.analytics_first_session, item.latestDate));
            }
            card.addView(tvDates);

            List<String> badges = new ArrayList<>();
            if (item.beatWeight()) badges.add(getString(R.string.analytics_badge_weight));
            if (item.beatReps()) badges.add(getString(R.string.analytics_badge_reps));
            if (item.beatSets()) badges.add(getString(R.string.analytics_badge_sets));
            if (item.beatVolume()) badges.add(getString(R.string.analytics_badge_volume));

            if (!badges.isEmpty()) {
                TextView tvBadges = new TextView(context);
                tvBadges.setText(String.join("   ", badges));
                tvBadges.setGravity(Gravity.CENTER);
                tvBadges.setTextColor(ContextCompat.getColor(context, R.color.positive_gain));
                tvBadges.setTextSize(12f);
                tvBadges.setTypeface(tvBadges.getTypeface(), Typeface.BOLD);
                tvBadges.setPadding(0, 0, 0, dp(8));
                card.addView(tvBadges);
            }

            TextView chartTitle = new TextView(context);
            chartTitle.setText(getString(R.string.analytics_chart_max_1rm_title, unitSuffix));
            chartTitle.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            chartTitle.setTextSize(12f);
            chartTitle.setPadding(0, dp(4), 0, dp(2));
            card.addView(chartTitle);
            card.addView(createExerciseProgressChart(item));

            View divider = new View(context);
            divider.setBackgroundColor(ContextCompat.getColor(context, R.color.border_subtle));
            LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            divParams.setMargins(0, dp(8), 0, dp(8));
            divider.setLayoutParams(divParams);
            card.addView(divider);

            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setPadding(0, 0, 0, dp(4));
            headerRow.addView(makeCell(getString(R.string.col_set), 0.6f, R.color.text_muted, true));
            headerRow.addView(makeCell(getString(R.string.analytics_col_previous), 1.2f, R.color.text_muted, true));
            headerRow.addView(makeCell(getString(R.string.analytics_col_current), 1.4f, R.color.text_muted, true));
            card.addView(headerRow);

            int maxRows = Math.max(item.latestSets.size(), item.previousSets.size());
            for (int i = 0; i < maxRows; i++) {
                final SetLog prevSet = i < item.previousSets.size() ? item.previousSets.get(i) : null;
                final SetLog currSet = i < item.latestSets.size() ? item.latestSets.get(i) : null;
                final int rowIndex = i;

                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(5), 0, dp(5));

                String prevText = prevSet != null
                        ? String.format(Locale.US, "%.1f %s × %d",
                        UnitConverter.fromStorageKg(prevSet.weightKg, currentUnit), unitSuffix, prevSet.reps)
                        : "-";

                String currText = "-";
                boolean setImproved = false;
                if (currSet != null) {
                    double currW = UnitConverter.fromStorageKg(currSet.weightKg, currentUnit);
                    currText = String.format(Locale.US, "%.1f %s × %d", currW, unitSuffix, currSet.reps);
                    if (prevSet != null) {
                        double prevVol = prevSet.weightKg * prevSet.reps;
                        double currVol = currSet.weightKg * currSet.reps;
                        if (currSet.weightKg > prevSet.weightKg
                                || currSet.reps > prevSet.reps
                                || currVol > prevVol) {
                            setImproved = true;
                            currText += " 🏆";
                        }
                    } else if (item.hasPreviousSession()) {
                        setImproved = true;
                        currText += " 🏆";
                    }
                }

                row.addView(makeCell(String.valueOf(i + 1), 0.6f, R.color.text_secondary, true));
                row.addView(makeCell(prevText, 1.2f, R.color.text_secondary, false));
                row.addView(makeCell(currText, 1.4f,
                        setImproved ? R.color.positive_gain : R.color.text_primary, setImproved));

                if (currSet != null) {
                    row.setOnClickListener(v -> {
                        UiHelper.vibrateClick(context);
                        showEditOrDeleteSetDialog(currSet, item.exerciseName, rowIndex + 1);
                    });
                }

                card.addView(row);
            }

            layoutStatsContainer.addView(card);
        }
    }

    private LineChart createExerciseProgressChart(ExerciseProgress progress) {
        Context context = requireContext();
        LineChart chart = new LineChart(context);
        chart.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));
        chart.setNoDataText(getString(R.string.analytics_chart_no_data));
        chart.setNoDataTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        chart.setDescription(null);
        chart.setDrawGridBackground(false);
        chart.setDrawBorders(false);
        chart.setTouchEnabled(true);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.getAxisRight().setEnabled(false);
        chart.getAxisLeft().setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        chart.getAxisLeft().setTextSize(10f);
        chart.getAxisLeft().setDrawGridLines(false);
        chart.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });

        XAxis xAxis = chart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        xAxis.setTextSize(9f);
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(1f);
        xAxis.setLabelCount(Math.max(1, Math.min(progress.history.size(), 4)), false);
        xAxis.setAvoidFirstLastClipping(true);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int index = Math.round(value);
                return index >= 0 && index < progress.history.size()
                        ? progress.history.get(index).date : "";
            }
        });

        Legend legend = chart.getLegend();
        legend.setEnabled(true);
        legend.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        legend.setTextSize(10f);
        legend.setForm(Legend.LegendForm.CIRCLE);
        chart.setExtraOffsets(8f, 4f, 8f, 8f);

        if (progress.history.size() < 2) {
            chart.clear();
            return chart;
        }

        List<Entry> maxWeightEntries = new ArrayList<>();
        List<Entry> estimated1RMEntries = new ArrayList<>();
        for (int i = 0; i < progress.history.size(); i++) {
            AnalyticsData.ProgressPoint point = progress.history.get(i);
            maxWeightEntries.add(new Entry(i, (float) UnitConverter.fromStorageKg(
                    point.maxWeightKg, currentUnit)));
            estimated1RMEntries.add(new Entry(i, (float) UnitConverter.fromStorageKg(
                    point.estimated1RMKg, currentUnit)));
        }

        LineDataSet maxWeightDataSet = new LineDataSet(maxWeightEntries,
                getString(R.string.analytics_legend_max_weight));
        styleProgressLine(maxWeightDataSet, ContextCompat.getColor(context, R.color.accent_analytics));
        LineDataSet estimated1RMDataSet = new LineDataSet(estimated1RMEntries,
                getString(R.string.analytics_legend_est_1rm));
        styleProgressLine(estimated1RMDataSet, ContextCompat.getColor(context, R.color.positive_gain));
        chart.setData(new LineData(maxWeightDataSet, estimated1RMDataSet));
        chart.animateX(650, Easing.EaseInOutCubic);
        return chart;
    }

    private void styleProgressLine(LineDataSet dataSet, int color) {
        dataSet.setColor(color);
        dataSet.setLineWidth(2.2f);
        dataSet.setMode(LineDataSet.Mode.CUBIC_BEZIER);
        dataSet.setCubicIntensity(0.2f);
        dataSet.setDrawCircles(true);
        dataSet.setCircleRadius(3.5f);
        dataSet.setCircleColor(color);
        dataSet.setDrawCircleHole(false);
        dataSet.setDrawValues(false);
        dataSet.setHighlightEnabled(false);
    }

    private void showEditOrDeleteSetDialog(final SetLog setLog, String exerciseName, int setNumber) {
        Context context = requireContext();
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(getString(R.string.analytics_edit_set_title, exerciseName, setNumber));

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(6));

        double currentDisplayW = UnitConverter.fromStorageKg(setLog.weightKg, currentUnit);

        final EditText etWeight = new EditText(context);
        etWeight.setText(String.format(Locale.US, "%.1f", currentDisplayW));
        etWeight.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etWeight.setHint(getString(R.string.hint_weight_unit, currentUnit));
        etWeight.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etWeight.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etWeight.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etWeight.setPadding(dp(12), dp(10), dp(12), dp(10));

        final EditText etReps = new EditText(context);
        etReps.setText(String.valueOf(setLog.reps));
        etReps.setInputType(InputType.TYPE_CLASS_NUMBER);
        etReps.setHint(R.string.hint_reps);
        etReps.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etReps.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etReps.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etReps.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams repsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        repsParams.setMargins(0, dp(10), 0, 0);
        etReps.setLayoutParams(repsParams);

        box.addView(etWeight);
        box.addView(etReps);
        builder.setView(box);

        builder.setPositiveButton(R.string.common_save, (d, w) -> {
            try {
                double newW = Double.parseDouble(etWeight.getText().toString().trim());
                int newR = Integer.parseInt(etReps.getText().toString().trim());
                if (newW > 0 && newR > 0) {
                    UiHelper.vibrateSuccess(context);
                    double kg = UnitConverter.toStorageKg(newW, currentUnit);
                    viewModel.updateSet(setLog.id, kg, newR, setLog.setNumber);
                    UiHelper.showToast(context, getString(R.string.toast_set_updated));
                }
            } catch (NumberFormatException ignored) {
            }
        });

        builder.setNeutralButton(R.string.btn_delete_set, (d, w) -> {
            UiHelper.vibrateSuccess(context);
            viewModel.deleteSet(setLog.id);
            UiHelper.showToast(context, getString(R.string.toast_set_deleted));
        });

        builder.setNegativeButton(R.string.common_close, (d, w) -> UiHelper.vibrateClick(context));
        builder.show();
    }

    private TextView makeCell(String text, float weight, int colorRes, boolean bold) {
        Context context = requireContext();
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(ContextCompat.getColor(context, colorRes));
        tv.setTextSize(12f);
        if (bold) {
            tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        }
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private void openShareAnalyticsSheet() {
        String periodLabel = getString(periodLabelRes[currentPeriodIndex]);
        int sessionsCount = 0;
        double totalVolumeKg = 0.0;
        List<ShareLinkCodec.SharedExerciseSummary> summaries = new ArrayList<>();
        List<AnalyticsData.SessionVolume> volumes = new ArrayList<>();

        if (latestAnalyticsData != null) {
            volumes.addAll(latestAnalyticsData.sessionVolumes);
            sessionsCount = latestAnalyticsData.sessionVolumes.size();
            for (AnalyticsData.SessionVolume sv : latestAnalyticsData.sessionVolumes) {
                totalVolumeKg += sv.volumeKg;
            }
            for (ExerciseProgress ep : latestAnalyticsData.exerciseProgress) {
                double best1RM = 0.0;
                double bestMax = ep.latestMaxWeightKg;
                for (AnalyticsData.ProgressPoint pt : ep.history) {
                    bestMax = Math.max(bestMax, pt.maxWeightKg);
                    best1RM = Math.max(best1RM, pt.estimated1RMKg);
                }
                if (best1RM <= 0.0) {
                    for (SetLog s : ep.latestSets) {
                        best1RM = Math.max(best1RM,
                                UnitConverter.calculateEpley1RMKg(s.weightKg, s.reps));
                    }
                }
                summaries.add(new ShareLinkCodec.SharedExerciseSummary(
                        ep.exerciseName, bestMax, best1RM, ep.latestSetCount,
                        ep.latestDate == null ? "" : ep.latestDate));
            }
        }

        ShareLinkCodec.SharePayload payload = ShareLinkCodec.SharePayload.forAnalytics(
                periodLabel, sessionsCount, totalVolumeKg, currentUnit, summaries);
        String subtitle = getString(R.string.share_subtitle_analytics,
                periodLabel, sessionsCount, summaries.size());
        ShareActionBottomSheet.newInstance(payload, subtitle, null, volumes)
                .show(getChildFragmentManager(), "share_analytics_sheet");
    }

    private void openShareExercisePrSheet(ExerciseProgress item) {
        double bestWeightKg = item.latestMaxWeightKg;
        int bestReps = 1;
        double best1RMKg = 0.0;
        for (SetLog set : item.latestSets) {
            double est = UnitConverter.calculateEpley1RMKg(set.weightKg, set.reps);
            if (est > best1RMKg) {
                best1RMKg = est;
                bestWeightKg = set.weightKg;
                bestReps = set.reps;
            }
        }
        if (best1RMKg <= 0.0) {
            best1RMKg = bestWeightKg;
        }
        ShareLinkCodec.SharePayload payload = ShareLinkCodec.SharePayload.forPr(
                item.exerciseName, bestWeightKg, bestReps, best1RMKg, currentUnit,
                item.latestDate == null ? "" : item.latestDate);
        String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";
        String subtitle = String.format(Locale.US, "🏆 %s · %.1f %s × %d",
                item.exerciseName, UnitConverter.fromStorageKg(bestWeightKg, currentUnit),
                unitSuffix, bestReps);
        ShareActionBottomSheet.newInstance(payload, subtitle, null, null)
                .show(getChildFragmentManager(), "share_pr_sheet");
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
