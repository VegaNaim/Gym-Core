package com.gymcore.app.ui.workout

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.gymcore.app.AnalyticsViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.SetType
import com.gymcore.app.models.MuscleGroup
import com.gymcore.app.ui.WorkoutDialogsHelper
import com.gymcore.app.ui.analytics.EditPastSessionActions
import com.gymcore.app.ui.analytics.EditPastSessionCategoryUi
import com.gymcore.app.ui.analytics.EditPastSessionComposeHost
import com.gymcore.app.ui.analytics.EditPastSessionUiState
import com.gymcore.app.ui.analytics.EditableExerciseBlockUi
import com.gymcore.app.ui.analytics.EditableSetRowUi
import com.gymcore.app.ui.components.GymComposeModalSheetHelper
import com.gymcore.app.util.CustomExerciseMuscleStore
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.util.ExerciseCatalogMatcher
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.util.PastSessionEditorEngine
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Full-featured modal editor for completed workout sessions, rendered with Jetpack Compose
 * ([EditPastSessionComposeHost]) with atomic [PastSessionEditorEngine] persistence.
 */
class EditPastSessionBottomSheet : DialogFragment() {

    private class EditableSetModel(
        val rowKey: String,
        val existingSetId: Long,
        var exactWeightKg: Double,
        var weightEdited: Boolean,
        var weightText: String,
        var repsText: String,
        var setType: SetType,
        var completed: Boolean,
        var notes: String
    )

    private class EditableExerciseModel(
        val blockKey: String,
        var exerciseName: String,
        val sets: MutableList<EditableSetModel> = mutableListOf()
    )

    private val keyCounter = AtomicInteger(1)
    private val uiStateLiveData = MutableLiveData(EditPastSessionUiState())

    private lateinit var viewModel: AnalyticsViewModel
    private var sessionId = -1L
    private var activeUnit = UnitConverter.UNIT_KG

    private var sessionName = ""
    private var nameError: String? = null
    private var selectedCategory = RoutineCategory.NONE
    private var startTimestamp = 0L
    private var endTimestamp = 0L
    private var durationSeconds = 0L
    private var sessionNotes = ""
    private var isSaving = false
    private var hasUnsavedChanges = false
    private val exercises = mutableListOf<EditableExerciseModel>()

    private val pickerAccent: com.gymcore.app.ui.components.DatePickerAccent
        get() {
            val fromArg = arguments?.getBoolean(ARG_USE_ANALYTICS_ACCENT, false) == true
            val fromParent = parentFragment is com.gymcore.app.ui.AnalyticsFragment
            return if (fromArg || fromParent) {
                com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
            } else {
                com.gymcore.app.ui.components.DatePickerAccent.WORKOUT
            }
        }

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_ComposeModalSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = EditPastSessionComposeHost.createComposeView(
        requireContext(),
        uiStateLiveData,
        buildActions()
    )

    override fun onStart() {
        super.onStart()
        GymComposeModalSheetHelper.configureWindow(dialog, requireContext())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val context = requireContext()
        viewModel = ViewModelProvider(this)[AnalyticsViewModel::class.java]
        activeUnit = UnitConverter.getPreferredUnit(context)
        sessionId = arguments?.getLong(ARG_SESSION_ID, -1L) ?: -1L

        if (sessionId <= 0L) {
            dismiss()
            return
        }

        val notesPrefs = context.getSharedPreferences(PREFS_SESSION_NOTES, Context.MODE_PRIVATE)
        sessionNotes = notesPrefs.getString("session_$sessionId", "") ?: ""

        viewModel.loadSessionForEdit(sessionId) { loaded ->
            if (!isAdded) return@loadSessionForEdit
            if (loaded == null) {
                dismiss()
                return@loadSessionForEdit
            }
            bindLoadedSession(loaded)
        }
    }

    private fun buildActions(): EditPastSessionActions = object : EditPastSessionActions {
        override fun onToggleUnit() {
            toggleActiveUnit()
        }

        override fun onSessionNameChange(name: String) {
            sessionName = name
            nameError = null
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onSelectCategory(categoryKey: String) {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            val clicked = RoutineCategory.selectableCategories()
                .firstOrNull { it.name == categoryKey }
                ?: RoutineCategory.NONE
            selectedCategory = if (selectedCategory == clicked) RoutineCategory.NONE else clicked
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onPickStartDate() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            DateTimeFormatHelper.showDatePicker(requireContext(), startTimestamp, pickerAccent) { updated ->
                startTimestamp = updated
                endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                    startTimestamp, durationSeconds
                )
                hasUnsavedChanges = true
                publishUiState()
            }
        }

        override fun onPickStartTime() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            DateTimeFormatHelper.showTimePicker(requireContext(), startTimestamp, pickerAccent) { updated ->
                startTimestamp = updated
                endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                    startTimestamp, durationSeconds
                )
                hasUnsavedChanges = true
                publishUiState()
            }
        }

        override fun onPickDuration() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            showDurationPickerDialog()
        }

        override fun onPickEndTime() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            DateTimeFormatHelper.showTimePicker(requireContext(), endTimestamp, pickerAccent) { pickedEnd ->
                endTimestamp = pickedEnd
                durationSeconds = PastSessionEditorEngine.computeDurationSecondsFromEnd(
                    startTimestamp, endTimestamp
                )
                hasUnsavedChanges = true
                publishUiState()
            }
        }

        override fun onAddExercise() {
            if (!isAdded) return
            UiHelper.vibrateClick(requireContext())
            showAddExerciseToPastSessionDialog()
        }

        override fun onRenameExercise(exerciseIndex: Int, newName: String) {
            if (exerciseIndex !in exercises.indices) return
            exercises[exerciseIndex].exerciseName = newName
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onEditExerciseMuscles(exerciseIndex: Int) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            val name = exercises[exerciseIndex].exerciseName.trim()
            if (name.isEmpty()) return
            CustomExerciseMusclePickerDialog.show(context, name) { primary, _ ->
                UiHelper.showToast(
                    context,
                    getString(R.string.custom_muscle_picker_saved_toast, name, getString(primary.labelRes))
                )
            }
        }

        override fun onMoveExerciseUp(exerciseIndex: Int) {
            if (!isAdded() || exerciseIndex <= 0 || exerciseIndex >= exercises.size) return
            UiHelper.vibrateClick(requireContext())
            val moved = exercises.removeAt(exerciseIndex)
            exercises.add(exerciseIndex - 1, moved)
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onMoveExerciseDown(exerciseIndex: Int) {
            if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size - 1) return
            UiHelper.vibrateClick(requireContext())
            val moved = exercises.removeAt(exerciseIndex)
            exercises.add(exerciseIndex + 1, moved)
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onRemoveExercise(exerciseIndex: Int) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            val context = requireContext()
            val ex = exercises[exerciseIndex]
            UiHelper.vibrateClick(context)
            if (ex.sets.isEmpty()) {
                exercises.removeAt(exerciseIndex)
                hasUnsavedChanges = true
                publishUiState()
                return
            }
            AlertDialog.Builder(context)
                .setTitle(R.string.dialog_remove_exercise_title)
                .setMessage(getString(R.string.dialog_remove_exercise_message, ex.exerciseName))
                .setPositiveButton(R.string.common_remove) { _, _ ->
                    UiHelper.vibrateSuccess(context)
                    if (exerciseIndex < exercises.size) {
                        exercises.removeAt(exerciseIndex)
                        hasUnsavedChanges = true
                        publishUiState()
                    }
                }
                .setNegativeButton(R.string.common_cancel, null)
                .show()
        }

        override fun onPickSetType(exerciseIndex: Int, setIndex: Int) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            val ex = exercises[exerciseIndex]
            if (setIndex !in ex.sets.indices) return
            val set = ex.sets[setIndex]
            UiHelper.vibrateClick(requireContext())
            WorkoutDialogsHelper.showSetTypePickerDialog(requireActivity(), set.setType) { picked ->
                set.setType = picked
                hasUnsavedChanges = true
                publishUiState()
            }
        }

        override fun onWeightChange(exerciseIndex: Int, setIndex: Int, weight: String) {
            if (exerciseIndex !in exercises.indices) return
            val ex = exercises[exerciseIndex]
            if (setIndex !in ex.sets.indices) return
            val set = ex.sets[setIndex]
            set.weightText = weight
            set.weightEdited = true
            set.exactWeightKg = UnitConverter.toStorageKg(parseNonNegativeDouble(weight), activeUnit)
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onRepsChange(exerciseIndex: Int, setIndex: Int, reps: String) {
            if (exerciseIndex !in exercises.indices) return
            val ex = exercises[exerciseIndex]
            if (setIndex !in ex.sets.indices) return
            ex.sets[setIndex].repsText = reps
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onToggleSetCompleted(exerciseIndex: Int, setIndex: Int, completed: Boolean) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            val ex = exercises[exerciseIndex]
            if (setIndex !in ex.sets.indices) return
            UiHelper.vibrateClick(requireContext())
            ex.sets[setIndex].completed = completed
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onSetNoteChange(exerciseIndex: Int, setIndex: Int, note: String) {
            if (exerciseIndex !in exercises.indices) return
            val ex = exercises[exerciseIndex]
            if (setIndex !in ex.sets.indices) return
            ex.sets[setIndex].notes = note
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onAddSet(exerciseIndex: Int) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            UiHelper.vibrateClick(requireContext())
            val ex = exercises[exerciseIndex]
            val last = ex.sets.lastOrNull()
            val copyKg = last?.exactWeightKg ?: 0.0
            val copyW = last?.weightText ?: ""
            val copyR = last?.repsText ?: ""
            ex.sets.add(
                EditableSetModel(nextKey("set"), -1L, copyKg, true, copyW, copyR, SetType.NORMAL, true, "")
            )
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onPromptRemoveSet(exerciseIndex: Int) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            UiHelper.vibrateClick(requireContext())
            val ex = exercises[exerciseIndex]
            if (ex.sets.isEmpty()) return
            showPickSetToRemoveDialog(exerciseIndex, ex)
        }

        override fun onRemoveSpecificSet(exerciseIndex: Int, setIndex: Int) {
            if (!isAdded() || exerciseIndex !in exercises.indices) return
            val ex = exercises[exerciseIndex]
            if (setIndex !in ex.sets.indices) return
            UiHelper.vibrateClick(requireContext())
            ex.sets.removeAt(setIndex)
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onSessionNotesChange(notes: String) {
            sessionNotes = notes
            hasUnsavedChanges = true
            publishUiState()
        }

        override fun onCancel() {
            if (!isAdded()) return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            if (!hasUnsavedChanges) {
                dismiss()
                return
            }
            AlertDialog.Builder(context)
                .setTitle(R.string.past_session_discard_title)
                .setMessage(R.string.past_session_discard_msg)
                .setPositiveButton(R.string.common_discard) { _, _ -> dismiss() }
                .setNegativeButton(R.string.common_cancel, null)
                .show()
        }

        override fun onSave() {
            saveChanges()
        }

        override fun onDeleteSession() {
            confirmDeleteSession()
        }
    }

    private fun bindLoadedSession(loaded: PastSessionEditorEngine.LoadedSession) {
        sessionName = loaded.session.sessionName ?: ""
        nameError = null
        selectedCategory = RoutineCategory.fromRaw(loaded.session.category)
        val rawStart = loaded.session.startTimestamp
        startTimestamp = if (rawStart != null && rawStart > 0L) rawStart else loaded.session.updatedAt
        durationSeconds = PastSessionEditorEngine.clampDuration(loaded.session.durationSeconds)
        endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(startTimestamp, durationSeconds)

        exercises.clear()
        for (block in loaded.exercises) {
            val ex = EditableExerciseModel(nextKey("ex"), block.exerciseName)
            for (s in block.sets) {
                val displayW = UnitConverter.fromStorageKg(s.weightKg, activeUnit)
                val wStr = if (displayW > 0.0) String.format(Locale.US, "%.1f", displayW) else ""
                val rStr = if (s.reps > 0) s.reps.toString() else ""
                ex.sets.add(
                    EditableSetModel(
                        nextKey("set"), s.existingSetId, s.weightKg, false, wStr, rStr,
                        SetType.fromValue(s.setType), s.isCompleted, s.notes
                    )
                )
            }
            exercises.add(ex)
        }
        hasUnsavedChanges = false
        publishUiState()
    }

    private fun publishUiState() {
        if (!isAdded) return
        val unitLower = activeUnit.lowercase(Locale.US)

        val categoryUis = RoutineCategory.selectableCategories().map { cat ->
            EditPastSessionCategoryUi(cat.name, getString(cat.labelRes), cat == selectedCategory)
        }

        val blockUis = exercises.mapIndexed { i, ex ->
            val setUis = ex.sets.mapIndexed { sIdx, s ->
                EditableSetRowUi(
                    s.rowKey,
                    sIdx + 1,
                    getString(s.setType.labelRes),
                    s.setType == SetType.WARMUP,
                    s.weightText,
                    s.repsText,
                    s.completed,
                    s.notes
                )
            }
            EditableExerciseBlockUi(
                ex.blockKey,
                ex.exerciseName,
                i > 0,
                i < exercises.size - 1,
                setUis
            )
        }

        uiStateLiveData.value = EditPastSessionUiState(
            sessionName,
            nameError,
            unitLower,
            categoryUis,
            DateTimeFormatHelper.formatDateOnly(startTimestamp),
            DateTimeFormatHelper.formatTimeOnly(startTimestamp),
            PastSessionEditorEngine.formatDurationHms(durationSeconds),
            getString(R.string.past_session_end_time_btn, DateTimeFormatHelper.formatTimeOnly(endTimestamp)),
            blockUis,
            sessionNotes,
            isSaving,
            useAnalyticsAccent = pickerAccent == com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
        )
    }

    private fun showPickSetToRemoveDialog(exerciseIndex: Int, ex: EditableExerciseModel) {
        val context = requireContext()
        UiHelper.vibrateClick(context)
        val unitSuffix = if (UnitConverter.UNIT_LB == activeUnit) "lb" else "kg"
        val items = Array<CharSequence>(ex.sets.size) { i ->
            val s = ex.sets[i]
            val hasData = s.weightText.trim().isNotEmpty() || s.repsText.trim().isNotEmpty()
            if (hasData) {
                getString(
                    R.string.workout_remove_set_row_format,
                    i + 1,
                    s.weightText.trim().ifEmpty { "0" },
                    unitSuffix,
                    s.repsText.trim().ifEmpty { "0" }
                )
            } else {
                getString(R.string.workout_remove_set_row_empty, i + 1)
            }
        }

        AlertDialog.Builder(context)
            .setTitle(getString(R.string.workout_remove_set_dialog_title, ex.exerciseName))
            .setItems(items) { _, which ->
                if (exerciseIndex < exercises.size && which in ex.sets.indices) {
                    UiHelper.vibrateSuccess(context)
                    ex.sets.removeAt(which)
                    hasUnsavedChanges = true
                    publishUiState()
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun showDurationPickerDialog() {
        val context = requireContext()
        val currentDuration = PastSessionEditorEngine.clampDuration(durationSeconds)
        val hours = (currentDuration / 3600L).toInt()
        val minutes = ((currentDuration % 3600L) / 60L).toInt()
        val seconds = (currentDuration % 60L).toInt()

        val dialogContext = ContextThemeWrapper(context, R.style.ThemeOverlay_GymCore_DarkDialog)
        val pickerRow = LinearLayout(dialogContext).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            val padH = dp(context, 20)
            val padV = dp(context, 8)
            setPadding(padH, padV, padH, padV)
        }

        val hourPicker = addDurationPickerColumn(
            dialogContext, pickerRow, R.string.past_session_duration_hours, 72, hours
        )
        addDurationPickerSeparator(dialogContext, pickerRow)
        val minutePicker = addDurationPickerColumn(
            dialogContext, pickerRow, R.string.past_session_duration_minutes, 59, minutes
        )
        addDurationPickerSeparator(dialogContext, pickerRow)
        val secondPicker = addDurationPickerColumn(
            dialogContext, pickerRow, R.string.past_session_duration_seconds, 59, seconds
        )

        val listener = NumberPicker.OnValueChangeListener { _, _, _ ->
            updateDurationPickerMaximum(hourPicker, minutePicker, secondPicker)
        }
        hourPicker.setOnValueChangedListener(listener)
        minutePicker.setOnValueChangedListener(listener)
        secondPicker.setOnValueChangedListener(listener)

        val dialog = AlertDialog.Builder(dialogContext)
            .setTitle(R.string.past_session_duration_picker_title)
            .setView(pickerRow)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_ok) { _, _ ->
                durationSeconds = (hourPicker.value * 3600L) +
                    (minutePicker.value * 60L) +
                    secondPicker.value
                startTimestamp = PastSessionEditorEngine.computeStartTimestampFromEnd(
                    endTimestamp, durationSeconds
                )
                hasUnsavedChanges = true
                publishUiState()
            }
            .create()
        dialog.show()
        val accentRes = if (pickerAccent == com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS) {
            R.color.accent_analytics
        } else {
            R.color.accent_workout
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
            ContextCompat.getColor(context, accentRes)
        )
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(
            ContextCompat.getColor(context, R.color.text_primary)
        )
    }

    private fun addDurationPickerColumn(
        context: Context,
        row: LinearLayout,
        labelResource: Int,
        maxValue: Int,
        initialValue: Int
    ): NumberPicker {
        val column = LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            orientation = LinearLayout.VERTICAL
        }

        val label = TextView(context).apply {
            gravity = Gravity.CENTER
            setText(labelResource)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
        }
        column.addView(label)

        val picker = NumberPicker(context).apply {
            minValue = 0
            this.maxValue = maxValue
            value = initialValue
            wrapSelectorWheel = false
            setFormatter { value -> String.format(Locale.US, "%02d", value) }
        }
        column.addView(picker)

        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return picker
    }

    private fun addDurationPickerSeparator(context: Context, row: LinearLayout) {
        val separator = TextView(context).apply {
            gravity = Gravity.CENTER
            setPadding(dp(context, 4), dp(context, 14), dp(context, 4), 0)
            text = ":"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
        }
        row.addView(separator)
    }

    private fun updateDurationPickerMaximum(
        hourPicker: NumberPicker,
        minutePicker: NumberPicker,
        secondPicker: NumberPicker
    ) {
        if (hourPicker.value == 72) {
            minutePicker.value = 0
            secondPicker.value = 0
        }
    }

    private fun showAddExerciseToPastSessionDialog() {
        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        val catalog = ExerciseCatalogMatcher.getCatalog(context)
        val suggestions = catalog.map { it.getLocalizedName(english) }

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 6))
        }

        val isAnalyticsAccent = pickerAccent == com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS
        val themedInputCtx = ContextThemeWrapper(
            context,
            if (isAnalyticsAccent) R.style.ThemeOverlay_GymCore_AnalyticsInputs
            else R.style.ThemeOverlay_GymCore_WorkoutInputs
        )
        val etName = AutoCompleteTextView(themedInputCtx).apply {
            setHint(R.string.hint_example_exercise)
            isSingleLine = true
            threshold = 1
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, suggestions))
            UiHelper.applyModuleEditTextTint(
                this,
                if (isAnalyticsAccent) R.color.accent_analytics else R.color.accent_workout,
                if (isAnalyticsAccent) R.drawable.cursor_analytics else R.drawable.cursor_workout
            )
        }
        box.addView(etName)

        var chosenPrimary: MuscleGroup? = null
        val chosenSecondary = mutableListOf<MuscleGroup>()

        val tvMuscleStatus = TextView(context).apply {
            setText(R.string.custom_muscle_picker_auto_hint)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(context, 10), 0, dp(context, 6))
        }
        box.addView(tvMuscleStatus)

        val btnPick = MaterialButton(context).apply {
            isAllCaps = false
            setText(R.string.custom_muscle_picker_button)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(context, 10)
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
            setStrokeColorResource(R.color.accent_analytics)
            strokeWidth = dp(context, 1)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 38)
            )
        }
        box.addView(btnPick)

        fun updateStatus() {
            val candidate = etName.text.toString().trim()
            val primary = chosenPrimary
            if (primary != null) {
                tvMuscleStatus.text = "${getString(R.string.custom_muscle_picker_selected_prefix)} ${getString(primary.labelRes)}"
                return
            }
            val resolved = ExerciseMuscleResolver.resolve(context, candidate)
            if (resolved != null) {
                tvMuscleStatus.text = "${getString(R.string.custom_muscle_picker_selected_prefix)} ${getString(resolved.primary.labelRes)}"
            } else {
                tvMuscleStatus.setText(
                    if (candidate.isEmpty()) R.string.custom_muscle_picker_auto_hint
                    else R.string.custom_muscle_picker_unmapped_hint
                )
            }
        }

        etName.addTextChangedListener(simpleWatcher { updateStatus() })
        btnPick.setOnClickListener {
            UiHelper.vibrateClick(context)
            val label = etName.text.toString().trim().ifEmpty {
                getString(R.string.dialog_new_exercise_title)
            }
            CustomExerciseMusclePickerDialog.show(context, label) { primary, sec ->
                chosenPrimary = primary
                chosenSecondary.clear()
                chosenSecondary.addAll(sec)
                updateStatus()
            }
        }

        val addDialog = AlertDialog.Builder(context)
            .setTitle(R.string.past_session_add_exercise_title)
            .setView(box)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_add) { _, _ ->
                val name = etName.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                chosenPrimary?.let { primary ->
                    CustomExerciseMuscleStore.save(context, name, primary, chosenSecondary)
                }
                val newEx = EditableExerciseModel(nextKey("ex"), name)
                newEx.sets.add(
                    EditableSetModel(nextKey("set"), -1L, 0.0, true, "", "", SetType.NORMAL, true, "")
                )
                exercises.add(newEx)
                hasUnsavedChanges = true
                UiHelper.vibrateSuccess(context)
                publishUiState()
            }
            .create()
        addDialog.show()
        val accentRes = if (pickerAccent == com.gymcore.app.ui.components.DatePickerAccent.ANALYTICS) {
            R.color.accent_analytics
        } else {
            R.color.accent_workout
        }
        addDialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(
            ContextCompat.getColor(context, accentRes)
        )
    }

    private fun saveChanges() {
        if (!isAdded || isSaving) return
        val context = requireContext()
        val cleanName = sessionName.trim()
        if (cleanName.isEmpty()) {
            nameError = getString(R.string.error_enter_name)
            publishUiState()
            return
        }
        val blocks = mutableListOf<PastSessionEditorEngine.EditedExerciseBlock>()
        for (ex in exercises) {
            val exName = ex.exerciseName.trim()
            if (exName.isEmpty()) continue
            val items = mutableListOf<PastSessionEditorEngine.EditedSetItem>()
            for (s in ex.sets) {
                val wDisplay = parseNonNegativeDouble(s.weightText)
                val reps = parseNonNegativeInt(s.repsText)
                if (wDisplay <= 0.0 && reps <= 0 && s.existingSetId <= 0L) {
                    continue // skip blank newly added rows
                }
                val wKg = if (s.weightEdited) {
                    UnitConverter.toStorageKg(parseNonNegativeDouble(s.weightText), activeUnit)
                } else {
                    s.exactWeightKg
                }
                items.add(
                    PastSessionEditorEngine.EditedSetItem(
                        s.existingSetId, wKg, reps, s.setType.name, s.completed, s.notes
                    )
                )
            }
            if (items.isNotEmpty()) {
                blocks.add(PastSessionEditorEngine.EditedExerciseBlock(exName, items))
            }
        }

        val payload = PastSessionEditorEngine.EditedSessionPayload(
            sessionId, cleanName, selectedCategory.storageValue,
            startTimestamp, durationSeconds, blocks
        )

        val notesPrefs = context.getSharedPreferences(PREFS_SESSION_NOTES, Context.MODE_PRIVATE)
        val trimmedSessionNotes = sessionNotes.trim()
        if (trimmedSessionNotes.isEmpty()) {
            notesPrefs.edit().remove("session_$sessionId").apply()
        } else {
            notesPrefs.edit().putString("session_$sessionId", trimmedSessionNotes).apply()
        }

        isSaving = true
        publishUiState()
        viewModel.saveEditedPastSession(payload) { summary ->
            if (!isAdded) return@saveEditedPastSession
            UiHelper.vibrateSuccess(context)
            if (summary != null && summary.prCountInSession > 0) {
                UiHelper.showToast(
                    context,
                    getString(R.string.past_session_saved_with_pr_toast, summary.prCountInSession)
                )
            } else {
                UiHelper.showToast(context, getString(R.string.past_session_saved_toast))
            }
            dismiss()
        }
    }

    private fun toggleActiveUnit() {
        if (!isAdded) return
        val context = requireContext()
        UiHelper.vibrateClick(context)
        activeUnit = if (UnitConverter.UNIT_KG == activeUnit) UnitConverter.UNIT_LB else UnitConverter.UNIT_KG
        UnitConverter.setPreferredUnit(context, activeUnit)
        for (ex in exercises) {
            for (s in ex.sets) {
                val displayW = UnitConverter.fromStorageKg(s.exactWeightKg, activeUnit)
                s.weightText = if (displayW > 0.0) String.format(Locale.US, "%.1f", displayW) else ""
            }
        }
        publishUiState()
        UiHelper.showToast(
            context,
            getString(R.string.workout_unit_switched_toast, activeUnit.lowercase(Locale.US))
        )
    }

    private fun confirmDeleteSession() {
        if (!isAdded) return
        val context = requireContext()
        UiHelper.vibrateClick(context)
        AlertDialog.Builder(context)
            .setTitle(R.string.past_session_delete_confirm_title)
            .setMessage(R.string.past_session_delete_confirm_msg)
            .setPositiveButton(R.string.common_delete) { _, _ ->
                UiHelper.vibrateSuccess(context)
                viewModel.discardWorkoutSession(sessionId)
                UiHelper.showToast(context, getString(R.string.past_session_deleted_toast))
                dismiss()
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun nextKey(prefix: String): String = "${prefix}_${keyCounter.getAndIncrement()}"

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    companion object {
        private const val ARG_SESSION_ID = "arg_session_id"
        private const val ARG_USE_ANALYTICS_ACCENT = "arg_use_analytics_accent"
        private const val PREFS_SESSION_NOTES = "past_session_notes_prefs"

        @JvmStatic
        @JvmOverloads
        fun newInstance(sessionId: Long, useAnalyticsAccent: Boolean = false): EditPastSessionBottomSheet =
            EditPastSessionBottomSheet().apply {
                arguments = Bundle().apply {
                    putLong(ARG_SESSION_ID, sessionId)
                    putBoolean(ARG_USE_ANALYTICS_ACCENT, useAnalyticsAccent)
                }
            }

        private fun parseNonNegativeDouble(raw: String?): Double {
            if (raw.isNullOrBlank()) return 0.0
            val v = raw.trim().replace(',', '.').toDoubleOrNull() ?: return 0.0
            return if (v.isFinite() && v >= 0.0) v else 0.0
        }

        private fun parseNonNegativeInt(raw: String?): Int {
            if (raw.isNullOrBlank()) return 0
            return max(0, raw.trim().toIntOrNull() ?: 0)
        }

        private fun simpleWatcher(onChanged: (String) -> Unit): TextWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                onChanged(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
    }
}
