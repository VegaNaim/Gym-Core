package com.gymcore.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.RingtoneManager;
import android.net.Uri;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog;
import com.gymcore.app.util.CustomExerciseMuscleStore;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.util.PlateCalculator;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Dedicated helper encapsulating all WorkoutActivity modal dialogs without altering UI styling.
 */
public final class WorkoutDialogsHelper {

    public interface CompletedSetEditCallback {
        void onSave(double newWeightDisplay, int newReps, String newNotes);

        void onDelete();
    }

    private WorkoutDialogsHelper() {
    }

    public static void showDiscardWorkoutConfirmation(@NonNull Activity activity,
                                                      @NonNull Runnable onDiscard) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.workout_discard_confirm_title)
                .setMessage(R.string.workout_discard_confirm_msg)
                .setPositiveButton(R.string.workout_discard_btn, (d, w) -> {
                    UiHelper.vibrateSuccess(activity);
                    onDiscard.run();
                })
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(activity))
                .show();
    }

    public static void showSessionElapsedTimePickerDialog(@NonNull Activity activity,
                                                           long initialElapsedSeconds,
                                                           @NonNull Consumer<Long> onPicked) {
        long clamped = Math.max(0L, Math.min(24L * 3600L - 1L, initialElapsedSeconds));
        int initHours = (int) (clamped / 3600L);
        int initMins = (int) ((clamped % 3600L) / 60L);
        int initSecs = (int) (clamped % 60L);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8));

        LinearLayout pickersRow = new LinearLayout(activity);
        pickersRow.setOrientation(LinearLayout.HORIZONTAL);
        pickersRow.setGravity(Gravity.CENTER);

        NumberPicker npHours = new NumberPicker(activity);
        npHours.setMinValue(0);
        npHours.setMaxValue(23);
        npHours.setValue(initHours);
        npHours.setFormatter(val -> String.format(Locale.US, "%02d", val));
        npHours.setWrapSelectorWheel(false);

        NumberPicker npMins = new NumberPicker(activity);
        npMins.setMinValue(0);
        npMins.setMaxValue(59);
        npMins.setValue(initMins);
        npMins.setFormatter(val -> String.format(Locale.US, "%02d", val));
        npMins.setWrapSelectorWheel(true);

        NumberPicker npSecs = new NumberPicker(activity);
        npSecs.setMinValue(0);
        npSecs.setMaxValue(59);
        npSecs.setValue(initSecs);
        npSecs.setFormatter(val -> String.format(Locale.US, "%02d", val));
        npSecs.setWrapSelectorWheel(true);

        pickersRow.addView(buildPickerColumn(activity,
                activity.getString(R.string.workout_timer_picker_hours), npHours));
        pickersRow.addView(buildPickerColon(activity));
        pickersRow.addView(buildPickerColumn(activity,
                activity.getString(R.string.workout_rest_picker_minutes), npMins));
        pickersRow.addView(buildPickerColon(activity));
        pickersRow.addView(buildPickerColumn(activity,
                activity.getString(R.string.workout_rest_picker_seconds), npSecs));
        root.addView(pickersRow);

        // Quick adjustment shortcuts (-15, -5, +5, +15, +30) updating the wheels live
        LinearLayout shortcutsRow = new LinearLayout(activity);
        shortcutsRow.setOrientation(LinearLayout.HORIZONTAL);
        shortcutsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams shortcutsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shortcutsParams.setMargins(0, dp(activity, 12), 0, 0);
        shortcutsRow.setLayoutParams(shortcutsParams);

        for (int deltaSec : new int[]{-15, -5, 5, 15, 30}) {
            MaterialButton chip = new MaterialButton(activity);
            chip.setAllCaps(false);
            chip.setText(deltaSec > 0 ? "+" + deltaSec : String.valueOf(deltaSec));
            chip.setTextSize(12f);
            chip.setSingleLine(true);
            chip.setInsetTop(0);
            chip.setInsetBottom(0);
            chip.setMinWidth(0);
            chip.setMinHeight(0);
            chip.setPadding(dp(activity, 4), 0, dp(activity, 4), 0);
            chip.setCornerRadius(dp(activity, 10));
            chip.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
            chip.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
            chip.setStrokeColorResource(R.color.btn_secondary_stroke);
            chip.setStrokeWidth(dp(activity, 1));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(activity, 36), 1f);
            cp.setMargins(dp(activity, 2), 0, dp(activity, 2), 0);
            chip.setLayoutParams(cp);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(activity);
                long curTotal = npHours.getValue() * 3600L
                        + npMins.getValue() * 60L
                        + npSecs.getValue();
                long nextTotal = Math.max(0L, Math.min(24L * 3600L - 1L, curTotal + deltaSec));
                npHours.setValue((int) (nextTotal / 3600L));
                npMins.setValue((int) ((nextTotal % 3600L) / 60L));
                npSecs.setValue((int) (nextTotal % 60L));
            });
            shortcutsRow.addView(chip);
        }
        root.addView(shortcutsRow);

        new AlertDialog.Builder(activity)
                .setTitle(R.string.workout_timer_picker_title)
                .setView(root)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(activity))
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    long total = npHours.getValue() * 3600L
                            + npMins.getValue() * 60L
                            + npSecs.getValue();
                    UiHelper.vibrateSuccess(activity);
                    onPicked.accept(total);
                })
                .show();
    }

    private static LinearLayout buildPickerColumn(@NonNull Activity activity,
                                                  @NonNull String label,
                                                  @NonNull NumberPicker picker) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        col.addView(tv);
        col.addView(picker);
        return col;
    }

    private static TextView buildPickerColon(@NonNull Activity activity) {
        TextView tv = new TextView(activity);
        tv.setText(":");
        tv.setTextSize(22f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        tv.setPadding(dp(activity, 8), dp(activity, 16), dp(activity, 8), 0);
        return tv;
    }

    public static void showRestDurationPickerDialog(@NonNull Activity activity,
                                                    int initialSeconds,
                                                    @NonNull IntConsumer onPicked) {
        int clamped = Math.max(5, Math.min(600, initialSeconds));
        int initMins = clamped / 60;
        int initSecs = clamped % 60;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8));

        LinearLayout pickersRow = new LinearLayout(activity);
        pickersRow.setOrientation(LinearLayout.HORIZONTAL);
        pickersRow.setGravity(Gravity.CENTER);

        LinearLayout minCol = new LinearLayout(activity);
        minCol.setOrientation(LinearLayout.VERTICAL);
        minCol.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView lblMin = new TextView(activity);
        lblMin.setText(R.string.workout_rest_picker_minutes);
        lblMin.setTextSize(12f);
        lblMin.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        NumberPicker npMin = new NumberPicker(activity);
        npMin.setMinValue(0);
        npMin.setMaxValue(10);
        npMin.setValue(initMins);
        npMin.setWrapSelectorWheel(false);
        minCol.addView(lblMin);
        minCol.addView(npMin);

        TextView tvColon = new TextView(activity);
        tvColon.setText(":");
        tvColon.setTextSize(24f);
        tvColon.setTypeface(tvColon.getTypeface(), Typeface.BOLD);
        tvColon.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        tvColon.setPadding(dp(activity, 12), dp(activity, 16), dp(activity, 12), 0);

        LinearLayout secCol = new LinearLayout(activity);
        secCol.setOrientation(LinearLayout.VERTICAL);
        secCol.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView lblSec = new TextView(activity);
        lblSec.setText(R.string.workout_rest_picker_seconds);
        lblSec.setTextSize(12f);
        lblSec.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        NumberPicker npSec = new NumberPicker(activity);
        npSec.setMinValue(0);
        npSec.setMaxValue(59);
        npSec.setValue(initSecs);
        npSec.setFormatter(val -> String.format(Locale.US, "%02d", val));
        npSec.setWrapSelectorWheel(true);
        secCol.addView(lblSec);
        secCol.addView(npSec);

        npMin.setOnValueChangedListener((picker, oldVal, newVal) -> {
            if (newVal == 10 && npSec.getValue() > 0) {
                npSec.setValue(0);
            }
        });
        npSec.setOnValueChangedListener((picker, oldVal, newVal) -> {
            if (npMin.getValue() == 10 && newVal > 0) {
                npSec.setValue(0);
            }
        });

        pickersRow.addView(minCol);
        pickersRow.addView(tvColon);
        pickersRow.addView(secCol);
        root.addView(pickersRow);

        // Quick delta shortcut pills (-15, -5, +5, +15, +30) updating the wheels live
        LinearLayout presetsRow = new LinearLayout(activity);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams presetsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        presetsParams.setMargins(0, dp(activity, 12), 0, 0);
        presetsRow.setLayoutParams(presetsParams);

        for (int deltaSec : new int[]{-15, -5, 5, 15, 30}) {
            MaterialButton chip = new MaterialButton(activity);
            chip.setAllCaps(false);
            chip.setText(deltaSec > 0 ? "+" + deltaSec : String.valueOf(deltaSec));
            chip.setTextSize(12f);
            chip.setSingleLine(true);
            chip.setInsetTop(0);
            chip.setInsetBottom(0);
            chip.setMinWidth(0);
            chip.setMinHeight(0);
            chip.setPadding(dp(activity, 4), 0, dp(activity, 4), 0);
            chip.setCornerRadius(dp(activity, 10));
            chip.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
            chip.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
            chip.setStrokeColorResource(R.color.btn_secondary_stroke);
            chip.setStrokeWidth(dp(activity, 1));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(activity, 36), 1f);
            cp.setMargins(dp(activity, 2), 0, dp(activity, 2), 0);
            chip.setLayoutParams(cp);
            chip.setOnClickListener(v -> {
                UiHelper.vibrateClick(activity);
                int curTotal = npMin.getValue() * 60 + npSec.getValue();
                int nextTotal = Math.max(5, Math.min(600, curTotal + deltaSec));
                npMin.setValue(nextTotal / 60);
                npSec.setValue(nextTotal % 60);
            });
            presetsRow.addView(chip);
        }
        root.addView(presetsRow);

        new AlertDialog.Builder(activity)
                .setTitle(R.string.workout_rest_picker_title)
                .setView(root)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(activity))
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    int total = Math.max(5, Math.min(600, npMin.getValue() * 60 + npSec.getValue()));
                    UiHelper.vibrateSuccess(activity);
                    onPicked.accept(total);
                })
                .show();
    }

    public static void showExitConfirmation(@NonNull Activity activity,
                                            @NonNull Runnable onSaveAndExit,
                                            @NonNull Runnable onDiscard) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_exit_workout_title)
                .setMessage(R.string.dialog_exit_workout_message)
                .setPositiveButton(R.string.dialog_save_and_exit, (d, w) -> {
                    UiHelper.vibrateSuccess(activity);
                    onSaveAndExit.run();
                })
                .setNeutralButton(R.string.common_continue, (d, w) -> UiHelper.vibrateClick(activity))
                .setNegativeButton(R.string.common_discard, (d, w) -> {
                    UiHelper.vibrateClick(activity);
                    onDiscard.run();
                })
                .show();
    }

    public static void showUpdateRoutineOnFinishDialog(@NonNull Activity activity,
                                                       @NonNull Runnable onUpdateAndFinish,
                                                       @NonNull Runnable onFinishOnly) {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 18));

        TextView tvMessage = new TextView(activity);
        tvMessage.setText(R.string.dialog_finish_workout_modified_message);
        tvMessage.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
        tvMessage.setTextSize(13.5f);
        tvMessage.setPadding(0, 0, 0, dp(activity, 16));
        content.addView(tvMessage);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_finish_workout_title)
                .setView(content)
                .create();

        MaterialButton btnUpdateAndFinish = createDialogOptionButton(activity,
                activity.getString(R.string.btn_update_routine_and_finish),
                R.color.pastel_blue, R.color.bg_dark, true);
        btnUpdateAndFinish.setOnClickListener(v -> {
            UiHelper.vibrateSuccess(activity);
            dialog.dismiss();
            onUpdateAndFinish.run();
        });

        MaterialButton btnFinishOnly = createDialogOptionButton(activity,
                activity.getString(R.string.btn_finish_only),
                R.color.btn_secondary_bg, R.color.btn_secondary_text, false);
        btnFinishOnly.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnFinishOnly.setStrokeWidth(dp(activity, 1));
        btnFinishOnly.setOnClickListener(v -> {
            UiHelper.vibrateSuccess(activity);
            dialog.dismiss();
            onFinishOnly.run();
        });

        MaterialButton btnCancel = createDialogOptionButton(activity,
                activity.getString(R.string.common_cancel),
                R.color.surface_elevated, R.color.pastel_gray, false);
        btnCancel.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            dialog.dismiss();
        });

        content.addView(btnUpdateAndFinish);
        content.addView(btnFinishOnly);
        content.addView(btnCancel);

        dialog.show();
    }

    public static void showAddExerciseDialog(@NonNull Activity activity,
                                             @NonNull BiConsumer<String, String> onAdded) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(R.string.dialog_new_exercise_title);

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 6));

        final EditText etExercise = new EditText(activity);
        etExercise.setHint(R.string.hint_example_exercise);
        etExercise.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        etExercise.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        etExercise.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etExercise.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        etExercise.setOnClickListener(v -> UiHelper.vibrateClick(activity));

        LinearLayout restInputRow = new LinearLayout(activity);
        restInputRow.setOrientation(LinearLayout.HORIZONTAL);
        restInputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams restRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        restRowParams.setMargins(0, dp(activity, 10), 0, 0);
        restInputRow.setLayoutParams(restRowParams);

        final EditText etRest = new EditText(activity);
        etRest.setHint(R.string.hint_rest_seconds);
        etRest.setText("1:30");
        etRest.setSingleLine(true);
        etRest.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        etRest.setKeyListener(DigitsKeyListener.getInstance("0123456789:"));
        etRest.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        etRest.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        etRest.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        etRest.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etRest.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        LinearLayout.LayoutParams restParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        restParams.setMargins(0, 0, dp(activity, 8), 0);
        etRest.setLayoutParams(restParams);
        etRest.setOnClickListener(v -> UiHelper.vibrateClick(activity));

        MaterialButton btnPickRest = new MaterialButton(activity);
        btnPickRest.setAllCaps(false);
        btnPickRest.setText(R.string.workout_rest_picker_short_btn);
        btnPickRest.setTextSize(12f);
        btnPickRest.setInsetTop(0);
        btnPickRest.setInsetBottom(0);
        btnPickRest.setMinWidth(0);
        btnPickRest.setMinHeight(0);
        btnPickRest.setPadding(dp(activity, 10), 0, dp(activity, 10), 0);
        btnPickRest.setCornerRadius(dp(activity, 12));
        btnPickRest.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnPickRest.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        btnPickRest.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnPickRest.setStrokeWidth(dp(activity, 1));
        btnPickRest.setContentDescription(activity.getString(R.string.workout_rest_picker_cd));
        btnPickRest.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 44)));
        btnPickRest.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            int curSec = WorkoutTimerController.parseRestToSeconds(etRest.getText().toString(), 90);
            showRestDurationPickerDialog(activity, curSec, pickedSec ->
                    etRest.setText(WorkoutTimerController.formatRestSecondsMmSs(pickedSec)));
        });

        restInputRow.addView(etRest);
        restInputRow.addView(btnPickRest);

        // Normalized muscle group assignment row (auto-detects catalog match or lets user pick for custom exercises)
        final MuscleGroup[] chosenPrimary = {null};
        final List<MuscleGroup> chosenSecondary = new ArrayList<>();
        final String[] chosenEquipment = {""};
        final String[] chosenNotes = {""};

        TextView tvMuscleStatus = new TextView(activity);
        tvMuscleStatus.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        tvMuscleStatus.setTextSize(12f);
        tvMuscleStatus.setLineSpacing(0f, 1.15f);
        tvMuscleStatus.setPadding(dp(activity, 2), dp(activity, 10), dp(activity, 2), dp(activity, 4));
        tvMuscleStatus.setText(R.string.custom_muscle_picker_auto_hint);

        MaterialButton btnPickMuscles = new MaterialButton(activity);
        btnPickMuscles.setAllCaps(false);
        btnPickMuscles.setText(R.string.custom_muscle_picker_button);
        btnPickMuscles.setTextSize(12.5f);
        btnPickMuscles.setInsetTop(0);
        btnPickMuscles.setInsetBottom(0);
        btnPickMuscles.setCornerRadius(dp(activity, 10));
        btnPickMuscles.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnPickMuscles.setTextColor(ContextCompat.getColor(activity, R.color.accent_analytics));
        btnPickMuscles.setStrokeColorResource(R.color.accent_analytics);
        btnPickMuscles.setStrokeWidth(dp(activity, 1));
        btnPickMuscles.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 38)));

        Runnable refreshMuscleLabel = () -> {
            String candidate = etExercise.getText() == null ? "" : etExercise.getText().toString().trim();
            if (chosenPrimary[0] != null) {
                tvMuscleStatus.setText(formatMuscleSummary(activity, chosenPrimary[0], chosenSecondary));
                return;
            }
            if (candidate.isEmpty()) {
                tvMuscleStatus.setText(R.string.custom_muscle_picker_auto_hint);
                return;
            }
            ExerciseMuscleResolver.ResolvedMuscles resolved =
                    ExerciseMuscleResolver.resolve(activity, candidate);
            if (resolved != null) {
                tvMuscleStatus.setText(formatMuscleSummary(activity, resolved.primary, resolved.secondary));
            } else {
                tvMuscleStatus.setText(R.string.custom_muscle_picker_unmapped_hint);
            }
        };

        etExercise.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refreshMuscleLabel.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        btnPickMuscles.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            String candidate = etExercise.getText() == null ? "" : etExercise.getText().toString().trim();
            String labelForPicker = candidate.isEmpty()
                    ? activity.getString(R.string.dialog_new_exercise_title) : candidate;
            CustomExerciseMusclePickerDialog.showFull(activity, labelForPicker,
                    (primary, secondary, equipmentKey, notes) -> {
                        chosenPrimary[0] = primary;
                        chosenSecondary.clear();
                        chosenSecondary.addAll(secondary);
                        chosenEquipment[0] = equipmentKey;
                        chosenNotes[0] = notes;
                        refreshMuscleLabel.run();
                    });
        });

        container.addView(etExercise);
        container.addView(restInputRow);
        container.addView(tvMuscleStatus);
        container.addView(btnPickMuscles);
        builder.setView(container);

        builder.setPositiveButton(R.string.common_add, (dialog, which) -> {
            UiHelper.vibrateSuccess(activity);
            String name = etExercise.getText().toString().trim();
            int sec = WorkoutTimerController.parseRestToSeconds(etRest.getText().toString(), 90);
            String formattedRest = WorkoutTimerController.formatRestSecondsMmSs(sec);
            if (!name.isEmpty()) {
                if (chosenPrimary[0] != null) {
                    CustomExerciseMuscleStore.save(
                            activity, name, chosenPrimary[0], chosenSecondary,
                            chosenEquipment[0], chosenNotes[0]);
                }
                onAdded.accept(name, formattedRest);
            }
        });
        builder.setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(activity));
        builder.show();
    }

    @NonNull
    private static String formatMuscleSummary(@NonNull Context context,
                                              @NonNull MuscleGroup primary,
                                              @NonNull List<MuscleGroup> secondary) {
        StringBuilder sb = new StringBuilder();
        sb.append(context.getString(R.string.custom_muscle_picker_selected_prefix))
                .append(" ")
                .append(context.getString(primary.labelRes));
        if (!secondary.isEmpty()) {
            List<String> secLabels = new ArrayList<>(secondary.size());
            for (MuscleGroup g : secondary) {
                secLabels.add(context.getString(g.labelRes));
            }
            sb.append("  ·  ").append(String.join(", ", secLabels));
        }
        return sb.toString();
    }

    public static void showEditNameDialog(@NonNull Activity activity,
                                          @NonNull String title,
                                          @NonNull String currentName,
                                          @NonNull Consumer<String> onSave) {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setText(currentName);
        input.setSelection(input.length());
        input.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        input.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
        LinearLayout container = new LinearLayout(activity);
        container.setPadding(dp(activity, 24), dp(activity, 8), dp(activity, 24), dp(activity, 4));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            input.requestFocus();
            input.postDelayed(() -> {
                if (!activity.isFinishing() && dialog.isShowing()) {
                    InputMethodManager imm = (InputMethodManager) activity.getSystemService(
                            Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            }, 150);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String updatedName = input.getText().toString().trim();
                if (updatedName.isEmpty()) {
                    input.setError(activity.getString(R.string.error_enter_name));
                    return;
                }
                onSave.accept(updatedName);
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    public static void showRemoveExerciseDialog(@NonNull Activity activity,
                                                @NonNull String exerciseName,
                                                @NonNull Runnable onConfirmed) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_remove_exercise_title)
                .setMessage(activity.getString(R.string.dialog_remove_exercise_message, exerciseName))
                .setPositiveButton(R.string.common_remove, (d, w) -> {
                    UiHelper.vibrateSuccess(activity);
                    onConfirmed.run();
                })
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(activity))
                .show();
    }

    public static void showSetTypePickerDialog(@NonNull Activity activity,
                                               @NonNull SetType currentType,
                                               @NonNull Consumer<SetType> onSelected) {
        SetType[] types = SetType.values();
        String[] labels = new String[types.length];
        int checkedIndex = 0;
        for (int i = 0; i < types.length; i++) {
            labels[i] = activity.getString(types[i].getLabelRes());
            if (types[i] == currentType) {
                checkedIndex = i;
            }
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_set_type_title)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    UiHelper.vibrateClick(activity);
                    onSelected.accept(types[which]);
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    public static void showEditOrDeleteCompletedSetDialog(@NonNull Activity activity,
                                                          @NonNull String currentUnit,
                                                          @NonNull String exerciseName,
                                                          int setNum,
                                                          @NonNull String initialWeight,
                                                          @NonNull String initialReps,
                                                          @NonNull String initialNotes,
                                                          @NonNull CompletedSetEditCallback callback) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(activity.getString(R.string.dialog_edit_set_title, setNum, exerciseName));

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 6));

        final EditText editW = new EditText(activity);
        editW.setText(initialWeight);
        editW.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        editW.setHint(activity.getString(R.string.hint_weight_unit, currentUnit));
        editW.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        editW.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        editW.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        editW.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));

        final EditText editR = new EditText(activity);
        editR.setText(initialReps);
        editR.setInputType(InputType.TYPE_CLASS_NUMBER);
        editR.setHint(R.string.hint_reps);
        editR.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        editR.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        editR.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        editR.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        LinearLayout.LayoutParams editRParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        editRParams.setMargins(0, dp(activity, 10), 0, 0);
        editR.setLayoutParams(editRParams);

        final EditText editNotes = new EditText(activity);
        editNotes.setText(initialNotes);
        editNotes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editNotes.setHint(R.string.hint_set_notes);
        editNotes.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        editNotes.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        editNotes.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        editNotes.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        LinearLayout.LayoutParams notesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        notesParams.setMargins(0, dp(activity, 10), 0, 0);
        editNotes.setLayoutParams(notesParams);

        box.addView(editW);
        box.addView(editR);
        box.addView(editNotes);
        builder.setView(box);

        builder.setPositiveButton(R.string.common_save, (d, w) -> {
            try {
                double newW = Double.parseDouble(editW.getText().toString().trim());
                int newR = Integer.parseInt(editR.getText().toString().trim());
                if (newW > 0 && newR > 0) {
                    UiHelper.vibrateSuccess(activity);
                    callback.onSave(newW, newR, editNotes.getText().toString().trim());
                }
            } catch (NumberFormatException ignored) {
            }
        });

        builder.setNeutralButton(R.string.btn_delete_set, (d, w) -> {
            UiHelper.vibrateSuccess(activity);
            callback.onDelete();
        });

        builder.setNegativeButton(R.string.common_close, (d, w) -> UiHelper.vibrateClick(activity));
        builder.show();
    }

    public static void showTimerSoundOptionsDialog(@NonNull Activity activity,
                                                   @NonNull SharedPreferences timerPreferences,
                                                   @NonNull ActivityResultLauncher<Intent> ringTonePicker) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_timer_sound_title)
                .setItems(new String[]{
                                activity.getString(R.string.timer_sound_pick),
                                activity.getString(R.string.timer_sound_default_alarm),
                                activity.getString(R.string.timer_sound_silent_vibrate),
                                activity.getString(R.string.timer_sound_silent)},
                        (dialog, selected) -> {
                            SharedPreferences.Editor preferences = timerPreferences.edit();
                            if (selected == 0) {
                                Intent picker = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,
                                                RingtoneManager.TYPE_ALL)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,
                                                activity.getString(R.string.timer_sound_picker_title))
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                                                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
                                String savedTone = timerPreferences.getString("tone_uri", null);
                                if (savedTone != null) {
                                    picker.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                            Uri.parse(savedTone));
                                }
                                ringTonePicker.launch(picker);
                            } else if (selected == 1) {
                                preferences.remove("tone_uri").putBoolean("silent", false)
                                        .putBoolean("vibrate", false).apply();
                                Toast.makeText(activity,
                                        activity.getString(R.string.timer_sound_default_selected),
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                preferences.putBoolean("silent", true)
                                        .putBoolean("vibrate", selected == 2).apply();
                                Toast.makeText(activity, selected == 2
                                                ? activity.getString(R.string.timer_sound_silent_vibrate_toast)
                                                : activity.getString(R.string.timer_sound_silent_toast),
                                        Toast.LENGTH_SHORT).show();
                            }
                        })
                .setNegativeButton(R.string.common_close, null)
                .show();
    }

    public static void showPlateCalculatorDialog(@NonNull Activity activity,
                                                 @NonNull String currentUnit,
                                                 double initialTargetWeight) {
        showPlateCalculatorDialog(activity, currentUnit, initialTargetWeight, null);
    }

    public static void showPlateCalculatorDialog(@NonNull Activity activity,
                                                 @NonNull String currentUnit,
                                                 double initialTargetWeight,
                                                 @Nullable Consumer<String> onUnitChanged) {
        final String[] activeUnitCode = {
                UnitConverter.UNIT_LB.equalsIgnoreCase(currentUnit)
                        ? UnitConverter.UNIT_LB : UnitConverter.UNIT_KG
        };
        final PlateCalculator.Unit[] activeUnitHolder = {
                UnitConverter.UNIT_LB.equals(activeUnitCode[0])
                        ? PlateCalculator.Unit.LB : PlateCalculator.Unit.KG
        };

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), dp(activity, 4));
        ScrollView dialogScroll = new ScrollView(activity);
        dialogScroll.addView(content);

        // Compact KG / LB switcher inside Plate Calculator
        LinearLayout unitToggleRow = new LinearLayout(activity);
        unitToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        unitToggleRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        unitToggleRow.setPadding(0, 0, 0, dp(activity, 8));

        MaterialButton btnKg = new MaterialButton(activity);
        MaterialButton btnLb = new MaterialButton(activity);
        for (MaterialButton pill : new MaterialButton[]{btnKg, btnLb}) {
            pill.setAllCaps(false);
            pill.setTextSize(12f);
            pill.setSingleLine(true);
            pill.setInsetTop(0);
            pill.setInsetBottom(0);
            pill.setMinWidth(dp(activity, 44));
            pill.setMinHeight(0);
            pill.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
            pill.setCornerRadius(dp(activity, 10));
        }
        btnKg.setText("kg");
        btnLb.setText("lb");
        LinearLayout.LayoutParams kgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32));
        kgLp.setMargins(0, 0, dp(activity, 6), 0);
        btnKg.setLayoutParams(kgLp);
        btnLb.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32)));
        unitToggleRow.addView(btnKg);
        unitToggleRow.addView(btnLb);
        content.addView(unitToggleRow);

        Runnable styleUnitPills = () -> {
            boolean isKg = UnitConverter.UNIT_KG.equals(activeUnitCode[0]);
            stylePlateUnitPill(activity, btnKg, isKg);
            stylePlateUnitPill(activity, btnLb, !isKg);
        };
        styleUnitPills.run();

        TextView targetLabel = createPlateLabel(activity,
                activity.getString(R.string.plate_calc_target_weight, activeUnitHolder[0].getLabel()));
        content.addView(targetLabel);
        EditText targetInput = createPlateInput(activity, initialTargetWeight);
        content.addView(targetInput);

        LinearLayout quickAdjustments = new LinearLayout(activity);
        quickAdjustments.setOrientation(LinearLayout.HORIZONTAL);
        quickAdjustments.setPadding(0, dp(activity, 6), 0, dp(activity, 10));
        for (double adjustment : new double[]{-10.0, -5.0, -2.5, 2.5, 5.0, 10.0}) {
            MaterialButton button = new MaterialButton(activity);
            button.setText((adjustment > 0 ? "+" : "") + formatPlateWeight(adjustment));
            button.setTextSize(10f);
            button.setMinWidth(0);
            button.setMinHeight(0);
            button.setPadding(dp(activity, 2), 0, dp(activity, 2), 0);
            button.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.surface_elevated));
            button.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                    0, dp(activity, 38), 1f);
            buttonParams.setMargins(dp(activity, 2), 0, dp(activity, 2), 0);
            button.setLayoutParams(buttonParams);
            button.setOnClickListener(v -> {
                double target = parsePlateInput(targetInput, 0.0);
                targetInput.setText(formatPlateWeight(Math.max(0.0, target + adjustment)));
                targetInput.setSelection(targetInput.length());
            });
            quickAdjustments.addView(button);
        }
        content.addView(quickAdjustments);

        TextView barLabel = createPlateLabel(activity,
                activity.getString(R.string.plate_calc_bar_weight, activeUnitHolder[0].getLabel()));
        content.addView(barLabel);
        EditText barInput = createPlateInput(activity, activeUnitHolder[0].getDefaultBarWeight());
        content.addView(barInput);

        TextView combinationLabel = createPlateLabel(activity,
                activity.getString(R.string.plate_calc_per_side));
        combinationLabel.setPadding(0, dp(activity, 14), 0, dp(activity, 4));
        content.addView(combinationLabel);
        LinearLayout plateDisplay = new LinearLayout(activity);
        plateDisplay.setOrientation(LinearLayout.VERTICAL);
        content.addView(plateDisplay);

        TextView achievedText = createPlateLabel(activity, "");
        achievedText.setTextSize(14f);
        achievedText.setTypeface(achievedText.getTypeface(), Typeface.BOLD);
        achievedText.setTextColor(ContextCompat.getColor(activity, R.color.pastel_blue));
        achievedText.setPadding(0, dp(activity, 12), 0, dp(activity, 2));
        content.addView(achievedText);

        TextView residualText = createPlateLabel(activity, "");
        residualText.setTextSize(12f);
        content.addView(residualText);

        Runnable updateResult = () -> {
            PlateCalculator.Unit unit = activeUnitHolder[0];
            try {
                double target = Double.parseDouble(targetInput.getText().toString().trim());
                double bar = Double.parseDouble(barInput.getText().toString().trim());
                PlateCalculator.Result result = PlateCalculator.calculate(target, bar, unit);
                plateDisplay.removeAllViews();
                if (result.getPlatesPerSide().isEmpty()) {
                    TextView noPlates = createPlateLabel(activity,
                            activity.getString(R.string.plate_calc_bar_only));
                    noPlates.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
                    plateDisplay.addView(noPlates);
                } else {
                    for (PlateCalculator.PlateCount plate : result.getPlatesPerSide()) {
                        TextView plateView = createPlateLabel(activity,
                                "●  " + formatPlateWeight(plate.getWeight()) + " "
                                        + unit.getLabel() + "  ×  " + plate.getCount());
                        plateView.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
                        plateView.setPadding(dp(activity, 10), dp(activity, 7),
                                dp(activity, 10), dp(activity, 7));
                        GradientDrawable chip = new GradientDrawable();
                        chip.setColor(ContextCompat.getColor(activity, R.color.surface_elevated));
                        chip.setCornerRadius(dp(activity, 8));
                        plateView.setBackground(chip);
                        LinearLayout.LayoutParams plateParams = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        plateParams.setMargins(0, dp(activity, 3), 0, dp(activity, 3));
                        plateView.setLayoutParams(plateParams);
                        plateDisplay.addView(plateView);
                    }
                }

                achievedText.setText(activity.getString(R.string.plate_calc_achieved,
                        formatPlateWeight(result.getAchievedWeight()), unit.getLabel()));
                if (!result.hasResidual()) {
                    residualText.setText(R.string.plate_calc_no_residual);
                    residualText.setTextColor(ContextCompat.getColor(activity, R.color.positive_gain));
                } else if (result.getResidualWeight() < 0) {
                    residualText.setText(activity.getString(R.string.plate_calc_bar_exceeds,
                            formatPlateWeight(Math.abs(result.getResidualWeight())), unit.getLabel()));
                    residualText.setTextColor(ContextCompat.getColor(activity, R.color.negative_drop));
                } else {
                    residualText.setText(activity.getString(R.string.plate_calc_residual,
                            formatPlateWeight(result.getResidualWeight()), unit.getLabel()));
                    residualText.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
                }
            } catch (IllegalArgumentException exception) {
                plateDisplay.removeAllViews();
                achievedText.setText(R.string.plate_calc_invalid);
                residualText.setText("");
            }
        };

        Consumer<String> switchPlateUnit = targetCode -> {
            if (targetCode.equals(activeUnitCode[0])) {
                return;
            }
            UiHelper.vibrateClick(activity);
            String oldCode = activeUnitCode[0];
            PlateCalculator.Unit oldUnit = activeUnitHolder[0];
            PlateCalculator.Unit newUnit = UnitConverter.UNIT_LB.equals(targetCode)
                    ? PlateCalculator.Unit.LB : PlateCalculator.Unit.KG;

            activeUnitCode[0] = targetCode;
            activeUnitHolder[0] = newUnit;
            UnitConverter.setPreferredUnit(activity, targetCode);

            double currentTarget = parsePlateInput(targetInput, 0.0);
            if (currentTarget > 0.0) {
                double convertedTarget = UnitConverter.fromStorageKg(
                        UnitConverter.toStorageKg(currentTarget, oldCode), targetCode);
                targetInput.setText(formatPlateWeight(convertedTarget));
            }
            double currentBar = parsePlateInput(barInput, oldUnit.getDefaultBarWeight());
            if (Math.abs(currentBar - oldUnit.getDefaultBarWeight()) < 0.05) {
                barInput.setText(formatPlateWeight(newUnit.getDefaultBarWeight()));
            } else if (currentBar > 0.0) {
                double convertedBar = UnitConverter.fromStorageKg(
                        UnitConverter.toStorageKg(currentBar, oldCode), targetCode);
                barInput.setText(formatPlateWeight(convertedBar));
            }

            targetLabel.setText(activity.getString(R.string.plate_calc_target_weight, newUnit.getLabel()));
            barLabel.setText(activity.getString(R.string.plate_calc_bar_weight, newUnit.getLabel()));
            styleUnitPills.run();
            updateResult.run();
            if (onUnitChanged != null) {
                onUnitChanged.accept(targetCode);
            }
        };
        btnKg.setOnClickListener(v -> switchPlateUnit.accept(UnitConverter.UNIT_KG));
        btnLb.setOnClickListener(v -> switchPlateUnit.accept(UnitConverter.UNIT_LB));

        TextWatcher resultWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateResult.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };
        targetInput.addTextChangedListener(resultWatcher);
        barInput.addTextChangedListener(resultWatcher);
        updateResult.run();

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.plate_calc_title)
                .setView(dialogScroll)
                .setNegativeButton(R.string.common_close, (dialog1, which) -> UiHelper.vibrateClick(activity))
                .setPositiveButton(R.string.common_done, null)
                .create();
        dialog.show();
        DialogInsetsHelper.configureCenteredAlertDialog(dialog);
    }

    private static void stylePlateUnitPill(@NonNull Activity activity,
                                           @NonNull MaterialButton pill,
                                           boolean active) {
        if (active) {
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.pastel_blue));
            pill.setTextColor(ContextCompat.getColor(activity, R.color.bg_dark));
            pill.setStrokeWidth(0);
        } else {
            pill.setTypeface(Typeface.DEFAULT);
            pill.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
            pill.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
            pill.setStrokeColorResource(R.color.btn_secondary_stroke);
            pill.setStrokeWidth(dp(activity, 1));
        }
    }

    private static MaterialButton createDialogOptionButton(Activity activity, String label,
                                                           int bgColorRes, int textColorRes,
                                                           boolean bold) {
        MaterialButton button = new MaterialButton(activity);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(14f);
        if (bold) {
            button.setTypeface(button.getTypeface(), Typeface.BOLD);
        }
        button.setCornerRadius(dp(activity, 12));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setBackgroundTintList(ContextCompat.getColorStateList(activity, bgColorRes));
        button.setTextColor(ContextCompat.getColor(activity, textColorRes));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 44));
        params.setMargins(0, 0, 0, dp(activity, 8));
        button.setLayoutParams(params);
        return button;
    }

    private static TextView createPlateLabel(Activity activity, String text) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
        label.setTextSize(12f);
        return label;
    }

    private static EditText createPlateInput(Activity activity, double value) {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(formatPlateWeight(value));
        input.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        input.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        input.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        input.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        input.setSelectAllOnFocus(true);
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 46)));
        return input;
    }

    private static double parsePlateInput(EditText input, double fallback) {
        try {
            return Double.parseDouble(input.getText().toString().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String formatPlateWeight(double weight) {
        return String.format(Locale.US, "%.2f", weight);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
