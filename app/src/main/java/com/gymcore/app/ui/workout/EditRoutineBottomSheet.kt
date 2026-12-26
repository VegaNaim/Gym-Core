package com.gymcore.app.ui.workout

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.MainViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.models.Routine
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.ui.WorkoutDialogsHelper
import com.gymcore.app.ui.WorkoutTimerController
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.util.ExerciseMuscleResolver
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max

/**
 * Modern Compose BottomSheet for creating or editing a workout routine,
 * matching the exact aesthetic, opaque edge-to-edge layout,
 * ⋮ overflow menu, and top-only drag dismissal of [EditPastSessionBottomSheet].
 */
class EditRoutineBottomSheet : BottomSheetDialogFragment() {

    private class ExerciseItemModel(
        val rowKey: String,
        var name: String,
        var exactWeightKg: Double,
        var weightEdited: Boolean,
        var weightText: String,
        var setsText: String,
        var repsText: String,
        var restText: String
    )

    private val keyCounter = AtomicInteger(1)
    private val uiStateLiveData = MutableLiveData(EditRoutineUiState())

    private lateinit var viewModel: MainViewModel
    private var existingRoutineId = -1L
    private var isEdit = false
    private var boundInitial = false

    private var activeUnit = UnitConverter.UNIT_KG
    private var routineName = ""
    private var nameError: String? = null
    private var selectedCategory = RoutineCategory.NONE
    private var scheduledAt = System.currentTimeMillis()
    private val exercises = ArrayList<ExerciseItemModel>()
    private var newExerciseDraft = ""
    private var newExerciseError: String? = null

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val composeView = EditRoutineComposeHost.createComposeView(
            requireContext(),
            uiStateLiveData,
            buildActions()
        )
        return GymBottomSheetHelper.wrapComposeWithDragHandle(requireContext(), composeView)
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
        // Prevent double IME shift between BottomSheetDialog window and Compose imePadding()
        // which causes Android's text cursor teardrop handle to float above TextFields.
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val context = requireContext()
        viewModel = ViewModelProvider(requireActivity())[MainViewModel::class.java]
        activeUnit = UnitConverter.getPreferredUnit(context)
        existingRoutineId = arguments?.getLong(ARG_ROUTINE_ID, -1L) ?: -1L
        isEdit = existingRoutineId > 0L

        if (!isEdit) {
            scheduledAt = System.currentTimeMillis()
            publishUiState()
            return
        }

        viewModel.routines.observe(viewLifecycleOwner) { routines ->
            if (boundInitial || routines == null) return@observe
            val match = routines.firstOrNull { it.id == existingRoutineId } ?: return@observe
            boundInitial = true
            bindExistingRoutine(match)
        }
    }

    private fun bindExistingRoutine(r: RoutineEntity) {
        routineName = r.name ?: ""
        selectedCategory = RoutineCategory.fromRaw(r.category)
        scheduledAt = if (r.scheduledOrCreatedAt > 0) r.scheduledOrCreatedAt else System.currentTimeMillis()
        exercises.clear()
        val configs = RoutineExerciseConfig.fromEntity(r.exerciseNames, r.exerciseConfigsJson)
        for (cfg in configs) {
            exercises.add(fromConfig(cfg))
        }
        publishUiState()
    }

    private fun fromConfig(cfg: RoutineExerciseConfig): ExerciseItemModel {
        val weightKg = max(0.0, cfg.targetWeightKg)
        val weightStr = formatWeightDisplay(UnitConverter.fromStorageKg(weightKg, activeUnit))
        return ExerciseItemModel(
            rowKey = "ex_${keyCounter.getAndIncrement()}",
            name = cfg.name ?: "",
            exactWeightKg = weightKg,
            weightEdited = false,
            weightText = weightStr,
            setsText = cfg.targetSets.toString(),
            repsText = cfg.targetReps ?: RoutineExerciseConfig.DEFAULT_TARGET_REPS,
            restText = WorkoutTimerController.formatRestSecondsMmSs(cfg.restSeconds)
        )
    }

    private fun buildActions(): EditRoutineActions = object : EditRoutineActions {
        override fun onToggleUnit() {
            if (!isAdded) return
            val context = requireContext()
            activeUnit = if (UnitConverter.UNIT_KG == activeUnit) {
                UnitConverter.UNIT_LB
            } else {
                UnitConverter.UNIT_KG
            }
            UnitConverter.setPreferredUnit(context, activeUnit)
            for (ex in exercises) {
                ex.weightText = formatWeightDisplay(
                    UnitConverter.fromStorageKg(ex.exactWeightKg, activeUnit)
                )
                ex.weightEdited = false
            }
            publishUiState()
        }

        override fun onRoutineNameChange(name: String) {
            routineName = name
            nameError = null
            publishUiState()
        }

        override fun onSelectCategory(categoryKey: String) {
            val clicked = RoutineCategory.selectableCategories()
                .firstOrNull { it.name == categoryKey } ?: RoutineCategory.NONE
            selectedCategory = if (selectedCategory == clicked) RoutineCategory.NONE else clicked
            publishUiState()
        }

        override fun onPickDate() {
            if (!isAdded) return
            DateTimeFormatHelper.showDatePicker(requireContext(), scheduledAt) { updated ->
                scheduledAt = updated
                publishUiState()
            }
        }

        override fun onPickTime() {
            if (!isAdded) return
            DateTimeFormatHelper.showTimePicker(requireContext(), scheduledAt) { updated ->
                scheduledAt = updated
                publishUiState()
            }
        }

        override fun onExerciseNameChange(index: Int, name: String) {
            if (index !in exercises.indices) return
            exercises[index].name = name
            publishUiState()
        }

        override fun onExerciseWeightChange(index: Int, value: String) {
            if (index !in exercises.indices) return
            val ex = exercises[index]
            ex.weightText = value
            ex.weightEdited = true
            ex.exactWeightKg = UnitConverter.toStorageKg(parseNonNegativeDouble(value), activeUnit)
            publishUiState()
        }

        override fun onExerciseSetsChange(index: Int, value: String) {
            if (index !in exercises.indices) return
            exercises[index].setsText = value
            publishUiState()
        }

        override fun onExerciseRepsChange(index: Int, value: String) {
            if (index !in exercises.indices) return
            exercises[index].repsText = value
            publishUiState()
        }

        override fun onExerciseRestChange(index: Int, value: String) {
            if (index !in exercises.indices) return
            exercises[index].restText = value
            publishUiState()
        }

        override fun onPickExerciseRest(index: Int) {
            if (!isAdded || index !in exercises.indices) return
            val ex = exercises[index]
            val currentSec = WorkoutTimerController.parseRestToSeconds(
                ex.restText, RoutineExerciseConfig.DEFAULT_REST_SECONDS
            )
            WorkoutDialogsHelper.showRestDurationPickerDialog(requireActivity(), currentSec) { pickedSec ->
                ex.restText = WorkoutTimerController.formatRestSecondsMmSs(pickedSec)
                publishUiState()
            }
        }

        override fun onEditExerciseMuscles(index: Int) {
            if (!isAdded || index !in exercises.indices) return
            val context = requireContext()
            val name = exercises[index].name.trim()
            if (name.isEmpty()) {
                UiHelper.showToast(context, getString(R.string.error_enter_exercise))
                return
            }
            CustomExerciseMusclePickerDialog.show(context, name) { primary, _ ->
                UiHelper.showToast(
                    context,
                    getString(
                        R.string.custom_muscle_picker_saved_toast,
                        name,
                        getString(primary.labelRes)
                    )
                )
            }
        }

        override fun onMoveExerciseUp(index: Int) {
            if (index <= 0 || index >= exercises.size) return
            val moved = exercises.removeAt(index)
            exercises.add(index - 1, moved)
            publishUiState()
        }

        override fun onMoveExerciseDown(index: Int) {
            if (index < 0 || index >= exercises.size - 1) return
            val moved = exercises.removeAt(index)
            exercises.add(index + 1, moved)
            publishUiState()
        }

        override fun onRemoveExercise(index: Int) {
            if (index !in exercises.indices) return
            exercises.removeAt(index)
            publishUiState()
        }

        override fun onNewExerciseDraftChange(text: String) {
            newExerciseDraft = text
            newExerciseError = null
            publishUiState()
        }

        override fun onAddNewExercise() {
            if (!isAdded) return
            val context = requireContext()
            val candidate = newExerciseDraft.trim()
            if (candidate.isEmpty()) {
                newExerciseError = getString(R.string.error_enter_exercise)
                publishUiState()
                return
            }
            exercises.add(fromConfig(RoutineExerciseConfig(candidate)))
            newExerciseDraft = ""
            newExerciseError = null
            publishUiState()
            if (ExerciseMuscleResolver.resolve(context, candidate) == null) {
                CustomExerciseMusclePickerDialog.showFull(
                    context, candidate
                ) { primary, _, _, _ ->
                    UiHelper.showToast(
                        context,
                        getString(
                            R.string.custom_muscle_picker_saved_toast,
                            candidate,
                            getString(primary.labelRes)
                        )
                    )
                }
            }
        }

        override fun onCancel() {
            dismiss()
        }

        override fun onSave() {
            saveRoutine()
        }
    }

    private fun saveRoutine() {
        if (!isAdded) return
        val context = requireContext()
        val updatedName = routineName.trim()
        if (updatedName.isEmpty()) {
            nameError = getString(R.string.error_routine_name_empty)
            publishUiState()
            return
        }

        val updatedConfigs = ArrayList<RoutineExerciseConfig>()
        for (ex in exercises) {
            val cleanEx = ex.name.trim()
            if (cleanEx.isEmpty()) continue
            if (isEdit) {
                var sets = RoutineExerciseConfig.DEFAULT_TARGET_SETS
                try {
                    val rawSets = ex.setsText.trim()
                    if (rawSets.isNotEmpty()) sets = rawSets.toInt()
                } catch (_: NumberFormatException) {
                }
                val reps = ex.repsText.trim()
                val restSec = WorkoutTimerController.parseRestToSeconds(
                    ex.restText, RoutineExerciseConfig.DEFAULT_REST_SECONDS
                )
                val weightKg = if (ex.weightEdited) {
                    UnitConverter.toStorageKg(parseNonNegativeDouble(ex.weightText), activeUnit)
                } else {
                    ex.exactWeightKg
                }
                updatedConfigs.add(RoutineExerciseConfig(cleanEx, sets, reps, restSec, weightKg))
            } else {
                updatedConfigs.add(RoutineExerciseConfig(cleanEx))
            }
        }
        val pending = newExerciseDraft.trim()
        if (pending.isNotEmpty()) {
            updatedConfigs.add(RoutineExerciseConfig(pending))
        }

        UiHelper.vibrateSuccess(context)
        if (isEdit) {
            viewModel.updateRoutineWithConfigs(
                existingRoutineId,
                updatedName,
                updatedConfigs,
                selectedCategory.storageValue,
                scheduledAt
            )
            UiHelper.showToast(context, getString(R.string.toast_routine_updated))
        } else {
            viewModel.createRoutineWithConfigs(
                updatedName,
                "",
                updatedConfigs,
                selectedCategory.storageValue,
                scheduledAt
            ) { id ->
                if (id != null && id != -1L && isAdded) {
                    UiHelper.showToast(requireContext(), getString(R.string.toast_routine_saved))
                }
            }
        }
        dismiss()
    }

    private fun publishUiState() {
        if (!isAdded) return
        val unitLower = activeUnit.lowercase(Locale.US)
        val catUis = RoutineCategory.selectableCategories().map { cat ->
            EditRoutineCategoryUi(
                cat.name,
                getString(cat.labelRes),
                cat == selectedCategory
            )
        }
        val exUis = exercises.mapIndexed { i, ex ->
            EditRoutineExerciseUi(
                ex.rowKey,
                ex.name,
                ex.weightText,
                ex.setsText,
                ex.repsText,
                ex.restText,
                i > 0,
                i < exercises.size - 1
            )
        }
        uiStateLiveData.value = EditRoutineUiState(
            isEdit,
            routineName,
            nameError,
            unitLower,
            catUis,
            DateTimeFormatHelper.formatDateOnly(scheduledAt),
            DateTimeFormatHelper.formatTimeOnly(scheduledAt),
            exUis,
            newExerciseDraft,
            newExerciseError
        )
    }

    companion object {
        private const val ARG_ROUTINE_ID = "arg_routine_id"

        @JvmStatic
        fun newInstance(existingRoutine: Routine?): EditRoutineBottomSheet {
            val sheet = EditRoutineBottomSheet()
            if (existingRoutine != null) {
                sheet.arguments = Bundle().apply {
                    putLong(ARG_ROUTINE_ID, existingRoutine.id)
                }
            }
            return sheet
        }

        private fun parseNonNegativeDouble(raw: String?): Double {
            if (raw.isNullOrBlank()) return 0.0
            return try {
                max(0.0, raw.trim().replace(',', '.').toDouble())
            } catch (_: NumberFormatException) {
                0.0
            }
        }

        private fun formatWeightDisplay(value: Double): String {
            if (value <= 0.0) return ""
            return if (abs(value - Math.rint(value)) < 0.05) {
                String.format(Locale.US, "%.0f", value)
            } else {
                String.format(Locale.US, "%.1f", value)
            }
        }
    }
}
