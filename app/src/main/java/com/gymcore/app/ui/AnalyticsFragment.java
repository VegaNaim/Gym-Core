package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;

import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.charts.RadarChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.data.RadarData;
import com.github.mikephil.charting.data.RadarDataSet;
import com.github.mikephil.charting.data.RadarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet;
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
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.ExerciseProgress;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.analytics.AnalyticsActions;
import com.gymcore.app.ui.analytics.AnalyticsChipUi;
import com.gymcore.app.ui.analytics.AnalyticsComposeHost;
import com.gymcore.app.ui.analytics.AnalyticsSessionRowUi;
import com.gymcore.app.ui.analytics.AnalyticsUiState;
import com.gymcore.app.ui.analytics.BodyHistoryRowUi;
import com.gymcore.app.ui.analytics.BodyKpiUi;
import com.gymcore.app.ui.analytics.BodyMeasurementDetailActivity;
import com.gymcore.app.ui.analytics.BodyMeasurementEditorActivity;
import com.gymcore.app.ui.analytics.ExerciseProgressCardUi;
import com.gymcore.app.ui.analytics.ExerciseSetRowUi;
import com.gymcore.app.ui.analytics.MuscleDetailBottomSheet;
import com.gymcore.app.ui.analytics.MuscleRowUi;
import com.gymcore.app.ui.analytics.WeeklyMetricUi;
import com.gymcore.app.ui.analytics.WeeklySummaryDetailBottomSheet;
import com.gymcore.app.ui.view.BodyMuscleMapView;
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog;
import com.gymcore.app.ui.workout.EditPastSessionBottomSheet;
import com.gymcore.app.util.AnalyticsPeriodRange;
import com.gymcore.app.util.BodyMapSilhouetteStore;
import com.gymcore.app.util.BodyMeasurementAnalytics;
import com.gymcore.app.util.CustomExerciseMuscleStore;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.MuscleVolumeCalculator;
import com.gymcore.app.util.WeeklyCrossSummaryEngine;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AnalyticsFragment extends Fragment {

    private static final String EXERCISE_FILTER_ALL = "__ALL__";
    private static final int COLLAPSED_HISTORY_LIMIT = 5;

    private AnalyticsViewModel viewModel;
    private final MutableLiveData<AnalyticsUiState> uiStateLiveData =
            new MutableLiveData<>(new AnalyticsUiState());

    private List<BodyMeasurementEntity> latestBodyMeasurements = new ArrayList<>();
    private List<WorkoutSessionEntity> latestFinishedSessions = new ArrayList<>();
    private List<SetLogEntity> latestAllSetLogs = new ArrayList<>();
    private List<MealLogEntity> latestRecentMeals = new ArrayList<>();
    @Nullable
    private AnalyticsData latestAnalyticsData;
    private final Map<String, ExerciseProgress> exerciseProgressByName = new HashMap<>();
    private final Map<Long, SetLog> setLogsById = new HashMap<>();

    // Weekly detail snapshot (synced with selected period)
    private String lastWeeklyTitleText = "";
    private String lastWeeklySubtitleText = "";
    private String lastWeeklyEmptyInsightsText = "";
    private String lastWeeklySessionsText = "";
    private String lastWeeklyWeightText = "";
    private final ArrayList<String> lastWeeklyInsightTexts = new ArrayList<>();
    private int[] lastWeeklyInsightColors = new int[0];
    private final ArrayList<String> lastWeeklyMissingItems = new ArrayList<>();

    // Unified accumulated period state (syncs training, muscles & body measurements)
    private AnalyticsPeriodRange selectedPeriodRange = AnalyticsPeriodRange.DAYS_7;

    // Muscle analysis state
    private BodyMapSilhouetteStore.BodySilhouette selectedSilhouette =
            BodyMapSilhouetteStore.BodySilhouette.MALE;
    private boolean showRadarMode = false;
    @Nullable
    private MuscleVolumeCalculator.MuscleVolumeReport currentMuscleReport;
    @Nullable
    private MuscleVolumeCalculator.RadarComparison currentRadarComparison;
    private int muscleRevision = 0;

    // Training filters
    private String selectedExerciseFilter = EXERCISE_FILTER_ALL;
    private boolean showAllAnalyticsSessions = false;
    private int sessionVolumeRevision = 0;
    private int exerciseChartRevision = 0;

    // Body measurements state
    private BodyMeasurementAnalytics.Metric selectedBodyMetric = BodyMeasurementAnalytics.Metric.WEIGHT;
    private boolean showFullBodyHistory = false;
    private int bodyChartRevision = 0;

    private String currentUnit = UnitConverter.UNIT_KG;
    private String currentLengthUnit = UnitConverter.UNIT_CM;
    private boolean isProUser = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return AnalyticsComposeHost.createComposeView(
                requireContext(),
                uiStateLiveData,
                buildActions());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(this).get(AnalyticsViewModel.class);
        currentUnit = UnitConverter.getPreferredUnit(requireContext());
        currentLengthUnit = UnitConverter.getPreferredLengthUnit(requireContext());
        selectedSilhouette = BodyMapSilhouetteStore.load(requireContext());

        viewModel.getAnalyticsData().observe(getViewLifecycleOwner(), data -> {
            latestAnalyticsData = data;
            sessionVolumeRevision++;
            exerciseChartRevision++;
            publishUiState();
        });
        viewModel.getBodyMeasurements().observe(getViewLifecycleOwner(), measurements -> {
            latestBodyMeasurements = measurements == null ? new ArrayList<>() : measurements;
            bodyChartRevision++;
            publishUiState();
        });
        viewModel.getFinishedSessions().observe(getViewLifecycleOwner(), sessions -> {
            latestFinishedSessions = sessions == null ? new ArrayList<>() : sessions;
            muscleRevision++;
            publishUiState();
        });
        viewModel.getAllSetLogs().observe(getViewLifecycleOwner(), sets -> {
            latestAllSetLogs = sets == null ? new ArrayList<>() : sets;
            muscleRevision++;
            publishUiState();
        });
        viewModel.getRecentMeals().observe(getViewLifecycleOwner(), meals -> {
            latestRecentMeals = meals == null ? new ArrayList<>() : meals;
            publishUiState();
        });

        BillingManager billingManager = BillingManager.getInstance(requireContext().getApplicationContext());
        billingManager.getIsProUser().observe(getViewLifecycleOwner(), isPro -> {
            isProUser = Boolean.TRUE.equals(isPro);
            applyCurrentPeriod();
        });

        applyCurrentPeriod();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isAdded()) return;
        String preferred = UnitConverter.getPreferredUnit(requireContext());
        String preferredLen = UnitConverter.getPreferredLengthUnit(requireContext());
        BodyMapSilhouetteStore.BodySilhouette loadedSilhouette =
                BodyMapSilhouetteStore.load(requireContext());
        if (!preferred.equals(currentUnit) || !preferredLen.equals(currentLengthUnit)
                || loadedSilhouette != selectedSilhouette) {
            currentUnit = preferred;
            currentLengthUnit = preferredLen;
            selectedSilhouette = loadedSilhouette;
            sessionVolumeRevision++;
            exerciseChartRevision++;
            bodyChartRevision++;
        }
        muscleRevision++;
        publishUiState();
    }

    private AnalyticsActions buildActions() {
        return new AnalyticsActions() {
            @Override
            public void onOpenWeeklyDetail() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                WeeklySummaryDetailBottomSheet.newInstance(
                        lastWeeklyTitleText,
                        lastWeeklySubtitleText,
                        lastWeeklyEmptyInsightsText,
                        lastWeeklySessionsText,
                        lastWeeklyWeightText,
                        new ArrayList<>(lastWeeklyInsightTexts),
                        lastWeeklyInsightColors.clone(),
                        new ArrayList<>(lastWeeklyMissingItems)
                ).show(getChildFragmentManager(), "weekly_summary_detail");
            }

            @Override
            public void onSelectUnifiedPeriod(@NonNull String periodKey) {
                if (!isAdded()) return;
                AnalyticsPeriodRange next = AnalyticsPeriodRange.fromKey(periodKey);
                if (next == selectedPeriodRange) return;
                selectedPeriodRange = next;
                muscleRevision++;
                bodyChartRevision++;
                applyCurrentPeriod();
            }

            @Override
            public void onSelectSilhouette(@NonNull String silhouetteKey) {
                if (!isAdded()) return;
                BodyMapSilhouetteStore.BodySilhouette next =
                        BodyMapSilhouetteStore.BodySilhouette.fromKey(silhouetteKey);
                if (next == selectedSilhouette) return;
                selectedSilhouette = next;
                BodyMapSilhouetteStore.save(requireContext(), next);
                muscleRevision++;
                publishUiState();
            }

            @Override
            public void onSelectMuscleMode(boolean showRadar) {
                if (!isAdded()) return;
                showRadarMode = showRadar;
                muscleRevision++;
                publishUiState();
            }

            @Override
            public void onExpandMuscleMap() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                showExpandedMuscleMapDialog();
            }

            @Override
            public void onSelectMuscleGroup(@NonNull String groupKey) {
                if (!isAdded()) return;
                try {
                    MuscleGroup group = MuscleGroup.valueOf(groupKey);
                    UiHelper.vibrateClick(requireContext());
                    openMuscleDetail(group);
                } catch (IllegalArgumentException ignored) {
                }
            }

            @Override
            public void onMuscleEmptyGoWorkout() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(0);
                }
            }

            @Override
            public void onMuscleEmptyShowAll() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                selectedPeriodRange = AnalyticsPeriodRange.ALL;
                muscleRevision++;
                bodyChartRevision++;
                applyCurrentPeriod();
            }

            @Override
            public void onAssignUnmappedExercise(@NonNull String exerciseName) {
                if (!isAdded()) return;
                Context context = requireContext();
                UiHelper.vibrateClick(context);
                CustomExerciseMusclePickerDialog.show(context, exerciseName, (primary, sec) -> {
                    UiHelper.showToast(context, getString(
                            R.string.custom_muscle_picker_saved_toast,
                            exerciseName, getString(primary.labelRes)));
                    muscleRevision++;
                    publishUiState();
                });
            }

            @Override
            public void onExportReport() {
                if (!isAdded()) return;
                openShareAnalyticsSheet();
            }

            @Override
            public void onShareStoryCard() {
                if (!isAdded()) return;
                HapticFeedbackHelper.primaryAction(requireContext());
                shareVerticalStoryCard();
            }

            @Override
            public void onUnlockPro() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                openProUpgrade();
            }

            @Override
            public void onSelectExerciseFilter(@NonNull String exerciseKey) {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                selectedExerciseFilter = exerciseKey;
                exerciseChartRevision++;
                publishUiState();
            }

            @Override
            public void onShareExercisePr(@NonNull String exerciseName) {
                if (!isAdded()) return;
                ExerciseProgress item = exerciseProgressByName.get(exerciseName);
                if (item != null) {
                    openShareExercisePrSheet(item);
                }
            }

            @Override
            public void onDeleteExerciseLogs(@NonNull String exerciseName) {
                if (!isAdded()) return;
                Context context = requireContext();
                UiHelper.vibrateClick(context);
                new AlertDialog.Builder(context)
                        .setTitle(R.string.analytics_delete_logs_title)
                        .setMessage(getString(R.string.analytics_delete_logs_message, exerciseName))
                        .setPositiveButton(R.string.analytics_delete_logs_confirm, (d, w) -> {
                            UiHelper.vibrateSuccess(context);
                            viewModel.deleteExerciseRecords(exerciseName);
                            UiHelper.showToast(context, getString(R.string.analytics_logs_deleted_toast));
                        })
                        .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                        .show();
            }

            @Override
            public void onEditSet(@NonNull String exerciseName, long setLogId, int setNumber) {
                if (!isAdded()) return;
                SetLog setLog = setLogsById.get(setLogId);
                if (setLog != null) {
                    UiHelper.vibrateClick(requireContext());
                    showEditOrDeleteSetDialog(setLog, exerciseName, setNumber);
                }
            }

            @Override
            public void onEditPastSession(long sessionId) {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                EditPastSessionBottomSheet.newInstance(sessionId)
                        .show(getChildFragmentManager(), "edit_past_session");
            }

            @Override
            public void onToggleAllSessions() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                showAllAnalyticsSessions = !showAllAnalyticsSessions;
                publishUiState();
            }

            @Override
            public void onToggleLengthUnit() {
                if (!isAdded()) return;
                Context context = requireContext();
                UiHelper.vibrateClick(context);
                currentLengthUnit = UnitConverter.UNIT_CM.equals(currentLengthUnit)
                        ? UnitConverter.UNIT_IN : UnitConverter.UNIT_CM;
                UnitConverter.setPreferredLengthUnit(context, currentLengthUnit);
                bodyChartRevision++;
                publishUiState();
                UiHelper.showToast(context, getString(
                        R.string.body_measurements_length_unit_toast,
                        currentLengthUnit.toLowerCase(Locale.US)));
            }

            @Override
            public void onAddBodyMeasurement() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                Intent intent = new Intent(requireContext(), BodyMeasurementEditorActivity.class);
                startActivity(intent);
            }

            @Override
            public void onSelectBodyMetric(@NonNull String metricName) {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                try {
                    selectedBodyMetric = BodyMeasurementAnalytics.Metric.valueOf(metricName);
                } catch (IllegalArgumentException ignored) {
                    selectedBodyMetric = BodyMeasurementAnalytics.Metric.WEIGHT;
                }
                bodyChartRevision++;
                publishUiState();
            }

            @Override
            public void onOpenBodyMeasurementDetail(long recordId) {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                Intent intent = new Intent(requireContext(), BodyMeasurementDetailActivity.class);
                intent.putExtra(BodyMeasurementDetailActivity.EXTRA_MEASUREMENT_ID, recordId);
                startActivity(intent);
            }

            @Override
            public void onToggleAllBodyHistory() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                showFullBodyHistory = !showFullBodyHistory;
                publishUiState();
            }

            @Override
            public void bindMuscleMap(@NonNull BodyMuscleMapView view) {
                view.setSilhouette(selectedSilhouette);
                if (currentMuscleReport != null) {
                    view.setMuscleVolumes(
                            currentMuscleReport.effectiveSetsByMuscle,
                            currentMuscleReport.maxEffectiveSets);
                }
            }

            @Override
            public void bindMuscleRadar(@NonNull RadarChart chart) {
                if (!isAdded()) return;
                renderRadarChart(chart);
            }

            @Override
            public void bindSessionVolumeChart(@NonNull BarChart chart) {
                if (!isAdded() || latestAnalyticsData == null) return;
                String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";
                renderSessionVolumeChart(chart, latestAnalyticsData.sessionVolumes, unitSuffix);
            }

            @Override
            public void bindExerciseChart(@NonNull String exerciseName, @NonNull LineChart chart) {
                if (!isAdded()) return;
                ExerciseProgress progress = exerciseProgressByName.get(exerciseName);
                if (progress != null) {
                    bindExerciseProgressChart(chart, progress);
                }
            }

            @Override
            public void bindBodyMeasurementChart(@NonNull LineChart chart) {
                if (!isAdded()) return;
                renderBodyMeasurementChart(chart);
            }
        };
    }

    private void applyCurrentPeriod() {
        boolean periodAvailable = selectedPeriodRange.isTrainingUnlocked(isProUser);
        if (periodAvailable && viewModel != null) {
            viewModel.setPeriod(selectedPeriodRange.trainingPeriodKey);
        }
        publishUiState();
    }

    private void publishUiState() {
        if (!isAdded()) return;
        Context context = requireContext();
        long now = System.currentTimeMillis();

        // 1. Cross-domain summary (synced dynamically with selectedPeriodRange)
        WeeklyCrossSummaryEngine.WeeklyCrossReport weeklyReport =
                WeeklyCrossSummaryEngine.evaluateForWindow(
                        latestFinishedSessions, latestAllSetLogs, latestBodyMeasurements,
                        latestRecentMeals, now, selectedPeriodRange.muscleRange.days);
        lastWeeklyTitleText = getString(summaryTitleRes(selectedPeriodRange));
        lastWeeklySubtitleText = getString(summaryDetailSubtitleRes(selectedPeriodRange));
        lastWeeklyEmptyInsightsText = selectedPeriodRange == AnalyticsPeriodRange.ALL
                ? getString(R.string.summary_no_comparisons_all)
                : getString(R.string.weekly_summary_detail_no_comparisons);
        lastWeeklySessionsText = weeklyReport.currentSessionsCount > 0
                ? getString(R.string.weekly_summary_sessions, weeklyReport.currentSessionsCount)
                : getString(summaryNoSessionsRes(selectedPeriodRange));

        BodyMeasurementAnalytics.Summary bmSummary =
                BodyMeasurementAnalytics.computeSummary(latestBodyMeasurements, now);
        List<WeeklyMetricUi> weeklyMetrics = new ArrayList<>();
        String wSuffix = UnitConverter.UNIT_LB.equals(currentUnit) ? "lb" : "kg";
        if (bmSummary.latestWeightKg != null) {
            weeklyMetrics.add(new WeeklyMetricUi(
                    getString(R.string.weekly_metric_current_weight),
                    UnitConverter.formatWeight(bmSummary.latestWeightKg, currentUnit)));
        }
        if (bmSummary.movingAvg7dKg != null) {
            weeklyMetrics.add(new WeeklyMetricUi(
                    getString(R.string.weekly_metric_avg_7d),
                    UnitConverter.formatWeight(bmSummary.movingAvg7dKg, currentUnit)));
        }
        if (weeklyReport.currentWaistCm != null) {
            weeklyMetrics.add(new WeeklyMetricUi(
                    getString(R.string.weekly_metric_waist),
                    UnitConverter.formatLength(weeklyReport.currentWaistCm, currentLengthUnit)));
        }
        if (weeklyReport.currentVolumeKg > 0.0) {
            weeklyMetrics.add(new WeeklyMetricUi(
                    getString(summaryVolumeLabelRes(selectedPeriodRange)),
                    String.format(Locale.US, "%.0f %s",
                            UnitConverter.fromStorageKg(weeklyReport.currentVolumeKg, currentUnit), wSuffix)));
        }
        if (weeklyReport.currentAvgDailyCalories != null) {
            weeklyMetrics.add(new WeeklyMetricUi(
                    getString(R.string.weekly_metric_calories_day),
                    Math.round(weeklyReport.currentAvgDailyCalories) + " kcal"));
        }
        if (weeklyReport.currentAvgDailyProteinG != null) {
            weeklyMetrics.add(new WeeklyMetricUi(
                    getString(R.string.weekly_metric_protein_day),
                    Math.round(weeklyReport.currentAvgDailyProteinG) + " g"));
        }

        String weeklyNoWeightText = "";
        if (weeklyMetrics.isEmpty()) {
            weeklyNoWeightText = getString(R.string.weekly_summary_no_weight);
            lastWeeklyWeightText = weeklyNoWeightText;
        } else {
            StringBuilder detailSb = new StringBuilder();
            for (int i = 0; i < weeklyMetrics.size(); i++) {
                if (i > 0) detailSb.append("\n");
                detailSb.append(weeklyMetrics.get(i).getLabel()).append(": ")
                        .append(weeklyMetrics.get(i).getValue());
            }
            lastWeeklyWeightText = detailSb.toString();
        }

        lastWeeklyInsightTexts.clear();
        List<Integer> colorList = new ArrayList<>();
        int firstTone = 0;
        for (WeeklyCrossSummaryEngine.CrossInsight insight : weeklyReport.insights) {
            String line = formatWeeklyInsight(insight);
            if (line == null || line.isEmpty()) continue;
            if (lastWeeklyInsightTexts.isEmpty()) {
                firstTone = toneForInsight(insight.kind);
            }
            lastWeeklyInsightTexts.add(line);
            colorList.add(colorForInsight(insight.kind));
        }
        lastWeeklyInsightColors = new int[colorList.size()];
        for (int i = 0; i < colorList.size(); i++) {
            lastWeeklyInsightColors[i] = colorList.get(i);
        }

        lastWeeklyMissingItems.clear();
        for (WeeklyCrossSummaryEngine.MissingDomain domain : weeklyReport.missingDomains) {
            lastWeeklyMissingItems.add(getString(missingDomainLabelRes(domain)));
        }

        String weeklyHighlightText = "";
        int weeklyHighlightTone = 0;
        if (!lastWeeklyInsightTexts.isEmpty()) {
            weeklyHighlightText = lastWeeklyInsightTexts.get(0);
            weeklyHighlightTone = firstTone;
        } else if (selectedPeriodRange != AnalyticsPeriodRange.ALL && !lastWeeklyMissingItems.isEmpty()) {
            int missingCount = lastWeeklyMissingItems.size();
            weeklyHighlightText = missingCount == 1
                    ? getString(summaryMissingOneRes(selectedPeriodRange))
                    : getString(summaryMissingRes(selectedPeriodRange), missingCount);
            weeklyHighlightTone = 3;
        }

        // 2. Muscle analysis (synced with unified accumulated period bar)
        List<ExerciseGuide> catalog = ExerciseCatalogMatcher.getCatalog(context);
        Map<String, CustomExerciseMuscleStore.MuscleAssignment> customMap =
                CustomExerciseMuscleStore.loadAll(context);
        currentMuscleReport = MuscleVolumeCalculator.compute(
                latestFinishedSessions, latestAllSetLogs, catalog, customMap,
                selectedPeriodRange.muscleRange, now);
        currentRadarComparison = MuscleVolumeCalculator.computeRadarComparison(
                latestFinishedSessions, latestAllSetLogs, catalog, customMap,
                selectedPeriodRange.muscleRange, now);

        List<AnalyticsChipUi> unifiedPeriodChips = new ArrayList<>();
        for (AnalyticsPeriodRange range : AnalyticsPeriodRange.values()) {
            unifiedPeriodChips.add(new AnalyticsChipUi(
                    range.key,
                    getString(range.labelRes),
                    range == selectedPeriodRange));
        }

        List<MuscleVolumeCalculator.MuscleBreakdown> sortedMuscles =
                currentMuscleReport.getSortedNonZeroBreakdowns();
        double totalAllMuscles = 0.0;
        for (MuscleVolumeCalculator.MuscleBreakdown b : sortedMuscles) {
            totalAllMuscles += Math.max(0.0, b.totalEffectiveSets);
        }
        double safeMax = Math.max(0.5, currentMuscleReport.maxEffectiveSets);
        List<MuscleRowUi> muscleRows = new ArrayList<>(sortedMuscles.size());
        for (MuscleVolumeCalculator.MuscleBreakdown b : sortedMuscles) {
            double sets = Math.max(0.0, b.totalEffectiveSets);
            float ratio = (float) Math.min(1.0, sets / safeMax);
            int pct = totalAllMuscles > 0.0
                    ? Math.max(1, (int) Math.round((sets / totalAllMuscles) * 100.0))
                    : 0;
            String muscleName = getString(b.muscleGroup.labelRes);
            String initial = muscleName.isEmpty() ? "•"
                    : muscleName.substring(0, 1).toUpperCase(Locale.getDefault());
            int tierType = ratio >= 0.65f ? 0 : (ratio >= 0.30f ? 1 : 2);
            int tierLabelRes = tierType == 0
                    ? R.string.muscle_tier_primary
                    : (tierType == 1 ? R.string.muscle_tier_secondary : R.string.muscle_tier_low);
            muscleRows.add(new MuscleRowUi(
                    b.muscleGroup.name(),
                    initial,
                    muscleName,
                    getString(R.string.muscle_row_sets_percent,
                            MuscleDetailBottomSheet.formatEffectiveSets(sets), pct),
                    getString(tierLabelRes),
                    tierType,
                    Math.max(0.06f, ratio)));
        }

        // 3. Training period, volume & exercise progress (synced with unified period bar)
        boolean periodAvailable = selectedPeriodRange.isTrainingUnlocked(isProUser);

        String unitSuffix = UnitConverter.UNIT_KG.equals(currentUnit) ? "kg" : "lb";
        String sessionVolumeTitle = getString(R.string.analytics_session_volume_title, unitSuffix);
        boolean hasSessionVolumeData = latestAnalyticsData != null
                && latestAnalyticsData.sessionVolumes.size() >= 2;

        exerciseProgressByName.clear();
        setLogsById.clear();
        List<AnalyticsChipUi> exerciseFilterChips = new ArrayList<>();
        List<ExerciseProgressCardUi> exerciseCards = new ArrayList<>();

        if (latestAnalyticsData != null && !latestAnalyticsData.exerciseProgress.isEmpty()) {
            boolean filterStillExists = EXERCISE_FILTER_ALL.equals(selectedExerciseFilter);
            for (ExerciseProgress ep : latestAnalyticsData.exerciseProgress) {
                exerciseProgressByName.put(ep.exerciseName, ep);
                if (ep.exerciseName.equals(selectedExerciseFilter)) {
                    filterStillExists = true;
                }
            }
            if (!filterStillExists) {
                selectedExerciseFilter = EXERCISE_FILTER_ALL;
            }

            exerciseFilterChips.add(new AnalyticsChipUi(
                    EXERCISE_FILTER_ALL,
                    getString(R.string.explore_category_all),
                    EXERCISE_FILTER_ALL.equals(selectedExerciseFilter)));
            for (ExerciseProgress ep : latestAnalyticsData.exerciseProgress) {
                exerciseFilterChips.add(new AnalyticsChipUi(
                        ep.exerciseName,
                        ep.exerciseName,
                        ep.exerciseName.equals(selectedExerciseFilter)));
            }

            for (ExerciseProgress item : latestAnalyticsData.exerciseProgress) {
                if (!EXERCISE_FILTER_ALL.equals(selectedExerciseFilter)
                        && !item.exerciseName.equals(selectedExerciseFilter)) {
                    continue;
                }
                String dateRange = item.hasPreviousSession()
                        ? item.previousDate + "  →  " + item.latestDate
                        : getString(R.string.analytics_first_session, item.latestDate);

                List<String> badges = new ArrayList<>();
                if (item.beatWeight()) badges.add(getString(R.string.analytics_badge_weight));
                if (item.beatReps()) badges.add(getString(R.string.analytics_badge_reps));
                if (item.beatSets()) badges.add(getString(R.string.analytics_badge_sets));
                if (item.beatVolume()) badges.add(getString(R.string.analytics_badge_volume));

                int maxRows = Math.max(item.latestSets.size(), item.previousSets.size());
                List<ExerciseSetRowUi> setRows = new ArrayList<>(maxRows);
                for (int i = 0; i < maxRows; i++) {
                    SetLog prevSet = i < item.previousSets.size() ? item.previousSets.get(i) : null;
                    SetLog currSet = i < item.latestSets.size() ? item.latestSets.get(i) : null;
                    if (currSet != null) {
                        setLogsById.put(currSet.id, currSet);
                    }
                    String prevText = prevSet != null
                            ? String.format(Locale.US, "%.1f %s × %d",
                            UnitConverter.fromStorageKg(prevSet.weightKg, currentUnit), unitSuffix, prevSet.reps)
                            : "-";
                    String currText = "-";
                    boolean improved = false;
                    if (currSet != null) {
                        double currW = UnitConverter.fromStorageKg(currSet.weightKg, currentUnit);
                        currText = String.format(Locale.US, "%.1f %s × %d", currW, unitSuffix, currSet.reps);
                        if (prevSet != null) {
                            double prevVol = prevSet.weightKg * prevSet.reps;
                            double currVol = currSet.weightKg * currSet.reps;
                            if (currSet.weightKg > prevSet.weightKg
                                    || currSet.reps > prevSet.reps
                                    || currVol > prevVol) {
                                improved = true;
                                currText += " ★";
                            }
                        } else if (item.hasPreviousSession()) {
                            improved = true;
                            currText += " ★";
                        }
                    }
                    setRows.add(new ExerciseSetRowUi(
                            i + 1,
                            currSet != null ? currSet.id : null,
                            prevText,
                            currText,
                            improved));
                }

                exerciseCards.add(new ExerciseProgressCardUi(
                        item.exerciseName,
                        dateRange,
                        String.join("   ", badges),
                        getString(R.string.analytics_chart_max_1rm_title, unitSuffix),
                        item.history.size() >= 2,
                        setRows));
            }
        }

        // 4. Session history
        List<AnalyticsSessionRowUi> sessionRows = new ArrayList<>();
        int sessionLimit = showAllAnalyticsSessions
                ? Math.min(latestFinishedSessions.size(), 30)
                : Math.min(latestFinishedSessions.size(), 5);
        for (int i = 0; i < sessionLimit; i++) {
            WorkoutSessionEntity s = latestFinishedSessions.get(i);
            String name = s.sessionName != null && !s.sessionName.trim().isEmpty()
                    ? s.sessionName : getString(R.string.workout_default_session);
            long ts = s.startTimestamp != null && s.startTimestamp > 0L ? s.startTimestamp : s.updatedAt;
            String dur = UnitConverter.formatDuration(Math.max(0L, s.durationSeconds));
            sessionRows.add(new AnalyticsSessionRowUi(
                    s.id,
                    name,
                    DateTimeFormatHelper.formatDateTime(ts) + " · " + dur));
        }
        boolean showToggleSessions = latestFinishedSessions.size() > 5;
        String toggleSessionsLabel = showAllAnalyticsSessions
                ? getString(R.string.body_measurements_show_less)
                : getString(R.string.body_measurements_show_all, latestFinishedSessions.size());

        // 5. Body measurements
        boolean hasBodyMeasurements = !latestBodyMeasurements.isEmpty();
        List<BodyKpiUi> bodyKpis = new ArrayList<>();
        if (hasBodyMeasurements) {
            bodyKpis.add(new BodyKpiUi(
                    getString(R.string.body_measurements_kpi_weight),
                    bmSummary.latestWeightKg != null
                            ? UnitConverter.formatWeight(bmSummary.latestWeightKg, currentUnit) : "—",
                    0));
            bodyKpis.add(new BodyKpiUi(
                    getString(R.string.body_measurements_kpi_ma7),
                    bmSummary.movingAvg7dKg != null
                            ? UnitConverter.formatWeight(bmSummary.movingAvg7dKg, currentUnit) : "—",
                    1));
            bodyKpis.add(new BodyKpiUi(
                    getString(R.string.body_measurements_kpi_waist),
                    bmSummary.latestWaistCm != null
                            ? UnitConverter.formatLength(bmSummary.latestWaistCm, currentLengthUnit) : "—",
                    2));
            bodyKpis.add(new BodyKpiUi(
                    getString(R.string.body_measurements_kpi_body_fat),
                    bmSummary.latestBodyFatPercent != null
                            ? String.format(Locale.US, "%.1f %%", bmSummary.latestBodyFatPercent) : "—",
                    3));
        }

        List<AnalyticsChipUi> bodyMetricChips = new ArrayList<>();
        for (BodyMeasurementAnalytics.Metric m : BodyMeasurementAnalytics.Metric.values()) {
            bodyMetricChips.add(new AnalyticsChipUi(
                    m.name(), getString(bodyMetricLabelRes(m)), m == selectedBodyMetric));
        }

        String bodyMetaBanner = computeBodyChartMetaBanner(now);
        boolean hasBodyChartData = hasEnoughBodyChartData(now);

        List<BodyHistoryRowUi> bodyHistoryRows = new ArrayList<>();
        int bmLimit = showFullBodyHistory
                ? latestBodyMeasurements.size()
                : Math.min(latestBodyMeasurements.size(), COLLAPSED_HISTORY_LIMIT);
        for (int i = 0; i < bmLimit; i++) {
            BodyMeasurementEntity entry = latestBodyMeasurements.get(i);
            String wStr = entry.weightKg != null
                    ? UnitConverter.formatWeight(entry.weightKg, currentUnit) : "—";
            String waistStr = entry.waistCm != null
                    ? UnitConverter.formatLength(entry.waistCm, currentLengthUnit) : "—";
            Double bf = entry.effectiveBodyFatPercent();
            String bfStr = bf != null ? String.format(Locale.US, "%.1f %%", bf) : "—";
            bodyHistoryRows.add(new BodyHistoryRowUi(
                    entry.id,
                    DateTimeFormatHelper.formatDateTime(entry.dateEpochMillis),
                    wStr,
                    waistStr,
                    bfStr));
        }
        boolean showToggleBodyHistory = latestBodyMeasurements.size() > COLLAPSED_HISTORY_LIMIT;
        String toggleBodyHistoryLabel = showFullBodyHistory
                ? getString(R.string.body_measurements_show_less)
                : getString(R.string.body_measurements_show_all, latestBodyMeasurements.size());

        uiStateLiveData.setValue(new AnalyticsUiState(
                getString(R.string.analytics_unit_header, currentUnit),
                unifiedPeriodChips,
                lastWeeklyTitleText,
                lastWeeklySessionsText,
                weeklyMetrics,
                weeklyNoWeightText,
                weeklyHighlightText,
                weeklyHighlightTone,
                new ArrayList<>(lastWeeklyMissingItems),
                selectedSilhouette.key,
                showRadarMode,
                !muscleRows.isEmpty(),
                selectedPeriodRange != AnalyticsPeriodRange.ALL,
                muscleRows,
                new ArrayList<>(currentMuscleReport.unmappedExercises),
                muscleRevision,
                !periodAvailable,
                sessionVolumeTitle,
                hasSessionVolumeData,
                sessionVolumeRevision,
                exerciseFilterChips,
                exerciseCards,
                exerciseChartRevision,
                sessionRows,
                showToggleSessions,
                toggleSessionsLabel,
                currentLengthUnit.toLowerCase(Locale.US),
                hasBodyMeasurements,
                bodyKpis,
                bodyMetricChips,
                bodyMetaBanner,
                hasBodyChartData,
                bodyChartRevision,
                bodyHistoryRows,
                showToggleBodyHistory,
                toggleBodyHistoryLabel));
    }

    // ==================== MUSCLE CHARTS & MODALS ====================

    private void renderRadarChart(@NonNull RadarChart radarChart) {
        if (currentRadarComparison == null) return;
        Context context = requireContext();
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
                getString(R.string.muscle_radar_back),
                getString(R.string.muscle_radar_chest),
                getString(R.string.muscle_radar_core),
                getString(R.string.muscle_radar_shoulders),
                getString(R.string.muscle_radar_neck),
                getString(R.string.muscle_radar_arms),
                getString(R.string.muscle_radar_forearms),
                getString(R.string.muscle_radar_glutes),
                getString(R.string.muscle_radar_legs),
                getString(R.string.muscle_radar_calves)
        }));

        YAxis yAxis = radarChart.getYAxis();
        yAxis.setLabelCount(4, true);
        yAxis.setAxisMinimum(0f);
        yAxis.setDrawLabels(false);

        MuscleVolumeCalculator.RadarCategory[] cats = MuscleVolumeCalculator.RadarCategory.values();
        List<RadarEntry> prevEntries = new ArrayList<>(cats.length);
        List<RadarEntry> curEntries = new ArrayList<>(cats.length);
        for (MuscleVolumeCalculator.RadarCategory cat : cats) {
            Double pv = currentRadarComparison.previousValues.get(cat);
            Double cv = currentRadarComparison.currentValues.get(cat);
            prevEntries.add(new RadarEntry(pv == null ? 0f : pv.floatValue()));
            curEntries.add(new RadarEntry(cv == null ? 0f : cv.floatValue()));
        }

        int accentColor = ContextCompat.getColor(context, R.color.accent_analytics);
        int mutedColor = ContextCompat.getColor(context, R.color.text_muted);

        RadarDataSet prevSet = new RadarDataSet(prevEntries, getString(R.string.muscle_radar_prev_period));
        prevSet.setColor(ColorUtils.setAlphaComponent(mutedColor, 180));
        prevSet.setFillColor(mutedColor);
        prevSet.setDrawFilled(true);
        prevSet.setFillAlpha(55);
        prevSet.setLineWidth(1.6f);
        prevSet.setDrawValues(false);

        RadarDataSet curSet = new RadarDataSet(curEntries, getString(R.string.muscle_radar_curr_period));
        curSet.setColor(accentColor);
        curSet.setFillColor(accentColor);
        curSet.setDrawFilled(true);
        curSet.setFillAlpha(95);
        curSet.setLineWidth(2.4f);
        curSet.setDrawValues(false);

        float axisMax = (float) Math.max(4.0, Math.ceil(currentRadarComparison.maxValue * 1.15));
        yAxis.setAxisMaximum(axisMax);
        RadarData data = new RadarData(prevSet, curSet);
        data.setDrawValues(false);
        radarChart.setData(data);
        radarChart.invalidate();
    }

    private void showExpandedMuscleMapDialog() {
        Context context = requireContext();
        BodyMuscleMapView largeMap = new BodyMuscleMapView(context);
        largeMap.setSilhouette(selectedSilhouette);
        if (currentMuscleReport != null) {
            largeMap.setMuscleVolumes(
                    currentMuscleReport.effectiveSetsByMuscle, currentMuscleReport.maxEffectiveSets);
        }
        largeMap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(450)));

        // Minimalist Hombre | Mujer segmented pill synced with main card
        LinearLayout pillContainer = new LinearLayout(context);
        pillContainer.setOrientation(LinearLayout.HORIZONTAL);
        pillContainer.setPadding(dp(3), dp(3), dp(3), dp(3));
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(
                dp(196), dp(36));
        pillParams.gravity = Gravity.CENTER_HORIZONTAL;
        pillParams.bottomMargin = dp(8);
        pillContainer.setLayoutParams(pillParams);

        int bgCard = ContextCompat.getColor(context, R.color.surface_card);
        boolean isDark = ColorUtils.calculateLuminance(bgCard) < 0.35;
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(isDark ? 0xFF121214 : 0xFFF2F2F7);
        trackBg.setCornerRadius(dp(12));
        trackBg.setStroke(dp(1), ColorUtils.setAlphaComponent(
                ContextCompat.getColor(context, R.color.border_subtle), 140));
        pillContainer.setBackground(trackBg);

        int accentColor = ContextCompat.getColor(context, R.color.accent_analytics);
        int activeTextColor = isDark ? 0xFF000000 : 0xFFFFFFFF;
        int inactiveTextColor = ContextCompat.getColor(context, R.color.text_secondary);

        TextView btnMale = createExpandedSegmentButton(context, getString(R.string.muscle_map_silhouette_male));
        TextView btnFemale = createExpandedSegmentButton(context, getString(R.string.muscle_map_silhouette_female));
        pillContainer.addView(btnMale);
        pillContainer.addView(btnFemale);

        Runnable styleToggle = () -> {
            boolean isFemale = selectedSilhouette == BodyMapSilhouetteStore.BodySilhouette.FEMALE;
            styleExpandedSegment(btnMale, !isFemale, accentColor, activeTextColor, inactiveTextColor);
            styleExpandedSegment(btnFemale, isFemale, accentColor, activeTextColor, inactiveTextColor);
        };
        styleToggle.run();

        btnMale.setOnClickListener(v -> {
            if (selectedSilhouette != BodyMapSilhouetteStore.BodySilhouette.MALE) {
                UiHelper.vibrateClick(context);
                selectedSilhouette = BodyMapSilhouetteStore.BodySilhouette.MALE;
                BodyMapSilhouetteStore.save(context, selectedSilhouette);
                largeMap.setSilhouette(selectedSilhouette);
                styleToggle.run();
                muscleRevision++;
                publishUiState();
            }
        });
        btnFemale.setOnClickListener(v -> {
            if (selectedSilhouette != BodyMapSilhouetteStore.BodySilhouette.FEMALE) {
                UiHelper.vibrateClick(context);
                selectedSilhouette = BodyMapSilhouetteStore.BodySilhouette.FEMALE;
                BodyMapSilhouetteStore.save(context, selectedSilhouette);
                largeMap.setSilhouette(selectedSilhouette);
                styleToggle.run();
                muscleRevision++;
                publishUiState();
            }
        });

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(12), dp(12), dp(12), dp(8));
        container.addView(pillContainer);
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

    private TextView createExpandedSegmentButton(@NonNull Context context, @NonNull String label) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(12.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void styleExpandedSegment(@NonNull TextView tv, boolean active,
                                      int accentColor, int activeTextColor, int inactiveTextColor) {
        if (active) {
            GradientDrawable activeBg = new GradientDrawable();
            activeBg.setColor(accentColor);
            activeBg.setCornerRadius(dp(9));
            tv.setBackground(activeBg);
            tv.setTextColor(activeTextColor);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            tv.setBackground(null);
            tv.setTextColor(inactiveTextColor);
            tv.setTypeface(Typeface.DEFAULT);
        }
    }

    private void openMuscleDetail(@NonNull MuscleGroup group) {
        MuscleVolumeCalculator.MuscleBreakdown breakdown = currentMuscleReport != null
                ? currentMuscleReport.breakdowns.get(group) : null;
        String rangeLabel = getString(selectedPeriodRange.labelRes);
        MuscleDetailBottomSheet.newInstance(group, rangeLabel, currentUnit, breakdown)
                .show(getChildFragmentManager(), "muscle_detail_sheet");
    }

    // ==================== TRAINING CHARTS ====================

    private void renderSessionVolumeChart(@NonNull BarChart chart,
                                          @NonNull List<AnalyticsData.SessionVolume> volumes,
                                          @NonNull String unitSuffix) {
        Context context = requireContext();
        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        chart.setNoDataText(getString(R.string.analytics_chart_no_data));
        chart.setNoDataTextColor(labelColor);
        chart.setDescription(null);
        chart.setDrawGridBackground(false);
        chart.setDrawBorders(false);
        chart.setTouchEnabled(true);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.getAxisRight().setEnabled(false);
        chart.getAxisLeft().setTextColor(labelColor);
        chart.getAxisLeft().setTextSize(10f);
        chart.getAxisLeft().setDrawGridLines(false);
        chart.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.0f", value);
            }
        });
        chart.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
        chart.getXAxis().setTextColor(labelColor);
        chart.getXAxis().setTextSize(9f);
        chart.getXAxis().setDrawGridLines(false);
        chart.getXAxis().setGranularity(1f);
        chart.getXAxis().setLabelCount(Math.max(1, Math.min(volumes.size(), 4)), false);
        chart.getXAxis().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int index = Math.round(value);
                return index >= 0 && index < volumes.size() ? volumes.get(index).date : "";
            }
        });
        chart.getLegend().setEnabled(false);
        chart.setExtraOffsets(8f, 4f, 8f, 8f);

        if (volumes.size() < 2) {
            chart.clear();
            chart.invalidate();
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
        chart.setData(new BarData(dataSet));
        chart.setFitBars(true);
        chart.invalidate();
    }

    private void bindExerciseProgressChart(@NonNull LineChart chart,
                                           @NonNull ExerciseProgress progress) {
        Context context = requireContext();
        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        chart.setNoDataText(getString(R.string.analytics_chart_no_data));
        chart.setNoDataTextColor(labelColor);
        chart.setDescription(null);
        chart.setDrawGridBackground(false);
        chart.setDrawBorders(false);
        chart.setTouchEnabled(true);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.getAxisRight().setEnabled(false);
        chart.getAxisLeft().setTextColor(labelColor);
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
        xAxis.setTextColor(labelColor);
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
        legend.setTextColor(labelColor);
        legend.setTextSize(10f);
        legend.setForm(Legend.LegendForm.CIRCLE);
        chart.setExtraOffsets(8f, 4f, 8f, 8f);

        if (progress.history.size() < 2) {
            chart.clear();
            chart.invalidate();
            return;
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
        chart.invalidate();
    }

    private void styleProgressLine(@NonNull LineDataSet dataSet, int color) {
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

    // ==================== BODY MEASUREMENTS CHARTS ====================

    private String computeBodyChartMetaBanner(long now) {
        BodyMeasurementAnalytics.TimeRange bodyRange = selectedPeriodRange.bodyRange;
        if (selectedBodyMetric.isBilateral()) {
            List<BodyMeasurementAnalytics.BilateralPoint> points =
                    BodyMeasurementAnalytics.computeBilateralSeries(
                            latestBodyMeasurements, selectedBodyMetric, bodyRange, now);
            if (!points.isEmpty()) {
                BodyMeasurementAnalytics.BilateralPoint latest = points.get(points.size() - 1);
                if (latest.leftCm != null && latest.rightCm != null) {
                    double diffCm = Math.abs(latest.leftCm - latest.rightCm);
                    return getString(
                            R.string.body_measurements_bilateral_delta_banner,
                            UnitConverter.formatLength(latest.leftCm, currentLengthUnit),
                            UnitConverter.formatLength(latest.rightCm, currentLengthUnit),
                            UnitConverter.formatLength(diffCm, currentLengthUnit));
                }
            }
            return "";
        }
        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            List<BodyMeasurementAnalytics.BodyFatSeriesPoint> points =
                    BodyMeasurementAnalytics.computeBodyFatSeries(
                            latestBodyMeasurements, bodyRange, now);
            if (!points.isEmpty()) {
                BodyMeasurementAnalytics.BodyFatSeriesPoint latest = points.get(points.size() - 1);
                List<String> badges = new ArrayList<>();
                if (latest.navyPercent != null) {
                    badges.add(getString(R.string.body_fat_short_navy, latest.navyPercent));
                }
                if (latest.classicPercent != null) {
                    badges.add(getString(R.string.body_fat_short_classic, latest.classicPercent));
                }
                if (latest.manualPercent != null) {
                    badges.add(getString(R.string.body_fat_short_manual, latest.manualPercent));
                }
                return String.join("  ·  ", badges);
            }
        }
        return "";
    }

    private boolean hasEnoughBodyChartData(long now) {
        BodyMeasurementAnalytics.TimeRange bodyRange = selectedPeriodRange.bodyRange;
        if (selectedBodyMetric.isBilateral()) {
            return BodyMeasurementAnalytics.computeBilateralSeries(
                    latestBodyMeasurements, selectedBodyMetric, bodyRange, now).size() >= 2;
        }
        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            List<BodyMeasurementAnalytics.BodyFatSeriesPoint> pts =
                    BodyMeasurementAnalytics.computeBodyFatSeries(
                            latestBodyMeasurements, bodyRange, now);
            int nNavy = 0, nClassic = 0, nManual = 0;
            for (BodyMeasurementAnalytics.BodyFatSeriesPoint pt : pts) {
                if (pt.navyPercent != null) nNavy++;
                if (pt.classicPercent != null) nClassic++;
                if (pt.manualPercent != null) nManual++;
            }
            return nNavy >= 2 || nClassic >= 2 || nManual >= 2;
        }
        return BodyMeasurementAnalytics.computeSeries(
                latestBodyMeasurements, selectedBodyMetric, bodyRange, now).size() >= 2;
    }

    private void renderBodyMeasurementChart(@NonNull LineChart chart) {
        Context context = requireContext();
        int labelColor = ContextCompat.getColor(context, R.color.text_secondary);
        chart.setDescription(null);
        chart.setDrawGridBackground(false);
        chart.setDrawBorders(false);
        chart.setTouchEnabled(true);
        chart.setDragEnabled(false);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.getAxisRight().setEnabled(false);
        chart.getAxisLeft().setTextColor(labelColor);
        chart.getAxisLeft().setTextSize(10f);
        chart.getAxisLeft().setDrawGridLines(true);
        chart.getAxisLeft().setGridColor(ColorUtils.setAlphaComponent(labelColor, 40));
        chart.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(Locale.US, "%.1f", value);
            }
        });
        XAxis xAxis = chart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(labelColor);
        xAxis.setTextSize(9.5f);
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(1f);
        xAxis.setAvoidFirstLastClipping(true);

        Legend legend = chart.getLegend();
        legend.setEnabled(true);
        legend.setWordWrapEnabled(true);
        legend.setTextColor(labelColor);
        legend.setTextSize(10.5f);
        legend.setForm(Legend.LegendForm.CIRCLE);
        chart.setExtraOffsets(8f, 6f, 10f, 10f);

        long now = System.currentTimeMillis();
        BodyMeasurementAnalytics.TimeRange bodyRange = selectedPeriodRange.bodyRange;
        SimpleDateFormat dateFmt = new SimpleDateFormat("dd/MM", Locale.getDefault());
        String unitSuffix = displayBodyUnitSuffix(selectedBodyMetric);

        if (selectedBodyMetric.isBilateral()) {
            List<BodyMeasurementAnalytics.BilateralPoint> points =
                    BodyMeasurementAnalytics.computeBilateralSeries(
                            latestBodyMeasurements, selectedBodyMetric, bodyRange, now);
            if (points.size() < 2) {
                chart.clear();
                chart.invalidate();
                return;
            }
            List<String> xLabels = new ArrayList<>(points.size());
            List<Entry> leftEntries = new ArrayList<>();
            List<Entry> rightEntries = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                BodyMeasurementAnalytics.BilateralPoint pt = points.get(i);
                xLabels.add(dateFmt.format(new Date(pt.dateEpochMillis)));
                if (pt.leftCm != null) {
                    leftEntries.add(new Entry(i, (float) UnitConverter.fromStorageCm(pt.leftCm, currentLengthUnit)));
                }
                if (pt.rightCm != null) {
                    rightEntries.add(new Entry(i, (float) UnitConverter.fromStorageCm(pt.rightCm, currentLengthUnit)));
                }
            }
            bindXAxisLabels(chart, xLabels);
            List<ILineDataSet> dataSets = new ArrayList<>();
            if (!leftEntries.isEmpty()) {
                dataSets.add(createBodyStyledLine(leftEntries,
                        getString(R.string.body_measurements_legend_left, unitSuffix),
                        ContextCompat.getColor(context, R.color.accent_analytics), false));
            }
            if (!rightEntries.isEmpty()) {
                dataSets.add(createBodyStyledLine(rightEntries,
                        getString(R.string.body_measurements_legend_right, unitSuffix),
                        ContextCompat.getColor(context, R.color.accent_nutrition), true));
            }
            if (!dataSets.isEmpty()) {
                chart.setData(new LineData(dataSets));
                chart.invalidate();
            }
            return;
        }

        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            List<BodyMeasurementAnalytics.BodyFatSeriesPoint> points =
                    BodyMeasurementAnalytics.computeBodyFatSeries(
                            latestBodyMeasurements, bodyRange, now);
            if (points.size() < 2) {
                chart.clear();
                chart.invalidate();
                return;
            }
            List<String> xLabels = new ArrayList<>(points.size());
            List<Entry> manualEntries = new ArrayList<>();
            List<Entry> navyEntries = new ArrayList<>();
            List<Entry> classicEntries = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                BodyMeasurementAnalytics.BodyFatSeriesPoint pt = points.get(i);
                xLabels.add(dateFmt.format(new Date(pt.dateEpochMillis)));
                if (pt.manualPercent != null) manualEntries.add(new Entry(i, pt.manualPercent.floatValue()));
                if (pt.navyPercent != null) navyEntries.add(new Entry(i, pt.navyPercent.floatValue()));
                if (pt.classicPercent != null) classicEntries.add(new Entry(i, pt.classicPercent.floatValue()));
            }
            bindXAxisLabels(chart, xLabels);
            List<ILineDataSet> dataSets = new ArrayList<>();
            if (navyEntries.size() >= 2) {
                dataSets.add(createBodyStyledLine(navyEntries,
                        getString(R.string.body_fat_legend_navy),
                        ContextCompat.getColor(context, R.color.accent_analytics), false));
            }
            if (classicEntries.size() >= 2) {
                dataSets.add(createBodyStyledLine(classicEntries,
                        getString(R.string.body_fat_legend_classic),
                        ContextCompat.getColor(context, R.color.accent_nutrition), true));
            }
            if (manualEntries.size() >= 2) {
                dataSets.add(createBodyStyledLine(manualEntries,
                        getString(R.string.body_fat_legend_manual),
                        ContextCompat.getColor(context, R.color.accent_pro), false));
            }
            if (!dataSets.isEmpty()) {
                chart.setData(new LineData(dataSets));
                chart.invalidate();
            }
            return;
        }

        List<BodyMeasurementAnalytics.SeriesPoint> series = BodyMeasurementAnalytics.computeSeries(
                latestBodyMeasurements, selectedBodyMetric, bodyRange, now);
        if (series.size() < 2) {
            chart.clear();
            chart.invalidate();
            return;
        }
        List<String> xLabels = new ArrayList<>(series.size());
        List<Entry> dailyEntries = new ArrayList<>(series.size());
        List<Entry> ma7Entries = new ArrayList<>(series.size());
        for (int i = 0; i < series.size(); i++) {
            BodyMeasurementAnalytics.SeriesPoint pt = series.get(i);
            xLabels.add(dateFmt.format(new Date(pt.dateEpochMillis)));
            dailyEntries.add(new Entry(i, (float) toDisplayBodyValue(pt.value, selectedBodyMetric)));
            if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.WEIGHT && pt.movingAverage7d != null) {
                ma7Entries.add(new Entry(i, (float) toDisplayBodyValue(pt.movingAverage7d, selectedBodyMetric)));
            }
        }
        bindXAxisLabels(chart, xLabels);

        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.WEIGHT && ma7Entries.size() >= 2) {
            int rawColor = ColorUtils.setAlphaComponent(
                    ContextCompat.getColor(context, R.color.accent_workout), 170);
            int ma7Color = ContextCompat.getColor(context, R.color.accent_analytics);

            LineDataSet rawSet = new LineDataSet(dailyEntries,
                    getString(R.string.body_measurements_legend_daily, unitSuffix));
            rawSet.setColor(rawColor);
            rawSet.setLineWidth(1.5f);
            rawSet.enableDashedLine(10f, 6f, 0f);
            rawSet.setDrawCircles(true);
            rawSet.setCircleRadius(3.5f);
            rawSet.setCircleColor(ContextCompat.getColor(context, R.color.accent_workout));
            rawSet.setDrawCircleHole(false);
            rawSet.setDrawValues(false);

            LineDataSet ma7Set = new LineDataSet(ma7Entries,
                    getString(R.string.body_measurements_legend_ma7, unitSuffix));
            ma7Set.setColor(ma7Color);
            ma7Set.setLineWidth(2.8f);
            ma7Set.setMode(LineDataSet.Mode.CUBIC_BEZIER);
            ma7Set.setCubicIntensity(0.18f);
            ma7Set.setDrawCircles(false);
            ma7Set.setDrawValues(false);

            chart.setData(new LineData(rawSet, ma7Set));
        } else {
            LineDataSet metricSet = createBodyStyledLine(
                    dailyEntries,
                    getString(bodyMetricLabelRes(selectedBodyMetric)) + " (" + unitSuffix + ")",
                    ContextCompat.getColor(context, R.color.accent_nutrition),
                    false);
            chart.setData(new LineData(metricSet));
        }
        chart.animateX(400, Easing.EaseInOutCubic);
        chart.invalidate();
    }

    private void bindXAxisLabels(@NonNull LineChart chart, @NonNull List<String> xLabels) {
        XAxis xAxis = chart.getXAxis();
        xAxis.setLabelCount(Math.max(2, Math.min(xLabels.size(), 5)), false);
        xAxis.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                int idx = Math.round(value);
                return idx >= 0 && idx < xLabels.size() ? xLabels.get(idx) : "";
            }
        });
    }

    private LineDataSet createBodyStyledLine(@NonNull List<Entry> entries, @NonNull String label,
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

    private double toDisplayBodyValue(double canonicalValue, @NonNull BodyMeasurementAnalytics.Metric metric) {
        if (metric == BodyMeasurementAnalytics.Metric.WEIGHT) {
            return UnitConverter.fromStorageKg(canonicalValue, currentUnit);
        }
        if (metric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            return canonicalValue;
        }
        return UnitConverter.fromStorageCm(canonicalValue, currentLengthUnit);
    }

    private String displayBodyUnitSuffix(@NonNull BodyMeasurementAnalytics.Metric metric) {
        if (metric == BodyMeasurementAnalytics.Metric.WEIGHT) {
            return UnitConverter.UNIT_LB.equals(currentUnit) ? "lb" : "kg";
        }
        if (metric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            return "%";
        }
        return UnitConverter.UNIT_IN.equals(currentLengthUnit) ? "in" : "cm";
    }

    // ==================== DIALOGS, EXPORT & SHARING ====================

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

    private void shareVerticalStoryCard() {
        if (!isAdded()) return;
        Context context = requireContext();
        String unit = UnitConverter.getPreferredUnit(context);
        int sessionsCount = latestFinishedSessions == null ? 0 : latestFinishedSessions.size();
        double totalVolDisplay = 0.0;
        String topPrTitle = "";
        String topPrValue = "";
        if (latestAnalyticsData != null) {
            for (AnalyticsData.SessionVolume p : latestAnalyticsData.sessionVolumes) {
                totalVolDisplay += UnitConverter.fromStorageKg(p.volumeKg, unit);
            }
            if (!latestAnalyticsData.exerciseProgress.isEmpty()) {
                ExerciseProgress best = latestAnalyticsData.exerciseProgress.get(0);
                topPrTitle = best.exerciseName;
                topPrValue = String.format(Locale.US, "%.1f %s",
                        UnitConverter.fromStorageKg(best.latestMaxWeightKg, unit),
                        unit.toLowerCase(Locale.US));
            }
        }
        com.gymcore.app.export.StoryShareCardGenerator.generateAndShareAsync(
                context,
                getString(R.string.story_card_default_title),
                DateTimeFormatHelper.formatDateTime(System.currentTimeMillis()),
                sessionsCount,
                totalVolDisplay,
                unit.toLowerCase(Locale.US),
                topPrTitle,
                topPrValue,
                error -> {
                    if (isAdded() && error != null) {
                        UiHelper.showToast(context, getString(R.string.story_card_error_toast));
                    }
                }
        );
    }

    private void openProUpgrade() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToTab(3);
        } else if (getContext() != null) {
            startActivity(new Intent(requireContext(), ProUpgradeActivity.class));
        }
    }

    private void openShareAnalyticsSheet() {
        String periodLabel = getString(selectedPeriodRange.labelRes);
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
        String subtitle = String.format(Locale.US, "%s · %.1f %s × %d",
                item.exerciseName, UnitConverter.fromStorageKg(bestWeightKg, currentUnit),
                unitSuffix, bestReps);
        ShareActionBottomSheet.newInstance(payload, subtitle, null, null)
                .show(getChildFragmentManager(), "share_pr_sheet");
    }

    // ==================== LABEL HELPERS ====================

    @Nullable
    private String formatWeeklyInsight(@NonNull WeeklyCrossSummaryEngine.CrossInsight insight) {
        String wSuffix = UnitConverter.UNIT_LB.equals(currentUnit) ? "lb" : "kg";
        switch (insight.kind) {
            case RECOMP_WAIST_DOWN_STRENGTH_UP:
                return getString(R.string.weekly_insight_recomp,
                        UnitConverter.formatLength(insight.primaryValue, currentLengthUnit),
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
                        UnitConverter.formatLength(insight.primaryValue, currentLengthUnit));
            case WAIST_UP:
                return getString(R.string.weekly_insight_waist_up,
                        UnitConverter.formatLength(insight.primaryValue, currentLengthUnit));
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

    private static int toneForInsight(@NonNull WeeklyCrossSummaryEngine.InsightKind kind) {
        switch (kind) {
            case RECOMP_WAIST_DOWN_STRENGTH_UP:
            case LEAN_GAIN_WEIGHT_UP_STRENGTH_UP:
            case STRENGTH_PROGRESSION:
            case VOLUME_UP:
            case WAIST_DOWN:
                return 1;
            case STRENGTH_DROP:
            case WAIST_UP:
                return 2;
            default:
                return 0;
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

    private static int summaryTitleRes(@NonNull AnalyticsPeriodRange range) {
        switch (range) {
            case DAYS_30:
                return R.string.summary_title_30d;
            case MONTHS_3:
                return R.string.summary_title_3m;
            case YEAR_1:
                return R.string.summary_title_1y;
            case ALL:
                return R.string.summary_title_all;
            case DAYS_7:
            default:
                return R.string.weekly_summary_title;
        }
    }

    private static int summaryVolumeLabelRes(@NonNull AnalyticsPeriodRange range) {
        switch (range) {
            case DAYS_30:
                return R.string.summary_volume_30d;
            case MONTHS_3:
                return R.string.summary_volume_3m;
            case YEAR_1:
                return R.string.summary_volume_1y;
            case ALL:
                return R.string.summary_volume_all;
            case DAYS_7:
            default:
                return R.string.weekly_metric_volume_7d;
        }
    }

    private static int summaryMissingRes(@NonNull AnalyticsPeriodRange range) {
        switch (range) {
            case DAYS_30:
                return R.string.summary_missing_compact_30d;
            case MONTHS_3:
                return R.string.summary_missing_compact_3m;
            case YEAR_1:
                return R.string.summary_missing_compact_1y;
            case DAYS_7:
            default:
                return R.string.weekly_summary_missing_compact;
        }
    }

    private static int summaryMissingOneRes(@NonNull AnalyticsPeriodRange range) {
        switch (range) {
            case DAYS_30:
                return R.string.summary_missing_compact_one_30d;
            case MONTHS_3:
                return R.string.summary_missing_compact_one_3m;
            case YEAR_1:
                return R.string.summary_missing_compact_one_1y;
            case DAYS_7:
            default:
                return R.string.weekly_summary_missing_compact_one;
        }
    }

    private static int summaryDetailSubtitleRes(@NonNull AnalyticsPeriodRange range) {
        switch (range) {
            case DAYS_30:
                return R.string.summary_detail_subtitle_30d;
            case MONTHS_3:
                return R.string.summary_detail_subtitle_3m;
            case YEAR_1:
                return R.string.summary_detail_subtitle_1y;
            case ALL:
                return R.string.summary_detail_subtitle_all;
            case DAYS_7:
            default:
                return R.string.weekly_summary_detail_subtitle;
        }
    }

    private static int summaryNoSessionsRes(@NonNull AnalyticsPeriodRange range) {
        switch (range) {
            case DAYS_30:
                return R.string.summary_no_sessions_30d;
            case MONTHS_3:
                return R.string.summary_no_sessions_3m;
            case YEAR_1:
                return R.string.summary_no_sessions_1y;
            case ALL:
                return R.string.summary_no_sessions_all;
            case DAYS_7:
            default:
                return R.string.weekly_summary_no_sessions;
        }
    }

    private static int muscleRangeLabelRes(@NonNull MuscleVolumeCalculator.TimeRange range) {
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

    private static int bodyRangeLabelRes(@NonNull BodyMeasurementAnalytics.TimeRange range) {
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

    private static int bodyMetricLabelRes(@NonNull BodyMeasurementAnalytics.Metric metric) {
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
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
