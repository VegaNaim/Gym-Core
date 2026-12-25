package com.gymcore.app.ui.workout;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.AnalyticsViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.ui.analytics.EditPastSessionActions;
import com.gymcore.app.ui.analytics.EditPastSessionCategoryUi;
import com.gymcore.app.ui.analytics.EditPastSessionComposeHost;
import com.gymcore.app.ui.analytics.EditPastSessionUiState;
import com.gymcore.app.ui.analytics.EditableExerciseBlockUi;
import com.gymcore.app.ui.analytics.EditableSetRowUi;
import com.gymcore.app.util.CustomExerciseMuscleStore;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.util.PastSessionEditorEngine;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Full-featured modal editor for completed workout sessions, rendered with Jetpack Compose
 * ({@link EditPastSessionComposeHost}) while keeping all loading, pickers, confirmations,
 * and atomic {@link PastSessionEditorEngine} persistence in Java.
 */
public class EditPastSessionBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_SESSION_ID = "arg_session_id";
    private static final String PREFS_SESSION_NOTES = "past_session_notes_prefs";

    public static EditPastSessionBottomSheet newInstance(long sessionId) {
        EditPastSessionBottomSheet sheet = new EditPastSessionBottomSheet();
        Bundle args = new Bundle();
        args.putLong(ARG_SESSION_ID, sessionId);
        sheet.setArguments(args);
        return sheet;
    }

    private static final class EditableSetModel {
        final String rowKey;
        final long existingSetId;
        double exactWeightKg;
        boolean weightEdited;
        String weightText;
        String repsText;
        SetType setType;
        boolean completed;
        String notes;

        EditableSetModel(String rowKey, long existingSetId, double exactWeightKg, boolean weightEdited,
                         String weightText, String repsText,
                         SetType setType, boolean completed, String notes) {
            this.rowKey = rowKey;
            this.existingSetId = existingSetId;
            this.exactWeightKg = exactWeightKg;
            this.weightEdited = weightEdited;
            this.weightText = weightText;
            this.repsText = repsText;
            this.setType = setType;
            this.completed = completed;
            this.notes = notes;
        }
    }

    private static final class EditableExerciseModel {
        final String blockKey;
        String exerciseName;
        final List<EditableSetModel> sets = new ArrayList<>();

        EditableExerciseModel(String blockKey, String exerciseName) {
            this.blockKey = blockKey;
            this.exerciseName = exerciseName;
        }
    }

    private final AtomicInteger keyCounter = new AtomicInteger(1);
    private final MutableLiveData<EditPastSessionUiState> uiStateLiveData =
            new MutableLiveData<>(new EditPastSessionUiState());

    private AnalyticsViewModel viewModel;
    private long sessionId;
    private String activeUnit = UnitConverter.UNIT_KG;

    private String sessionName = "";
    @Nullable
    private String nameError = null;
    private RoutineCategory selectedCategory = RoutineCategory.NONE;
    private long startTimestamp;
    private long endTimestamp;
    private long durationSeconds;
    private String sessionNotes = "";
    private boolean isSaving = false;
    private boolean hasUnsavedChanges = false;
    private boolean lastDraggableState = true;
    private final List<EditableExerciseModel> exercises = new ArrayList<>();

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return EditPastSessionComposeHost.createComposeView(
                requireContext(),
                uiStateLiveData,
                buildActions());
    }

    @Override
    public void onStart() {
        super.onStart();
        DialogInsetsHelper.configureBottomSheet(getDialog(), null);
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog bsd = (BottomSheetDialog) getDialog();
            bsd.setCanceledOnTouchOutside(true);
            View sheet = bsd.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setDraggable(lastDraggableState);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        }
    }

    private void updateSheetDraggable(boolean draggable) {
        if (lastDraggableState == draggable) return;
        lastDraggableState = draggable;
        if (getDialog() instanceof BottomSheetDialog) {
            View sheet = ((BottomSheetDialog) getDialog())
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior.from(sheet).setDraggable(draggable);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        viewModel = new ViewModelProvider(this).get(AnalyticsViewModel.class);
        activeUnit = UnitConverter.getPreferredUnit(context);
        sessionId = getArguments() != null ? getArguments().getLong(ARG_SESSION_ID, -1L) : -1L;

        if (sessionId <= 0L) {
            dismiss();
            return;
        }

        SharedPreferences notesPrefs = context.getSharedPreferences(PREFS_SESSION_NOTES, Context.MODE_PRIVATE);
        sessionNotes = notesPrefs.getString("session_" + sessionId, "");

        viewModel.loadSessionForEdit(sessionId, loaded -> {
            if (!isAdded()) return;
            if (loaded == null) {
                dismiss();
                return;
            }
            bindLoadedSession(loaded);
        });
    }

    private EditPastSessionActions buildActions() {
        return new EditPastSessionActions() {
            @Override
            public void onToggleUnit() {
                toggleActiveUnit();
            }

            @Override
            public void onSessionNameChange(@NonNull String name) {
                sessionName = name;
                nameError = null;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onSelectCategory(@NonNull String categoryKey) {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                RoutineCategory clicked = RoutineCategory.NONE;
                for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
                    if (cat.name().equals(categoryKey)) {
                        clicked = cat;
                        break;
                    }
                }
                selectedCategory = (selectedCategory == clicked) ? RoutineCategory.NONE : clicked;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onPickStartDate() {
                if (!isAdded()) return;
                DateTimeFormatHelper.showDatePicker(requireContext(), startTimestamp, updated -> {
                    startTimestamp = updated;
                    endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                            startTimestamp, durationSeconds);
                    hasUnsavedChanges = true;
                    publishUiState();
                });
            }

            @Override
            public void onPickStartTime() {
                if (!isAdded()) return;
                DateTimeFormatHelper.showTimePicker(requireContext(), startTimestamp, updated -> {
                    startTimestamp = updated;
                    endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                            startTimestamp, durationSeconds);
                    hasUnsavedChanges = true;
                    publishUiState();
                });
            }

            @Override
            public void onPickDuration() {
                if (!isAdded()) return;
                showDurationPickerDialog();
            }

            @Override
            public void onPickEndTime() {
                if (!isAdded()) return;
                DateTimeFormatHelper.showTimePicker(requireContext(), endTimestamp, pickedEnd -> {
                    endTimestamp = pickedEnd;
                    durationSeconds = PastSessionEditorEngine.computeDurationSecondsFromEnd(
                            startTimestamp, endTimestamp);
                    hasUnsavedChanges = true;
                    publishUiState();
                });
            }

            @Override
            public void onAddExercise() {
                if (!isAdded()) return;
                UiHelper.vibrateClick(requireContext());
                showAddExerciseToPastSessionDialog();
            }

            @Override
            public void onRenameExercise(int exerciseIndex, @NonNull String newName) {
                if (exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                exercises.get(exerciseIndex).exerciseName = newName;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onEditExerciseMuscles(int exerciseIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                Context context = requireContext();
                UiHelper.vibrateClick(context);
                String name = exercises.get(exerciseIndex).exerciseName.trim();
                if (name.isEmpty()) return;
                CustomExerciseMusclePickerDialog.show(context, name, (primary, sec) ->
                        UiHelper.showToast(context, getString(
                                R.string.custom_muscle_picker_saved_toast,
                                name, getString(primary.labelRes))));
            }

            @Override
            public void onMoveExerciseUp(int exerciseIndex) {
                if (!isAdded() || exerciseIndex <= 0 || exerciseIndex >= exercises.size()) return;
                UiHelper.vibrateClick(requireContext());
                EditableExerciseModel moved = exercises.remove(exerciseIndex);
                exercises.add(exerciseIndex - 1, moved);
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onMoveExerciseDown(int exerciseIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size() - 1) return;
                UiHelper.vibrateClick(requireContext());
                EditableExerciseModel moved = exercises.remove(exerciseIndex);
                exercises.add(exerciseIndex + 1, moved);
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onRemoveExercise(int exerciseIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                Context context = requireContext();
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                UiHelper.vibrateClick(context);
                if (ex.sets.isEmpty()) {
                    exercises.remove(exerciseIndex);
                    hasUnsavedChanges = true;
                    publishUiState();
                    return;
                }
                new AlertDialog.Builder(context)
                        .setTitle(R.string.dialog_remove_exercise_title)
                        .setMessage(getString(R.string.dialog_remove_exercise_message, ex.exerciseName))
                        .setPositiveButton(R.string.common_remove, (d, w) -> {
                            UiHelper.vibrateSuccess(context);
                            if (exerciseIndex < exercises.size()) {
                                exercises.remove(exerciseIndex);
                                hasUnsavedChanges = true;
                                publishUiState();
                            }
                        })
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
            }

            @Override
            public void onPickSetType(int exerciseIndex, int setIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (setIndex < 0 || setIndex >= ex.sets.size()) return;
                EditableSetModel set = ex.sets.get(setIndex);
                UiHelper.vibrateClick(requireContext());
                WorkoutDialogsHelper.showSetTypePickerDialog(requireActivity(), set.setType, picked -> {
                    set.setType = picked;
                    hasUnsavedChanges = true;
                    publishUiState();
                });
            }

            @Override
            public void onWeightChange(int exerciseIndex, int setIndex, @NonNull String weight) {
                if (exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (setIndex < 0 || setIndex >= ex.sets.size()) return;
                EditableSetModel set = ex.sets.get(setIndex);
                set.weightText = weight;
                set.weightEdited = true;
                set.exactWeightKg = UnitConverter.toStorageKg(parseNonNegativeDouble(weight), activeUnit);
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onRepsChange(int exerciseIndex, int setIndex, @NonNull String reps) {
                if (exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (setIndex < 0 || setIndex >= ex.sets.size()) return;
                ex.sets.get(setIndex).repsText = reps;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onToggleSetCompleted(int exerciseIndex, int setIndex, boolean completed) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (setIndex < 0 || setIndex >= ex.sets.size()) return;
                UiHelper.vibrateClick(requireContext());
                ex.sets.get(setIndex).completed = completed;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onSetNoteChange(int exerciseIndex, int setIndex, @NonNull String note) {
                if (exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (setIndex < 0 || setIndex >= ex.sets.size()) return;
                ex.sets.get(setIndex).notes = note;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onAddSet(int exerciseIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                UiHelper.vibrateClick(requireContext());
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                double copyKg = ex.sets.isEmpty() ? 0.0 : ex.sets.get(ex.sets.size() - 1).exactWeightKg;
                String copyW = ex.sets.isEmpty() ? "" : ex.sets.get(ex.sets.size() - 1).weightText;
                String copyR = ex.sets.isEmpty() ? "" : ex.sets.get(ex.sets.size() - 1).repsText;
                ex.sets.add(new EditableSetModel(
                        nextKey("set"), -1L, copyKg, true, copyW, copyR, SetType.NORMAL, true, ""));
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onPromptRemoveSet(int exerciseIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (ex.sets.isEmpty()) return;
                showPickSetToRemoveDialog(exerciseIndex, ex);
            }

            @Override
            public void onRemoveSpecificSet(int exerciseIndex, int setIndex) {
                if (!isAdded() || exerciseIndex < 0 || exerciseIndex >= exercises.size()) return;
                EditableExerciseModel ex = exercises.get(exerciseIndex);
                if (setIndex < 0 || setIndex >= ex.sets.size()) return;
                UiHelper.vibrateClick(requireContext());
                ex.sets.remove(setIndex);
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onSessionNotesChange(@NonNull String notes) {
                sessionNotes = notes;
                hasUnsavedChanges = true;
                publishUiState();
            }

            @Override
            public void onCancel() {
                if (!isAdded()) return;
                Context context = requireContext();
                UiHelper.vibrateClick(context);
                if (!hasUnsavedChanges) {
                    dismiss();
                    return;
                }
                new AlertDialog.Builder(context)
                        .setTitle(R.string.past_session_discard_title)
                        .setMessage(R.string.past_session_discard_msg)
                        .setPositiveButton(R.string.common_discard, (d, w) -> dismiss())
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
            }

            @Override
            public void onSave() {
                saveChanges();
            }

            @Override
            public void onDeleteSession() {
                confirmDeleteSession();
            }

            @Override
            public void onScrollAtTopChanged(boolean atTop) {
                updateSheetDraggable(atTop);
            }
        };
    }

    private void bindLoadedSession(@NonNull PastSessionEditorEngine.LoadedSession loaded) {
        sessionName = loaded.session.sessionName != null ? loaded.session.sessionName : "";
        nameError = null;
        selectedCategory = RoutineCategory.fromRaw(loaded.session.category);
        startTimestamp = loaded.session.startTimestamp != null && loaded.session.startTimestamp > 0L
                ? loaded.session.startTimestamp : loaded.session.updatedAt;
        durationSeconds = PastSessionEditorEngine.clampDuration(loaded.session.durationSeconds);
        endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                startTimestamp, durationSeconds);

        exercises.clear();
        for (PastSessionEditorEngine.EditedExerciseBlock block : loaded.exercises) {
            EditableExerciseModel ex = new EditableExerciseModel(nextKey("ex"), block.exerciseName);
            for (PastSessionEditorEngine.EditedSetItem s : block.sets) {
                double displayW = UnitConverter.fromStorageKg(s.weightKg, activeUnit);
                String wStr = displayW > 0.0 ? String.format(Locale.US, "%.1f", displayW) : "";
                String rStr = s.reps > 0 ? String.valueOf(s.reps) : "";
                ex.sets.add(new EditableSetModel(
                        nextKey("set"), s.existingSetId, s.weightKg, false, wStr, rStr,
                        SetType.fromValue(s.setType), s.isCompleted, s.notes));
            }
            exercises.add(ex);
        }
        hasUnsavedChanges = false;
        publishUiState();
    }

    private void publishUiState() {
        if (!isAdded()) return;
        String unitLower = activeUnit.toLowerCase(Locale.US);

        List<EditPastSessionCategoryUi> categoryUis = new ArrayList<>();
        for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
            categoryUis.add(new EditPastSessionCategoryUi(
                    cat.name(),
                    getString(cat.getLabelRes()),
                    cat == selectedCategory));
        }

        List<EditableExerciseBlockUi> blockUis = new ArrayList<>(exercises.size());
        for (int i = 0; i < exercises.size(); i++) {
            EditableExerciseModel ex = exercises.get(i);
            List<EditableSetRowUi> setUis = new ArrayList<>(ex.sets.size());
            for (int sIdx = 0; sIdx < ex.sets.size(); sIdx++) {
                EditableSetModel s = ex.sets.get(sIdx);
                setUis.add(new EditableSetRowUi(
                        s.rowKey,
                        sIdx + 1,
                        getString(s.setType.getLabelRes()),
                        s.setType == SetType.WARMUP,
                        s.weightText,
                        s.repsText,
                        s.completed,
                        s.notes));
            }
            blockUis.add(new EditableExerciseBlockUi(
                    ex.blockKey,
                    ex.exerciseName,
                    i > 0,
                    i < exercises.size() - 1,
                    setUis));
        }

        uiStateLiveData.setValue(new EditPastSessionUiState(
                sessionName,
                nameError,
                unitLower,
                categoryUis,
                DateTimeFormatHelper.formatDateOnly(startTimestamp),
                DateTimeFormatHelper.formatTimeOnly(startTimestamp),
                PastSessionEditorEngine.formatDurationHms(durationSeconds),
                getString(R.string.past_session_end_time_btn,
                        DateTimeFormatHelper.formatTimeOnly(endTimestamp)),
                blockUis,
                sessionNotes,
                isSaving));
    }

    private void showPickSetToRemoveDialog(int exerciseIndex, @NonNull EditableExerciseModel ex) {
        Context context = requireContext();
        UiHelper.vibrateClick(context);
        String unitSuffix = UnitConverter.UNIT_LB.equals(activeUnit) ? "lb" : "kg";
        CharSequence[] items = new CharSequence[ex.sets.size()];
        for (int i = 0; i < ex.sets.size(); i++) {
            EditableSetModel s = ex.sets.get(i);
            boolean hasData = !s.weightText.trim().isEmpty() || !s.repsText.trim().isEmpty();
            if (hasData) {
                items[i] = getString(
                        R.string.workout_remove_set_row_format,
                        i + 1,
                        s.weightText.trim().isEmpty() ? "0" : s.weightText.trim(),
                        unitSuffix,
                        s.repsText.trim().isEmpty() ? "0" : s.repsText.trim());
            } else {
                items[i] = getString(R.string.workout_remove_set_row_empty, i + 1);
            }
        }

        new AlertDialog.Builder(context)
                .setTitle(getString(R.string.workout_remove_set_dialog_title, ex.exerciseName))
                .setItems(items, (dialog, which) -> {
                    if (exerciseIndex < exercises.size() && which >= 0 && which < ex.sets.size()) {
                        UiHelper.vibrateSuccess(context);
                        ex.sets.remove(which);
                        hasUnsavedChanges = true;
                        publishUiState();
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showDurationPickerDialog() {
        Context context = requireContext();
        long currentDuration = PastSessionEditorEngine.clampDuration(durationSeconds);
        int hours = (int) (currentDuration / 3600L);
        int minutes = (int) ((currentDuration % 3600L) / 60L);
        int seconds = (int) (currentDuration % 60L);

        ContextThemeWrapper dialogContext = new ContextThemeWrapper(
                context, R.style.ThemeOverlay_GymCore_DarkDialog);
        LinearLayout pickerRow = new LinearLayout(dialogContext);
        pickerRow.setGravity(Gravity.CENTER);
        pickerRow.setOrientation(LinearLayout.HORIZONTAL);

        NumberPicker hourPicker = addDurationPickerColumn(
                dialogContext, pickerRow, R.string.past_session_duration_hours, 72, hours);
        addDurationPickerSeparator(dialogContext, pickerRow);
        NumberPicker minutePicker = addDurationPickerColumn(
                dialogContext, pickerRow, R.string.past_session_duration_minutes, 59, minutes);
        addDurationPickerSeparator(dialogContext, pickerRow);
        NumberPicker secondPicker = addDurationPickerColumn(
                dialogContext, pickerRow, R.string.past_session_duration_seconds, 59, seconds);

        hourPicker.setOnValueChangedListener((picker, oldValue, newValue) ->
                updateDurationPickerMaximum(hourPicker, minutePicker, secondPicker));
        minutePicker.setOnValueChangedListener((picker, oldValue, newValue) ->
                updateDurationPickerMaximum(hourPicker, minutePicker, secondPicker));
        secondPicker.setOnValueChangedListener((picker, oldValue, newValue) ->
                updateDurationPickerMaximum(hourPicker, minutePicker, secondPicker));

        int horizontalPadding = dp(context, 20);
        int verticalPadding = dp(context, 8);
        pickerRow.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);

        AlertDialog dialog = new AlertDialog.Builder(dialogContext)
                .setTitle(R.string.past_session_duration_picker_title)
                .setView(pickerRow)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_ok, (ignored, which) -> {
                    durationSeconds = (hourPicker.getValue() * 3600L)
                            + (minutePicker.getValue() * 60L)
                            + secondPicker.getValue();
                    startTimestamp = PastSessionEditorEngine.computeStartTimestampFromEnd(
                            endTimestamp, durationSeconds);
                    hasUnsavedChanges = true;
                    publishUiState();
                })
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                ContextCompat.getColor(context, R.color.text_primary));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(
                ContextCompat.getColor(context, R.color.text_primary));
    }

    private NumberPicker addDurationPickerColumn(Context context, LinearLayout row,
                                                 int labelResource, int maxValue, int initialValue) {
        LinearLayout column = new LinearLayout(context);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setOrientation(LinearLayout.VERTICAL);

        TextView label = new TextView(context);
        label.setGravity(Gravity.CENTER);
        label.setText(labelResource);
        label.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        label.setTextSize(12f);
        column.addView(label);

        NumberPicker picker = new NumberPicker(context);
        picker.setMinValue(0);
        picker.setMaxValue(maxValue);
        picker.setValue(initialValue);
        picker.setWrapSelectorWheel(false);
        picker.setFormatter(value -> String.format(Locale.US, "%02d", value));
        column.addView(picker);

        row.addView(column, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return picker;
    }

    private void addDurationPickerSeparator(Context context, LinearLayout row) {
        TextView separator = new TextView(context);
        separator.setGravity(Gravity.CENTER);
        separator.setPadding(dp(context, 4), dp(context, 14), dp(context, 4), 0);
        separator.setText(":");
        separator.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        separator.setTextSize(24f);
        separator.setTypeface(separator.getTypeface(), Typeface.BOLD);
        row.addView(separator);
    }

    private void updateDurationPickerMaximum(NumberPicker hourPicker,
                                             NumberPicker minutePicker,
                                             NumberPicker secondPicker) {
        boolean atMaximumHours = hourPicker.getValue() == 72;
        if (atMaximumHours) {
            minutePicker.setValue(0);
            secondPicker.setValue(0);
        }
    }

    private void showAddExerciseToPastSessionDialog() {
        Context context = requireContext();
        boolean english = LocaleHelper.isEnglish(context);
        List<ExerciseGuide> catalog = ExerciseCatalogMatcher.getCatalog(context);
        List<String> suggestions = new ArrayList<>(catalog.size());
        for (ExerciseGuide g : catalog) {
            suggestions.add(g.getLocalizedName(english));
        }

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 6));

        AutoCompleteTextView etName = new AutoCompleteTextView(context);
        etName.setHint(R.string.hint_example_exercise);
        etName.setSingleLine(true);
        etName.setThreshold(1);
        etName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etName.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        etName.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_dropdown_item_1line, suggestions));
        box.addView(etName);

        final MuscleGroup[] chosenPrimary = {null};
        final List<MuscleGroup> chosenSecondary = new ArrayList<>();

        TextView tvMuscleStatus = new TextView(context);
        tvMuscleStatus.setText(R.string.custom_muscle_picker_auto_hint);
        tvMuscleStatus.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvMuscleStatus.setTextSize(12f);
        tvMuscleStatus.setLineSpacing(0f, 1.15f);
        tvMuscleStatus.setPadding(0, dp(context, 10), 0, dp(context, 6));
        box.addView(tvMuscleStatus);

        MaterialButton btnPick = new MaterialButton(context);
        btnPick.setAllCaps(false);
        btnPick.setText(R.string.custom_muscle_picker_button);
        btnPick.setTextSize(12.5f);
        btnPick.setInsetTop(0);
        btnPick.setInsetBottom(0);
        btnPick.setCornerRadius(dp(context, 10));
        btnPick.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        btnPick.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        btnPick.setStrokeColorResource(R.color.accent_analytics);
        btnPick.setStrokeWidth(dp(context, 1));
        btnPick.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 38)));
        box.addView(btnPick);

        Runnable updateStatus = () -> {
            String candidate = etName.getText().toString().trim();
            if (chosenPrimary[0] != null) {
                tvMuscleStatus.setText(getString(R.string.custom_muscle_picker_selected_prefix)
                        + " " + getString(chosenPrimary[0].labelRes));
                return;
            }
            ExerciseMuscleResolver.ResolvedMuscles resolved =
                    ExerciseMuscleResolver.resolve(context, candidate);
            if (resolved != null) {
                tvMuscleStatus.setText(getString(R.string.custom_muscle_picker_selected_prefix)
                        + " " + getString(resolved.primary.labelRes));
            } else {
                tvMuscleStatus.setText(candidate.isEmpty()
                        ? R.string.custom_muscle_picker_auto_hint
                        : R.string.custom_muscle_picker_unmapped_hint);
            }
        };

        etName.addTextChangedListener(simpleWatcher(s -> updateStatus.run()));
        btnPick.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            String label = etName.getText().toString().trim();
            if (label.isEmpty()) label = getString(R.string.dialog_new_exercise_title);
            CustomExerciseMusclePickerDialog.show(context, label, (primary, sec) -> {
                chosenPrimary[0] = primary;
                chosenSecondary.clear();
                chosenSecondary.addAll(sec);
                updateStatus.run();
            });
        });

        new AlertDialog.Builder(context)
                .setTitle(R.string.past_session_add_exercise_title)
                .setView(box)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_add, (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) return;
                    if (chosenPrimary[0] != null) {
                        CustomExerciseMuscleStore.save(context, name, chosenPrimary[0], chosenSecondary);
                    }
                    EditableExerciseModel newEx = new EditableExerciseModel(nextKey("ex"), name);
                    newEx.sets.add(new EditableSetModel(
                            nextKey("set"), -1L, 0.0, true, "", "", SetType.NORMAL, true, ""));
                    exercises.add(newEx);
                    hasUnsavedChanges = true;
                    UiHelper.vibrateSuccess(context);
                    publishUiState();
                })
                .show();
    }

    private void saveChanges() {
        if (!isAdded() || isSaving) return;
        Context context = requireContext();
        String cleanName = sessionName == null ? "" : sessionName.trim();
        if (cleanName.isEmpty()) {
            nameError = getString(R.string.error_enter_name);
            publishUiState();
            return;
        }
        List<PastSessionEditorEngine.EditedExerciseBlock> blocks = new ArrayList<>();
        for (EditableExerciseModel ex : exercises) {
            String exName = ex.exerciseName == null ? "" : ex.exerciseName.trim();
            if (exName.isEmpty()) continue;
            List<PastSessionEditorEngine.EditedSetItem> items = new ArrayList<>();
            for (EditableSetModel s : ex.sets) {
                double wDisplay = parseNonNegativeDouble(s.weightText);
                int reps = parseNonNegativeInt(s.repsText);
                if (wDisplay <= 0.0 && reps <= 0 && s.existingSetId <= 0L) {
                    continue; // skip blank newly added rows
                }
                double wKg = s.weightEdited
                        ? UnitConverter.toStorageKg(parseNonNegativeDouble(s.weightText), activeUnit)
                        : s.exactWeightKg;
                items.add(new PastSessionEditorEngine.EditedSetItem(
                        s.existingSetId, wKg, reps, s.setType.name(), s.completed, s.notes));
            }
            if (!items.isEmpty()) {
                blocks.add(new PastSessionEditorEngine.EditedExerciseBlock(exName, items));
            }
        }

        PastSessionEditorEngine.EditedSessionPayload payload =
                new PastSessionEditorEngine.EditedSessionPayload(
                        sessionId, cleanName, selectedCategory.getStorageValue(),
                        startTimestamp, durationSeconds, blocks);

        SharedPreferences notesPrefs = context.getSharedPreferences(PREFS_SESSION_NOTES, Context.MODE_PRIVATE);
        String trimmedSessionNotes = sessionNotes == null ? "" : sessionNotes.trim();
        if (trimmedSessionNotes.isEmpty()) {
            notesPrefs.edit().remove("session_" + sessionId).apply();
        } else {
            notesPrefs.edit().putString("session_" + sessionId, trimmedSessionNotes).apply();
        }

        isSaving = true;
        publishUiState();
        viewModel.saveEditedPastSession(payload, summary -> {
            if (!isAdded()) return;
            UiHelper.vibrateSuccess(context);
            if (summary != null && summary.prCountInSession > 0) {
                UiHelper.showToast(context, getString(
                        R.string.past_session_saved_with_pr_toast, summary.prCountInSession));
            } else {
                UiHelper.showToast(context, getString(R.string.past_session_saved_toast));
            }
            dismiss();
        });
    }

    private void toggleActiveUnit() {
        if (!isAdded()) return;
        Context context = requireContext();
        UiHelper.vibrateClick(context);
        activeUnit = UnitConverter.UNIT_KG.equals(activeUnit)
                ? UnitConverter.UNIT_LB : UnitConverter.UNIT_KG;
        UnitConverter.setPreferredUnit(context, activeUnit);
        for (EditableExerciseModel ex : exercises) {
            for (EditableSetModel s : ex.sets) {
                double displayW = UnitConverter.fromStorageKg(s.exactWeightKg, activeUnit);
                s.weightText = displayW > 0.0 ? String.format(Locale.US, "%.1f", displayW) : "";
            }
        }
        publishUiState();
        UiHelper.showToast(context, getString(R.string.workout_unit_switched_toast,
                activeUnit.toLowerCase(Locale.US)));
    }

    private void confirmDeleteSession() {
        if (!isAdded()) return;
        Context context = requireContext();
        UiHelper.vibrateClick(context);
        new AlertDialog.Builder(context)
                .setTitle(R.string.past_session_delete_confirm_title)
                .setMessage(R.string.past_session_delete_confirm_msg)
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    UiHelper.vibrateSuccess(context);
                    viewModel.discardWorkoutSession(sessionId);
                    UiHelper.showToast(context, getString(R.string.past_session_deleted_toast));
                    dismiss();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private String nextKey(@NonNull String prefix) {
        return prefix + "_" + keyCounter.getAndIncrement();
    }

    private int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static double parseNonNegativeDouble(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0.0;
        try {
            double v = Double.parseDouble(raw.trim().replace(',', '.'));
            return Double.isFinite(v) && v >= 0.0 ? v : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static int parseNonNegativeInt(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0;
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static TextWatcher simpleWatcher(@NonNull java.util.function.Consumer<String> onChanged) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                onChanged.accept(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };
    }
}
