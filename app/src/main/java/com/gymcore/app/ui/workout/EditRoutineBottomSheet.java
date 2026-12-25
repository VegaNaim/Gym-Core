package com.gymcore.app.ui.workout;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gymcore.app.MainViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.models.Routine;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.GymBottomSheetHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Modern Compose BottomSheet for creating or editing a workout routine,
 * matching the exact aesthetic, opaque edge-to-edge layout, interactive neon scrollbar,
 * ⋮ overflow menu, and top-only drag dismissal of {@link EditPastSessionBottomSheet}.
 */
public class EditRoutineBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_ROUTINE_ID = "arg_routine_id";

    public static EditRoutineBottomSheet newInstance(@Nullable Routine existingRoutine) {
        EditRoutineBottomSheet sheet = new EditRoutineBottomSheet();
        if (existingRoutine != null) {
            Bundle args = new Bundle();
            args.putLong(ARG_ROUTINE_ID, existingRoutine.id);
            sheet.setArguments(args);
        }
        return sheet;
    }

    private static final class ExerciseItemModel {
        final String rowKey;
        String name;
        double exactWeightKg;
        boolean weightEdited;
        String weightText;
        String setsText;
        String repsText;
        String restText;

        ExerciseItemModel(String rowKey, String name, double exactWeightKg, boolean weightEdited,
                          String weightText, String setsText, String repsText, String restText) {
            this.rowKey = rowKey;
            this.name = name;
            this.exactWeightKg = exactWeightKg;
            this.weightEdited = weightEdited;
            this.weightText = weightText;
            this.setsText = setsText;
            this.repsText = repsText;
            this.restText = restText;
        }
    }

    private final AtomicInteger keyCounter = new AtomicInteger(1);
    private final MutableLiveData<EditRoutineUiState> uiStateLiveData =
            new MutableLiveData<>(new EditRoutineUiState());

    private MainViewModel viewModel;
    private long existingRoutineId = -1L;
    private boolean isEdit = false;
    private boolean boundInitial = false;

    private String activeUnit = UnitConverter.UNIT_KG;
    private String routineName = "";
    @Nullable
    private String nameError = null;
    private RoutineCategory selectedCategory = RoutineCategory.NONE;
    private long scheduledAt = System.currentTimeMillis();
    private final List<ExerciseItemModel> exercises = new ArrayList<>();
    private String newExerciseDraft = "";
    @Nullable
    private String newExerciseError = null;

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View composeView = EditRoutineComposeHost.createComposeView(
                requireContext(),
                uiStateLiveData,
                buildActions());
        return GymBottomSheetHelper.wrapComposeWithDragHandle(requireContext(), composeView);
    }

    @Override
    public void onStart() {
        super.onStart();
        GymBottomSheetHelper.configure(getDialog(), null);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        activeUnit = UnitConverter.getPreferredUnit(context);
        existingRoutineId = getArguments() != null ? getArguments().getLong(ARG_ROUTINE_ID, -1L) : -1L;
        isEdit = existingRoutineId > 0L;

        if (!isEdit) {
            scheduledAt = System.currentTimeMillis();
            publishUiState();
            return;
        }

        viewModel.getRoutines().observe(getViewLifecycleOwner(), routines -> {
            if (boundInitial || routines == null) return;
            for (RoutineEntity r : routines) {
                if (r.id == existingRoutineId) {
                    boundInitial = true;
                    bindExistingRoutine(r);
                    return;
                }
            }
        });
    }

    private void bindExistingRoutine(@NonNull RoutineEntity r) {
        routineName = r.name != null ? r.name : "";
        selectedCategory = RoutineCategory.fromRaw(r.category);
        scheduledAt = r.scheduledOrCreatedAt > 0 ? r.scheduledOrCreatedAt : System.currentTimeMillis();
        exercises.clear();
        List<RoutineExerciseConfig> configs =
                RoutineExerciseConfig.fromEntity(r.exerciseNames, r.exerciseConfigsJson);
        for (RoutineExerciseConfig cfg : configs) {
            exercises.add(fromConfig(cfg));
        }
        publishUiState();
    }

    private ExerciseItemModel fromConfig(@NonNull RoutineExerciseConfig cfg) {
        double weightKg = Math.max(0.0, cfg.targetWeightKg);
        String weightStr = formatWeightDisplay(UnitConverter.fromStorageKg(weightKg, activeUnit));
        return new ExerciseItemModel(
                "ex_" + keyCounter.getAndIncrement(),
                cfg.name != null ? cfg.name : "",
                weightKg,
                false,
                weightStr,
                String.valueOf(cfg.targetSets),
                cfg.targetReps != null ? cfg.targetReps : RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                WorkoutTimerController.formatRestSecondsMmSs(cfg.restSeconds)
        );
    }

    private EditRoutineActions buildActions() {
        return new EditRoutineActions() {
            @Override
            public void onToggleUnit() {
                if (!isAdded()) return;
                Context context = requireContext();
                activeUnit = UnitConverter.UNIT_KG.equals(activeUnit)
                        ? UnitConverter.UNIT_LB : UnitConverter.UNIT_KG;
                UnitConverter.setPreferredUnit(context, activeUnit);
                for (ExerciseItemModel ex : exercises) {
                    ex.weightText = formatWeightDisplay(
                            UnitConverter.fromStorageKg(ex.exactWeightKg, activeUnit));
                    ex.weightEdited = false;
                }
                publishUiState();
            }

            @Override
            public void onRoutineNameChange(@NonNull String name) {
                routineName = name;
                nameError = null;
                publishUiState();
            }

            @Override
            public void onSelectCategory(@NonNull String categoryKey) {
                RoutineCategory clicked = RoutineCategory.NONE;
                for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
                    if (cat.name().equals(categoryKey)) {
                        clicked = cat;
                        break;
                    }
                }
                selectedCategory = (selectedCategory == clicked) ? RoutineCategory.NONE : clicked;
                publishUiState();
            }

            @Override
            public void onPickDate() {
                if (!isAdded()) return;
                DateTimeFormatHelper.showDatePicker(requireContext(), scheduledAt, updated -> {
                    scheduledAt = updated;
                    publishUiState();
                });
            }

            @Override
            public void onPickTime() {
                if (!isAdded()) return;
                DateTimeFormatHelper.showTimePicker(requireContext(), scheduledAt, updated -> {
                    scheduledAt = updated;
                    publishUiState();
                });
            }

            @Override
            public void onExerciseNameChange(int index, @NonNull String name) {
                if (index < 0 || index >= exercises.size()) return;
                exercises.get(index).name = name;
                publishUiState();
            }

            @Override
            public void onExerciseWeightChange(int index, @NonNull String value) {
                if (index < 0 || index >= exercises.size()) return;
                ExerciseItemModel ex = exercises.get(index);
                ex.weightText = value;
                ex.weightEdited = true;
                ex.exactWeightKg = UnitConverter.toStorageKg(parseNonNegativeDouble(value), activeUnit);
                publishUiState();
            }

            @Override
            public void onExerciseSetsChange(int index, @NonNull String value) {
                if (index < 0 || index >= exercises.size()) return;
                exercises.get(index).setsText = value;
                publishUiState();
            }

            @Override
            public void onExerciseRepsChange(int index, @NonNull String value) {
                if (index < 0 || index >= exercises.size()) return;
                exercises.get(index).repsText = value;
                publishUiState();
            }

            @Override
            public void onExerciseRestChange(int index, @NonNull String value) {
                if (index < 0 || index >= exercises.size()) return;
                exercises.get(index).restText = value;
                publishUiState();
            }

            @Override
            public void onPickExerciseRest(int index) {
                if (!isAdded() || index < 0 || index >= exercises.size()) return;
                ExerciseItemModel ex = exercises.get(index);
                int currentSec = WorkoutTimerController.parseRestToSeconds(
                        ex.restText, RoutineExerciseConfig.DEFAULT_REST_SECONDS);
                WorkoutDialogsHelper.showRestDurationPickerDialog(requireActivity(), currentSec, pickedSec -> {
                    ex.restText = WorkoutTimerController.formatRestSecondsMmSs(pickedSec);
                    publishUiState();
                });
            }

            @Override
            public void onEditExerciseMuscles(int index) {
                if (!isAdded() || index < 0 || index >= exercises.size()) return;
                Context context = requireContext();
                String name = exercises.get(index).name.trim();
                if (name.isEmpty()) {
                    UiHelper.showToast(context, getString(R.string.error_enter_exercise));
                    return;
                }
                CustomExerciseMusclePickerDialog.show(context, name, (primary, sec) ->
                        UiHelper.showToast(context, getString(
                                R.string.custom_muscle_picker_saved_toast,
                                name, getString(primary.labelRes))));
            }

            @Override
            public void onMoveExerciseUp(int index) {
                if (index <= 0 || index >= exercises.size()) return;
                ExerciseItemModel moved = exercises.remove(index);
                exercises.add(index - 1, moved);
                publishUiState();
            }

            @Override
            public void onMoveExerciseDown(int index) {
                if (index < 0 || index >= exercises.size() - 1) return;
                ExerciseItemModel moved = exercises.remove(index);
                exercises.add(index + 1, moved);
                publishUiState();
            }

            @Override
            public void onRemoveExercise(int index) {
                if (index < 0 || index >= exercises.size()) return;
                exercises.remove(index);
                publishUiState();
            }

            @Override
            public void onNewExerciseDraftChange(@NonNull String text) {
                newExerciseDraft = text;
                newExerciseError = null;
                publishUiState();
            }

            @Override
            public void onAddNewExercise() {
                if (!isAdded()) return;
                Context context = requireContext();
                String candidate = newExerciseDraft.trim();
                if (candidate.isEmpty()) {
                    newExerciseError = getString(R.string.error_enter_exercise);
                    publishUiState();
                    return;
                }
                exercises.add(fromConfig(new RoutineExerciseConfig(candidate)));
                newExerciseDraft = "";
                newExerciseError = null;
                publishUiState();
                if (ExerciseMuscleResolver.resolve(context, candidate) == null) {
                    CustomExerciseMusclePickerDialog.showFull(
                            context, candidate, (primary, sec, equipKey, notes) ->
                                    UiHelper.showToast(context, getString(
                                            R.string.custom_muscle_picker_saved_toast,
                                            candidate, getString(primary.labelRes))));
                }
            }

            @Override
            public void onCancel() {
                dismiss();
            }

            @Override
            public void onSave() {
                saveRoutine();
            }
        };
    }

    private void saveRoutine() {
        if (!isAdded()) return;
        Context context = requireContext();
        String updatedName = routineName == null ? "" : routineName.trim();
        if (updatedName.isEmpty()) {
            nameError = getString(R.string.error_routine_name_empty);
            publishUiState();
            return;
        }

        List<RoutineExerciseConfig> updatedConfigs = new ArrayList<>();
        for (ExerciseItemModel ex : exercises) {
            String cleanEx = ex.name == null ? "" : ex.name.trim();
            if (cleanEx.isEmpty()) continue;
            if (isEdit) {
                int sets = RoutineExerciseConfig.DEFAULT_TARGET_SETS;
                try {
                    String rawSets = ex.setsText == null ? "" : ex.setsText.trim();
                    if (!rawSets.isEmpty()) sets = Integer.parseInt(rawSets);
                } catch (NumberFormatException ignored) {
                }
                String reps = ex.repsText == null ? "" : ex.repsText.trim();
                int restSec = WorkoutTimerController.parseRestToSeconds(
                        ex.restText, RoutineExerciseConfig.DEFAULT_REST_SECONDS);
                double weightKg = ex.weightEdited
                        ? UnitConverter.toStorageKg(parseNonNegativeDouble(ex.weightText), activeUnit)
                        : ex.exactWeightKg;
                updatedConfigs.add(new RoutineExerciseConfig(cleanEx, sets, reps, restSec, weightKg));
            } else {
                updatedConfigs.add(new RoutineExerciseConfig(cleanEx));
            }
        }
        String pending = newExerciseDraft == null ? "" : newExerciseDraft.trim();
        if (!pending.isEmpty()) {
            updatedConfigs.add(new RoutineExerciseConfig(pending));
        }

        UiHelper.vibrateSuccess(context);
        if (isEdit) {
            viewModel.updateRoutineWithConfigs(
                    existingRoutineId,
                    updatedName,
                    updatedConfigs,
                    selectedCategory.getStorageValue(),
                    scheduledAt);
            UiHelper.showToast(context, getString(R.string.toast_routine_updated));
        } else {
            viewModel.createRoutineWithConfigs(
                    updatedName,
                    "",
                    updatedConfigs,
                    selectedCategory.getStorageValue(),
                    scheduledAt,
                    id -> {
                        if (id != null && id != -1L && isAdded()) {
                            UiHelper.showToast(requireContext(),
                                    getString(R.string.toast_routine_saved));
                        }
                    });
        }
        dismiss();
    }

    private void publishUiState() {
        if (!isAdded()) return;
        String unitLower = activeUnit.toLowerCase(Locale.US);
        List<EditRoutineCategoryUi> catUis = new ArrayList<>();
        for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
            catUis.add(new EditRoutineCategoryUi(
                    cat.name(),
                    getString(cat.getLabelRes()),
                    cat == selectedCategory));
        }
        List<EditRoutineExerciseUi> exUis = new ArrayList<>(exercises.size());
        for (int i = 0; i < exercises.size(); i++) {
            ExerciseItemModel ex = exercises.get(i);
            exUis.add(new EditRoutineExerciseUi(
                    ex.rowKey,
                    ex.name,
                    ex.weightText,
                    ex.setsText,
                    ex.repsText,
                    ex.restText,
                    i > 0,
                    i < exercises.size() - 1));
        }
        uiStateLiveData.setValue(new EditRoutineUiState(
                isEdit,
                routineName,
                nameError,
                unitLower,
                catUis,
                DateTimeFormatHelper.formatDateOnly(scheduledAt),
                DateTimeFormatHelper.formatTimeOnly(scheduledAt),
                exUis,
                newExerciseDraft,
                newExerciseError));
    }

    private static double parseNonNegativeDouble(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0.0;
        try {
            double v = Double.parseDouble(raw.trim().replace(',', '.'));
            return Math.max(0.0, v);
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static String formatWeightDisplay(double value) {
        if (value <= 0.0) return "";
        if (Math.abs(value - Math.rint(value)) < 0.05) {
            return String.format(Locale.US, "%.0f", value);
        }
        return String.format(Locale.US, "%.1f", value);
    }
}
