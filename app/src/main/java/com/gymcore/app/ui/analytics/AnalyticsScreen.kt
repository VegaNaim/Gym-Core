package com.gymcore.app.ui.analytics

import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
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
import com.gymcore.app.ui.components.GymOverflowMenu
import com.gymcore.app.ui.components.GymOverflowMenuItem
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.components.rememberHapticActions
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.theme.SectionTextSelectionScope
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
    val selected: Boolean,
    val secondaryLabel: String? = null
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
    val weightUnitLabel: String = "kg",
    // Unified accumulated period bar
    val unifiedPeriodChips: List<AnalyticsChipUi> = emptyList(),
    // Weekly summary (dynamic per selected period)
    val weeklyTitleText: String = "",
    val weeklySessionsText: String = "",
    val weeklyMetrics: List<WeeklyMetricUi> = emptyList(),
    val weeklyNoWeightText: String = "",
    val weeklyHighlightText: String = "",
    val weeklyHighlightTone: Int = 0, // 0 = default, 1 = positive, 2 = pro, 3 = muted
    val weeklyMissingItems: List<String> = emptyList(),
    // Muscle analysis
    val selectedSilhouetteKey: String = "MALE",
    val showRadarMode: Boolean = false,
    val hasMuscleData: Boolean = false,
    val showMuscleAllRangeAction: Boolean = false,
    val muscleRows: List<MuscleRowUi> = emptyList(),
    val unmappedExercises: List<String> = emptyList(),
    val muscleRevision: Int = 0,
    // Training progress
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
    fun onToggleWeightUnit()
    fun onSelectUnifiedPeriod(periodKey: String)
    fun onSelectSilhouette(silhouetteKey: String)
    fun onSelectMuscleMode(showRadar: Boolean)
    fun onExpandMuscleMap()
    fun onSelectMuscleGroup(groupKey: String)
    fun onMuscleEmptyGoWorkout()
    fun onMuscleEmptyShowAll()
    fun onAssignUnmappedExercise(exerciseName: String)
    fun onExportReport()
    fun onShareStoryCard()
    fun onUnlockPro()
    fun onSelectExerciseFilter(exerciseKey: String)
    fun onShareExercisePr(exerciseName: String)
    fun onDeleteExerciseLogs(exerciseName: String)
    fun onEditSet(exerciseName: String, setLogId: Long, setNumber: Int)
    fun onOpenSessionDetail(sessionId: Long)
    fun onSharePastSession(sessionId: Long)
    fun onEditPastSession(sessionId: Long)
    fun onToggleAllSessions()
    fun onToggleLengthUnit()
    fun onAddBodyMeasurement()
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
                GymCoreTheme(accentSelector = { it.analytics }) {
                    val state by stateLiveData.observeAsState(AnalyticsUiState())
                    val hapticActions = rememberHapticActions(actions)
                    AnalyticsScreen(state = state, actions = hapticActions)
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
    val haptics = rememberGymHaptics()

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 0: Single unified minimalist segmented period bar (drives muscles, charts & measurements)
        if (state.unifiedPeriodChips.isNotEmpty()) {
            item(key = "unified_period_bar") {
                MinimalSegmentedBar(
                    options = state.unifiedPeriodChips,
                    onSelect = actions::onSelectUnifiedPeriod,
                    heightDp = 50,
                    stackedTwoLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 1: Weekly cross summary card (starts cleanly without page header)
        item(key = "weekly_summary") {
            WeeklySummaryCard(
                state = state,
                onOpenDetail = haptics.wrap(actions::onOpenWeeklyDetail),
                onToggleWeightUnit = actions::onToggleWeightUnit,
                onGoToMuscles = {
                    haptics.click()
                    coroutineScope.launch { listState.animateScrollToItem(2) }
                },
                onGoToMeasurements = {
                    haptics.click()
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

        // 3: Training progress header + weight unit toggle + export/story actions
        item(key = "training_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.analytics_training_section_title),
                        style = GymCoreTextStyles.SectionTitle.copy(fontSize = 13.sp),
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsWeightUnitPill(
                        unitLabel = state.weightUnitLabel,
                        onClick = actions::onToggleWeightUnit
                    )
                }
                TrainingActionsRow(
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
                        contentPadding = PaddingValues(start = 2.dp, end = 16.dp),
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
                    Text(
                        text = stringResource(R.string.analytics_empty_exercises),
                        style = GymCoreTextStyles.BodyCompact,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp)
                    )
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
                    onOpenSessionDetail = actions::onOpenSessionDetail,
                    onShareSession = actions::onSharePastSession,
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
private fun AnalyticsWeightUnitPill(
    unitLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val toggleCd = stringResource(R.string.cd_toggle_weight_unit)
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accents.analytics),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colorScheme.surfaceVariant,
            contentColor = accents.analytics
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = modifier
            .height(32.dp)
            .widthIn(min = 44.dp)
            .semantics { contentDescription = toggleCd }
    ) {
        Text(
            text = unitLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun WeeklySummaryCard(
    state: AnalyticsUiState,
    onOpenDetail: () -> Unit,
    onToggleWeightUnit: () -> Unit,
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
            // Full title on its own top line (never truncated as "Resumen de últimos 7 ...")
            Text(
                text = state.weeklyTitleText.ifBlank { stringResource(R.string.weekly_summary_title) },
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 16.sp, lineHeight = 21.sp),
                color = accents.analytics,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Second row: sessions count on the left + compact kg/lb & Ver detalle buttons on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = state.weeklySessionsText,
                    style = GymCoreTextStyles.BodyCompact.copy(
                        lineHeight = 18.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                AnalyticsWeightUnitPill(
                    unitLabel = state.weightUnitLabel,
                    onClick = onToggleWeightUnit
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
            style = GymCoreTextStyles.CaptionMuted.copy(
                fontSize = 11.5.sp,
                lineHeight = 14.sp
            ),
            color = accents.textMuted,
            maxLines = 2,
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

            Spacer(modifier = Modifier.height(12.dp))

            // Selector minimalista Mapa | Radar
            val modeOptions = listOf(
                AnalyticsChipUi("MAP", stringResource(R.string.muscle_view_mode_map), !state.showRadarMode),
                AnalyticsChipUi("RADAR", stringResource(R.string.muscle_view_mode_radar), state.showRadarMode)
            )
            MinimalSegmentedBar(
                options = modeOptions,
                onSelect = { key -> actions.onSelectMuscleMode(key == "RADAR") },
                heightDp = 36,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (!state.showRadarMode) {
                val silhouetteOptions = listOf(
                    AnalyticsChipUi(
                        "MALE",
                        stringResource(R.string.muscle_map_silhouette_male),
                        state.selectedSilhouetteKey != "FEMALE"
                    ),
                    AnalyticsChipUi(
                        "FEMALE",
                        stringResource(R.string.muscle_map_silhouette_female),
                        state.selectedSilhouetteKey == "FEMALE"
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MinimalSegmentedBar(
                        options = silhouetteOptions,
                        onSelect = actions::onSelectSilhouette,
                        heightDp = 32,
                        modifier = Modifier.width(168.dp)
                    )
                    TextButton(
                        onClick = actions::onExpandMuscleMap,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.muscle_expand_map_btn),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = accents.analytics
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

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
                        @Suppress("UNUSED_EXPRESSION")
                        state.selectedSilhouetteKey
                        actions.bindMuscleMap(mapView)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                )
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
                        .height(292.dp)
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
                            contentPadding = PaddingValues(start = 2.dp, end = 16.dp),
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
private fun MinimalSegmentedBar(
    options: List<AnalyticsChipUi>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    heightDp: Int = 40,
    stackedTwoLine: Boolean = false
) {
    if (options.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()
    val isDark = colorScheme.background.luminance() < 0.5f
    val trackBg = if (isDark) Color(0xFF121214) else Color(0xFFF2F2F7)
    val selectedIndex = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    val outerRadius = if (heightDp >= 38) 14.dp else 11.dp
    val innerRadius = if (heightDp >= 38) 11.dp else 8.5.dp

    Surface(
        shape = RoundedCornerShape(outerRadius),
        color = trackBg,
        border = BorderStroke(0.5.dp, accents.borderSubtle.copy(alpha = 0.55f)),
        modifier = modifier.height(heightDp.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val segmentWidth = maxWidth / options.size
            val indicatorOffset by animateDpAsState(
                targetValue = segmentWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "segmentedIndicatorOffset"
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(innerRadius))
                    .background(accents.analytics)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                options.forEach { option ->
                    val textColor by animateColorAsState(
                        targetValue = if (option.selected) colorScheme.onTertiary else colorScheme.onSurfaceVariant,
                        label = "segmentedTextColor"
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(innerRadius))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) {
                                haptics.tick()
                                onSelect(option.key)
                            }
                    ) {
                        if (stackedTwoLine && !option.secondaryLabel.isNullOrBlank()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = option.label,
                                    style = GymCoreTextStyles.TabularMetric.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = if (option.selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = textColor,
                                    maxLines = 1
                                )
                                Text(
                                    text = option.secondaryLabel,
                                    fontSize = 10.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = if (option.selected) FontWeight.Medium else FontWeight.Normal,
                                    color = textColor.copy(alpha = if (option.selected) 0.92f else 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = option.label,
                                style = GymCoreTextStyles.TabularMetric.copy(
                                    fontSize = if (stackedTwoLine) 13.sp else if (heightDp >= 38) 12.5.sp else 11.5.sp,
                                    fontWeight = if (option.selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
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
    onExportReport: () -> Unit,
    onShareStoryCard: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()
    val storyCd = stringResource(R.string.story_card_share_btn_cd)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = haptics.wrap(onExportReport),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
        ) {
            Text(
                text = stringResource(R.string.analytics_export_report_btn),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis
            )
        }

        OutlinedButton(
            onClick = haptics.wrap(onShareStoryCard),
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
            Icon(
                painter = painterResource(R.drawable.ic_share),
                contentDescription = storyCd,
                tint = accents.analytics,
                modifier = Modifier.size(18.dp)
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
                    containerColor = accents.analytics,
                    contentColor = colorScheme.onTertiary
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
        if (!hasData) {
            Text(
                text = stringResource(R.string.analytics_chart_no_data),
                style = GymCoreTextStyles.BodyCompact.copy(lineHeight = 19.sp),
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp)
            )
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surface,
                border = BorderStroke(1.dp, accents.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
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
    val hasEditableSets = card.sets.any { it.setLogId != null }
    val cardMenuItems = listOf(
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_share_pr),
            onClick = onSharePr
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.common_delete),
            isDestructive = true,
            onClick = onDeleteLogs
        )
    )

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
                        .padding(end = 4.dp)
                )

                GymOverflowMenu(items = cardMenuItems)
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
                        .padding(horizontal = 16.dp, vertical = 24.dp)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                if (hasEditableSets) {
                    Spacer(modifier = Modifier.width(40.dp))
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val editSetLabel = stringResource(R.string.common_edit)
            card.sets.forEach { row ->
                val rowModifier = if (row.setLogId != null) {
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onEditSet(row.setLogId, row.setNumber) }
                        .padding(vertical = 2.dp)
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
                    if (row.setLogId != null) {
                        GymOverflowMenu(
                            items = listOf(
                                GymOverflowMenuItem(
                                    label = editSetLabel,
                                    onClick = { onEditSet(row.setLogId, row.setNumber) }
                                )
                            )
                        )
                    } else if (hasEditableSets) {
                        Spacer(modifier = Modifier.width(40.dp))
                    }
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
    onOpenSessionDetail: (Long) -> Unit,
    onShareSession: (Long) -> Unit,
    onEditSession: (Long) -> Unit,
    onToggleAll: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()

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

            val shareSessionLabel = stringResource(R.string.cd_share)
            val editSessionLabel = stringResource(R.string.common_edit)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sessions.forEach { session ->
                    Surface(
                        onClick = {
                            haptics.click()
                            onOpenSessionDetail(session.id)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.name,
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = session.metaText,
                                    style = GymCoreTextStyles.CaptionMuted.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            GymOverflowMenu(
                                items = listOf(
                                    GymOverflowMenuItem(
                                        label = shareSessionLabel,
                                        onClick = { onShareSession(session.id) }
                                    ),
                                    GymOverflowMenuItem(
                                        label = editSessionLabel,
                                        onClick = { onEditSession(session.id) }
                                    )
                                )
                            )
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.body_measurements_title),
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 17.sp),
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                val toggleWeightCd = stringResource(R.string.cd_toggle_weight_unit)
                OutlinedButton(
                    onClick = actions::onToggleWeightUnit,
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
                        .semantics { contentDescription = toggleWeightCd }
                ) {
                    Text(
                        text = state.weightUnitLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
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
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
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
                    containerColor = accents.analytics,
                    contentColor = colorScheme.onTertiary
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
                Text(
                    text = stringResource(R.string.body_measurements_empty),
                    style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 18.dp)
                )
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

                // Chips de métrica (el periodo acumulado se sincroniza desde la barra unificada superior)
                if (state.bodyMetricChips.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    LazyRow(
                        contentPadding = PaddingValues(start = 2.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    Text(
                        text = stringResource(R.string.body_measurements_chart_empty),
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        ),
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 20.dp)
                    )
                }

                if (state.bodyHistoryRows.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.body_measurements_history_header),
                        style = GymCoreTextStyles.SectionTitle.copy(fontSize = 13.sp),
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val editRecordLabel = stringResource(R.string.common_edit)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.bodyHistoryRows.forEach { entry ->
                            Surface(
                                onClick = { actions.onOpenBodyMeasurementDetail(entry.id) },
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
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
                                        GymOverflowMenu(
                                            items = listOf(
                                                GymOverflowMenuItem(
                                                    label = editRecordLabel,
                                                    onClick = { actions.onOpenBodyMeasurementDetail(entry.id) }
                                                )
                                            )
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 6.dp)
                                    ) {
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
    unifiedPeriodChips = listOf(
        AnalyticsChipUi("DAYS_7", "7", true, "Días"),
        AnalyticsChipUi("DAYS_30", "30", false, "Días"),
        AnalyticsChipUi("MONTHS_3", "3", false, "Meses"),
        AnalyticsChipUi("YEAR_1", "1", false, "Año"),
        AnalyticsChipUi("ALL", "Todo", false)
    ),
    weeklySessionsText = "4 entrenamientos",
    weeklyMetrics = listOf(
        WeeklyMetricUi("Peso actual", "74.8 kg"),
        WeeklyMetricUi("Prom. 7 días", "75.1 kg"),
        WeeklyMetricUi("Cintura", "80.5 cm"),
        WeeklyMetricUi("Volumen 7 días", "18420 kg")
    ),
    weeklyHighlightText = "Tu cintura bajó 1.0 cm y tu Press de banca subió 2.5 kg.",
    weeklyHighlightTone = 1,
    selectedSilhouetteKey = "MALE",
    showRadarMode = false,
    hasMuscleData = true,
    muscleRows = listOf(
        MuscleRowUi("CHEST", "P", "Pecho", "14.0 series · 28%", "Primario", 0, 1.0f),
        MuscleRowUi("LATS", "E", "Espalda alta / Dorsales", "10.5 series · 21%", "Secundario", 1, 0.75f),
        MuscleRowUi("QUADS", "C", "Cuádriceps", "6.0 series · 12%", "Bajo", 2, 0.43f)
    ),
    isPeriodLocked = false,
    sessionVolumeTitle = "Volumen por sesión (kg)",
    hasSessionVolumeChartData = false,
    exerciseProgressCards = listOf(
        ExerciseProgressCardUi(
            exerciseName = "Press de banca plano",
            dateRangeText = "16 diciembre  →  23 diciembre",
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
        AnalyticsSessionRowUi(1L, "Torso Fuerza A", "23 diciembre 2026 · 19:00 · 54 minutos")
    ),
    lengthUnitLabel = "cm",
    hasBodyMeasurements = true,
    bodyKpis = listOf(
        BodyKpiUi("Peso actual", "74.8 kg", 0),
        BodyKpiUi("Prom. 7d", "75.1 kg", 1),
        BodyKpiUi("Cintura", "80.5 cm", 2),
        BodyKpiUi("% Grasa", "15.2 %", 3)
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
    override fun onToggleWeightUnit() = Unit
    override fun onSelectUnifiedPeriod(periodKey: String) = Unit
    override fun onSelectSilhouette(silhouetteKey: String) = Unit
    override fun onSelectMuscleMode(showRadar: Boolean) = Unit
    override fun onExpandMuscleMap() = Unit
    override fun onSelectMuscleGroup(groupKey: String) = Unit
    override fun onMuscleEmptyGoWorkout() = Unit
    override fun onMuscleEmptyShowAll() = Unit
    override fun onAssignUnmappedExercise(exerciseName: String) = Unit
    override fun onExportReport() = Unit
    override fun onShareStoryCard() = Unit
    override fun onUnlockPro() = Unit
    override fun onSelectExerciseFilter(exerciseKey: String) = Unit
    override fun onShareExercisePr(exerciseName: String) = Unit
    override fun onDeleteExerciseLogs(exerciseName: String) = Unit
    override fun onEditSet(exerciseName: String, setLogId: Long, setNumber: Int) = Unit
    override fun onOpenSessionDetail(sessionId: Long) = Unit
    override fun onSharePastSession(sessionId: Long) = Unit
    override fun onEditPastSession(sessionId: Long) = Unit
    override fun onToggleAllSessions() = Unit
    override fun onToggleLengthUnit() = Unit
    override fun onAddBodyMeasurement() = Unit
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
