package com.gymcore.app.ui.analytics

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LiveData
import com.gymcore.app.R
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

data class MuscleExerciseItemUi(
    val name: String,
    val isPrimary: Boolean,
    val metaText: String
)

data class MuscleDetailUiState(
    val muscleTitle: String = "",
    val periodSubtitle: String = "",
    val totalSetsText: String = "0",
    val primarySetsText: String = "0",
    val secondarySetsText: String = "0",
    val hasData: Boolean = false,
    val hasEvolutionChart: Boolean = false,
    val selectedExerciseName: String? = null,
    val exercises: List<MuscleExerciseItemUi> = emptyList()
)

interface MuscleDetailActions {
    fun onSelectExercise(exerciseName: String) {}
    fun onClearExerciseSelection() {}
    fun onClose()
}

fun interface MuscleChartViewFactory {
    fun create(context: Context): View
}

object MuscleDetailComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<MuscleDetailUiState>,
        chartFactory: MuscleChartViewFactory,
        actions: MuscleDetailActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.analytics }) {
                    val state by stateLiveData.observeAsState(
                        initial = stateLiveData.value ?: MuscleDetailUiState()
                    )
                    MuscleDetailSheet(
                        state = state,
                        actions = actions,
                        chartContent = {
                            AndroidView(
                                factory = { ctx -> chartFactory.create(ctx) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun MuscleDetailSheet(
    state: MuscleDetailUiState,
    actions: MuscleDetailActions,
    chartContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val scrollState = rememberScrollState()
    val haptics = rememberGymHaptics()
    val nestedScrollInterop = rememberNestedScrollInteropConnection()

    val isDarkSheet = colors.background.luminance() < 0.5f
    val sheetBg = if (isDarkSheet) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .nestedScroll(nestedScrollInterop),
        color = sheetBg
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(nestedScrollInterop)
                    .verticalScroll(scrollState)
                    .padding(start = 18.dp, top = 4.dp, end = 18.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = state.muscleTitle,
                        style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 21.sp),
                        color = colors.onSurface
                    )
                    Text(
                        text = state.periodSubtitle,
                        style = GymCoreTextStyles.CaptionMuted,
                        color = colors.onSurfaceVariant
                    )
                }

                // 3-column KPI strip (Total, Primary x1, Secondary x0.5)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MuscleKpiTile(
                        label = stringResource(R.string.muscle_detail_kpi_total),
                        value = state.totalSetsText,
                        valueColor = accents.analytics,
                        modifier = Modifier.weight(1f)
                    )
                    MuscleKpiTile(
                        label = stringResource(R.string.muscle_detail_kpi_primary),
                        value = state.primarySetsText,
                        valueColor = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    MuscleKpiTile(
                        label = stringResource(R.string.muscle_detail_kpi_secondary),
                        value = state.secondarySetsText,
                        valueColor = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!state.hasData) {
                    Text(
                        text = stringResource(R.string.muscle_detail_empty),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        style = GymCoreTextStyles.BodyCompact,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                } else {
                    // Evolution chart section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = state.selectedExerciseName?.let {
                                stringResource(R.string.muscle_detail_exercise_1rm_title, it)
                            } ?: stringResource(R.string.muscle_detail_evolution_title),
                            style = GymCoreTextStyles.SectionTitle,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.selectedExerciseName != null) {
                            Text(
                                text = stringResource(R.string.muscle_detail_back_to_muscle),
                                style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                                color = accents.analytics,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = actions::onClearExerciseSelection)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (state.hasEvolutionChart) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceVariant,
                            border = BorderStroke(1.dp, accents.borderSubtle)
                        ) {
                            Box(modifier = Modifier.padding(8.dp)) {
                                chartContent()
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.muscle_detail_chart_need_two),
                            style = GymCoreTextStyles.CaptionMuted,
                            color = colors.onSurfaceVariant
                        )
                    }

                    // Exercises list (full names, tap any exercise to inspect its dedicated 1RM chart)
                    if (state.exercises.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.muscle_detail_exercises_header),
                                style = GymCoreTextStyles.SectionTitle,
                                color = colors.onSurface
                            )
                            Text(
                                text = stringResource(R.string.muscle_detail_tap_exercise_hint),
                                style = GymCoreTextStyles.CaptionMuted,
                                color = accents.textMuted
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            state.exercises.forEachIndexed { index, item ->
                                val isSelected = state.selectedExerciseName == item.name
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isSelected) accents.analytics.copy(alpha = 0.12f)
                                            else Color.Transparent
                                        )
                                        .clickable { actions.onSelectExercise(item.name) }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = item.name,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp),
                                            style = GymCoreTextStyles.BodyCompact.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = stringResource(
                                                if (item.isPrimary) R.string.muscle_detail_role_primary
                                                else R.string.muscle_detail_role_secondary
                                            ),
                                            style = GymCoreTextStyles.CaptionMuted.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (item.isPrimary) accents.analytics else accents.textMuted
                                        )
                                    }
                                    Text(
                                        text = item.metaText,
                                        style = GymCoreTextStyles.CaptionMuted.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                if (index < state.exercises.lastIndex) {
                                    HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = haptics.wrap(actions::onClose),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    )
                ) {
                    Text(
                        text = stringResource(R.string.common_close),
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun MuscleKpiTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceVariant,
        border = BorderStroke(1.dp, accents.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.sp),
                color = accents.textMuted,
                maxLines = 1
            )
            Text(
                text = value,
                style = GymCoreTextStyles.TabularMetric.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = valueColor,
                maxLines = 1
            )
        }
    }
}

@Preview(name = "MuscleDetail Light", showBackground = true)
@Composable
private fun MuscleDetailLightPreview() {
    GymCoreTheme(darkTheme = false) {
        MuscleDetailSheet(
            state = MuscleDetailUiState(
                muscleTitle = "Pecho",
                periodSubtitle = "Periodo: 30D",
                totalSetsText = "12",
                primarySetsText = "10",
                secondarySetsText = "2",
                hasData = true,
                hasEvolutionChart = true,
                exercises = listOf(
                    MuscleExerciseItemUi(
                        name = "Press de banca plano con barra",
                        isPrimary = true,
                        metaText = "6.0 efectivas (6 series) · Máx 85.0 kg · 1RM 102.0 kg"
                    ),
                    MuscleExerciseItemUi(
                        name = "Press inclinado con mancuernas",
                        isPrimary = true,
                        metaText = "4.0 efectivas (4 series) · Máx 32.0 kg · 1RM 40.5 kg"
                    )
                )
            ),
            actions = object : MuscleDetailActions { override fun onClose() {} },
            chartContent = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("LineChart Evolución")
                }
            }
        )
    }
}

@Preview(name = "MuscleDetail Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MuscleDetailDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        MuscleDetailSheet(
            state = MuscleDetailUiState(
                muscleTitle = "Antebrazos",
                periodSubtitle = "Periodo: 7D",
                totalSetsText = "4",
                primarySetsText = "4",
                secondarySetsText = "0",
                hasData = true,
                hasEvolutionChart = false,
                exercises = listOf(
                    MuscleExerciseItemUi(
                        name = "Curl de muñeca prono",
                        isPrimary = true,
                        metaText = "4.0 efectivas (4 series) · Máx 15.0 kg · 1RM 20.0 kg"
                    )
                )
            ),
            actions = object : MuscleDetailActions { override fun onClose() {} },
            chartContent = {}
        )
    }
}
