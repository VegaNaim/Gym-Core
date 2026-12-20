package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.ExploreRoutinesActivity;
import com.gymcore.app.MainActivity;
import com.gymcore.app.MainViewModel;
import com.gymcore.app.R;
import com.gymcore.app.WorkoutActivity;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.models.Routine;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.service.RestTimerService;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.LottieThemeHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public class WorkoutFragment extends Fragment {

    private MainViewModel viewModel;
    private LinearLayout layoutCategoryFilters;
    private LinearLayout layoutRoutinesContainer;
    private TextView tvSessionHistoryHeader;
    private LinearLayout layoutSessionHistoryContainer;

    private List<RoutineEntity> allRoutines = new ArrayList<>();
    private List<WorkoutSessionEntity> allFinishedSessions = new ArrayList<>();
    private RoutineCategory activeCategoryFilter = RoutineCategory.NONE;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_workout, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        layoutCategoryFilters = view.findViewById(R.id.layoutWorkoutCategoryFilters);
        layoutRoutinesContainer = view.findViewById(R.id.layoutRoutinesContainer);
        tvSessionHistoryHeader = view.findViewById(R.id.tvSessionHistoryHeader);
        layoutSessionHistoryContainer = view.findViewById(R.id.layoutSessionHistoryContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutRoutinesContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutSessionHistoryContainer);

        ImageView ivMainLogo = view.findViewById(R.id.ivMainLogo);
        Button btnLanguage = view.findViewById(R.id.btnLanguage);
        Button btnNewRoutine = view.findViewById(R.id.btnNewRoutine);
        Button btnFreeSession = view.findViewById(R.id.btnFreeSession);
        Button btnExploreRoutines = view.findViewById(R.id.btnExploreRoutines);
        Button btnImportRoutineLink = view.findViewById(R.id.btnImportRoutineLink);
        Button btnSignOut = view.findViewById(R.id.btnSignOut);

        UiHelper.attachPressAnimation(btnLanguage, btnNewRoutine,
                btnFreeSession, btnExploreRoutines, btnImportRoutineLink, btnSignOut);

        if (btnLanguage != null) {
            btnLanguage.setText(LocaleHelper.getShortLabel(requireContext()));
            btnLanguage.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                LocaleHelper.showLanguageSelectorDialog(requireContext());
            });
        }

        renderCategoryFilterChips();

        viewModel.getRoutines().observe(getViewLifecycleOwner(), entities -> {
            allRoutines = entities == null ? new ArrayList<>() : entities;
            renderRoutines();
        });
        viewModel.getFinishedSessions().observe(getViewLifecycleOwner(), sessions -> {
            allFinishedSessions = sessions == null ? new ArrayList<>() : sessions;
            renderSessionHistory();
        });

        ivMainLogo.setOnClickListener(v -> UiHelper.vibrateClick(requireContext()));

        btnNewRoutine.setOnClickListener(v -> {
            UiHelper.vibrateClick(requireContext());
            showCreateRoutineDialog();
        });

        btnFreeSession.setOnClickListener(v -> {
            UiHelper.vibrateClick(requireContext());
            launchWorkout(null, getString(R.string.workout_free_session), "", new ArrayList<>());
        });

        if (btnExploreRoutines != null) {
            btnExploreRoutines.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                Intent intent = new Intent(requireContext(), ExploreRoutinesActivity.class);
                ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                        requireContext(), R.anim.slide_in_right, R.anim.slide_out_left);
                startActivity(intent, options.toBundle());
            });
        }

        if (btnImportRoutineLink != null) {
            btnImportRoutineLink.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).showImportLinkDialog();
                }
            });
        }

        btnSignOut.setOnClickListener(v -> {
            UiHelper.vibrateClick(requireContext());
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).signOut();
            }
        });
    }

    private void renderCategoryFilterChips() {
        if (!isAdded() || layoutCategoryFilters == null) return;
        layoutCategoryFilters.removeAllViews();

        addCategoryFilterChip(RoutineCategory.NONE, getString(R.string.explore_category_all));
        for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
            addCategoryFilterChip(cat, getString(cat.getLabelRes()));
        }
    }

    private void addCategoryFilterChip(RoutineCategory category, String label) {
        Context context = requireContext();
        boolean active = activeCategoryFilter == category;
        MaterialButton chip = new MaterialButton(context);
        chip.setAllCaps(false);
        chip.setText(label);
        chip.setTextSize(12f);
        chip.setSingleLine(true);
        chip.setMaxLines(1);
        chip.setInsetTop(0);
        chip.setInsetBottom(0);
        chip.setMinWidth(0);
        chip.setMinHeight(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setCornerRadius(dp(10));
        styleCategoryPill(chip, active);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        params.setMargins(0, 0, dp(6), 0);
        chip.setLayoutParams(params);
        UiHelper.attachPressAnimation(chip);
        chip.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            activeCategoryFilter = category;
            renderCategoryFilterChips();
            renderRoutines();
            renderSessionHistory();
        });
        layoutCategoryFilters.addView(chip);
    }

    private void styleCategoryPill(MaterialButton chip, boolean active) {
        Context context = requireContext();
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
    }

    private static final class RoutineExerciseRowHolder {
        final LinearLayout card;
        final EditText etName;
        @Nullable
        final EditText etWeight;
        @Nullable
        final TextView lblWeight;
        @Nullable
        final EditText etSets;
        @Nullable
        final EditText etReps;
        @Nullable
        final EditText etRest;
        double exactWeightKg;
        boolean weightEdited;

        RoutineExerciseRowHolder(LinearLayout card, EditText etName,
                                 @Nullable EditText etWeight, @Nullable TextView lblWeight,
                                 @Nullable EditText etSets, @Nullable EditText etReps,
                                 @Nullable EditText etRest, double exactWeightKg) {
            this.card = card;
            this.etName = etName;
            this.etWeight = etWeight;
            this.lblWeight = lblWeight;
            this.etSets = etSets;
            this.etReps = etReps;
            this.etRest = etRest;
            this.exactWeightKg = exactWeightKg;
            this.weightEdited = false;
        }
    }

    private void showCreateRoutineDialog() {
        showRoutineEditorDialog(null);
    }

    private void showEditRoutineDialog(Routine routine) {
        showRoutineEditorDialog(routine);
    }

    private void showRoutineEditorDialog(@Nullable Routine existingRoutine) {
        Context context = requireContext();
        ScrollView scrollView = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(8));
        scrollView.addView(root);

        final boolean isEdit = existingRoutine != null;
        final RoutineCategory[] selectedCat = {
                isEdit ? RoutineCategory.fromRaw(existingRoutine.category) : RoutineCategory.NONE
        };
        final long[] scheduledAt = {
                isEdit && existingRoutine.scheduledOrCreatedAt > 0
                        ? existingRoutine.scheduledOrCreatedAt : System.currentTimeMillis()
        };

        TextView lblName = new TextView(context);
        lblName.setText(R.string.label_routine_name);
        lblName.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblName.setTextSize(12f);
        lblName.setPadding(0, 0, 0, dp(4));
        root.addView(lblName);

        EditText etRoutineName = new EditText(context);
        etRoutineName.setSingleLine(true);
        if (isEdit) {
            etRoutineName.setText(existingRoutine.name);
            etRoutineName.setSelection(etRoutineName.length());
        }
        etRoutineName.setHint(R.string.dialog_routine_name_hint);
        etRoutineName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etRoutineName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etRoutineName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etRoutineName.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(etRoutineName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addCategorySelectorToDialog(root, selectedCat);
        if (isEdit) {
            addDateTimeSelectorToDialog(root, scheduledAt);
        }

        final String[] dialogUnit = { UnitConverter.getPreferredUnit(context) };
        final List<RoutineExerciseRowHolder> rowHolders = new ArrayList<>();

        LinearLayout exercisesHeaderRow = new LinearLayout(context);
        exercisesHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        exercisesHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        exercisesHeaderRow.setPadding(0, dp(10), 0, dp(6));

        TextView lblExercises = new TextView(context);
        lblExercises.setText(R.string.label_routine_exercises_reorder);
        lblExercises.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblExercises.setTextSize(12f);
        lblExercises.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        exercisesHeaderRow.addView(lblExercises);

        if (isEdit) {
            MaterialButton btnDialogUnit = new MaterialButton(context);
            btnDialogUnit.setAllCaps(false);
            btnDialogUnit.setText(dialogUnit[0].toLowerCase(java.util.Locale.US));
            btnDialogUnit.setTextSize(12f);
            btnDialogUnit.setTypeface(Typeface.DEFAULT_BOLD);
            btnDialogUnit.setInsetTop(0);
            btnDialogUnit.setInsetBottom(0);
            btnDialogUnit.setMinWidth(dp(42));
            btnDialogUnit.setMinHeight(0);
            btnDialogUnit.setPadding(dp(10), 0, dp(10), 0);
            btnDialogUnit.setCornerRadius(dp(10));
            btnDialogUnit.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnDialogUnit.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            btnDialogUnit.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnDialogUnit.setStrokeWidth(dp(1));
            btnDialogUnit.setContentDescription(getString(R.string.cd_toggle_weight_unit));
            btnDialogUnit.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
            btnDialogUnit.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                dialogUnit[0] = UnitConverter.UNIT_KG.equals(dialogUnit[0])
                        ? UnitConverter.UNIT_LB : UnitConverter.UNIT_KG;
                UnitConverter.setPreferredUnit(context, dialogUnit[0]);
                String unitLower = dialogUnit[0].toLowerCase(java.util.Locale.US);
                btnDialogUnit.setText(unitLower);
                for (RoutineExerciseRowHolder holder : rowHolders) {
                    if (holder.lblWeight != null) {
                        holder.lblWeight.setText(getString(R.string.routine_field_weight, unitLower));
                    }
                    if (holder.etWeight != null) {
                        String converted = formatRoutineWeightDisplay(
                                UnitConverter.fromStorageKg(holder.exactWeightKg, dialogUnit[0]));
                        holder.etWeight.setText(converted);
                        holder.weightEdited = false;
                    }
                }
            });
            exercisesHeaderRow.addView(btnDialogUnit);
        }
        root.addView(exercisesHeaderRow);

        LinearLayout exercisesListContainer = new LinearLayout(context);
        exercisesListContainer.setOrientation(LinearLayout.VERTICAL);
        UiHelper.enableSmoothLayoutTransitions(exercisesListContainer);
        root.addView(exercisesListContainer);
        Runnable refreshOrderControls = () -> {
            int count = exercisesListContainer.getChildCount();
            for (int i = 0; i < count; i++) {
                View child = exercisesListContainer.getChildAt(i);
                Button btnUp = child.findViewWithTag("btn_up");
                Button btnDown = child.findViewWithTag("btn_down");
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

        Consumer<RoutineExerciseConfig> addExerciseCard = config -> {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardParams.setMargins(0, 0, 0, dp(10));
            card.setLayoutParams(cardParams);

            // Renglón 1: Nombre completo del ejercicio + botones uniformes
            LinearLayout topRow = new LinearLayout(context);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            EditText etExercise = new EditText(context);
            etExercise.setSingleLine(false);
            etExercise.setHorizontallyScrolling(false);
            etExercise.setMaxLines(2);
            etExercise.setText(config.name);
            etExercise.setHint(R.string.hint_exercise_name);
            etExercise.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            etExercise.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
            etExercise.setTextSize(13.5f);
            etExercise.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            etExercise.setPadding(dp(12), dp(8), dp(12), dp(8));
            etExercise.setMinHeight(dp(42));
            LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            inputParams.setMargins(0, 0, dp(4), 0);
            etExercise.setLayoutParams(inputParams);

            MaterialButton btnMuscle = createSmallIconButton("💪", R.color.btn_secondary_bg, R.color.accent_analytics);
            btnMuscle.setContentDescription(getString(R.string.custom_muscle_picker_button));
            btnMuscle.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                String name = etExercise.getText().toString().trim();
                if (name.isEmpty()) {
                    etExercise.setError(getString(R.string.error_enter_exercise));
                    return;
                }
                com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog.show(
                        context, name, (primary, sec) -> UiHelper.showToast(context, getString(
                                R.string.custom_muscle_picker_saved_toast,
                                name, getString(primary.labelRes))));
            });

            MaterialButton btnUp = createSmallIconButton("↑", R.color.btn_secondary_bg, R.color.btn_secondary_text);
            btnUp.setTag("btn_up");
            btnUp.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                int idx = exercisesListContainer.indexOfChild(card);
                if (idx > 0) {
                    exercisesListContainer.removeViewAt(idx);
                    exercisesListContainer.addView(card, idx - 1);
                    RoutineExerciseRowHolder moved = rowHolders.remove(idx);
                    rowHolders.add(idx - 1, moved);
                    refreshOrderControls.run();
                }
            });

            MaterialButton btnDown = createSmallIconButton("↓", R.color.btn_secondary_bg, R.color.btn_secondary_text);
            btnDown.setTag("btn_down");
            btnDown.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                int idx = exercisesListContainer.indexOfChild(card);
                if (idx >= 0 && idx < exercisesListContainer.getChildCount() - 1) {
                    exercisesListContainer.removeViewAt(idx);
                    exercisesListContainer.addView(card, idx + 1);
                    RoutineExerciseRowHolder moved = rowHolders.remove(idx);
                    rowHolders.add(idx + 1, moved);
                    refreshOrderControls.run();
                }
            });

            MaterialButton btnRemove = createSmallIconButton("✕", R.color.surface_elevated, R.color.negative_drop);
            btnRemove.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                int idx = exercisesListContainer.indexOfChild(card);
                if (idx >= 0) {
                    exercisesListContainer.removeViewAt(idx);
                    rowHolders.remove(idx);
                    refreshOrderControls.run();
                }
            });

            topRow.addView(etExercise);
            topRow.addView(btnMuscle);
            topRow.addView(btnUp);
            topRow.addView(btnDown);
            topRow.addView(btnRemove);
            card.addView(topRow);

            EditText etWeight = null;
            TextView lblWeight = null;
            EditText etSets = null;
            EditText etReps = null;
            EditText etRest = null;
            final double initialWeightKg = config.targetWeightKg;
            if (isEdit) {
                // Renglón 2: Cuadrícula uniforme (Peso, Series, Reps, Descanso mm:ss)
                LinearLayout configRow = new LinearLayout(context);
                configRow.setOrientation(LinearLayout.HORIZONTAL);
                configRow.setGravity(Gravity.BOTTOM);
                LinearLayout.LayoutParams cfgParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cfgParams.setMargins(0, dp(8), 0, 0);
                configRow.setLayoutParams(cfgParams);

                String weightStr = formatRoutineWeightDisplay(
                        UnitConverter.fromStorageKg(initialWeightKg, dialogUnit[0]));
                etWeight = createRoutineConfigInput(
                        context,
                        weightStr,
                        "0",
                        InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                        7);
                etSets = createRoutineConfigInput(
                        context,
                        String.valueOf(config.targetSets),
                        "3",
                        InputType.TYPE_CLASS_NUMBER,
                        2);
                etReps = createRoutineConfigInput(
                        context,
                        config.targetReps,
                        RoutineExerciseConfig.DEFAULT_TARGET_REPS,
                        InputType.TYPE_CLASS_TEXT,
                        12);
                etRest = createRoutineConfigInput(
                        context,
                        config.getFormattedRestMmSs(),
                        "1:30",
                        InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME,
                        5);
                etRest.setKeyListener(DigitsKeyListener.getInstance("0123456789:"));
                final EditText restInputRef = etRest;
                etRest.setOnFocusChangeListener((v, hasFocus) -> {
                    if (!hasFocus) {
                        int sec = WorkoutTimerController.parseRestToSeconds(
                                restInputRef.getText().toString(), RoutineExerciseConfig.DEFAULT_REST_SECONDS);
                        String normalized = WorkoutTimerController.formatRestSecondsMmSs(sec);
                        if (!normalized.equals(restInputRef.getText().toString())) {
                            restInputRef.setText(normalized);
                        }
                    }
                });

                LinearLayout weightBox = wrapLabeledCompactField(
                        context,
                        getString(R.string.routine_field_weight, dialogUnit[0].toLowerCase(java.util.Locale.US)),
                        etWeight, 0.95f, dp(5));
                lblWeight = (TextView) weightBox.getChildAt(0);
                configRow.addView(weightBox);
                configRow.addView(wrapLabeledCompactField(
                        context, getString(R.string.routine_field_sets), etSets, 0.68f, dp(5)));
                configRow.addView(wrapLabeledCompactField(
                        context, getString(R.string.routine_field_reps), etReps, 0.92f, dp(5)));

                LinearLayout restBox = new LinearLayout(context);
                restBox.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams restBoxParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.30f);
                restBox.setLayoutParams(restBoxParams);

                TextView lblRest = new TextView(context);
                lblRest.setText(R.string.routine_field_rest);
                lblRest.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
                lblRest.setTextSize(10.5f);
                lblRest.setMaxLines(1);
                lblRest.setPadding(dp(2), 0, 0, dp(3));
                restBox.addView(lblRest);

                LinearLayout restInputRow = new LinearLayout(context);
                restInputRow.setOrientation(LinearLayout.HORIZONTAL);
                restInputRow.setGravity(Gravity.CENTER_VERTICAL);
                etRest.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 1f));

                MaterialButton btnPickRest = createSmallIconButton("⏱", R.color.btn_secondary_bg, R.color.text_primary);
                LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(dp(32), dp(36));
                pickLp.setMargins(dp(4), 0, 0, 0);
                btnPickRest.setLayoutParams(pickLp);
                btnPickRest.setOnClickListener(v -> {
                    UiHelper.vibrateClick(context);
                    int currentSec = WorkoutTimerController.parseRestToSeconds(
                            restInputRef.getText().toString(), RoutineExerciseConfig.DEFAULT_REST_SECONDS);
                    WorkoutDialogsHelper.showRestDurationPickerDialog(requireActivity(), currentSec, pickedSec ->
                            restInputRef.setText(WorkoutTimerController.formatRestSecondsMmSs(pickedSec)));
                });
                restInputRow.addView(etRest);
                restInputRow.addView(btnPickRest);
                restBox.addView(restInputRow);
                configRow.addView(restBox);

                card.addView(configRow);
            }
            RoutineExerciseRowHolder holderRef = new RoutineExerciseRowHolder(
                    card, etExercise, etWeight, lblWeight, etSets, etReps, etRest, initialWeightKg);
            if (etWeight != null) {
                etWeight.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable s) {
                        if (holderRef.etWeight != null && holderRef.etWeight.hasFocus()) {
                            holderRef.weightEdited = true;
                            double disp = parseNonNegativeRoutineWeight(s == null ? "" : s.toString());
                            holderRef.exactWeightKg = UnitConverter.toStorageKg(disp, dialogUnit[0]);
                        }
                    }
                });
            }
            rowHolders.add(holderRef);
            exercisesListContainer.addView(card);
            refreshOrderControls.run();
        };

        if (isEdit) {
            List<RoutineExerciseConfig> existingConfigs = existingRoutine.exerciseConfigs.isEmpty()
                    ? RoutineExerciseConfig.fromNames(existingRoutine.exerciseNames)
                    : existingRoutine.exerciseConfigs;
            for (RoutineExerciseConfig cfg : existingConfigs) {
                addExerciseCard.accept(cfg);
            }
        }

        LinearLayout addRow = new LinearLayout(context);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams addRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addRowParams.setMargins(0, dp(4), 0, 0);
        addRow.setLayoutParams(addRowParams);

        EditText etNewExercise = new EditText(context);
        etNewExercise.setSingleLine(true);
        etNewExercise.setHint(R.string.hint_new_exercise);
        etNewExercise.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etNewExercise.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etNewExercise.setTextSize(13.5f);
        etNewExercise.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etNewExercise.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams newExParams = new LinearLayout.LayoutParams(0, dp(40), 1f);
        newExParams.setMargins(0, 0, dp(6), 0);
        etNewExercise.setLayoutParams(newExParams);

        MaterialButton btnAddEx = new MaterialButton(context);
        btnAddEx.setAllCaps(false);
        btnAddEx.setText(R.string.btn_add_exercise_short);
        btnAddEx.setTextSize(12f);
        btnAddEx.setInsetTop(0);
        btnAddEx.setInsetBottom(0);
        btnAddEx.setMinWidth(0);
        btnAddEx.setPadding(dp(12), 0, dp(12), 0);
        btnAddEx.setCornerRadius(dp(12));
        btnAddEx.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        btnAddEx.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        btnAddEx.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnAddEx.setStrokeWidth(dp(1));
        btnAddEx.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        btnAddEx.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            String candidate = etNewExercise.getText().toString().trim();
            if (candidate.isEmpty()) {
                etNewExercise.setError(getString(R.string.error_enter_exercise));
                return;
            }
            addExerciseCard.accept(new RoutineExerciseConfig(candidate));
            etNewExercise.setText("");
            etNewExercise.setError(null);
        });

        addRow.addView(etNewExercise);
        addRow.addView(btnAddEx);
        root.addView(addRow);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(isEdit ? R.string.dialog_edit_routine_title : R.string.dialog_new_routine_title)
                .setView(scrollView)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .setPositiveButton(R.string.common_save, null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String updatedName = etRoutineName.getText().toString().trim();
            if (updatedName.isEmpty()) {
                etRoutineName.setError(getString(R.string.error_routine_name_empty));
                return;
            }
            List<RoutineExerciseConfig> updatedConfigs = new ArrayList<>();
            for (RoutineExerciseRowHolder holder : rowHolders) {
                String cleanEx = holder.etName.getText().toString().trim();
                if (cleanEx.isEmpty()) {
                    continue;
                }
                if (holder.etSets != null && holder.etReps != null && holder.etRest != null) {
                    int sets = RoutineExerciseConfig.DEFAULT_TARGET_SETS;
                    try {
                        String rawSets = holder.etSets.getText().toString().trim();
                        if (!rawSets.isEmpty()) {
                            sets = Integer.parseInt(rawSets);
                        }
                    } catch (NumberFormatException ignoredEx) {
                    }
                    String reps = holder.etReps.getText().toString().trim();
                    int restSec = WorkoutTimerController.parseRestToSeconds(
                            holder.etRest.getText().toString(), RoutineExerciseConfig.DEFAULT_REST_SECONDS);
                    double weightKg = holder.weightEdited && holder.etWeight != null
                            ? UnitConverter.toStorageKg(
                                    parseNonNegativeRoutineWeight(holder.etWeight.getText().toString()),
                                    dialogUnit[0])
                            : holder.exactWeightKg;
                    updatedConfigs.add(new RoutineExerciseConfig(cleanEx, sets, reps, restSec, weightKg));
                } else {
                    updatedConfigs.add(new RoutineExerciseConfig(cleanEx));
                }
            }
            String pendingNew = etNewExercise.getText().toString().trim();
            if (!pendingNew.isEmpty()) {
                updatedConfigs.add(new RoutineExerciseConfig(pendingNew));
            }
            UiHelper.vibrateSuccess(context);
            if (isEdit) {
                viewModel.updateRoutineWithConfigs(existingRoutine.id, updatedName, updatedConfigs,
                        selectedCat[0].getStorageValue(), scheduledAt[0]);
                UiHelper.showToast(context, getString(R.string.toast_routine_updated));
            } else {
                viewModel.createRoutineWithConfigs(updatedName, "", updatedConfigs,
                        selectedCat[0].getStorageValue(), scheduledAt[0], id -> {
                            if (id != null && id != -1L && isAdded()) {
                                UiHelper.showToast(requireContext(),
                                        getString(R.string.toast_routine_saved));
                            }
                        });
            }
            dialog.dismiss();
        }));
        dialog.show();
        DialogInsetsHelper.configureCenteredAlertDialog(dialog);
    }

    private EditText createRoutineConfigInput(Context context, String value, String hint,
                                            int inputType, int maxLength) {
        EditText et = new EditText(context);
        et.setSingleLine(true);
        et.setText(value);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        et.setGravity(Gravity.CENTER);
        et.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        et.setTextSize(12.5f);
        et.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
        et.setPadding(dp(6), dp(4), dp(6), dp(4));
        et.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        return et;
    }

    private LinearLayout wrapLabeledCompactField(Context context, String label,
                                                 EditText input, float weight, int marginEndPx) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(0, 0, marginEndPx, 0);
        box.setLayoutParams(lp);

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
        tv.setTextSize(10.5f);
        tv.setMaxLines(1);
        tv.setPadding(dp(2), 0, 0, dp(3));

        box.addView(tv);
        box.addView(input);
        return box;
    }

    private void addCategorySelectorToDialog(LinearLayout container, RoutineCategory[] selectedHolder) {
        Context context = requireContext();
        TextView lblCat = new TextView(context);
        lblCat.setText(R.string.routine_category_label);
        lblCat.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblCat.setTextSize(12f);
        lblCat.setPadding(0, dp(12), 0, dp(6));
        container.addView(lblCat);

        HorizontalScrollView catScroll = new HorizontalScrollView(context);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catPills = new LinearLayout(context);
        catPills.setOrientation(LinearLayout.HORIZONTAL);
        catScroll.addView(catPills);
        container.addView(catScroll);

        Runnable render = new Runnable() {
            @Override
            public void run() {
                catPills.removeAllViews();
                for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
                    MaterialButton pill = new MaterialButton(context);
                    pill.setAllCaps(false);
                    pill.setText(cat.getLabelRes());
                    pill.setTextSize(12f);
                    pill.setSingleLine(true);
                    pill.setInsetTop(0);
                    pill.setInsetBottom(0);
                    pill.setMinWidth(0);
                    pill.setPadding(dp(10), 0, dp(10), 0);
                    pill.setCornerRadius(dp(10));
                    styleCategoryPill(pill, selectedHolder[0] == cat);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
                    lp.setMargins(0, 0, dp(6), 0);
                    pill.setLayoutParams(lp);
                    pill.setOnClickListener(v -> {
                        selectedHolder[0] = (selectedHolder[0] == cat) ? RoutineCategory.NONE : cat;
                        this.run();
                    });
                    catPills.addView(pill);
                }
            }
        };
        render.run();
    }

    private void addDateTimeSelectorToDialog(LinearLayout container, long[] epochHolder) {
        Context context = requireContext();
        TextView lblDateTime = new TextView(context);
        lblDateTime.setText(R.string.datetime_label);
        lblDateTime.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblDateTime.setTextSize(12f);
        lblDateTime.setPadding(0, dp(12), 0, dp(6));
        container.addView(lblDateTime);

        LinearLayout dtRow = new LinearLayout(context);
        dtRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dtParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtParams.setMargins(0, 0, 0, dp(8));
        dtRow.setLayoutParams(dtParams);

        MaterialButton btnDate = new MaterialButton(context);
        btnDate.setAllCaps(false);
        btnDate.setText(DateTimeFormatHelper.formatDateOnly(epochHolder[0]));
        btnDate.setTextSize(12.5f);
        btnDate.setInsetTop(0);
        btnDate.setInsetBottom(0);
        btnDate.setCornerRadius(dp(10));
        styleCategoryPill(btnDate, false);
        LinearLayout.LayoutParams dParams = new LinearLayout.LayoutParams(0, dp(36), 1.3f);
        dParams.setMargins(0, 0, dp(6), 0);
        btnDate.setLayoutParams(dParams);

        MaterialButton btnTime = new MaterialButton(context);
        btnTime.setAllCaps(false);
        btnTime.setText(DateTimeFormatHelper.formatTimeOnly(epochHolder[0]));
        btnTime.setTextSize(12.5f);
        btnTime.setInsetTop(0);
        btnTime.setInsetBottom(0);
        btnTime.setCornerRadius(dp(10));
        styleCategoryPill(btnTime, false);
        btnTime.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 0.8f));

        btnDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                context, epochHolder[0], updated -> {
                    epochHolder[0] = updated;
                    btnDate.setText(DateTimeFormatHelper.formatDateOnly(updated));
                }));
        btnTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                context, epochHolder[0], updated -> {
                    epochHolder[0] = updated;
                    btnTime.setText(DateTimeFormatHelper.formatTimeOnly(updated));
                }));

        dtRow.addView(btnDate);
        dtRow.addView(btnTime);
        container.addView(dtRow);
    }

    private void showEditRoutineNameDialog(long routineId, String currentName, TextView titleView) {
        showEditNameDialog(getString(R.string.dialog_edit_routine_title), currentName, updatedName -> {
            if (!updatedName.equals(currentName)) {
                viewModel.updateRoutineName(routineId, updatedName);
                titleView.setText(updatedName);
                titleView.setContentDescription(getString(R.string.cd_edit_routine_name, updatedName));
                UiHelper.showToast(requireContext(), getString(R.string.toast_routine_updated));
            }
        });
    }

    private void showEditSessionDialog(WorkoutSessionEntity session) {
        Context context = requireContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(8));
        scroll.addView(root);

        final RoutineCategory[] selectedCat = {RoutineCategory.fromRaw(session.category)};
        final long[] startTs = {
                session.startTimestamp != null && session.startTimestamp > 0
                        ? session.startTimestamp : session.updatedAt
        };

        TextView lblName = new TextView(context);
        lblName.setText(R.string.common_name);
        lblName.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblName.setTextSize(12f);
        lblName.setPadding(0, 0, 0, dp(4));
        root.addView(lblName);

        EditText etName = new EditText(context);
        etName.setSingleLine(true);
        etName.setText(session.sessionName != null ? session.sessionName : getString(R.string.workout_default_session));
        etName.setSelection(etName.length());
        etName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etName.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(etName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addCategorySelectorToDialog(root, selectedCat);
        addDateTimeSelectorToDialog(root, startTs);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.dialog_edit_session_title)
                .setView(scroll)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String updatedName = etName.getText().toString().trim();
                    if (updatedName.isEmpty()) {
                        etName.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    viewModel.updateWorkoutSessionMetadata(
                            session.id, updatedName, selectedCat[0].getStorageValue(), startTs[0]);
                    UiHelper.vibrateSuccess(context);
                    UiHelper.showToast(context, getString(R.string.toast_session_updated));
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private MaterialButton createSmallIconButton(String label, int bgColorRes, int textColorRes) {
        Context context = requireContext();
        MaterialButton button = new MaterialButton(context);
        button.setText(label);
        button.setTextSize(13f);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        button.setCornerRadius(dp(10));
        button.setBackgroundTintList(ContextCompat.getColorStateList(context, bgColorRes));
        button.setTextColor(ContextCompat.getColor(context, textColorRes));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(32), dp(32));
        params.setMargins(dp(4), 0, 0, 0);
        button.setLayoutParams(params);
        return button;
    }

    private static String formatRoutineWeightDisplay(double weight) {
        if (!Double.isFinite(weight) || weight <= 0.0) {
            return "";
        }
        double rounded = Math.round(weight * 10.0) / 10.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.05) {
            return String.valueOf((long) Math.rint(rounded));
        }
        return String.format(java.util.Locale.US, "%.1f", rounded);
    }

    private static double parseNonNegativeRoutineWeight(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return 0.0;
        }
        try {
            double val = Double.parseDouble(raw.trim().replace(',', '.'));
            return Double.isFinite(val) && val > 0.0 ? val : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private void showEditNameDialog(String title, String currentName, Consumer<String> onSave) {
        Context context = requireContext();
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setText(currentName);
        input.setSelection(input.length());
        input.setHint(R.string.common_name);
        input.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        input.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout container = new LinearLayout(context);
        container.setPadding(dp(24), dp(8), dp(24), dp(4));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            input.requestFocus();
            input.postDelayed(() -> {
                if (isAdded() && dialog.isShowing()) {
                    InputMethodManager imm = (InputMethodManager) context.getSystemService(
                            Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            }, 150);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String updatedName = input.getText().toString().trim();
                if (updatedName.isEmpty()) {
                    input.setError(getString(R.string.error_enter_name));
                    return;
                }
                onSave.accept(updatedName);
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    private void renderRoutines() {
        if (!isAdded() || layoutRoutinesContainer == null) {
            return;
        }
        Context context = requireContext();
        layoutRoutinesContainer.removeAllViews();

        List<Routine> routines = new ArrayList<>();
        for (RoutineEntity entity : allRoutines) {
            RoutineCategory cat = RoutineCategory.fromRaw(entity.category);
            if (activeCategoryFilter != RoutineCategory.NONE && cat != activeCategoryFilter) {
                continue;
            }
            long ts = entity.scheduledOrCreatedAt > 0 ? entity.scheduledOrCreatedAt : entity.updatedAt;
            Routine routine = new Routine(entity.id, entity.name,
                    entity.notes != null ? entity.notes : "",
                    entity.category != null ? entity.category : "", ts);
            routine.exerciseConfigs = RoutineExerciseConfig.fromEntity(
                    entity.exerciseNames, entity.exerciseConfigsJson);
            for (RoutineExerciseConfig cfg : routine.exerciseConfigs) {
                routine.exerciseNames.add(cfg.name);
            }
            routines.add(routine);
        }

        if (routines.isEmpty()) {
            LinearLayout emptyBox = new LinearLayout(context);
            emptyBox.setOrientation(LinearLayout.VERTICAL);
            emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
            emptyBox.setPadding(dp(16), dp(20), dp(16), dp(20));

            if (allRoutines.isEmpty()) {
                LottieAnimationView lottieEmpty = new LottieAnimationView(context);
                lottieEmpty.setLayoutParams(new LinearLayout.LayoutParams(dp(108), dp(108)));
                lottieEmpty.setAnimation("animations/anim_empty_routines.json");
                lottieEmpty.setRepeatCount(LottieDrawable.INFINITE);
                LottieThemeHelper.applyMonochromeAccentTint(context, lottieEmpty, R.color.accent_workout);
                lottieEmpty.playAnimation();
                emptyBox.addView(lottieEmpty);
            }

            TextView emptyView = new TextView(context);
            emptyView.setText(allRoutines.isEmpty()
                    ? R.string.workout_empty_routines
                    : R.string.workout_empty_category_filter);
            emptyView.setGravity(Gravity.CENTER);
            emptyView.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            emptyView.setTextSize(14f);
            emptyView.setPadding(dp(12), dp(8), dp(12), dp(8));

            emptyBox.addView(emptyView);
            layoutRoutinesContainer.addView(emptyBox);
            return;
        }

        for (Routine routine : routines) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            card.setElevation(dp(2));
            card.setPadding(dp(16), dp(16), dp(16), dp(16));

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            cardParams.setMargins(0, 0, 0, dp(12));
            card.setLayoutParams(cardParams);

            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            headerParams.setMargins(0, 0, 0, dp(6));
            headerRow.setLayoutParams(headerParams);

            TextView tvTitle = new TextView(context);
            tvTitle.setText(routine.name);
            tvTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvTitle.setTextSize(16f);
            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            titleParams.setMargins(0, 0, dp(8), 0);
            tvTitle.setLayoutParams(titleParams);
            tvTitle.setContentDescription(getString(R.string.cd_edit_routine_name, routine.name));
            tvTitle.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                showEditRoutineNameDialog(routine.id, routine.name, tvTitle);
            });

            MaterialButton btnShareRoutine = new MaterialButton(context);
            btnShareRoutine.setText("");
            btnShareRoutine.setContentDescription(getString(R.string.cd_share_routine, routine.name));
            btnShareRoutine.setIconResource(R.drawable.ic_share);
            btnShareRoutine.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
            btnShareRoutine.setIconPadding(0);
            btnShareRoutine.setIconSize(dp(18));
            btnShareRoutine.setIconTint(ContextCompat.getColorStateList(context, R.color.text_primary));
            btnShareRoutine.setInsetTop(0);
            btnShareRoutine.setInsetBottom(0);
            btnShareRoutine.setMinWidth(0);
            btnShareRoutine.setMinHeight(0);
            btnShareRoutine.setPadding(0, 0, 0, 0);
            btnShareRoutine.setCornerRadius(dp(10));
            btnShareRoutine.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnShareRoutine.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnShareRoutine.setStrokeWidth(dp(1));
            btnShareRoutine.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
            UiHelper.attachPressAnimation(btnShareRoutine);
            btnShareRoutine.setOnClickListener(v -> openShareRoutineSheet(routine));

            headerRow.addView(tvTitle);
            headerRow.addView(btnShareRoutine);
            card.addView(headerRow);

            // Meta: Categoría + Fecha y hora completa (dd MMM yyyy · HH:mm)
            LinearLayout metaRow = new LinearLayout(context);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            metaParams.setMargins(0, 0, 0, dp(10));
            metaRow.setLayoutParams(metaParams);

            RoutineCategory cat = RoutineCategory.fromRaw(routine.category);
            if (cat != RoutineCategory.NONE) {
                metaRow.addView(createCategoryBadge(getString(cat.getLabelRes())));
            }
            if (routine.scheduledOrCreatedAt > 0) {
                TextView tvDate = new TextView(context);
                tvDate.setText(DateTimeFormatHelper.formatDateTime(routine.scheduledOrCreatedAt));
                tvDate.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
                tvDate.setTextSize(11.5f);
                metaRow.addView(tvDate);
            }
            if (metaRow.getChildCount() > 0) {
                card.addView(metaRow);
            }

            TextView tvExerciseSummary = new TextView(context);
            int exerciseCount = routine.exerciseConfigs.size();
            if (exerciseCount == 0) {
                tvExerciseSummary.setText(R.string.workout_no_exercises_configured);
                tvExerciseSummary.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            } else if (exerciseCount == 1) {
                tvExerciseSummary.setText(R.string.routine_exercise_count_singular);
                tvExerciseSummary.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            } else {
                tvExerciseSummary.setText(getString(R.string.explore_exercises_count, exerciseCount));
                tvExerciseSummary.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            }
            tvExerciseSummary.setTextSize(13f);
            tvExerciseSummary.setMaxLines(1);
            tvExerciseSummary.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            summaryParams.setMargins(0, 0, 0, dp(12));
            tvExerciseSummary.setLayoutParams(summaryParams);
            card.addView(tvExerciseSummary);

            LinearLayout cardActions = new LinearLayout(context);
            cardActions.setOrientation(LinearLayout.HORIZONTAL);
            cardActions.setGravity(Gravity.CENTER_VERTICAL);

            MaterialButton btnStart = createRoutineCardButton(
                    getString(R.string.workout_start), R.color.pastel_blue, R.color.bg_dark, 0, true, 0, dp(6));
            btnStart.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                launchWorkout(
                        routine.id,
                        routine.name,
                        routine.category,
                        new ArrayList<>(routine.exerciseNames),
                        RoutineExerciseConfig.toJson(routine.exerciseConfigs)
                );
            });

            MaterialButton btnEdit = createRoutineCardButton(
                    getString(R.string.common_edit), R.color.btn_secondary_bg, R.color.btn_secondary_text,
                    R.color.btn_secondary_stroke, false, 0, dp(6));
            btnEdit.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                showEditRoutineDialog(routine);
            });

            MaterialButton btnDelete = createRoutineCardButton(
                    getString(R.string.common_delete), R.color.btn_secondary_bg, R.color.negative_drop,
                    R.color.btn_secondary_stroke, false, 0, 0);
            btnDelete.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                new AlertDialog.Builder(context)
                        .setTitle(R.string.dialog_delete_routine_title)
                        .setMessage(getString(R.string.dialog_delete_routine_message, routine.name))
                        .setPositiveButton(R.string.common_delete, (dialog, which) -> {
                            UiHelper.vibrateSuccess(context);
                            viewModel.deleteRoutine(routine.id);
                            UiHelper.showToast(context, getString(R.string.toast_routine_deleted));
                        })
                        .setNegativeButton(R.string.common_cancel, (dialog, which) -> UiHelper.vibrateClick(context))
                        .show();
            });

            UiHelper.attachPressAnimation(btnStart, btnEdit, btnDelete);

            cardActions.addView(btnStart);
            cardActions.addView(btnEdit);
            cardActions.addView(btnDelete);

            card.addView(cardActions);
            layoutRoutinesContainer.addView(card);
        }
    }

    private void renderSessionHistory() {
        if (!isAdded() || layoutSessionHistoryContainer == null || tvSessionHistoryHeader == null) {
            return;
        }
        Context context = requireContext();
        layoutSessionHistoryContainer.removeAllViews();

        List<WorkoutSessionEntity> filtered = new ArrayList<>();
        for (WorkoutSessionEntity session : allFinishedSessions) {
            RoutineCategory cat = RoutineCategory.fromRaw(session.category);
            if (activeCategoryFilter != RoutineCategory.NONE && cat != activeCategoryFilter) {
                continue;
            }
            filtered.add(session);
        }

        if (allFinishedSessions.isEmpty()) {
            tvSessionHistoryHeader.setVisibility(View.GONE);
            return;
        }
        tvSessionHistoryHeader.setVisibility(View.VISIBLE);

        if (filtered.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(R.string.workout_session_history_empty_filter);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            empty.setTextSize(12.5f);
            empty.setPadding(dp(12), dp(8), dp(12), dp(12));
            layoutSessionHistoryContainer.addView(empty);
            return;
        }

        int limit = Math.min(12, filtered.size());
        for (int i = 0; i < limit; i++) {
            final WorkoutSessionEntity session = filtered.get(i);
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            card.setElevation(dp(1));
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.setMargins(0, 0, 0, dp(8));
            card.setLayoutParams(cp);

            LinearLayout infoCol = new LinearLayout(context);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            infoCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(context);
            tvName.setText(session.sessionName != null && !session.sessionName.trim().isEmpty()
                    ? session.sessionName : getString(R.string.workout_default_session));
            tvName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvName.setTextSize(14f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);

            LinearLayout metaRow = new LinearLayout(context);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            metaRow.setPadding(0, dp(4), 0, 0);

            RoutineCategory cat = RoutineCategory.fromRaw(session.category);
            if (cat != RoutineCategory.NONE) {
                metaRow.addView(createCategoryBadge(getString(cat.getLabelRes())));
            }

            long ts = session.startTimestamp != null && session.startTimestamp > 0
                    ? session.startTimestamp : session.updatedAt;
            String durationStr = UnitConverter.formatDuration(Math.max(0L, session.durationSeconds));
            TextView tvDateDur = new TextView(context);
            tvDateDur.setText(DateTimeFormatHelper.formatDateTime(ts) + " · " + durationStr);
            tvDateDur.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvDateDur.setTextSize(11.5f);
            metaRow.addView(tvDateDur);

            infoCol.addView(tvName);
            infoCol.addView(metaRow);

            MaterialButton btnEditSession = new MaterialButton(context);
            btnEditSession.setAllCaps(false);
            btnEditSession.setText(R.string.common_edit);
            btnEditSession.setTextSize(11.5f);
            btnEditSession.setInsetTop(0);
            btnEditSession.setInsetBottom(0);
            btnEditSession.setMinWidth(0);
            btnEditSession.setPadding(dp(10), 0, dp(10), 0);
            btnEditSession.setCornerRadius(dp(10));
            btnEditSession.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnEditSession.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            btnEditSession.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnEditSession.setStrokeWidth(dp(1));
            LinearLayout.LayoutParams editP = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            editP.setMargins(dp(8), 0, 0, 0);
            btnEditSession.setLayoutParams(editP);
            UiHelper.attachPressAnimation(btnEditSession);
            View.OnClickListener openFullEditor = v -> {
                UiHelper.vibrateClick(context);
                com.gymcore.app.ui.workout.EditPastSessionBottomSheet.newInstance(session.id)
                        .show(getChildFragmentManager(), "edit_past_session");
            };
            card.setOnClickListener(openFullEditor);
            btnEditSession.setOnClickListener(openFullEditor);

            card.addView(infoCol);
            card.addView(btnEditSession);
            layoutSessionHistoryContainer.addView(card);
        }
    }

    private TextView createCategoryBadge(String label) {
        Context context = requireContext();
        TextView badge = new TextView(context);
        badge.setText(label);
        badge.setTextSize(10.5f);
        badge.setTypeface(badge.getTypeface(), Typeface.BOLD);
        int accent = ContextCompat.getColor(context, R.color.accent_workout);
        badge.setTextColor(accent);
        badge.setPadding(dp(7), dp(2), dp(7), dp(2));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        bg.setColor(ColorUtils.setAlphaComponent(accent, 24));
        badge.setBackground(bg);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, dp(8), 0);
        badge.setLayoutParams(params);
        return badge;
    }

    private MaterialButton createRoutineCardButton(String label, int bgColorRes, int textColorRes,
                                                   int strokeColorRes, boolean bold,
                                                   int marginStart, int marginEnd) {
        Context context = requireContext();
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(13f);
        if (bold) {
            button.setTypeface(button.getTypeface(), Typeface.BOLD);
        }
        button.setSingleLine(true);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setCornerRadius(dp(12));
        button.setBackgroundTintList(ContextCompat.getColorStateList(context, bgColorRes));
        button.setTextColor(ContextCompat.getColor(context, textColorRes));
        if (strokeColorRes != 0) {
            button.setStrokeColorResource(strokeColorRes);
            button.setStrokeWidth(dp(1));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(40), 1f);
        params.setMargins(marginStart, 0, marginEnd, 0);
        button.setLayoutParams(params);
        return button;
    }

    private void openShareRoutineSheet(Routine routine) {
        viewModel.loadFreshRoutineById(routine.id, freshEntity -> {
            if (!isAdded()) {
                return;
            }
            ShareLinkCodec.SharePayload payload;
            String freshName;
            int exCount;
            if (freshEntity != null && !freshEntity.isDeleted) {
                payload = ShareLinkCodec.SharePayload.fromRoutineEntity(freshEntity);
                freshName = freshEntity.name;
                exCount = payload.exercises.size();
            } else {
                List<ShareLinkCodec.SharedExercise> sharedExercises = new ArrayList<>();
                for (RoutineExerciseConfig cfg : routine.exerciseConfigs) {
                    sharedExercises.add(new ShareLinkCodec.SharedExercise(
                            cfg.name, cfg.targetSets, cfg.targetReps, cfg.restSeconds, cfg.targetWeightKg));
                }
                payload = ShareLinkCodec.SharePayload.forRoutine(
                        routine.name, routine.notes != null ? routine.notes : "", sharedExercises);
                freshName = routine.name;
                exCount = sharedExercises.size();
            }
            String subtitle = getString(R.string.share_subtitle_routine, freshName, exCount);
            ShareActionBottomSheet.newInstanceForRoutine(routine.id, payload, subtitle)
                    .show(getChildFragmentManager(), "share_routine_sheet");
        });
    }

    private void launchWorkout(Long routineId, String sessionName, String category,
                               ArrayList<String> exercises) {
        launchWorkout(routineId, sessionName, category, exercises, "");
    }

    private void launchWorkout(Long routineId, String sessionName, String category,
                               ArrayList<String> exercises, String exerciseConfigsJson) {
        Context context = requireContext();
        ActiveWorkoutDraftStore.ActiveWorkoutDraft activeDraft = ActiveWorkoutDraftStore.load(context);
        if (activeDraft != null) {
            long elapsedSec = ActiveWorkoutDraftStore.computeElapsedSeconds(
                    activeDraft, SystemClock.elapsedRealtime(), System.currentTimeMillis());
            String activeTitle = activeDraft.sessionName.isEmpty()
                    ? getString(R.string.workout_default_session) : activeDraft.sessionName;
            String elapsedStr = UnitConverter.formatDuration(elapsedSec);
            new AlertDialog.Builder(context)
                    .setTitle(R.string.workout_active_conflict_title)
                    .setMessage(getString(R.string.workout_active_conflict_msg, activeTitle, elapsedStr))
                    .setPositiveButton(R.string.workout_active_conflict_resume, (d, w) -> {
                        UiHelper.vibrateClick(context);
                        Intent resumeIntent = new Intent(context, WorkoutActivity.class);
                        resumeIntent.putExtra(WorkoutActivity.EXTRA_SESSION_ID, activeDraft.sessionId);
                        resumeIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                                context, R.anim.slide_in_right, R.anim.slide_out_left);
                        startActivity(resumeIntent, options.toBundle());
                    })
                    .setNegativeButton(R.string.workout_active_conflict_discard_new, (d, w) -> {
                        UiHelper.vibrateSuccess(context);
                        context.startService(new Intent(context, RestTimerService.class)
                                .setAction(RestTimerService.ACTION_STOP));
                        viewModel.discardWorkoutSession(activeDraft.sessionId);
                        ActiveWorkoutDraftStore.clear(context);
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).refreshActiveWorkoutMiniBar();
                        }
                        startWorkoutActivityNow(routineId, sessionName, category, exercises, exerciseConfigsJson);
                    })
                    .setNeutralButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                    .show();
            return;
        }
        startWorkoutActivityNow(routineId, sessionName, category, exercises, exerciseConfigsJson);
    }

    private void startWorkoutActivityNow(Long routineId, String sessionName, String category,
                                         ArrayList<String> exercises, String exerciseConfigsJson) {
        Intent intent = new Intent(requireContext(), WorkoutActivity.class);
        if (routineId != null) {
            intent.putExtra("routine_id", routineId);
        }
        intent.putExtra("session_name", sessionName);
        intent.putExtra("routine_category", category == null ? "" : category);
        intent.putStringArrayListExtra("exercises", exercises);
        if (exerciseConfigsJson != null && !exerciseConfigsJson.isEmpty()) {
            intent.putExtra("exercise_configs_json", exerciseConfigsJson);
        }
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                requireContext(), R.anim.slide_in_right, R.anim.slide_out_left);
        startActivity(intent, options.toBundle());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
