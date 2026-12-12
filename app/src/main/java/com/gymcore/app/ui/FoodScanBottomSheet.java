package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.NutritionViewModel;
import com.gymcore.app.R;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.nutrition.FoodAnalysisResult;
import com.gymcore.app.nutrition.FoodPhotoAnalyzer;
import com.gymcore.app.nutrition.GeminiApiKeyStore;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.LottieThemeHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.Calendar;
import java.util.Locale;

public class FoodScanBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_IMAGE_URI = "arg_image_uri";
    private static final String ARG_DATE_EPOCH = "arg_date_epoch";

    private Uri imageUri;
    private long targetDateEpoch;
    private MealType selectedMealType = defaultMealTypeForCurrentHour();

    private final FoodPhotoAnalyzer analyzer = new FoodPhotoAnalyzer();
    private NutritionViewModel nutritionViewModel;

    private View layoutLoading;
    private View layoutError;
    private View layoutResult;
    private LottieAnimationView lottieFoodScan;
    private TextView tvErrorMessage;
    private Button btnErrorApiKey;
    private TextView tvPortionDescription;
    private View cardDetectedItems;
    private LinearLayout layoutDetectedItems;
    private LinearLayout layoutMealTypePills;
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
        Bundle args = getArguments();
        if (args == null || args.getString(ARG_IMAGE_URI) == null) {
            dismiss();
            return;
        }
        imageUri = Uri.parse(args.getString(ARG_IMAGE_URI));
        targetDateEpoch = args.getLong(ARG_DATE_EPOCH, System.currentTimeMillis());

        nutritionViewModel = getParentFragment() != null
                ? new ViewModelProvider(requireParentFragment()).get(NutritionViewModel.class)
                : new ViewModelProvider(requireActivity()).get(NutritionViewModel.class);

        ImageView ivPreview = view.findViewById(R.id.ivFoodPhotoPreview);
        ImageButton btnConfigureKey = view.findViewById(R.id.btnConfigureApiKey);
        layoutLoading = view.findViewById(R.id.layoutScanLoading);
        layoutError = view.findViewById(R.id.layoutScanError);
        layoutResult = view.findViewById(R.id.layoutScanResult);
        lottieFoodScan = view.findViewById(R.id.lottieFoodScan);
        tvErrorMessage = view.findViewById(R.id.tvScanErrorMessage);
        btnErrorApiKey = view.findViewById(R.id.btnErrorApiKey);
        Button btnRetry = view.findViewById(R.id.btnRetryScan);
        tvPortionDescription = view.findViewById(R.id.tvPortionDescription);
        cardDetectedItems = view.findViewById(R.id.cardDetectedItems);
        layoutDetectedItems = view.findViewById(R.id.layoutDetectedItems);
        layoutMealTypePills = view.findViewById(R.id.layoutMealTypePills);
        etFoodName = view.findViewById(R.id.etScanFoodName);
        etCalories = view.findViewById(R.id.etScanCalories);
        etProtein = view.findViewById(R.id.etScanProtein);
        etCarbs = view.findViewById(R.id.etScanCarbs);
        etFat = view.findViewById(R.id.etScanFat);
        Button btnSaveMeal = view.findViewById(R.id.btnSaveScannedMeal);

        Glide.with(this)
                .load(imageUri)
                .transform(new CenterCrop(), new RoundedCorners(dp(14)))
                .into(ivPreview);

        lottieFoodScan.setAnimation("animations/anim_food_scan.json");
        lottieFoodScan.setRepeatCount(LottieDrawable.INFINITE);
        LottieThemeHelper.applyMonochromeAccentTint(context, lottieFoodScan, R.color.accent_nutrition);

        UiHelper.attachPressAnimation(btnConfigureKey, btnErrorApiKey, btnRetry, btnSaveMeal);

        btnConfigureKey.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            showApiKeyDialog(true);
        });
        btnErrorApiKey.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            showApiKeyDialog(true);
        });
        btnRetry.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            startAnalysis();
        });
        btnSaveMeal.setOnClickListener(v -> saveMeal());

        renderMealTypePills();
        startAnalysis();
    }

    private void startAnalysis() {
        if (!isAdded()) {
            return;
        }
        Context context = requireContext();
        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        lottieFoodScan.playAnimation();

        boolean english = LocaleHelper.isEnglish(context);
        analyzer.analyzePhoto(context, imageUri, english, new FoodPhotoAnalyzer.Callback() {
            @Override
            public void onSuccess(@NonNull FoodAnalysisResult result) {
                if (!isAdded()) {
                    return;
                }
                lottieFoodScan.pauseAnimation();
                bindResult(result);
            }

            @Override
            public void onError(@NonNull FoodAnalysisResult.FoodAnalysisException error) {
                if (!isAdded()) {
                    return;
                }
                lottieFoodScan.pauseAnimation();
                bindError(error);
            }
        });
    }

    private void bindResult(@NonNull FoodAnalysisResult result) {
        Context context = requireContext();
        layoutLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
        layoutResult.setVisibility(View.VISIBLE);

        if (!result.portionDescription.isEmpty()) {
            tvPortionDescription.setText(getString(R.string.food_scan_portion_format,
                    result.portionDescription));
            tvPortionDescription.setVisibility(View.VISIBLE);
        } else {
            tvPortionDescription.setVisibility(View.GONE);
        }

        layoutDetectedItems.removeAllViews();
        if (!result.detectedItems.isEmpty()) {
            cardDetectedItems.setVisibility(View.VISIBLE);
            for (int i = 0; i < result.detectedItems.size(); i++) {
                FoodAnalysisResult.DetectedItem item = result.detectedItems.get(i);
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(4), 0, i == result.detectedItems.size() - 1 ? 0 : dp(6));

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
        } else {
            cardDetectedItems.setVisibility(View.GONE);
        }

        etFoodName.setText(result.foodName);
        etCalories.setText(String.valueOf(result.calories));
        etProtein.setText(formatMacro(result.proteinGrams));
        etCarbs.setText(formatMacro(result.carbsGrams));
        etFat.setText(formatMacro(result.fatGrams));
    }

    private void bindError(@NonNull FoodAnalysisResult.FoodAnalysisException error) {
        layoutLoading.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        layoutError.setVisibility(View.VISIBLE);

        boolean keyIssue = error.errorType == FoodAnalysisResult.ErrorType.MISSING_API_KEY
                || error.errorType == FoodAnalysisResult.ErrorType.INVALID_API_KEY;
        btnErrorApiKey.setVisibility(keyIssue ? View.VISIBLE : View.GONE);

        int messageRes;
        switch (error.errorType) {
            case MISSING_API_KEY:
                messageRes = R.string.food_scan_error_missing_key;
                break;
            case INVALID_API_KEY:
                messageRes = R.string.food_scan_error_invalid_key;
                break;
            case NETWORK_ERROR:
                messageRes = R.string.food_scan_error_network;
                break;
            case NOT_FOOD:
                messageRes = R.string.food_scan_error_not_food;
                break;
            case RATE_LIMIT:
                messageRes = R.string.food_scan_error_rate_limit;
                break;
            case IMAGE_ERROR:
                messageRes = R.string.food_scan_error_image;
                break;
            default:
                messageRes = R.string.food_scan_error_generic;
                break;
        }
        tvErrorMessage.setText(messageRes);
    }

    private void renderMealTypePills() {
        if (!isAdded() || layoutMealTypePills == null) {
            return;
        }
        Context context = requireContext();
        layoutMealTypePills.removeAllViews();
        MealType[] types = MealType.values();
        for (int i = 0; i < types.length; i++) {
            final MealType type = types[i];
            boolean active = type == selectedMealType;
            MaterialButton pill = new MaterialButton(context);
            pill.setAllCaps(false);
            pill.setText(type.getLabelRes());
            pill.setTextSize(11.5f);
            pill.setSingleLine(true);
            pill.setInsetTop(0);
            pill.setInsetBottom(0);
            pill.setMinWidth(0);
            pill.setMinHeight(0);
            pill.setPadding(dp(4), 0, dp(4), 0);
            pill.setCornerRadius(dp(12));

            if (active) {
                pill.setTypeface(pill.getTypeface(), Typeface.BOLD);
                pill.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.accent_nutrition));
                pill.setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition));
                pill.setStrokeWidth(0);
            } else {
                pill.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
                pill.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
                pill.setStrokeColorResource(R.color.btn_secondary_stroke);
                pill.setStrokeWidth(dp(1));
            }

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), 1f);
            params.setMargins(0, 0, i == types.length - 1 ? 0 : dp(6), 0);
            pill.setLayoutParams(params);
            UiHelper.attachPressAnimation(pill);
            pill.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedMealType = type;
                renderMealTypePills();
            });
            layoutMealTypePills.addView(pill);
        }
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
                    selectedMealType.name(), foodName, cal, pro, carb, fat, targetDateEpoch);
            HapticFeedbackHelper.setCompleted(context);
            UiHelper.vibrateSuccess(context);
            UiHelper.showToast(context, getString(R.string.food_scan_saved_toast, foodName));
            dismiss();
        } catch (IllegalArgumentException exception) {
            UiHelper.vibrateClick(context);
            UiHelper.showToast(context, exception.getMessage());
        }
    }

    private void showApiKeyDialog(boolean retryAfterSave) {
        Context context = requireContext();
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(4));

        TextView tvHelp = new TextView(context);
        tvHelp.setText(R.string.food_scan_api_key_dialog_desc);
        tvHelp.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvHelp.setTextSize(12.5f);
        tvHelp.setPadding(0, 0, 0, dp(10));
        container.addView(tvHelp);

        EditText etKey = new EditText(context);
        etKey.setHint(R.string.food_scan_api_key_hint);
        etKey.setSingleLine(true);
        etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        String existing = GeminiApiKeyStore.getApiKey(context);
        if (!existing.isEmpty()) {
            etKey.setText(existing);
            etKey.setSelection(existing.length());
        }
        etKey.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        etKey.setHintTextColor(ContextCompat.getColor(context, R.color.text_muted));
        etKey.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        etKey.setPadding(dp(12), dp(10), dp(12), dp(10));
        container.addView(etKey);

        new AlertDialog.Builder(context)
                .setTitle(R.string.food_scan_api_key_dialog_title)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    String entered = etKey.getText().toString().trim();
                    if (entered.isEmpty()) {
                        GeminiApiKeyStore.clearApiKey(context);
                        UiHelper.showToast(context, getString(R.string.food_scan_api_key_cleared));
                    } else {
                        GeminiApiKeyStore.saveApiKey(context, entered);
                        UiHelper.vibrateSuccess(context);
                        UiHelper.showToast(context, getString(R.string.food_scan_api_key_saved));
                        if (retryAfterSave) {
                            startAnalysis();
                        }
                    }
                })
                .show();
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

    private static String formatMacro(double value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private static MealType defaultMealTypeForCurrentHour() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour < 11) {
            return MealType.DESAYUNO;
        } else if (hour < 16) {
            return MealType.COMIDA;
        } else if (hour < 19) {
            return MealType.SNACK;
        }
        return MealType.CENA;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
