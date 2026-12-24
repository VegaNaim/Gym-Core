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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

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
    val isSaving: Boolean = false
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
                GymCoreTheme {
                    val state by stateLiveData.observeAsState(EditPastSessionUiState())
                    EditPastSessionSheet(state = state, actions = actions)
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
    val toggleUnitCd = stringResource(R.string.cd_toggle_weight_unit)

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Drag handle fijo arriba
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 40.dp, height = 4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(accents.borderSubtle)
                )
            }

            // Barra de título fija + unidad KG/LB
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
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Contenido desplazable
            LazyColumn(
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
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.common_name),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = state.sessionName,
                            onValueChange = actions::onSessionNameChange,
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
                                focusedBorderColor = accents.workout,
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
                                        color = if (cat.selected) accents.workout else colorScheme.surfaceVariant,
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
                                                color = if (cat.selected) colorScheme.onSecondary else colorScheme.onSurface,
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
                                    border = BorderStroke(1.dp, accents.analytics),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        contentColor = accents.analytics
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
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.past_session_no_exercises),
                                style = GymCoreTextStyles.BodyCompact.copy(fontSize = 13.sp),
                                color = accents.textMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = state.exercises,
                        key = { _, block -> block.blockKey }
                    ) { exIndex, block ->
                        EditableExerciseCard(
                            block = block,
                            unitLabel = state.unitLabel,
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
                        border = BorderStroke(1.dp, accents.workout),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = accents.workout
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
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.past_session_notes_label),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = state.sessionNotes,
                            onValueChange = actions::onSessionNotesChange,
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
                                focusedBorderColor = accents.workout,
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

                // Botón Eliminar entrenamiento
                item(key = "delete_session_btn") {
                    OutlinedButton(
                        onClick = actions::onDeleteSession,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surfaceVariant,
                            contentColor = accents.negativeDrop
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.past_session_delete_btn),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Barra fija inferior Cancelar / Guardar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = actions::onCancel,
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
                    onClick = actions::onSave,
                    enabled = !state.isSaving,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.workout,
                        contentColor = colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1.4f)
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

@Composable
private fun EditableExerciseCard(
    block: EditableExerciseBlockUi,
    unitLabel: String,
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
    val musclePickerCd = stringResource(R.string.custom_muscle_picker_button)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, accents.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Cabecera de ejercicio: nombre editable + ic_edit + ↑ + ↓ + Quitar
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
                        BasicTextField(
                            value = block.exerciseName,
                            onValueChange = onRename,
                            textStyle = GymCoreTextStyles.CardTitle.copy(
                                fontSize = 14.sp,
                                color = colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(accents.workout),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (block.exerciseName.isEmpty()) {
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

                // Botón ic_edit para grupo muscular (sin emoji)
                Surface(
                    onClick = onEditMuscles,
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = musclePickerCd }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_edit),
                            contentDescription = null,
                            tint = accents.analytics,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                SquareMiniButton(
                    text = "↑",
                    enabled = block.canMoveUp,
                    contentColor = colorScheme.onSurface,
                    onClick = onMoveUp
                )

                SquareMiniButton(
                    text = "↓",
                    enabled = block.canMoveDown,
                    contentColor = colorScheme.onSurface,
                    onClick = onMoveDown
                )

                SquareMiniButton(
                    text = "✕",
                    enabled = true,
                    contentColor = accents.negativeDrop,
                    onClick = onRemoveExercise
                )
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
                        onPickType = { onPickSetType(setIndex) },
                        onWeightChange = { onWeightChange(setIndex, it) },
                        onRepsChange = { onRepsChange(setIndex, it) },
                        onToggleCompleted = { onToggleCompleted(setIndex, !setRow.completed) },
                        onNoteChange = { onNoteChange(setIndex, it) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Botones Agregar y Eliminar (sin símbolos + / -)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                        .weight(1f)
                        .height(36.dp)
                ) {
                    Text(
                        text = stringResource(R.string.btn_add_set),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onPromptRemoveSet,
                    enabled = block.sets.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surface,
                        contentColor = accents.negativeDrop
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_delete),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableSetRowItem(
    setRow: EditableSetRowUi,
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
                        color = if (setRow.isWarmup) accents.textMuted else accents.workout,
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
                    modifier = Modifier
                        .weight(1.05f)
                        .padding(horizontal = 3.dp)
                )

                // Col 3: Reps
                CompactNumericCell(
                    value = setRow.repsText,
                    onValueChange = onRepsChange,
                    keyboardType = KeyboardType.Number,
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
            BasicTextField(
                value = setRow.notes,
                onValueChange = onNoteChange,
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
                    if (setRow.notes.isEmpty()) {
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
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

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
                value = value,
                onValueChange = onValueChange,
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
                        if (value.isEmpty()) {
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
