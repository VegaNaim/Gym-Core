package com.gymcore.app.ui.workout

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.gymcore.app.R
import com.gymcore.app.ui.components.ClearFocusOnImeCloseAndUserDrag
import com.gymcore.app.ui.components.GymComposeModalSheetScaffold
import com.gymcore.app.ui.components.GymOverflowMenu
import com.gymcore.app.ui.components.GymOverflowMenuItem
import com.gymcore.app.ui.components.rememberGymHaptics
import com.gymcore.app.ui.components.rememberHapticActions
import com.gymcore.app.ui.components.rememberStableTextFieldValue
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
data class EditRoutineCategoryUi(
    val key: String,
    val label: String,
    val selected: Boolean
)

@Immutable
data class EditRoutineExerciseUi(
    val rowKey: String,
    val name: String,
    val weightText: String,
    val setsText: String,
    val repsText: String,
    val restText: String,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean
)

@Immutable
data class EditRoutineUiState(
    val isEdit: Boolean = false,
    val routineName: String = "",
    val nameError: String? = null,
    val unitLabel: String = "kg",
    val categories: List<EditRoutineCategoryUi> = emptyList(),
    val dateText: String = "",
    val timeText: String = "",
    val exercises: List<EditRoutineExerciseUi> = emptyList(),
    val newExerciseDraft: String = "",
    val newExerciseError: String? = null
)

interface EditRoutineActions {
    fun onToggleUnit()
    fun onRoutineNameChange(name: String)
    fun onSelectCategory(categoryKey: String)
    fun onPickDate()
    fun onPickTime()
    fun onExerciseNameChange(index: Int, name: String)
    fun onExerciseWeightChange(index: Int, value: String)
    fun onExerciseSetsChange(index: Int, value: String)
    fun onExerciseRepsChange(index: Int, value: String)
    fun onExerciseRestChange(index: Int, value: String)
    fun onPickExerciseRest(index: Int)
    fun onEditExerciseMuscles(index: Int)
    fun onMoveExerciseUp(index: Int)
    fun onMoveExerciseDown(index: Int)
    fun onRemoveExercise(index: Int)
    fun onNewExerciseDraftChange(text: String)
    fun onAddNewExercise()
    fun onCancel()
    fun onSave()
    fun onScrollAtTopChanged(atTop: Boolean) {}
}

object EditRoutineComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<EditRoutineUiState>,
        actions: EditRoutineActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.workout }) {
                    val state by stateLiveData.observeAsState(EditRoutineUiState())
                    val hapticActions = rememberHapticActions(actions)
                    GymComposeModalSheetScaffold(onDismissRequest = hapticActions::onCancel) {
                        EditRoutineSheet(state = state, actions = hapticActions)
                    }
                }
            }
        }
    }
}

@Composable
fun EditRoutineSheet(
    state: EditRoutineUiState,
    actions: EditRoutineActions,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()
    val toggleUnitCd = stringResource(R.string.cd_toggle_weight_unit)
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val selectionColors = LocalTextSelectionColors.current
    var previousExerciseCount by remember { mutableIntStateOf(state.exercises.size) }

    ClearFocusOnImeCloseAndUserDrag(interactionSource = listState.interactionSource)

    LaunchedEffect(state.exercises.size) {
        if (state.exercises.size > previousExerciseCount) {
            val headerItemCount = 2 +
                (if (state.categories.isNotEmpty()) 1 else 0) +
                (if (state.isEdit) 1 else 0)
            val addExerciseRowIndex = headerItemCount + state.exercises.size
            // Allow LazyColumn to lay out the newly added card + bottom input above IME
            delay(60)
            listState.animateScrollToItem(index = addExerciseRowIndex)
        }
        previousExerciseCount = state.exercises.size
    }

    val isDarkSheet = colorScheme.background.luminance() < 0.5f
    val sheetBg = if (isDarkSheet) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)

    Surface(
        color = sheetBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Title bar + KG/LB toggle (native drag handle lives above in GymBottomSheetHelper)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (state.isEdit) R.string.dialog_edit_routine_title
                        else R.string.dialog_new_routine_title
                    ),
                    style = GymCoreTextStyles.CardTitle.copy(fontSize = 20.sp),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                )

                if (state.isEdit) {
                    OutlinedButton(
                        onClick = haptics.wrap(actions::onToggleUnit),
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
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Routine name
                item(key = "routine_name") {
                    var routineNameField by rememberStableTextFieldValue(state.routineName)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.bringIntoViewOnFocus()
                    ) {
                        Text(
                            text = stringResource(R.string.label_routine_name),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = routineNameField,
                            onValueChange = { next ->
                                routineNameField = next
                                if (next.text != state.routineName) {
                                    actions.onRoutineNameChange(next.text)
                                }
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.dialog_routine_name_hint),
                                    color = accents.textMuted,
                                    fontSize = 14.sp
                                )
                            },
                            isError = state.nameError != null,
                            supportingText = state.nameError?.let { err ->
                                { Text(text = err, color = accents.negativeDrop, fontSize = 11.5.sp) }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accents.workout,
                                cursorColor = accents.workout,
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

                // Categories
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
                                        onClick = {
                                            haptics.tick()
                                            actions.onSelectCategory(cat.key)
                                        },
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

                // Date & time when editing
                if (state.isEdit) {
                    item(key = "date_time") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.datetime_label),
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = haptics.wrap(actions::onPickDate),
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
                                        text = state.dateText,
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = haptics.wrap(actions::onPickTime),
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
                                        text = state.timeText,
                                        style = GymCoreTextStyles.TabularMetric.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Exercises section header
                item(key = "exercises_header") {
                    Text(
                        text = stringResource(R.string.label_routine_exercises_reorder),
                        style = GymCoreTextStyles.CardTitle.copy(fontSize = 15.sp),
                        color = colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                itemsIndexed(
                    items = state.exercises,
                    key = { _, item -> item.rowKey }
                ) { index, ex ->
                    RoutineExerciseBlockCard(
                        exercise = ex,
                        isEdit = state.isEdit,
                        unitLabel = state.unitLabel,
                        onNameChange = { actions.onExerciseNameChange(index, it) },
                        onWeightChange = { actions.onExerciseWeightChange(index, it) },
                        onSetsChange = { actions.onExerciseSetsChange(index, it) },
                        onRepsChange = { actions.onExerciseRepsChange(index, it) },
                        onRestChange = { actions.onExerciseRestChange(index, it) },
                        onPickRest = { actions.onPickExerciseRest(index) },
                        onEditMuscles = { actions.onEditExerciseMuscles(index) },
                        onMoveUp = { actions.onMoveExerciseUp(index) },
                        onMoveDown = { actions.onMoveExerciseDown(index) },
                        onRemove = { actions.onRemoveExercise(index) }
                    )
                }

                // Add new exercise row
                item(key = "add_exercise_input") {
                    var newExField by rememberStableTextFieldValue(state.newExerciseDraft)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newExField,
                            onValueChange = { next ->
                                newExField = next
                                if (next.text != state.newExerciseDraft) {
                                    actions.onNewExerciseDraftChange(next.text)
                                }
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.hint_new_exercise),
                                    color = accents.textMuted,
                                    fontSize = 13.5.sp
                                )
                            },
                            isError = state.newExerciseError != null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { actions.onAddNewExercise() }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accents.workout,
                                cursorColor = accents.workout,
                                selectionColors = selectionColors,
                                unfocusedBorderColor = colorScheme.outlineVariant,
                                focusedContainerColor = colorScheme.surfaceVariant,
                                unfocusedContainerColor = colorScheme.surfaceVariant,
                                focusedTextColor = colorScheme.onSurface,
                                unfocusedTextColor = colorScheme.onSurface
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        OutlinedButton(
                            onClick = haptics.wrap(actions::onAddNewExercise),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accents.workout),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = colorScheme.surfaceVariant,
                                contentColor = accents.workout
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_add_exercise_short),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            // Fixed bottom bar: Cancel / Save (50/50)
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
                    shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.workout,
                        contentColor = colorScheme.onSecondary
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

@Composable
private fun RoutineExerciseBlockCard(
    exercise: EditRoutineExerciseUi,
    isEdit: Boolean,
    unitLabel: String,
    onNameChange: (String) -> Unit,
    onWeightChange: (String) -> Unit,
    onSetsChange: (String) -> Unit,
    onRepsChange: (String) -> Unit,
    onRestChange: (String) -> Unit,
    onPickRest: () -> Unit,
    onEditMuscles: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val isDark = colorScheme.background.luminance() < 0.5f
    val cardBg = if (isDark) Color(0xFF121214) else Color(0xFFF5F5F7)
    val haptics = rememberGymHaptics()

    val menuItems = listOf(
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_edit_muscle),
            onClick = onEditMuscles
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_move_up),
            enabled = exercise.canMoveUp,
            onClick = onMoveUp
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_move_down),
            enabled = exercise.canMoveDown,
            onClick = onMoveDown
        ),
        GymOverflowMenuItem(
            label = stringResource(R.string.menu_remove_exercise),
            isDestructive = true,
            onClick = onRemove
        )
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Editable exercise name + clean ⋮ overflow menu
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
                        .bringIntoViewOnFocus()
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        var exNameField by rememberStableTextFieldValue(exercise.name)
                        BasicTextField(
                            value = exNameField,
                            onValueChange = { next ->
                                exNameField = next
                                if (next.text != exercise.name) {
                                    onNameChange(next.text)
                                }
                            },
                            textStyle = GymCoreTextStyles.CardTitle.copy(
                                fontSize = 14.sp,
                                color = colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(accents.workout),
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

                GymOverflowMenu(items = menuItems)
            }

            // Row 2: Weight, Sets, Reps, Rest (mm:ss) when editing
            if (isEdit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    RoutineCompactField(
                        label = stringResource(R.string.routine_field_weight, unitLabel),
                        value = exercise.weightText,
                        onValueChange = onWeightChange,
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1.05f)
                    )
                    RoutineCompactField(
                        label = stringResource(R.string.routine_field_sets),
                        value = exercise.setsText,
                        onValueChange = onSetsChange,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(0.75f)
                    )
                    RoutineCompactField(
                        label = stringResource(R.string.routine_field_reps),
                        value = exercise.repsText,
                        onValueChange = onRepsChange,
                        keyboardType = KeyboardType.Text,
                        modifier = Modifier.weight(0.95f)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1.25f)
                            .bringIntoViewOnFocus()
                    ) {
                        Text(
                            text = stringResource(R.string.routine_field_rest),
                            fontSize = 10.5.sp,
                            color = accents.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            RoutineCompactInputBox(
                                value = exercise.restText,
                                onValueChange = onRestChange,
                                keyboardType = KeyboardType.Text,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = haptics.wrap(onPickRest),
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_timer),
                                        contentDescription = stringResource(R.string.timer_label),
                                        tint = accents.workout,
                                        modifier = Modifier.size(16.dp)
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
private fun RoutineCompactField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier
) {
    val accents = LocalGymCoreAccents.current
    Column(modifier = modifier.bringIntoViewOnFocus()) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = accents.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
        )
        RoutineCompactInputBox(
            value = value,
            onValueChange = onValueChange,
            keyboardType = keyboardType,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RoutineCompactInputBox(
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
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(accents.workout),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.bringIntoViewOnFocus(): Modifier = composed {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    this
        .bringIntoViewRequester(bringIntoViewRequester)
        .onFocusEvent { focusState ->
            if (focusState.hasFocus) {
                coroutineScope.launch {
                    delay(180)
                    bringIntoViewRequester.bringIntoView()
                }
            }
        }
}
