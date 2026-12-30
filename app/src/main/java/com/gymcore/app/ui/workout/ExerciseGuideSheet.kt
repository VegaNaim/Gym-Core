package com.gymcore.app.ui.workout

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.gymcore.app.ui.components.rememberHapticActions
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

data class ExerciseGuideUiState(
    val title: String = "",
    val subtitle: String = "",
    val primaryMuscle: String = "",
    val secondaryMuscles: String = "",
    val equipment: String = "",
    val steps: List<String> = emptyList(),
    val tip: String = "",
    val isCustomExercise: Boolean = false,
    val isMediaPaused: Boolean = false
)

interface ExerciseGuideActions {
    fun onTogglePlay()
    fun onExpandFullscreen()
    fun onEditCustomMuscles()
    fun onClose()
}

fun interface GuideMediaViewFactory {
    fun create(context: Context): View
}

object ExerciseGuideComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<ExerciseGuideUiState>,
        mediaFactory: GuideMediaViewFactory,
        actions: ExerciseGuideActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.workout }) {
                    val state by stateLiveData.observeAsState(
                        initial = stateLiveData.value ?: ExerciseGuideUiState()
                    )
                    val hapticActions = rememberHapticActions(actions)
                    ExerciseGuideSheet(
                        state = state,
                        actions = hapticActions,
                        mediaContent = {
                            AndroidView(
                                factory = { ctx -> mediaFactory.create(ctx) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(216.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseGuideSheet(
    state: ExerciseGuideUiState,
    actions: ExerciseGuideActions,
    mediaContent: @Composable () -> Unit,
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
                    .navigationBarsPadding()
                    .padding(start = 18.dp, top = 4.dp, end = 18.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = state.title,
                        style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 20.sp, lineHeight = 25.sp),
                        color = colors.onSurface
                    )
                    if (state.subtitle.isNotBlank()) {
                        Text(
                            text = state.subtitle,
                            style = GymCoreTextStyles.CaptionMuted,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                // Embedded media container (WebP / Lottie / ExerciseVectorMotionView)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { actions.onExpandFullscreen() },
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceVariant,
                    border = BorderStroke(1.dp, accents.borderSubtle)
                ) {
                    mediaContent()
                }

                // Media controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = actions::onTogglePlay,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (state.isMediaPaused) R.string.guide_media_resume
                                else R.string.guide_media_pause
                            ),
                            style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                    }
                    OutlinedButton(
                        onClick = actions::onExpandFullscreen,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.guide_expand_fullscreen),
                            style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                            color = accents.workout
                        )
                    }
                }

                // Primary muscle badge + clean minimalist text for secondary muscles & equipment
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.primaryMuscle.isNotBlank()) {
                        GuideTagChip(
                            text = state.primaryMuscle,
                            highlight = true
                        )
                    }
                    if (state.secondaryMuscles.isNotBlank()) {
                        GuideMetaLine(text = state.secondaryMuscles)
                    }
                    if (state.equipment.isNotBlank()) {
                        GuideMetaLine(text = state.equipment)
                    }
                }

                if (state.isCustomExercise) {
                    OutlinedButton(
                        onClick = actions::onEditCustomMuscles,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accents.analytics)
                    ) {
                        Text(
                            text = stringResource(R.string.custom_muscle_picker_button),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.Bold),
                            color = accents.analytics
                        )
                    }
                }

                // Numbered technical execution steps
                if (state.steps.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.guide_steps_header),
                        style = GymCoreTextStyles.SectionTitle,
                        color = colors.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.steps.forEachIndexed { idx, step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (idx + 1).toString(),
                                        style = GymCoreTextStyles.CaptionMuted.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = accents.workout
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = step,
                                    modifier = Modifier.weight(1f),
                                    style = GymCoreTextStyles.BodyCompact.copy(lineHeight = 19.sp),
                                    color = colors.onSurface
                                )
                            }
                        }
                    }
                }

                // Anti-injury tip card
                if (state.tip.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceVariant,
                        border = BorderStroke(1.dp, accents.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.guide_safety_tip_header),
                                style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                                color = accents.pro
                            )
                            Text(
                                text = state.tip,
                                style = GymCoreTextStyles.BodyCompact.copy(lineHeight = 19.sp),
                                color = colors.onSurface
                            )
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
private fun GuideMetaLine(text: String) {
    val colors = MaterialTheme.colorScheme
    val sepIndex = text.indexOf(':')
    if (sepIndex in 1 until text.lastIndex) {
        val label = text.substring(0, sepIndex + 1)
        val value = text.substring(sepIndex + 1).trim()
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "$label ",
                style = GymCoreTextStyles.BodyCompact.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = colors.onSurface
            )
            Text(
                text = value,
                style = GymCoreTextStyles.BodyCompact.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                ),
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        Text(
            text = text,
            style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = colors.onSurfaceVariant
        )
    }
}

@Composable
private fun GuideTagChip(text: String, highlight: Boolean) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlight) accents.workout.copy(alpha = 0.14f) else colors.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (highlight) accents.workout.copy(alpha = 0.45f) else accents.borderSubtle
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = GymCoreTextStyles.CaptionMuted.copy(
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (highlight) accents.workout else colors.onSurfaceVariant
        )
    }
}

private val NoOpGuideActions = object : ExerciseGuideActions {
    override fun onTogglePlay() {}
    override fun onExpandFullscreen() {}
    override fun onEditCustomMuscles() {}
    override fun onClose() {}
}

@Preview(name = "ExerciseGuide Light", showBackground = true)
@Composable
private fun ExerciseGuideLightPreview() {
    GymCoreTheme(darkTheme = false) {
        ExerciseGuideSheet(
            state = ExerciseGuideUiState(
                title = "Press de banca plano",
                primaryMuscle = "Principal: Pectoral mayor",
                secondaryMuscles = "Secundarios: Tríceps, deltoides anterior",
                equipment = "Equipo: Barra y banco plano",
                steps = listOf(
                    "Apoya pies firmes y retrae escápulas.",
                    "Desciende con control hacia la línea media-baja del pecho.",
                    "Empuja de forma estable manteniendo glúteos en el banco."
                ),
                tip = "Mantén las muñecas alineadas sobre los codos durante todo el recorrido."
            ),
            actions = NoOpGuideActions,
            mediaContent = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Vista biomecánica", textAlign = TextAlign.Center)
                }
            }
        )
    }
}

@Preview(name = "ExerciseGuide Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExerciseGuideDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        ExerciseGuideSheet(
            state = ExerciseGuideUiState(
                title = "Curl de muñeca prono",
                subtitle = "Ejercicio personalizado",
                primaryMuscle = "Principal: Antebrazos",
                secondaryMuscles = "Secundarios: —",
                equipment = "Equipo: Barra / Mancuerna",
                steps = listOf(
                    "Apoya los antebrazos sobre un banco con las palmas hacia abajo.",
                    "Extiende las muñecas de forma controlada."
                ),
                tip = "Evita balancear los codos para aislar los extensores del antebrazo.",
                isCustomExercise = true
            ),
            actions = NoOpGuideActions,
            mediaContent = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Vista biomecánica", textAlign = TextAlign.Center)
                }
            }
        )
    }
}
