package com.gymcore.app.ui.workout;

import android.content.ClipData;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.WorkoutViewModel;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.SetType;
import com.gymcore.app.models.SetLog;
import com.gymcore.app.ui.ExerciseGuideBottomSheet;
import com.gymcore.app.ui.WorkoutDialogsHelper;
import com.gymcore.app.util.PrCalculator;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds and manages the dynamic exercise blocks of an active workout session:
 * exercise cards, set rows, set-type pickers (NORMAL/WARMUP/FAILURE/DROPSET), the previous
 * session comparison column (ANT.), PR badges, unit refresh and long-press drag &amp; drop.
 * Extracted from WorkoutActivity without changing behavior, haptics or visuals.
 */
public final class WorkoutExerciseListController {

    /** Callbacks into the hosting activity (session state, timers and PR celebration). */
    public interface Host {
        long getSessionId();

        @NonNull
        String getCurrentUnit();

        void onStructureModified();

        void onPersonalRecord(@NonNull PrCalculator.PersonalRecords records);

        void startRestForExercise(@NonNull String restSeconds, @NonNull String exerciseName);
    }

    private interface UnitRefreshListener {
        void onUnitChanged(String oldUnit, String newUnit);
    }

    private final AppCompatActivity activity;
    private final WorkoutViewModel viewModel;
    private final LinearLayout container;
    private final Host host;
    private final Map<String, List<SetLog>> previousSetsByExercise = new HashMap<>();
    private final List<UnitRefreshListener> unitRefreshListeners = new ArrayList<>();

    private View draggedExerciseView;
    private View draggedSetView;
    private LinearLayout draggedSetParent;

    public WorkoutExerciseListController(@NonNull AppCompatActivity activity,
                                         @NonNull WorkoutViewModel viewModel,
                                         @NonNull LinearLayout container,
                                         @NonNull Host host) {
        this.activity = activity;
        this.viewModel = viewModel;
        this.container = container;
        this.host = host;
    }

    /** Converts every visible weight/header after the global KG/LB unit toggle. */
    public void onUnitChanged(@NonNull String oldUnit, @NonNull String newUnit) {
        for (UnitRefreshListener listener : unitRefreshListeners) {
            listener.onUnitChanged(oldUnit, newUnit);
        }
    }

    /**
     * Rebuilds exercise blocks after rotation/process restore: groups the Room sets by exercise
     * (case-insensitive) keeping the original order and the saved per-exercise rest seconds.
     */
    public void restoreExerciseBlocks(@NonNull List<SetLogEntity> sets,
                                      @Nullable List<String> fallbackExercises,
                                      @Nullable List<String> fallbackRests) {
        java.util.LinkedHashMap<String, List<SetLogEntity>> setsByExerciseKey = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String, String> displayNameByKey = new java.util.LinkedHashMap<>();
        Map<String, String> restByKey = new HashMap<>();

        if (fallbackExercises != null) {
            for (int i = 0; i < fallbackExercises.size(); i++) {
                String ex = fallbackExercises.get(i);
                if (ex == null || ex.trim().isEmpty()) continue;
                String key = ex.trim().toLowerCase(Locale.US);
                displayNameByKey.put(key, ex.trim());
                setsByExerciseKey.put(key, new ArrayList<>());
                if (fallbackRests != null && i < fallbackRests.size() && fallbackRests.get(i) != null) {
                    restByKey.put(key, fallbackRests.get(i));
                }
            }
        }

        for (SetLogEntity entity : sets) {
            if (entity.isDeleted || entity.exerciseName == null || entity.exerciseName.trim().isEmpty()) {
                continue;
            }
            String clean = entity.exerciseName.trim();
            String key = clean.toLowerCase(Locale.US);
            if (!displayNameByKey.containsKey(key)) {
                displayNameByKey.put(key, clean);
            }
            setsByExerciseKey.computeIfAbsent(key, k -> new ArrayList<>()).add(entity);
        }

        for (Map.Entry<String, String> entry : displayNameByKey.entrySet()) {
            String key = entry.getKey();
            String rest = restByKey.containsKey(key) ? restByKey.get(key) : "90";
            List<SetLogEntity> restoredSets = setsByExerciseKey.get(key);
            loadExerciseBlock(entry.getValue(), rest,
                    restoredSets == null ? Collections.emptyList() : restoredSets);
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
    private void showEditExerciseNameDialog(String[] exerciseName, TextView titleView) {
        String oldName = exerciseName[0];
        WorkoutDialogsHelper.showEditNameDialog(activity,
                activity.getString(R.string.dialog_edit_exercise_title),
                oldName,
                updatedName -> {
                    if (updatedName.equals(oldName)) {
                        return;
                    }
                    exerciseName[0] = updatedName;
                    titleView.setText(updatedName);
                    titleView.setContentDescription(activity.getString(R.string.cd_edit_exercise_name, updatedName));
                    List<SetLog> previous = previousSetsByExercise.remove(oldName);
                    if (previous != null) {
                        previousSetsByExercise.put(updatedName, previous);
                    }
                    host.onStructureModified();
                    if (host.getSessionId() > 0) {
                        viewModel.renameSessionExercise(host.getSessionId(), oldName, updatedName);
                    }
                });
    }

    // ================= ARRASTRAR Y SOLTAR (LONG PRESS) =================

    private void enableExerciseDrag(View handleView, final LinearLayout exerciseCard) {
        handleView.setOnLongClickListener(v -> {
            HapticFeedbackHelper.dragStarted(activity);
            draggedExerciseView = exerciseCard;
            ClipData data = ClipData.newPlainText("exercise", "move");
            View.DragShadowBuilder shadowBuilder = new View.DragShadowBuilder(exerciseCard);
            exerciseCard.setAlpha(0.6f);
            exerciseCard.startDragAndDrop(data, shadowBuilder, exerciseCard, 0);
            return true;
        });

        exerciseCard.setOnDragListener((targetView, event) -> {
            if (draggedExerciseView == null || draggedExerciseView == targetView) {
                return event.getAction() == DragEvent.ACTION_DRAG_STARTED;
            }
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                return true;
            } else if (action == DragEvent.ACTION_DRAG_ENTERED) {
                int fromIdx = container.indexOfChild(draggedExerciseView);
                int toIdx = container.indexOfChild(targetView);
                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                    container.removeViewAt(fromIdx);
                    container.addView(draggedExerciseView, toIdx);
                    host.onStructureModified();
                }
                return true;
            } else if (action == DragEvent.ACTION_DROP || action == DragEvent.ACTION_DRAG_ENDED) {
                draggedExerciseView.setAlpha(1.0f);
                if (action == DragEvent.ACTION_DRAG_ENDED) {
                    draggedExerciseView = null;
                }
                return true;
            }
            return false;
        });
    }

    private void enableSetDrag(View handleView, final LinearLayout setRow, final LinearLayout setsContainer) {
        handleView.setOnLongClickListener(v -> {
            HapticFeedbackHelper.dragStarted(activity);
            draggedSetView = setRow;
            draggedSetParent = setsContainer;
            ClipData data = ClipData.newPlainText("set", "move");
            View.DragShadowBuilder shadowBuilder = new View.DragShadowBuilder(setRow);
            setRow.setAlpha(0.55f);
            setRow.startDragAndDrop(data, shadowBuilder, setRow, 0);
            return true;
        });

        setRow.setOnDragListener((targetView, event) -> {
            if (draggedSetView == null || draggedSetParent != setsContainer || draggedSetView == targetView) {
                return event.getAction() == DragEvent.ACTION_DRAG_STARTED;
            }
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                return true;
            } else if (action == DragEvent.ACTION_DRAG_ENTERED) {
                int fromIdx = setsContainer.indexOfChild(draggedSetView);
                int toIdx = setsContainer.indexOfChild(targetView);
                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                    setsContainer.removeViewAt(fromIdx);
                    setsContainer.addView(draggedSetView, toIdx);
                    renumberSets(setsContainer);
                }
                return true;
            } else if (action == DragEvent.ACTION_DROP || action == DragEvent.ACTION_DRAG_ENDED) {
                draggedSetView.setAlpha(1.0f);
                renumberSets(setsContainer);
                if (action == DragEvent.ACTION_DRAG_ENDED) {
                    draggedSetView = null;
                    draggedSetParent = null;
                }
                return true;
            }
            return false;
        });
    }

    private void renumberSets(LinearLayout setsContainer) {
        for (int i = 0; i < setsContainer.getChildCount(); i++) {
            View child = setsContainer.getChildAt(i);
            TextView tvNum = child.findViewWithTag("set_number_tv");
            if (tvNum != null) {
                tvNum.setText(String.valueOf(i + 1));
            }
        }
    }

    // ================= EJERCICIOS Y SERIES =================

    public void loadExerciseBlock(String exerciseName, String initialRest,
                                   @NonNull List<SetLogEntity> restoredSets) {
        LiveData<List<SetLog>> liveData = viewModel.observePreviousSessionSets(exerciseName, host.getSessionId());
        liveData.observe(activity, new Observer<List<SetLog>>() {
            @Override
            public void onChanged(List<SetLog> previousSets) {
                liveData.removeObserver(this);
                addExerciseBlock(exerciseName, initialRest,
                        previousSets == null ? Collections.emptyList() : previousSets,
                        restoredSets);
            }
        });
    }

    private void addExerciseBlock(String exerciseName, String initialRest,
                                  List<SetLog> previousSets,
                                  List<SetLogEntity> restoredSets) {
        final String[] activeExerciseName = {exerciseName};
        final LinearLayout card = new LinearLayout(activity);
        card.setTag(activeExerciseName);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));
        card.setPadding(dp(10), dp(12), dp(10), dp(12));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cardParams.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(cardParams);

        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(0, 0, 0, dp(6));

        TextView tvDragHandle = new TextView(activity);
        tvDragHandle.setText("☰");
        tvDragHandle.setTextSize(15f);
        tvDragHandle.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        tvDragHandle.setPadding(dp(4), 0, dp(6), 0);

        TextView tvExName = new TextView(activity);
        tvExName.setText(activeExerciseName[0]);
        tvExName.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        tvExName.setTextSize(16f);
        tvExName.setTypeface(tvExName.getTypeface(), Typeface.BOLD);
        tvExName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvExName.setContentDescription(activity.getString(R.string.cd_edit_exercise_name, exerciseName));
        UiHelper.attachPressAnimation(tvExName);
        tvExName.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            showEditExerciseNameDialog(activeExerciseName, tvExName);
        });

        ImageButton btnExerciseGuide = new ImageButton(activity);
        btnExerciseGuide.setImageResource(R.drawable.ic_info);
        btnExerciseGuide.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btnExerciseGuide.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        btnExerciseGuide.setPadding(dp(6), dp(6), dp(6), dp(6));
        btnExerciseGuide.setContentDescription(activity.getString(R.string.cd_exercise_guide));
        LinearLayout.LayoutParams guideParams = new LinearLayout.LayoutParams(dp(32), dp(32));
        guideParams.setMargins(dp(4), 0, dp(6), 0);
        btnExerciseGuide.setLayoutParams(guideParams);
        UiHelper.attachPressAnimation(btnExerciseGuide);
        btnExerciseGuide.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            ExerciseGuideBottomSheet.newInstance(activeExerciseName[0])
                    .show(activity.getSupportFragmentManager(), "exercise_guide");
        });

        MaterialButton btnDeleteExercise = new MaterialButton(activity);
        btnDeleteExercise.setAllCaps(false);
        btnDeleteExercise.setText(R.string.btn_remove_short);
        btnDeleteExercise.setTextSize(12f);
        btnDeleteExercise.setPadding(dp(8), 0, dp(8), 0);
        btnDeleteExercise.setCornerRadius(dp(12));
        btnDeleteExercise.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnDeleteExercise.setTextColor(ContextCompat.getColor(activity, R.color.negative_drop));
        btnDeleteExercise.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnDeleteExercise.setStrokeWidth(dp(1));
        btnDeleteExercise.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
        btnDeleteExercise.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            WorkoutDialogsHelper.showRemoveExerciseDialog(activity, activeExerciseName[0], () -> {
                host.onStructureModified();
                container.removeView(card);
            });
        });

        enableExerciseDrag(tvDragHandle, card);

        titleRow.addView(tvDragHandle);
        titleRow.addView(tvExName);
        titleRow.addView(btnExerciseGuide);
        titleRow.addView(btnDeleteExercise);
        card.addView(titleRow);

        LinearLayout restRow = new LinearLayout(activity);
        restRow.setOrientation(LinearLayout.HORIZONTAL);
        restRow.setGravity(Gravity.CENTER_VERTICAL);
        restRow.setPadding(0, 0, 0, dp(8));

        TextView tvRestLabel = new TextView(activity);
        tvRestLabel.setText(R.string.label_exercise_rest_seconds);
        tvRestLabel.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        tvRestLabel.setTextSize(12f);
        tvRestLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String cleanRestDigits = initialRest == null ? "90" : initialRest.replaceAll("[^0-9]", "");
        if (cleanRestDigits.isEmpty()) {
            cleanRestDigits = "90";
        } else if (cleanRestDigits.length() > 3) {
            cleanRestDigits = cleanRestDigits.substring(0, 3);
        }

        final EditText etExerciseRest = new EditText(activity);
        etExerciseRest.setTag("exercise_rest_et");
        etExerciseRest.setText(cleanRestDigits);
        etExerciseRest.setHint("90");
        etExerciseRest.setSingleLine(true);
        etExerciseRest.setInputType(InputType.TYPE_CLASS_NUMBER);
        etExerciseRest.setKeyListener(DigitsKeyListener.getInstance("0123456789"));
        etExerciseRest.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        etExerciseRest.setGravity(Gravity.CENTER);
        etExerciseRest.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        etExerciseRest.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        etExerciseRest.setTextSize(13f);
        etExerciseRest.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etExerciseRest.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(40)));
        etExerciseRest.setOnClickListener(v -> UiHelper.vibrateClick(activity));

        restRow.addView(tvRestLabel);
        restRow.addView(etExerciseRest);
        card.addView(restRow);

        previousSetsByExercise.put(activeExerciseName[0], previousSets);

        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setPadding(dp(2), 0, dp(2), dp(4));

        final TextView tvUnitHeader = makeHeaderText(host.getCurrentUnit().toLowerCase(Locale.US), 1.05f);
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_set), 0.65f));
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_previous_short), 1.0f));
        headerRow.addView(tvUnitHeader);
        headerRow.addView(makeHeaderText(activity.getString(R.string.col_reps), 0.9f));
        headerRow.addView(makeHeaderText("✓", 0.7f));
        card.addView(headerRow);

        unitRefreshListeners.add((oldUnit, newUnit) -> tvUnitHeader.setText(newUnit.toLowerCase(Locale.US)));

        LinearLayout setsContainer = new LinearLayout(activity);
        setsContainer.setOrientation(LinearLayout.VERTICAL);
        UiHelper.enableSmoothLayoutTransitions(setsContainer);
        card.addView(setsContainer);

        int initialRows = Math.max(3, Math.max(previousSets.size(), restoredSets.size()));
        for (int i = 0; i < initialRows; i++) {
            SetLogEntity restored = i < restoredSets.size() ? restoredSets.get(i) : null;
            addSetInputRow(activeExerciseName, setsContainer, etExerciseRest, restored);
        }

        LinearLayout actionsRow = new LinearLayout(activity);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setPadding(0, dp(6), 0, 0);

        MaterialButton btnAddSet = new MaterialButton(activity);
        btnAddSet.setAllCaps(false);
        btnAddSet.setText(R.string.btn_add_set);
        btnAddSet.setTextSize(13f);
        btnAddSet.setCornerRadius(dp(12));
        btnAddSet.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnAddSet.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
        btnAddSet.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnAddSet.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
        addParams.setMargins(0, 0, dp(6), 0);
        btnAddSet.setLayoutParams(addParams);
        btnAddSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            addSetInputRow(activeExerciseName, setsContainer, etExerciseRest, null);
        });

        MaterialButton btnRemoveSet = new MaterialButton(activity);
        btnRemoveSet.setAllCaps(false);
        btnRemoveSet.setText(R.string.btn_remove_short);
        btnRemoveSet.setTextSize(13f);
        btnRemoveSet.setCornerRadius(dp(12));
        btnRemoveSet.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnRemoveSet.setTextColor(ContextCompat.getColor(activity, R.color.negative_drop));
        btnRemoveSet.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnRemoveSet.setStrokeWidth(dp(1));
        btnRemoveSet.setLayoutParams(new LinearLayout.LayoutParams(dp(106), dp(38)));
        btnRemoveSet.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            int count = setsContainer.getChildCount();
            if (count > 1) {
                LinearLayout lastRow = (LinearLayout) setsContainer.getChildAt(count - 1);
                Object tag = lastRow.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    viewModel.deleteSet((Long) tag);
                }
                setsContainer.removeViewAt(count - 1);
                renumberSets(setsContainer);
            }
        });

        UiHelper.attachPressAnimation(btnAddSet, btnRemoveSet);
        actionsRow.addView(btnAddSet);
        actionsRow.addView(btnRemoveSet);
        card.addView(actionsRow);

        container.addView(card);
    }

    private TextView makeHeaderText(String text, float weight) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        tv.setTextSize(10f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return tv;
    }

    private void addSetInputRow(String[] exerciseName, LinearLayout setsContainer,
                                final EditText etExerciseRest,
                                @Nullable SetLogEntity restoredSet) {
        int initialSetNumber = setsContainer.getChildCount() + 1;

        List<SetLog> prevList = previousSetsByExercise.get(exerciseName[0]);
        final SetLog prevSet = (prevList != null && initialSetNumber - 1 < prevList.size())
                ? prevList.get(initialSetNumber - 1)
                : null;

        final LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        row.setTag(restoredSet != null ? restoredSet.id : -1L);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.setMargins(0, 0, 0, dp(4));
        row.setLayoutParams(rowParams);
        row.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));

        final TextView tvSetNum = new TextView(activity);
        tvSetNum.setTag("set_number_tv");
        tvSetNum.setText(String.valueOf(initialSetNumber));
        tvSetNum.setGravity(Gravity.CENTER);
        tvSetNum.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        tvSetNum.setTextSize(13f);
        tvSetNum.setTypeface(tvSetNum.getTypeface(), Typeface.BOLD);
        tvSetNum.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 0.65f));

        enableSetDrag(tvSetNum, row, setsContainer);

        final TextView tvPrev = new TextView(activity);
        tvPrev.setGravity(Gravity.CENTER);
        tvPrev.setTextSize(10.5f);
        if (prevSet != null) {
            double prevW = UnitConverter.fromStorageKg(prevSet.weightKg, host.getCurrentUnit());
            tvPrev.setText(String.format(Locale.US, "%.1f×%d", prevW, prevSet.reps));
            tvPrev.setTextColor(ContextCompat.getColor(activity, R.color.pastel_gray));
        } else {
            tvPrev.setText("-");
            tvPrev.setTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        }
        tvPrev.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final EditText etWeight = createDarkInput(
                prevSet != null
                        ? String.format(Locale.US, "%.1f", UnitConverter.fromStorageKg(prevSet.weightKg, host.getCurrentUnit()))
                        : "0",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                1.05f
        );
        etWeight.setContentDescription(activity.getString(R.string.cd_weight_plate_hint));
        etWeight.setOnLongClickListener(v -> {
            double targetWeight = 0.0;
            try {
                targetWeight = Double.parseDouble(etWeight.getText().toString().trim());
            } catch (NumberFormatException ignored) {
            }
            WorkoutDialogsHelper.showPlateCalculatorDialog(activity, host.getCurrentUnit(), targetWeight);
            return true;
        });

        unitRefreshListeners.add((oldUnit, newUnit) -> {
            if (prevSet != null) {
                double prevW = UnitConverter.fromStorageKg(prevSet.weightKg, newUnit);
                tvPrev.setText(String.format(Locale.US, "%.1f×%d", prevW, prevSet.reps));
            }
            String typed = etWeight.getText().toString().trim();
            if (!typed.isEmpty()) {
                try {
                    double val = Double.parseDouble(typed);
                    double kg = UnitConverter.toStorageKg(val, oldUnit);
                    double converted = UnitConverter.fromStorageKg(kg, newUnit);
                    etWeight.setText(String.format(Locale.US, "%.1f", converted));
                } catch (NumberFormatException ignored) {
                }
            }
        });

        final EditText etReps = createDarkInput(
                prevSet != null ? String.valueOf(prevSet.reps) : "0",
                InputType.TYPE_CLASS_NUMBER,
                0.9f
        );

        final FrameLayout checkTapContainer = new FrameLayout(activity);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(0, dp(36), 0.7f);
        checkParams.setMargins(dp(3), 0, 0, 0);
        checkTapContainer.setLayoutParams(checkParams);
        checkTapContainer.setClickable(true);
        checkTapContainer.setFocusable(true);
        checkTapContainer.setContentDescription(activity.getString(R.string.cd_complete_set));

        final View checkBoxView = new View(activity);
        checkBoxView.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_checkbox_selector));
        FrameLayout.LayoutParams checkIconParams = new FrameLayout.LayoutParams(dp(26), dp(26));
        checkIconParams.gravity = Gravity.CENTER;
        checkBoxView.setLayoutParams(checkIconParams);
        checkTapContainer.addView(checkBoxView);

        final boolean[] isCompleted = {false};
        final SetType[] selectedSetType = {restoredSet != null
                ? SetType.fromValue(restoredSet.setType) : SetType.NORMAL};
        final String[] setNotes = {restoredSet != null && restoredSet.notes != null
                ? restoredSet.notes : ""};
        final PrCalculator.PersonalRecords[] rowPersonalRecords = {
                PrCalculator.PersonalRecords.NONE
        };

        LinearLayout statusRow = new LinearLayout(activity);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(4), dp(2), dp(4), 0);

        TextView tvSetType = new TextView(activity);
        tvSetType.setText(selectedSetType[0].getLabelRes());
        tvSetType.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        tvSetType.setTextSize(12f);
        tvSetType.setGravity(Gravity.CENTER_VERTICAL);
        tvSetType.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ));

        TextView tvPrBadge = new TextView(activity);
        tvPrBadge.setText(R.string.pr_badge);
        tvPrBadge.setTextColor(ContextCompat.getColor(activity, R.color.accent_pro));
        tvPrBadge.setTextSize(12f);
        tvPrBadge.setTypeface(tvPrBadge.getTypeface(), Typeface.BOLD);
        tvPrBadge.setVisibility(View.GONE);

        tvSetType.setOnClickListener(v -> {
            UiHelper.vibrateClick(activity);
            WorkoutDialogsHelper.showSetTypePickerDialog(activity, selectedSetType[0], pickedType -> {
                selectedSetType[0] = pickedType;
                tvSetType.setText(selectedSetType[0].getLabelRes());
                tvPrBadge.setVisibility(rowPersonalRecords[0].hasAny()
                        && selectedSetType[0] != SetType.WARMUP ? View.VISIBLE : View.GONE);
                Object tag = row.getTag();
                if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                    viewModel.updateSetType((Long) tag, selectedSetType[0].name());
                }
            });
        });

        // Si venimos de una restauración de Room, precarga la serie completada exactamente igual
        if (restoredSet != null && restoredSet.isCompleted) {
            isCompleted[0] = true;
            etWeight.setText(String.format(Locale.US, "%.1f",
                    UnitConverter.fromStorageKg(restoredSet.weightKg, host.getCurrentUnit())));
            etReps.setText(String.valueOf(restoredSet.reps));
            etWeight.setEnabled(false);
            etReps.setEnabled(false);
            applyCompletedRowStyle(row);
            checkBoxView.setSelected(true);
        }

        checkTapContainer.setOnClickListener(v -> {
            if (!isCompleted[0]) {
                String wStr = etWeight.getText().toString().trim();
                String rStr = etReps.getText().toString().trim();
                if (wStr.isEmpty() || rStr.isEmpty()) {
                    UiHelper.vibrateClick(activity);
                    UiHelper.showToast(activity, activity.getString(R.string.toast_enter_weight_reps));
                    return;
                }
                double inputWeight;
                int reps;
                try {
                    inputWeight = Double.parseDouble(wStr);
                    reps = Integer.parseInt(rStr);
                } catch (NumberFormatException e) {
                    UiHelper.vibrateClick(activity);
                    UiHelper.showToast(activity, activity.getString(R.string.toast_invalid_number));
                    return;
                }
                if (inputWeight <= 0 || reps <= 0) {
                    UiHelper.vibrateClick(activity);
                    UiHelper.showToast(activity, activity.getString(R.string.toast_must_be_positive));
                    return;
                }

                HapticFeedbackHelper.setCompleted(activity);
                int currentSetNum = Integer.parseInt(tvSetNum.getText().toString());
                double weightKg = UnitConverter.toStorageKg(inputWeight, host.getCurrentUnit());
                viewModel.logSet(host.getSessionId(), exerciseName[0], currentSetNum, weightKg, reps,
                        selectedSetType[0].name(), result -> {
                            if (isCompleted[0]) {
                                row.setTag(result.id);
                                rowPersonalRecords[0] = result.personalRecords;
                                if (result.id > 0 && result.personalRecords.hasAny()
                                        && selectedSetType[0] != SetType.WARMUP) {
                                    tvPrBadge.setVisibility(View.VISIBLE);
                                    host.onPersonalRecord(result.personalRecords);
                                }
                            } else if (result.id > 0) {
                                viewModel.deleteSet(result.id);
                            }
                        });

                isCompleted[0] = true;
                etWeight.setEnabled(false);
                etReps.setEnabled(false);
                applyCompletedRowStyle(row);
                checkBoxView.setSelected(true);
                checkBoxView.animate()
                        .scaleX(1.18f)
                        .scaleY(1.18f)
                        .setDuration(90L)
                        .withEndAction(() -> checkBoxView.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(140L)
                                .setInterpolator(new OvershootInterpolator(1.4f))
                                .start())
                        .start();

                host.startRestForExercise(etExerciseRest.getText().toString(), exerciseName[0]);
            } else {
                UiHelper.vibrateClick(activity);
                Object tag = row.getTag();
                if (tag instanceof Long && (Long) tag > 0) {
                    viewModel.deleteSet((Long) tag);
                }
                row.setTag(-1L);
                isCompleted[0] = false;
                etWeight.setEnabled(true);
                etReps.setEnabled(true);
                row.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_card_rounded));
                checkBoxView.setSelected(false);
                checkBoxView.animate()
                        .scaleX(0.9f)
                        .scaleY(0.9f)
                        .setDuration(80L)
                        .withEndAction(() -> checkBoxView.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(120L)
                                .start())
                        .start();
            }
        });

        row.setOnClickListener(v -> {
            Object tag = row.getTag();
            if (isCompleted[0] && tag instanceof Long && (Long) tag > 0) {
                long setId = (Long) tag;
                int setNum = Integer.parseInt(tvSetNum.getText().toString());
                UiHelper.vibrateClick(activity);
                WorkoutDialogsHelper.showEditOrDeleteCompletedSetDialog(
                        activity, host.getCurrentUnit(), exerciseName[0], setNum,
                        etWeight.getText().toString(), etReps.getText().toString(), setNotes[0],
                        new WorkoutDialogsHelper.CompletedSetEditCallback() {
                            @Override
                            public void onSave(double newWeightDisplay, int newReps, String newNotes) {
                                double kg = UnitConverter.toStorageKg(newWeightDisplay, host.getCurrentUnit());
                                setNotes[0] = newNotes;
                                viewModel.updateSetWithNotes(setId, kg, newReps, setNum, newNotes);
                                etWeight.setText(String.format(Locale.US, "%.1f", newWeightDisplay));
                                etReps.setText(String.valueOf(newReps));
                                Toast.makeText(activity,
                                        activity.getString(R.string.toast_set_updated), Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onDelete() {
                                viewModel.deleteSet(setId);
                                etWeight.setText("0");
                                etReps.setText("0");
                                Toast.makeText(activity,
                                        activity.getString(R.string.toast_set_deleted), Toast.LENGTH_SHORT).show();
                            }
                        }
                );
            }
        });

        LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(tvSetNum);
        inputRow.addView(tvPrev);
        inputRow.addView(etWeight);
        inputRow.addView(etReps);
        inputRow.addView(checkTapContainer);
        statusRow.addView(tvSetType);
        statusRow.addView(tvPrBadge);
        row.addView(inputRow);
        row.addView(statusRow);
        setsContainer.addView(row);
    }

    private void applyCompletedRowStyle(LinearLayout row) {
        GradientDrawable completedBackground = new GradientDrawable();
        completedBackground.setColor(ContextCompat.getColor(activity, R.color.completed_set_bg));
        completedBackground.setCornerRadius(dp(12));
        completedBackground.setStroke(dp(1), ContextCompat.getColor(activity, R.color.completed_set_border));
        row.setBackground(completedBackground);
    }

    private EditText createDarkInput(String hint, int inputType, float weight) {
        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setGravity(Gravity.CENTER);
        et.setTextColor(ContextCompat.getColor(activity, R.color.text_white));
        et.setHintTextColor(ContextCompat.getColor(activity, R.color.text_muted));
        et.setTextSize(12.5f);
        et.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        et.setPadding(dp(2), dp(4), dp(2), dp(4));

        et.setOnClickListener(v -> UiHelper.vibrateClick(activity));
        et.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) UiHelper.vibrateClick(activity);
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), weight);
        params.setMargins(dp(2), 0, dp(2), 0);
        et.setLayoutParams(params);
        return et;
    }

    public List<String> getCurrentExerciseNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof String[]) {
                String name = ((String[]) tag)[0];
                if (name != null && !name.trim().isEmpty()) {
                    names.add(name.trim());
                }
            }
        }
        return names;
    }

    public List<String> getCurrentExerciseRests() {
        List<String> rests = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            EditText etRest = child.findViewWithTag("exercise_rest_et");
            rests.add(etRest != null ? etRest.getText().toString().trim() : "90");
        }
        return rests;
    }
}
