package com.gymcore.app.ui.workout

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
data class ExploreCategoryChipUi(
    val id: String,
    val label: String,
    val selected: Boolean
)

@Immutable
data class PresetExercisePreviewUi(
    val name: String,
    val setsText: String
)

@Immutable
data class PresetRoutineUi(
    val id: String,
    val name: String,
    val categoryLabel: String,
    val levelLabel: String,
    val daysPerWeekLabel: String,
    val description: String,
    val previewExercises: List<PresetExercisePreviewUi>,
    val extraExercisesCount: Int,
    val isSaved: Boolean
)

@Immutable
data class ExploreRoutinesUiState(
    val subtitle: String = "",
    val categories: List<ExploreCategoryChipUi> = emptyList(),
    val routines: List<PresetRoutineUi> = emptyList()
)

interface ExploreRoutinesActions {
    fun onBack()
    fun onSelectCategory(categoryId: String)
    fun onPreviewRoutine(routineId: String)
    fun onImportRoutine(routineId: String)
}

object ExploreRoutinesComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<ExploreRoutinesUiState>,
        actions: ExploreRoutinesActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    val state by stateLiveData.observeAsState(ExploreRoutinesUiState())
                    ExploreRoutinesScreen(state = state, actions = actions)
                }
            }
        }
    }
}

@Composable
fun ExploreRoutinesScreen(
    state: ExploreRoutinesUiState,
    actions: ExploreRoutinesActions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Barra mínima fija de regreso
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = actions::onBack,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colorScheme.surfaceVariant,
                    contentColor = colorScheme.onSurface
                ),
                contentPadding = PaddingValues(start = 10.dp, end = 14.dp, top = 0.dp, bottom = 0.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left),
                    contentDescription = null,
                    tint = colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.cd_back),
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
        }

        // Título, descripción, filtros y catálogo desplazables
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "explore_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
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
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.explore_title),
                            style = GymCoreTextStyles.CardTitle.copy(fontSize = 22.sp),
                            color = colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (state.subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.subtitle,
                            style = GymCoreTextStyles.CaptionMuted.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = accents.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (state.categories.isNotEmpty()) {
                item(key = "explore_categories") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items = state.categories, key = { it.id }) { cat ->
                            ExploreCategoryChip(
                                label = cat.label,
                                selected = cat.selected,
                                onClick = { actions.onSelectCategory(cat.id) }
                            )
                        }
                    }
                }
            }

            if (state.routines.isEmpty()) {
                item(key = "explore_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surface,
                        border = BorderStroke(1.dp, accents.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.explore_empty_category),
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
                items(items = state.routines, key = { it.id }) { routine ->
                    PresetRoutineCard(
                        routine = routine,
                        onPreview = { actions.onPreviewRoutine(routine.id) },
                        onImport = { actions.onImportRoutine(routine.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExploreCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accents.workout else colorScheme.surfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.height(36.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) colorScheme.onSecondary else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PresetRoutineCard(
    routine: PresetRoutineUi,
    onPreview: () -> Unit,
    onImport: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        onClick = onPreview,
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
                text = routine.name,
                style = GymCoreTextStyles.CardTitle,
                color = colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExploreMetaBadge(
                    text = routine.categoryLabel,
                    textColor = accents.workout
                )
                ExploreMetaBadge(
                    text = routine.levelLabel,
                    textColor = colorScheme.onSurfaceVariant
                )
                ExploreMetaBadge(
                    text = routine.daysPerWeekLabel,
                    textColor = colorScheme.onSurfaceVariant
                )
            }

            if (routine.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = routine.description,
                    style = GymCoreTextStyles.BodyCompact.copy(
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    color = colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                routine.previewExercises.forEach { ex ->
                    Text(
                        text = "• ${ex.name}  ·  ${ex.setsText}",
                        style = GymCoreTextStyles.BodyCompact.copy(
                            fontSize = 13.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (routine.extraExercisesCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.explore_more_exercises,
                            routine.extraExercisesCount
                        ),
                        style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 12.sp),
                        color = accents.textMuted,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPreview,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(
                        text = stringResource(R.string.explore_preview_button),
                        fontSize = 12.5.sp,
                        maxLines = 1
                    )
                }

                if (routine.isSaved) {
                    OutlinedButton(
                        onClick = onImport,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accents.positiveGain.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = accents.completedSetBg,
                            contentColor = accents.positiveGain
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.explore_saved_button),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Button(
                        onClick = onImport,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accents.workout,
                            contentColor = colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.explore_save_button),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreMetaBadge(
    text: String,
    textColor: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private val PreviewExploreState = ExploreRoutinesUiState(
    subtitle = "12 rutinas prearmadas listas para clonar",
    categories = listOf(
        ExploreCategoryChipUi("all", "Todas", true),
        ExploreCategoryChipUi("strength", "Fuerza", false),
        ExploreCategoryChipUi("hypertrophy", "Hipertrofia", false),
        ExploreCategoryChipUi("ppl", "Push/Pull/Legs", false)
    ),
    routines = listOf(
        PresetRoutineUi(
            id = "ppl_push",
            name = "Push — Pecho, Hombro y Tríceps",
            categoryLabel = "Push/Pull/Legs",
            levelLabel = "Intermedio",
            daysPerWeekLabel = "3–6 días/sem",
            description = "Sesión enfocada en empuje horizontal y vertical con sobrecarga progresiva.",
            previewExercises = listOf(
                PresetExercisePreviewUi("Press de banca plano", "4×6-8"),
                PresetExercisePreviewUi("Press inclinado con mancuernas", "3×8-10"),
                PresetExercisePreviewUi("Elevaciones laterales", "3×12-15")
            ),
            extraExercisesCount = 2,
            isSaved = false
        ),
        PresetRoutineUi(
            id = "full_body_a",
            name = "Full Body Fundamentos",
            categoryLabel = "Full Body",
            levelLabel = "Principiante",
            daysPerWeekLabel = "3 días/sem",
            description = "Base sólida de movimientos compuestos para construir técnica y fuerza.",
            previewExercises = listOf(
                PresetExercisePreviewUi("Sentadilla libre", "3×8"),
                PresetExercisePreviewUi("Remo con barra", "3×10")
            ),
            extraExercisesCount = 0,
            isSaved = true
        )
    )
)

private val NoOpExploreActions = object : ExploreRoutinesActions {
    override fun onBack() = Unit
    override fun onSelectCategory(categoryId: String) = Unit
    override fun onPreviewRoutine(routineId: String) = Unit
    override fun onImportRoutine(routineId: String) = Unit
}

@Preview(name = "Explore Routines Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun ExploreRoutinesScreenLightPreview() {
    GymCoreTheme(darkTheme = false) {
        ExploreRoutinesScreen(state = PreviewExploreState, actions = NoOpExploreActions)
    }
}

@Preview(name = "Explore Routines Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExploreRoutinesScreenDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        ExploreRoutinesScreen(state = PreviewExploreState, actions = NoOpExploreActions)
    }
}
