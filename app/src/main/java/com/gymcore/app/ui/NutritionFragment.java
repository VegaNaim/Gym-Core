package com.gymcore.app.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.NutritionViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.MealGroupEntity;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.view.MacroRingView;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.util.NutritionCalculator;
import com.gymcore.app.utils.LottieThemeHelper;
import com.gymcore.app.utils.UiHelper;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class NutritionFragment extends Fragment {
    private NutritionViewModel viewModel;
    private TextView selectedDateView;
    private TextView caloriesProgressView;
    private TextView proteinProgressView;
    private TextView carbsProgressView;
    private TextView fatProgressView;
    private ProgressBar caloriesProgress;
    private ProgressBar proteinProgress;
    private ProgressBar carbsProgress;
    private ProgressBar fatProgress;
    private MacroRingView macroRingDaily;
    private TextView dailyProteinPctView;
    private TextView dailyCarbsPctView;
    private TextView dailyFatPctView;
    private LinearLayout layoutMealTagFilters;
    private LinearLayout mealsContainer;
    private long selectedDate = System.currentTimeMillis();
    private List<MealLogEntity> meals = new ArrayList<>();
    private List<MealGroupEntity> mealGroups = new ArrayList<>();
    private MealTag activeTagFilter = MealTag.NONE;
    private NutritionGoals goals;
    private Uri pendingCameraUri;
    private ActivityResultLauncher<Uri> takePictureLauncher;
    private ActivityResultLauncher<String> pickImageLauncher;
    private ActivityResultLauncher<String> requestCameraPermissionLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        takePictureLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (Boolean.TRUE.equals(success) && pendingCameraUri != null && isAdded()) {
                        openFoodScanSheet(pendingCameraUri);
                    }
                });
        pickImageLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null && isAdded()) {
                        openFoodScanSheet(uri);
                    }
                });
        requestCameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (Boolean.TRUE.equals(granted) && isAdded()) {
                        launchCameraCapture();
                    } else if (isAdded()) {
                        UiHelper.showToast(requireContext(),
                                getString(R.string.food_scan_camera_permission_denied));
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_nutrition, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        selectedDateView = view.findViewById(R.id.tvSelectedDate);
        caloriesProgressView = view.findViewById(R.id.tvCaloriesProgress);
        proteinProgressView = view.findViewById(R.id.tvProteinProgress);
        carbsProgressView = view.findViewById(R.id.tvCarbsProgress);
        fatProgressView = view.findViewById(R.id.tvFatProgress);
        caloriesProgress = view.findViewById(R.id.progressCalories);
        proteinProgress = view.findViewById(R.id.progressProtein);
        carbsProgress = view.findViewById(R.id.progressCarbs);
        fatProgress = view.findViewById(R.id.progressFat);
        macroRingDaily = view.findViewById(R.id.macroRingDaily);
        dailyProteinPctView = view.findViewById(R.id.tvDailyProteinPct);
        dailyCarbsPctView = view.findViewById(R.id.tvDailyCarbsPct);
        dailyFatPctView = view.findViewById(R.id.tvDailyFatPct);
        layoutMealTagFilters = view.findViewById(R.id.layoutMealTagFilters);
        mealsContainer = view.findViewById(R.id.layoutMeals);
        UiHelper.enableSmoothLayoutTransitions(mealsContainer);

        viewModel = new ViewModelProvider(this).get(NutritionViewModel.class);
        viewModel.getSelectedDate().observe(getViewLifecycleOwner(), date -> {
            if (date != null) {
                selectedDate = date;
                renderSelectedDate();
            }
        });
        viewModel.getMeals().observe(getViewLifecycleOwner(), dayMeals -> {
            meals = dayMeals == null ? new ArrayList<>() : dayMeals;
            renderMeals();
            renderProgress();
        });
        viewModel.getMealGroups().observe(getViewLifecycleOwner(), groups -> {
            mealGroups = groups == null ? new ArrayList<>() : groups;
            renderMeals();
        });
        viewModel.getGoals().observe(getViewLifecycleOwner(), value -> {
            goals = value;
            renderProgress();
        });

        Button btnPrev = view.findViewById(R.id.btnPreviousDay);
        Button btnNext = view.findViewById(R.id.btnNextDay);
        Button btnToday = view.findViewById(R.id.btnToday);
        Button btnYesterday = view.findViewById(R.id.btnYesterday);
        Button btnEditGoals = view.findViewById(R.id.btnEditGoals);
        Button btnWeeklyPlanner = view.findViewById(R.id.btnWeeklyMealPlanner);
        Button btnShareNutrition = view.findViewById(R.id.btnShareNutrition);
        Button btnScanMealAi = view.findViewById(R.id.btnScanMealAi);
        Button btnNewMealGroup = view.findViewById(R.id.btnNewMealGroup);
        UiHelper.attachPressAnimation(btnPrev, btnNext, btnToday, btnYesterday,
                btnEditGoals, btnWeeklyPlanner, btnShareNutrition, btnScanMealAi, btnNewMealGroup);

        btnPrev.setOnClickListener(v -> changeSelectedDate(-1));
        btnNext.setOnClickListener(v -> changeSelectedDate(1));
        btnToday.setOnClickListener(v -> selectRelativeDay(0));
        btnYesterday.setOnClickListener(v -> selectRelativeDay(-1));
        selectedDateView.setOnClickListener(v -> showDatePicker());
        btnEditGoals.setOnClickListener(v -> showGoalsDialog());
        if (btnWeeklyPlanner != null) {
            btnWeeklyPlanner.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                WeeklyMealPlanBottomSheet.newInstance(selectedDate)
                        .show(getChildFragmentManager(), "weekly_meal_plan_sheet");
            });
        }
        if (btnShareNutrition != null) {
            btnShareNutrition.setOnClickListener(v -> openShareNutritionSheet());
        }
        if (btnScanMealAi != null) {
            btnScanMealAi.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                showPhotoSourcePicker();
            });
        }
        if (btnNewMealGroup != null) {
            btnNewMealGroup.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                showCreateMealGroupDialog();
            });
        }

        renderTagFilterChips();
    }

    private void renderTagFilterChips() {
        if (!isAdded() || layoutMealTagFilters == null) return;
        Context context = requireContext();
        layoutMealTagFilters.removeAllViews();

        addTagFilterChip(MealTag.NONE, getString(R.string.meal_tag_filter_all));
        for (MealTag tag : MealTag.selectableTags()) {
            addTagFilterChip(tag, getString(tag.getLabelRes()));
        }
    }

    private void addTagFilterChip(MealTag tag, String label) {
        Context context = requireContext();
        boolean active = activeTagFilter == tag;
        MaterialButton chip = new MaterialButton(context);
        chip.setAllCaps(false);
        chip.setText(label);
        chip.setTextSize(12f);
        chip.setSingleLine(true);
        chip.setInsetTop(0);
        chip.setInsetBottom(0);
        chip.setMinWidth(0);
        chip.setMinHeight(0);
        chip.setPadding(dp(12), 0, dp(12), 0);
        chip.setCornerRadius(dp(10));
        styleNutritionPill(chip, active);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        params.setMargins(0, 0, dp(6), 0);
        chip.setLayoutParams(params);
        UiHelper.attachPressAnimation(chip);
        chip.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            activeTagFilter = tag;
            renderTagFilterChips();
            renderMeals();
        });
        layoutMealTagFilters.addView(chip);
    }

    private void openShareNutritionSheet() {
        NutritionCalculator.Totals totals = NutritionCalculator.calculateDailyTotals(meals);
        List<ShareLinkCodec.SharedMeal> sharedMeals = new ArrayList<>();
        for (MealLogEntity m : meals) {
            sharedMeals.add(new ShareLinkCodec.SharedMeal(
                    resolveGroupName(m.mealType), m.foodName, m.calories,
                    m.proteinGrams, m.carbsGrams, m.fatGrams));
        }
        String dateLabel = selectedDateView != null ? selectedDateView.getText().toString() : "";
        ShareLinkCodec.SharePayload payload = ShareLinkCodec.SharePayload.forNutrition(
                dateLabel, totals.calories, totals.proteinGrams,
                totals.carbsGrams, totals.fatGrams, sharedMeals);
        String subtitle = getString(R.string.share_subtitle_nutrition,
                dateLabel, Math.round(totals.calories), sharedMeals.size());
        ShareActionBottomSheet.newInstance(payload, subtitle, goals, null)
                .show(getChildFragmentManager(), "share_nutrition_sheet");
    }

    private String resolveGroupName(String mealTypeKey) {
        if (!isAdded()) return mealTypeKey;
        Context context = requireContext();
        for (MealGroupEntity g : mealGroups) {
            if (g.uuid.equals(mealTypeKey)) {
                return g.getLocalizedDisplayName(context);
            }
        }
        try {
            return getString(MealType.valueOf(mealTypeKey).getLabelRes());
        } catch (Exception ignored) {
            return mealTypeKey;
        }
    }

    private void showPhotoSourcePicker() {
        Context context = requireContext();
        String[] options = {
                getString(R.string.food_scan_option_camera),
                getString(R.string.food_scan_option_gallery)
        };
        new AlertDialog.Builder(context)
                .setTitle(R.string.food_scan_source_dialog_title)
                .setItems(options, (dialog, which) -> {
                    UiHelper.vibrateClick(context);
                    if (which == 0) {
                        requestCameraAndCapture();
                    } else {
                        pickImageLauncher.launch("image/*");
                    }
                })
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .show();
    }

    private void requestCameraAndCapture() {
        Context context = requireContext();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchCameraCapture();
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void launchCameraCapture() {
        Context context = requireContext();
        try {
            File photosDir = new File(context.getCacheDir(), "meal_photos");
            if (!photosDir.exists() && !photosDir.mkdirs()) {
                throw new IOException("Could not create meal_photos cache directory.");
            }
            File photoFile = File.createTempFile("meal_", ".jpg", photosDir);
            pendingCameraUri = FileProvider.getUriForFile(
                    context, context.getPackageName() + ".fileprovider", photoFile);
            takePictureLauncher.launch(pendingCameraUri);
        } catch (Exception exception) {
            UiHelper.showToast(context, getString(R.string.food_scan_camera_unavailable));
        }
    }

    private void openFoodScanSheet(Uri photoUri) {
        FoodScanBottomSheet.newInstance(photoUri, selectedDate)
                .show(getChildFragmentManager(), "food_scan_sheet");
    }

    private void changeSelectedDate(int days) {
        UiHelper.vibrateClick(requireContext());
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(selectedDate);
        calendar.add(Calendar.DAY_OF_MONTH, days);
        viewModel.setSelectedDate(calendar.getTimeInMillis());
    }

    private void selectRelativeDay(int daysAgo) {
        UiHelper.vibrateClick(requireContext());
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_MONTH, daysAgo);
        viewModel.setSelectedDate(calendar.getTimeInMillis());
    }

    private void showDatePicker() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(selectedDate);
        new DatePickerDialog(requireContext(), (picker, year, month, dayOfMonth) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(year, month, dayOfMonth, 12, 0, 0);
            picked.set(Calendar.MILLISECOND, 0);
            viewModel.setSelectedDate(picked.getTimeInMillis());
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void renderSelectedDate() {
        Calendar selected = Calendar.getInstance();
        selected.setTimeInMillis(selectedDate);
        Calendar today = Calendar.getInstance();
        Calendar yesterday = (Calendar) today.clone();
        yesterday.add(Calendar.DAY_OF_MONTH, -1);
        if (sameDay(selected, today)) {
            selectedDateView.setText(R.string.nutrition_today);
        } else if (sameDay(selected, yesterday)) {
            selectedDateView.setText(R.string.nutrition_yesterday);
        } else {
            selectedDateView.setText(new SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())
                    .format(selected.getTime()));
        }
    }

    private static boolean sameDay(Calendar left, Calendar right) {
        return left.get(Calendar.YEAR) == right.get(Calendar.YEAR)
                && left.get(Calendar.DAY_OF_YEAR) == right.get(Calendar.DAY_OF_YEAR);
    }

    private void renderProgress() {
        if (goals == null || !isAdded()) {
            return;
        }
        NutritionCalculator.Totals totals = NutritionCalculator.calculateDailyTotals(meals);
        updateProgress(caloriesProgressView, caloriesProgress, getString(R.string.nutrition_calories),
                totals.calories, goals.calories, "");
        updateProgress(proteinProgressView, proteinProgress, getString(R.string.nutrition_protein),
                totals.proteinGrams, goals.proteinGrams, " g");
        updateProgress(carbsProgressView, carbsProgress, getString(R.string.nutrition_carbs),
                totals.carbsGrams, goals.carbsGrams, " g");
        updateProgress(fatProgressView, fatProgress, getString(R.string.nutrition_fat),
                totals.fatGrams, goals.fatGrams, " g");

        if (macroRingDaily != null) {
            macroRingDaily.setMacros(
                    totals.proteinGrams, totals.carbsGrams, totals.fatGrams, totals.calories, true);
            MacroRingView.MacroPercentages pct = MacroRingView.computePercentages(
                    totals.proteinGrams, totals.carbsGrams, totals.fatGrams);
            if (dailyProteinPctView != null) {
                dailyProteinPctView.setText(getString(R.string.macro_ring_legend_format,
                        getString(R.string.nutrition_protein), pct.proteinPercent,
                        formatNumber(totals.proteinGrams)));
            }
            if (dailyCarbsPctView != null) {
                dailyCarbsPctView.setText(getString(R.string.macro_ring_legend_format,
                        getString(R.string.nutrition_carbs), pct.carbsPercent,
                        formatNumber(totals.carbsGrams)));
            }
            if (dailyFatPctView != null) {
                dailyFatPctView.setText(getString(R.string.macro_ring_legend_format,
                        getString(R.string.nutrition_fat), pct.fatPercent,
                        formatNumber(totals.fatGrams)));
            }
        }
    }

    private void updateProgress(TextView label, ProgressBar bar, String title, double consumed,
                                double goal, String unit) {
        int percentage = NutritionCalculator.percentage(consumed, goal);
        UiHelper.animateProgressBar(bar, Math.min(100, percentage));
        label.setText(String.format(Locale.getDefault(), "%s: %s / %s%s (%d%%)", title,
                formatNumber(consumed), formatNumber(goal), unit, percentage));
    }

    private static String formatNumber(double value) {
        return String.format(Locale.getDefault(), "%.1f", value);
    }

    private List<MealGroupEntity> getEffectiveGroups() {
        if (mealGroups != null && !mealGroups.isEmpty()) {
            return mealGroups;
        }
        List<MealGroupEntity> fallback = new ArrayList<>();
        MealType[] defaults = MealType.values();
        for (int i = 0; i < defaults.length; i++) {
            MealGroupEntity g = new MealGroupEntity();
            g.uuid = defaults[i].name();
            g.name = defaults[i].getLabel();
            g.sortOrder = i;
            fallback.add(g);
        }
        return fallback;
    }

    private void renderMeals() {
        if (!isAdded() || mealsContainer == null) {
            return;
        }
        Context context = requireContext();
        mealsContainer.removeAllViews();

        List<MealLogEntity> filteredMeals = new ArrayList<>();
        for (MealLogEntity meal : meals) {
            if (activeTagFilter == MealTag.NONE
                    || activeTagFilter == MealTag.fromRaw(meal.mealTag)) {
                filteredMeals.add(meal);
            }
        }

        if (meals == null || meals.isEmpty()) {
            LinearLayout emptyDayCard = new LinearLayout(context);
            emptyDayCard.setOrientation(LinearLayout.HORIZONTAL);
            emptyDayCard.setGravity(Gravity.CENTER_VERTICAL);
            emptyDayCard.setPadding(dp(14), dp(10), dp(16), dp(10));
            emptyDayCard.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            emptyDayCard.setElevation(dp(2));
            LinearLayout.LayoutParams emptyParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            emptyParams.setMargins(0, 0, 0, dp(12));
            emptyDayCard.setLayoutParams(emptyParams);

            LottieAnimationView lottieMeals = new LottieAnimationView(context);
            LinearLayout.LayoutParams lottieParams = new LinearLayout.LayoutParams(dp(64), dp(64));
            lottieParams.setMargins(0, 0, dp(12), 0);
            lottieMeals.setLayoutParams(lottieParams);
            lottieMeals.setAnimation("animations/anim_empty_meals.json");
            lottieMeals.setRepeatCount(LottieDrawable.INFINITE);
            LottieThemeHelper.applyMonochromeAccentTint(context, lottieMeals, R.color.accent_nutrition);
            lottieMeals.playAnimation();

            TextView tvEmptyDay = new TextView(context);
            tvEmptyDay.setText(R.string.nutrition_empty_day_hint);
            tvEmptyDay.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvEmptyDay.setTextSize(13f);
            tvEmptyDay.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            emptyDayCard.addView(lottieMeals);
            emptyDayCard.addView(tvEmptyDay);
            mealsContainer.addView(emptyDayCard);
        }

        List<MealGroupEntity> activeGroups = getEffectiveGroups();
        Set<String> knownUuids = new HashSet<>();
        for (MealGroupEntity g : activeGroups) {
            knownUuids.add(g.uuid);
        }

        for (int gIdx = 0; gIdx < activeGroups.size(); gIdx++) {
            final MealGroupEntity group = activeGroups.get(gIdx);
            final boolean isFirstGroup = gIdx == 0;
            String groupTitle = group.getLocalizedDisplayName(context);

            LinearLayout section = new LinearLayout(context);
            section.setOrientation(LinearLayout.VERTICAL);
            section.setPadding(dp(16), dp(14), dp(16), dp(14));
            section.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            section.setElevation(dp(2));
            LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sectionParams.setMargins(0, 0, 0, dp(12));
            section.setLayoutParams(sectionParams);

            // Cabecera de grupo: Título + botón "+ Agregar"
            LinearLayout heading = new LinearLayout(context);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(context);
            title.setText(groupTitle);
            title.setTextColor(ContextCompat.getColor(context, R.color.accent_nutrition));
            title.setTextSize(16);
            title.setTypeface(title.getTypeface(), Typeface.BOLD);
            heading.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            MaterialButton addButton = new MaterialButton(context);
            addButton.setAllCaps(false);
            addButton.setText(R.string.nutrition_add_food_btn);
            addButton.setTextSize(12);
            addButton.setInsetTop(0);
            addButton.setInsetBottom(0);
            addButton.setMinWidth(0);
            addButton.setMinHeight(0);
            addButton.setPadding(dp(10), 0, dp(10), 0);
            addButton.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            addButton.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            addButton.setStrokeColorResource(R.color.btn_secondary_stroke);
            addButton.setStrokeWidth(dp(1));
            addButton.setCornerRadius(dp(10));
            addButton.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            addButton.setOnClickListener(v -> showMealDialog(group, null));
            UiHelper.attachPressAnimation(addButton);
            heading.addView(addButton);
            section.addView(heading);

            // Acciones CRUD del grupo (Renombrar / Eliminar)
            if (group.id > 0) {
                LinearLayout groupActions = new LinearLayout(context);
                groupActions.setOrientation(LinearLayout.HORIZONTAL);
                groupActions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                groupActions.setPadding(0, dp(6), 0, dp(2));

                MaterialButton btnRenameGroup = new MaterialButton(context);
                btnRenameGroup.setAllCaps(false);
                btnRenameGroup.setText(R.string.meal_group_rename_btn);
                btnRenameGroup.setTextSize(11.5f);
                btnRenameGroup.setInsetTop(0);
                btnRenameGroup.setInsetBottom(0);
                btnRenameGroup.setMinWidth(0);
                btnRenameGroup.setMinHeight(0);
                btnRenameGroup.setPadding(dp(10), 0, dp(10), 0);
                btnRenameGroup.setCornerRadius(dp(9));
                btnRenameGroup.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
                btnRenameGroup.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
                btnRenameGroup.setStrokeColorResource(R.color.btn_secondary_stroke);
                btnRenameGroup.setStrokeWidth(dp(1));
                LinearLayout.LayoutParams renParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
                renParams.setMargins(0, 0, dp(8), 0);
                btnRenameGroup.setLayoutParams(renParams);
                btnRenameGroup.setOnClickListener(v -> showRenameMealGroupDialog(group));

                MaterialButton btnDeleteGroup = new MaterialButton(context);
                btnDeleteGroup.setAllCaps(false);
                btnDeleteGroup.setText(R.string.meal_group_delete_btn);
                btnDeleteGroup.setTextSize(11.5f);
                btnDeleteGroup.setInsetTop(0);
                btnDeleteGroup.setInsetBottom(0);
                btnDeleteGroup.setMinWidth(0);
                btnDeleteGroup.setMinHeight(0);
                btnDeleteGroup.setPadding(dp(10), 0, dp(10), 0);
                btnDeleteGroup.setCornerRadius(dp(9));
                btnDeleteGroup.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
                btnDeleteGroup.setTextColor(ContextCompat.getColor(context, R.color.negative_drop));
                btnDeleteGroup.setStrokeColorResource(R.color.btn_secondary_stroke);
                btnDeleteGroup.setStrokeWidth(dp(1));
                btnDeleteGroup.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
                btnDeleteGroup.setOnClickListener(v -> confirmDeleteMealGroup(group));

                UiHelper.attachPressAnimation(btnRenameGroup, btnDeleteGroup);
                groupActions.addView(btnRenameGroup);
                groupActions.addView(btnDeleteGroup);
                section.addView(groupActions);
            }

            int visibleCount = 0;
            for (MealLogEntity meal : filteredMeals) {
                boolean matchesThisGroup = group.uuid.equals(meal.mealType)
                        || (isFirstGroup && !knownUuids.contains(meal.mealType));
                if (!matchesThisGroup) {
                    continue;
                }
                section.addView(createMealRow(meal, group));
                visibleCount++;
            }
            if (visibleCount == 0) {
                TextView empty = new TextView(context);
                empty.setText(activeTagFilter == MealTag.NONE
                        ? R.string.nutrition_no_meals
                        : R.string.meal_tag_filter_empty);
                empty.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
                empty.setTextSize(12);
                empty.setPadding(0, dp(8), 0, dp(4));
                section.addView(empty);
            }
            mealsContainer.addView(section);
        }
    }

    private View createMealRow(MealLogEntity meal, MealGroupEntity group) {
        Context context = requireContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(10), 0, dp(6));

        TextView name = new TextView(context);
        name.setText(meal.foodName);
        name.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        name.setTextSize(14);
        name.setTypeface(name.getTypeface(), Typeface.BOLD);

        // Fecha y hora completa (dd MMM yyyy · HH:mm) + etiqueta opcional
        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setPadding(0, dp(3), 0, dp(3));

        TextView tvDateTime = new TextView(context);
        tvDateTime.setText(DateTimeFormatHelper.formatDateTime(meal.dateEpochMillis));
        tvDateTime.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
        tvDateTime.setTextSize(11.5f);
        metaRow.addView(tvDateTime);

        MealTag tag = MealTag.fromRaw(meal.mealTag);
        if (tag != MealTag.NONE) {
            TextView tvTag = new TextView(context);
            tvTag.setText(tag.getLabelRes());
            tvTag.setTextSize(10.5f);
            tvTag.setTypeface(tvTag.getTypeface(), Typeface.BOLD);
            int accent = ContextCompat.getColor(context, R.color.accent_nutrition);
            tvTag.setTextColor(accent);
            tvTag.setPadding(dp(7), dp(2), dp(7), dp(2));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(dp(8));
            badgeBg.setColor(ColorUtils.setAlphaComponent(accent, 24));
            tvTag.setBackground(badgeBg);
            LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tagParams.setMargins(dp(8), 0, 0, 0);
            tvTag.setLayoutParams(tagParams);
            metaRow.addView(tvTag);
        }

        TextView details = new TextView(context);
        details.setText(getString(R.string.nutrition_meal_details,
                meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams));
        details.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        details.setTextSize(12);

        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dp(6), 0, 0);

        MaterialButton edit = new MaterialButton(context);
        edit.setAllCaps(false);
        edit.setText(R.string.common_edit);
        edit.setTextSize(12);
        edit.setCornerRadius(dp(12));
        edit.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        edit.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        edit.setStrokeColorResource(R.color.btn_secondary_stroke);
        edit.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        editParams.setMargins(0, 0, dp(8), 0);
        edit.setLayoutParams(editParams);
        edit.setOnClickListener(v -> showMealDialog(group, meal));

        MaterialButton delete = new MaterialButton(context);
        delete.setAllCaps(false);
        delete.setText(R.string.common_delete);
        delete.setTextSize(12);
        delete.setCornerRadius(dp(12));
        delete.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        delete.setTextColor(ContextCompat.getColor(context, R.color.negative_drop));
        delete.setStrokeColorResource(R.color.btn_secondary_stroke);
        delete.setStrokeWidth(dp(1));
        delete.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        delete.setOnClickListener(v -> new AlertDialog.Builder(context)
                .setTitle(R.string.nutrition_delete_food_title)
                .setMessage(getString(R.string.nutrition_delete_food_message, meal.foodName))
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_delete, (dialog, which) -> viewModel.deleteMeal(meal.id))
                .show());

        UiHelper.attachPressAnimation(edit, delete);
        actions.addView(edit);
        actions.addView(delete);

        row.addView(name);
        row.addView(metaRow);
        row.addView(details);
        row.addView(actions);
        return row;
    }

    // ==================== CRUD DE GRUPOS DE COMIDAS ====================

    private void showCreateMealGroupDialog() {
        Context context = requireContext();
        LinearLayout container = createDialogFields();

        EditText etName = addField(container, getString(R.string.meal_group_name_hint), "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        // Sugerencias rápidas con un toque (Pre-entreno, Post-entreno, Colación)
        HorizontalScrollView sugScroll = new HorizontalScrollView(context);
        sugScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout sugRow = new LinearLayout(context);
        sugRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] suggestions = {
                getString(R.string.meal_tag_pre_workout),
                getString(R.string.meal_tag_post_workout),
                getString(R.string.meal_group_suggestion_snack2)
        };
        for (String suggestion : suggestions) {
            MaterialButton chip = new MaterialButton(context);
            chip.setAllCaps(false);
            chip.setText(suggestion);
            chip.setTextSize(11.5f);
            chip.setInsetTop(0);
            chip.setInsetBottom(0);
            chip.setMinWidth(0);
            chip.setPadding(dp(10), 0, dp(10), 0);
            chip.setCornerRadius(dp(10));
            styleNutritionPill(chip, false);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
            p.setMargins(0, 0, dp(6), dp(6));
            chip.setLayoutParams(p);
            chip.setOnClickListener(v -> {
                etName.setText(suggestion);
                etName.setSelection(etName.length());
            });
            sugRow.addView(chip);
        }
        sugScroll.addView(sugRow);
        container.addView(sugScroll);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.meal_group_new_title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        etName.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    viewModel.createMealGroup(name, id -> {
                        if (isAdded()) {
                            UiHelper.vibrateSuccess(requireContext());
                            UiHelper.showToast(requireContext(),
                                    getString(R.string.meal_group_created_toast, name));
                        }
                    });
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private void showRenameMealGroupDialog(MealGroupEntity group) {
        Context context = requireContext();
        LinearLayout container = createDialogFields();
        EditText etName = addField(container, getString(R.string.meal_group_name_hint),
                group.getLocalizedDisplayName(context),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etName.setSelection(etName.length());

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.meal_group_edit_title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String updated = etName.getText().toString().trim();
                    if (updated.isEmpty()) {
                        etName.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    viewModel.renameMealGroup(group.id, updated);
                    UiHelper.vibrateSuccess(context);
                    UiHelper.showToast(context, getString(R.string.meal_group_updated_toast));
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private void confirmDeleteMealGroup(MealGroupEntity group) {
        Context context = requireContext();
        List<MealGroupEntity> others = new ArrayList<>();
        for (MealGroupEntity candidate : getEffectiveGroups()) {
            if (!candidate.uuid.equals(group.uuid)) {
                others.add(candidate);
            }
        }
        if (others.isEmpty()) {
            UiHelper.showToast(context, getString(R.string.meal_group_delete_last_error));
            return;
        }
        MealGroupEntity targetGroup = others.get(0);
        String groupDisplayName = group.getLocalizedDisplayName(context);
        String targetDisplayName = targetGroup.getLocalizedDisplayName(context);

        viewModel.countMealsInGroup(group.uuid, count -> {
            if (!isAdded()) return;
            if (count != null && count > 0) {
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.meal_group_delete_title)
                        .setMessage(getString(R.string.meal_group_delete_with_meals_msg,
                                groupDisplayName, count, targetDisplayName))
                        .setPositiveButton(
                                getString(R.string.meal_group_move_and_delete, targetDisplayName),
                                (d, w) -> {
                                    viewModel.deleteMealGroupAndMoveMeals(
                                            group.id, group.uuid, targetGroup.uuid);
                                    UiHelper.vibrateSuccess(requireContext());
                                    UiHelper.showToast(requireContext(),
                                            getString(R.string.meal_group_deleted_toast));
                                })
                        .setNeutralButton(R.string.meal_group_delete_with_meals_btn, (d, w) -> {
                            viewModel.deleteMealGroupAndMeals(group.id, group.uuid);
                            UiHelper.vibrateSuccess(requireContext());
                            UiHelper.showToast(requireContext(),
                                    getString(R.string.meal_group_deleted_toast));
                        })
                        .setNegativeButton(R.string.common_cancel, null)
                        .show();
            } else {
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.meal_group_delete_title)
                        .setMessage(getString(R.string.meal_group_delete_empty_msg, groupDisplayName))
                        .setNegativeButton(R.string.common_cancel, null)
                        .setPositiveButton(R.string.common_delete, (d, w) -> {
                            viewModel.deleteMealGroup(group.id);
                            UiHelper.vibrateSuccess(requireContext());
                            UiHelper.showToast(requireContext(),
                                    getString(R.string.meal_group_deleted_toast));
                        })
                        .show();
            }
        });
    }

    // ==================== DIÁLOGO DE COMIDA (CON FECHA, HORA Y CLASIFICACIÓN) ====================

    private void showMealDialog(MealGroupEntity initialGroup, MealLogEntity meal) {
        Context context = requireContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout fields = createDialogFields();
        scroll.addView(fields);

        final long[] pickedEpoch = {
                meal != null && meal.dateEpochMillis > 0
                        ? meal.dateEpochMillis
                        : DateTimeFormatHelper.mergeDayWithCurrentTime(selectedDate)
        };
        final String[] selectedGroupUuid = {
                meal != null ? meal.mealType : initialGroup.uuid
        };
        final MealTag[] selectedTag = {
                meal != null ? MealTag.fromRaw(meal.mealTag) : MealTag.NONE
        };

        // Fila editable de Fecha y Hora (DatePickerDialog + TimePickerDialog)
        TextView lblDateTime = new TextView(context);
        lblDateTime.setText(R.string.datetime_label);
        lblDateTime.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblDateTime.setTextSize(12f);
        lblDateTime.setPadding(0, 0, 0, dp(6));
        fields.addView(lblDateTime);

        LinearLayout dateTimeRow = new LinearLayout(context);
        dateTimeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dtParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtParams.setMargins(0, 0, 0, dp(10));
        dateTimeRow.setLayoutParams(dtParams);

        MaterialButton btnDate = new MaterialButton(context);
        btnDate.setAllCaps(false);
        btnDate.setText(DateTimeFormatHelper.formatDateOnly(pickedEpoch[0]));
        btnDate.setTextSize(12.5f);
        btnDate.setInsetTop(0);
        btnDate.setInsetBottom(0);
        btnDate.setCornerRadius(dp(10));
        styleNutritionPill(btnDate, false);
        LinearLayout.LayoutParams dateBtnParams = new LinearLayout.LayoutParams(0, dp(38), 1.3f);
        dateBtnParams.setMargins(0, 0, dp(6), 0);
        btnDate.setLayoutParams(dateBtnParams);

        MaterialButton btnTime = new MaterialButton(context);
        btnTime.setAllCaps(false);
        btnTime.setText(DateTimeFormatHelper.formatTimeOnly(pickedEpoch[0]));
        btnTime.setTextSize(12.5f);
        btnTime.setInsetTop(0);
        btnTime.setInsetBottom(0);
        btnTime.setCornerRadius(dp(10));
        styleNutritionPill(btnTime, false);
        btnTime.setLayoutParams(new LinearLayout.LayoutParams(0, dp(38), 0.8f));

        btnDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                context, pickedEpoch[0], updated -> {
                    pickedEpoch[0] = updated;
                    btnDate.setText(DateTimeFormatHelper.formatDateOnly(updated));
                }));
        btnTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                context, pickedEpoch[0], updated -> {
                    pickedEpoch[0] = updated;
                    btnTime.setText(DateTimeFormatHelper.formatTimeOnly(updated));
                }));

        dateTimeRow.addView(btnDate);
        dateTimeRow.addView(btnTime);
        fields.addView(dateTimeRow);

        // Selector de grupo de comida
        List<MealGroupEntity> groups = getEffectiveGroups();
        TextView lblGroup = new TextView(context);
        lblGroup.setText(R.string.food_scan_meal_type_label);
        lblGroup.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblGroup.setTextSize(12f);
        lblGroup.setPadding(0, 0, 0, dp(6));
        fields.addView(lblGroup);

        HorizontalScrollView groupScroll = new HorizontalScrollView(context);
        groupScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout groupPills = new LinearLayout(context);
        groupPills.setOrientation(LinearLayout.HORIZONTAL);
        groupScroll.addView(groupPills);
        LinearLayout.LayoutParams gpParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gpParams.setMargins(0, 0, 0, dp(10));
        groupScroll.setLayoutParams(gpParams);
        fields.addView(groupScroll);

        Runnable renderDialogGroupPills = new Runnable() {
            @Override
            public void run() {
                groupPills.removeAllViews();
                for (MealGroupEntity g : groups) {
                    MaterialButton pill = new MaterialButton(context);
                    pill.setAllCaps(false);
                    pill.setText(g.getLocalizedDisplayName(context));
                    pill.setTextSize(12f);
                    pill.setSingleLine(true);
                    pill.setInsetTop(0);
                    pill.setInsetBottom(0);
                    pill.setMinWidth(0);
                    pill.setPadding(dp(10), 0, dp(10), 0);
                    pill.setCornerRadius(dp(10));
                    styleNutritionPill(pill, g.uuid.equals(selectedGroupUuid[0]));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
                    lp.setMargins(0, 0, dp(6), 0);
                    pill.setLayoutParams(lp);
                    pill.setOnClickListener(v -> {
                        selectedGroupUuid[0] = g.uuid;
                        this.run();
                    });
                    groupPills.addView(pill);
                }
            }
        };
        renderDialogGroupPills.run();

        // Selector de clasificación opcional de comida
        TextView lblTag = new TextView(context);
        lblTag.setText(R.string.meal_tag_selector_label);
        lblTag.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        lblTag.setTextSize(12f);
        lblTag.setPadding(0, 0, 0, dp(6));
        fields.addView(lblTag);

        HorizontalScrollView tagScroll = new HorizontalScrollView(context);
        tagScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tagPills = new LinearLayout(context);
        tagPills.setOrientation(LinearLayout.HORIZONTAL);
        tagScroll.addView(tagPills);
        LinearLayout.LayoutParams tpParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tpParams.setMargins(0, 0, 0, dp(10));
        tagScroll.setLayoutParams(tpParams);
        fields.addView(tagScroll);

        Runnable renderDialogTagPills = new Runnable() {
            @Override
            public void run() {
                tagPills.removeAllViews();
                for (MealTag tag : MealTag.selectableTags()) {
                    MaterialButton pill = new MaterialButton(context);
                    pill.setAllCaps(false);
                    pill.setText(tag.getLabelRes());
                    pill.setTextSize(12f);
                    pill.setSingleLine(true);
                    pill.setInsetTop(0);
                    pill.setInsetBottom(0);
                    pill.setMinWidth(0);
                    pill.setPadding(dp(10), 0, dp(10), 0);
                    pill.setCornerRadius(dp(10));
                    styleNutritionPill(pill, selectedTag[0] == tag);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
                    lp.setMargins(0, 0, dp(6), 0);
                    pill.setLayoutParams(lp);
                    pill.setOnClickListener(v -> {
                        selectedTag[0] = (selectedTag[0] == tag) ? MealTag.NONE : tag;
                        this.run();
                    });
                    tagPills.addView(pill);
                }
            }
        };
        renderDialogTagPills.run();

        EditText name = addField(fields, getString(R.string.nutrition_hint_food),
                meal == null ? "" : meal.foodName,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText calories = addField(fields, getString(R.string.nutrition_calories),
                meal == null ? "" : value(meal.calories),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText protein = addField(fields, getString(R.string.nutrition_hint_protein),
                meal == null ? "" : value(meal.proteinGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText carbs = addField(fields, getString(R.string.nutrition_hint_carbs),
                meal == null ? "" : value(meal.carbsGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText fat = addField(fields, getString(R.string.nutrition_hint_fat),
                meal == null ? "" : value(meal.fatGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        String mealLabel = initialGroup.getLocalizedDisplayName(context);
        String dialogTitle = meal == null
                ? getString(R.string.nutrition_add_to_meal_title, mealLabel)
                : getString(R.string.nutrition_edit_meal_title, mealLabel);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(dialogTitle)
                .setView(scroll)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        String foodName = requiredName(name.getText().toString());
                        double cal = readNonNegative(calories, getString(R.string.nutrition_calories));
                        double pro = readNonNegative(protein, getString(R.string.nutrition_protein));
                        double carb = readNonNegative(carbs, getString(R.string.nutrition_carbs));
                        double fats = readNonNegative(fat, getString(R.string.nutrition_fat));
                        if (meal == null) {
                            viewModel.addMeal(selectedGroupUuid[0], foodName, cal, pro, carb, fats,
                                    pickedEpoch[0], selectedTag[0].getStorageKey());
                        } else {
                            viewModel.updateMeal(meal.id, selectedGroupUuid[0], foodName, cal,
                                    pro, carb, fats, pickedEpoch[0], selectedTag[0].getStorageKey());
                        }
                        viewModel.setSelectedDate(pickedEpoch[0]);
                        dialog.dismiss();
                    } catch (IllegalArgumentException exception) {
                        UiHelper.showToast(context, exception.getMessage());
                    }
                }));
        dialog.show();
    }

    private void showGoalsDialog() {
        if (goals == null) {
            return;
        }
        Context context = requireContext();
        LinearLayout fields = createDialogFields();
        EditText calories = addField(fields, getString(R.string.nutrition_calories),
                value(goals.calories),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText protein = addField(fields, getString(R.string.nutrition_hint_protein),
                value(goals.proteinGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText carbs = addField(fields, getString(R.string.nutrition_hint_carbs),
                value(goals.carbsGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText fat = addField(fields, getString(R.string.nutrition_hint_fat),
                value(goals.fatGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.nutrition_daily_goals_title)
                .setView(fields)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        NutritionGoals updated = new NutritionGoals(
                                readPositive(calories, getString(R.string.nutrition_calories)),
                                readPositive(protein, getString(R.string.nutrition_protein)),
                                readPositive(carbs, getString(R.string.nutrition_carbs)),
                                readPositive(fat, getString(R.string.nutrition_fat)));
                        viewModel.saveGoals(updated);
                        dialog.dismiss();
                    } catch (IllegalArgumentException | IllegalStateException exception) {
                        UiHelper.showToast(context, exception.getMessage());
                    }
                }));
        dialog.show();
    }

    private void styleNutritionPill(MaterialButton btn, boolean active) {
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

    private LinearLayout createDialogFields() {
        Context context = requireContext();
        LinearLayout fields = new LinearLayout(context);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(10), dp(20), dp(6));
        return fields;
    }

    private EditText addField(LinearLayout fields, String hint, String initialValue, int inputType) {
        Context context = requireContext();
        EditText editText = new EditText(context);
        editText.setHint(hint);
        editText.setText(initialValue);
        editText.setInputType(inputType);
        editText.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        editText.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        editText.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        editText.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(10));
        editText.setLayoutParams(params);
        fields.addView(editText);
        return editText;
    }

    private String requiredName(String input) {
        String clean = input.trim();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException(getString(R.string.nutrition_error_food_required));
        }
        return clean;
    }

    private double readNonNegative(EditText field, String label) {
        double value = parseNumber(field, label);
        if (value < 0) {
            throw new IllegalArgumentException(getString(R.string.nutrition_error_non_negative, label));
        }
        return value;
    }

    private double readPositive(EditText field, String label) {
        double value = parseNumber(field, label);
        if (value <= 0) {
            throw new IllegalArgumentException(getString(R.string.nutrition_error_positive, label));
        }
        return value;
    }

    private double parseNumber(EditText field, String label) {
        String raw = field.getText().toString().trim().replace(',', '.');
        try {
            double value = Double.parseDouble(raw);
            if (!Double.isFinite(value)) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(getString(R.string.nutrition_error_invalid_number, label));
        }
    }

    private static String value(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
