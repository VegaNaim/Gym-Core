package com.gymcore.app.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.github.mikephil.charting.animation.Easing
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.RadarChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.RadarData
import com.github.mikephil.charting.data.RadarDataSet
import com.github.mikephil.charting.data.RadarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import com.gymcore.app.AnalyticsViewModel
import com.gymcore.app.MainActivity
import com.gymcore.app.ProUpgradeActivity
import com.gymcore.app.R
import com.gymcore.app.billing.BillingManager
import com.gymcore.app.billing.EntitlementsManager
import com.gymcore.app.data.local.BodyMeasurementEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.export.StoryShareCardGenerator
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.models.ExerciseProgress
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.models.SetLog
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.ui.analytics.AnalyticsActions
import com.gymcore.app.ui.analytics.AnalyticsChipUi
import com.gymcore.app.ui.analytics.AnalyticsComposeHost
import com.gymcore.app.ui.analytics.AnalyticsSessionRowUi
import com.gymcore.app.ui.analytics.AnalyticsUiState
import com.gymcore.app.ui.analytics.BodyHistoryRowUi
import com.gymcore.app.ui.analytics.BodyKpiUi
import com.gymcore.app.ui.analytics.BodyMeasurementDetailActivity
import com.gymcore.app.ui.analytics.BodyMeasurementEditorActivity
import com.gymcore.app.ui.analytics.ExerciseProgressCardUi
import com.gymcore.app.ui.analytics.ExerciseSetRowUi
import com.gymcore.app.ui.analytics.MuscleDetailBottomSheet
import com.gymcore.app.ui.analytics.MuscleRowUi
import com.gymcore.app.ui.analytics.WeeklyMetricUi
import com.gymcore.app.ui.analytics.WeeklySummaryDetailBottomSheet
import com.gymcore.app.ui.view.BodyMuscleMapView
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog
import com.gymcore.app.ui.workout.EditPastSessionBottomSheet
import com.gymcore.app.ui.workout.PastSessionDetailBottomSheet
import com.gymcore.app.util.AnalyticsPeriodRange
import com.gymcore.app.util.BodyMapSilhouetteStore
import com.gymcore.app.util.BodyMeasurementAnalytics
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.util.ExerciseCatalogMatcher
import com.gymcore.app.util.MuscleVolumeCalculator
import com.gymcore.app.util.WeeklyCrossSummaryEngine
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class AnalyticsFragment : Fragment() {

    private var viewModel: AnalyticsViewModel? = null
    private val uiStateLiveData = MutableLiveData(AnalyticsUiState())

    private var latestBodyMeasurements: List<BodyMeasurementEntity> = emptyList()
    private var latestFinishedSessions: List<WorkoutSessionEntity> = emptyList()
    private var latestAllSetLogs: List<SetLogEntity> = emptyList()
    private var latestRecentMeals: List<MealLogEntity> = emptyList()
    private var latestAnalyticsData: AnalyticsData? = null
    private val exerciseProgressByName = HashMap<String, ExerciseProgress>()
    private val setLogsById = HashMap<Long, SetLog>()

    // Weekly detail snapshot (synced with selected period)
    private var lastWeeklyTitleText = ""
    private var lastWeeklySubtitleText = ""
    private var lastWeeklyEmptyInsightsText = ""
    private var lastWeeklySessionsText = ""
    private var lastWeeklyWeightText = ""
    private val lastWeeklyInsightTexts = ArrayList<String>()
    private var lastWeeklyInsightColors = IntArray(0)
    private val lastWeeklyMissingItems = ArrayList<String>()

    // Unified accumulated period state (syncs training, muscles & body measurements)
    private var selectedPeriodRange = AnalyticsPeriodRange.DAYS_7

    // Muscle analysis state
    private var selectedSilhouette = BodyMapSilhouetteStore.BodySilhouette.MALE
    private var showRadarMode = false
    private var currentMuscleReport: MuscleVolumeCalculator.MuscleVolumeReport? = null
    private var currentRadarComparison: MuscleVolumeCalculator.RadarComparison? = null
    private var muscleRevision = 0

    // Training filters
    private var selectedExerciseFilter = EXERCISE_FILTER_ALL
    private var showAllAnalyticsSessions = false
    private var sessionVolumeRevision = 0
    private var exerciseChartRevision = 0

    // Body measurements state
    private var selectedBodyMetric = BodyMeasurementAnalytics.Metric.WEIGHT
    private var showFullBodyHistory = false
    private var bodyChartRevision = 0

    private var currentUnit = UnitConverter.UNIT_KG
    private var currentLengthUnit = UnitConverter.UNIT_CM
    private var isProUser = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = AnalyticsComposeHost.createComposeView(requireContext(), uiStateLiveData, buildActions())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val vm = ViewModelProvider(this)[AnalyticsViewModel::class.java]
        viewModel = vm
        currentUnit = UnitConverter.getPreferredUnit(requireContext())
        currentLengthUnit = UnitConverter.getPreferredLengthUnit(requireContext())
        selectedSilhouette = BodyMapSilhouetteStore.load(requireContext())

        vm.analyticsData.observe(viewLifecycleOwner) { data ->
            latestAnalyticsData = data
            sessionVolumeRevision++
            exerciseChartRevision++
            publishUiState()
        }
        vm.bodyMeasurements.observe(viewLifecycleOwner) { measurements ->
            latestBodyMeasurements = measurements ?: emptyList()
            bodyChartRevision++
            publishUiState()
        }
        vm.finishedSessions.observe(viewLifecycleOwner) { sessions ->
            latestFinishedSessions = sessions ?: emptyList()
            muscleRevision++
            publishUiState()
        }
        vm.allSetLogs.observe(viewLifecycleOwner) { sets ->
            latestAllSetLogs = sets ?: emptyList()
            muscleRevision++
            publishUiState()
        }
        vm.recentMeals.observe(viewLifecycleOwner) { meals ->
            latestRecentMeals = meals ?: emptyList()
            publishUiState()
        }

        val billingManager = BillingManager.getInstance(requireContext().applicationContext)
        billingManager.isProUser.observe(viewLifecycleOwner) { isPro ->
            isProUser = EntitlementsManager.isEffectivePro(requireContext(), isPro == true)
            applyCurrentPeriod()
        }
        EntitlementsManager.remoteProState.observe(viewLifecycleOwner) {
            isProUser = EntitlementsManager.isEffectivePro(
                requireContext(),
                billingManager.isProUser.value == true
            )
            applyCurrentPeriod()
        }

        applyCurrentPeriod()
    }

    override fun onResume() {
        super.onResume()
        if (!isAdded) return
        val preferred = UnitConverter.getPreferredUnit(requireContext())
        val preferredLen = UnitConverter.getPreferredLengthUnit(requireContext())
        val loadedSilhouette = BodyMapSilhouetteStore.load(requireContext())
        if (preferred != currentUnit || preferredLen != currentLengthUnit || loadedSilhouette != selectedSilhouette) {
            currentUnit = preferred
            currentLengthUnit = preferredLen
            selectedSilhouette = loadedSilhouette
            sessionVolumeRevision++
            exerciseChartRevision++
            bodyChartRevision++
        }
        muscleRevision++
        publishUiState()
    }

    private fun buildActions(): AnalyticsActions = object : AnalyticsActions {
        override fun onOpenWeeklyDetail() {
            if (!isAdded) return
            val sheet = WeeklySummaryDetailBottomSheet.newInstance(
                lastWeeklyTitleText,
                lastWeeklySubtitleText,
                lastWeeklyEmptyInsightsText,
                lastWeeklySessionsText,
                lastWeeklyWeightText,
                ArrayList(lastWeeklyInsightTexts),
                lastWeeklyInsightColors.clone(),
                ArrayList(lastWeeklyMissingItems)
            )
            sheet.setWeightUnitToggleProvider {
                toggleWeightUnitInternal()
                WeeklySummaryDetailBottomSheet.DetailSnapshot(
                    title = lastWeeklyTitleText,
                    subtitle = lastWeeklySubtitleText,
                    emptyInsightsText = lastWeeklyEmptyInsightsText,
                    sessionsSummary = lastWeeklySessionsText,
                    weightSummary = lastWeeklyWeightText,
                    insightTexts = ArrayList(lastWeeklyInsightTexts),
                    insightColors = lastWeeklyInsightColors.clone(),
                    missingItems = ArrayList(lastWeeklyMissingItems),
                    weightUnitLabel = currentUnit.lowercase(Locale.US)
                )
            }
            sheet.show(childFragmentManager, "weekly_summary_detail")
        }

        override fun onToggleWeightUnit() {
            toggleWeightUnitInternal()
        }

        override fun onSelectUnifiedPeriod(periodKey: String) {
            if (!isAdded) return
            val next = AnalyticsPeriodRange.fromKey(periodKey)
            if (next == selectedPeriodRange) return
            selectedPeriodRange = next
            muscleRevision++
            bodyChartRevision++
            applyCurrentPeriod()
        }

        override fun onSelectSilhouette(silhouetteKey: String) {
            if (!isAdded) return
            val next = BodyMapSilhouetteStore.BodySilhouette.fromKey(silhouetteKey)
            if (next == selectedSilhouette) return
            selectedSilhouette = next
            BodyMapSilhouetteStore.save(requireContext(), next)
            muscleRevision++
            publishUiState()
        }

        override fun onSelectMuscleMode(showRadar: Boolean) {
            if (!isAdded) return
            showRadarMode = showRadar
            muscleRevision++
            publishUiState()
        }

        override fun onExpandMuscleMap() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            showExpandedMuscleMapDialog()
        }

        override fun onSelectMuscleGroup(groupKey: String) {
            if (!isAdded) return
            val group = MuscleGroup.fromKey(groupKey) ?: return
            UiHelper.vibrateClick(requireContext())
            openMuscleDetail(group)
        }

        override fun onMuscleEmptyGoWorkout() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            (activity as? MainActivity)?.navigateToTab(0)
        }

        override fun onMuscleEmptyShowAll() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            selectedPeriodRange = AnalyticsPeriodRange.ALL
            muscleRevision++
            bodyChartRevision++
            applyCurrentPeriod()
        }

        override fun onAssignUnmappedExercise(exerciseName: String) {
            if (!isAdded) return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            CustomExerciseMusclePickerDialog.show(context, exerciseName) { primary, _ ->
                UiHelper.showToast(
                    context,
                    getString(R.string.custom_muscle_picker_saved_toast, exerciseName, getString(primary.labelRes))
                )
                muscleRevision++
                publishUiState()
            }
        }

        override fun onExportReport() {
            if (!isAdded) return
            openShareAnalyticsSheet()
        }

        override fun onShareStoryCard() {
            if (!isAdded) return
            HapticFeedbackHelper.primaryAction(requireContext())
            shareVerticalStoryCard()
        }

        override fun onUnlockPro() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            openProUpgrade()
        }

        override fun onSelectExerciseFilter(exerciseKey: String) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            selectedExerciseFilter = exerciseKey
            exerciseChartRevision++
            publishUiState()
        }

        override fun onShareExercisePr(exerciseName: String) {
            if (!isAdded) return
            exerciseProgressByName[exerciseName]?.let { openShareExercisePrSheet(it) }
        }

        override fun onDeleteExerciseLogs(exerciseName: String) {
            if (!isAdded) return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            AlertDialog.Builder(context)
                .setTitle(R.string.analytics_delete_logs_title)
                .setMessage(getString(R.string.analytics_delete_logs_message, exerciseName))
                .setPositiveButton(R.string.analytics_delete_logs_confirm) { _, _ ->
                    UiHelper.vibrateSuccess(context)
                    viewModel?.deleteExerciseRecords(exerciseName)
                    UiHelper.showToast(context, getString(R.string.analytics_logs_deleted_toast))
                }
                .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
                .show()
        }

        override fun onEditSet(exerciseName: String, setLogId: Long, setNumber: Int) {
            if (!isAdded) return
            setLogsById[setLogId]?.let { setLog ->
                UiHelper.vibrateClick(requireContext())
                showEditOrDeleteSetDialog(setLog, exerciseName, setNumber)
            }
        }

        override fun onOpenSessionDetail(sessionId: Long) {
            if (!isAdded) return
            PastSessionDetailBottomSheet.newInstance(sessionId)
                .show(childFragmentManager, "past_session_detail")
        }

        override fun onSharePastSession(sessionId: Long) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            ShareActionBottomSheet.openForExecutedSession(
                this@AnalyticsFragment,
                sessionId,
                childFragmentManager
            )
        }

        override fun onEditPastSession(sessionId: Long) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            EditPastSessionBottomSheet.newInstance(sessionId, useAnalyticsAccent = true)
                .show(childFragmentManager, "edit_past_session")
        }

        override fun onToggleAllSessions() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            showAllAnalyticsSessions = !showAllAnalyticsSessions
            publishUiState()
        }

        override fun onToggleLengthUnit() {
            if (!isAdded) return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            currentLengthUnit = if (UnitConverter.UNIT_CM == currentLengthUnit) UnitConverter.UNIT_IN else UnitConverter.UNIT_CM
            UnitConverter.setPreferredLengthUnit(context, currentLengthUnit)
            bodyChartRevision++
            publishUiState()
            UiHelper.showToast(
                context,
                getString(R.string.body_measurements_length_unit_toast, currentLengthUnit.lowercase(Locale.US))
            )
        }

        override fun onAddBodyMeasurement() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            startActivity(Intent(requireContext(), BodyMeasurementEditorActivity::class.java))
        }

        override fun onSelectBodyMetric(metricName: String) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            selectedBodyMetric = try {
                BodyMeasurementAnalytics.Metric.valueOf(metricName)
            } catch (_: IllegalArgumentException) {
                BodyMeasurementAnalytics.Metric.WEIGHT
            }
            bodyChartRevision++
            publishUiState()
        }

        override fun onOpenBodyMeasurementDetail(recordId: Long) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            val intent = Intent(requireContext(), BodyMeasurementDetailActivity::class.java).apply {
                putExtra(BodyMeasurementDetailActivity.EXTRA_MEASUREMENT_ID, recordId)
            }
            startActivity(intent)
        }

        override fun onToggleAllBodyHistory() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            showFullBodyHistory = !showFullBodyHistory
            publishUiState()
        }

        override fun bindMuscleMap(view: BodyMuscleMapView) {
            view.setSilhouette(selectedSilhouette)
            currentMuscleReport?.let {
                view.setMuscleVolumes(it.effectiveSetsByMuscle, it.maxEffectiveSets)
            }
        }

        override fun bindMuscleRadar(chart: RadarChart) {
            if (!isAdded) return
            renderRadarChart(chart)
        }

        override fun bindSessionVolumeChart(chart: BarChart) {
            val data = latestAnalyticsData
            if (!isAdded || data == null) return
            val unitSuffix = if (UnitConverter.UNIT_KG == currentUnit) "kg" else "lb"
            renderSessionVolumeChart(chart, data.sessionVolumes, unitSuffix)
        }

        override fun bindExerciseChart(exerciseName: String, chart: LineChart) {
            if (!isAdded) return
            exerciseProgressByName[exerciseName]?.let { bindExerciseProgressChart(chart, it) }
        }

        override fun bindBodyMeasurementChart(chart: LineChart) {
            if (!isAdded) return
            renderBodyMeasurementChart(chart)
        }
    }

    private fun applyCurrentPeriod() {
        val periodAvailable = selectedPeriodRange.isTrainingUnlocked(isProUser)
        if (periodAvailable) {
            viewModel?.setPeriod(selectedPeriodRange.trainingPeriodKey)
        }
        publishUiState()
    }

    private fun publishUiState() {
        if (!isAdded) return
        val context = requireContext()
        val now = System.currentTimeMillis()

        // 1. Cross-domain summary
        val weeklyReport = WeeklyCrossSummaryEngine.evaluateForWindow(
            latestFinishedSessions, latestAllSetLogs, latestBodyMeasurements,
            latestRecentMeals, now, selectedPeriodRange.muscleRange.days
        )
        lastWeeklyTitleText = getString(summaryTitleRes(selectedPeriodRange))
        lastWeeklySubtitleText = getString(summaryDetailSubtitleRes(selectedPeriodRange))
        lastWeeklyEmptyInsightsText = if (selectedPeriodRange == AnalyticsPeriodRange.ALL) {
            getString(R.string.summary_no_comparisons_all)
        } else {
            getString(R.string.weekly_summary_detail_no_comparisons)
        }
        lastWeeklySessionsText = when (weeklyReport.currentSessionsCount) {
            1 -> getString(R.string.weekly_summary_sessions_one)
            in 2..Int.MAX_VALUE -> getString(R.string.weekly_summary_sessions, weeklyReport.currentSessionsCount)
            else -> getString(summaryNoSessionsRes(selectedPeriodRange))
        }

        val bmSummary = BodyMeasurementAnalytics.computeSummary(latestBodyMeasurements, now)
        val weeklyMetrics = mutableListOf<WeeklyMetricUi>()
        val wSuffix = if (UnitConverter.UNIT_LB == currentUnit) "lb" else "kg"
        bmSummary.latestWeightKg?.let {
            weeklyMetrics.add(
                WeeklyMetricUi(getString(R.string.weekly_metric_current_weight), UnitConverter.formatWeight(it, currentUnit))
            )
        }
        bmSummary.movingAvg7dKg?.let {
            weeklyMetrics.add(
                WeeklyMetricUi(getString(R.string.weekly_metric_avg_7d), UnitConverter.formatWeight(it, currentUnit))
            )
        }
        weeklyReport.currentWaistCm?.let {
            weeklyMetrics.add(
                WeeklyMetricUi(getString(R.string.weekly_metric_waist), UnitConverter.formatLength(it, currentLengthUnit))
            )
        }
        if (weeklyReport.currentVolumeKg > 0.0) {
            weeklyMetrics.add(
                WeeklyMetricUi(
                    getString(summaryVolumeLabelRes(selectedPeriodRange)),
                    String.format(
                        Locale.US, "%.0f %s",
                        UnitConverter.fromStorageKg(weeklyReport.currentVolumeKg, currentUnit), wSuffix
                    )
                )
            )
        }
        weeklyReport.currentAvgDailyCalories?.let {
            weeklyMetrics.add(
                WeeklyMetricUi(getString(R.string.weekly_metric_calories_day), "${it.roundToLong()} kcal")
            )
        }
        weeklyReport.currentAvgDailyProteinG?.let {
            weeklyMetrics.add(
                WeeklyMetricUi(getString(R.string.weekly_metric_protein_day), "${it.roundToLong()} g")
            )
        }

        val weeklyNoWeightText: String
        if (weeklyMetrics.isEmpty()) {
            weeklyNoWeightText = getString(R.string.weekly_summary_no_weight)
            lastWeeklyWeightText = weeklyNoWeightText
        } else {
            weeklyNoWeightText = ""
            lastWeeklyWeightText = weeklyMetrics.joinToString("\n") { "${it.label}: ${it.value}" }
        }

        lastWeeklyInsightTexts.clear()
        val colorList = mutableListOf<Int>()
        var firstTone = 0
        for (insight in weeklyReport.insights) {
            val line = formatWeeklyInsight(insight)
            if (line.isNullOrEmpty()) continue
            if (lastWeeklyInsightTexts.isEmpty()) {
                firstTone = toneForInsight(insight.kind)
            }
            lastWeeklyInsightTexts.add(line)
            colorList.add(colorForInsight(insight.kind))
        }
        lastWeeklyInsightColors = colorList.toIntArray()

        lastWeeklyMissingItems.clear()
        for (domain in weeklyReport.missingDomains) {
            lastWeeklyMissingItems.add(getString(missingDomainLabelRes(domain)))
        }

        var weeklyHighlightText = ""
        var weeklyHighlightTone = 0
        if (lastWeeklyInsightTexts.isNotEmpty()) {
            weeklyHighlightText = lastWeeklyInsightTexts[0]
            weeklyHighlightTone = firstTone
        } else if (selectedPeriodRange != AnalyticsPeriodRange.ALL && lastWeeklyMissingItems.isNotEmpty()) {
            val missingCount = lastWeeklyMissingItems.size
            weeklyHighlightText = if (missingCount == 1) {
                getString(summaryMissingOneRes(selectedPeriodRange))
            } else {
                getString(summaryMissingRes(selectedPeriodRange), missingCount)
            }
            weeklyHighlightTone = 3
        }

        // 2. Muscle analysis
        val catalog = ExerciseCatalogMatcher.getCatalog(context)
        val customMap = CustomExerciseMuscleStore.loadAll(context)
        val muscleReport = MuscleVolumeCalculator.compute(
            latestFinishedSessions, latestAllSetLogs, catalog, customMap,
            selectedPeriodRange.muscleRange, now
        )
        currentMuscleReport = muscleReport
        currentRadarComparison = MuscleVolumeCalculator.computeRadarComparison(
            latestFinishedSessions, latestAllSetLogs, catalog, customMap,
            selectedPeriodRange.muscleRange, now
        )

        val unifiedPeriodChips = AnalyticsPeriodRange.values().map { range ->
            val selected = range == selectedPeriodRange
            when (range) {
                AnalyticsPeriodRange.DAYS_7 -> AnalyticsChipUi(range.key, "7", selected, getString(R.string.period_unit_days))
                AnalyticsPeriodRange.DAYS_30 -> AnalyticsChipUi(range.key, "30", selected, getString(R.string.period_unit_days))
                AnalyticsPeriodRange.MONTHS_3 -> AnalyticsChipUi(range.key, "3", selected, getString(R.string.period_unit_months))
                AnalyticsPeriodRange.YEAR_1 -> AnalyticsChipUi(range.key, "1", selected, getString(R.string.period_unit_year))
                AnalyticsPeriodRange.ALL -> AnalyticsChipUi(range.key, getString(range.labelRes), selected)
            }
        }

        val sortedMuscles = muscleReport.getSortedNonZeroBreakdowns()
        val totalAllMuscles = sortedMuscles.sumOf { max(0.0, it.totalEffectiveSets) }
        val safeMax = max(0.5, muscleReport.maxEffectiveSets)
        val muscleRows = sortedMuscles.map { b ->
            val sets = max(0.0, b.totalEffectiveSets)
            val ratio = min(1.0, sets / safeMax).toFloat()
            val pct = if (totalAllMuscles > 0.0) {
                max(1, ((sets / totalAllMuscles) * 100.0).roundToInt())
            } else {
                0
            }
            val muscleName = getString(b.muscleGroup.labelRes)
            val initial = if (muscleName.isEmpty()) "•" else muscleName.substring(0, 1).uppercase(Locale.getDefault())
            val tierType = when {
                ratio >= 0.65f -> 0
                ratio >= 0.30f -> 1
                else -> 2
            }
            val tierLabelRes = when (tierType) {
                0 -> R.string.muscle_tier_primary
                1 -> R.string.muscle_tier_secondary
                else -> R.string.muscle_tier_low
            }
            val isSingular = abs(sets - 1.0) < 0.001
            val setsFormatted = MuscleDetailBottomSheet.formatEffectiveSets(sets)
            val setsLabel = if (isSingular) {
                getString(R.string.muscle_row_sets_percent_singular, setsFormatted, pct)
            } else {
                getString(R.string.muscle_row_sets_percent, setsFormatted, pct)
            }
            MuscleRowUi(
                b.muscleGroup.name,
                initial,
                muscleName,
                setsLabel,
                getString(tierLabelRes),
                tierType,
                max(0.06f, ratio)
            )
        }

        // 3. Training period, volume & exercise progress
        val periodAvailable = selectedPeriodRange.isTrainingUnlocked(isProUser)
        val unitSuffix = if (UnitConverter.UNIT_KG == currentUnit) "kg" else "lb"
        val sessionVolumeTitle = getString(R.string.analytics_session_volume_title, unitSuffix)
        val data = latestAnalyticsData
        val hasSessionVolumeData = data != null && data.sessionVolumes.size >= 2

        exerciseProgressByName.clear()
        setLogsById.clear()
        val exerciseFilterChips = mutableListOf<AnalyticsChipUi>()
        val exerciseCards = mutableListOf<ExerciseProgressCardUi>()

        if (data != null && data.exerciseProgress.isNotEmpty()) {
            var filterStillExists = EXERCISE_FILTER_ALL == selectedExerciseFilter
            for (ep in data.exerciseProgress) {
                exerciseProgressByName[ep.exerciseName] = ep
                if (ep.exerciseName == selectedExerciseFilter) {
                    filterStillExists = true
                }
            }
            if (!filterStillExists) {
                selectedExerciseFilter = EXERCISE_FILTER_ALL
            }

            exerciseFilterChips.add(
                AnalyticsChipUi(
                    EXERCISE_FILTER_ALL,
                    getString(R.string.explore_category_all),
                    EXERCISE_FILTER_ALL == selectedExerciseFilter
                )
            )
            for (ep in data.exerciseProgress) {
                exerciseFilterChips.add(
                    AnalyticsChipUi(ep.exerciseName, ep.exerciseName, ep.exerciseName == selectedExerciseFilter)
                )
            }

            for (item in data.exerciseProgress) {
                if (EXERCISE_FILTER_ALL != selectedExerciseFilter && item.exerciseName != selectedExerciseFilter) {
                    continue
                }
                val dateRange = if (item.hasPreviousSession()) {
                    "${item.previousDate}  →  ${item.latestDate}"
                } else {
                    getString(R.string.analytics_first_session, item.latestDate)
                }

                val badges = mutableListOf<String>()
                if (item.beatWeight()) badges.add(getString(R.string.analytics_badge_weight))
                if (item.beatReps()) badges.add(getString(R.string.analytics_badge_reps))
                if (item.beatSets()) badges.add(getString(R.string.analytics_badge_sets))
                if (item.beatVolume()) badges.add(getString(R.string.analytics_badge_volume))

                val maxRows = max(item.latestSets.size, item.previousSets.size)
                val setRows = ArrayList<ExerciseSetRowUi>(maxRows)
                for (i in 0 until maxRows) {
                    val prevSet = item.previousSets.getOrNull(i)
                    val currSet = item.latestSets.getOrNull(i)
                    if (currSet != null) setLogsById[currSet.id] = currSet

                    val prevText = if (prevSet != null) {
                        String.format(
                            Locale.US, "%.1f %s × %d",
                            UnitConverter.fromStorageKg(prevSet.weightKg, currentUnit), unitSuffix, prevSet.reps
                        )
                    } else {
                        "-"
                    }
                    var currText = "-"
                    var improved = false
                    if (currSet != null) {
                        val currW = UnitConverter.fromStorageKg(currSet.weightKg, currentUnit)
                        currText = String.format(Locale.US, "%.1f %s × %d", currW, unitSuffix, currSet.reps)
                        if (prevSet != null) {
                            val prevVol = prevSet.weightKg * prevSet.reps
                            val currVol = currSet.weightKg * currSet.reps
                            if (currSet.weightKg > prevSet.weightKg || currSet.reps > prevSet.reps || currVol > prevVol) {
                                improved = true
                                currText += " ★"
                            }
                        } else if (item.hasPreviousSession()) {
                            improved = true
                            currText += " ★"
                        }
                    }
                    setRows.add(ExerciseSetRowUi(i + 1, currSet?.id, prevText, currText, improved))
                }

                exerciseCards.add(
                    ExerciseProgressCardUi(
                        item.exerciseName,
                        dateRange,
                        badges.joinToString("   "),
                        getString(R.string.analytics_chart_max_1rm_title, unitSuffix),
                        item.history.size >= 2,
                        setRows
                    )
                )
            }
        }

        // 4. Session history
        val sessionLimit = if (showAllAnalyticsSessions) {
            min(latestFinishedSessions.size, 30)
        } else {
            min(latestFinishedSessions.size, 5)
        }
        val sessionRows = (0 until sessionLimit).map { i ->
            val s = latestFinishedSessions[i]
            val name = s.sessionName?.trim()?.takeIf { it.isNotEmpty() }
                ?: getString(R.string.workout_default_session)
            val rawStart = s.startTimestamp
            val ts = if (rawStart != null && rawStart > 0L) rawStart else s.updatedAt
            val dur = UnitConverter.formatDuration(max(0L, s.durationSeconds))
            AnalyticsSessionRowUi(s.id, name, "${DateTimeFormatHelper.formatDateTime(ts)} · $dur")
        }
        val showToggleSessions = latestFinishedSessions.size > 5
        val toggleSessionsLabel = if (showAllAnalyticsSessions) {
            getString(R.string.body_measurements_show_less)
        } else {
            getString(R.string.body_measurements_show_all, latestFinishedSessions.size)
        }

        // 5. Body measurements
        val hasBodyMeasurements = latestBodyMeasurements.isNotEmpty()
        val bodyKpis = if (hasBodyMeasurements) {
            listOf(
                BodyKpiUi(
                    getString(R.string.body_measurements_kpi_weight),
                    bmSummary.latestWeightKg?.let { UnitConverter.formatWeight(it, currentUnit) } ?: "—",
                    0
                ),
                BodyKpiUi(
                    getString(R.string.body_measurements_kpi_ma7),
                    bmSummary.movingAvg7dKg?.let { UnitConverter.formatWeight(it, currentUnit) } ?: "—",
                    1
                ),
                BodyKpiUi(
                    getString(R.string.body_measurements_kpi_waist),
                    bmSummary.latestWaistCm?.let { UnitConverter.formatLength(it, currentLengthUnit) } ?: "—",
                    2
                ),
                BodyKpiUi(
                    getString(R.string.body_measurements_kpi_body_fat),
                    bmSummary.latestBodyFatPercent?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—",
                    3
                )
            )
        } else {
            emptyList()
        }

        val bodyMetricChips = BodyMeasurementAnalytics.Metric.values().map { m ->
            AnalyticsChipUi(m.name, getString(bodyMetricLabelRes(m)), m == selectedBodyMetric)
        }

        val bodyMetaBanner = computeBodyChartMetaBanner(now)
        val hasBodyChartData = hasEnoughBodyChartData(now)

        val bmLimit = if (showFullBodyHistory) {
            latestBodyMeasurements.size
        } else {
            min(latestBodyMeasurements.size, COLLAPSED_HISTORY_LIMIT)
        }
        val bodyHistoryRows = (0 until bmLimit).map { i ->
            val entry = latestBodyMeasurements[i]
            val wStr = entry.weightKg?.let { UnitConverter.formatWeight(it, currentUnit) } ?: "—"
            val waistStr = entry.waistCm?.let { UnitConverter.formatLength(it, currentLengthUnit) } ?: "—"
            val bfStr = entry.effectiveBodyFatPercent()?.let { String.format(Locale.US, "%.1f %%", it) } ?: "—"
            BodyHistoryRowUi(entry.id, DateTimeFormatHelper.formatDateTime(entry.dateEpochMillis), wStr, waistStr, bfStr)
        }
        val showToggleBodyHistory = latestBodyMeasurements.size > COLLAPSED_HISTORY_LIMIT
        val toggleBodyHistoryLabel = if (showFullBodyHistory) {
            getString(R.string.body_measurements_show_less)
        } else {
            getString(R.string.body_measurements_show_all, latestBodyMeasurements.size)
        }

        uiStateLiveData.value = AnalyticsUiState(
            getString(R.string.analytics_unit_header, currentUnit),
            currentUnit.lowercase(Locale.US),
            unifiedPeriodChips,
            lastWeeklyTitleText,
            lastWeeklySessionsText,
            weeklyMetrics,
            weeklyNoWeightText,
            weeklyHighlightText,
            weeklyHighlightTone,
            ArrayList(lastWeeklyMissingItems),
            selectedSilhouette.key,
            showRadarMode,
            muscleRows.isNotEmpty(),
            selectedPeriodRange != AnalyticsPeriodRange.ALL,
            muscleRows,
            ArrayList(muscleReport.unmappedExercises),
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
            currentLengthUnit.lowercase(Locale.US),
            hasBodyMeasurements,
            bodyKpis,
            bodyMetricChips,
            bodyMetaBanner,
            hasBodyChartData,
            bodyChartRevision,
            bodyHistoryRows,
            showToggleBodyHistory,
            toggleBodyHistoryLabel
        )
    }

    // ==================== MUSCLE CHARTS & MODALS ====================

    private fun renderRadarChart(radarChart: RadarChart) {
        val comparison = currentRadarComparison ?: return
        val context = requireContext()
        val border = ColorUtils.setAlphaComponent(
            ContextCompat.getColor(context, R.color.border_subtle), 190
        )
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)

        radarChart.description.isEnabled = false
        radarChart.legend.isEnabled = false
        radarChart.isRotationEnabled = false
        radarChart.isHighlightPerTapEnabled = false
        radarChart.webLineWidth = 1f
        radarChart.webColor = border
        radarChart.webLineWidthInner = 0.8f
        radarChart.webColorInner = border
        radarChart.webAlpha = 210
        radarChart.setExtraOffsets(24f, 16f, 24f, 16f)

        radarChart.xAxis.apply {
            textSize = 10f
            textColor = textSecondary
            yOffset = 0f
            xOffset = 0f
            valueFormatter = IndexAxisValueFormatter(
                arrayOf(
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
                )
            )
        }

        val yAxis = radarChart.yAxis.apply {
            setLabelCount(4, true)
            axisMinimum = 0f
            setDrawLabels(false)
        }

        val cats = MuscleVolumeCalculator.RadarCategory.values()
        val prevEntries = cats.map { RadarEntry(comparison.previousValues[it]?.toFloat() ?: 0f) }
        val curEntries = cats.map { RadarEntry(comparison.currentValues[it]?.toFloat() ?: 0f) }

        val accentColor = ContextCompat.getColor(context, R.color.accent_analytics)
        val mutedColor = ContextCompat.getColor(context, R.color.text_muted)

        val prevSet = RadarDataSet(prevEntries, getString(R.string.muscle_radar_prev_period)).apply {
            color = ColorUtils.setAlphaComponent(mutedColor, 180)
            fillColor = mutedColor
            setDrawFilled(true)
            fillAlpha = 55
            lineWidth = 1.6f
            setDrawValues(false)
        }

        val curSet = RadarDataSet(curEntries, getString(R.string.muscle_radar_curr_period)).apply {
            color = accentColor
            fillColor = accentColor
            setDrawFilled(true)
            fillAlpha = 95
            lineWidth = 2.4f
            setDrawValues(false)
        }

        yAxis.axisMaximum = max(4.0, ceil(comparison.maxValue * 1.15)).toFloat()
        radarChart.data = RadarData(prevSet, curSet).apply { setDrawValues(false) }
        radarChart.invalidate()
    }

    private fun showExpandedMuscleMapDialog() {
        val context = requireContext()
        val largeMap = BodyMuscleMapView(context).apply {
            setSilhouette(selectedSilhouette)
            currentMuscleReport?.let { setMuscleVolumes(it.effectiveSetsByMuscle, it.maxEffectiveSets) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(450))
        }

        val bgCard = ContextCompat.getColor(context, R.color.surface_card)
        val isDark = ColorUtils.calculateLuminance(bgCard) < 0.35
        val pillContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            layoutParams = LinearLayout.LayoutParams(dp(196), dp(36)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(8)
            }
            background = GradientDrawable().apply {
                setColor(if (isDark) 0xFF121214.toInt() else 0xFFF2F2F7.toInt())
                cornerRadius = dp(12).toFloat()
                setStroke(
                    dp(1),
                    ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.border_subtle), 140)
                )
            }
        }

        val accentColor = ContextCompat.getColor(context, R.color.accent_analytics)
        val activeTextColor = if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val inactiveTextColor = ContextCompat.getColor(context, R.color.text_secondary)

        val btnMale = createExpandedSegmentButton(context, getString(R.string.muscle_map_silhouette_male))
        val btnFemale = createExpandedSegmentButton(context, getString(R.string.muscle_map_silhouette_female))
        pillContainer.addView(btnMale)
        pillContainer.addView(btnFemale)

        fun styleToggle() {
            val isFemale = selectedSilhouette == BodyMapSilhouetteStore.BodySilhouette.FEMALE
            styleExpandedSegment(btnMale, !isFemale, accentColor, activeTextColor, inactiveTextColor)
            styleExpandedSegment(btnFemale, isFemale, accentColor, activeTextColor, inactiveTextColor)
        }
        styleToggle()

        btnMale.setOnClickListener {
            if (selectedSilhouette != BodyMapSilhouetteStore.BodySilhouette.MALE) {
                UiHelper.vibrateClick(context)
                selectedSilhouette = BodyMapSilhouetteStore.BodySilhouette.MALE
                BodyMapSilhouetteStore.save(context, selectedSilhouette)
                largeMap.setSilhouette(selectedSilhouette)
                styleToggle()
                muscleRevision++
                publishUiState()
            }
        }
        btnFemale.setOnClickListener {
            if (selectedSilhouette != BodyMapSilhouetteStore.BodySilhouette.FEMALE) {
                UiHelper.vibrateClick(context)
                selectedSilhouette = BodyMapSilhouetteStore.BodySilhouette.FEMALE
                BodyMapSilhouetteStore.save(context, selectedSilhouette)
                largeMap.setSilhouette(selectedSilhouette)
                styleToggle()
                muscleRevision++
                publishUiState()
            }
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(8))
            addView(pillContainer)
            addView(largeMap)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.muscle_analysis_title)
            .setView(container)
            .setNegativeButton(R.string.common_close, null)
            .create()

        largeMap.setOnMuscleSelectedListener { group ->
            dialog.dismiss()
            openMuscleDetail(group)
        }
        dialog.show()
    }

    private fun createExpandedSegmentButton(context: Context, label: String): TextView =
        TextView(context).apply {
            text = label
            textSize = 12.5f
            gravity = Gravity.CENTER
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }

    private fun styleExpandedSegment(
        tv: TextView,
        active: Boolean,
        accentColor: Int,
        activeTextColor: Int,
        inactiveTextColor: Int
    ) {
        if (active) {
            tv.background = GradientDrawable().apply {
                setColor(accentColor)
                cornerRadius = dp(9).toFloat()
            }
            tv.setTextColor(activeTextColor)
            tv.typeface = Typeface.DEFAULT_BOLD
        } else {
            tv.background = null
            tv.setTextColor(inactiveTextColor)
            tv.typeface = Typeface.DEFAULT
        }
    }

    private fun toggleWeightUnitInternal() {
        if (!isAdded) return
        val context = requireContext()
        currentUnit = if (UnitConverter.UNIT_KG == currentUnit) {
            UnitConverter.UNIT_LB
        } else {
            UnitConverter.UNIT_KG
        }
        UnitConverter.setPreferredUnit(context, currentUnit)
        sessionVolumeRevision++
        exerciseChartRevision++
        bodyChartRevision++
        publishUiState()
    }

    private fun openMuscleDetail(group: MuscleGroup) {
        val breakdown = currentMuscleReport?.breakdowns?.get(group)
        val rangeLabel = getString(selectedPeriodRange.fullLabelRes)
        MuscleDetailBottomSheet.newInstance(group, rangeLabel, currentUnit, breakdown)
            .show(childFragmentManager, "muscle_detail_sheet")
    }

    // ==================== TRAINING CHARTS ====================

    private fun renderSessionVolumeChart(
        chart: BarChart,
        volumes: List<AnalyticsData.SessionVolume>,
        unitSuffix: String
    ) {
        val context = requireContext()
        val labelColor = ContextCompat.getColor(context, R.color.text_secondary)
        chart.setNoDataText(getString(R.string.analytics_chart_no_data))
        chart.setNoDataTextColor(labelColor)
        chart.description = null
        chart.setDrawGridBackground(false)
        chart.setDrawBorders(false)
        chart.setTouchEnabled(true)
        chart.setScaleEnabled(false)
        chart.setPinchZoom(false)
        chart.axisRight.isEnabled = false
        chart.axisLeft.apply {
            textColor = labelColor
            textSize = 10f
            setDrawGridLines(false)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String = String.format(Locale.US, "%.0f", value)
            }
        }
        chart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            textColor = labelColor
            textSize = 9f
            setDrawGridLines(false)
            granularity = 1f
            setLabelCount(max(1, min(volumes.size, 4)), false)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    val idx = value.roundToInt()
                    return if (idx in volumes.indices) volumes[idx].date else ""
                }
            }
        }
        chart.legend.isEnabled = false
        chart.setExtraOffsets(8f, 4f, 8f, 8f)

        if (volumes.size < 2) {
            chart.clear()
            chart.invalidate()
            return
        }

        val entries = volumes.mapIndexed { i, sv ->
            BarEntry(i.toFloat(), UnitConverter.fromStorageKg(sv.volumeKg, currentUnit).toFloat())
        }
        val dataSet = BarDataSet(entries, getString(R.string.analytics_chart_volume_legend, unitSuffix)).apply {
            color = ContextCompat.getColor(context, R.color.accent_analytics)
            valueTextColor = ContextCompat.getColor(context, R.color.text_primary)
            valueTextSize = 9f
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String = String.format(Locale.US, "%.0f", value)
            }
        }
        chart.data = BarData(dataSet)
        chart.setFitBars(true)
        chart.invalidate()
    }

    private fun bindExerciseProgressChart(chart: LineChart, progress: ExerciseProgress) {
        val context = requireContext()
        val labelColor = ContextCompat.getColor(context, R.color.text_secondary)
        chart.setNoDataText(getString(R.string.analytics_chart_no_data))
        chart.setNoDataTextColor(labelColor)
        chart.description = null
        chart.setDrawGridBackground(false)
        chart.setDrawBorders(false)
        chart.setTouchEnabled(true)
        chart.setScaleEnabled(false)
        chart.setPinchZoom(false)
        chart.axisRight.isEnabled = false
        chart.axisLeft.apply {
            textColor = labelColor
            textSize = 10f
            setDrawGridLines(false)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String = String.format(Locale.US, "%.0f", value)
            }
        }
        chart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            textColor = labelColor
            textSize = 9f
            setDrawGridLines(false)
            granularity = 1f
            setLabelCount(max(1, min(progress.history.size, 4)), false)
            setAvoidFirstLastClipping(true)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    val idx = value.roundToInt()
                    return if (idx in progress.history.indices) progress.history[idx].date else ""
                }
            }
        }
        chart.legend.apply {
            isEnabled = true
            textColor = labelColor
            textSize = 10f
            form = Legend.LegendForm.CIRCLE
        }
        chart.setExtraOffsets(8f, 4f, 8f, 8f)

        if (progress.history.size < 2) {
            chart.clear()
            chart.invalidate()
            return
        }

        val maxWeightEntries = progress.history.mapIndexed { i, point ->
            Entry(i.toFloat(), UnitConverter.fromStorageKg(point.maxWeightKg, currentUnit).toFloat())
        }
        val estimated1RMEntries = progress.history.mapIndexed { i, point ->
            Entry(i.toFloat(), UnitConverter.fromStorageKg(point.estimated1RMKg, currentUnit).toFloat())
        }

        val maxWeightDataSet = LineDataSet(maxWeightEntries, getString(R.string.analytics_legend_max_weight)).also {
            styleProgressLine(it, ContextCompat.getColor(context, R.color.accent_analytics))
        }
        val estimated1RMDataSet = LineDataSet(estimated1RMEntries, getString(R.string.analytics_legend_est_1rm)).also {
            styleProgressLine(it, ContextCompat.getColor(context, R.color.positive_gain))
        }
        chart.data = LineData(maxWeightDataSet, estimated1RMDataSet)
        chart.invalidate()
    }

    private fun styleProgressLine(dataSet: LineDataSet, color: Int) {
        dataSet.color = color
        dataSet.lineWidth = 2.2f
        dataSet.mode = LineDataSet.Mode.CUBIC_BEZIER
        dataSet.cubicIntensity = 0.2f
        dataSet.setDrawCircles(true)
        dataSet.circleRadius = 3.5f
        dataSet.setCircleColor(color)
        dataSet.setDrawCircleHole(false)
        dataSet.setDrawValues(false)
        dataSet.isHighlightEnabled = false
    }

    // ==================== BODY MEASUREMENTS CHARTS ====================

    private fun computeBodyChartMetaBanner(now: Long): String {
        val bodyRange = selectedPeriodRange.bodyRange
        if (selectedBodyMetric.isBilateral()) {
            val points = BodyMeasurementAnalytics.computeBilateralSeries(
                latestBodyMeasurements, selectedBodyMetric, bodyRange, now
            )
            val latest = points.lastOrNull()
            if (latest?.leftCm != null && latest.rightCm != null) {
                val diffCm = abs(latest.leftCm!! - latest.rightCm!!)
                return getString(
                    R.string.body_measurements_bilateral_delta_banner,
                    UnitConverter.formatLength(latest.leftCm!!, currentLengthUnit),
                    UnitConverter.formatLength(latest.rightCm!!, currentLengthUnit),
                    UnitConverter.formatLength(diffCm, currentLengthUnit)
                )
            }
            return ""
        }
        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            val points = BodyMeasurementAnalytics.computeBodyFatSeries(
                latestBodyMeasurements, bodyRange, now
            )
            val latest = points.lastOrNull() ?: return ""
            val badges = mutableListOf<String>()
            latest.navyPercent?.let { badges.add(getString(R.string.body_fat_short_navy, it)) }
            latest.classicPercent?.let { badges.add(getString(R.string.body_fat_short_classic, it)) }
            latest.manualPercent?.let { badges.add(getString(R.string.body_fat_short_manual, it)) }
            return badges.joinToString("  ·  ")
        }
        return ""
    }

    private fun hasEnoughBodyChartData(now: Long): Boolean {
        val bodyRange = selectedPeriodRange.bodyRange
        if (selectedBodyMetric.isBilateral()) {
            return BodyMeasurementAnalytics.computeBilateralSeries(
                latestBodyMeasurements, selectedBodyMetric, bodyRange, now
            ).size >= 2
        }
        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            val pts = BodyMeasurementAnalytics.computeBodyFatSeries(
                latestBodyMeasurements, bodyRange, now
            )
            val nNavy = pts.count { it.navyPercent != null }
            val nClassic = pts.count { it.classicPercent != null }
            val nManual = pts.count { it.manualPercent != null }
            return nNavy >= 2 || nClassic >= 2 || nManual >= 2
        }
        return BodyMeasurementAnalytics.computeSeries(
            latestBodyMeasurements, selectedBodyMetric, bodyRange, now
        ).size >= 2
    }

    private fun renderBodyMeasurementChart(chart: LineChart) {
        val context = requireContext()
        val labelColor = ContextCompat.getColor(context, R.color.text_secondary)
        chart.description = null
        chart.setDrawGridBackground(false)
        chart.setDrawBorders(false)
        chart.setTouchEnabled(true)
        chart.isDragEnabled = false
        chart.setScaleEnabled(false)
        chart.setPinchZoom(false)
        chart.axisRight.isEnabled = false
        chart.axisLeft.apply {
            textColor = labelColor
            textSize = 10f
            setDrawGridLines(true)
            gridColor = ColorUtils.setAlphaComponent(labelColor, 40)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String = String.format(Locale.US, "%.1f", value)
            }
        }
        chart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            textColor = labelColor
            textSize = 9.5f
            setDrawGridLines(false)
            granularity = 1f
            setAvoidFirstLastClipping(true)
        }
        chart.legend.apply {
            isEnabled = true
            isWordWrapEnabled = true
            textColor = labelColor
            textSize = 10.5f
            form = Legend.LegendForm.CIRCLE
        }
        chart.setExtraOffsets(8f, 6f, 10f, 10f)

        val now = System.currentTimeMillis()
        val bodyRange = selectedPeriodRange.bodyRange
        val dateFmt = SimpleDateFormat("dd/MM", Locale.getDefault())
        val unitSuffix = displayBodyUnitSuffix(selectedBodyMetric)

        if (selectedBodyMetric.isBilateral()) {
            val points = BodyMeasurementAnalytics.computeBilateralSeries(
                latestBodyMeasurements, selectedBodyMetric, bodyRange, now
            )
            if (points.size < 2) {
                chart.clear()
                chart.invalidate()
                return
            }
            val xLabels = ArrayList<String>(points.size)
            val leftEntries = mutableListOf<Entry>()
            val rightEntries = mutableListOf<Entry>()
            for (i in points.indices) {
                val pt = points[i]
                xLabels.add(dateFmt.format(Date(pt.dateEpochMillis)))
                pt.leftCm?.let { leftEntries.add(Entry(i.toFloat(), UnitConverter.fromStorageCm(it, currentLengthUnit).toFloat())) }
                pt.rightCm?.let { rightEntries.add(Entry(i.toFloat(), UnitConverter.fromStorageCm(it, currentLengthUnit).toFloat())) }
            }
            bindXAxisLabels(chart, xLabels)
            val dataSets = mutableListOf<ILineDataSet>()
            if (leftEntries.isNotEmpty()) {
                dataSets.add(
                    createBodyStyledLine(
                        leftEntries,
                        getString(R.string.body_measurements_legend_left, unitSuffix),
                        ContextCompat.getColor(context, R.color.accent_analytics),
                        false
                    )
                )
            }
            if (rightEntries.isNotEmpty()) {
                dataSets.add(
                    createBodyStyledLine(
                        rightEntries,
                        getString(R.string.body_measurements_legend_right, unitSuffix),
                        ContextCompat.getColor(context, R.color.accent_nutrition),
                        true
                    )
                )
            }
            if (dataSets.isNotEmpty()) {
                chart.data = LineData(dataSets)
                chart.invalidate()
            }
            return
        }

        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.BODY_FAT) {
            val points = BodyMeasurementAnalytics.computeBodyFatSeries(
                latestBodyMeasurements, bodyRange, now
            )
            if (points.size < 2) {
                chart.clear()
                chart.invalidate()
                return
            }
            val xLabels = ArrayList<String>(points.size)
            val manualEntries = mutableListOf<Entry>()
            val navyEntries = mutableListOf<Entry>()
            val classicEntries = mutableListOf<Entry>()
            for (i in points.indices) {
                val pt = points[i]
                xLabels.add(dateFmt.format(Date(pt.dateEpochMillis)))
                pt.manualPercent?.let { manualEntries.add(Entry(i.toFloat(), it.toFloat())) }
                pt.navyPercent?.let { navyEntries.add(Entry(i.toFloat(), it.toFloat())) }
                pt.classicPercent?.let { classicEntries.add(Entry(i.toFloat(), it.toFloat())) }
            }
            bindXAxisLabels(chart, xLabels)
            val dataSets = mutableListOf<ILineDataSet>()
            if (navyEntries.size >= 2) {
                dataSets.add(
                    createBodyStyledLine(
                        navyEntries, getString(R.string.body_fat_legend_navy),
                        ContextCompat.getColor(context, R.color.accent_analytics), false
                    )
                )
            }
            if (classicEntries.size >= 2) {
                dataSets.add(
                    createBodyStyledLine(
                        classicEntries, getString(R.string.body_fat_legend_classic),
                        ContextCompat.getColor(context, R.color.accent_nutrition), true
                    )
                )
            }
            if (manualEntries.size >= 2) {
                dataSets.add(
                    createBodyStyledLine(
                        manualEntries, getString(R.string.body_fat_legend_manual),
                        ContextCompat.getColor(context, R.color.accent_pro), false
                    )
                )
            }
            if (dataSets.isNotEmpty()) {
                chart.data = LineData(dataSets)
                chart.invalidate()
            }
            return
        }

        val series = BodyMeasurementAnalytics.computeSeries(
            latestBodyMeasurements, selectedBodyMetric, bodyRange, now
        )
        if (series.size < 2) {
            chart.clear()
            chart.invalidate()
            return
        }
        val xLabels = ArrayList<String>(series.size)
        val dailyEntries = ArrayList<Entry>(series.size)
        val ma7Entries = ArrayList<Entry>(series.size)
        for (i in series.indices) {
            val pt = series[i]
            xLabels.add(dateFmt.format(Date(pt.dateEpochMillis)))
            dailyEntries.add(Entry(i.toFloat(), toDisplayBodyValue(pt.value, selectedBodyMetric).toFloat()))
            if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.WEIGHT && pt.movingAverage7d != null) {
                ma7Entries.add(Entry(i.toFloat(), toDisplayBodyValue(pt.movingAverage7d, selectedBodyMetric).toFloat()))
            }
        }
        bindXAxisLabels(chart, xLabels)

        if (selectedBodyMetric == BodyMeasurementAnalytics.Metric.WEIGHT && ma7Entries.size >= 2) {
            val rawColor = ColorUtils.setAlphaComponent(
                ContextCompat.getColor(context, R.color.accent_workout), 170
            )
            val ma7Color = ContextCompat.getColor(context, R.color.accent_analytics)

            val rawSet = LineDataSet(
                dailyEntries, getString(R.string.body_measurements_legend_daily, unitSuffix)
            ).apply {
                color = rawColor
                lineWidth = 1.5f
                enableDashedLine(10f, 6f, 0f)
                setDrawCircles(true)
                circleRadius = 3.5f
                setCircleColor(ContextCompat.getColor(context, R.color.accent_workout))
                setDrawCircleHole(false)
                setDrawValues(false)
            }

            val ma7Set = LineDataSet(
                ma7Entries, getString(R.string.body_measurements_legend_ma7, unitSuffix)
            ).apply {
                color = ma7Color
                lineWidth = 2.8f
                mode = LineDataSet.Mode.CUBIC_BEZIER
                cubicIntensity = 0.18f
                setDrawCircles(false)
                setDrawValues(false)
            }

            chart.data = LineData(rawSet, ma7Set)
        } else {
            val metricSet = createBodyStyledLine(
                dailyEntries,
                "${getString(bodyMetricLabelRes(selectedBodyMetric))} ($unitSuffix)",
                ContextCompat.getColor(context, R.color.accent_nutrition),
                false
            )
            chart.data = LineData(metricSet)
        }
        chart.animateX(400, Easing.EaseInOutCubic)
        chart.invalidate()
    }

    private fun bindXAxisLabels(chart: LineChart, xLabels: List<String>) {
        chart.xAxis.apply {
            setLabelCount(max(2, min(xLabels.size, 5)), false)
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    val idx = value.roundToInt()
                    return if (idx in xLabels.indices) xLabels[idx] else ""
                }
            }
        }
    }

    private fun createBodyStyledLine(
        entries: List<Entry>,
        label: String,
        color: Int,
        dashed: Boolean
    ): LineDataSet = LineDataSet(entries, label).apply {
        this.color = color
        lineWidth = 2.3f
        if (dashed) {
            enableDashedLine(10f, 5f, 0f)
        } else {
            mode = LineDataSet.Mode.CUBIC_BEZIER
            cubicIntensity = 0.18f
        }
        setDrawCircles(true)
        circleRadius = 3.6f
        setCircleColor(color)
        setDrawCircleHole(false)
        setDrawValues(false)
    }

    private fun toDisplayBodyValue(canonicalValue: Double, metric: BodyMeasurementAnalytics.Metric): Double =
        when (metric) {
            BodyMeasurementAnalytics.Metric.WEIGHT -> UnitConverter.fromStorageKg(canonicalValue, currentUnit)
            BodyMeasurementAnalytics.Metric.BODY_FAT -> canonicalValue
            else -> UnitConverter.fromStorageCm(canonicalValue, currentLengthUnit)
        }

    private fun displayBodyUnitSuffix(metric: BodyMeasurementAnalytics.Metric): String = when (metric) {
        BodyMeasurementAnalytics.Metric.WEIGHT -> if (UnitConverter.UNIT_LB == currentUnit) "lb" else "kg"
        BodyMeasurementAnalytics.Metric.BODY_FAT -> "%"
        else -> if (UnitConverter.UNIT_IN == currentLengthUnit) "in" else "cm"
    }

    // ==================== DIALOGS, EXPORT & SHARING ====================

    private fun showEditOrDeleteSetDialog(setLog: SetLog, exerciseName: String, setNumber: Int) {
        val context = requireContext()
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(6))
        }

        val currentDisplayW = UnitConverter.fromStorageKg(setLog.weightKg, currentUnit)
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_AnalyticsInputs
        )

        val etWeight = EditText(themedCtx).apply {
            setText(String.format(Locale.US, "%.1f", currentDisplayW))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = getString(R.string.hint_weight_unit, currentUnit)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_analytics, R.drawable.cursor_analytics)
        }

        val etReps = EditText(themedCtx).apply {
            setText(setLog.reps.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setHint(R.string.hint_reps)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(10), 0, 0) }
            UiHelper.applyModuleEditTextTint(this, R.color.accent_analytics, R.drawable.cursor_analytics)
        }

        box.addView(etWeight)
        box.addView(etReps)

        val dialog = AlertDialog.Builder(context)
            .setTitle(getString(R.string.analytics_edit_set_title, exerciseName, setNumber))
            .setView(box)
            .setPositiveButton(R.string.common_save) { _, _ ->
                val newW = etWeight.text.toString().trim().toDoubleOrNull()
                val newR = etReps.text.toString().trim().toIntOrNull()
                if (newW != null && newR != null && newW > 0 && newR > 0) {
                    UiHelper.vibrateSuccess(context)
                    val kg = UnitConverter.toStorageKg(newW, currentUnit)
                    viewModel?.updateSet(setLog.id, kg, newR, setLog.setNumber)
                    UiHelper.showToast(context, getString(R.string.toast_set_updated))
                }
            }
            .setNeutralButton(R.string.btn_delete_set) { _, _ ->
                UiHelper.vibrateSuccess(context)
                viewModel?.deleteSet(setLog.id)
                UiHelper.showToast(context, getString(R.string.toast_set_deleted))
            }
            .setNegativeButton(R.string.common_close) { _, _ -> UiHelper.vibrateClick(context) }
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(
            ContextCompat.getColor(context, R.color.accent_analytics)
        )
        com.gymcore.app.utils.DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun shareVerticalStoryCard() {
        if (!isAdded) return
        val context = requireContext()
        var selectedStoryUnit = currentUnit
        val sessionsCount = latestFinishedSessions.size
        val dateText = DateTimeFormatHelper.formatDateTime(System.currentTimeMillis())
        val titleText = getString(R.string.story_card_default_title)

        fun computeStoryMetrics(unit: String): Triple<Double, String, String> {
            var totalVolDisplay = 0.0
            var topPrTitle = ""
            var topPrValue = ""
            latestAnalyticsData?.let { data ->
                for (p in data.sessionVolumes) {
                    totalVolDisplay += UnitConverter.fromStorageKg(p.volumeKg, unit)
                }
                if (data.exerciseProgress.isNotEmpty()) {
                    val best = data.exerciseProgress[0]
                    topPrTitle = best.exerciseName
                    val cleanMax = com.gymcore.app.util.WorkoutVolumeCalculator.roundDisplayWeight(
                        best.latestMaxWeightKg, unit
                    )
                    topPrValue = String.format(
                        Locale.US, "%.1f %s", cleanMax, unit.lowercase(Locale.US)
                    )
                }
            }
            return Triple(totalVolDisplay, topPrTitle, topPrValue)
        }

        val density = resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // Compact kg | lb toggle bar inside the 9:16 preview dialog
        val unitRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        }
        val btnStoryKg = com.google.android.material.button.MaterialButton(context).apply {
            text = "kg"
            isAllCaps = false
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = (10 * density).toInt()
            layoutParams = LinearLayout.LayoutParams((54 * density).toInt(), (34 * density).toInt()).apply {
                marginEnd = (8 * density).toInt()
            }
        }
        val btnStoryLb = com.google.android.material.button.MaterialButton(context).apply {
            text = "lb"
            isAllCaps = false
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = (10 * density).toInt()
            layoutParams = LinearLayout.LayoutParams((54 * density).toInt(), (34 * density).toInt())
        }
        unitRow.addView(btnStoryKg)
        unitRow.addView(btnStoryLb)
        container.addView(unitRow)

        val previewImage = android.widget.ImageView(context).apply {
            adjustViewBounds = true
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            maxHeight = (420 * density).toInt()
        }
        container.addView(previewImage)

        var currentBitmap: android.graphics.Bitmap? = null
        var currentFile: java.io.File? = null

        fun styleStoryUnits() {
            val activeBg = ContextCompat.getColorStateList(context, R.color.accent_analytics)
            val activeText = ContextCompat.getColor(context, R.color.bg_dark)
            val idleBg = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            val idleText = ContextCompat.getColor(context, R.color.btn_secondary_text)
            val idleStroke = ContextCompat.getColorStateList(context, R.color.btn_secondary_stroke)
            val strokePx = density.toInt().coerceAtLeast(1)
            val isKg = UnitConverter.UNIT_KG == selectedStoryUnit
            btnStoryKg.backgroundTintList = if (isKg) activeBg else idleBg
            btnStoryKg.setTextColor(if (isKg) activeText else idleText)
            btnStoryKg.strokeWidth = if (isKg) 0 else strokePx
            btnStoryKg.strokeColor = idleStroke
            btnStoryLb.backgroundTintList = if (!isKg) activeBg else idleBg
            btnStoryLb.setTextColor(if (!isKg) activeText else idleText)
            btnStoryLb.strokeWidth = if (!isKg) 0 else strokePx
            btnStoryLb.strokeColor = idleStroke
        }

        fun regeneratePreview(onFirstReady: (() -> Unit)? = null) {
            val (vol, prTitle, prVal) = computeStoryMetrics(selectedStoryUnit)
            StoryShareCardGenerator.generatePreviewAsync(
                context,
                titleText,
                dateText,
                sessionsCount,
                vol,
                selectedStoryUnit.lowercase(Locale.US),
                prTitle,
                prVal
            ) { bitmap, file, error ->
                if (!isAdded) {
                    bitmap?.recycle()
                    return@generatePreviewAsync
                }
                if (error != null || bitmap == null || file == null) {
                    bitmap?.recycle()
                    UiHelper.showToast(context, getString(R.string.story_card_error_toast))
                    return@generatePreviewAsync
                }
                val old = currentBitmap
                currentBitmap = bitmap
                currentFile = file
                previewImage.setImageBitmap(bitmap)
                if (old != null && !old.isRecycled) old.recycle()
                onFirstReady?.invoke()
            }
        }

        styleStoryUnits()
        btnStoryKg.setOnClickListener {
            if (selectedStoryUnit != UnitConverter.UNIT_KG) {
                selectedStoryUnit = UnitConverter.UNIT_KG
                styleStoryUnits()
                regeneratePreview()
            }
        }
        btnStoryLb.setOnClickListener {
            if (selectedStoryUnit != UnitConverter.UNIT_LB) {
                selectedStoryUnit = UnitConverter.UNIT_LB
                styleStoryUnits()
                regeneratePreview()
            }
        }

        regeneratePreview {
            if (!isAdded) return@regeneratePreview
            val dialog = AlertDialog.Builder(context)
                .setTitle(R.string.story_card_preview_title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.cd_share) { _, _ ->
                    currentFile?.let { StoryShareCardGenerator.shareGeneratedFile(context, it) }
                }
                .create()
            dialog.setOnDismissListener {
                currentBitmap?.let { if (!it.isRecycled) it.recycle() }
                currentBitmap = null
            }
            dialog.show()
            com.gymcore.app.utils.DialogInsetsHelper.configureCenteredAlertDialog(dialog)
        }
    }

    private fun openProUpgrade() {
        val act = activity
        if (act is MainActivity) {
            act.navigateToTab(3)
        } else if (context != null) {
            startActivity(Intent(requireContext(), ProUpgradeActivity::class.java))
        }
    }

    private fun openShareAnalyticsSheet() {
        val periodLabel = getString(selectedPeriodRange.labelRes)
        var sessionsCount = 0
        var totalVolumeKg = 0.0
        val summaries = mutableListOf<ShareLinkCodec.SharedExerciseSummary>()
        val volumes = mutableListOf<AnalyticsData.SessionVolume>()

        latestAnalyticsData?.let { data ->
            volumes.addAll(data.sessionVolumes)
            sessionsCount = data.sessionVolumes.size
            for (sv in data.sessionVolumes) {
                totalVolumeKg += sv.volumeKg
            }
            for (ep in data.exerciseProgress) {
                var best1RM = 0.0
                var bestMax = ep.latestMaxWeightKg
                for (pt in ep.history) {
                    bestMax = max(bestMax, pt.maxWeightKg)
                    best1RM = max(best1RM, pt.estimated1RMKg)
                }
                if (best1RM <= 0.0) {
                    for (s in ep.latestSets) {
                        best1RM = max(best1RM, UnitConverter.calculateEpley1RMKg(s.weightKg, s.reps))
                    }
                }
                summaries.add(
                    ShareLinkCodec.SharedExerciseSummary(
                        ep.exerciseName, bestMax, best1RM, ep.latestSetCount, ep.latestDate ?: ""
                    )
                )
            }
        }

        val payload = ShareLinkCodec.SharePayload.forAnalytics(
            periodLabel, sessionsCount, totalVolumeKg, currentUnit, summaries
        )
        val subtitle = getString(R.string.share_subtitle_analytics, periodLabel, sessionsCount, summaries.size)
        ShareActionBottomSheet.newInstance(payload, subtitle, null, volumes)
            .show(childFragmentManager, "share_analytics_sheet")
    }

    private fun openShareExercisePrSheet(item: ExerciseProgress) {
        var bestWeightKg = item.latestMaxWeightKg
        var bestReps = 1
        var best1RMKg = 0.0
        for (set in item.latestSets) {
            val est = UnitConverter.calculateEpley1RMKg(set.weightKg, set.reps)
            if (est > best1RMKg) {
                best1RMKg = est
                bestWeightKg = set.weightKg
                bestReps = set.reps
            }
        }
        if (best1RMKg <= 0.0) best1RMKg = bestWeightKg
        val payload = ShareLinkCodec.SharePayload.forPr(
            item.exerciseName, bestWeightKg, bestReps, best1RMKg, currentUnit, item.latestDate ?: ""
        )
        val unitSuffix = if (UnitConverter.UNIT_KG == currentUnit) "kg" else "lb"
        val cleanWeight = com.gymcore.app.util.WorkoutVolumeCalculator.roundDisplayWeight(bestWeightKg, currentUnit)
        val weightLabel = if (kotlin.math.abs(cleanWeight - kotlin.math.round(cleanWeight)) < 0.05) {
            String.format(Locale.US, "%.0f %s", cleanWeight, unitSuffix)
        } else {
            String.format(Locale.US, "%.1f %s", cleanWeight, unitSuffix)
        }
        val isEn = com.gymcore.app.utils.LocaleHelper.isEnglish(requireContext())
        val subtitle = if (isEn) {
            "Exercise: ${item.exerciseName}\nRecord: $weightLabel × $bestReps"
        } else {
            "Ejercicio: ${item.exerciseName}\nRécord: $weightLabel × $bestReps"
        }
        ShareActionBottomSheet.newInstance(payload, subtitle, null, null)
            .show(childFragmentManager, "share_pr_sheet")
    }

    // ==================== LABEL HELPERS ====================

    private fun formatWeeklyInsight(insight: WeeklyCrossSummaryEngine.CrossInsight): String? {
        val wSuffix = if (UnitConverter.UNIT_LB == currentUnit) "lb" else "kg"
        return when (insight.kind) {
            WeeklyCrossSummaryEngine.InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP ->
                getString(
                    R.string.weekly_insight_recomp,
                    UnitConverter.formatLength(insight.primaryValue, currentLengthUnit),
                    insight.exerciseName ?: "",
                    UnitConverter.formatWeight(insight.secondaryValue, currentUnit)
                )
            WeeklyCrossSummaryEngine.InsightKind.LEAN_GAIN_WEIGHT_UP_STRENGTH_UP ->
                getString(
                    R.string.weekly_insight_lean_gain,
                    UnitConverter.formatWeight(insight.primaryValue, currentUnit),
                    insight.exerciseName ?: "",
                    UnitConverter.formatWeight(insight.secondaryValue, currentUnit)
                )
            WeeklyCrossSummaryEngine.InsightKind.CUT_WEIGHT_DOWN_CALORIES_TRACKED ->
                getString(
                    R.string.weekly_insight_cut_tracked,
                    UnitConverter.formatWeight(insight.primaryValue, currentUnit),
                    insight.secondaryValue.roundToLong()
                )
            WeeklyCrossSummaryEngine.InsightKind.STRENGTH_PROGRESSION ->
                getString(
                    R.string.weekly_insight_strength_up,
                    insight.exerciseName ?: "",
                    UnitConverter.formatWeight(insight.primaryValue, currentUnit)
                )
            WeeklyCrossSummaryEngine.InsightKind.STRENGTH_DROP ->
                getString(
                    R.string.weekly_insight_strength_down,
                    insight.exerciseName ?: "",
                    UnitConverter.formatWeight(insight.primaryValue, currentUnit)
                )
            WeeklyCrossSummaryEngine.InsightKind.VOLUME_UP ->
                getString(
                    R.string.weekly_insight_volume_up,
                    insight.primaryValue.roundToLong(),
                    String.format(
                        Locale.US, "%.0f %s",
                        UnitConverter.fromStorageKg(insight.secondaryValue, currentUnit), wSuffix
                    )
                )
            WeeklyCrossSummaryEngine.InsightKind.VOLUME_DOWN ->
                getString(
                    R.string.weekly_insight_volume_down,
                    insight.primaryValue.roundToLong(),
                    String.format(
                        Locale.US, "%.0f %s",
                        UnitConverter.fromStorageKg(insight.secondaryValue, currentUnit), wSuffix
                    )
                )
            WeeklyCrossSummaryEngine.InsightKind.WAIST_DOWN ->
                getString(
                    R.string.weekly_insight_waist_down,
                    UnitConverter.formatLength(insight.primaryValue, currentLengthUnit)
                )
            WeeklyCrossSummaryEngine.InsightKind.WAIST_UP ->
                getString(
                    R.string.weekly_insight_waist_up,
                    UnitConverter.formatLength(insight.primaryValue, currentLengthUnit)
                )
            WeeklyCrossSummaryEngine.InsightKind.WEIGHT_TREND -> {
                val sign = if (insight.primaryValue >= 0) "+" else "-"
                getString(
                    R.string.weekly_insight_weight_trend,
                    sign + UnitConverter.formatWeight(abs(insight.primaryValue), currentUnit)
                )
            }
            WeeklyCrossSummaryEngine.InsightKind.NUTRITION_SUMMARY ->
                getString(
                    R.string.weekly_insight_nutrition_avg,
                    insight.primaryValue.roundToLong(),
                    insight.secondaryValue.roundToLong()
                )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val EXERCISE_FILTER_ALL = "__ALL__"
        private const val COLLAPSED_HISTORY_LIMIT = 5

        private fun colorForInsight(kind: WeeklyCrossSummaryEngine.InsightKind): Int = when (kind) {
            WeeklyCrossSummaryEngine.InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP,
            WeeklyCrossSummaryEngine.InsightKind.LEAN_GAIN_WEIGHT_UP_STRENGTH_UP,
            WeeklyCrossSummaryEngine.InsightKind.STRENGTH_PROGRESSION,
            WeeklyCrossSummaryEngine.InsightKind.VOLUME_UP,
            WeeklyCrossSummaryEngine.InsightKind.WAIST_DOWN -> R.color.positive_gain
            WeeklyCrossSummaryEngine.InsightKind.STRENGTH_DROP,
            WeeklyCrossSummaryEngine.InsightKind.WAIST_UP -> R.color.accent_pro
            else -> R.color.text_primary
        }

        private fun toneForInsight(kind: WeeklyCrossSummaryEngine.InsightKind): Int = when (kind) {
            WeeklyCrossSummaryEngine.InsightKind.RECOMP_WAIST_DOWN_STRENGTH_UP,
            WeeklyCrossSummaryEngine.InsightKind.LEAN_GAIN_WEIGHT_UP_STRENGTH_UP,
            WeeklyCrossSummaryEngine.InsightKind.STRENGTH_PROGRESSION,
            WeeklyCrossSummaryEngine.InsightKind.VOLUME_UP,
            WeeklyCrossSummaryEngine.InsightKind.WAIST_DOWN -> 1
            WeeklyCrossSummaryEngine.InsightKind.STRENGTH_DROP,
            WeeklyCrossSummaryEngine.InsightKind.WAIST_UP -> 2
            else -> 0
        }

        private fun missingDomainLabelRes(domain: WeeklyCrossSummaryEngine.MissingDomain): Int = when (domain) {
            WeeklyCrossSummaryEngine.MissingDomain.TRAINING_CURRENT_WEEK -> R.string.weekly_missing_training_current
            WeeklyCrossSummaryEngine.MissingDomain.TRAINING_PREVIOUS_WEEK -> R.string.weekly_missing_training_previous
            WeeklyCrossSummaryEngine.MissingDomain.STRENGTH_COMPARISON -> R.string.weekly_missing_strength_overlap
            WeeklyCrossSummaryEngine.MissingDomain.BODY_WEIGHT -> R.string.weekly_missing_weight
            WeeklyCrossSummaryEngine.MissingDomain.WAIST -> R.string.weekly_missing_waist
            WeeklyCrossSummaryEngine.MissingDomain.NUTRITION -> R.string.weekly_missing_nutrition
        }

        private fun summaryTitleRes(range: AnalyticsPeriodRange): Int = when (range) {
            AnalyticsPeriodRange.DAYS_30 -> R.string.summary_title_30d
            AnalyticsPeriodRange.MONTHS_3 -> R.string.summary_title_3m
            AnalyticsPeriodRange.YEAR_1 -> R.string.summary_title_1y
            AnalyticsPeriodRange.ALL -> R.string.summary_title_all
            AnalyticsPeriodRange.DAYS_7 -> R.string.weekly_summary_title
        }

        private fun summaryVolumeLabelRes(range: AnalyticsPeriodRange): Int = when (range) {
            AnalyticsPeriodRange.DAYS_30 -> R.string.summary_volume_30d
            AnalyticsPeriodRange.MONTHS_3 -> R.string.summary_volume_3m
            AnalyticsPeriodRange.YEAR_1 -> R.string.summary_volume_1y
            AnalyticsPeriodRange.ALL -> R.string.summary_volume_all
            AnalyticsPeriodRange.DAYS_7 -> R.string.weekly_metric_volume_7d
        }

        private fun summaryMissingRes(range: AnalyticsPeriodRange): Int = when (range) {
            AnalyticsPeriodRange.DAYS_30 -> R.string.summary_missing_compact_30d
            AnalyticsPeriodRange.MONTHS_3 -> R.string.summary_missing_compact_3m
            AnalyticsPeriodRange.YEAR_1 -> R.string.summary_missing_compact_1y
            AnalyticsPeriodRange.DAYS_7, AnalyticsPeriodRange.ALL -> R.string.weekly_summary_missing_compact
        }

        private fun summaryMissingOneRes(range: AnalyticsPeriodRange): Int = when (range) {
            AnalyticsPeriodRange.DAYS_30 -> R.string.summary_missing_compact_one_30d
            AnalyticsPeriodRange.MONTHS_3 -> R.string.summary_missing_compact_one_3m
            AnalyticsPeriodRange.YEAR_1 -> R.string.summary_missing_compact_one_1y
            AnalyticsPeriodRange.DAYS_7, AnalyticsPeriodRange.ALL -> R.string.weekly_summary_missing_compact_one
        }

        private fun summaryDetailSubtitleRes(range: AnalyticsPeriodRange): Int = when (range) {
            AnalyticsPeriodRange.DAYS_30 -> R.string.summary_detail_subtitle_30d
            AnalyticsPeriodRange.MONTHS_3 -> R.string.summary_detail_subtitle_3m
            AnalyticsPeriodRange.YEAR_1 -> R.string.summary_detail_subtitle_1y
            AnalyticsPeriodRange.ALL -> R.string.summary_detail_subtitle_all
            AnalyticsPeriodRange.DAYS_7 -> R.string.weekly_summary_detail_subtitle
        }

        private fun summaryNoSessionsRes(range: AnalyticsPeriodRange): Int = when (range) {
            AnalyticsPeriodRange.DAYS_30 -> R.string.summary_no_sessions_30d
            AnalyticsPeriodRange.MONTHS_3 -> R.string.summary_no_sessions_3m
            AnalyticsPeriodRange.YEAR_1 -> R.string.summary_no_sessions_1y
            AnalyticsPeriodRange.ALL -> R.string.summary_no_sessions_all
            AnalyticsPeriodRange.DAYS_7 -> R.string.weekly_summary_no_sessions
        }

        private fun bodyMetricLabelRes(metric: BodyMeasurementAnalytics.Metric): Int = when (metric) {
            BodyMeasurementAnalytics.Metric.WEIGHT -> R.string.body_measurements_metric_weight
            BodyMeasurementAnalytics.Metric.NECK -> R.string.body_measurements_metric_neck
            BodyMeasurementAnalytics.Metric.WAIST -> R.string.body_measurements_metric_waist
            BodyMeasurementAnalytics.Metric.CHEST -> R.string.body_measurements_metric_chest
            BodyMeasurementAnalytics.Metric.HIP -> R.string.body_measurements_metric_hip
            BodyMeasurementAnalytics.Metric.ARM -> R.string.body_measurements_metric_arm
            BodyMeasurementAnalytics.Metric.FOREARM -> R.string.body_measurements_metric_forearm
            BodyMeasurementAnalytics.Metric.THIGH -> R.string.body_measurements_metric_thigh
            BodyMeasurementAnalytics.Metric.CALF -> R.string.body_measurements_metric_calf
            BodyMeasurementAnalytics.Metric.BODY_FAT -> R.string.body_measurements_metric_body_fat
        }
    }
}
