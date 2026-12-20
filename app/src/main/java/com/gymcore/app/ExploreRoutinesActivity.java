package com.gymcore.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.models.PresetRoutine;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.ui.ExerciseGuideBottomSheet;
import com.gymcore.app.util.PresetRoutineLoader;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ExploreRoutinesActivity extends AppCompatActivity {

    private static final String CATEGORY_ALL = "all";

    private MainViewModel viewModel;
    private LinearLayout layoutCategoryFilters;
    private LinearLayout layoutRoutinesContainer;
    private TextView tvExploreSubtitle;
    private PresetRoutine.Catalog catalog;
    private String selectedCategoryId = CATEGORY_ALL;
    private final Set<String> clonedIds = new HashSet<>();
    private boolean isEnglish;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_explore_routines);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootExploreRoutines));

        isEnglish = LocaleHelper.isEnglish(this);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        layoutCategoryFilters = findViewById(R.id.layoutCategoryFilters);
        layoutRoutinesContainer = findViewById(R.id.layoutPresetRoutinesContainer);
        tvExploreSubtitle = findViewById(R.id.tvExploreSubtitle);
        Button btnBack = findViewById(R.id.btnExploreBack);

        UiHelper.enableSmoothLayoutTransitions(layoutRoutinesContainer);
        UiHelper.attachPressAnimation(btnBack);
        btnBack.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            finish();
        });

        try {
            catalog = PresetRoutineLoader.loadFromAssets(this);
            renderCategoryChips();
            renderRoutines();
        } catch (Exception exception) {
            UiHelper.showToast(this, getString(R.string.explore_load_error));
        }
    }

    @Override
    public void finish() {
        super.finish();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_left, R.anim.slide_out_right);
        } else {
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        }
    }

    private void renderCategoryChips() {
        if (catalog == null) {
            return;
        }
        layoutCategoryFilters.removeAllViews();

        addCategoryChip(CATEGORY_ALL, getString(R.string.explore_category_all));
        for (PresetRoutine.PresetCategory category : catalog.categories) {
            addCategoryChip(category.id, category.getLocalizedName(isEnglish));
        }
    }

    private void addCategoryChip(String categoryId, String label) {
        boolean active = categoryId.equals(selectedCategoryId);
        MaterialButton chip = new MaterialButton(this);
        chip.setAllCaps(false);
        chip.setText(label);
        chip.setTextSize(13f);
        chip.setSingleLine(true);
        chip.setInsetTop(0);
        chip.setInsetBottom(0);
        chip.setMinWidth(0);
        chip.setMinHeight(0);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setCornerRadius(dp(12));

        if (active) {
            chip.setTypeface(chip.getTypeface(), Typeface.BOLD);
            chip.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.pastel_blue));
            chip.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
            chip.setStrokeWidth(0);
        } else {
            chip.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
            chip.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text));
            chip.setStrokeColorResource(R.color.btn_secondary_stroke);
            chip.setStrokeWidth(dp(1));
        }

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        params.setMargins(0, 0, dp(8), 0);
        chip.setLayoutParams(params);
        UiHelper.attachPressAnimation(chip);

        chip.setOnClickListener(v -> {
            if (!selectedCategoryId.equals(categoryId)) {
                UiHelper.vibrateClick(this);
                selectedCategoryId = categoryId;
                renderCategoryChips();
                renderRoutines();
            }
        });
        layoutCategoryFilters.addView(chip);
    }

    private void renderRoutines() {
        if (catalog == null) {
            return;
        }
        layoutRoutinesContainer.removeAllViews();

        List<PresetRoutine> filtered = new ArrayList<>();
        for (PresetRoutine routine : catalog.routines) {
            if (CATEGORY_ALL.equals(selectedCategoryId) || selectedCategoryId.equals(routine.categoryId)) {
                filtered.add(routine);
            }
        }

        tvExploreSubtitle.setText(getString(R.string.explore_subtitle, filtered.size()));

        if (filtered.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.explore_empty_category);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setTextSize(14f);
            empty.setPadding(dp(12), dp(32), dp(12), dp(32));
            layoutRoutinesContainer.addView(empty);
            return;
        }

        for (PresetRoutine routine : filtered) {
            layoutRoutinesContainer.addView(createRoutineCard(routine));
        }
    }

    private View createRoutineCard(PresetRoutine routine) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_rounded));
        card.setElevation(dp(2));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, 0, 0, dp(12));
        card.setLayoutParams(cardParams);

        // Título
        TextView tvTitle = new TextView(this);
        tvTitle.setText(routine.getLocalizedName(isEnglish));
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
        card.addView(tvTitle);

        // Badges de categoría, nivel y frecuencia
        HorizontalScrollView badgesScroll = new HorizontalScrollView(this);
        badgesScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams badgesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgesParams.setMargins(0, dp(8), 0, dp(8));
        badgesScroll.setLayoutParams(badgesParams);

        LinearLayout badgesRow = new LinearLayout(this);
        badgesRow.setOrientation(LinearLayout.HORIZONTAL);
        badgesRow.setGravity(Gravity.CENTER_VERTICAL);

        badgesRow.addView(createMetaBadge(routine.getLocalizedCategory(isEnglish), R.color.accent_workout));
        badgesRow.addView(createMetaBadge(getLocalizedLevel(routine.level), R.color.text_secondary));
        badgesRow.addView(createMetaBadge(
                getString(R.string.explore_days_per_week, routine.daysPerWeek), R.color.text_secondary));
        badgesScroll.addView(badgesRow);
        card.addView(badgesScroll);

        // Descripción breve
        TextView tvDesc = new TextView(this);
        tvDesc.setText(routine.getLocalizedDescription(isEnglish));
        tvDesc.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvDesc.setTextSize(13f);
        tvDesc.setPadding(0, 0, 0, dp(10));
        card.addView(tvDesc);

        // Vista previa de ejercicios (hasta 3 en tarjeta)
        int previewLimit = Math.min(3, routine.exercises.size());
        for (int i = 0; i < previewLimit; i++) {
            PresetRoutine.PresetExercise ex = routine.exercises.get(i);
            TextView tvEx = new TextView(this);
            tvEx.setText("• " + ex.getLocalizedName(isEnglish) + "  ·  " + ex.sets);
            tvEx.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvEx.setTextSize(13f);
            tvEx.setPadding(0, 0, 0, dp(4));
            card.addView(tvEx);
        }

        if (routine.exercises.size() > previewLimit) {
            TextView tvMore = new TextView(this);
            tvMore.setText(getString(R.string.explore_more_exercises,
                    routine.exercises.size() - previewLimit));
            tvMore.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
            tvMore.setTextSize(12f);
            tvMore.setPadding(0, dp(2), 0, dp(12));
            card.addView(tvMore);
        }

        // Botones de acción (Ver ejercicios + Guardar en mis rutinas)
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        MaterialButton btnPreview = new MaterialButton(this);
        btnPreview.setAllCaps(false);
        btnPreview.setText(R.string.explore_preview_button);
        btnPreview.setTextSize(12.5f);
        btnPreview.setSingleLine(true);
        btnPreview.setInsetTop(0);
        btnPreview.setInsetBottom(0);
        btnPreview.setMinWidth(0);
        btnPreview.setPadding(dp(12), 0, dp(12), 0);
        btnPreview.setCornerRadius(dp(12));
        btnPreview.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.btn_secondary_bg));
        btnPreview.setTextColor(ContextCompat.getColor(this, R.color.btn_secondary_text));
        btnPreview.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnPreview.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        previewParams.setMargins(0, 0, dp(8), 0);
        btnPreview.setLayoutParams(previewParams);
        btnPreview.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showRoutinePreviewDialog(routine);
        });

        boolean alreadySaved = clonedIds.contains(routine.id);
        MaterialButton btnSave = new MaterialButton(this);
        btnSave.setAllCaps(false);
        btnSave.setText(alreadySaved ? R.string.explore_saved_button : R.string.explore_save_button);
        btnSave.setTextSize(12.5f);
        btnSave.setTypeface(btnSave.getTypeface(), Typeface.BOLD);
        btnSave.setSingleLine(true);
        btnSave.setInsetTop(0);
        btnSave.setInsetBottom(0);
        btnSave.setMinWidth(0);
        btnSave.setPadding(dp(10), 0, dp(10), 0);
        btnSave.setCornerRadius(dp(12));
        styleSaveButton(btnSave, alreadySaved);
        btnSave.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1f));
        btnSave.setOnClickListener(v -> clonePresetRoutine(routine, btnSave));

        UiHelper.attachPressAnimation(btnPreview, btnSave);
        actions.addView(btnPreview);
        actions.addView(btnSave);
        card.addView(actions);

        card.setOnClickListener(v -> {
            UiHelper.vibrateClick(this);
            showRoutinePreviewDialog(routine);
        });

        return card;
    }

    private void showRoutinePreviewDialog(PresetRoutine routine) {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(12));
        scrollView.addView(content);

        TextView tvMeta = new TextView(this);
        tvMeta.setText(routine.getLocalizedCategory(isEnglish)
                + "  •  " + getLocalizedLevel(routine.level)
                + "  •  " + getString(R.string.explore_days_per_week, routine.daysPerWeek)
                + "  •  " + getString(R.string.explore_exercises_count, routine.exercises.size()));
        tvMeta.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
        tvMeta.setTextSize(12f);
        tvMeta.setPadding(0, 0, 0, dp(8));
        content.addView(tvMeta);

        TextView tvDesc = new TextView(this);
        tvDesc.setText(routine.getLocalizedDescription(isEnglish));
        tvDesc.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvDesc.setTextSize(13.5f);
        tvDesc.setPadding(0, 0, 0, dp(14));
        content.addView(tvDesc);

        for (int i = 0; i < routine.exercises.size(); i++) {
            PresetRoutine.PresetExercise ex = routine.exercises.get(i);
            String exerciseTitle = ex.getLocalizedName(isEnglish);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(10), dp(10));
            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(ContextCompat.getColor(this, R.color.surface_elevated));
            rowBg.setCornerRadius(dp(12));
            row.setBackground(rowBg);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, 0, 0, dp(8));
            row.setLayoutParams(rowParams);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvExName = new TextView(this);
            tvExName.setText((i + 1) + ". " + exerciseTitle);
            tvExName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvExName.setTextSize(14f);
            tvExName.setTypeface(tvExName.getTypeface(), Typeface.BOLD);

            TextView tvExMeta = new TextView(this);
            tvExMeta.setText(ex.sets + "  •  "
                    + getString(R.string.explore_rest_seconds, ex.restSeconds));
            tvExMeta.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvExMeta.setTextSize(12f);
            tvExMeta.setPadding(0, dp(2), 0, 0);

            textCol.addView(tvExName);
            textCol.addView(tvExMeta);

            ImageView ivInfo = new ImageView(this);
            ivInfo.setImageResource(R.drawable.ic_info);
            ivInfo.setContentDescription(getString(R.string.cd_exercise_guide));
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(dp(22), dp(22));
            infoParams.setMargins(dp(8), 0, dp(2), 0);
            ivInfo.setLayoutParams(infoParams);

            row.addView(textCol);
            row.addView(ivInfo);
            UiHelper.attachPressAnimation(row);
            row.setOnClickListener(v -> {
                UiHelper.vibrateClick(this);
                ExerciseGuideBottomSheet.newInstance(exerciseTitle)
                        .show(getSupportFragmentManager(), "exercise_guide");
            });
            content.addView(row);
        }

        AlertDialog previewDialog = new AlertDialog.Builder(this)
                .setTitle(routine.getLocalizedName(isEnglish))
                .setView(scrollView)
                .setNegativeButton(R.string.common_close, (d, w) -> UiHelper.vibrateClick(this))
                .setPositiveButton(R.string.explore_save_button, (d, w) -> {
                    clonePresetRoutine(routine, null);
                })
                .create();
        previewDialog.show();
        DialogInsetsHelper.configureCenteredAlertDialog(previewDialog);
    }

    private void clonePresetRoutine(PresetRoutine routine, MaterialButton targetButton) {
        HapticFeedbackHelper.setCompleted(this);
        UiHelper.vibrateSuccess(this);

        String localizedName = routine.getLocalizedName(isEnglish);
        String notes = routine.getLocalizedCategory(isEnglish)
                + " • " + getLocalizedLevel(routine.level)
                + " • " + getString(R.string.explore_days_per_week, routine.daysPerWeek);
        List<RoutineExerciseConfig> configs = new ArrayList<>(routine.exercises.size());
        for (PresetRoutine.PresetExercise pe : routine.exercises) {
            configs.add(parsePresetExerciseConfig(pe, isEnglish));
        }
        RoutineCategory mappedCategory = RoutineCategory.fromRaw(routine.categoryId);
        if (mappedCategory == RoutineCategory.NONE) {
            mappedCategory = RoutineCategory.fromRaw(routine.getLocalizedCategory(isEnglish));
        }

        viewModel.createRoutineWithConfigs(localizedName, notes, configs,
                mappedCategory.getStorageValue(), System.currentTimeMillis(), id -> {
            if (isFinishing()) {
                return;
            }
            if (id != null && id > 0) {
                clonedIds.add(routine.id);
                if (targetButton != null) {
                    targetButton.setText(R.string.explore_saved_button);
                    styleSaveButton(targetButton, true);
                } else {
                    renderRoutines();
                }
                UiHelper.showToast(this, getString(R.string.explore_saved_toast, localizedName));
            }
        });
    }

    private void styleSaveButton(MaterialButton button, boolean saved) {
        if (saved) {
            button.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.completed_set_bg));
            button.setTextColor(ContextCompat.getColor(this, R.color.positive_gain));
            button.setStrokeColorResource(R.color.completed_set_border);
            button.setStrokeWidth(dp(1));
        } else {
            button.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.pastel_blue));
            button.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
            button.setStrokeWidth(0);
        }
    }

    private TextView createMetaBadge(String text, int textColorRes) {
        TextView badge = new TextView(this);
        badge.setText(text);
        badge.setTextSize(11f);
        badge.setTypeface(badge.getTypeface(), Typeface.BOLD);
        badge.setTextColor(ContextCompat.getColor(this, textColorRes));
        badge.setPadding(dp(8), dp(4), dp(8), dp(4));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ContextCompat.getColor(this, R.color.surface_elevated));
        bg.setCornerRadius(dp(8));
        badge.setBackground(bg);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, dp(6), 0);
        badge.setLayoutParams(params);
        return badge;
    }

    private String getLocalizedLevel(String levelKey) {
        if ("beginner".equalsIgnoreCase(levelKey)) {
            return getString(R.string.explore_level_beginner);
        } else if ("advanced".equalsIgnoreCase(levelKey)) {
            return getString(R.string.explore_level_advanced);
        }
        return getString(R.string.explore_level_intermediate);
    }

    private static RoutineExerciseConfig parsePresetExerciseConfig(
            PresetRoutine.PresetExercise pe, boolean english) {
        String name = pe.getLocalizedName(english);
        int sets = RoutineExerciseConfig.DEFAULT_TARGET_SETS;
        String reps = RoutineExerciseConfig.DEFAULT_TARGET_REPS;
        if (pe.sets != null && !pe.sets.trim().isEmpty()) {
            String raw = pe.sets.trim().replace("×", "x");
            int xIdx = raw.toLowerCase(java.util.Locale.US).indexOf('x');
            if (xIdx > 0) {
                try {
                    sets = Integer.parseInt(raw.substring(0, xIdx).trim());
                } catch (NumberFormatException ignored) {
                }
                String right = raw.substring(xIdx + 1).trim();
                if (!right.isEmpty()) {
                    reps = right;
                }
            }
        }
        return new RoutineExerciseConfig(name, sets, reps, pe.restSeconds);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
