package com.gymcore.app.ui.analytics

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import com.gymcore.app.R
import com.gymcore.app.ui.components.ClearFocusOnImeCloseAndUserDrag
import com.gymcore.app.ui.components.GymComposeModalSheetScaffold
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
data class EditPastSessionCategoryUi(
    val key: String,
    val label: String,
    val selected: Boolean
)

@Immutable
data class EditableSetRowUi(
    val rowKey: String,
    val setNumber: Int,
    val typeLabel: String,
    val isWarmup: Boolean,
    val weightText: String,
    val repsText: String,
    val completed: Boolean,
    val notes: String
)

@Immutable
data class EditableExerciseBlockUi(
    val blockKey: String,
    val exerciseName: String,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val sets: List<EditableSetRowUi>
)

@Immutable
data class EditPastSessionUiState(
    val sessionName: String = "",
    val nameError: String? = null,
    val unitLabel: String = "kg",
    val categories: List<EditPastSessionCategoryUi> = emptyList(),
    val startDateText: String = "",
    val startTimeText: String = "",
    val durationText: String = "00:00:00",
    val endTimeButtonText: String = "",
    val exercises: List<EditableExerciseBlockUi> = emptyList(),
    val sessionNotes: String = "",
    val isSaving: Boolean = false,
    val useAnalyticsAccent: Boolean = false
)

interface EditPastSessionActions {
    fun onToggleUnit()
    fun onSessionNameChange(name: String)
    fun onSelectCategory(categoryKey: String)
    fun onPickStartDate()
    fun onPickStartTime()
    fun onPickDuration()
    fun onPickEndTime()
    fun onAddExercise()
    fun onRenameExercise(exerciseIndex: Int, newName: String)
    fun onEditExerciseMuscles(exerciseIndex: Int)
    fun onMoveExerciseUp(exerciseIndex: Int)
    fun onMoveExerciseDown(exerciseIndex: Int)
    fun onRemoveExercise(exerciseIndex: Int)
    fun onPickSetType(exerciseIndex: Int, setIndex: Int)
    fun onWeightChange(exerciseIndex: Int, setIndex: Int, weight: String)
    fun onRepsChange(exerciseIndex: Int, setIndex: Int, reps: String)
    fun onToggleSetCompleted(exerciseIndex: Int, setIndex: Int, completed: Boolean)
    fun onSetNoteChange(exerciseIndex: Int, setIndex: Int, note: String)
    fun onAddSet(exerciseIndex: Int)
    fun onPromptRemoveSet(exerciseIndex: Int)
    fun onRemoveSpecificSet(exerciseIndex: Int, setIndex: Int)
    fun onSessionNotesChange(notes: String)
    fun onCancel()
    fun onSave()
    fun onDeleteSession()
    fun onScrollAtTopChanged(atTop: Boolean) {}
}

object EditPastSessionComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<EditPastSessionUiState>,
        actions: EditPastSessionActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by stateLiveData.observeAsState(EditPastSessionUiState())
                GymCoreTheme(
                    accentSelector = { accents ->
                        if (state.useAnalyticsAccent) accents.analytics else accents.workout
                    }
                ) {
                    val hapticActions = rememberHapticActions(actions)
                    GymComposeModalSheetScaffold(onDismissRequest = hapticActions::onCancel) {
                        EditPastSessionSheet(state = state, actions = hapticActions)
                    }
                }
            }
        }
    }
}

@Composable
fun EditPastSessionSheet(
    state: EditPastSessionUiState,
    actions: EditPastSessionActions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val sectionAccent = if (state.useAnalyticsAccent) accents.analytics else accents.workout
    val onSectionAccent = if (state.useAnalyticsAccent) colorScheme.onTertiary else colorScheme.onSecondary
    val toggleUnitCd = stringResource(R.string.cd_toggle_weight_unit)
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val selectionColors = LocalTextSelectionColors.current

    ClearFocusOnImeCloseAndUserDrag(interactionSource = listState.interactionSource)

    val isDarkSheet = colorScheme.background.luminance() < 0.5f
    val sheetBg = if (isDarkSheet) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)

    SectionTextSelectionScope(sectionAccent) {
    Surface(
        color = sheetBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Barra de título fija + unidad KG/LB (la píldora nativa vive arriba en GymBottomSheetHelper)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.past_session_editor_title),
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 20.sp),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                )

                OutlinedButton(
                    onClick = actions::onToggleUnit,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .widthIn(min = 46.dp)
                        .semantics { contentDescription = toggleUnitCd }
                ) {
                    Text(
                        text = state.unitLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                GymOverflowMenu(
                    showBorder = true,
                    items = listOf(
                        GymOverflowMenuItem(
                            label = stringResource(R.string.past_session_delete_btn),
                            isDestructive = true,
                            onClick = actions::onDeleteSession
                        )
                    )
                )
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Contenido desplazable
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "subtitle") {
                    Text(
                        text = stringResource(R.string.past_session_editor_subtitle),
                        style = GymCoreTextStyles.CaptionMuted.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        ),
                        color = colorScheme.onSurfaceVariant
                    )
                }

                // Nombre de la sesión
                item(key = "session_name") {
                    var sessionNameField by rememberStableTextFieldValue(state.sessionName)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.common_name),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = sessionNameField,
                            onValueChange = { next ->
                                sessionNameField = next
                                if (next.text != state.sessionName) {
                                    actions.onSessionNameChange(next.text)
                                }
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.workout_default_session),
                                    color = accents.textMuted,
                                    fontSize = 14.sp
                                )
                            },
                            isError = state.nameError != null,
                            supportingText = state.nameError?.let { err ->
                                { Text(text = err, color = accents.negativeDrop, fontSize = 11.5.sp) }
                            },
                            maxLines = 2,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = sectionAccent,
                                cursorColor = sectionAccent,
                                selectionColors = selectionColors,
                                unfocusedBorderColor = colorScheme.outlineVariant,
                                focusedContainerColor = colorScheme.surfaceVariant,
                                unfocusedContainerColor = colorScheme.surfaceVariant,
                                focusedTextColor = colorScheme.onSurface,
                                unfocusedTextColor = colorScheme.onSurface
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Categorías
                if (state.categories.isNotEmpty()) {
                    item(key = "categories") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.routine_category_label),
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(items = state.categories, key = { it.key }) { cat ->
                                    Surface(
                                        onClick = { actions.onSelectCategory(cat.key) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (cat.selected) sectionAccent else colorScheme.surfaceVariant,
                                        border = if (cat.selected) null else BorderStroke(1.dp, colorScheme.outlineVariant),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        ) {
                                            Text(
                                                text = cat.label,
                                                fontSize = 12.sp,
                                                fontWeight = if (cat.selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (cat.selected) onSectionAccent else colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Fecha, hora de inicio, duración y hora de fin
                item(key = "datetime_duration") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.past_session_start_label),
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = actions::onPickStartDate,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        contentColor = colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(42.dp)
                                ) {
                                    Text(
                                        text = state.startDateText,
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = actions::onPickStartTime,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        contentColor = colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(0.8f)
                                        .height(42.dp)
                                ) {
                                    Text(
                                        text = state.startTimeText,
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.past_session_duration_end_label),
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = actions::onPickDuration,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        contentColor = colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                ) {
                                    Text(
                                        text = state.durationText,
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                }

                                OutlinedButton(
                                    onClick = actions::onPickEndTime,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, sectionAccent),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        contentColor = sectionAccent
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                ) {
                                    Text(
                                        text = state.endTimeButtonText,
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Encabezado de Ejercicios
                item(key = "exercises_header") {
                    Text(
                        text = stringResource(R.string.past_session_exercises_header),
                        style = GymCoreTextStyles.CardTitle.copy(fontSize = 15.5.sp),
                        color = colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (state.exercises.isEmpty()) {
                    item(key = "exercises_empty") {
                        Text(
                            text = stringResource(R.string.past_session_no_exercises),
                            style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp),
                            color = accents.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 20.dp)
                        )
                    }
                } else {
                    itemsIndexed(
                        items = state.exercises,
                        key = { _, block -> block.blockKey }
                    ) { exIndex, block ->
                        EditableExerciseCard(
                            block = block,
                            unitLabel = state.unitLabel,
                            sectionAccent = sectionAccent,
                            onRename = { actions.onRenameExercise(exIndex, it) },
                            onEditMuscles = { actions.onEditExerciseMuscles(exIndex) },
                            onMoveUp = { actions.onMoveExerciseUp(exIndex) },
                            onMoveDown = { actions.onMoveExerciseDown(exIndex) },
                            onRemoveExercise = { actions.onRemoveExercise(exIndex) },
                            onPickSetType = { setIdx -> actions.onPickSetType(exIndex, setIdx) },
                            onWeightChange = { setIdx, w -> actions.onWeightChange(exIndex, setIdx, w) },
                            onRepsChange = { setIdx, r -> actions.onRepsChange(exIndex, setIdx, r) },
                            onToggleCompleted = { setIdx, c -> actions.onToggleSetCompleted(exIndex, setIdx, c) },
                            onNoteChange = { setIdx, n -> actions.onSetNoteChange(exIndex, setIdx, n) },
                            onRemoveSpecificSet = { setIdx -> actions.onRemoveSpecificSet(exIndex, setIdx) },
                            onAddSet = { actions.onAddSet(exIndex) },
                            onPromptRemoveSet = { actions.onPromptRemoveSet(exIndex) }
                        )
                    }
                }

                // Botón inferior Agregar ejercicio
                item(key = "add_exercise_btn") {
                    OutlinedButton(
                        onClick = actions::onAddExercise,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, sectionAccent),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = sectionAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.past_session_add_exercise_full),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Notas de la sesión
                item(key = "session_notes") {
                    var sessionNotesField by rememberStableTextFieldValue(state.sessionNotes)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.past_session_notes_label),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = sessionNotesField,
                            onValueChange = { next ->
                                sessionNotesField = next
                                if (next.text != state.sessionNotes) {
                                    actions.onSessionNotesChange(next.text)
                                }
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.past_session_notes_hint),
                                    color = accents.textMuted,
                                    fontSize = 13.sp
                                )
                            },
                            minLines = 2,
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = sectionAccent,
                                cursorColor = sectionAccent,
                                selectionColors = selectionColors,
                                unfocusedBorderColor = colorScheme.outlineVariant,
                                focusedContainerColor = colorScheme.surfaceVariant,
                                unfocusedContainerColor = colorScheme.surfaceVariant,
                                focusedTextColor = colorScheme.onSurface,
                                unfocusedTextColor = colorScheme.onSurface
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Barra fija inferior Cancelar / Guardar (simétrica 50/50)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        actions.onCancel()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        actions.onSave()
                    },
                    enabled = !state.isSaving,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = sectionAccent,
                        contentColor = onSectionAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_save),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun EditableExerciseCard(
    block: EditableExerciseBlockUi,
    unitLabel: String,
    sectionAccent: Color,
    onRename: (String) -> Unit,
    onEditMuscles: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemoveExercise: () -> Unit,
    onPickSetType: (Int) -> Unit,
    onWeightChange: (Int, String) -> Unit,
    onRepsChange: (Int, String) -> Unit,
    onToggleCompleted: (Int, Boolean) -> Unit,
    onNoteChange: (Int, String) -> Unit,
    onRemoveSpecificSet: (Int) -> Unit,
    onAddSet: () -> Unit,
    onPromptRemoveSet: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val exerciseMenuItems = listOf(
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_edit_muscle),
            onClick = onEditMuscles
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
            label = stringResource(R.string.menu_delete_exercise),
            isDestructive = true,
            onClick = onRemoveExercise
        )
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Cabecera de ejercicio: nombre editable con máximo ancho + menú ⋮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        var exNameField by rememberStableTextFieldValue(block.exerciseName)
                        BasicTextField(
                            value = exNameField,
                            onValueChange = { next ->
                                exNameField = next
                                if (next.text != block.exerciseName) {
                                    onRename(next.text)
                                }
                            },
                            textStyle = GymCoreTextStyles.CardTitle.copy(
                                fontSize = 14.sp,
                                color = colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(sectionAccent),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (exNameField.text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.hint_exercise_name),
                                        fontSize = 13.5.sp,
                                        color = accents.textMuted
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }

                GymOverflowMenu(items = exerciseMenuItems)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Encabezado de columnas estilo Hevy (alineado exactamente con las filas)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.col_set),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1.05f)
                )
                Text(
                    text = unitLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1.05f)
                )
                Text(
                    text = stringResource(R.string.col_reps),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(0.85f)
                )
                Text(
                    text = "✓",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accents.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(0.65f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.sets.forEachIndexed { setIndex, setRow ->
                    EditableSetRowItem(
                        setRow = setRow,
                        sectionAccent = sectionAccent,
                        onPickType = { onPickSetType(setIndex) },
                        onWeightChange = { onWeightChange(setIndex, it) },
                        onRepsChange = { onRepsChange(setIndex, it) },
                        onToggleCompleted = { onToggleCompleted(setIndex, !setRow.completed) },
                        onNoteChange = { onNoteChange(setIndex, it) }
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
                    containerColor = colorScheme.surface,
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
private fun EditableSetRowItem(
    setRow: EditableSetRowUi,
    sectionAccent: Color,
    onPickType: () -> Unit,
    onWeightChange: (String) -> Unit,
    onRepsChange: (String) -> Unit,
    onToggleCompleted: () -> Unit,
    onNoteChange: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Col 1: Número de serie + tipo completo ("Efectiva" sin abreviar)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1.05f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onPickType)
                        .padding(vertical = 2.dp, horizontal = 2.dp)
                ) {
                    Text(
                        text = setRow.setNumber.toString(),
                        style = GymCoreTextStyles.TabularMetric.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = setRow.typeLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = resolveSetTypeColor(setRow.typeLabel, setRow.isWarmup, accents),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                // Col 2: Peso (kg/lb)
                CompactNumericCell(
                    value = setRow.weightText,
                    onValueChange = onWeightChange,
                    keyboardType = KeyboardType.Decimal,
                    sectionAccent = sectionAccent,
                    modifier = Modifier
                        .weight(1.05f)
                        .padding(horizontal = 3.dp)
                )

                // Col 3: Reps
                CompactNumericCell(
                    value = setRow.repsText,
                    onValueChange = onRepsChange,
                    keyboardType = KeyboardType.Number,
                    sectionAccent = sectionAccent,
                    modifier = Modifier
                        .weight(0.85f)
                        .padding(horizontal = 3.dp)
                )

                // Col 4: Completado ✓
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(0.65f)
                ) {
                    Surface(
                        onClick = onToggleCompleted,
                        shape = RoundedCornerShape(10.dp),
                        color = if (setRow.completed) accents.completedSetBg else colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (setRow.completed) accents.positiveGain else colorScheme.outlineVariant
                        ),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "✓",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (setRow.completed) accents.positiveGain else accents.textMuted
                            )
                        }
                    }
                }
            }

            // Notas compactas de la serie
            Spacer(modifier = Modifier.height(4.dp))
            var noteField by rememberStableTextFieldValue(setRow.notes)
            BasicTextField(
                value = noteField,
                onValueChange = { next ->
                    noteField = next
                    if (next.text != setRow.notes) {
                        onNoteChange(next.text)
                    }
                },
                singleLine = true,
                textStyle = GymCoreTextStyles.CaptionMuted.copy(
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant
                ),
                cursorBrush = SolidColor(sectionAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                decorationBox = { inner ->
                    if (noteField.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.hint_set_notes),
                            fontSize = 11.5.sp,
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
private fun CompactNumericCell(
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    sectionAccent: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    var fieldValue by rememberStableTextFieldValue(value)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surfaceVariant,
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
                cursorBrush = SolidColor(sectionAccent),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                text = "0",
                                fontSize = 13.5.sp,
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
private fun SquareMiniButton(
    text: String,
    enabled: Boolean,
    contentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) contentColor else contentColor.copy(alpha = 0.35f)
            )
        }
    }
}

private val PreviewEditPastSessionState = EditPastSessionUiState(
    sessionName = "Torso Fuerza A",
    unitLabel = "kg",
    categories = listOf(
        EditPastSessionCategoryUi("STRENGTH", "Fuerza", true),
        EditPastSessionCategoryUi("HYPERTROPHY", "Hipertrofia", false),
        EditPastSessionCategoryUi("PPL", "Push/Pull/Legs", false)
    ),
    startDateText = "23 dic 2026",
    startTimeText = "19:00",
    durationText = "00:54:00",
    endTimeButtonText = "Fin: 19:54",
    exercises = listOf(
        EditableExerciseBlockUi(
            blockKey = "ex_1",
            exerciseName = "Press de banca plano",
            canMoveUp = false,
            canMoveDown = true,
            sets = listOf(
                EditableSetRowUi("s_1", 1, "Calentamiento", true, "40.0", "12", true, ""),
                EditableSetRowUi("s_2", 2, "Efectiva", false, "82.5", "8", true, "Buena velocidad"),
                EditableSetRowUi("s_3", 3, "Efectiva", false, "82.5", "7", true, "")
            )
        ),
        EditableExerciseBlockUi(
            blockKey = "ex_2",
            exerciseName = "Remo en máquina",
            canMoveUp = true,
            canMoveDown = false,
            sets = listOf(
                EditableSetRowUi("s_4", 1, "Efectiva", false, "65.0", "10", true, "")
            )
        )
    ),
    sessionNotes = "Energía alta durante todo el entrenamiento."
)

private val NoOpEditPastSessionActions = object : EditPastSessionActions {
    override fun onToggleUnit() = Unit
    override fun onSessionNameChange(name: String) = Unit
    override fun onSelectCategory(categoryKey: String) = Unit
    override fun onPickStartDate() = Unit
    override fun onPickStartTime() = Unit
    override fun onPickDuration() = Unit
    override fun onPickEndTime() = Unit
    override fun onAddExercise() = Unit
    override fun onRenameExercise(exerciseIndex: Int, newName: String) = Unit
    override fun onEditExerciseMuscles(exerciseIndex: Int) = Unit
    override fun onMoveExerciseUp(exerciseIndex: Int) = Unit
    override fun onMoveExerciseDown(exerciseIndex: Int) = Unit
    override fun onRemoveExercise(exerciseIndex: Int) = Unit
    override fun onPickSetType(exerciseIndex: Int, setIndex: Int) = Unit
    override fun onWeightChange(exerciseIndex: Int, setIndex: Int, weight: String) = Unit
    override fun onRepsChange(exerciseIndex: Int, setIndex: Int, reps: String) = Unit
    override fun onToggleSetCompleted(exerciseIndex: Int, setIndex: Int, completed: Boolean) = Unit
    override fun onSetNoteChange(exerciseIndex: Int, setIndex: Int, note: String) = Unit
    override fun onAddSet(exerciseIndex: Int) = Unit
    override fun onPromptRemoveSet(exerciseIndex: Int) = Unit
    override fun onRemoveSpecificSet(exerciseIndex: Int, setIndex: Int) = Unit
    override fun onSessionNotesChange(notes: String) = Unit
    override fun onCancel() = Unit
    override fun onSave() = Unit
    override fun onDeleteSession() = Unit
}

@Preview(name = "Edit Past Session Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun EditPastSessionSheetLightPreview() {
    GymCoreTheme(darkTheme = false) {
        EditPastSessionSheet(state = PreviewEditPastSessionState, actions = NoOpEditPastSessionActions)
    }
}

@Preview(name = "Edit Past Session Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditPastSessionSheetDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        EditPastSessionSheet(state = PreviewEditPastSessionState, actions = NoOpEditPastSessionActions)
    }
}
