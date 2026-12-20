package com.gymcore.app.ui.workout;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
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
import com.gymcore.app.util.CustomExerciseMuscleStore;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.util.PastSessionEditorEngine;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Full-featured modal editor for completed workout sessions:
 * - Edits name, category, start date/time, duration, and end time.
 * - Edits, renames, reorders (↑/↓), deletes (with confirmation), and adds exercises
 *   (with offline catalog autocomplete &amp; custom muscle-group picker).
 * - Edits every set's weight (active KG/LB), reps, set type, completed state, and notes,
 *   plus adding/removing sets.
 * - Atomically updates Room, marks records unsynced, and recalculates PRs via {@link PastSessionEditorEngine}.
 */
public class EditPastSessionBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_SESSION_ID = "arg_session_id";

    public static EditPastSessionBottomSheet newInstance(long sessionId) {
        EditPastSessionBottomSheet sheet = new EditPastSessionBottomSheet();
        Bundle args = new Bundle();
        args.putLong(ARG_SESSION_ID, sessionId);
        sheet.setArguments(args);
        return sheet;
    }

    private static final class EditableSetModel {
        final long existingSetId;
        double exactWeightKg;
        boolean weightEdited;
        String weightText;
        String repsText;
        SetType setType;
        boolean completed;
        String notes;

        EditableSetModel(long existingSetId, double exactWeightKg, boolean weightEdited,
                         String weightText, String repsText,
                         SetType setType, boolean completed, String notes) {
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
        String exerciseName;
        final List<EditableSetModel> sets = new ArrayList<>();

        EditableExerciseModel(String exerciseName) {
            this.exerciseName = exerciseName;
        }
    }

    private AnalyticsViewModel viewModel;
    private long sessionId;
    private String activeUnit;

    private EditText etSessionName;
    private LinearLayout layoutCategoryPills;
    private MaterialButton btnStartDate;
    private MaterialButton btnStartTime;
    private MaterialButton btnDuration;
    private MaterialButton btnEndTime;
    private LinearLayout layoutExercises;
    private MaterialButton btnAddExercise;
    private MaterialButton btnUnitToggle;
    private MaterialButton btnSave;
    private MaterialButton btnDelete;

    private RoutineCategory selectedCategory = RoutineCategory.NONE;
    private long startTimestamp;
    private long endTimestamp;
    private long durationSeconds;
    private final List<EditableExerciseModel> exercises = new ArrayList<>();

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_edit_past_session, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        View root = getView();
        View inner = root != null ? root.findViewById(R.id.layoutEditSessionInner) : null;
        DialogInsetsHelper.configureBottomSheet(getDialog(), inner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        viewModel = new ViewModelProvider(this).get(AnalyticsViewModel.class);
        activeUnit = UnitConverter.getPreferredUnit(context);
        sessionId = getArguments() != null ? getArguments().getLong(ARG_SESSION_ID, -1L) : -1L;

        etSessionName = view.findViewById(R.id.etPastSessionName);
        layoutCategoryPills = view.findViewById(R.id.layoutPastSessionCategoryPills);
        btnStartDate = view.findViewById(R.id.btnPastSessionStartDate);
        btnStartTime = view.findViewById(R.id.btnPastSessionStartTime);
        btnDuration = view.findViewById(R.id.btnPastSessionDuration);
        btnEndTime = view.findViewById(R.id.btnPastSessionEndTime);
        layoutExercises = view.findViewById(R.id.layoutPastSessionExercises);
        btnAddExercise = view.findViewById(R.id.btnPastSessionAddExercise);
        btnUnitToggle = view.findViewById(R.id.btnPastSessionUnit);
        btnSave = view.findViewById(R.id.btnPastSessionSave);
        btnDelete = view.findViewById(R.id.btnPastSessionDelete);

        if (btnUnitToggle != null) {
            btnUnitToggle.setText(activeUnit.toLowerCase(Locale.US));
            btnUnitToggle.setOnClickListener(v -> toggleActiveUnit());
            UiHelper.attachPressAnimation(btnUnitToggle);
        }

        UiHelper.attachPressAnimation(
                btnStartDate, btnStartTime, btnDuration, btnEndTime, btnAddExercise, btnSave, btnDelete);
        UiHelper.enableSmoothLayoutTransitions(layoutExercises);

        if (sessionId <= 0L) {
            dismiss();
            return;
        }

        btnStartDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                context, startTimestamp, updated -> {
                    startTimestamp = updated;
                    endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                            startTimestamp, durationSeconds);
                    refreshDateTimeButtons();
                }));

        btnStartTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                context, startTimestamp, updated -> {
                    startTimestamp = updated;
                    endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                            startTimestamp, durationSeconds);
                    refreshDateTimeButtons();
                }));

        btnEndTime.setOnClickListener(v -> {
            DateTimeFormatHelper.showTimePicker(context, endTimestamp, pickedEnd -> {
                endTimestamp = pickedEnd;
                durationSeconds = PastSessionEditorEngine.computeDurationSecondsFromEnd(
                        startTimestamp, endTimestamp);
                refreshDateTimeButtons();
            });
        });

        btnDuration.setOnClickListener(v -> showDurationPickerDialog());

        btnAddExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            showAddExerciseToPastSessionDialog();
        });

        btnSave.setOnClickListener(v -> saveChanges());
        btnDelete.setOnClickListener(v -> confirmDeleteSession());

        viewModel.loadSessionForEdit(sessionId, loaded -> {
            if (!isAdded()) return;
            if (loaded == null) {
                dismiss();
                return;
            }
            bindLoadedSession(loaded);
        });

        HapticFeedbackHelper.enableGlobalTouchHaptics(view);
    }

    private void bindLoadedSession(@NonNull PastSessionEditorEngine.LoadedSession loaded) {
        etSessionName.setText(loaded.session.sessionName != null ? loaded.session.sessionName : "");
        selectedCategory = RoutineCategory.fromRaw(loaded.session.category);
        startTimestamp = loaded.session.startTimestamp != null && loaded.session.startTimestamp > 0L
                ? loaded.session.startTimestamp : loaded.session.updatedAt;
        durationSeconds = PastSessionEditorEngine.clampDuration(loaded.session.durationSeconds);
        endTimestamp = PastSessionEditorEngine.computeEndTimestampFromStart(
                startTimestamp, durationSeconds);

        refreshDateTimeButtons();
        renderCategoryPills();

        exercises.clear();
        for (PastSessionEditorEngine.EditedExerciseBlock block : loaded.exercises) {
            EditableExerciseModel ex = new EditableExerciseModel(block.exerciseName);
            for (PastSessionEditorEngine.EditedSetItem s : block.sets) {
                double displayW = UnitConverter.fromStorageKg(s.weightKg, activeUnit);
                String wStr = displayW > 0.0 ? String.format(Locale.US, "%.1f", displayW) : "";
                String rStr = s.reps > 0 ? String.valueOf(s.reps) : "";
                ex.sets.add(new EditableSetModel(
                        s.existingSetId, s.weightKg, false, wStr, rStr,
                        SetType.fromValue(s.setType), s.isCompleted, s.notes));
            }
            exercises.add(ex);
        }
        renderExercises();
    }

    private void refreshDateTimeButtons() {
        if (!isAdded()) return;
        btnStartDate.setText(DateTimeFormatHelper.formatDateOnly(startTimestamp));
        btnStartTime.setText(DateTimeFormatHelper.formatTimeOnly(startTimestamp));
        btnDuration.setText(PastSessionEditorEngine.formatDurationHms(durationSeconds));
        btnEndTime.setText(getString(R.string.past_session_end_time_btn,
                DateTimeFormatHelper.formatTimeOnly(endTimestamp)));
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
                    refreshDateTimeButtons();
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

    private int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private void renderCategoryPills() {
        Context context = requireContext();
        layoutCategoryPills.removeAllViews();
        for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
            boolean active = (cat == selectedCategory);
            MaterialButton chip = new MaterialButton(context);
            chip.setAllCaps(false);
            chip.setText(cat.getLabelRes());
            chip.setTextSize(12f);
            chip.setSingleLine(true);
            chip.setMaxLines(1);
            chip.setInsetTop(0);
            chip.setInsetBottom(0);
            chip.setMinWidth(0);
            chip.setMinHeight(0);
            chip.setPadding(dp(14), 0, dp(14), 0);
            chip.setCornerRadius(dp(10));
            if (active) {
                chip.setTypeface(chip.getTypeface(), Typeface.BOLD);
                chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.pastel_blue));
                chip.setTextColor(ContextCompat.getColor(context, R.color.bg_dark));
                chip.setStrokeWidth(0);
            } else {
                chip.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
                chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
                chip.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
                chip.setStrokeColorResource(R.color.btn_secondary_stroke);
                chip.setStrokeWidth(dp(1));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            lp.setMargins(0, 0, dp(6), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedCategory = (selectedCategory == cat) ? RoutineCategory.NONE : cat;
                renderCategoryPills();
            });
            layoutCategoryPills.addView(chip);
        }
    }

    private void renderExercises() {
        Context context = requireContext();
        layoutExercises.removeAllViews();

        if (exercises.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(R.string.past_session_no_exercises);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            empty.setTextSize(13f);
            empty.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            empty.setPadding(dp(14), dp(16), dp(14), dp(16));
            layoutExercises.addView(empty);
            return;
        }

        String unitSuffix = UnitConverter.UNIT_LB.equals(activeUnit) ? "lb" : "kg";

        for (int exIdx = 0; exIdx < exercises.size(); exIdx++) {
            final int index = exIdx;
            final EditableExerciseModel ex = exercises.get(exIdx);

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            card.setElevation(dp(1));
            card.setPadding(dp(12), dp(12), dp(12), dp(12));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, 0, 0, dp(12));
            card.setLayoutParams(cardLp);

            // Top row: editable exercise name + muscle picker + ↑ + ↓ + ✕ (uniform 36x36dp, 6dp spacing)
            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            headerLp.setMargins(0, 0, 0, dp(8));
            headerRow.setLayoutParams(headerLp);

            EditText etExName = new EditText(context);
            etExName.setText(ex.exerciseName);
            etExName.setHint(R.string.hint_exercise_name);
            etExName.setMaxLines(2);
            etExName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            etExName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
            etExName.setTextSize(14f);
            etExName.setTypeface(etExName.getTypeface(), Typeface.BOLD);
            etExName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            etExName.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.setMargins(0, 0, dp(6), 0);
            etExName.setLayoutParams(nameLp);
            etExName.addTextChangedListener(simpleWatcher(s -> ex.exerciseName = s.trim()));

            MaterialButton btnMuscle = createSquareActionBtn(context, "💪",
                    R.color.btn_secondary_bg, R.color.accent_analytics, true);
            btnMuscle.setContentDescription(getString(R.string.custom_muscle_picker_button));
            btnMuscle.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                String name = etExName.getText().toString().trim();
                if (name.isEmpty()) return;
                CustomExerciseMusclePickerDialog.show(context, name, (primary, sec) ->
                        UiHelper.showToast(context, getString(
                                R.string.custom_muscle_picker_saved_toast,
                                name, getString(primary.labelRes))));
            });

            MaterialButton btnUp = createSquareActionBtn(context, "↑",
                    R.color.btn_secondary_bg, R.color.btn_secondary_text, true);
            btnUp.setEnabled(index > 0);
            btnUp.setAlpha(index > 0 ? 1f : 0.35f);
            btnUp.setOnClickListener(v -> {
                if (index > 0) {
                    UiHelper.vibrateClick(context);
                    EditableExerciseModel moved = exercises.remove(index);
                    exercises.add(index - 1, moved);
                    renderExercises();
                }
            });

            MaterialButton btnDown = createSquareActionBtn(context, "↓",
                    R.color.btn_secondary_bg, R.color.btn_secondary_text, true);
            btnDown.setEnabled(index < exercises.size() - 1);
            btnDown.setAlpha(index < exercises.size() - 1 ? 1f : 0.35f);
            btnDown.setOnClickListener(v -> {
                if (index < exercises.size() - 1) {
                    UiHelper.vibrateClick(context);
                    EditableExerciseModel moved = exercises.remove(index);
                    exercises.add(index + 1, moved);
                    renderExercises();
                }
            });

            MaterialButton btnRemoveEx = createSquareActionBtn(context, "✕",
                    R.color.surface_elevated, R.color.negative_drop, false);
            btnRemoveEx.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                new AlertDialog.Builder(context)
                        .setTitle(R.string.dialog_remove_exercise_title)
                        .setMessage(getString(R.string.dialog_remove_exercise_message, ex.exerciseName))
                        .setPositiveButton(R.string.common_remove, (d, w) -> {
                            UiHelper.vibrateSuccess(context);
                            exercises.remove(index);
                            renderExercises();
                        })
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
            });

            headerRow.addView(etExName);
            headerRow.addView(btnMuscle);
            headerRow.addView(btnUp);
            headerRow.addView(btnDown);
            headerRow.addView(btnRemoveEx);
            card.addView(headerRow);

            // Column headers for sets
            LinearLayout colHeader = new LinearLayout(context);
            colHeader.setOrientation(LinearLayout.HORIZONTAL);
            colHeader.setGravity(Gravity.CENTER_VERTICAL);
            colHeader.setPadding(dp(2), 0, dp(2), dp(4));
            colHeader.addView(makeColHeader(context, getString(R.string.col_set), 0.55f));
            colHeader.addView(makeColHeader(context, getString(R.string.past_session_col_type), 1.15f));
            colHeader.addView(makeColHeader(context, unitSuffix, 1.15f));
            colHeader.addView(makeColHeader(context, getString(R.string.col_reps), 0.9f));
            colHeader.addView(makeColHeader(context, "✓", 0.55f));
            card.addView(colHeader);

            // Set rows
            for (int sIdx = 0; sIdx < ex.sets.size(); sIdx++) {
                final int setIndex = sIdx;
                final EditableSetModel set = ex.sets.get(sIdx);
                card.addView(buildEditableSetView(context, set, setIndex + 1));
            }

            // Bottom buttons: + Agregar serie | - Quitar
            LinearLayout setActions = new LinearLayout(context);
            setActions.setOrientation(LinearLayout.HORIZONTAL);
            setActions.setPadding(0, dp(6), 0, 0);

            MaterialButton btnAddSet = new MaterialButton(context);
            btnAddSet.setAllCaps(false);
            btnAddSet.setText(R.string.btn_add_set);
            btnAddSet.setTextSize(12.5f);
            btnAddSet.setInsetTop(0);
            btnAddSet.setInsetBottom(0);
            btnAddSet.setCornerRadius(dp(10));
            btnAddSet.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnAddSet.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            btnAddSet.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnAddSet.setStrokeWidth(dp(1));
            LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            addLp.setMargins(0, 0, dp(6), 0);
            btnAddSet.setLayoutParams(addLp);
            btnAddSet.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                double copyKg = ex.sets.isEmpty() ? 0.0 : ex.sets.get(ex.sets.size() - 1).exactWeightKg;
                String copyW = ex.sets.isEmpty() ? "" : ex.sets.get(ex.sets.size() - 1).weightText;
                String copyR = ex.sets.isEmpty() ? "" : ex.sets.get(ex.sets.size() - 1).repsText;
                ex.sets.add(new EditableSetModel(-1L, copyKg, true, copyW, copyR, SetType.NORMAL, true, ""));
                renderExercises();
            });

            MaterialButton btnRemoveSet = new MaterialButton(context);
            btnRemoveSet.setAllCaps(false);
            btnRemoveSet.setText(R.string.btn_remove_short);
            btnRemoveSet.setTextSize(12.5f);
            btnRemoveSet.setInsetTop(0);
            btnRemoveSet.setInsetBottom(0);
            btnRemoveSet.setCornerRadius(dp(10));
            btnRemoveSet.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnRemoveSet.setTextColor(ContextCompat.getColor(context, R.color.negative_drop));
            btnRemoveSet.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnRemoveSet.setStrokeWidth(dp(1));
            btnRemoveSet.setLayoutParams(new LinearLayout.LayoutParams(dp(96), dp(36)));
            btnRemoveSet.setEnabled(!ex.sets.isEmpty());
            btnRemoveSet.setAlpha(ex.sets.isEmpty() ? 0.4f : 1f);
            btnRemoveSet.setOnClickListener(v -> {
                if (!ex.sets.isEmpty()) {
                    UiHelper.vibrateClick(context);
                    ex.sets.remove(ex.sets.size() - 1);
                    renderExercises();
                }
            });

            setActions.addView(btnAddSet);
            setActions.addView(btnRemoveSet);
            card.addView(setActions);

            layoutExercises.addView(card);
        }
    }

    private LinearLayout buildEditableSetView(@NonNull Context context,
                                              @NonNull EditableSetModel set,
                                              int setNumber) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        wrapper.setPadding(dp(6), dp(6), dp(6), dp(6));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.setMargins(0, 0, 0, dp(6));
        wrapper.setLayoutParams(wLp);

        LinearLayout mainRow = new LinearLayout(context);
        mainRow.setOrientation(LinearLayout.HORIZONTAL);
        mainRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvNum = new TextView(context);
        tvNum.setText(String.valueOf(setNumber));
        tvNum.setGravity(Gravity.CENTER);
        tvNum.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvNum.setTextSize(13f);
        tvNum.setTypeface(tvNum.getTypeface(), Typeface.BOLD);
        tvNum.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 0.55f));

        MaterialButton btnType = new MaterialButton(context);
        btnType.setAllCaps(false);
        btnType.setText(set.setType.getLabelRes());
        btnType.setTextSize(10.5f);
        btnType.setMaxLines(1);
        btnType.setInsetTop(0);
        btnType.setInsetBottom(0);
        btnType.setMinWidth(0);
        btnType.setMinHeight(0);
        btnType.setPadding(dp(4), 0, dp(4), 0);
        btnType.setCornerRadius(dp(8));
        btnType.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.surface_card));
        btnType.setTextColor(ContextCompat.getColor(context,
                set.setType == SetType.WARMUP ? R.color.text_muted : R.color.accent_workout));
        btnType.setStrokeColorResource(R.color.border_subtle);
        btnType.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams typeLp = new LinearLayout.LayoutParams(0, dp(34), 1.15f);
        typeLp.setMargins(dp(2), 0, dp(4), 0);
        btnType.setLayoutParams(typeLp);
        btnType.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            WorkoutDialogsHelper.showSetTypePickerDialog(requireActivity(), set.setType, picked -> {
                set.setType = picked;
                btnType.setText(picked.getLabelRes());
                btnType.setTextColor(ContextCompat.getColor(context,
                        picked == SetType.WARMUP ? R.color.text_muted : R.color.accent_workout));
            });
        });

        EditText etWeight = createCompactNumericInput(context, set.weightText, true, 1.15f);
        etWeight.addTextChangedListener(simpleWatcher(s -> {
            set.weightText = s.trim();
            set.weightEdited = true;
            set.exactWeightKg = UnitConverter.toStorageKg(parseNonNegativeDouble(set.weightText), activeUnit);
        }));

        EditText etReps = createCompactNumericInput(context, set.repsText, false, 0.9f);
        etReps.addTextChangedListener(simpleWatcher(s -> set.repsText = s.trim()));

        CheckBox cbDone = new CheckBox(context);
        cbDone.setChecked(set.completed);
        cbDone.setGravity(Gravity.CENTER);
        cbDone.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 0.55f));
        cbDone.setOnCheckedChangeListener((b, isChecked) -> {
            UiHelper.vibrateClick(context);
            set.completed = isChecked;
        });

        mainRow.addView(tvNum);
        mainRow.addView(btnType);
        mainRow.addView(etWeight);
        mainRow.addView(etReps);
        mainRow.addView(cbDone);
        wrapper.addView(mainRow);

        // Compact notes input per set
        EditText etNote = new EditText(context);
        etNote.setSingleLine(true);
        etNote.setText(set.notes);
        etNote.setHint(R.string.hint_set_notes);
        etNote.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        etNote.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etNote.setTextSize(11.5f);
        etNote.setBackground(null);
        etNote.setPadding(dp(6), dp(4), dp(6), dp(2));
        etNote.addTextChangedListener(simpleWatcher(s -> set.notes = s));
        wrapper.addView(etNote);

        return wrapper;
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
        box.setPadding(dp(20), dp(12), dp(20), dp(6));

        AutoCompleteTextView etName = new AutoCompleteTextView(context);
        etName.setHint(R.string.hint_example_exercise);
        etName.setSingleLine(true);
        etName.setThreshold(1);
        etName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etName.setPadding(dp(12), dp(10), dp(12), dp(10));
        etName.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_dropdown_item_1line, suggestions));
        box.addView(etName);

        final MuscleGroup[] chosenPrimary = {null};
        final List<MuscleGroup> chosenSecondary = new ArrayList<>();

        TextView tvMuscleStatus = new TextView(context);
        tvMuscleStatus.setText(R.string.custom_muscle_picker_auto_hint);
        tvMuscleStatus.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvMuscleStatus.setTextSize(12f);
        tvMuscleStatus.setLineSpacing(0f, 1.15f);
        tvMuscleStatus.setPadding(0, dp(10), 0, dp(6));
        box.addView(tvMuscleStatus);

        MaterialButton btnPick = new MaterialButton(context);
        btnPick.setAllCaps(false);
        btnPick.setText(R.string.custom_muscle_picker_button);
        btnPick.setTextSize(12.5f);
        btnPick.setInsetTop(0);
        btnPick.setInsetBottom(0);
        btnPick.setCornerRadius(dp(10));
        btnPick.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        btnPick.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        btnPick.setStrokeColorResource(R.color.accent_analytics);
        btnPick.setStrokeWidth(dp(1));
        btnPick.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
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
                    EditableExerciseModel newEx = new EditableExerciseModel(name);
                    newEx.sets.add(new EditableSetModel(-1L, 0.0, true, "", "", SetType.NORMAL, true, ""));
                    exercises.add(newEx);
                    UiHelper.vibrateSuccess(context);
                    renderExercises();
                })
                .show();
    }

    private void saveChanges() {
        Context context = requireContext();
        String cleanName = etSessionName.getText().toString().trim();
        if (cleanName.isEmpty()) {
            etSessionName.setError(getString(R.string.error_enter_name));
            etSessionName.requestFocus();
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

        btnSave.setEnabled(false);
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
        if (btnUnitToggle != null) {
            btnUnitToggle.setText(activeUnit.toLowerCase(Locale.US));
        }
        for (EditableExerciseModel ex : exercises) {
            for (EditableSetModel s : ex.sets) {
                double displayW = UnitConverter.fromStorageKg(s.exactWeightKg, activeUnit);
                s.weightText = displayW > 0.0 ? String.format(Locale.US, "%.1f", displayW) : "";
            }
        }
        renderExercises();
        UiHelper.showToast(context, getString(R.string.workout_unit_switched_toast,
                activeUnit.toLowerCase(Locale.US)));
    }

    private void confirmDeleteSession() {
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

    private EditText createCompactNumericInput(@NonNull Context context, @NonNull String initial,
                                               boolean decimal, float weight) {
        EditText et = new EditText(context);
        et.setSingleLine(true);
        et.setInputType(decimal
                ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)
                : InputType.TYPE_CLASS_NUMBER);
        et.setText(initial);
        et.setHint("0");
        et.setGravity(Gravity.CENTER);
        et.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        et.setTextSize(13f);
        et.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
        et.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), weight);
        lp.setMargins(dp(2), 0, dp(2), 0);
        et.setLayoutParams(lp);
        return et;
    }

    private TextView makeColHeader(@NonNull Context context, @NonNull String text, float weight) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setTextSize(11f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private MaterialButton createSquareActionBtn(@NonNull Context context, @NonNull String label,
                                                 int bgRes, int fgRes, boolean marginEnd) {
        MaterialButton btn = new MaterialButton(context);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(13.5f);
        btn.setGravity(Gravity.CENTER);
        btn.setIncludeFontPadding(false);
        btn.setInsetTop(0);
        btn.setInsetBottom(0);
        btn.setMinWidth(0);
        btn.setMinHeight(0);
        btn.setPadding(0, 0, 0, 0);
        btn.setCornerRadius(dp(10));
        btn.setBackgroundTintList(ContextCompat.getColorStateList(context, bgRes));
        btn.setTextColor(ContextCompat.getColor(context, fgRes));
        btn.setStrokeColorResource(R.color.btn_secondary_stroke);
        btn.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
        if (marginEnd) {
            lp.setMargins(0, 0, dp(6), 0);
        }
        btn.setLayoutParams(lp);
        return btn;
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
