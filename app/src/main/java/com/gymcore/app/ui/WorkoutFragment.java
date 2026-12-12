package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.ContextCompat;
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
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.models.Routine;
import com.gymcore.app.share.ShareLinkCodec;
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
    private LinearLayout layoutRoutinesContainer;
    private TextView tvUnitIndicator;
    private String currentUnit;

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
        layoutRoutinesContainer = view.findViewById(R.id.layoutRoutinesContainer);
        UiHelper.enableSmoothLayoutTransitions(layoutRoutinesContainer);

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
        viewModel.getRoutines().observe(getViewLifecycleOwner(), this::renderRoutines);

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
            launchWorkout(null, getString(R.string.workout_free_session), new ArrayList<>());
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

    private void showCreateRoutineDialog() {
        Context context = requireContext();
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(R.string.dialog_new_routine_title);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(6));

        final EditText etName = new EditText(context);
        etName.setHint(R.string.dialog_routine_name_hint);
        etName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etName.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etName.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etName.setPadding(dp(12), dp(10), dp(12), dp(10));
        etName.setOnClickListener(v -> UiHelper.vibrateClick(context));

        final EditText etExercises = new EditText(context);
        etExercises.setHint(R.string.dialog_routine_exercises_hint);
        etExercises.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etExercises.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etExercises.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etExercises.setPadding(dp(12), dp(10), dp(12), dp(10));
        etExercises.setMinLines(2);
        LinearLayout.LayoutParams exParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        exParams.setMargins(0, dp(10), 0, 0);
        etExercises.setLayoutParams(exParams);
        etExercises.setOnClickListener(v -> UiHelper.vibrateClick(context));

        container.addView(etName);
        container.addView(etExercises);
        builder.setView(container);

        builder.setPositiveButton(R.string.common_save, (dialog, which) -> {
            UiHelper.vibrateSuccess(context);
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

            viewModel.createRoutine(routineName, "", exerciseList, id -> {
                if (id != -1 && isAdded()) {
                    UiHelper.showToast(requireContext(), getString(R.string.toast_routine_saved));
                }
            });
        });

        builder.setNegativeButton(R.string.common_cancel, (dialog, which) -> UiHelper.vibrateClick(context));
        builder.show();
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

        TextView lblExercises = new TextView(context);
        lblExercises.setText(R.string.label_routine_exercises_reorder);
        lblExercises.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblExercises.setTextSize(12f);
        lblExercises.setPadding(0, dp(14), 0, dp(6));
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
            etExercise.setSingleLine(true);
            etExercise.setText(initialName);
            etExercise.setHint(R.string.hint_exercise_name);
            etExercise.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            etExercise.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
            etExercise.setTextSize(13.5f);
            etExercise.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            etExercise.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    0, dp(40), 1f);
            inputParams.setMargins(0, 0, dp(6), 0);
            etExercise.setLayoutParams(inputParams);
            exerciseInputs.add(etExercise);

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
            viewModel.updateRoutine(routine.id, updatedName, updatedExercises);
            UiHelper.showToast(context, getString(R.string.toast_routine_updated));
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
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(34), dp(36));
        params.setMargins(dp(3), 0, 0, 0);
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

    private void renderRoutines(List<RoutineEntity> entities) {
        if (!isAdded() || layoutRoutinesContainer == null) {
            return;
        }
        Context context = requireContext();
        layoutRoutinesContainer.removeAllViews();
        if (entities == null) {
            entities = new ArrayList<>();
        }
        List<Routine> routines = new ArrayList<>();
        for (RoutineEntity entity : entities) {
            Routine routine = new Routine(entity.id, entity.name, entity.notes != null ? entity.notes : "");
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

            LottieAnimationView lottieEmpty = new LottieAnimationView(context);
            lottieEmpty.setLayoutParams(new LinearLayout.LayoutParams(dp(108), dp(108)));
            lottieEmpty.setAnimation("animations/anim_empty_routines.json");
            lottieEmpty.setRepeatCount(LottieDrawable.INFINITE);
            LottieThemeHelper.applyMonochromeAccentTint(context, lottieEmpty, R.color.accent_workout);
            lottieEmpty.playAnimation();

            TextView emptyView = new TextView(context);
            emptyView.setText(R.string.workout_empty_routines);
            emptyView.setGravity(Gravity.CENTER);
            emptyView.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            emptyView.setTextSize(14f);
            emptyView.setPadding(dp(12), dp(8), dp(12), dp(8));

            emptyBox.addView(lottieEmpty);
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
            headerParams.setMargins(0, 0, 0, dp(10));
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

    private void launchWorkout(Long routineId, String sessionName, ArrayList<String> exercises) {
        Intent intent = new Intent(requireContext(), WorkoutActivity.class);
        if (routineId != null) {
            intent.putExtra("routine_id", routineId);
        }
        intent.putExtra("session_name", sessionName);
        intent.putStringArrayListExtra("exercises", exercises);
        ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(
                requireContext(), R.anim.slide_in_right, R.anim.slide_out_left);
        startActivity(intent, options.toBundle());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
