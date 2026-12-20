package com.gymcore.app.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gymcore.app.MainActivity;
import com.gymcore.app.R;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.view.MacroRingView;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.UnitConverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class SharePreviewBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_RAW_LINK = "arg_raw_link";
    private ShareLinkCodec.SharePayload payload;

    public static SharePreviewBottomSheet newInstance(@NonNull String rawLinkOrToken) {
        SharePreviewBottomSheet sheet = new SharePreviewBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_RAW_LINK, rawLinkOrToken);
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_share_preview, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        View root = getView();
        View inner = root != null ? root.findViewById(R.id.layoutSharePreviewInner) : null;
        DialogInsetsHelper.configureBottomSheet(getDialog(), inner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);

        Bundle args = getArguments();
        String raw = args == null ? null : args.getString(ARG_RAW_LINK);
        try {
            payload = ShareLinkCodec.decodeFromTextOrUrl(raw);
        } catch (IllegalArgumentException exception) {
            UiHelper.showToast(context, getString(R.string.share_import_invalid_link));
            dismiss();
            return;
        }

        TextView tvBadge = view.findViewById(R.id.tvPreviewBadge);
        TextView tvTitle = view.findViewById(R.id.tvPreviewTitle);
        TextView tvSubtitle = view.findViewById(R.id.tvPreviewSubtitle);
        View cardMacroRing = view.findViewById(R.id.cardPreviewMacroRing);
        MacroRingView macroRing = view.findViewById(R.id.macroRingPreview);
        TextView tvProteinLegend = view.findViewById(R.id.tvPreviewProteinLegend);
        TextView tvCarbsLegend = view.findViewById(R.id.tvPreviewCarbsLegend);
        TextView tvFatLegend = view.findViewById(R.id.tvPreviewFatLegend);
        LinearLayout layoutContent = view.findViewById(R.id.layoutPreviewContent);
        Button btnClose = view.findViewById(R.id.btnPreviewClose);
        Button btnSave = view.findViewById(R.id.btnPreviewSaveAccount);

        UiHelper.attachPressAnimation(btnClose, btnSave);
        btnClose.setOnClickListener(v -> dismiss());

        String preferredUnit = UnitConverter.getPreferredUnit(context);
        String unitSuffix = UnitConverter.UNIT_KG.equals(preferredUnit) ? "kg" : "lb";

        switch (payload.type) {
            case ROUTINE: {
                tvBadge.setText(R.string.share_preview_badge_routine);
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_workout));
                tvTitle.setText(payload.title);
                tvSubtitle.setText(getString(R.string.share_preview_routine_sub, payload.exercises.size()));
                renderRoutinePreview(layoutContent);
                btnSave.setVisibility(View.VISIBLE);
                btnSave.setText(R.string.share_preview_save_cta);
                btnSave.setOnClickListener(v -> saveSharedRoutine());
                break;
            }
            case NUTRITION: {
                tvBadge.setText(R.string.share_preview_badge_nutrition);
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_nutrition));
                tvTitle.setText(R.string.share_preview_nutrition_title);
                tvSubtitle.setText(payload.dateLabel.isEmpty()
                        ? getString(R.string.share_preview_nutrition_meals_count, payload.meals.size())
                        : payload.dateLabel + " · " + getString(
                                R.string.share_preview_nutrition_meals_count, payload.meals.size()));

                cardMacroRing.setVisibility(View.VISIBLE);
                macroRing.setMacros(payload.totalProtein, payload.totalCarbs, payload.totalFat,
                        payload.totalCalories, true);
                MacroRingView.MacroPercentages pct = MacroRingView.computePercentages(
                        payload.totalProtein, payload.totalCarbs, payload.totalFat);
                tvProteinLegend.setText(getString(R.string.macro_ring_legend_format,
                        getString(R.string.nutrition_protein), pct.proteinPercent,
                        String.format(Locale.US, "%.1f", payload.totalProtein)));
                tvCarbsLegend.setText(getString(R.string.macro_ring_legend_format,
                        getString(R.string.nutrition_carbs), pct.carbsPercent,
                        String.format(Locale.US, "%.1f", payload.totalCarbs)));
                tvFatLegend.setText(getString(R.string.macro_ring_legend_format,
                        getString(R.string.nutrition_fat), pct.fatPercent,
                        String.format(Locale.US, "%.1f", payload.totalFat)));

                renderNutritionPreview(layoutContent);
                btnSave.setVisibility(payload.meals.isEmpty() ? View.GONE : View.VISIBLE);
                btnSave.setText(R.string.share_preview_save_cta);
                btnSave.setOnClickListener(v -> saveSharedMeals());
                break;
            }
            case PR: {
                tvBadge.setText(R.string.share_preview_badge_pr);
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_pro));
                tvTitle.setText("🏆 " + payload.title);
                double displayW = UnitConverter.fromStorageKg(payload.weightKg, preferredUnit);
                double display1RM = UnitConverter.fromStorageKg(payload.estimated1RMKg, preferredUnit);
                tvSubtitle.setText(payload.dateLabel.isEmpty()
                        ? getString(R.string.share_preview_pr_sub)
                        : payload.dateLabel);

                addPreviewLine(layoutContent,
                        String.format(Locale.US, "%.1f %s × %d reps", displayW, unitSuffix, payload.reps),
                        getString(R.string.share_preview_pr_1rm, display1RM, unitSuffix),
                        R.color.accent_pro);

                btnSave.setVisibility(View.VISIBLE);
                btnSave.setText(R.string.share_preview_save_as_routine);
                btnSave.setOnClickListener(v -> savePrAsQuickRoutine());
                break;
            }
            case ANALYTICS: {
                tvBadge.setText(R.string.share_preview_badge_analytics);
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
                tvTitle.setText(getString(R.string.share_preview_analytics_title, payload.periodLabel));
                double displayVol = UnitConverter.fromStorageKg(payload.totalVolumeKg, preferredUnit);
                tvSubtitle.setText(getString(R.string.share_preview_analytics_sub,
                        payload.sessionsCompleted, displayVol, unitSuffix));

                if (payload.analyticsExercises.isEmpty()) {
                    addPreviewLine(layoutContent,
                            getString(R.string.analytics_empty_exercises), "", R.color.text_muted);
                } else {
                    for (ShareLinkCodec.SharedExerciseSummary ex : payload.analyticsExercises) {
                        double maxW = UnitConverter.fromStorageKg(ex.maxWeightKg, preferredUnit);
                        double est1RM = UnitConverter.fromStorageKg(ex.estimated1RMKg, preferredUnit);
                        addPreviewLine(layoutContent,
                                "• " + ex.exerciseName,
                                String.format(Locale.US, "%.1f %s · 1RM %.1f %s",
                                        maxW, unitSuffix, est1RM, unitSuffix),
                                R.color.text_primary);
                    }
                }
                btnSave.setVisibility(View.GONE);
                break;
            }
        }
    }

    private void renderRoutinePreview(LinearLayout container) {
        if (payload.exercises.isEmpty()) {
            addPreviewLine(container, getString(R.string.workout_no_exercises_configured),
                    "", R.color.text_muted);
            return;
        }
        for (int i = 0; i < payload.exercises.size(); i++) {
            ShareLinkCodec.SharedExercise ex = payload.exercises.get(i);
            addPreviewLine(container,
                    (i + 1) + ". " + ex.name,
                    ex.suggestedSets + " × " + ex.targetReps + " · "
                            + WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds),
                    R.color.text_primary);
        }
    }

    private void renderNutritionPreview(LinearLayout container) {
        if (payload.meals.isEmpty()) {
            addPreviewLine(container, getString(R.string.nutrition_no_meals), "", R.color.text_muted);
            return;
        }
        for (ShareLinkCodec.SharedMeal meal : payload.meals) {
            addPreviewLine(container,
                    "• " + meal.foodName,
                    getString(R.string.nutrition_meal_details,
                            meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams),
                    R.color.text_primary);
        }
    }

    private void addPreviewLine(LinearLayout container, String primary, String secondary, int colorRes) {
        Context context = requireContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(4), 0, dp(6));

        TextView tvPrimary = new TextView(context);
        tvPrimary.setText(primary);
        tvPrimary.setTextColor(ContextCompat.getColor(context, colorRes));
        tvPrimary.setTextSize(13.5f);
        tvPrimary.setTypeface(tvPrimary.getTypeface(), Typeface.BOLD);
        row.addView(tvPrimary);

        if (secondary != null && !secondary.isEmpty()) {
            TextView tvSecondary = new TextView(context);
            tvSecondary.setText(secondary);
            tvSecondary.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvSecondary.setTextSize(12f);
            row.addView(tvSecondary);
        }
        container.addView(row);
    }

    private void saveSharedRoutine() {
        Context context = requireContext();
        try {
            GymRepository repository = new GymRepository(requireActivity().getApplication());
            List<RoutineExerciseConfig> configs = new ArrayList<>();
            for (ShareLinkCodec.SharedExercise ex : payload.exercises) {
                if (!ex.name.isEmpty()) {
                    configs.add(new RoutineExerciseConfig(
                            ex.name, ex.suggestedSets, ex.targetReps, ex.restSeconds));
                }
            }
            repository.createRoutineWithConfigs(payload.title, payload.notes, configs, "", 0L, id -> {
                if (!isAdded()) return;
                HapticFeedbackHelper.setCompleted(requireContext());
                UiHelper.vibrateSuccess(requireContext());
                UiHelper.showToast(requireContext(),
                        getString(R.string.share_import_routine_saved, payload.title));
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(0);
                }
                dismiss();
            });
        } catch (Exception exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save));
        }
    }

    private void saveSharedMeals() {
        Context context = requireContext();
        try {
            GymRepository repository = new GymRepository(requireActivity().getApplication());
            long today = System.currentTimeMillis();
            for (ShareLinkCodec.SharedMeal meal : payload.meals) {
                String safeMealType = normalizeMealType(meal.mealType);
                repository.addMeal(safeMealType, meal.foodName,
                        meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams, today);
            }
            HapticFeedbackHelper.setCompleted(context);
            UiHelper.vibrateSuccess(context);
            UiHelper.showToast(context,
                    getString(R.string.share_import_meals_saved, payload.meals.size()));
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(1);
            }
            dismiss();
        } catch (Exception exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save));
        }
    }

    private void savePrAsQuickRoutine() {
        Context context = requireContext();
        try {
            GymRepository repository = new GymRepository(requireActivity().getApplication());
            String routineName = getString(R.string.share_pr_routine_prefix, payload.title);
            repository.createRoutine(routineName, "", Collections.singletonList(payload.title), id -> {
                if (!isAdded()) return;
                HapticFeedbackHelper.setCompleted(requireContext());
                UiHelper.vibrateSuccess(requireContext());
                UiHelper.showToast(requireContext(),
                        getString(R.string.share_import_routine_saved, routineName));
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateToTab(0);
                }
                dismiss();
            });
        } catch (Exception exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save));
        }
    }

    private static String normalizeMealType(String raw) {
        try {
            return MealType.valueOf(raw.toUpperCase(Locale.US)).name();
        } catch (Exception ignored) {
            return MealType.COMIDA.name();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
