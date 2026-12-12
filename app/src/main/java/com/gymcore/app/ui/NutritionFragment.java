package com.gymcore.app.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.NutritionViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.view.MacroRingView;
import com.gymcore.app.util.NutritionCalculator;
import com.gymcore.app.utils.LottieThemeHelper;
import com.gymcore.app.utils.UiHelper;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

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
    private LinearLayout mealsContainer;
    private long selectedDate = System.currentTimeMillis();
    private List<MealLogEntity> meals = new ArrayList<>();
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
        viewModel.getGoals().observe(getViewLifecycleOwner(), value -> {
            goals = value;
            renderProgress();
        });

        Button btnPrev = view.findViewById(R.id.btnPreviousDay);
        Button btnNext = view.findViewById(R.id.btnNextDay);
        Button btnToday = view.findViewById(R.id.btnToday);
        Button btnYesterday = view.findViewById(R.id.btnYesterday);
        Button btnEditGoals = view.findViewById(R.id.btnEditGoals);
        Button btnShareNutrition = view.findViewById(R.id.btnShareNutrition);
        Button btnScanMealAi = view.findViewById(R.id.btnScanMealAi);
        UiHelper.attachPressAnimation(btnPrev, btnNext, btnToday, btnYesterday,
                btnEditGoals, btnShareNutrition, btnScanMealAi);

        btnPrev.setOnClickListener(v -> changeSelectedDate(-1));
        btnNext.setOnClickListener(v -> changeSelectedDate(1));
        btnToday.setOnClickListener(v -> selectRelativeDay(0));
        btnYesterday.setOnClickListener(v -> selectRelativeDay(-1));
        selectedDateView.setOnClickListener(v -> showDatePicker());
        btnEditGoals.setOnClickListener(v -> showGoalsDialog());
        if (btnShareNutrition != null) {
            btnShareNutrition.setOnClickListener(v -> openShareNutritionSheet());
        }
        if (btnScanMealAi != null) {
            btnScanMealAi.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                showPhotoSourcePicker();
            });
        }
    }

    private void openShareNutritionSheet() {
        NutritionCalculator.Totals totals = NutritionCalculator.calculateDailyTotals(meals);
        List<ShareLinkCodec.SharedMeal> sharedMeals = new ArrayList<>();
        for (MealLogEntity m : meals) {
            sharedMeals.add(new ShareLinkCodec.SharedMeal(
                    m.mealType, m.foodName, m.calories, m.proteinGrams, m.carbsGrams, m.fatGrams));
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

    private void renderMeals() {
        if (!isAdded() || mealsContainer == null) {
            return;
        }
        Context context = requireContext();
        mealsContainer.removeAllViews();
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
        for (MealType type : MealType.values()) {
            LinearLayout section = new LinearLayout(context);
            section.setOrientation(LinearLayout.VERTICAL);
            section.setPadding(dp(16), dp(14), dp(16), dp(14));
            section.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_card_rounded));
            section.setElevation(dp(2));
            LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sectionParams.setMargins(0, 0, 0, dp(12));
            section.setLayoutParams(sectionParams);

            LinearLayout heading = new LinearLayout(context);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(context);
            title.setText(type.getLabelRes());
            title.setTextColor(ContextCompat.getColor(context, R.color.accent_nutrition));
            title.setTextSize(16);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            heading.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            MaterialButton addButton = new MaterialButton(context);
            addButton.setAllCaps(false);
            addButton.setText(R.string.nutrition_add_food_btn);
            addButton.setTextSize(12);
            addButton.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            addButton.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            addButton.setStrokeColorResource(R.color.btn_secondary_stroke);
            addButton.setStrokeWidth(dp(1));
            addButton.setCornerRadius(dp(12));
            addButton.setOnClickListener(v -> showMealDialog(type, null));
            UiHelper.attachPressAnimation(addButton);
            heading.addView(addButton);
            section.addView(heading);

            int visibleCount = 0;
            for (MealLogEntity meal : meals) {
                if (!type.name().equals(meal.mealType)) {
                    continue;
                }
                section.addView(createMealRow(meal));
                visibleCount++;
            }
            if (visibleCount == 0) {
                TextView empty = new TextView(context);
                empty.setText(R.string.nutrition_no_meals);
                empty.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
                empty.setTextSize(12);
                empty.setPadding(0, dp(8), 0, dp(4));
                section.addView(empty);
            }
            mealsContainer.addView(section);
        }
    }

    private View createMealRow(MealLogEntity meal) {
        Context context = requireContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(10), 0, dp(6));

        TextView name = new TextView(context);
        name.setText(meal.foodName);
        name.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        name.setTextSize(14);
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);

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
        edit.setOnClickListener(v -> showMealDialog(MealType.valueOf(meal.mealType), meal));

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
        row.addView(details);
        row.addView(actions);
        return row;
    }

    private void showMealDialog(MealType mealType, MealLogEntity meal) {
        Context context = requireContext();
        LinearLayout fields = createDialogFields();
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

        String mealLabel = getString(mealType.getLabelRes());
        String dialogTitle = meal == null
                ? getString(R.string.nutrition_add_to_meal_title, mealLabel)
                : getString(R.string.nutrition_edit_meal_title, mealLabel);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(dialogTitle)
                .setView(fields)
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
                            viewModel.addMeal(mealType.name(), foodName, cal, pro, carb, fats,
                                    selectedDate);
                        } else {
                            viewModel.updateMeal(meal.id, foodName, cal, pro, carb, fats);
                        }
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

    private LinearLayout createDialogFields() {
        Context context = requireContext();
        LinearLayout fields = new LinearLayout(context);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(10), dp(20), 0);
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
