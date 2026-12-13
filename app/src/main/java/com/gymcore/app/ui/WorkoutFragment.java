package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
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
import com.gymcore.app.service.RestTimerService;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.util.DateTimeFormatHelper;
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
    private TextView tvUnitIndicator;
    private String currentUnit;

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
        currentUnit = UnitConverter.getPreferredUnit(requireContext());

        tvUnitIndicator = view.findViewById(R.id.tvUnitIndicator);
        layoutCategoryFilters = view.findViewById(R.id.layoutWorkoutCategoryFilters);
        layoutRoutinesContainer = view.findViewById(R.id.layoutRoutinesContainer);
        tvSessionHistoryHeader = view.findViewById(R.id.tvSessionHistoryHeader);
        layoutSessionHistoryContainer = view.findViewById(R.id.layoutSessionHistoryContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutRoutinesContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutSessionHistoryContainer);

        ImageView ivMainLogo = view.findViewById(R.id.ivMainLogo);
        Button btnLanguage = view.findViewById(R.id.btnLanguage);
        Button btnToggleUnit = view.findViewById(R.id.btnToggleUnit);
        Button btnNewRoutine = view.findViewById(R.id.btnNewRoutine);
        Button btnFreeSession = view.findViewById(R.id.btnFreeSession);
        Button btnExploreRoutines = view.findViewById(R.id.btnExploreRoutines);
        Button btnImportRoutineLink = view.findViewById(R.id.btnImportRoutineLink);
        Button btnSignOut = view.findViewById(R.id.btnSignOut);

        UiHelper.attachPressAnimation(btnLanguage, btnToggleUnit, btnNewRoutine,
                btnFreeSession, btnExploreRoutines, btnImportRoutineLink, btnSignOut);

        if (btnLanguage != null) {
            btnLanguage.setText(LocaleHelper.getShortLabel(requireContext()));
            btnLanguage.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                LocaleHelper.showLanguageSelectorDialog(requireContext());
            });
        }

        updateUnitLabel();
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

        btnToggleUnit.setOnClickListener(v -> {
            UiHelper.vibrateClick(requireContext());
            currentUnit = UnitConverter.UNIT_KG.equals(currentUnit)
                    ? UnitConverter.UNIT_LB
                    : UnitConverter.UNIT_KG;
            UnitConverter.setPreferredUnit(requireContext(), currentUnit);
            updateUnitLabel();
            UiHelper.showToast(requireContext(),
                    getString(R.string.workout_unit_changed_toast, currentUnit));
        });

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

    @Override
    public void onResume() {
        super.onResume();
        if (getContext() != null && tvUnitIndicator != null) {
            currentUnit = UnitConverter.getPreferredUnit(requireContext());
            updateUnitLabel();
        }
    }

    private void updateUnitLabel() {
        tvUnitIndicator.setText(getString(R.string.workout_unit_active,
                currentUnit.toLowerCase(java.util.Locale.US)));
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

    private void showCreateRoutineDialog() {
        Context context = requireContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(6));
        scroll.addView(container);

        final RoutineCategory[] selectedCat = {RoutineCategory.NONE};
        final long[] scheduledAt = {System.currentTimeMillis()};

        final EditText etName = new EditText(context);
        etName.setHint(R.string.dialog_routine_name_hint);
        etName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etName.setPadding(dp(12), dp(10), dp(12), dp(10));
        etName.setOnClickListener(v -> UiHelper.vibrateClick(context));
        container.addView(etName);

        addCategorySelectorToDialog(container, selectedCat);
        addDateTimeSelectorToDialog(container, scheduledAt);

        final EditText etExercises = new EditText(context);
        etExercises.setHint(R.string.dialog_routine_exercises_hint);
        etExercises.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etExercises.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etExercises.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etExercises.setPadding(dp(12), dp(10), dp(12), dp(10));
        etExercises.setMinLines(2);
        LinearLayout.LayoutParams exParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        exParams.setMargins(0, dp(4), 0, 0);
        etExercises.setLayoutParams(exParams);
        etExercises.setOnClickListener(v -> UiHelper.vibrateClick(context));
        container.addView(etExercises);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.dialog_new_routine_title)
                .setView(scroll)
                .setPositiveButton(R.string.common_save, null)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String routineName = etName.getText().toString().trim();
                    String rawExercises = etExercises.getText().toString().trim();

                    if (routineName.isEmpty()) {
                        UiHelper.showToast(context, getString(R.string.error_routine_name_empty));
                        return;
                    }

                    List<String> exerciseList = new ArrayList<>();
                    if (!rawExercises.isEmpty()) {
                        for (String item : Arrays.asList(rawExercises.split(","))) {
                            String clean = item.trim();
                            if (!clean.isEmpty()) {
                                exerciseList.add(clean);
                            }
                        }
                    }

                    UiHelper.vibrateSuccess(context);
                    viewModel.createRoutine(routineName, "", exerciseList,
                            selectedCat[0].getStorageValue(), scheduledAt[0], id -> {
                                if (id != -1 && isAdded()) {
                                    UiHelper.showToast(requireContext(),
                                            getString(R.string.toast_routine_saved));
                                }
                            });
                    dialog.dismiss();
                }));
        dialog.show();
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

    private void showEditRoutineDialog(Routine routine) {
        Context context = requireContext();
        ScrollView scrollView = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(8));
        scrollView.addView(root);

        final RoutineCategory[] selectedCat = {RoutineCategory.fromRaw(routine.category)};
        final long[] scheduledAt = {
                routine.scheduledOrCreatedAt > 0
                        ? routine.scheduledOrCreatedAt : System.currentTimeMillis()
        };

        TextView lblName = new TextView(context);
        lblName.setText(R.string.label_routine_name);
        lblName.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblName.setTextSize(12f);
        lblName.setPadding(0, 0, 0, dp(4));
        root.addView(lblName);

        EditText etRoutineName = new EditText(context);
        etRoutineName.setSingleLine(true);
        etRoutineName.setText(routine.name);
        etRoutineName.setSelection(etRoutineName.length());
        etRoutineName.setHint(R.string.label_routine_name);
        etRoutineName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etRoutineName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etRoutineName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etRoutineName.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(etRoutineName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addCategorySelectorToDialog(root, selectedCat);
        addDateTimeSelectorToDialog(root, scheduledAt);

        TextView lblExercises = new TextView(context);
        lblExercises.setText(R.string.label_routine_exercises_reorder);
        lblExercises.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblExercises.setTextSize(12f);
        lblExercises.setPadding(0, dp(10), 0, dp(6));
        root.addView(lblExercises);

        LinearLayout exercisesListContainer = new LinearLayout(context);
        exercisesListContainer.setOrientation(LinearLayout.VERTICAL);
        UiHelper.enableSmoothLayoutTransitions(exercisesListContainer);
        root.addView(exercisesListContainer);

        List<EditText> exerciseInputs = new ArrayList<>();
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

        Consumer<String> addExerciseRow = initialName -> {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, 0, 0, dp(8));
            row.setLayoutParams(rowParams);

            EditText etExercise = new EditText(context);
            etExercise.setMaxLines(2);
            etExercise.setEllipsize(android.text.TextUtils.TruncateAt.END);
            etExercise.setText(initialName);
            etExercise.setHint(R.string.hint_exercise_name);
            etExercise.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            etExercise.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
            etExercise.setTextSize(13.5f);
            etExercise.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            etExercise.setPadding(dp(12), dp(10), dp(12), dp(10));
            etExercise.setMinHeight(dp(40));
            LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            inputParams.setMargins(0, 0, dp(6), 0);
            etExercise.setLayoutParams(inputParams);
            exerciseInputs.add(etExercise);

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
                int idx = exercisesListContainer.indexOfChild(row);
                if (idx > 0) {
                    exercisesListContainer.removeViewAt(idx);
                    exercisesListContainer.addView(row, idx - 1);
                    EditText moved = exerciseInputs.remove(idx);
                    exerciseInputs.add(idx - 1, moved);
                    refreshOrderControls.run();
                }
            });

            MaterialButton btnDown = createSmallIconButton("↓", R.color.btn_secondary_bg, R.color.btn_secondary_text);
            btnDown.setTag("btn_down");
            btnDown.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                int idx = exercisesListContainer.indexOfChild(row);
                if (idx >= 0 && idx < exercisesListContainer.getChildCount() - 1) {
                    exercisesListContainer.removeViewAt(idx);
                    exercisesListContainer.addView(row, idx + 1);
                    EditText moved = exerciseInputs.remove(idx);
                    exerciseInputs.add(idx + 1, moved);
                    refreshOrderControls.run();
                }
            });

            MaterialButton btnRemove = createSmallIconButton("✕", R.color.surface_elevated, R.color.negative_drop);
            btnRemove.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                int idx = exercisesListContainer.indexOfChild(row);
                if (idx >= 0) {
                    exercisesListContainer.removeViewAt(idx);
                    exerciseInputs.remove(idx);
                    refreshOrderControls.run();
                }
            });

            row.addView(etExercise);
            row.addView(btnMuscle);
            row.addView(btnUp);
            row.addView(btnDown);
            row.addView(btnRemove);
            exercisesListContainer.addView(row);
            refreshOrderControls.run();
        };

        for (String existingExercise : routine.exerciseNames) {
            addExerciseRow.accept(existingExercise);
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
            addExerciseRow.accept(candidate);
            etNewExercise.setText("");
            etNewExercise.setError(null);
        });

        addRow.addView(etNewExercise);
        addRow.addView(btnAddEx);
        root.addView(addRow);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.dialog_edit_routine_title)
                .setView(scrollView)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .setPositiveButton(R.string.common_save, null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String updatedName = etRoutineName.getText().toString().trim();
            if (updatedName.isEmpty()) {
                etRoutineName.setError(getString(R.string.error_enter_name));
                return;
            }
            List<String> updatedExercises = new ArrayList<>();
            for (EditText input : exerciseInputs) {
                String clean = input.getText().toString().trim();
                if (!clean.isEmpty()) {
                    updatedExercises.add(clean);
                }
            }
            String pendingNew = etNewExercise.getText().toString().trim();
            if (!pendingNew.isEmpty()) {
                updatedExercises.add(pendingNew);
            }
            UiHelper.vibrateSuccess(context);
            viewModel.updateRoutine(routine.id, updatedName, updatedExercises,
                    selectedCat[0].getStorageValue(), scheduledAt[0]);
            UiHelper.showToast(context, getString(R.string.toast_routine_updated));
            dialog.dismiss();
        }));
        dialog.show();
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
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
        params.setMargins(dp(6), 0, 0, 0);
        button.setLayoutParams(params);
        return button;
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
            if (entity.exerciseNames != null && !entity.exerciseNames.trim().isEmpty()) {
                for (String exercise : entity.exerciseNames.split(",")) {
                    String clean = exercise.trim();
                    if (!clean.isEmpty()) {
                        routine.exerciseNames.add(clean);
                    }
                }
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

            LinearLayout exercisesList = new LinearLayout(context);
            exercisesList.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            listParams.setMargins(0, 0, 0, dp(14));
            exercisesList.setLayoutParams(listParams);

            if (routine.exerciseNames.isEmpty()) {
                TextView emptyEx = new TextView(context);
                emptyEx.setText(R.string.workout_no_exercises_configured);
                emptyEx.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
                emptyEx.setTextSize(13f);
                exercisesList.addView(emptyEx);
            } else {
                for (int i = 0; i < routine.exerciseNames.size(); i++) {
                    String exerciseName = routine.exerciseNames.get(i);
                    TextView exerciseView = new TextView(context);
                    exerciseView.setText("• " + exerciseName);
                    exerciseView.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
                    exerciseView.setTextSize(14f);
                    if (i < routine.exerciseNames.size() - 1) {
                        exerciseView.setPadding(0, 0, 0, dp(6));
                    }
                    exercisesList.addView(exerciseView);
                }
            }
            card.addView(exercisesList);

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
                        new ArrayList<>(routine.exerciseNames)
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
        List<ShareLinkCodec.SharedExercise> sharedExercises = new ArrayList<>();
        for (String name : routine.exerciseNames) {
            sharedExercises.add(new ShareLinkCodec.SharedExercise(name, 3, 90));
        }
        ShareLinkCodec.SharePayload payload = ShareLinkCodec.SharePayload.forRoutine(
                routine.name, routine.notes != null ? routine.notes : "", sharedExercises);
        String subtitle = getString(R.string.share_subtitle_routine,
                routine.name, sharedExercises.size());
        ShareActionBottomSheet.newInstance(payload, subtitle, null, null)
                .show(getChildFragmentManager(), "share_routine_sheet");
    }

    private void launchWorkout(Long routineId, String sessionName, String category,
                               ArrayList<String> exercises) {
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
                        startWorkoutActivityNow(routineId, sessionName, category, exercises);
                    })
                    .setNeutralButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                    .show();
            return;
        }
        startWorkoutActivityNow(routineId, sessionName, category, exercises);
    }

    private void startWorkoutActivityNow(Long routineId, String sessionName, String category,
                                         ArrayList<String> exercises) {
        Intent intent = new Intent(requireContext(), WorkoutActivity.class);
        if (routineId != null) {
            intent.putExtra("routine_id", routineId);
        }
        intent.putExtra("session_name", sessionName);
        intent.putExtra("routine_category", category == null ? "" : category);
        intent.putStringArrayListExtra("exercises", exercises);
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                requireContext(), R.anim.slide_in_right, R.anim.slide_out_left);
        startActivity(intent, options.toBundle());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
