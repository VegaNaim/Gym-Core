package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.NutritionViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.nutrition.WeeklyMealPlanCatalog;
import com.gymcore.app.nutrition.WeeklyMealPlanStore;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class WeeklyMealPlanBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_SELECTED_DATE = "arg_selected_date";

    private NutritionViewModel nutritionViewModel;
    private long sourceSelectedDate;
    private long targetApplyDate;
    private boolean isEnglish;
    private boolean showingTemplatesTab = false;

    private List<WeeklyMealPlanCatalog.WeeklyPlan> presetPlans = new ArrayList<>();
    private int selectedPlanIndex = 0;
    private int selectedDayIndex = 0;
    private List<MealLogEntity> currentDayMeals = new ArrayList<>();

    private MaterialButton btnWeeklyPickDate;
    private MaterialButton btnTabPresetPlans;
    private MaterialButton btnTabMyTemplates;
    private View layoutPresetsSection;
    private View layoutTemplatesSection;
    private LinearLayout layoutPresetPlanPills;
    private TextView tvSelectedPlanDesc;
    private LinearLayout layoutPlanDayChips;
    private TextView tvDayTotalsSummary;
    private LinearLayout layoutPlanDayPreview;
    private MaterialButton btnApplySingleDay;
    private MaterialButton btnApplyFullWeek;
    private MaterialButton btnSaveCurrentDayTemplate;
    private LinearLayout layoutSavedTemplatesList;

    public static WeeklyMealPlanBottomSheet newInstance(long selectedDateEpochMillis) {
        WeeklyMealPlanBottomSheet sheet = new WeeklyMealPlanBottomSheet();
        Bundle args = new Bundle();
        args.putLong(ARG_SELECTED_DATE, selectedDateEpochMillis);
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
        return inflater.inflate(R.layout.bottom_sheet_weekly_meal_plan, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        View root = getView();
        View inner = root != null ? root.findViewById(R.id.layoutWeeklyPlanInner) : null;
        DialogInsetsHelper.configureBottomSheet(getDialog(), inner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);
        isEnglish = LocaleHelper.isEnglish(context);

        Bundle args = getArguments();
        sourceSelectedDate = args != null
                ? args.getLong(ARG_SELECTED_DATE, System.currentTimeMillis())
                : System.currentTimeMillis();
        targetApplyDate = sourceSelectedDate;

        nutritionViewModel = getParentFragment() != null
                ? new ViewModelProvider(requireParentFragment()).get(NutritionViewModel.class)
                : new ViewModelProvider(requireActivity()).get(NutritionViewModel.class);

        presetPlans = WeeklyMealPlanCatalog.getPresetPlans();

        btnWeeklyPickDate = view.findViewById(R.id.btnWeeklyPickDate);
        btnTabPresetPlans = view.findViewById(R.id.btnTabPresetPlans);
        btnTabMyTemplates = view.findViewById(R.id.btnTabMyTemplates);
        layoutPresetsSection = view.findViewById(R.id.layoutPresetsSection);
        layoutTemplatesSection = view.findViewById(R.id.layoutTemplatesSection);
        layoutPresetPlanPills = view.findViewById(R.id.layoutPresetPlanPills);
        tvSelectedPlanDesc = view.findViewById(R.id.tvSelectedPlanDesc);
        layoutPlanDayChips = view.findViewById(R.id.layoutPlanDayChips);
        tvDayTotalsSummary = view.findViewById(R.id.tvDayTotalsSummary);
        layoutPlanDayPreview = view.findViewById(R.id.layoutPlanDayPreview);
        btnApplySingleDay = view.findViewById(R.id.btnApplySingleDay);
        btnApplyFullWeek = view.findViewById(R.id.btnApplyFullWeek);
        btnSaveCurrentDayTemplate = view.findViewById(R.id.btnSaveCurrentDayTemplate);
        layoutSavedTemplatesList = view.findViewById(R.id.layoutSavedTemplatesList);

        UiHelper.attachPressAnimation(btnWeeklyPickDate, btnTabPresetPlans, btnTabMyTemplates,
                btnApplySingleDay, btnApplyFullWeek, btnSaveCurrentDayTemplate);

        nutritionViewModel.getMeals().observe(getViewLifecycleOwner(), meals -> {
            currentDayMeals = meals == null ? new ArrayList<>() : meals;
        });

        btnWeeklyPickDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                context, targetApplyDate, picked -> {
                    targetApplyDate = picked;
                    renderTargetDateButton();
                    renderPresets();
                    renderSavedTemplates();
                }));

        btnTabPresetPlans.setOnClickListener(v -> {
            showingTemplatesTab = false;
            updateTabVisibility();
        });
        btnTabMyTemplates.setOnClickListener(v -> {
            showingTemplatesTab = true;
            updateTabVisibility();
            renderSavedTemplates();
        });

        btnApplySingleDay.setOnClickListener(v -> applySelectedPresetDay());
        btnApplyFullWeek.setOnClickListener(v -> applySelectedPresetFullWeek());
        btnSaveCurrentDayTemplate.setOnClickListener(v -> promptSaveCurrentDayAsTemplate());

        renderTargetDateButton();
        updateTabVisibility();
        renderPresets();
        renderSavedTemplates();
    }

    private void renderTargetDateButton() {
        if (!isAdded()) return;
        String dateText = DateTimeFormatHelper.formatDateOnly(targetApplyDate);
        btnWeeklyPickDate.setText(dateText);
        btnApplySingleDay.setText(getString(R.string.weekly_plan_apply_day_to_date, dateText));
        btnApplyFullWeek.setText(getString(R.string.weekly_plan_apply_week_from_date, dateText));
        btnSaveCurrentDayTemplate.setText(getString(R.string.weekly_plan_save_day_template_btn,
                DateTimeFormatHelper.formatDateOnly(sourceSelectedDate)));
    }

    private void updateTabVisibility() {
        layoutPresetsSection.setVisibility(showingTemplatesTab ? View.GONE : View.VISIBLE);
        layoutTemplatesSection.setVisibility(showingTemplatesTab ? View.VISIBLE : View.GONE);
        stylePill(btnTabPresetPlans, !showingTemplatesTab);
        stylePill(btnTabMyTemplates, showingTemplatesTab);
    }

    private void renderPresets() {
        if (!isAdded() || presetPlans.isEmpty()) return;
        Context context = requireContext();
        layoutPresetPlanPills.removeAllViews();

        for (int i = 0; i < presetPlans.size(); i++) {
            final int index = i;
            WeeklyMealPlanCatalog.WeeklyPlan plan = presetPlans.get(i);
            MaterialButton pill = createChipButton(plan.getLocalizedName(isEnglish), i == selectedPlanIndex);
            pill.setOnClickListener(v -> {
                selectedPlanIndex = index;
                selectedDayIndex = 0;
                renderPresets();
            });
            layoutPresetPlanPills.addView(pill);
        }

        WeeklyMealPlanCatalog.WeeklyPlan currentPlan = presetPlans.get(selectedPlanIndex);
        tvSelectedPlanDesc.setText(currentPlan.getLocalizedDesc(isEnglish));

        layoutPlanDayChips.removeAllViews();
        for (int i = 0; i < currentPlan.days.size(); i++) {
            final int dayIdx = i;
            WeeklyMealPlanCatalog.PlanDay day = currentPlan.days.get(i);
            MaterialButton dayChip = createChipButton(
                    isEnglish ? day.labelEn : day.labelEs, dayIdx == selectedDayIndex);
            dayChip.setOnClickListener(v -> {
                selectedDayIndex = dayIdx;
                renderPresets();
            });
            layoutPlanDayChips.addView(dayChip);
        }

        WeeklyMealPlanCatalog.PlanDay activeDay = currentPlan.days.get(selectedDayIndex);
        tvDayTotalsSummary.setText(getString(R.string.nutrition_meal_details,
                activeDay.totalCalories(), activeDay.totalProtein(),
                activeDay.totalCarbs(), activeDay.totalFat()));

        layoutPlanDayPreview.removeAllViews();
        for (WeeklyMealPlanCatalog.PlanMeal meal : activeDay.meals) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            card.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, dp(6));
            card.setLayoutParams(params);

            String timeStr = String.format(Locale.US, "%02d:%02d", meal.hourOfDay, meal.minute);
            TextView tvTitle = new TextView(context);
            tvTitle.setText(timeStr + " · " + meal.getLocalizedName(isEnglish));
            tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvTitle.setTextSize(13f);
            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);

            TextView tvMacros = new TextView(context);
            tvMacros.setText(getString(R.string.nutrition_meal_details,
                    meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams));
            tvMacros.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvMacros.setTextSize(11.5f);

            card.addView(tvTitle);
            card.addView(tvMacros);
            layoutPlanDayPreview.addView(card);
        }
    }

    private void applySelectedPresetDay() {
        Context context = requireContext();
        WeeklyMealPlanCatalog.WeeklyPlan plan = presetPlans.get(selectedPlanIndex);
        WeeklyMealPlanCatalog.PlanDay day = plan.days.get(selectedDayIndex);
        List<MealLogEntity> toInsert = WeeklyMealPlanCatalog.buildEntitiesForDay(
                day.meals, targetApplyDate, isEnglish);
        nutritionViewModel.addMealsBatch(toInsert, () -> {
            if (!isAdded()) return;
            nutritionViewModel.setSelectedDate(targetApplyDate);
            HapticFeedbackHelper.setCompleted(requireContext());
            UiHelper.vibrateSuccess(requireContext());
            UiHelper.showToast(requireContext(), getString(
                    R.string.weekly_plan_applied_day_toast,
                    toInsert.size(),
                    DateTimeFormatHelper.formatDateOnly(targetApplyDate)));
            dismiss();
        });
    }

    private void applySelectedPresetFullWeek() {
        Context context = requireContext();
        WeeklyMealPlanCatalog.WeeklyPlan plan = presetPlans.get(selectedPlanIndex);
        String startLabel = DateTimeFormatHelper.formatDateOnly(targetApplyDate);
        new AlertDialog.Builder(context)
                .setTitle(R.string.weekly_plan_confirm_week_title)
                .setMessage(getString(R.string.weekly_plan_confirm_week_message,
                        plan.getLocalizedName(isEnglish), startLabel))
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.weekly_plan_apply_confirm, (d, w) -> {
                    List<MealLogEntity> weekMeals = WeeklyMealPlanCatalog.buildEntitiesForWeek(
                            plan, targetApplyDate, isEnglish);
                    nutritionViewModel.addMealsBatch(weekMeals, () -> {
                        if (!isAdded()) return;
                        nutritionViewModel.setSelectedDate(targetApplyDate);
                        HapticFeedbackHelper.setCompleted(requireContext());
                        UiHelper.vibrateSuccess(requireContext());
                        UiHelper.showToast(requireContext(), getString(
                                R.string.weekly_plan_applied_week_toast,
                                weekMeals.size(), startLabel));
                        dismiss();
                    });
                })
                .show();
    }

    private void promptSaveCurrentDayAsTemplate() {
        Context context = requireContext();
        if (currentDayMeals == null || currentDayMeals.isEmpty()) {
            UiHelper.showToast(context, getString(R.string.weekly_plan_no_meals_to_save));
            return;
        }
        EditText input = new EditText(context);
        input.setHint(R.string.weekly_plan_template_name_hint);
        input.setSingleLine(true);
        input.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        input.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout container = new LinearLayout(context);
        container.setPadding(dp(20), dp(10), dp(20), dp(4));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.weekly_plan_save_template_title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        input.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    WeeklyMealPlanStore.SavedDayTemplate template =
                            WeeklyMealPlanStore.fromMealLogs(name, currentDayMeals);
                    WeeklyMealPlanStore.saveTemplate(context, template);
                    UiHelper.vibrateSuccess(context);
                    UiHelper.showToast(context, getString(R.string.weekly_plan_template_saved_toast, name));
                    renderSavedTemplates();
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private void renderSavedTemplates() {
        if (!isAdded() || layoutSavedTemplatesList == null) return;
        Context context = requireContext();
        layoutSavedTemplatesList.removeAllViews();

        List<WeeklyMealPlanStore.SavedDayTemplate> templates =
                WeeklyMealPlanStore.loadTemplates(context);
        if (templates.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(R.string.weekly_plan_templates_empty);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            empty.setTextSize(13f);
            empty.setPadding(dp(12), dp(20), dp(12), dp(20));
            layoutSavedTemplatesList.addView(empty);
            return;
        }

        String dateLabel = DateTimeFormatHelper.formatDateOnly(targetApplyDate);
        for (WeeklyMealPlanStore.SavedDayTemplate tpl : templates) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, dp(8));
            card.setLayoutParams(params);

            TextView tvName = new TextView(context);
            tvName.setText(tpl.name);
            tvName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvName.setTextSize(14f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);

            TextView tvSub = new TextView(context);
            tvSub.setText(getString(R.string.weekly_plan_template_meta,
                    tpl.meals.size(), Math.round(tpl.totalCalories()), tpl.totalProtein()));
            tvSub.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvSub.setTextSize(12f);
            tvSub.setPadding(0, dp(2), 0, dp(8));

            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            MaterialButton btnApply = new MaterialButton(context);
            btnApply.setAllCaps(false);
            btnApply.setText(getString(R.string.weekly_plan_apply_template_to_date, dateLabel));
            btnApply.setTextSize(12f);
            btnApply.setTypeface(btnApply.getTypeface(), Typeface.BOLD);
            btnApply.setInsetTop(0);
            btnApply.setInsetBottom(0);
            btnApply.setCornerRadius(dp(10));
            btnApply.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_nutrition));
            btnApply.setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition));
            LinearLayout.LayoutParams applyParams = new LinearLayout.LayoutParams(0, dp(36), 1f);
            applyParams.setMargins(0, 0, dp(8), 0);
            btnApply.setLayoutParams(applyParams);
            btnApply.setOnClickListener(v -> {
                List<MealLogEntity> items = WeeklyMealPlanStore.toMealEntities(tpl, targetApplyDate);
                nutritionViewModel.addMealsBatch(items, () -> {
                    if (!isAdded()) return;
                    nutritionViewModel.setSelectedDate(targetApplyDate);
                    HapticFeedbackHelper.setCompleted(requireContext());
                    UiHelper.vibrateSuccess(requireContext());
                    UiHelper.showToast(requireContext(), getString(
                            R.string.weekly_plan_applied_day_toast, items.size(), dateLabel));
                    dismiss();
                });
            });

            MaterialButton btnDelete = new MaterialButton(context);
            btnDelete.setAllCaps(false);
            btnDelete.setText(R.string.common_delete);
            btnDelete.setTextSize(12f);
            btnDelete.setInsetTop(0);
            btnDelete.setInsetBottom(0);
            btnDelete.setMinWidth(0);
            btnDelete.setPadding(dp(12), 0, dp(12), 0);
            btnDelete.setCornerRadius(dp(10));
            btnDelete.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btnDelete.setTextColor(ContextCompat.getColor(context, R.color.negative_drop));
            btnDelete.setStrokeColorResource(R.color.btn_secondary_stroke);
            btnDelete.setStrokeWidth(dp(1));
            btnDelete.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
            btnDelete.setOnClickListener(v -> {
                WeeklyMealPlanStore.deleteTemplate(context, tpl.id);
                renderSavedTemplates();
            });

            UiHelper.attachPressAnimation(btnApply, btnDelete);
            actions.addView(btnApply);
            actions.addView(btnDelete);

            card.addView(tvName);
            card.addView(tvSub);
            card.addView(actions);
            layoutSavedTemplatesList.addView(card);
        }
    }

    private MaterialButton createChipButton(String label, boolean active) {
        Context context = requireContext();
        MaterialButton btn = new MaterialButton(context);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(12f);
        btn.setSingleLine(true);
        btn.setInsetTop(0);
        btn.setInsetBottom(0);
        btn.setMinWidth(0);
        btn.setMinHeight(0);
        btn.setPadding(dp(12), 0, dp(12), 0);
        btn.setCornerRadius(dp(10));
        stylePill(btn, active);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        params.setMargins(0, 0, dp(6), 0);
        btn.setLayoutParams(params);
        UiHelper.attachPressAnimation(btn);
        return btn;
    }

    private void stylePill(MaterialButton btn, boolean active) {
        Context context = requireContext();
        if (active) {
            btn.setTypeface(btn.getTypeface(), Typeface.BOLD);
            btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_nutrition));
            btn.setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition));
            btn.setStrokeWidth(0);
        } else {
            btn.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
            btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            btn.setStrokeColorResource(R.color.btn_secondary_stroke);
            btn.setStrokeWidth(dp(1));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
