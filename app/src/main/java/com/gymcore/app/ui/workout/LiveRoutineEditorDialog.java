package com.gymcore.app.ui.workout;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Live routine editor shown during an active workout session.
 * Mirrors the UX of "Editar rutina" in WorkoutFragment (rename session & exercises, reorder ↑/↓,
 * add and remove exercises) while preserving stable {@code blockId}s so neither registered sets
 * nor typed unmarked values are lost, and requiring explicit confirmation before removing any
 * exercise that already has completed sets.
 */
public final class LiveRoutineEditorDialog {

    public interface Callback {
        void onSaved(@NonNull String updatedSessionName,
                     @NonNull List<ActiveWorkoutDraftStore.LiveEditItem> items);
    }

    private static final class EditableRow {
        @Nullable
        final String blockId;
        final int restSeconds;
        final int completedSetsCount;
        final LinearLayout rowView;
        final EditText input;

        EditableRow(@Nullable String blockId, int restSeconds, int completedSetsCount,
                    @NonNull LinearLayout rowView, @NonNull EditText input) {
            this.blockId = blockId;
            this.restSeconds = restSeconds;
            this.completedSetsCount = completedSetsCount;
            this.rowView = rowView;
            this.input = input;
        }
    }

    private LiveRoutineEditorDialog() {
    }

    public static void show(@NonNull Activity activity,
                            @NonNull String currentSessionName,
                            @NonNull List<ActiveWorkoutDraftStore.ExerciseDraft> currentExercises,
                            @NonNull Callback callback) {
        ScrollView scrollView = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8));
        scrollView.addView(root);

        TextView lblName = new TextView(activity);
        lblName.setText(R.string.label_routine_name);
        lblName.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        lblName.setTextSize(12f);
        lblName.setPadding(0, 0, 0, dp(activity, 4));
        root.addView(lblName);

        EditText etSessionName = new EditText(activity);
        etSessionName.setSingleLine(true);
        etSessionName.setText(currentSessionName);
        etSessionName.setSelection(etSessionName.length());
        etSessionName.setHint(R.string.label_routine_name);
        etSessionName.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        etSessionName.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        etSessionName.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etSessionName.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        root.addView(etSessionName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView lblExercises = new TextView(activity);
        lblExercises.setText(R.string.label_routine_exercises_reorder);
        lblExercises.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        lblExercises.setTextSize(12f);
        lblExercises.setPadding(0, dp(activity, 12), 0, dp(activity, 6));
        root.addView(lblExercises);

        LinearLayout exercisesListContainer = new LinearLayout(activity);
        exercisesListContainer.setOrientation(LinearLayout.VERTICAL);
        UiHelper.enableSmoothLayoutTransitions(exercisesListContainer);
        root.addView(exercisesListContainer);

        List<EditableRow> rows = new ArrayList<>();

        Runnable refreshOrderControls = () -> {
            int count = exercisesListContainer.getChildCount();
            for (int i = 0; i < count; i++) {
                LinearLayout row = (LinearLayout) exercisesListContainer.getChildAt(i);
                Button btnUp = row.findViewWithTag("btn_up");
                Button btnDown = row.findViewWithTag("btn_down");
                if (btnUp != null) {
                    btnUp.setEnabled(i > 0);
                    btnUp.setAlpha(i > 0 ? 1f : 0.35f);
                }
                if (btnDown != null) {
                    btnDown.setEnabled(i < count - 1);
                    btnDown.setAlpha(i < count - 1 ? 1f : 0.35f);
                }
            }
        };

        RowAdder addRow = (blockId, initialName, restSeconds, completedCount) -> {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, 0, 0, dp(activity, 8));
            row.setLayoutParams(rowParams);

            EditText etExercise = new EditText(activity);
            etExercise.setSingleLine(false);
            etExercise.setHorizontallyScrolling(false);
            etExercise.setMaxLines(2);
            etExercise.setText(initialName);
            etExercise.setHint(R.string.hint_exercise_name);
            etExercise.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
            etExercise.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
            etExercise.setTextSize(13.5f);
            etExercise.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
            etExercise.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
            etExercise.setMinHeight(dp(activity, 40));
            LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            inputParams.setMargins(0, 0, dp(activity, 6), 0);
            etExercise.setLayoutParams(inputParams);

            EditableRow editableRow = new EditableRow(blockId, restSeconds, completedCount, row, etExercise);
            rows.add(editableRow);

            MaterialButton btnUp = createSmallIconButton(activity, "↑",
                    R.color.btn_secondary_bg, R.color.btn_secondary_text);
            btnUp.setTag("btn_up");
            btnUp.setOnClickListener(v -> {
                UiHelper.vibrateClick(activity);
                int idx = exercisesListContainer.indexOfChild(row);
                if (idx > 0) {
                    exercisesListContainer.removeViewAt(idx);
                    exercisesListContainer.addView(row, idx - 1);
                    EditableRow moved = rows.remove(idx);
                    rows.add(idx - 1, moved);
                    refreshOrderControls.run();
                }
            });

            MaterialButton btnDown = createSmallIconButton(activity, "↓",
                    R.color.btn_secondary_bg, R.color.btn_secondary_text);
            btnDown.setTag("btn_down");
            btnDown.setOnClickListener(v -> {
                UiHelper.vibrateClick(activity);
                int idx = exercisesListContainer.indexOfChild(row);
                if (idx >= 0 && idx < exercisesListContainer.getChildCount() - 1) {
                    exercisesListContainer.removeViewAt(idx);
                    exercisesListContainer.addView(row, idx + 1);
                    EditableRow moved = rows.remove(idx);
                    rows.add(idx + 1, moved);
                    refreshOrderControls.run();
                }
            });

            MaterialButton btnRemove = createSmallIconButton(activity, "✕",
                    R.color.surface_elevated, R.color.negative_drop);
            btnRemove.setOnClickListener(v -> {
                UiHelper.vibrateClick(activity);
                Runnable performRemoval = () -> {
                    int idx = exercisesListContainer.indexOfChild(row);
                    if (idx >= 0) {
                        exercisesListContainer.removeViewAt(idx);
                        rows.remove(idx);
                        refreshOrderControls.run();
                    }
                };
                if (editableRow.completedSetsCount > 0) {
                    String display = etExercise.getText().toString().trim();
                    if (display.isEmpty()) {
                        display = initialName;
                    }
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.workout_live_edit_remove_logged_title)
                            .setMessage(activity.getString(
                                    R.string.workout_live_edit_remove_logged_msg,
                                    display, editableRow.completedSetsCount))
                            .setPositiveButton(R.string.common_remove, (d, w) -> {
                                UiHelper.vibrateSuccess(activity);
                                performRemoval.run();
                            })
                            .setNegativeButton(R.string.common_cancel,
                                    (d, w) -> UiHelper.vibrateClick(activity))
                            .show();
                } else {
                    performRemoval.run();
                }
            });

            row.addView(etExercise);
            row.addView(btnUp);
            row.addView(btnDown);
            row.addView(btnRemove);
            exercisesListContainer.addView(row);
            refreshOrderControls.run();
        };

        for (ActiveWorkoutDraftStore.ExerciseDraft ex : currentExercises) {
            addRow.add(ex.blockId, ex.name, ex.restSeconds, ex.countCompletedSets());
        }

        LinearLayout addNewRow = new LinearLayout(activity);
        addNewRow.setOrientation(LinearLayout.HORIZONTAL);
        addNewRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams addRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addRowParams.setMargins(0, dp(activity, 4), 0, 0);
        addNewRow.setLayoutParams(addRowParams);

        EditText etNewExercise = new EditText(activity);
        etNewExercise.setSingleLine(true);
        etNewExercise.setHint(R.string.hint_new_exercise);
        etNewExercise.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        etNewExercise.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        etNewExercise.setTextSize(13.5f);
        etNewExercise.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etNewExercise.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
        LinearLayout.LayoutParams newExParams = new LinearLayout.LayoutParams(
                0, dp(activity, 40), 1f);
        newExParams.setMargins(0, 0, dp(activity, 6), 0);
        etNewExercise.setLayoutParams(newExParams);

        MaterialButton btnAddEx = new MaterialButton(activity);
        btnAddEx.setAllCaps(false);
        btnAddEx.setText(R.string.btn_add_exercise_short);
        btnAddEx.setTextSize(12f);
        btnAddEx.setInsetTop(0);
        btnAddEx.setInsetBottom(0);
        btnAddEx.setMinWidth(0);
        btnAddEx.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        btnAddEx.setCornerRadius(dp(activity, 12));
        btnAddEx.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnAddEx.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
        btnAddEx.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnAddEx.setStrokeWidth(dp(activity, 1));
        btnAddEx.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 40)));
        btnAddEx.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            String candidate = etNewExercise.getText().toString().trim();
            if (candidate.isEmpty()) {
                etNewExercise.setError(activity.getString(R.string.error_enter_exercise));
                return;
            }
            addRow.add(null, candidate, 90, 0);
            etNewExercise.setText("");
            etNewExercise.setError(null);
        });

        addNewRow.addView(etNewExercise);
        addNewRow.addView(btnAddEx);
        root.addView(addNewRow);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.workout_live_edit_title)
                .setView(scrollView)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(activity))
                .setPositiveButton(R.string.common_save, null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String updatedName = etSessionName.getText().toString().trim();
                    if (updatedName.isEmpty()) {
                        etSessionName.setError(activity.getString(R.string.error_enter_name));
                        return;
                    }

                    List<ActiveWorkoutDraftStore.LiveEditItem> result = new ArrayList<>();
                    for (EditableRow row : rows) {
                        String clean = row.input.getText().toString().trim();
                        if (clean.isEmpty()) {
                            if (row.completedSetsCount > 0) {
                                row.input.setError(activity.getString(R.string.error_enter_exercise));
                                row.input.requestFocus();
                                return;
                            }
                            continue;
                        }
                        result.add(new ActiveWorkoutDraftStore.LiveEditItem(
                                row.blockId, clean, row.restSeconds));
                    }

                    String pendingNew = etNewExercise.getText().toString().trim();
                    if (!pendingNew.isEmpty()) {
                        result.add(new ActiveWorkoutDraftStore.LiveEditItem(null, pendingNew, 90));
                    }

                    UiHelper.vibrateSuccess(activity);
                    dialog.dismiss();
                    callback.onSaved(updatedName, result);
                }));

        dialog.show();
        DialogInsetsHelper.configureCenteredAlertDialog(dialog);
    }

    private interface RowAdder {
        void add(@Nullable String blockId, @NonNull String name, int restSeconds, int completedCount);
    }

    private static MaterialButton createSmallIconButton(@NonNull Context context,
                                                        @NonNull String label,
                                                        int bgColorRes,
                                                        int textColorRes) {
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(14f);
        button.setTypeface(button.getTypeface(), Typeface.BOLD);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        button.setCornerRadius(dp(context, 10));
        button.setBackgroundTintList(ContextCompat.getColorStateList(context, bgColorRes));
        button.setTextColor(ContextCompat.getColor(context, textColorRes));
        button.setStrokeColorResource(R.color.btn_secondary_stroke);
        button.setStrokeWidth(dp(context, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(context, 32), dp(context, 32));
        params.setMargins(0, 0, dp(context, 4), 0);
        button.setLayoutParams(params);
        return button;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
