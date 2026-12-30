package com.gymcore.app.ui.workout

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LiveData
import com.airbnb.lottie.LottieAnimationView
import com.gymcore.app.R
import com.gymcore.app.ui.components.ClearFocusOnImeCloseAndUserDrag
import com.gymcore.app.ui.components.GymDigitalArrowButton
import com.gymcore.app.ui.components.GymOverflowMenu
import com.gymcore.app.ui.components.GymOverflowMenuItem
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.components.rememberHapticActions
import com.gymcore.app.ui.components.rememberStableTextFieldValue
import com.gymcore.app.ui.components.resolveSetTypeColor
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.theme.SectionTextSelectionScope

@Immutable
data class RestTimerUiState(
    val formattedTime: String = "01:30",
    val toggleLabel: String = "",
    val isRunning: Boolean = false,
    val isBottomActive: Boolean = false,
    val bottomFormattedTime: String = "1:30"
)

@Immutable
data class StopwatchUiState(
    val isActive: Boolean = false,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val formattedTime: String = "00:00.00"
)

@Immutable
data class ActiveSetRowUi(
    val rowKey: String,
    val setNumber: Int,
    val typeLabel: String,
    val isWarmup: Boolean,
    val previousText: String,
    val weightText: String,
    val repsText: String,
    val completed: Boolean,
    val isPr: Boolean,
    val notes: String
)

@Immutable
data class ActiveExerciseBlockUi(
    val blockId: String,
    val exerciseName: String,
    val restFormatted: String,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val sets: List<ActiveSetRowUi>
)

@Immutable
data class ActiveWorkoutUiState(
    val sessionTitle: String = "",
    val sessionDateTimeMeta: String = "",
    val chronometerText: String = "00:00:00",
    val isSessionPaused: Boolean = false,
    val pauseResumeLabel: String = "",
    val unitLabel: String = "kg",
    val prBannerText: String? = null,
    val prCelebrationKey: Int = 0,
    val restTimer: RestTimerUiState = RestTimerUiState(),
    val exercises: List<ActiveExerciseBlockUi> = emptyList(),
    val stopwatch: StopwatchUiState = StopwatchUiState()
)

interface ActiveWorkoutActions {
    fun onBack()
    fun onEditSessionMetadata()
    fun onToggleSessionPause()
    fun onEditSessionTime()
    fun onOpenLiveRoutineEditor()
    fun onOpenPlateCalculator()
    fun onToggleUnit()
    fun onAddExercise()
    fun onFinishWorkout()
    fun onDiscardWorkout()
    fun onPickRestTimerDuration()
    fun onToggleRestTimer()
    fun onOpenTimerSoundOptions()
    fun onAdjustRestTimer(deltaSeconds: Int)
    fun onBottomStartOrPickRest()
    fun onBottomSkipRest()
    fun onOpenStopwatch()
    fun onToggleStopwatchPause()
    fun onResetStopwatch()
    fun onRenameExercise(blockId: String)
    fun onOpenExerciseGuide(blockId: String)
    fun onMoveExerciseUp(blockId: String)
    fun onMoveExerciseDown(blockId: String)
    fun onRemoveExercise(blockId: String)
    fun onPickExerciseRest(blockId: String)
    fun onPickSetType(blockId: String, setIndex: Int)
    fun onWeightChange(blockId: String, setIndex: Int, value: String)
    fun onCopyPreviousSet(blockId: String, setIndex: Int) {}
    fun onRepsChange(blockId: String, setIndex: Int, value: String)
    fun onToggleSetCompleted(blockId: String, setIndex: Int)
    fun onSetNoteChange(blockId: String, setIndex: Int, value: String)
    fun onAddSet(blockId: String)
    fun onPromptRemoveSet(blockId: String)
}

object ActiveWorkoutComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<ActiveWorkoutUiState>,
        actions: ActiveWorkoutActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.workout }) {
                    val state by stateLiveData.observeAsState(ActiveWorkoutUiState())
                    val hapticActions = rememberHapticActions(actions)
                    ActiveWorkoutScreen(state = state, actions = hapticActions)
                }
            }
        }
    }
}

@Composable
fun ActiveWorkoutScreen(
    state: ActiveWorkoutUiState,
    actions: ActiveWorkoutActions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    ClearFocusOnImeCloseAndUserDrag(interactionSource = listState.interactionSource)

    // Visibilidad de cabecera grande y tarjeta del temporizador superior
    val rawHeaderVisible by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == "expanded_header" }
        }
    }
    val rawTopRestVisible by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == "rest_timer_card" }
        }
    }

    // Congela transiciones de colapso y barra inferior mientras el teclado IME esté abierto
    var isCollapsedTopBar by remember { mutableStateOf(false) }
    var showBottomQuickBar by remember { mutableStateOf(false) }
    LaunchedEffect(rawHeaderVisible, rawTopRestVisible, isImeVisible) {
        if (!isImeVisible) {
            isCollapsedTopBar = !rawHeaderVisible
            showBottomQuickBar = !rawTopRestVisible
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Barra superior fija (expandida vs compacta sin saltos de IME)
            ActiveWorkoutTopBar(
                state = state,
                collapsed = isCollapsedTopBar,
                actions = actions
            )

            if (isCollapsedTopBar) {
                HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)
            }

            // Banner de PR visible siempre si activo
            if (!state.prBannerText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accents.pro,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = state.prBannerText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0A0A0B),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Lista principal desplazable (encabezado grande + temporizador + ejercicios)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "expanded_header") {
                    ExpandedWorkoutHeader(state = state, actions = actions)
                }

                item(key = "rest_timer_card") {
                    TopRestTimerCard(
                        restTimer = state.restTimer,
                        stopwatch = state.stopwatch,
                        onPickDuration = haptics.wrapTimeControl(actions::onPickRestTimerDuration),
                        onToggle = haptics.wrapTimeControl(actions::onToggleRestTimer),
                        onSoundOptions = actions::onOpenTimerSoundOptions,
                        onAdjust = { delta ->
                            haptics.timeControl()
                            actions.onAdjustRestTimer(delta)
                        },
                        onOpenStopwatch = haptics.wrapTimeControl(actions::onOpenStopwatch),
                        onToggleStopwatch = haptics.wrapTimeControl(actions::onToggleStopwatchPause),
                        onResetStopwatch = haptics.wrapTimeControl(actions::onResetStopwatch)
                    )
                }

                item(key = "session_actions_row") {
                    SessionPrimaryActionsRow(
                        onAddExercise = actions::onAddExercise,
                        onFinish = actions::onFinishWorkout
                    )
                }

                items(items = state.exercises, key = { it.blockId }) { block ->
                    ActiveExerciseCard(
                        block = block,
                        unitLabel = state.unitLabel,
                        onRename = { actions.onRenameExercise(block.blockId) },
                        onOpenGuide = { actions.onOpenExerciseGuide(block.blockId) },
                        onMoveUp = { actions.onMoveExerciseUp(block.blockId) },
                        onMoveDown = { actions.onMoveExerciseDown(block.blockId) },
                        onRemoveExercise = { actions.onRemoveExercise(block.blockId) },
                        onPickRest = { actions.onPickExerciseRest(block.blockId) },
                        onPickSetType = { idx -> actions.onPickSetType(block.blockId, idx) },
                        onCopyPrevious = { idx -> actions.onCopyPreviousSet(block.blockId, idx) },
                        onWeightChange = { idx, v -> actions.onWeightChange(block.blockId, idx, v) },
                        onRepsChange = { idx, v -> actions.onRepsChange(block.blockId, idx, v) },
                        onToggleCompleted = { idx -> actions.onToggleSetCompleted(block.blockId, idx) },
                        onNoteChange = { idx, v -> actions.onSetNoteChange(block.blockId, idx, v) },
                        onAddSet = { actions.onAddSet(block.blockId) },
                        onPromptRemoveSet = { actions.onPromptRemoveSet(block.blockId) }
                    )
                }
            }

            // Barra inferior dinámica condicional (solo cuando !isTopRestTimerVisible)
            AnimatedVisibility(
                visible = showBottomQuickBar,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                WorkoutBottomQuickBar(
                    restTimer = state.restTimer,
                    stopwatch = state.stopwatch,
                    onEditRoutine = actions::onOpenLiveRoutineEditor,
                    onStartOrPickRest = actions::onBottomStartOrPickRest,
                    onSkipRest = actions::onBottomSkipRest,
                    onOpenStopwatch = actions::onOpenStopwatch,
                    onToggleStopwatchPause = actions::onToggleStopwatchPause,
                    onResetStopwatch = actions::onResetStopwatch
                )
            }
        }

        // Overlay Lottie de celebración de PR (no intercepta toques)
        if (state.prCelebrationKey > 0) {
            PrCelebrationOverlay(triggerKey = state.prCelebrationKey)
        }
    }
}

@Composable
private fun ActiveWorkoutTopBar(
    state: ActiveWorkoutUiState,
    collapsed: Boolean,
    actions: ActiveWorkoutActions
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val backCd = stringResource(R.string.cd_back)
    val platesCd = stringResource(R.string.cd_plate_calculator)
    val unitCd = stringResource(R.string.cd_toggle_weight_unit)
    val editTimeCd = stringResource(R.string.cd_edit_elapsed_time)
    val pauseCd = stringResource(R.string.cd_toggle_session_timer)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(colorScheme.background)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GymDigitalArrowButton(
            isLeft = true,
            contentDescription = backCd,
            onClick = actions::onBack
        )

        Spacer(modifier = Modifier.width(6.dp))

        if (!collapsed) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = actions::onOpenLiveRoutineEditor,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_edit_routine_live),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedButton(
                    onClick = actions::onOpenPlateCalculator,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .semantics { contentDescription = platesCd }
                ) {
                    Text(
                        text = stringResource(R.string.workout_plates_short_btn),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedButton(
                    onClick = actions::onToggleUnit,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .widthIn(min = 42.dp)
                        .semantics { contentDescription = unitCd }
                ) {
                    Text(
                        text = state.unitLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                GymOverflowMenu(
                    showBorder = true,
                    menuOffset = DpOffset(0.dp, 6.dp),
                    items = listOf(
                        GymOverflowMenuItem(
                            label = stringResource(R.string.menu_discard_workout),
                            isDestructive = true,
                            onClick = actions::onDiscardWorkout
                        )
                    )
                )
            }
        } else {
            // Barra superior compacta al hacer scroll
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                ) {
                    Text(
                        text = state.sessionTitle.ifBlank { stringResource(R.string.workout_default_session) },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = state.chronometerText,
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (state.isSessionPaused) accents.textMuted else accents.workout,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .semantics { contentDescription = editTimeCd }
                                .clickable(onClick = actions::onEditSessionTime)
                                .padding(end = 6.dp)
                        )

                        Surface(
                            onClick = actions::onToggleSessionPause,
                            shape = RoundedCornerShape(6.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .height(22.dp)
                                .semantics { contentDescription = pauseCd }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            ) {
                                Text(
                                    text = state.pauseResumeLabel.ifBlank {
                                        stringResource(R.string.minibar_pause)
                                    },
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.isSessionPaused) accents.workout else colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = actions::onToggleUnit,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .widthIn(min = 38.dp)
                        .semantics { contentDescription = unitCd }
                ) {
                    Text(
                        text = state.unitLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = actions::onFinishWorkout,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.workout,
                        contentColor = colorScheme.onSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_finish),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedWorkoutHeader(
    state: ActiveWorkoutUiState,
    actions: ActiveWorkoutActions
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val editTitleCd = stringResource(R.string.cd_edit_session_name)
    val editTimeCd = stringResource(R.string.cd_edit_elapsed_time)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .semantics { contentDescription = editTitleCd }
                .clickable(onClick = actions::onEditSessionMetadata)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.ic_gym_core_logo),
                contentDescription = stringResource(R.string.cd_logo),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = state.sessionTitle.ifBlank { stringResource(R.string.workout_default_session) },
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 20.sp),
                color = colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = state.chronometerText,
                style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 22.sp),
                color = if (state.isSessionPaused) accents.textMuted else colorScheme.onBackground,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .semantics { contentDescription = editTimeCd }
                    .clickable(onClick = actions::onEditSessionTime)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            OutlinedButton(
                onClick = actions::onToggleSessionPause,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colorScheme.surfaceVariant,
                    contentColor = if (state.isSessionPaused) accents.workout else colorScheme.onSurface
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text(
                    text = state.pauseResumeLabel.ifBlank { stringResource(R.string.minibar_pause) },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        if (state.sessionDateTimeMeta.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = state.sessionDateTimeMeta,
                style = GymCoreTextStyles.CaptionMuted.copy(
                    fontSize = 12.5.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = accents.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = actions::onEditSessionMetadata)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun TopRestTimerCard(
    restTimer: RestTimerUiState,
    stopwatch: StopwatchUiState,
    onPickDuration: () -> Unit,
    onToggle: () -> Unit,
    onSoundOptions: () -> Unit,
    onAdjust: (Int) -> Unit,
    onOpenStopwatch: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onResetStopwatch: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val pickerCd = stringResource(R.string.workout_rest_picker_cd)
    val soundCd = stringResource(R.string.cd_timer_sound)
    val deltas = listOf(-30, -15, -5, 5, 15, 30)
    // 0 = Temporizador, 1 = Cronómetro (always accessible even at 00:00.00)
    var selectedTab by remember { mutableIntStateOf(0) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact segmented tab selector: Temporizador | Cronómetro
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val timerTabSelected = selectedTab == 0
                    val stopwatchTabSelected = selectedTab == 1
                    Surface(
                        onClick = { selectedTab = 0 },
                        shape = RoundedCornerShape(8.dp),
                        color = if (timerTabSelected) accents.workout.copy(alpha = 0.16f) else Color.Transparent,
                        border = if (timerTabSelected) BorderStroke(1.dp, accents.workout.copy(alpha = 0.65f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (restTimer.isRunning && !timerTabSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accents.workout)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = stringResource(R.string.timer_label),
                                fontSize = 11.5.sp,
                                fontWeight = if (timerTabSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (timerTabSelected) accents.workout else colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        onClick = { selectedTab = 1 },
                        shape = RoundedCornerShape(8.dp),
                        color = if (stopwatchTabSelected) accents.workout.copy(alpha = 0.16f) else Color.Transparent,
                        border = if (stopwatchTabSelected) BorderStroke(1.dp, accents.workout.copy(alpha = 0.65f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (stopwatch.isRunning && !stopwatchTabSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accents.workout)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = stringResource(R.string.timer_tab_stopwatch),
                                fontSize = 11.5.sp,
                                fontWeight = if (stopwatchTabSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (stopwatchTabSelected) accents.workout else colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .semantics { contentDescription = pickerCd }
                            .clickable(onClick = onPickDuration)
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = restTimer.formattedTime,
                            style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 20.sp),
                            color = if (restTimer.isRunning) accents.workout else colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onToggle,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accents.workout,
                            contentColor = colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = restTimer.toggleLabel.ifBlank { stringResource(R.string.workout_rest_start) },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    OutlinedButton(
                        onClick = onSoundOptions,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = accents.workout
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .semantics { contentDescription = soundCd }
                    ) {
                        Text(
                            text = stringResource(R.string.workout_sound_short_btn),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    deltas.forEach { delta ->
                        val label = if (delta > 0) "+$delta" else "$delta"
                        Surface(
                            onClick = { onAdjust(delta) },
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    style = GymCoreTextStyles.TabularMetric.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            } else {
                val swActionLabel = stringResource(
                    when {
                        stopwatch.isRunning -> R.string.stopwatch_pause
                        stopwatch.isPaused -> R.string.stopwatch_resume
                        else -> R.string.workout_rest_start
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenStopwatch)
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = stopwatch.formattedTime,
                            style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 20.sp),
                            color = if (stopwatch.isRunning || stopwatch.isPaused) accents.workout else colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onToggleStopwatch,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accents.workout,
                            contentColor = colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = swActionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    OutlinedButton(
                        onClick = onResetStopwatch,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = accents.workout
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.stopwatch_reset),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopStopwatchCard(
    stopwatch: StopwatchUiState,
    onOpenStopwatch: () -> Unit,
    onTogglePause: () -> Unit,
    onReset: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val pauseResumeText = stringResource(
        if (stopwatch.isRunning) R.string.stopwatch_pause else R.string.stopwatch_resume
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenStopwatch)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.timer_tab_stopwatch),
                    fontSize = 11.sp,
                    color = accents.textMuted,
                    maxLines = 1
                )
                Text(
                    text = stopwatch.formattedTime,
                    style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 20.sp),
                    color = if (stopwatch.isRunning || stopwatch.isPaused) accents.workout else colorScheme.onSurface,
                    maxLines = 1
                )
            }

            Button(
                onClick = onTogglePause,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.workout,
                    contentColor = colorScheme.onSecondary
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(
                    text = pauseResumeText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            OutlinedButton(
                onClick = onReset,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colorScheme.surfaceVariant,
                    contentColor = accents.workout
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(
                    text = stringResource(R.string.stopwatch_reset),
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SessionPrimaryActionsRow(
    onAddExercise: () -> Unit,
    onFinish: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onAddExercise,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceVariant,
                contentColor = colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier
                .weight(1f)
                .height(42.dp)
        ) {
            Text(
                text = stringResource(R.string.workout_add_exercise),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Button(
            onClick = onFinish,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accents.workout,
                contentColor = colorScheme.onSecondary
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier
                .weight(1f)
                .height(42.dp)
        ) {
            Text(
                text = stringResource(R.string.workout_finish),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ActiveExerciseCard(
    block: ActiveExerciseBlockUi,
    unitLabel: String,
    onRename: () -> Unit,
    onOpenGuide: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemoveExercise: () -> Unit,
    onPickRest: () -> Unit,
    onPickSetType: (Int) -> Unit,
    onCopyPrevious: (Int) -> Unit,
    onWeightChange: (Int, String) -> Unit,
    onRepsChange: (Int, String) -> Unit,
    onToggleCompleted: (Int) -> Unit,
    onNoteChange: (Int, String) -> Unit,
    onAddSet: () -> Unit,
    onPromptRemoveSet: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val exerciseMenuItems = listOf(
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_technical_guide),
            onClick = onOpenGuide
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_move_up),
            enabled = block.canMoveUp,
            onClick = onMoveUp
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_move_down),
            enabled = block.canMoveDown,
            onClick = onMoveDown
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_remove_set),
            isDestructive = true,
            enabled = block.sets.isNotEmpty(),
            onClick = onPromptRemoveSet
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_remove_exercise),
            isDestructive = true,
            onClick = onRemoveExercise
        )
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Cabecera del ejercicio: nombre (con salto limpio) + temporizador + menú ⋮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = block.exerciseName,
                    style = GymCoreTextStyles.CardTitle.copy(
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp
                    ),
                    color = accents.workout,
                    softWrap = true,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRename)
                        .padding(vertical = 2.dp, horizontal = 2.dp)
                )

                Surface(
                    onClick = onPickRest,
                    shape = RoundedCornerShape(9.dp),
                    color = colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.height(30.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_timer),
                            contentDescription = stringResource(R.string.timer_label),
                            tint = accents.workout,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = block.restFormatted,
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }

                GymOverflowMenu(items = exerciseMenuItems)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Encabezado de columnas estilo Hevy (5 columnas alineadas exactamente)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SetTableHeaderCell(stringResource(R.string.col_set), Modifier.weight(0.96f))
                SetTableHeaderCell(stringResource(R.string.col_previous_short), Modifier.weight(1.04f))
                SetTableHeaderCell(unitLabel, Modifier.weight(0.90f))
                SetTableHeaderCell(stringResource(R.string.col_reps), Modifier.weight(0.82f))
                SetTableHeaderCell("✓", Modifier.weight(0.63f))
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.sets.forEachIndexed { idx, row ->
                    ActiveSetRowItem(
                        row = row,
                        onPickType = { onPickSetType(idx) },
                        onCopyPrevious = { onCopyPrevious(idx) },
                        onWeightChange = { onWeightChange(idx, it) },
                        onRepsChange = { onRepsChange(idx, it) },
                        onToggleCompleted = { onToggleCompleted(idx) },
                        onNoteChange = { onNoteChange(idx, it) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Botón Agregar a todo lo ancho (Quitar serie ahora vive en ⋮)
            OutlinedButton(
                onClick = onAddSet,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colorScheme.surfaceVariant,
                    contentColor = colorScheme.onSurface
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
            ) {
                Text(
                    text = stringResource(R.string.btn_add_set),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SetTableHeaderCell(
    text: String,
    modifier: Modifier = Modifier
) {
    val accents = LocalGymCoreAccents.current
    Text(
        text = text,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        color = accents.textMuted,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
private fun ActiveSetRowItem(
    row: ActiveSetRowUi,
    onPickType: () -> Unit,
    onCopyPrevious: () -> Unit,
    onWeightChange: (String) -> Unit,
    onRepsChange: (String) -> Unit,
    onToggleCompleted: () -> Unit,
    onNoteChange: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val rowBg = if (row.completed) {
        accents.completedSetBg.copy(alpha = 0.55f)
    } else {
        colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = rowBg,
        border = BorderStroke(
            1.dp,
            if (row.completed) accents.positiveGain.copy(alpha = 0.35f) else accents.borderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Col 1: Serie + etiqueta compacta sin truncarse ("Calent." en vez de "Calentamient")
                val compactTypeLabel = if (row.isWarmup && row.typeLabel.length > 9) {
                    stringResource(R.string.set_type_warmup_compact)
                } else {
                    row.typeLabel
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(0.96f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onPickType)
                        .padding(vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = row.setNumber.toString(),
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1
                        )
                        if (row.isPr) {
                            Spacer(modifier = Modifier.width(3.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = accents.pro
                            ) {
                                Text(
                                    text = "PR",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF0A0A0B),
                                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = compactTypeLabel,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = resolveSetTypeColor(row.typeLabel, row.isWarmup, accents),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center
                    )
                }

                // Col 2: Anterior (tap to copy previous weight & reps in 1 tap)
                val hasPrevious = row.previousText.isNotBlank() && row.previousText != "—"
                Text(
                    text = row.previousText,
                    style = GymCoreTextStyles.TabularMetric.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1.04f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = hasPrevious, onClick = onCopyPrevious)
                        .padding(horizontal = 2.dp, vertical = 6.dp)
                )

                // Col 3: Peso (kg/lb)
                ActiveSetNumericField(
                    value = row.weightText,
                    onValueChange = onWeightChange,
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier
                        .weight(0.90f)
                        .padding(horizontal = 2.dp)
                )

                // Col 4: Reps
                ActiveSetNumericField(
                    value = row.repsText,
                    onValueChange = onRepsChange,
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier
                        .weight(0.82f)
                        .padding(horizontal = 2.dp)
                )

                // Col 5: ✓
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(0.63f)
                ) {
                    Surface(
                        onClick = onToggleCompleted,
                        shape = RoundedCornerShape(10.dp),
                        color = if (row.completed) accents.completedSetBg else colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (row.completed) accents.positiveGain else colorScheme.outlineVariant
                        ),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "✓",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (row.completed) accents.positiveGain else accents.textMuted
                            )
                        }
                    }
                }
            }

            // Notas compactas de la serie
            Spacer(modifier = Modifier.height(3.dp))
            var noteField by rememberStableTextFieldValue(row.notes)
            BasicTextField(
                value = noteField,
                onValueChange = { next ->
                    noteField = next
                    if (next.text != row.notes) {
                        onNoteChange(next.text)
                    }
                },
                singleLine = true,
                textStyle = GymCoreTextStyles.CaptionMuted.copy(
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant
                ),
                cursorBrush = SolidColor(accents.workout),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                decorationBox = { inner ->
                    if (noteField.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.hint_set_notes),
                            fontSize = 11.sp,
                            color = accents.textMuted
                        )
                    }
                    inner()
                }
            )
        }
    }
}

@Composable
private fun ActiveSetNumericField(
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    var fieldValue by rememberStableTextFieldValue(value)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier.height(36.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            BasicTextField(
                value = fieldValue,
                onValueChange = { next ->
                    fieldValue = next
                    if (next.text != value) {
                        onValueChange(next.text)
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                textStyle = GymCoreTextStyles.TabularMetric.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(accents.workout),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                text = "0",
                                fontSize = 13.sp,
                                color = accents.textMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                        inner()
                    }
                }
            )
        }
    }
}

@Composable
private fun MiniActionSquare(
    label: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(9.dp),
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.size(32.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) tint else tint.copy(alpha = 0.35f)
            )
        }
    }
}

@Composable
private fun WorkoutBottomQuickBar(
    restTimer: RestTimerUiState,
    stopwatch: StopwatchUiState,
    onEditRoutine: () -> Unit,
    onStartOrPickRest: () -> Unit,
    onSkipRest: () -> Unit,
    onOpenStopwatch: () -> Unit,
    onToggleStopwatchPause: () -> Unit,
    onResetStopwatch: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()
    val timerCd = stringResource(R.string.timer_label)
    val stopwatchCd = stringResource(R.string.timer_tab_stopwatch)
    val pauseLabel = stringResource(if (stopwatch.isRunning) R.string.stopwatch_pause else R.string.stopwatch_resume)
    val resetLabel = stringResource(R.string.stopwatch_reset)
    val bothActive = restTimer.isBottomActive && stopwatch.isActive

    val stopwatchPill: @Composable (Modifier) -> Unit = { pillModifier ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.55f)),
            modifier = pillModifier.height(40.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp)
            ) {
                Text(
                    text = stopwatch.formattedTime,
                    style = GymCoreTextStyles.TabularMetric.copy(
                        fontSize = if (bothActive) 12.sp else 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = haptics.wrapTimeControl(onOpenStopwatch))
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .semantics { contentDescription = stopwatchCd }
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = haptics.wrapTimeControl(onToggleStopwatchPause))
                        .semantics { contentDescription = pauseLabel }
                ) {
                    Icon(
                        painter = painterResource(
                            if (stopwatch.isRunning) R.drawable.ic_pause_minimal
                            else R.drawable.ic_play_minimal
                        ),
                        contentDescription = null,
                        tint = accents.workout,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = haptics.wrapTimeControl(onResetStopwatch))
                        .semantics { contentDescription = resetLabel }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close_minimal),
                        contentDescription = null,
                        tint = accents.textMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }

    val restTimerPill: @Composable (Modifier) -> Unit = { pillModifier ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, accents.workout.copy(alpha = 0.5f)),
            modifier = pillModifier.height(40.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = haptics.wrapTimeControl(onStartOrPickRest))
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_timer),
                        contentDescription = timerCd,
                        tint = accents.workout,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = restTimer.bottomFormattedTime,
                        style = GymCoreTextStyles.TabularMetric.copy(
                            fontSize = if (bothActive) 12.5.sp else 13.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = haptics.wrapTimeControl(onSkipRest),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workout_bottom_rest_skip),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = accents.workout,
                        maxLines = 1
                    )
                }
            }
        }
    }

    Surface(
        color = colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)
            if (bothActive) {
                // 2 compact rows so Editar rutina NEVER disappears when Stopwatch + Timer run together
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        stopwatchPill(Modifier.weight(1f))
                        restTimerPill(Modifier.weight(1f))
                    }
                    OutlinedButton(
                        onClick = onEditRoutine,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.workout_edit_routine_live),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onEditRoutine,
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
                            text = stringResource(R.string.workout_edit_routine_live),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))

                    if (stopwatch.isActive) {
                        stopwatchPill(Modifier)
                    }

                    if (!restTimer.isBottomActive) {
                        Surface(
                            onClick = haptics.wrapTimeControl(onStartOrPickRest),
                            shape = RoundedCornerShape(12.dp),
                            color = accents.workout,
                            modifier = Modifier
                                .size(40.dp)
                                .semantics { contentDescription = timerCd }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_timer),
                                    contentDescription = null,
                                    tint = colorScheme.onSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else {
                        restTimerPill(Modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrCelebrationOverlay(triggerKey: Int) {
    var lastPlayedKey by remember { mutableIntStateOf(0) }
    AndroidView(
        factory = { ctx ->
            LottieAnimationView(ctx).apply {
                setAnimation("animations/anim_pr_celebration.json")
                visibility = View.GONE
                addAnimatorListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        visibility = View.GONE
                    }
                })
            }
        },
        update = { lottieView ->
            if (triggerKey > lastPlayedKey) {
                lastPlayedKey = triggerKey
                lottieView.cancelAnimation()
                lottieView.progress = 0f
                lottieView.visibility = View.VISIBLE
                lottieView.playAnimation()
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

private val PreviewActiveWorkoutState = ActiveWorkoutUiState(
    sessionTitle = "Torso Fuerza A",
    sessionDateTimeMeta = "Fuerza · 24 diciembre 2026 · 16:00",
    chronometerText = "00:24:18",
    isSessionPaused = false,
    pauseResumeLabel = "Pausar",
    unitLabel = "kg",
    restTimer = RestTimerUiState(
        formattedTime = "01:30",
        toggleLabel = "Iniciar",
        isRunning = false,
        isBottomActive = false,
        bottomFormattedTime = "1:30"
    ),
    exercises = listOf(
        ActiveExerciseBlockUi(
            blockId = "b_1",
            exerciseName = "Press de banca plano",
            restFormatted = "2:00",
            canMoveUp = false,
            canMoveDown = true,
            sets = listOf(
                ActiveSetRowUi("r_1", 1, "Calentamiento", true, "40×12", "40", "12", true, false, ""),
                ActiveSetRowUi("r_2", 2, "Efectiva", false, "80×8", "82.5", "8", true, true, "RPE 8.5"),
                ActiveSetRowUi("r_3", 3, "Efectiva", false, "80×7", "82.5", "", false, false, "")
            )
        ),
        ActiveExerciseBlockUi(
            blockId = "b_2",
            exerciseName = "Remo con barra",
            restFormatted = "1:30",
            canMoveUp = true,
            canMoveDown = false,
            sets = listOf(
                ActiveSetRowUi("r_4", 1, "Efectiva", false, "70×10", "72.5", "10", false, false, "")
            )
        )
    )
)

private val NoOpActiveWorkoutActions = object : ActiveWorkoutActions {
    override fun onBack() = Unit
    override fun onEditSessionMetadata() = Unit
    override fun onToggleSessionPause() = Unit
    override fun onEditSessionTime() = Unit
    override fun onOpenLiveRoutineEditor() = Unit
    override fun onOpenPlateCalculator() = Unit
    override fun onToggleUnit() = Unit
    override fun onAddExercise() = Unit
    override fun onFinishWorkout() = Unit
    override fun onDiscardWorkout() = Unit
    override fun onPickRestTimerDuration() = Unit
    override fun onToggleRestTimer() = Unit
    override fun onOpenTimerSoundOptions() = Unit
    override fun onAdjustRestTimer(deltaSeconds: Int) = Unit
    override fun onBottomStartOrPickRest() = Unit
    override fun onBottomSkipRest() = Unit
    override fun onOpenStopwatch() = Unit
    override fun onToggleStopwatchPause() = Unit
    override fun onResetStopwatch() = Unit
    override fun onRenameExercise(blockId: String) = Unit
    override fun onOpenExerciseGuide(blockId: String) = Unit
    override fun onMoveExerciseUp(blockId: String) = Unit
    override fun onMoveExerciseDown(blockId: String) = Unit
    override fun onRemoveExercise(blockId: String) = Unit
    override fun onPickExerciseRest(blockId: String) = Unit
    override fun onPickSetType(blockId: String, setIndex: Int) = Unit
    override fun onWeightChange(blockId: String, setIndex: Int, value: String) = Unit
    override fun onRepsChange(blockId: String, setIndex: Int, value: String) = Unit
    override fun onToggleSetCompleted(blockId: String, setIndex: Int) = Unit
    override fun onSetNoteChange(blockId: String, setIndex: Int, value: String) = Unit
    override fun onAddSet(blockId: String) = Unit
    override fun onPromptRemoveSet(blockId: String) = Unit
}

@Preview(name = "Active Workout Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun ActiveWorkoutScreenLightPreview() {
    GymCoreTheme(darkTheme = false) {
        ActiveWorkoutScreen(state = PreviewActiveWorkoutState, actions = NoOpActiveWorkoutActions)
    }
}

@Preview(name = "Active Workout Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ActiveWorkoutScreenDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        ActiveWorkoutScreen(state = PreviewActiveWorkoutState, actions = NoOpActiveWorkoutActions)
    }
}
