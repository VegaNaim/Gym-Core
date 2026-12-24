package com.gymcore.app.ui.analytics

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LiveData
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.RadarChart
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.view.BodyMuscleMapView
import kotlinx.coroutines.launch

@Immutable
data class WeeklyMetricUi(
    val label: String,
    val value: String
)

@Immutable
data class AnalyticsChipUi(
    val key: String,
    val label: String,
    val selected: Boolean
)

@Immutable
data class MuscleRowUi(
    val groupKey: String,
    val initial: String,
    val name: String,
    val setsPercentText: String,
    val tierLabel: String,
    val tierType: Int, // 0 = primary, 1 = secondary, 2 = low
    val progress: Float
)

@Immutable
data class ExerciseSetRowUi(
    val setNumber: Int,
    val setLogId: Long?,
    val previousText: String,
    val currentText: String,
    val improved: Boolean
)

@Immutable
data class ExerciseProgressCardUi(
    val exerciseName: String,
    val dateRangeText: String,
    val badgesText: String,
    val chartTitle: String,
    val hasChartData: Boolean,
    val sets: List<ExerciseSetRowUi>
)

@Immutable
data class AnalyticsSessionRowUi(
    val id: Long,
    val name: String,
    val metaText: String
)

@Immutable
data class BodyKpiUi(
    val label: String,
    val value: String,
    val accentType: Int // 0 = primary, 1 = analytics, 2 = nutrition, 3 = pro
)

@Immutable
data class BodyHistoryRowUi(
    val id: Long,
    val dateText: String,
    val weightText: String,
    val waistText: String,
    val bodyFatText: String
)

@Immutable
data class AnalyticsUiState(
    val unitHeaderText: String = "",
    // Weekly summary
    val weeklySessionsText: String = "",
    val weeklyMetrics: List<WeeklyMetricUi> = emptyList(),
    val weeklyNoWeightText: String = "",
    val weeklyHighlightText: String = "",
    val weeklyHighlightTone: Int = 0, // 0 = default, 1 = positive, 2 = pro, 3 = muted
    val weeklyMissingItems: List<String> = emptyList(),
    // Muscle analysis
    val muscleRangeChips: List<AnalyticsChipUi> = emptyList(),
    val showRadarMode: Boolean = false,
    val hasMuscleData: Boolean = false,
    val showMuscleAllRangeAction: Boolean = false,
    val muscleRows: List<MuscleRowUi> = emptyList(),
    val unmappedExercises: List<String> = emptyList(),
    val muscleRevision: Int = 0,
    // Training progress
    val periodButtonLabel: String = "",
    val isPeriodLocked: Boolean = false,
    val sessionVolumeTitle: String = "",
    val hasSessionVolumeChartData: Boolean = false,
    val sessionVolumeRevision: Int = 0,
    val exerciseFilterChips: List<AnalyticsChipUi> = emptyList(),
    val exerciseProgressCards: List<ExerciseProgressCardUi> = emptyList(),
    val exerciseChartRevision: Int = 0,
    // Session history
    val sessions: List<AnalyticsSessionRowUi> = emptyList(),
    val showToggleSessions: Boolean = false,
    val toggleSessionsLabel: String = "",
    // Body measurements
    val lengthUnitLabel: String = "cm",
    val hasBodyMeasurements: Boolean = false,
    val bodyKpis: List<BodyKpiUi> = emptyList(),
    val bodyRangeChips: List<AnalyticsChipUi> = emptyList(),
    val bodyMetricChips: List<AnalyticsChipUi> = emptyList(),
    val bodyChartMetaBanner: String = "",
    val hasBodyChartData: Boolean = false,
    val bodyChartRevision: Int = 0,
    val bodyHistoryRows: List<BodyHistoryRowUi> = emptyList(),
    val showToggleBodyHistory: Boolean = false,
    val toggleBodyHistoryLabel: String = ""
)

interface AnalyticsActions {
    fun onOpenWeeklyDetail()
    fun onSelectMuscleRange(rangeName: String)
    fun onSelectMuscleMode(showRadar: Boolean)
    fun onExpandMuscleMap()
    fun onSelectMuscleGroup(groupKey: String)
    fun onMuscleEmptyGoWorkout()
    fun onMuscleEmptyShowAll()
    fun onAssignUnmappedExercise(exerciseName: String)
    fun onTogglePeriod()
    fun onExportReport()
    fun onShareStoryCard()
    fun onUnlockPro()
    fun onSelectExerciseFilter(exerciseKey: String)
    fun onShareExercisePr(exerciseName: String)
    fun onDeleteExerciseLogs(exerciseName: String)
    fun onEditSet(exerciseName: String, setLogId: Long, setNumber: Int)
    fun onEditPastSession(sessionId: Long)
    fun onToggleAllSessions()
    fun onToggleLengthUnit()
    fun onAddBodyMeasurement()
    fun onSelectBodyRange(rangeName: String)
    fun onSelectBodyMetric(metricName: String)
    fun onOpenBodyMeasurementDetail(recordId: Long)
    fun onToggleAllBodyHistory()
    // AndroidView chart/map binders
    fun bindMuscleMap(view: BodyMuscleMapView)
    fun bindMuscleRadar(chart: RadarChart)
    fun bindSessionVolumeChart(chart: BarChart)
    fun bindExerciseChart(exerciseName: String, chart: LineChart)
    fun bindBodyMeasurementChart(chart: LineChart)
}

object AnalyticsComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<AnalyticsUiState>,
        actions: AnalyticsActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    val state by stateLiveData.observeAsState(AnalyticsUiState())
                    AnalyticsScreen(state = state, actions = actions)
                }
            }
        }
    }
}

@Composable
fun AnalyticsScreen(
    state: AnalyticsUiState,
    actions: AnalyticsActions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 0: Header
        item(key = "header") {
            AnalyticsHeader(
                unitHeaderText = state.unitHeaderText.ifBlank {
                    stringResource(R.string.analytics_subtitle_default)
                }
            )
        }

        // 1: Weekly cross summary card
        item(key = "weekly_summary") {
            WeeklySummaryCard(
                state = state,
                onOpenDetail = actions::onOpenWeeklyDetail,
                onGoToMuscles = {
                    coroutineScope.launch { listState.animateScrollToItem(2) }
                },
                onGoToMeasurements = {
                    coroutineScope.launch {
                        val lastIndex = listState.layoutInfo.totalItemsCount - 1
                        if (lastIndex >= 0) {
                            listState.animateScrollToItem(lastIndex)
                        }
                    }
                }
            )
        }

        // 2: Muscle analysis card
        item(key = "muscle_analysis") {
            MuscleAnalysisCard(
                state = state,
                actions = actions
            )
        }

        // 3: Training progress header + period / export actions
        item(key = "training_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.analytics_training_section_title),
                    style = GymCoreTextStyles.SectionTitle.copy(fontSize = 13.sp),
                    color = colorScheme.onSurfaceVariant
                )
                TrainingActionsRow(
                    periodLabel = state.periodButtonLabel,
                    onTogglePeriod = actions::onTogglePeriod,
                    onExportReport = actions::onExportReport,
                    onShareStoryCard = actions::onShareStoryCard
                )
            }
        }

        // 4: Pro lock OR Volume + Exercise Progress
        if (state.isPeriodLocked) {
            item(key = "pro_lock") {
                ProAnalyticsLockCard(onUnlockPro = actions::onUnlockPro)
            }
        } else {
            item(key = "session_volume") {
                SessionVolumeCard(
                    title = state.sessionVolumeTitle,
                    hasData = state.hasSessionVolumeChartData,
                    revision = state.sessionVolumeRevision,
                    onBindChart = actions::bindSessionVolumeChart
                )
            }

            if (state.exerciseFilterChips.size > 2) {
                item(key = "exercise_filter_chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(items = state.exerciseFilterChips, key = { it.key }) { chip ->
                            AnalyticsPillChip(
                                label = chip.label,
                                selected = chip.selected,
                                onClick = { actions.onSelectExerciseFilter(chip.key) }
                            )
                        }
                    }
                }
            }

            if (state.exerciseProgressCards.isEmpty()) {
                item(key = "exercises_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surface,
                        border = BorderStroke(1.dp, accents.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.analytics_empty_exercises),
                            style = GymCoreTextStyles.BodyCompact,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 28.dp)
                        )
                    }
                }
            } else {
                items(
                    items = state.exerciseProgressCards,
                    key = { "exercise_${it.exerciseName}" }
                ) { card ->
                    ExerciseProgressCard(
                        card = card,
                        chartRevision = state.exerciseChartRevision,
                        onSharePr = { actions.onShareExercisePr(card.exerciseName) },
                        onDeleteLogs = { actions.onDeleteExerciseLogs(card.exerciseName) },
                        onEditSet = { setLogId, setNumber ->
                            actions.onEditSet(card.exerciseName, setLogId, setNumber)
                        },
                        onBindChart = { chart ->
                            actions.bindExerciseChart(card.exerciseName, chart)
                        }
                    )
                }
            }
        }

        // Session history card
        if (state.sessions.isNotEmpty()) {
            item(key = "session_history") {
                AnalyticsSessionHistoryCard(
                    sessions = state.sessions,
                    showToggle = state.showToggleSessions,
                    toggleLabel = state.toggleSessionsLabel,
                    onEditSession = actions::onEditPastSession,
                    onToggleAll = actions::onToggleAllSessions
                )
            }
        }

        // Body measurements card (always last so quick button scrolls cleanly)
        item(key = "body_measurements") {
            BodyMeasurementsCard(
                state = state,
                actions = actions
            )
        }
    }
}

@Composable
private fun AnalyticsHeader(unitHeaderText: String) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_gym_core_logo),
                contentDescription = stringResource(R.string.cd_logo),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.ic_nav_analytics),
                contentDescription = null,
                tint = accents.analytics,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.analytics_title),
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 23.sp),
                color = colorScheme.onBackground,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = unitHeaderText,
            style = GymCoreTextStyles.CaptionMuted.copy(
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium
            ),
            color = accents.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun WeeklySummaryCard(
    state: AnalyticsUiState,
    onOpenDetail: () -> Unit,
    onGoToMuscles: () -> Unit,
    onGoToMeasurements: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onOpenDetail,
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.weekly_summary_title),
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 15.5.sp),
                    color = accents.analytics,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                OutlinedButton(
                    onClick = onOpenDetail,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = accents.analytics
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = stringResource(R.string.weekly_summary_view_detail),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            if (state.weeklySessionsText.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.weeklySessionsText,
                    style = GymCoreTextStyles.BodyCompact.copy(
                        lineHeight = 18.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = colorScheme.onSurface
                )
            }

            if (state.weeklyMetrics.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.weeklyMetrics.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WeeklyMetricCell(
                                metric = pair[0],
                                modifier = Modifier.weight(1f)
                            )
                            if (pair.size > 1) {
                                WeeklyMetricCell(
                                    metric = pair[1],
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else if (state.weeklyNoWeightText.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.weeklyNoWeightText,
                    style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp),
                    color = colorScheme.onSurfaceVariant
                )
            }

            if (state.weeklyHighlightText.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                val highlightColor = when (state.weeklyHighlightTone) {
                    1 -> accents.positiveGain
                    2 -> accents.pro
                    3 -> accents.textMuted
                    else -> colorScheme.onSurfaceVariant
                }
                Text(
                    text = state.weeklyHighlightText,
                    style = GymCoreTextStyles.CaptionMuted.copy(
                        lineHeight = 16.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = highlightColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onGoToMuscles,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.weekly_summary_open_muscles),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onGoToMeasurements,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accents.analytics),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = accents.analytics
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.weekly_summary_open_measurements),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyMetricCell(
    metric: WeeklyMetricUi,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Column(modifier = modifier.padding(top = 4.dp)) {
        Text(
            text = metric.label,
            style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.5.sp),
            color = accents.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = metric.value,
            style = GymCoreTextStyles.TabularMetric.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            ),
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)
    }
}

@Composable
private fun MuscleAnalysisCard(
    state: AnalyticsUiState,
    actions: AnalyticsActions
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.muscle_analysis_title),
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 17.sp),
                color = colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.muscle_effective_sets_subtitle),
                style = GymCoreTextStyles.CaptionMuted.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = accents.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Leyenda ligera sin cajas anidadas
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MuscleLegendDotItem(
                    dotColor = accents.nutrition,
                    label = stringResource(R.string.muscle_rule_primary_label),
                    value = "1.0"
                )
                MuscleLegendDotItem(
                    dotColor = accents.secondaryOrange,
                    label = stringResource(R.string.muscle_rule_secondary_label),
                    value = "0.5"
                )
                MuscleLegendDotItem(
                    dotColor = accents.textMuted,
                    label = stringResource(R.string.muscle_rule_warmup_label),
                    value = "0",
                    mutedValue = true
                )
            }

            if (state.muscleRangeChips.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.muscleRangeChips.forEach { chip ->
                        Surface(
                            onClick = { actions.onSelectMuscleRange(chip.key) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (chip.selected) accents.analytics else colorScheme.surfaceVariant,
                            border = if (chip.selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = chip.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (chip.selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (chip.selected) colorScheme.onTertiary else colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Selector Mapa / Radar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeTogglePill(
                    label = stringResource(R.string.muscle_view_mode_map),
                    selected = !state.showRadarMode,
                    onClick = { actions.onSelectMuscleMode(false) },
                    modifier = Modifier.weight(1f)
                )
                ModeTogglePill(
                    label = stringResource(R.string.muscle_view_mode_radar),
                    selected = state.showRadarMode,
                    onClick = { actions.onSelectMuscleMode(true) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (!state.showRadarMode) {
                AndroidView(
                    factory = { ctx ->
                        BodyMuscleMapView(ctx).apply {
                            setOnMuscleSelectedListener { group ->
                                actions.onSelectMuscleGroup(group.name)
                            }
                        }
                    },
                    update = { mapView ->
                        @Suppress("UNUSED_EXPRESSION")
                        state.muscleRevision
                        actions.bindMuscleMap(mapView)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(248.dp)
                )

                TextButton(
                    onClick = actions::onExpandMuscleMap,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(34.dp)
                ) {
                    Text(
                        text = stringResource(R.string.muscle_expand_map_btn),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = accents.analytics
                    )
                }
            } else {
                AndroidView(
                    factory = { ctx -> RadarChart(ctx) },
                    update = { radarChart ->
                        @Suppress("UNUSED_EXPRESSION")
                        state.muscleRevision
                        actions.bindMuscleRadar(radarChart)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(268.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accents.textMuted)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.muscle_radar_prev_period),
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accents.analytics)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.muscle_radar_curr_period),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }
            }

            if (!state.hasMuscleData) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.muscle_analysis_empty),
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        ),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = actions::onMuscleEmptyGoWorkout) {
                            Text(
                                text = stringResource(R.string.muscle_empty_go_workout),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = accents.analytics
                            )
                        }
                        if (state.showMuscleAllRangeAction) {
                            TextButton(onClick = actions::onMuscleEmptyShowAll) {
                                Text(
                                    text = stringResource(R.string.muscle_empty_show_all),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.muscleRows.forEach { row ->
                        MuscleRankedRow(
                            row = row,
                            onClick = { actions.onSelectMuscleGroup(row.groupKey) }
                        )
                    }
                }
            }

            if (state.unmappedExercises.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.muscle_analysis_unmapped_hint),
                            style = GymCoreTextStyles.CaptionMuted.copy(lineHeight = 16.sp),
                            color = colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items = state.unmappedExercises, key = { it }) { exName ->
                                OutlinedButton(
                                    onClick = { actions.onAssignUnmappedExercise(exName) },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, accents.analytics),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colorScheme.surface,
                                        contentColor = accents.analytics
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text(
                                        text = exName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MuscleLegendDotItem(
    dotColor: Color,
    label: String,
    value: String,
    mutedValue: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = value,
            style = GymCoreTextStyles.TabularMetric.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (mutedValue) accents.textMuted else colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun ModeTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accents.analytics else colorScheme.surfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier.height(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colorScheme.onTertiary else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MuscleRankedRow(
    row: MuscleRowUi,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val tierColor = when (row.tierType) {
        0 -> accents.nutrition
        1 -> accents.secondaryOrange
        else -> accents.textMuted
    }
    val barColor = when (row.tierType) {
        0 -> accents.nutrition
        1 -> accents.secondaryOrange
        else -> accents.analytics
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(barColor.copy(alpha = 0.16f))
            ) {
                Text(
                    text = row.initial,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = barColor
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = row.setsPercentText,
                    style = GymCoreTextStyles.CaptionMuted.copy(
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = tierColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = row.tierLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = tierColor,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { row.progress.coerceIn(0f, 1f) },
            color = barColor,
            trackColor = accents.borderSubtle,
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp))
        )
    }
}

@Composable
private fun TrainingActionsRow(
    periodLabel: String,
    onTogglePeriod: () -> Unit,
    onExportReport: () -> Unit,
    onShareStoryCard: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val storyCd = stringResource(R.string.story_card_share_btn_cd)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onTogglePeriod,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
        ) {
            Text(
                text = periodLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        OutlinedButton(
            onClick = onExportReport,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.height(44.dp)
        ) {
            Text(
                text = stringResource(R.string.analytics_export_report_btn),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        OutlinedButton(
            onClick = onShareStoryCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, accents.analytics),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = accents.analytics
            ),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .size(44.dp)
                .semantics { contentDescription = storyCd }
        ) {
            Text(
                text = "9:16",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ProAnalyticsLockCard(onUnlockPro: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.analytics_pro_lock_title),
                style = GymCoreTextStyles.CardTitle,
                color = accents.analytics
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.analytics_pro_lock_desc),
                style = GymCoreTextStyles.BodyCompact.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onUnlockPro,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.workout,
                    contentColor = colorScheme.onSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text(
                    text = stringResource(R.string.analytics_pro_lock_cta),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun SessionVolumeCard(
    title: String,
    hasData: Boolean,
    revision: Int,
    onBindChart: (BarChart) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Column(modifier = Modifier.fillMaxWidth()) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = GymCoreTextStyles.SectionTitle,
                color = accents.analytics,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, accents.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (!hasData) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .padding(horizontal = 20.dp)
                ) {
                    Text(
                        text = stringResource(R.string.analytics_chart_no_data),
                        style = GymCoreTextStyles.BodyCompact.copy(lineHeight = 19.sp),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                AndroidView(
                    factory = { ctx -> BarChart(ctx) },
                    update = { chart ->
                        @Suppress("UNUSED_EXPRESSION")
                        revision
                        onBindChart(chart)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun ExerciseProgressCard(
    card: ExerciseProgressCardUi,
    chartRevision: Int,
    onSharePr: () -> Unit,
    onDeleteLogs: () -> Unit,
    onEditSet: (Long, Int) -> Unit,
    onBindChart: (LineChart) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val shareCd = stringResource(R.string.cd_share_pr, card.exerciseName)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = card.exerciseName,
                    style = GymCoreTextStyles.CardTitle,
                    color = accents.analytics,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )

                Surface(
                    onClick = onSharePr,
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(32.dp)
                        .semantics { contentDescription = shareCd }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            tint = accents.pro,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedButton(
                    onClick = onDeleteLogs,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = accents.negativeDrop
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = stringResource(R.string.analytics_delete_logs_btn),
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }

            if (card.dateRangeText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = card.dateRangeText,
                    style = GymCoreTextStyles.CaptionMuted.copy(
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (card.badgesText.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = card.badgesText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.positiveGain,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = card.chartTitle,
                style = GymCoreTextStyles.CaptionMuted,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))

            if (!card.hasChartData) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.analytics_chart_no_data),
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        ),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                AndroidView(
                    factory = { ctx -> LineChart(ctx) },
                    update = { chart ->
                        @Suppress("UNUSED_EXPRESSION")
                        chartRevision
                        onBindChart(chart)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                )
            }

            HorizontalDivider(
                color = accents.borderSubtle,
                thickness = 1.dp,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            // Header de tabla de series
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.col_set),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(0.6f)
                )
                Text(
                    text = stringResource(R.string.analytics_col_previous),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1.2f)
                )
                Text(
                    text = stringResource(R.string.analytics_col_current),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1.4f)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            card.sets.forEach { row ->
                val rowModifier = if (row.setLogId != null) {
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onEditSet(row.setLogId, row.setNumber) }
                        .padding(vertical = 5.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                }

                Row(
                    modifier = rowModifier,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.setNumber.toString(),
                        style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.sp),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.6f)
                    )
                    Text(
                        text = row.previousText,
                        style = GymCoreTextStyles.TabularMetric.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1.2f)
                    )
                    Text(
                        text = row.currentText,
                        style = GymCoreTextStyles.TabularMetric.copy(
                            fontSize = 12.sp,
                            fontWeight = if (row.improved) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (row.improved) accents.positiveGain else colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyticsSessionHistoryCard(
    sessions: List<AnalyticsSessionRowUi>,
    showToggle: Boolean,
    toggleLabel: String,
    onEditSession: (Long) -> Unit,
    onToggleAll: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.analytics_sessions_history_title),
                style = GymCoreTextStyles.CardTitle,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.analytics_sessions_history_subtitle),
                style = GymCoreTextStyles.CaptionMuted.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                ),
                color = colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sessions.forEach { session ->
                    Surface(
                        onClick = { onEditSession(session.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.name,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = session.metaText,
                                    style = GymCoreTextStyles.CaptionMuted.copy(
                                        fontSize = 11.5.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { onEditSession(session.id) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, accents.analytics),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = colorScheme.surface,
                                    contentColor = accents.analytics
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_edit),
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (showToggle && toggleLabel.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onToggleAll,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                ) {
                    Text(
                        text = toggleLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun BodyMeasurementsCard(
    state: AnalyticsUiState,
    actions: AnalyticsActions
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.body_measurements_title),
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 17.sp),
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = actions::onToggleLengthUnit,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accents.analytics),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = accents.analytics
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .widthIn(min = 48.dp)
                ) {
                    Text(
                        text = state.lengthUnitLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.body_measurements_subtitle),
                style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = actions::onAddBodyMeasurement,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.workout,
                    contentColor = colorScheme.onSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text(
                    text = stringResource(R.string.body_measurements_add_btn),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (!state.hasBodyMeasurements) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.body_measurements_empty),
                        style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp, lineHeight = 18.sp),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                // KPI grid 2x2
                if (state.bodyKpis.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.bodyKpis.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { kpi ->
                                    val kpiColor = when (kpi.accentType) {
                                        1 -> accents.analytics
                                        2 -> accents.nutrition
                                        3 -> accents.pro
                                        else -> colorScheme.onSurface
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colorScheme.surfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = kpi.label,
                                                fontSize = 11.sp,
                                                color = accents.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Text(
                                                text = kpi.value,
                                                style = GymCoreTextStyles.TabularMetric.copy(
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = kpiColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Chips de periodo
                if (state.bodyRangeChips.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(items = state.bodyRangeChips, key = { it.key }) { chip ->
                            AnalyticsPillChip(
                                label = chip.label,
                                selected = chip.selected,
                                onClick = { actions.onSelectBodyRange(chip.key) }
                            )
                        }
                    }
                }

                // Chips de métrica
                if (state.bodyMetricChips.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(items = state.bodyMetricChips, key = { it.key }) { chip ->
                            AnalyticsPillChip(
                                label = chip.label,
                                selected = chip.selected,
                                onClick = { actions.onSelectBodyMetric(chip.key) }
                            )
                        }
                    }
                }

                if (state.bodyChartMetaBanner.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.bodyChartMetaBanner,
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (state.hasBodyChartData) {
                    AndroidView(
                        factory = { ctx -> LineChart(ctx) },
                        update = { chart ->
                            @Suppress("UNUSED_EXPRESSION")
                            state.bodyChartRevision
                            actions.bindBodyMeasurementChart(chart)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.body_measurements_chart_empty),
                            style = GymCoreTextStyles.CaptionMuted.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            ),
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                if (state.bodyHistoryRows.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.body_measurements_history_header),
                        style = GymCoreTextStyles.SectionTitle.copy(fontSize = 13.sp),
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.bodyHistoryRows.forEach { entry ->
                            Surface(
                                onClick = { actions.onOpenBodyMeasurementDetail(entry.id) },
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.dateText,
                                            style = GymCoreTextStyles.TabularMetric.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = stringResource(R.string.body_measurements_view_detail),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accents.analytics
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        BodyHistoryCell(
                                            label = stringResource(R.string.body_measurements_metric_weight),
                                            value = entry.weightText,
                                            alignment = Alignment.Start,
                                            modifier = Modifier.weight(1f)
                                        )
                                        BodyHistoryCell(
                                            label = stringResource(R.string.body_measurements_metric_waist),
                                            value = entry.waistText,
                                            alignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.weight(1f)
                                        )
                                        BodyHistoryCell(
                                            label = stringResource(R.string.body_measurements_kpi_body_fat),
                                            value = entry.bodyFatText,
                                            alignment = Alignment.End,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.showToggleBodyHistory && state.toggleBodyHistoryLabel.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = actions::onToggleAllBodyHistory,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = colorScheme.surfaceVariant,
                                contentColor = colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                        ) {
                            Text(
                                text = state.toggleBodyHistoryLabel,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BodyHistoryCell(
    label: String,
    value: String,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Column(horizontalAlignment = alignment, modifier = modifier) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = accents.textMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = GymCoreTextStyles.TabularMetric.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            ),
            color = colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun AnalyticsPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accents.analytics else colorScheme.surfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.height(34.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) colorScheme.onTertiary else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

private val PreviewAnalyticsState = AnalyticsUiState(
    unitHeaderText = "Unidad activa: KG",
    weeklySessionsText = "4 entrenamientos completados esta semana",
    weeklyMetrics = listOf(
        WeeklyMetricUi("Peso actual", "74.8 kg"),
        WeeklyMetricUi("Prom. 7d", "75.1 kg"),
        WeeklyMetricUi("Cintura", "80.5 cm"),
        WeeklyMetricUi("Volumen 7d", "18420 kg")
    ),
    weeklyHighlightText = "Tu cintura bajó 1.0 cm y tu Press de banca subió 2.5 kg.",
    weeklyHighlightTone = 1,
    muscleRangeChips = listOf(
        AnalyticsChipUi("DAYS_7", "7D", false),
        AnalyticsChipUi("DAYS_30", "30D", true),
        AnalyticsChipUi("MONTHS_3", "3M", false),
        AnalyticsChipUi("ALL", "Todo", false)
    ),
    showRadarMode = false,
    hasMuscleData = true,
    muscleRows = listOf(
        MuscleRowUi("CHEST", "P", "Pecho", "14.0 series · 28%", "Primario", 0, 1.0f),
        MuscleRowUi("LATS", "E", "Espalda alta / Dorsales", "10.5 series · 21%", "Secundario", 1, 0.75f),
        MuscleRowUi("QUADS", "C", "Cuádriceps", "6.0 series · 12%", "Bajo", 2, 0.43f)
    ),
    periodButtonLabel = "Periodo: Semana  ↻",
    isPeriodLocked = false,
    sessionVolumeTitle = "Volumen por sesión (kg)",
    hasSessionVolumeChartData = false,
    exerciseProgressCards = listOf(
        ExerciseProgressCardUi(
            exerciseName = "Press de banca plano",
            dateRangeText = "16 dic  →  23 dic",
            badgesText = "Mayor peso   Mayor volumen",
            chartTitle = "Peso máximo y 1RM estimado (kg)",
            hasChartData = false,
            sets = listOf(
                ExerciseSetRowUi(1, 1L, "80.0 kg × 8", "82.5 kg × 8", true),
                ExerciseSetRowUi(2, 2L, "80.0 kg × 7", "82.5 kg × 7", true)
            )
        )
    ),
    sessions = listOf(
        AnalyticsSessionRowUi(1L, "Torso Fuerza A", "23 dic 2026 · 19:00 · 54m")
    ),
    lengthUnitLabel = "cm",
    hasBodyMeasurements = true,
    bodyKpis = listOf(
        BodyKpiUi("Peso actual", "74.8 kg", 0),
        BodyKpiUi("Prom. 7d", "75.1 kg", 1),
        BodyKpiUi("Cintura", "80.5 cm", 2),
        BodyKpiUi("% Grasa", "15.2 %", 3)
    ),
    bodyRangeChips = listOf(
        AnalyticsChipUi("DAYS_7", "7D", false),
        AnalyticsChipUi("DAYS_30", "30D", true),
        AnalyticsChipUi("MONTHS_3", "3M", false)
    ),
    bodyMetricChips = listOf(
        AnalyticsChipUi("WEIGHT", "Peso", true),
        AnalyticsChipUi("WAIST", "Cintura", false),
        AnalyticsChipUi("BODY_FAT", "% Grasa", false)
    ),
    hasBodyChartData = false,
    bodyHistoryRows = listOf(
        BodyHistoryRowUi(1L, "23 dic 2026 · 07:30", "74.8 kg", "80.5 cm", "15.2 %")
    )
)

private val NoOpAnalyticsActions = object : AnalyticsActions {
    override fun onOpenWeeklyDetail() = Unit
    override fun onSelectMuscleRange(rangeName: String) = Unit
    override fun onSelectMuscleMode(showRadar: Boolean) = Unit
    override fun onExpandMuscleMap() = Unit
    override fun onSelectMuscleGroup(groupKey: String) = Unit
    override fun onMuscleEmptyGoWorkout() = Unit
    override fun onMuscleEmptyShowAll() = Unit
    override fun onAssignUnmappedExercise(exerciseName: String) = Unit
    override fun onTogglePeriod() = Unit
    override fun onExportReport() = Unit
    override fun onShareStoryCard() = Unit
    override fun onUnlockPro() = Unit
    override fun onSelectExerciseFilter(exerciseKey: String) = Unit
    override fun onShareExercisePr(exerciseName: String) = Unit
    override fun onDeleteExerciseLogs(exerciseName: String) = Unit
    override fun onEditSet(exerciseName: String, setLogId: Long, setNumber: Int) = Unit
    override fun onEditPastSession(sessionId: Long) = Unit
    override fun onToggleAllSessions() = Unit
    override fun onToggleLengthUnit() = Unit
    override fun onAddBodyMeasurement() = Unit
    override fun onSelectBodyRange(rangeName: String) = Unit
    override fun onSelectBodyMetric(metricName: String) = Unit
    override fun onOpenBodyMeasurementDetail(recordId: Long) = Unit
    override fun onToggleAllBodyHistory() = Unit
    override fun bindMuscleMap(view: BodyMuscleMapView) = Unit
    override fun bindMuscleRadar(chart: RadarChart) = Unit
    override fun bindSessionVolumeChart(chart: BarChart) = Unit
    override fun bindExerciseChart(exerciseName: String, chart: LineChart) = Unit
    override fun bindBodyMeasurementChart(chart: LineChart) = Unit
}

@Preview(name = "Analytics Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun AnalyticsScreenLightPreview() {
    GymCoreTheme(darkTheme = false) {
        AnalyticsScreen(state = PreviewAnalyticsState, actions = NoOpAnalyticsActions)
    }
}

@Preview(name = "Analytics Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AnalyticsScreenDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        AnalyticsScreen(state = PreviewAnalyticsState, actions = NoOpAnalyticsActions)
    }
}
