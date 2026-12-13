package com.gymcore.app.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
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
import com.gymcore.app.nutrition.FoodCatalogResolver;
import com.gymcore.app.nutrition.FoodCategory;
import com.gymcore.app.nutrition.FoodPhotoAnalyzer;
import com.gymcore.app.nutrition.FoodVisionEngine;
import com.gymcore.app.nutrition.FoodVisionJsonValidator;
import com.gymcore.app.nutrition.OfflineFoodMatcher;
import com.gymcore.app.ui.view.MacroRingView;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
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
    private final List<FoodAnalysisResult.ResolvedFoodItem> editableItems = new ArrayList<>();

    private FoodVisionEngine.EngineType lastEngineType = FoodVisionEngine.EngineType.LABELING_HSV;
    private FoodCategory activeCategory = FoodCategory.MEAL;
    private int baseServingGrams = 200;
    private double baseCalories = 0.0;
    private double baseProtein = 0.0;
    private double baseCarbs = 0.0;
    private double baseFat = 0.0;
    private String baseFoodName = "";
    private float currentMultiplier = 1.0f;
    private String selectedTopMatchId = null;
    private int replacingItemIndex = -1;
    private boolean userManuallyEditedSummary = false;
    private boolean updatingFieldsProgrammatically = false;
    private boolean hasCompletedResult = false;
    private boolean cancelledWhileLoading = false;
    private boolean nanoDownloadInProgress = false;
    private long nanoDownloadTotalBytes = 0L;

    private View layoutLoading;
    private View layoutError;
    private View layoutResult;
    private ImageView ivScanReticleOverlay;
    private TextView tvScanModeBadge;
    private TextView tvErrorMessage;
    private View cardNanoDownloadBanner;
    private TextView tvNanoBannerTitle;
    private TextView tvNanoBannerDesc;
    private ProgressBar pbNanoDownload;
    private TextView tvNanoDownloadProgress;
    private MaterialButton btnNanoBannerAction;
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
    private View cardPortionSlider;
    private TextView tvPortionDescription;
    private MaterialButton btnPortionSmall;
    private MaterialButton btnPortionNormal;
    private MaterialButton btnPortionLarge;
    private Slider sliderPortion;
    private View cardDetectedItems;
    private TextView tvDetectedItemsHeader;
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
        cardNanoDownloadBanner = view.findViewById(R.id.cardNanoDownloadBanner);
        tvNanoBannerTitle = view.findViewById(R.id.tvNanoBannerTitle);
        tvNanoBannerDesc = view.findViewById(R.id.tvNanoBannerDesc);
        pbNanoDownload = view.findViewById(R.id.pbNanoDownload);
        tvNanoDownloadProgress = view.findViewById(R.id.tvNanoDownloadProgress);
        btnNanoBannerAction = view.findViewById(R.id.btnNanoBannerAction);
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
        cardPortionSlider = view.findViewById(R.id.cardPortionSlider);
        tvPortionDescription = view.findViewById(R.id.tvPortionDescription);
        btnPortionSmall = view.findViewById(R.id.btnPortionSmall);
        btnPortionNormal = view.findViewById(R.id.btnPortionNormal);
        btnPortionLarge = view.findViewById(R.id.btnPortionLarge);
        sliderPortion = view.findViewById(R.id.sliderPortion);
        cardDetectedItems = view.findViewById(R.id.cardDetectedItems);
        tvDetectedItemsHeader = view.findViewById(R.id.tvDetectedItemsHeader);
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

        UiHelper.attachPressAnimation(btnRetry, btnSaveMeal, btnNanoBannerAction,
                btnPortionSmall, btnPortionNormal, btnPortionLarge,
                btnScanPickDate, btnScanPickTime);

        btnRetry.setOnClickListener(v -> {
            if (!analyzer.isBusy()) {
                startAnalysis();
            }
        });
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

    @Override
    public void onStart() {
        super.onStart();
        analyzer.setForegroundActive(true);
        if (cancelledWhileLoading && !hasCompletedResult && isViewAlive()) {
            cancelledWhileLoading = false;
            startAnalysis();
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        analyzer.setForegroundActive(false);
        if (analyzer.isBusy()) {
            cancelledWhileLoading = true;
            analyzer.cancelActiveAnalysis();
        }
    }

    @Override
    public void onDestroyView() {
        analyzer.cancelActiveAnalysis();
        layoutLoading = null;
        layoutError = null;
        layoutResult = null;
        ivScanReticleOverlay = null;
        tvScanModeBadge = null;
        tvErrorMessage = null;
        cardNanoDownloadBanner = null;
        tvNanoBannerTitle = null;
        tvNanoBannerDesc = null;
        pbNanoDownload = null;
        tvNanoDownloadProgress = null;
        btnNanoBannerAction = null;
        macroRingScan = null;
        ivScanCategoryIcon = null;
        tvScanCategoryLabel = null;
        tvScanProteinLegend = null;
        tvScanCarbsLegend = null;
        tvScanFatLegend = null;
        tvTopMatchesHeader = null;
        chipGroupTopMatches = null;
        etFoodCatalogSearch = null;
        tvUncertainBanner = null;
        layoutSearchResults = null;
        cardPortionSlider = null;
        tvPortionDescription = null;
        btnPortionSmall = null;
        btnPortionNormal = null;
        btnPortionLarge = null;
        sliderPortion = null;
        cardDetectedItems = null;
        tvDetectedItemsHeader = null;
        layoutDetectedItems = null;
        btnScanPickDate = null;
        btnScanPickTime = null;
        layoutMealTypePills = null;
        layoutScanMealTags = null;
        etFoodName = null;
        etCalories = null;
        etProtein = null;
        etCarbs = null;
        etFat = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        analyzer.close();
        super.onDestroy();
    }

    private boolean isViewAlive() {
        return isAdded() && getView() != null && layoutResult != null;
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
        if (!isViewAlive()) return;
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
                if (updatingFieldsProgrammatically || !isViewAlive()) {
                    return;
                }
                userManuallyEditedSummary = true;
                double cal = parseDoubleSafe(etCalories.getText().toString(), 0.0);
                double pro = parseDoubleSafe(etProtein.getText().toString(), 0.0);
                double carb = parseDoubleSafe(etCarbs.getText().toString(), 0.0);
                double fat = parseDoubleSafe(etFat.getText().toString(), 0.0);
                updateMacroRingVisual(pro, carb, fat, cal, false);
            }
        };
        etFoodName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!updatingFieldsProgrammatically) {
                    userManuallyEditedSummary = true;
                }
            }
        });
        etCalories.addTextChangedListener(liveRingWatcher);
        etProtein.addTextChangedListener(liveRingWatcher);
        etCarbs.addTextChangedListener(liveRingWatcher);
        etFat.addTextChangedListener(liveRingWatcher);
    }

    private void startAnalysis() {
        if (!isViewAlive() || analyzer.isBusy()) {
            return;
        }
        Context context = requireContext();
        hasCompletedResult = false;
        cancelledWhileLoading = false;
        userManuallyEditedSummary = false;
        replacingItemIndex = -1;
        etFoodCatalogSearch.setHint(R.string.food_scan_search_hint);

        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        tvScanModeBadge.setText(R.string.food_scan_engine_checking);
        startReticleAnimation();

        boolean english = LocaleHelper.isEnglish(context);
        analyzer.analyzePhoto(context, imageUri, english, new FoodPhotoAnalyzer.Callback() {
            @Override
            public void onSuccess(@NonNull FoodAnalysisResult result) {
                if (!isViewAlive()) {
                    return;
                }
                hasCompletedResult = true;
                stopReticleAnimation();
                bindResult(result);
            }

            @Override
            public void onError(@NonNull FoodAnalysisResult.FoodAnalysisException error) {
                if (!isViewAlive()) {
                    return;
                }
                hasCompletedResult = true;
                stopReticleAnimation();
                bindError(error);
            }
        });
    }

    private void startReticleAnimation() {
        if (ivScanReticleOverlay == null) {
            return;
        }
        ivScanReticleOverlay.setVisibility(View.VISIBLE);
        ivScanReticleOverlay.setAlpha(1f);
        Drawable drawable = ivScanReticleOverlay.getDrawable();
        if (drawable instanceof Animatable) {
            ((Animatable) drawable).start();
        }
    }

    private void stopReticleAnimation() {
        if (ivScanReticleOverlay == null) {
            return;
        }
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

    private void bindResult(@NonNull FoodAnalysisResult result) {
        layoutLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
        layoutResult.setVisibility(View.VISIBLE);

        lastEngineType = result.engineType;
        renderEngineBadge(result.engineType);
        renderNanoAvailabilityBanner(result.nanoAvailability);

        currentTopMatches = new ArrayList<>(result.topMatches);
        editableItems.clear();
        if (!result.isUncertain && !result.resolvedItems.isEmpty()) {
            int cap = Math.min(FoodVisionJsonValidator.MAX_ITEMS, result.resolvedItems.size());
            for (int i = 0; i < cap; i++) {
                editableItems.add(result.resolvedItems.get(i));
            }
        }

        if (result.isUncertain) {
            selectedTopMatchId = null;
            baseFoodName = "";
            activeCategory = FoodCategory.MEAL;
            baseServingGrams = 100;
            baseCalories = 0.0;
            baseProtein = 0.0;
            baseCarbs = 0.0;
            baseFat = 0.0;
            currentMultiplier = 1.0f;

            cardDetectedItems.setVisibility(View.GONE);
            cardPortionSlider.setVisibility(View.GONE);
            renderCategoryHeader();
            renderTopMatchChips();
            writeSummaryFields("", 0, 0.0, 0.0, 0.0, true);
            showUncertainState(true);
            return;
        }

        showUncertainState(false);
        syncUiFromEditableItems(true);
    }

    private void renderEngineBadge(@NonNull FoodVisionEngine.EngineType engineType) {
        if (!isViewAlive()) {
            return;
        }
        if (engineType == FoodVisionEngine.EngineType.GEMINI_NANO) {
            tvScanModeBadge.setText(R.string.food_scan_engine_nano);
        } else {
            tvScanModeBadge.setText(R.string.food_scan_engine_labeling);
        }
    }

    private void renderNanoAvailabilityBanner(@NonNull FoodVisionEngine.Availability availability) {
        if (!isViewAlive() || cardNanoDownloadBanner == null) {
            return;
        }
        if (nanoDownloadInProgress) {
            cardNanoDownloadBanner.setVisibility(View.VISIBLE);
            return;
        }
        if (availability == FoodVisionEngine.Availability.DOWNLOADABLE) {
            cardNanoDownloadBanner.setVisibility(View.VISIBLE);
            tvNanoBannerTitle.setText(R.string.food_scan_nano_downloadable_title);
            tvNanoBannerDesc.setText(R.string.food_scan_nano_downloadable_desc);
            pbNanoDownload.setVisibility(View.GONE);
            tvNanoDownloadProgress.setVisibility(View.GONE);
            btnNanoBannerAction.setVisibility(View.VISIBLE);
            btnNanoBannerAction.setEnabled(true);
            btnNanoBannerAction.setText(R.string.food_scan_nano_download_btn);
            btnNanoBannerAction.setOnClickListener(v -> confirmAndDownloadNano());
        } else if (availability == FoodVisionEngine.Availability.DOWNLOADING) {
            cardNanoDownloadBanner.setVisibility(View.VISIBLE);
            tvNanoBannerTitle.setText(R.string.food_scan_nano_downloadable_title);
            tvNanoBannerDesc.setText(R.string.food_scan_nano_downloading_status);
            pbNanoDownload.setVisibility(View.VISIBLE);
            pbNanoDownload.setIndeterminate(true);
            tvNanoDownloadProgress.setVisibility(View.GONE);
            btnNanoBannerAction.setVisibility(View.GONE);
        } else {
            cardNanoDownloadBanner.setVisibility(View.GONE);
        }
    }

    private void confirmAndDownloadNano() {
        if (!isViewAlive() || nanoDownloadInProgress) {
            return;
        }
        Context context = requireContext();
        new AlertDialog.Builder(context)
                .setTitle(R.string.food_scan_nano_confirm_title)
                .setMessage(R.string.food_scan_nano_confirm_msg)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.food_scan_nano_download_btn,
                        (dialog, which) -> startNanoDownload())
                .show();
    }

    private void startNanoDownload() {
        if (!isViewAlive() || nanoDownloadInProgress) {
            return;
        }
        nanoDownloadInProgress = true;
        nanoDownloadTotalBytes = 0L;
        cardNanoDownloadBanner.setVisibility(View.VISIBLE);
        pbNanoDownload.setVisibility(View.VISIBLE);
        pbNanoDownload.setIndeterminate(true);
        tvNanoDownloadProgress.setVisibility(View.VISIBLE);
        tvNanoDownloadProgress.setText(R.string.food_scan_nano_downloading_status);
        btnNanoBannerAction.setEnabled(false);

        analyzer.downloadNanoModel(requireContext(), new FoodVisionEngine.DownloadListener() {
            @Override
            public void onStarted(long totalBytes) {
                if (!isViewAlive()) return;
                nanoDownloadTotalBytes = Math.max(0L, totalBytes);
                if (nanoDownloadTotalBytes > 0L) {
                    pbNanoDownload.setIndeterminate(false);
                    pbNanoDownload.setProgress(0);
                }
            }

            @Override
            public void onProgress(long downloadedBytes) {
                if (!isViewAlive()) return;
                double mb = downloadedBytes / (1024.0 * 1024.0);
                if (nanoDownloadTotalBytes > 0L) {
                    int pct = (int) Math.min(100L, Math.round((downloadedBytes * 100.0) / nanoDownloadTotalBytes));
                    pbNanoDownload.setIndeterminate(false);
                    pbNanoDownload.setProgress(pct);
                    tvNanoDownloadProgress.setText(getString(
                            R.string.food_scan_nano_download_progress, pct, mb));
                } else {
                    pbNanoDownload.setIndeterminate(true);
                    tvNanoDownloadProgress.setText(getString(
                            R.string.food_scan_nano_download_progress_bytes, mb));
                }
            }

            @Override
            public void onCompleted() {
                nanoDownloadInProgress = false;
                if (!isViewAlive()) return;
                pbNanoDownload.setVisibility(View.GONE);
                tvNanoDownloadProgress.setVisibility(View.VISIBLE);
                tvNanoDownloadProgress.setText(R.string.food_scan_nano_download_ready);
                btnNanoBannerAction.setVisibility(View.VISIBLE);
                btnNanoBannerAction.setEnabled(true);
                btnNanoBannerAction.setText(R.string.food_scan_nano_reanalyze_btn);
                btnNanoBannerAction.setOnClickListener(v -> {
                    if (!analyzer.isBusy()) {
                        startAnalysis();
                    }
                });
            }

            @Override
            public void onFailed(@NonNull String reason) {
                nanoDownloadInProgress = false;
                if (!isViewAlive()) return;
                pbNanoDownload.setVisibility(View.GONE);
                tvNanoDownloadProgress.setVisibility(View.VISIBLE);
                tvNanoDownloadProgress.setText(getString(
                        R.string.food_scan_nano_download_failed, reason));
                btnNanoBannerAction.setVisibility(View.VISIBLE);
                btnNanoBannerAction.setEnabled(true);
                btnNanoBannerAction.setText(R.string.food_scan_nano_download_btn);
            }
        });
    }

    private void syncUiFromEditableItems(boolean rebuildItemCards) {
        if (!isViewAlive()) {
            return;
        }
        boolean english = LocaleHelper.isEnglish(requireContext());
        boolean singleMatchedItem = editableItems.size() == 1 && editableItems.get(0).matched;
        boolean showTopMatchChips = singleMatchedItem
                && lastEngineType == FoodVisionEngine.EngineType.LABELING_HSV
                && !currentTopMatches.isEmpty();

        if (singleMatchedItem) {
            FoodAnalysisResult.ResolvedFoodItem only = editableItems.get(0);
            FoodCatalogItem catalogItem = only.catalogItem;
            selectedTopMatchId = catalogItem != null ? catalogItem.id : null;
            activeCategory = catalogItem != null ? catalogItem.category : FoodCategory.MEAL;
            baseFoodName = only.getDisplayName(english);
            baseServingGrams = catalogItem != null ? Math.max(1, catalogItem.servingGrams) : only.estimatedGrams;
            baseCalories = catalogItem != null ? catalogItem.calories : 0.0;
            baseProtein = catalogItem != null ? catalogItem.proteinGrams : 0.0;
            baseCarbs = catalogItem != null ? catalogItem.carbsGrams : 0.0;
            baseFat = catalogItem != null ? catalogItem.fatGrams : 0.0;
            cardPortionSlider.setVisibility(View.VISIBLE);
            float ratio = (float) only.estimatedGrams / (float) Math.max(1, baseServingGrams);
            float sliderVal = Math.max(0.5f, Math.min(3.0f, Math.round(ratio * 2f) / 2f));
            currentMultiplier = sliderVal;
            if (sliderPortion != null) {
                sliderPortion.setValue(sliderVal);
            }
            updatePortionChipStyles();
            tvPortionDescription.setText(getString(
                    R.string.food_scan_portion_multiplier_format,
                    String.format(Locale.US, "%.1fx", ratio),
                    only.estimatedGrams));
        } else {
            selectedTopMatchId = null;
            activeCategory = FoodCategory.MEAL;
            for (FoodAnalysisResult.ResolvedFoodItem item : editableItems) {
                if (item.catalogItem != null) {
                    activeCategory = item.catalogItem.category;
                    break;
                }
            }
            cardPortionSlider.setVisibility(View.GONE);
        }

        if (showTopMatchChips) {
            renderTopMatchChips();
        } else {
            tvTopMatchesHeader.setVisibility(View.GONE);
            chipGroupTopMatches.setVisibility(View.GONE);
        }

        renderCategoryHeader();
        if (rebuildItemCards) {
            renderInteractiveDetectedItems();
        }
        recomputeTotalsFromEditableItems(true);
    }

    private void recomputeTotalsFromEditableItems(boolean animateRing) {
        if (!isViewAlive()) {
            return;
        }
        boolean english = LocaleHelper.isEnglish(requireContext());
        int totalCalories = 0;
        double totalProtein = 0.0;
        double totalCarbs = 0.0;
        double totalFat = 0.0;
        int totalGrams = 0;

        for (FoodAnalysisResult.ResolvedFoodItem item : editableItems) {
            totalCalories += item.getCalories();
            totalProtein += item.getProteinGrams();
            totalCarbs += item.getCarbsGrams();
            totalFat += item.getFatGrams();
            totalGrams += item.estimatedGrams;
        }

        totalProtein = roundOneDecimal(totalProtein);
        totalCarbs = roundOneDecimal(totalCarbs);
        totalFat = roundOneDecimal(totalFat);

        String summaryName = FoodCatalogResolver.buildSummaryName(editableItems, english);
        userManuallyEditedSummary = false;
        writeSummaryFields(summaryName, totalCalories, totalProtein, totalCarbs, totalFat, animateRing);

        if (editableItems.size() == 1 && editableItems.get(0).matched && tvPortionDescription != null) {
            FoodAnalysisResult.ResolvedFoodItem only = editableItems.get(0);
            float ratio = (float) only.estimatedGrams / (float) Math.max(1, baseServingGrams);
            tvPortionDescription.setText(getString(
                    R.string.food_scan_portion_multiplier_format,
                    String.format(Locale.US, "%.1fx", ratio),
                    totalGrams));
        }
    }

    private void writeSummaryFields(@NonNull String name, int calories,
                                    double protein, double carbs, double fat,
                                    boolean animateRing) {
        updatingFieldsProgrammatically = true;
        etFoodName.setText(name);
        etCalories.setText(String.valueOf(Math.max(0, calories)));
        etProtein.setText(formatMacro(protein));
        etCarbs.setText(formatMacro(carbs));
        etFat.setText(formatMacro(fat));
        updatingFieldsProgrammatically = false;
        updateMacroRingVisual(protein, carbs, fat, calories, animateRing);
    }

    private void renderInteractiveDetectedItems() {
        if (!isViewAlive() || layoutDetectedItems == null) {
            return;
        }
        Context context = requireContext();
        boolean english = LocaleHelper.isEnglish(context);
        layoutDetectedItems.removeAllViews();

        if (editableItems.isEmpty()) {
            cardDetectedItems.setVisibility(View.GONE);
            return;
        }

        cardDetectedItems.setVisibility(View.VISIBLE);
        tvDetectedItemsHeader.setText(getString(
                R.string.food_scan_items_header, editableItems.size()));

        int textPrimary = ContextCompat.getColor(context, R.color.text_primary);
        int textSecondary = ContextCompat.getColor(context, R.color.text_secondary);
        int accentNutrition = ContextCompat.getColor(context, R.color.accent_nutrition);
        int negativeColor = ContextCompat.getColor(context, R.color.negative_drop);
        int bgSecondary = ContextCompat.getColor(context, R.color.btn_secondary_bg);
        int strokeSecondary = ContextCompat.getColor(context, R.color.btn_secondary_stroke);
        int bgSelected = ColorUtils.setAlphaComponent(accentNutrition, 30);

        for (int index = 0; index < editableItems.size(); index++) {
            final int itemIdx = index;
            final FoodAnalysisResult.ResolvedFoodItem item = editableItems.get(itemIdx);

            LinearLayout itemCard = new LinearLayout(context);
            itemCard.setOrientation(LinearLayout.VERTICAL);
            itemCard.setBackgroundResource(R.drawable.bg_input_rounded);
            itemCard.setPadding(dp(10), dp(10), dp(10), dp(10));
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardParams.setMargins(0, 0, 0, index == editableItems.size() - 1 ? 0 : dp(8));
            itemCard.setLayoutParams(cardParams);

            // Header row: Name + Remove button
            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvName = new TextView(context);
            tvName.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tvName.setText(item.getDisplayName(english));
            tvName.setTextColor(textPrimary);
            tvName.setTextSize(13.5f);
            tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);
            headerRow.addView(tvName);

            TextView btnRemove = new TextView(context);
            btnRemove.setText("✕");
            btnRemove.setContentDescription(getString(R.string.food_scan_item_remove_cd));
            btnRemove.setTextColor(textSecondary);
            btnRemove.setTextSize(14f);
            btnRemove.setPadding(dp(8), dp(2), dp(4), dp(2));
            btnRemove.setOnClickListener(v -> {
                if (itemIdx < editableItems.size()) {
                    HapticFeedbackHelper.timerAdjusted(context);
                    editableItems.remove(itemIdx);
                    if (replacingItemIndex == itemIdx) {
                        replacingItemIndex = -1;
                        etFoodCatalogSearch.setHint(R.string.food_scan_search_hint);
                    } else if (replacingItemIndex > itemIdx) {
                        replacingItemIndex--;
                    }
                    if (editableItems.isEmpty()) {
                        showUncertainState(true);
                    }
                    syncUiFromEditableItems(true);
                }
            });
            headerRow.addView(btnRemove);
            itemCard.addView(headerRow);

            // Macros line (or "Sin coincidencia en catálogo" banner + manual search button)
            final TextView tvItemMacros = new TextView(context);
            tvItemMacros.setTextSize(11.5f);
            LinearLayout.LayoutParams macroParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            macroParams.setMargins(0, dp(3), 0, dp(6));
            tvItemMacros.setLayoutParams(macroParams);

            if (!item.matched) {
                tvItemMacros.setText(R.string.food_scan_item_unmatched);
                tvItemMacros.setTextColor(negativeColor);
                tvItemMacros.setTypeface(tvItemMacros.getTypeface(), Typeface.BOLD);
                itemCard.addView(tvItemMacros);

                MaterialButton btnFindCatalog = new MaterialButton(context);
                btnFindCatalog.setAllCaps(false);
                btnFindCatalog.setText(R.string.food_scan_item_search_btn);
                btnFindCatalog.setTextSize(12f);
                btnFindCatalog.setInsetTop(0);
                btnFindCatalog.setInsetBottom(0);
                btnFindCatalog.setMinHeight(0);
                btnFindCatalog.setCornerRadius(dp(8));
                btnFindCatalog.setBackgroundTintList(ColorStateList.valueOf(bgSelected));
                btnFindCatalog.setTextColor(accentNutrition);
                btnFindCatalog.setStrokeColor(ColorStateList.valueOf(accentNutrition));
                btnFindCatalog.setStrokeWidth(dp(1));
                LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
                findParams.setMargins(0, 0, 0, dp(4));
                btnFindCatalog.setLayoutParams(findParams);
                btnFindCatalog.setOnClickListener(v -> beginReplacingItem(itemIdx, item.detectedName));
                itemCard.addView(btnFindCatalog);
            } else {
                tvItemMacros.setText(formatItemMacros(item));
                tvItemMacros.setTextColor(textSecondary);
                itemCard.addView(tvItemMacros);

                // Editable grams row: [-25g] [EditText grams] g [+25g]
                LinearLayout gramsRow = new LinearLayout(context);
                gramsRow.setOrientation(LinearLayout.HORIZONTAL);
                gramsRow.setGravity(Gravity.CENTER_VERTICAL);

                MaterialButton btnMinus = createCompactGramStepButton(context, "-25");
                MaterialButton btnPlus = createCompactGramStepButton(context, "+25");

                EditText etGrams = new EditText(context);
                etGrams.setBackgroundResource(R.drawable.bg_input_rounded);
                etGrams.setInputType(InputType.TYPE_CLASS_NUMBER);
                etGrams.setGravity(Gravity.CENTER);
                etGrams.setText(String.valueOf(item.estimatedGrams));
                etGrams.setTextColor(textPrimary);
                etGrams.setTextSize(13f);
                etGrams.setPadding(dp(8), dp(4), dp(8), dp(4));
                LinearLayout.LayoutParams etParams = new LinearLayout.LayoutParams(dp(72), dp(34));
                etParams.setMargins(dp(6), 0, dp(4), 0);
                etGrams.setLayoutParams(etParams);

                TextView tvUnit = new TextView(context);
                tvUnit.setText(R.string.food_scan_item_grams_unit);
                tvUnit.setTextColor(textSecondary);
                tvUnit.setTextSize(12.5f);
                tvUnit.setPadding(0, 0, dp(6), 0);

                final boolean[] syncingField = new boolean[]{false};
                etGrams.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (syncingField[0] || itemIdx >= editableItems.size()) {
                            return;
                        }
                        int parsedGrams = parsePositiveIntSafe(s == null ? "" : s.toString(), 0);
                        if (parsedGrams <= 0) {
                            return;
                        }
                        int clamped = Math.min(FoodVisionJsonValidator.MAX_ESTIMATED_GRAMS, parsedGrams);
                        FoodAnalysisResult.ResolvedFoodItem updated =
                                editableItems.get(itemIdx).withGrams(clamped);
                        editableItems.set(itemIdx, updated);
                        tvItemMacros.setText(formatItemMacros(updated));
                        recomputeTotalsFromEditableItems(false);
                    }
                });

                btnMinus.setOnClickListener(v -> {
                    if (itemIdx >= editableItems.size()) return;
                    HapticFeedbackHelper.timerAdjusted(context);
                    int next = Math.max(10, editableItems.get(itemIdx).estimatedGrams - 25);
                    FoodAnalysisResult.ResolvedFoodItem updated =
                            editableItems.get(itemIdx).withGrams(next);
                    editableItems.set(itemIdx, updated);
                    syncingField[0] = true;
                    etGrams.setText(String.valueOf(next));
                    etGrams.setSelection(etGrams.getText().length());
                    syncingField[0] = false;
                    tvItemMacros.setText(formatItemMacros(updated));
                    recomputeTotalsFromEditableItems(true);
                });

                btnPlus.setOnClickListener(v -> {
                    if (itemIdx >= editableItems.size()) return;
                    HapticFeedbackHelper.timerAdjusted(context);
                    int next = Math.min(FoodVisionJsonValidator.MAX_ESTIMATED_GRAMS,
                            editableItems.get(itemIdx).estimatedGrams + 25);
                    FoodAnalysisResult.ResolvedFoodItem updated =
                            editableItems.get(itemIdx).withGrams(next);
                    editableItems.set(itemIdx, updated);
                    syncingField[0] = true;
                    etGrams.setText(String.valueOf(next));
                    etGrams.setSelection(etGrams.getText().length());
                    syncingField[0] = false;
                    tvItemMacros.setText(formatItemMacros(updated));
                    recomputeTotalsFromEditableItems(true);
                });

                gramsRow.addView(btnMinus);
                gramsRow.addView(etGrams);
                gramsRow.addView(tvUnit);
                gramsRow.addView(btnPlus);
                itemCard.addView(gramsRow);
            }

            // Per-item close catalog alternatives for instant disambiguation
            boolean showAlternatives = !item.alternatives.isEmpty()
                    && (!item.matched || item.alternatives.size() > 1)
                    && !(editableItems.size() == 1
                    && lastEngineType == FoodVisionEngine.EngineType.LABELING_HSV
                    && item.matched);
            if (showAlternatives) {
                TextView tvAltLabel = new TextView(context);
                tvAltLabel.setText(R.string.food_scan_item_alternatives_label);
                tvAltLabel.setTextColor(textSecondary);
                tvAltLabel.setTextSize(11f);
                LinearLayout.LayoutParams altLblParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                altLblParams.setMargins(0, dp(6), 0, dp(4));
                tvAltLabel.setLayoutParams(altLblParams);
                itemCard.addView(tvAltLabel);

                HorizontalScrollView altScroll = new HorizontalScrollView(context);
                altScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout altRow = new LinearLayout(context);
                altRow.setOrientation(LinearLayout.HORIZONTAL);

                for (final FoodCatalogItem alt : item.alternatives) {
                    boolean isCurrent = item.catalogItem != null && item.catalogItem.id.equals(alt.id);
                    Chip chip = new Chip(context);
                    chip.setText(alt.getLocalizedName(english));
                    chip.setAllCaps(false);
                    chip.setTextSize(11.5f);
                    chip.setEnsureMinTouchTargetSize(false);
                    chip.setChipCornerRadius(dp(10));
                    chip.setChipStrokeWidth(dp(isCurrent ? 2 : 1));
                    chip.setChipStrokeColor(ColorStateList.valueOf(
                            isCurrent ? accentNutrition : strokeSecondary));
                    chip.setChipBackgroundColor(ColorStateList.valueOf(
                            isCurrent ? bgSelected : bgSecondary));
                    chip.setTextColor(isCurrent ? accentNutrition : textPrimary);
                    LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    chipParams.setMargins(0, 0, dp(6), 0);
                    chip.setLayoutParams(chipParams);
                    chip.setOnClickListener(v -> {
                        if (itemIdx < editableItems.size()) {
                            HapticFeedbackHelper.timerAdjusted(context);
                            editableItems.set(itemIdx,
                                    editableItems.get(itemIdx).withCatalogItem(alt, false));
                            syncUiFromEditableItems(true);
                        }
                    });
                    altRow.addView(chip);
                }
                altScroll.addView(altRow);
                itemCard.addView(altScroll);
            }

            layoutDetectedItems.addView(itemCard);
        }
    }

    @NonNull
    private MaterialButton createCompactGramStepButton(@NonNull Context context, @NonNull String label) {
        MaterialButton btn = new MaterialButton(context);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(11.5f);
        btn.setInsetTop(0);
        btn.setInsetBottom(0);
        btn.setMinWidth(0);
        btn.setMinHeight(0);
        btn.setPadding(dp(10), 0, dp(10), 0);
        btn.setCornerRadius(dp(8));
        btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        btn.setStrokeColorResource(R.color.btn_secondary_stroke);
        btn.setStrokeWidth(dp(1));
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
        UiHelper.attachPressAnimation(btn);
        return btn;
    }

    @NonNull
    private String formatItemMacros(@NonNull FoodAnalysisResult.ResolvedFoodItem item) {
        return getString(R.string.nutrition_meal_details,
                (double) item.getCalories(),
                item.getProteinGrams(),
                item.getCarbsGrams(),
                item.getFatGrams());
    }

    private void beginReplacingItem(int index, @NonNull String detectedName) {
        if (!isViewAlive()) {
            return;
        }
        replacingItemIndex = index;
        etFoodCatalogSearch.setHint(getString(R.string.food_scan_search_replace_hint, detectedName));
        etFoodCatalogSearch.requestFocus();
        InputMethodManager imm = (InputMethodManager) requireContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(etFoodCatalogSearch, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void showUncertainState(boolean uncertain) {
        if (tvUncertainBanner == null) {
            return;
        }
        tvUncertainBanner.setVisibility(uncertain ? View.VISIBLE : View.GONE);
        if (uncertain && etFoodCatalogSearch != null) {
            etFoodCatalogSearch.post(() -> {
                if (!isViewAlive() || etFoodCatalogSearch == null) {
                    return;
                }
                etFoodCatalogSearch.requestFocus();
                InputMethodManager imm = (InputMethodManager) requireContext()
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etFoodCatalogSearch, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void selectCatalogItem(@NonNull FoodCatalogItem item, boolean appendToPlate) {
        if (!isViewAlive()) {
            return;
        }
        showUncertainState(false);
        boolean english = LocaleHelper.isEnglish(requireContext());

        if (replacingItemIndex >= 0 && replacingItemIndex < editableItems.size()) {
            FoodAnalysisResult.ResolvedFoodItem current = editableItems.get(replacingItemIndex);
            editableItems.set(replacingItemIndex, current.withCatalogItem(item, false));
            replacingItemIndex = -1;
            etFoodCatalogSearch.setHint(R.string.food_scan_search_hint);
            syncUiFromEditableItems(true);
            return;
        }

        if (appendToPlate && editableItems.size() < FoodVisionJsonValidator.MAX_ITEMS) {
            editableItems.add(new FoodAnalysisResult.ResolvedFoodItem(
                    item.getLocalizedName(english),
                    item,
                    Math.max(1, item.servingGrams),
                    1.0,
                    100.0,
                    Collections.singletonList(item)
            ));
            syncUiFromEditableItems(true);
            return;
        }

        // Single-dish replace
        editableItems.clear();
        editableItems.add(new FoodAnalysisResult.ResolvedFoodItem(
                item.getLocalizedName(english),
                item,
                Math.max(1, item.servingGrams),
                1.0,
                100.0,
                currentTopMatches.isEmpty() ? Collections.singletonList(item) : currentTopMatches
        ));
        syncUiFromEditableItems(true);
    }

    private void applyPortionMultiplier(float multiplier, boolean syncSlider) {
        if (!isViewAlive()) {
            return;
        }
        float clamped = Math.max(0.5f, Math.min(3.0f, Math.round(multiplier * 2f) / 2f));
        currentMultiplier = clamped;

        if (syncSlider && sliderPortion != null) {
            sliderPortion.setValue(clamped);
        }
        updatePortionChipStyles();

        int scaledGrams = Math.max(1, Math.round(baseServingGrams * clamped));
        if (editableItems.size() == 1 && editableItems.get(0).matched) {
            editableItems.set(0, editableItems.get(0).withGrams(scaledGrams));
            renderInteractiveDetectedItems();
            recomputeTotalsFromEditableItems(true);
            return;
        }

        int scaledCalories = Math.max(0, (int) Math.round(baseCalories * clamped));
        double scaledProtein = roundOneDecimal(baseProtein * clamped);
        double scaledCarbs = roundOneDecimal(baseCarbs * clamped);
        double scaledFat = roundOneDecimal(baseFat * clamped);

        tvPortionDescription.setText(getString(
                R.string.food_scan_portion_multiplier_format,
                String.format(Locale.US, "%.1fx", clamped),
                scaledGrams));

        writeSummaryFields(baseFoodName, scaledCalories, scaledProtein, scaledCarbs, scaledFat, true);
    }

    private void updateMacroRingVisual(double protein, double carbs, double fat,
                                       double calories, boolean animate) {
        if (!isViewAlive() || macroRingScan == null) {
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
        if (!isViewAlive()) {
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

    private void renderTopMatchChips() {
        if (!isViewAlive() || chipGroupTopMatches == null) {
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
                selectCatalogItem(item, false);
            });
            chipGroupTopMatches.addView(chip);
        }
    }

    private void renderSearchResults(@NonNull String query) {
        if (!isViewAlive() || layoutSearchResults == null) {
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
        boolean canAddToPlate = replacingItemIndex < 0
                && !editableItems.isEmpty()
                && editableItems.size() < FoodVisionJsonValidator.MAX_ITEMS;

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

            TextView tvPick = new TextView(context);
            tvPick.setText(R.string.food_scan_search_pick);
            tvPick.setTextColor(accent);
            tvPick.setTextSize(11.5f);
            tvPick.setTypeface(tvPick.getTypeface(), Typeface.BOLD);
            tvPick.setPadding(dp(6), dp(4), dp(4), dp(4));

            row.addView(icon);
            row.addView(col);
            row.addView(tvPick);

            if (canAddToPlate) {
                TextView tvAdd = new TextView(context);
                tvAdd.setText("+ " + getString(R.string.food_scan_search_add_btn));
                tvAdd.setTextColor(textPrimary);
                tvAdd.setTextSize(11.5f);
                tvAdd.setTypeface(tvAdd.getTypeface(), Typeface.BOLD);
                tvAdd.setPadding(dp(10), dp(4), dp(4), dp(4));
                tvAdd.setOnClickListener(v -> {
                    HapticFeedbackHelper.timerAdjusted(context);
                    selectCatalogItem(item, true);
                    etFoodCatalogSearch.setText("");
                    layoutSearchResults.setVisibility(View.GONE);
                });
                row.addView(tvAdd);
            }

            row.setOnClickListener(v -> {
                HapticFeedbackHelper.timerAdjusted(context);
                selectCatalogItem(item, false);
                etFoodCatalogSearch.setText("");
                layoutSearchResults.setVisibility(View.GONE);
            });
            layoutSearchResults.addView(row);
        }
        layoutSearchResults.setVisibility(View.VISIBLE);
    }

    private void updatePortionChipStyles() {
        if (!isViewAlive() || btnPortionSmall == null) {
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
        if (!isViewAlive() || layoutMealTypePills == null) {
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
        if (!isViewAlive() || layoutScanMealTags == null) {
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
        if (!isViewAlive()) {
            return;
        }
        Context context = requireContext();
        boolean english = LocaleHelper.isEnglish(context);
        try {
            if (!userManuallyEditedSummary && editableItems.size() > 1) {
                List<FoodAnalysisResult.ResolvedFoodItem> matchedToSave = new ArrayList<>();
                for (FoodAnalysisResult.ResolvedFoodItem item : editableItems) {
                    if (item.matched) {
                        matchedToSave.add(item);
                    }
                }
                if (matchedToSave.isEmpty()) {
                    UiHelper.showToast(context, getString(R.string.food_scan_unmatched_save_warning));
                    return;
                }
                for (FoodAnalysisResult.ResolvedFoodItem item : matchedToSave) {
                    String loggedName = item.getDisplayName(english)
                            + " (~" + item.estimatedGrams + " g)";
                    nutritionViewModel.addMeal(
                            selectedMealGroupKey,
                            loggedName,
                            item.getCalories(),
                            item.getProteinGrams(),
                            item.getCarbsGrams(),
                            item.getFatGrams(),
                            targetDateEpoch,
                            selectedMealTag.getStorageKey()
                    );
                }
                nutritionViewModel.setSelectedDate(targetDateEpoch);
                HapticFeedbackHelper.setCompleted(context);
                UiHelper.vibrateSuccess(context);
                UiHelper.showToast(context,
                        getString(R.string.food_scan_saved_multi_toast, matchedToSave.size()));
                dismiss();
                return;
            }

            String foodName = etFoodName.getText().toString().trim();
            if (foodName.isEmpty()) {
                throw new IllegalArgumentException(getString(R.string.nutrition_error_food_required));
            }
            double cal = readNonNegative(etCalories, getString(R.string.nutrition_calories));
            double pro = readNonNegative(etProtein, getString(R.string.nutrition_protein));
            double carb = readNonNegative(etCarbs, getString(R.string.nutrition_carbs));
            double fat = readNonNegative(etFat, getString(R.string.nutrition_fat));

            if (!userManuallyEditedSummary
                    && editableItems.size() == 1
                    && !editableItems.get(0).matched
                    && cal == 0.0 && pro == 0.0 && carb == 0.0 && fat == 0.0) {
                UiHelper.showToast(context, getString(R.string.food_scan_unmatched_save_warning));
                return;
            }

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

    private static int parsePositiveIntSafe(String raw, int fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : fallback;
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
