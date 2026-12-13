package com.gymcore.app.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.slider.Slider;
import com.gymcore.app.NutritionViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.MealGroupEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.nutrition.FoodAnalysisResult;
import com.gymcore.app.nutrition.FoodCatalogItem;
import com.gymcore.app.nutrition.FoodCategory;
import com.gymcore.app.nutrition.FoodPhotoAnalyzer;
import com.gymcore.app.nutrition.OfflineFoodMatcher;
import com.gymcore.app.ui.view.MacroRingView;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class FoodScanBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_IMAGE_URI = "arg_image_uri";
    private static final String ARG_DATE_EPOCH = "arg_date_epoch";

    private Uri imageUri;
    private long targetDateEpoch;
    private String selectedMealGroupKey = defaultMealTypeForCurrentHour().name();
    private MealTag selectedMealTag = MealTag.NONE;
    private List<MealGroupEntity> mealGroups = new ArrayList<>();

    private final FoodPhotoAnalyzer analyzer = new FoodPhotoAnalyzer();
    private NutritionViewModel nutritionViewModel;
    private List<FoodCatalogItem> fullCatalog = new ArrayList<>();
    private List<FoodCatalogItem> currentTopMatches = new ArrayList<>();

    private String baseFoodName = "";
    private FoodCategory activeCategory = FoodCategory.MEAL;
    private int baseServingGrams = 200;
    private double baseCalories = 0.0;
    private double baseProtein = 0.0;
    private double baseCarbs = 0.0;
    private double baseFat = 0.0;
    private float currentMultiplier = 1.0f;
    private String selectedTopMatchId = null;
    private boolean userManuallyEditedOrSelected = false;
    private boolean updatingFieldsProgrammatically = false;

    private View layoutLoading;
    private View layoutError;
    private View layoutResult;
    private ImageView ivScanReticleOverlay;
    private TextView tvScanModeBadge;
    private TextView tvErrorMessage;
    private MacroRingView macroRingScan;
    private ImageView ivScanCategoryIcon;
    private TextView tvScanCategoryLabel;
    private TextView tvScanProteinLegend;
    private TextView tvScanCarbsLegend;
    private TextView tvScanFatLegend;
    private TextView tvTopMatchesHeader;
    private ChipGroup chipGroupTopMatches;
    private EditText etFoodCatalogSearch;
    private TextView tvUncertainBanner;
    private LinearLayout layoutSearchResults;
    private TextView tvPortionDescription;
    private MaterialButton btnPortionSmall;
    private MaterialButton btnPortionNormal;
    private MaterialButton btnPortionLarge;
    private Slider sliderPortion;
    private View cardDetectedItems;
    private LinearLayout layoutDetectedItems;
    private MaterialButton btnScanPickDate;
    private MaterialButton btnScanPickTime;
    private LinearLayout layoutMealTypePills;
    private LinearLayout layoutScanMealTags;
    private EditText etFoodName;
    private EditText etCalories;
    private EditText etProtein;
    private EditText etCarbs;
    private EditText etFat;

    public static FoodScanBottomSheet newInstance(@NonNull Uri photoUri, long dateEpochMillis) {
        FoodScanBottomSheet sheet = new FoodScanBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_IMAGE_URI, photoUri.toString());
        args.putLong(ARG_DATE_EPOCH, dateEpochMillis);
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
        return inflater.inflate(R.layout.bottom_sheet_food_scan, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);

        Bundle args = getArguments();
        if (args == null || args.getString(ARG_IMAGE_URI) == null) {
            dismiss();
            return;
        }
        imageUri = Uri.parse(args.getString(ARG_IMAGE_URI));
        long initialDay = args.getLong(ARG_DATE_EPOCH, System.currentTimeMillis());
        targetDateEpoch = DateTimeFormatHelper.mergeDayWithCurrentTime(initialDay);

        nutritionViewModel = getParentFragment() != null
                ? new ViewModelProvider(requireParentFragment()).get(NutritionViewModel.class)
                : new ViewModelProvider(requireActivity()).get(NutritionViewModel.class);

        fullCatalog = OfflineFoodMatcher.loadCatalog(context);

        ImageView ivPreview = view.findViewById(R.id.ivFoodPhotoPreview);
        ivScanReticleOverlay = view.findViewById(R.id.ivScanReticleOverlay);
        tvScanModeBadge = view.findViewById(R.id.tvScanModeBadge);
        layoutLoading = view.findViewById(R.id.layoutScanLoading);
        layoutError = view.findViewById(R.id.layoutScanError);
        layoutResult = view.findViewById(R.id.layoutScanResult);
        tvErrorMessage = view.findViewById(R.id.tvScanErrorMessage);
        Button btnRetry = view.findViewById(R.id.btnRetryScan);
        macroRingScan = view.findViewById(R.id.macroRingScan);
        ivScanCategoryIcon = view.findViewById(R.id.ivScanCategoryIcon);
        tvScanCategoryLabel = view.findViewById(R.id.tvScanCategoryLabel);
        tvScanProteinLegend = view.findViewById(R.id.tvScanProteinLegend);
        tvScanCarbsLegend = view.findViewById(R.id.tvScanCarbsLegend);
        tvScanFatLegend = view.findViewById(R.id.tvScanFatLegend);
        tvTopMatchesHeader = view.findViewById(R.id.tvTopMatchesHeader);
        chipGroupTopMatches = view.findViewById(R.id.chipGroupTopMatches);
        etFoodCatalogSearch = view.findViewById(R.id.etFoodCatalogSearch);
        tvUncertainBanner = view.findViewById(R.id.tvUncertainBanner);
        layoutSearchResults = view.findViewById(R.id.layoutSearchResults);
        tvPortionDescription = view.findViewById(R.id.tvPortionDescription);
        btnPortionSmall = view.findViewById(R.id.btnPortionSmall);
        btnPortionNormal = view.findViewById(R.id.btnPortionNormal);
        btnPortionLarge = view.findViewById(R.id.btnPortionLarge);
        sliderPortion = view.findViewById(R.id.sliderPortion);
        cardDetectedItems = view.findViewById(R.id.cardDetectedItems);
        layoutDetectedItems = view.findViewById(R.id.layoutDetectedItems);
        btnScanPickDate = view.findViewById(R.id.btnScanPickDate);
        btnScanPickTime = view.findViewById(R.id.btnScanPickTime);
        layoutMealTypePills = view.findViewById(R.id.layoutMealTypePills);
        layoutScanMealTags = view.findViewById(R.id.layoutScanMealTags);
        etFoodName = view.findViewById(R.id.etScanFoodName);
        etCalories = view.findViewById(R.id.etScanCalories);
        etProtein = view.findViewById(R.id.etScanProtein);
        etCarbs = view.findViewById(R.id.etScanCarbs);
        etFat = view.findViewById(R.id.etScanFat);
        Button btnSaveMeal = view.findViewById(R.id.btnSaveScannedMeal);

        Glide.with(this)
                .load(imageUri)
                .transform(new CenterCrop(), new RoundedCorners(dp(12)))
                .into(ivPreview);

        UiHelper.attachPressAnimation(btnRetry, btnSaveMeal,
                btnPortionSmall, btnPortionNormal, btnPortionLarge,
                btnScanPickDate, btnScanPickTime);

        btnRetry.setOnClickListener(v -> startAnalysis());
        btnSaveMeal.setOnClickListener(v -> saveMeal());

        btnScanPickDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                context, targetDateEpoch, updated -> {
                    targetDateEpoch = updated;
                    renderDateTimeButtons();
                }));
        btnScanPickTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                context, targetDateEpoch, updated -> {
                    targetDateEpoch = updated;
                    renderDateTimeButtons();
                }));

        nutritionViewModel.getMealGroups().observe(getViewLifecycleOwner(), groups -> {
            mealGroups = groups == null ? new ArrayList<>() : groups;
            ensureValidSelectedMealGroup();
            renderMealTypePills();
        });

        setupPortionControls();
        setupOfflineCatalogSearch();
        setupManualMacroWatchers();
        renderDateTimeButtons();
        renderMealTypePills();
        renderMealTagPills();
        startAnalysis();
    }

    private void ensureValidSelectedMealGroup() {
        if (mealGroups.isEmpty()) {
            return;
        }
        for (MealGroupEntity group : mealGroups) {
            if (group.uuid.equals(selectedMealGroupKey)) {
                return;
            }
        }
        selectedMealGroupKey = mealGroups.get(0).uuid;
    }

    private void renderDateTimeButtons() {
        if (!isAdded()) return;
        btnScanPickDate.setText(DateTimeFormatHelper.formatDateOnly(targetDateEpoch));
        btnScanPickTime.setText(DateTimeFormatHelper.formatTimeOnly(targetDateEpoch));
    }

    private void setupPortionControls() {
        btnPortionSmall.setOnClickListener(v -> applyPortionMultiplier(0.5f, true));
        btnPortionNormal.setOnClickListener(v -> applyPortionMultiplier(1.0f, true));
        btnPortionLarge.setOnClickListener(v -> applyPortionMultiplier(1.5f, true));

        sliderPortion.setLabelFormatter(value -> String.format(Locale.US, "%.1fx", value));
        sliderPortion.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                HapticFeedbackHelper.timerAdjusted(requireContext());
                applyPortionMultiplier(value, false);
            }
        });
        updatePortionChipStyles();
    }

    private void setupOfflineCatalogSearch() {
        etFoodCatalogSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderSearchResults(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void setupManualMacroWatchers() {
        TextWatcher liveRingWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (updatingFieldsProgrammatically) {
                    return;
                }
                userManuallyEditedOrSelected = true;
                double cal = parseDoubleSafe(etCalories.getText().toString(), 0.0);
                double pro = parseDoubleSafe(etProtein.getText().toString(), 0.0);
                double carb = parseDoubleSafe(etCarbs.getText().toString(), 0.0);
                double fat = parseDoubleSafe(etFat.getText().toString(), 0.0);
                updateMacroRingVisual(pro, carb, fat, cal, false);
            }
        };
        etCalories.addTextChangedListener(liveRingWatcher);
        etProtein.addTextChangedListener(liveRingWatcher);
        etCarbs.addTextChangedListener(liveRingWatcher);
        etFat.addTextChangedListener(liveRingWatcher);
    }

    private void startAnalysis() {
        if (!isAdded()) {
            return;
        }
        Context context = requireContext();
        userManuallyEditedOrSelected = false;
        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        tvScanModeBadge.setText(R.string.food_scan_badge_offline);
        startReticleAnimation();

        boolean english = LocaleHelper.isEnglish(context);
        analyzer.analyzePhoto(context, imageUri, english, new FoodPhotoAnalyzer.Callback() {
            @Override
            public void onSuccess(@NonNull FoodAnalysisResult result) {
                if (!isAdded()) {
                    return;
                }
                stopReticleAnimation();
                bindResult(result, false);
            }

            @Override
            public void onCloudEnriched(@NonNull FoodAnalysisResult enrichedResult) {
                if (!isAdded() || userManuallyEditedOrSelected) {
                    return;
                }
                tvScanModeBadge.setText(R.string.food_scan_badge_enhanced);
                bindResult(enrichedResult, true);
            }

            @Override
            public void onError(@NonNull FoodAnalysisResult.FoodAnalysisException error) {
                if (!isAdded()) {
                    return;
                }
                stopReticleAnimation();
                bindError(error);
            }
        });
    }

    private void startReticleAnimation() {
        ivScanReticleOverlay.setVisibility(View.VISIBLE);
        ivScanReticleOverlay.setAlpha(1f);
        Drawable drawable = ivScanReticleOverlay.getDrawable();
        if (drawable instanceof Animatable) {
            ((Animatable) drawable).start();
        }
    }

    private void stopReticleAnimation() {
        Drawable drawable = ivScanReticleOverlay.getDrawable();
        if (drawable instanceof Animatable) {
            ((Animatable) drawable).stop();
        }
        ivScanReticleOverlay.animate()
                .alpha(0f)
                .setDuration(240L)
                .withEndAction(() -> {
                    if (ivScanReticleOverlay != null) {
                        ivScanReticleOverlay.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void bindResult(@NonNull FoodAnalysisResult result, boolean isCloudUpdate) {
        layoutLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
        layoutResult.setVisibility(View.VISIBLE);

        currentTopMatches = new ArrayList<>(result.topMatches);
        if (result.isUncertain) {
            // Sin coincidencia confiable: no se preselecciona ningún platillo ni se inventan macros
            selectedTopMatchId = null;
        } else if (!currentTopMatches.isEmpty() && !isCloudUpdate) {
            selectedTopMatchId = currentTopMatches.get(0).id;
        } else if (isCloudUpdate) {
            selectedTopMatchId = null;
        }

        baseFoodName = result.foodName;
        activeCategory = result.category == null ? FoodCategory.MEAL : result.category;
        baseServingGrams = Math.max(1, result.baseServingGrams);
        baseCalories = Math.max(0, result.calories);
        baseProtein = Math.max(0.0, result.proteinGrams);
        baseCarbs = Math.max(0.0, result.carbsGrams);
        baseFat = Math.max(0.0, result.fatGrams);
        currentMultiplier = 1.0f;

        renderCategoryHeader();
        renderTopMatchChips();
        renderDetectedItemsBreakdown(result.detectedItems, isCloudUpdate);
        applyPortionMultiplier(1.0f, true);
        showUncertainState(result.isUncertain);
    }

    private void showUncertainState(boolean uncertain) {
        if (tvUncertainBanner == null) {
            return;
        }
        tvUncertainBanner.setVisibility(uncertain ? View.VISIBLE : View.GONE);
        if (uncertain && etFoodCatalogSearch != null) {
            etFoodCatalogSearch.post(() -> {
                if (!isAdded() || etFoodCatalogSearch == null) {
                    return;
                }
                etFoodCatalogSearch.requestFocus();
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) requireContext()
                                .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etFoodCatalogSearch,
                            android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void selectCatalogItem(@NonNull FoodCatalogItem item) {
        if (!isAdded()) {
            return;
        }
        showUncertainState(false);
        boolean english = LocaleHelper.isEnglish(requireContext());
        userManuallyEditedOrSelected = true;
        selectedTopMatchId = item.id;
        baseFoodName = item.getLocalizedName(english);
        activeCategory = item.category;
        baseServingGrams = item.servingGrams;
        baseCalories = item.calories;
        baseProtein = item.proteinGrams;
        baseCarbs = item.carbsGrams;
        baseFat = item.fatGrams;

        cardDetectedItems.setVisibility(View.GONE);
        renderCategoryHeader();
        renderTopMatchChips();
        applyPortionMultiplier(1.0f, true);
    }

    private void applyPortionMultiplier(float multiplier, boolean syncSlider) {
        float clamped = Math.max(0.5f, Math.min(3.0f, Math.round(multiplier * 2f) / 2f));
        currentMultiplier = clamped;

        if (syncSlider && sliderPortion != null) {
            sliderPortion.setValue(clamped);
        }
        updatePortionChipStyles();

        int scaledGrams = Math.max(1, Math.round(baseServingGrams * clamped));
        int scaledCalories = Math.max(0, (int) Math.round(baseCalories * clamped));
        double scaledProtein = roundOneDecimal(baseProtein * clamped);
        double scaledCarbs = roundOneDecimal(baseCarbs * clamped);
        double scaledFat = roundOneDecimal(baseFat * clamped);

        tvPortionDescription.setText(getString(
                R.string.food_scan_portion_multiplier_format,
                String.format(Locale.US, "%.1fx", clamped),
                scaledGrams));

        updatingFieldsProgrammatically = true;
        etFoodName.setText(baseFoodName);
        etCalories.setText(String.valueOf(scaledCalories));
        etProtein.setText(formatMacro(scaledProtein));
        etCarbs.setText(formatMacro(scaledCarbs));
        etFat.setText(formatMacro(scaledFat));
        updatingFieldsProgrammatically = false;

        updateMacroRingVisual(scaledProtein, scaledCarbs, scaledFat, scaledCalories, true);
    }

    private void updateMacroRingVisual(double protein, double carbs, double fat,
                                       double calories, boolean animate) {
        if (!isAdded() || macroRingScan == null) {
            return;
        }
        macroRingScan.setMacros(protein, carbs, fat, calories, animate);
        MacroRingView.MacroPercentages pct = MacroRingView.computePercentages(protein, carbs, fat);
        tvScanProteinLegend.setText(getString(R.string.macro_ring_legend_format,
                getString(R.string.nutrition_protein), pct.proteinPercent, formatMacro(protein)));
        tvScanCarbsLegend.setText(getString(R.string.macro_ring_legend_format,
                getString(R.string.nutrition_carbs), pct.carbsPercent, formatMacro(carbs)));
        tvScanFatLegend.setText(getString(R.string.macro_ring_legend_format,
                getString(R.string.nutrition_fat), pct.fatPercent, formatMacro(fat)));
    }

    private void renderCategoryHeader() {
        if (!isAdded()) {
            return;
        }
        Context context = requireContext();
        int accent = ContextCompat.getColor(context, activeCategory.getAccentColorRes());
        Drawable rawIcon = ContextCompat.getDrawable(context, activeCategory.getIconRes());
        if (rawIcon != null) {
            Drawable wrapped = DrawableCompat.wrap(rawIcon.mutate());
            DrawableCompat.setTint(wrapped, accent);
            ivScanCategoryIcon.setImageDrawable(wrapped);
        }
        tvScanCategoryLabel.setText(activeCategory.getLabelRes());
    }

    /**
     * Renders the top 5 visual candidates as fast one-tap selectable Chips.
     */
    private void renderTopMatchChips() {
        if (!isAdded() || chipGroupTopMatches == null) {
            return;
        }
        Context context = requireContext();
        boolean english = LocaleHelper.isEnglish(context);
        chipGroupTopMatches.removeAllViews();

        if (currentTopMatches.isEmpty()) {
            tvTopMatchesHeader.setVisibility(View.GONE);
            chipGroupTopMatches.setVisibility(View.GONE);
            return;
        }

        tvTopMatchesHeader.setVisibility(View.VISIBLE);
        chipGroupTopMatches.setVisibility(View.VISIBLE);

        int accentNutrition = ContextCompat.getColor(context, R.color.accent_nutrition);
        int bgSelected = ColorUtils.setAlphaComponent(accentNutrition, 32);
        int bgUnselected = ContextCompat.getColor(context, R.color.btn_secondary_bg);
        int strokeUnselected = ContextCompat.getColor(context, R.color.btn_secondary_stroke);
        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);

        int maxChips = Math.min(OfflineFoodMatcher.DEFAULT_TOP_CANDIDATES, currentTopMatches.size());
        for (int i = 0; i < maxChips; i++) {
            final FoodCatalogItem item = currentTopMatches.get(i);
            boolean selected = item.id.equals(selectedTopMatchId);

            Chip chip = new Chip(context);
            chip.setText(item.getLocalizedName(english) + " · " + item.calories + " kcal");
            chip.setCheckable(true);
            chip.setChecked(selected);
            chip.setCheckedIconVisible(false);
            chip.setAllCaps(false);
            chip.setTextSize(12f);
            chip.setChipCornerRadius(dp(12));
            chip.setChipStrokeWidth(dp(selected ? 2 : 1));
            chip.setChipStrokeColor(ColorStateList.valueOf(selected ? accentNutrition : strokeUnselected));
            chip.setChipBackgroundColor(ColorStateList.valueOf(selected ? bgSelected : bgUnselected));
            chip.setTextColor(selected ? accentNutrition : textPrimary);
            chip.setTypeface(chip.getTypeface(), selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.setEnsureMinTouchTargetSize(false);

            chip.setOnClickListener(v -> {
                HapticFeedbackHelper.timerAdjusted(context);
                selectCatalogItem(item);
            });
            chipGroupTopMatches.addView(chip);
        }
    }

    private void renderSearchResults(@NonNull String query) {
        if (!isAdded() || layoutSearchResults == null) {
            return;
        }
        String clean = query.trim();
        layoutSearchResults.removeAllViews();
        if (clean.isEmpty()) {
            layoutSearchResults.setVisibility(View.GONE);
            return;
        }

        Context context = requireContext();
        boolean english = LocaleHelper.isEnglish(context);
        List<FoodCatalogItem> matches = OfflineFoodMatcher.searchByText(fullCatalog, clean, english, 6);
        if (matches.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(R.string.food_scan_search_empty);
            empty.setTextColor(ContextCompat.getColor(context, R.color.text_muted));
            empty.setTextSize(12.5f);
            empty.setPadding(dp(10), dp(8), dp(10), dp(8));
            layoutSearchResults.addView(empty);
            layoutSearchResults.setVisibility(View.VISIBLE);
            return;
        }

        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int textSecondary = ContextCompat.getColor(context, R.color.text_secondary);
        int accent = ContextCompat.getColor(context, R.color.accent_nutrition);

        for (int i = 0; i < matches.size(); i++) {
            final FoodCatalogItem item = matches.get(i);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));

            ImageView icon = new ImageView(context);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(18), dp(18));
            iconParams.setMargins(0, 0, dp(10), 0);
            icon.setLayoutParams(iconParams);
            Drawable rawIcon = ContextCompat.getDrawable(context, item.category.getIconRes());
            if (rawIcon != null) {
                Drawable wrapped = DrawableCompat.wrap(rawIcon.mutate());
                DrawableCompat.setTint(wrapped,
                        ContextCompat.getColor(context, item.category.getAccentColorRes()));
                icon.setImageDrawable(wrapped);
            }

            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvTitle = new TextView(context);
            tvTitle.setText(item.getLocalizedName(english));
            tvTitle.setTextColor(textPrimary);
            tvTitle.setTextSize(13f);
            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);

            TextView tvDetail = new TextView(context);
            tvDetail.setText(getString(R.string.nutrition_meal_details,
                    (double) item.calories, item.proteinGrams, item.carbsGrams, item.fatGrams));
            tvDetail.setTextColor(textSecondary);
            tvDetail.setTextSize(11f);

            col.addView(tvTitle);
            col.addView(tvDetail);

            TextView tvAdd = new TextView(context);
            tvAdd.setText(R.string.food_scan_search_pick);
            tvAdd.setTextColor(accent);
            tvAdd.setTextSize(11.5f);
            tvAdd.setTypeface(tvAdd.getTypeface(), Typeface.BOLD);

            row.addView(icon);
            row.addView(col);
            row.addView(tvAdd);

            row.setOnClickListener(v -> {
                HapticFeedbackHelper.timerAdjusted(context);
                selectCatalogItem(item);
                etFoodCatalogSearch.setText("");
                layoutSearchResults.setVisibility(View.GONE);
            });
            layoutSearchResults.addView(row);
        }
        layoutSearchResults.setVisibility(View.VISIBLE);
    }

    private void renderDetectedItemsBreakdown(List<FoodAnalysisResult.DetectedItem> items,
                                              boolean isCloudMultiItem) {
        if (!isAdded() || layoutDetectedItems == null) {
            return;
        }
        Context context = requireContext();
        layoutDetectedItems.removeAllViews();
        if (!isCloudMultiItem || items == null || items.size() <= 1) {
            cardDetectedItems.setVisibility(View.GONE);
            return;
        }

        cardDetectedItems.setVisibility(View.VISIBLE);
        for (int i = 0; i < items.size(); i++) {
            FoodAnalysisResult.DetectedItem item = items.get(i);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(4), 0, i == items.size() - 1 ? 0 : dp(6));

            TextView tvName = new TextView(context);
            String title = item.portion.isEmpty()
                    ? "• " + item.name
                    : "• " + item.name + " (" + item.portion + ")";
            tvName.setText(title);
            tvName.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvName.setTextSize(13f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);

            TextView tvMacros = new TextView(context);
            tvMacros.setText(getString(R.string.nutrition_meal_details,
                    (double) item.calories, item.proteinGrams, item.carbsGrams, item.fatGrams));
            tvMacros.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvMacros.setTextSize(11.5f);

            row.addView(tvName);
            row.addView(tvMacros);
            layoutDetectedItems.addView(row);
        }
    }

    private void updatePortionChipStyles() {
        if (!isAdded() || btnPortionSmall == null) {
            return;
        }
        stylePortionChip(btnPortionSmall, Math.abs(currentMultiplier - 0.5f) < 0.05f);
        stylePortionChip(btnPortionNormal, Math.abs(currentMultiplier - 1.0f) < 0.05f);
        stylePortionChip(btnPortionLarge, Math.abs(currentMultiplier - 1.5f) < 0.05f);
    }

    private void stylePortionChip(MaterialButton chip, boolean active) {
        Context context = requireContext();
        if (active) {
            chip.setTypeface(chip.getTypeface(), Typeface.BOLD);
            chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_nutrition));
            chip.setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition));
            chip.setStrokeWidth(0);
        } else {
            chip.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
            chip.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
            chip.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
            chip.setStrokeColorResource(R.color.btn_secondary_stroke);
            chip.setStrokeWidth(dp(1));
        }
    }

    private void bindError(@NonNull FoodAnalysisResult.FoodAnalysisException error) {
        layoutLoading.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        layoutError.setVisibility(View.VISIBLE);

        int messageRes = error.errorType == FoodAnalysisResult.ErrorType.IMAGE_ERROR
                ? R.string.food_scan_error_image
                : R.string.food_scan_error_generic;
        tvErrorMessage.setText(messageRes);
    }

    private void renderMealTypePills() {
        if (!isAdded() || layoutMealTypePills == null) {
            return;
        }
        Context context = requireContext();
        layoutMealTypePills.removeAllViews();

        if (!mealGroups.isEmpty()) {
            for (int i = 0; i < mealGroups.size(); i++) {
                final MealGroupEntity group = mealGroups.get(i);
                boolean active = group.uuid.equals(selectedMealGroupKey);
                addOptionPill(layoutMealTypePills, group.getLocalizedDisplayName(context), active, v -> {
                    selectedMealGroupKey = group.uuid;
                    renderMealTypePills();
                });
            }
        } else {
            for (MealType type : MealType.values()) {
                boolean active = type.name().equals(selectedMealGroupKey);
                addOptionPill(layoutMealTypePills, getString(type.getLabelRes()), active, v -> {
                    selectedMealGroupKey = type.name();
                    renderMealTypePills();
                });
            }
        }
    }

    private void renderMealTagPills() {
        if (!isAdded() || layoutScanMealTags == null) {
            return;
        }
        layoutScanMealTags.removeAllViews();
        for (MealTag tag : MealTag.selectableTags()) {
            boolean active = tag == selectedMealTag;
            addOptionPill(layoutScanMealTags, getString(tag.getLabelRes()), active, v -> {
                selectedMealTag = (selectedMealTag == tag) ? MealTag.NONE : tag;
                renderMealTagPills();
            });
        }
    }

    private void addOptionPill(LinearLayout container, String label, boolean active,
                               View.OnClickListener listener) {
        Context context = requireContext();
        MaterialButton pill = new MaterialButton(context);
        pill.setAllCaps(false);
        pill.setText(label);
        pill.setTextSize(12f);
        pill.setSingleLine(true);
        pill.setInsetTop(0);
        pill.setInsetBottom(0);
        pill.setMinWidth(0);
        pill.setMinHeight(0);
        pill.setPadding(dp(12), 0, dp(12), 0);
        pill.setCornerRadius(dp(10));
        stylePortionChip(pill, active);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        params.setMargins(0, 0, dp(6), 0);
        pill.setLayoutParams(params);
        UiHelper.attachPressAnimation(pill);
        pill.setOnClickListener(listener);
        container.addView(pill);
    }

    private void saveMeal() {
        Context context = requireContext();
        try {
            String foodName = etFoodName.getText().toString().trim();
            if (foodName.isEmpty()) {
                throw new IllegalArgumentException(getString(R.string.nutrition_error_food_required));
            }
            double cal = readNonNegative(etCalories, getString(R.string.nutrition_calories));
            double pro = readNonNegative(etProtein, getString(R.string.nutrition_protein));
            double carb = readNonNegative(etCarbs, getString(R.string.nutrition_carbs));
            double fat = readNonNegative(etFat, getString(R.string.nutrition_fat));

            nutritionViewModel.addMeal(
                    selectedMealGroupKey, foodName, cal, pro, carb, fat,
                    targetDateEpoch, selectedMealTag.getStorageKey());
            nutritionViewModel.setSelectedDate(targetDateEpoch);
            HapticFeedbackHelper.setCompleted(context);
            UiHelper.vibrateSuccess(context);
            UiHelper.showToast(context, getString(R.string.food_scan_saved_toast, foodName));
            dismiss();
        } catch (IllegalArgumentException exception) {
            UiHelper.showToast(context, exception.getMessage());
        }
    }

    private double readNonNegative(EditText field, String label) {
        String raw = field.getText().toString().trim().replace(',', '.');
        try {
            double value = Double.parseDouble(raw);
            if (!Double.isFinite(value)) {
                throw new NumberFormatException();
            }
            if (value < 0) {
                throw new IllegalArgumentException(getString(R.string.nutrition_error_non_negative, label));
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(getString(R.string.nutrition_error_invalid_number, label));
        }
    }

    private static double parseDoubleSafe(String raw, double fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            double parsed = Double.parseDouble(raw.trim().replace(',', '.'));
            return Double.isFinite(parsed) && parsed >= 0.0 ? parsed : fallback;
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static double roundOneDecimal(double value) {
        return Math.round(Math.max(0.0, value) * 10.0) / 10.0;
    }

    private static String formatMacro(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.05) {
            return String.valueOf((int) Math.round(value));
        }
        return String.format(Locale.US, "%.1f", value);
    }

    private static MealType defaultMealTypeForCurrentHour() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour < 11) {
            return MealType.DESAYUNO;
        }
        if (hour < 16) {
            return MealType.COMIDA;
        }
        if (hour < 19) {
            return MealType.SNACK;
        }
        return MealType.CENA;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
