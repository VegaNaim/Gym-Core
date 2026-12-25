package com.gymcore.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;

import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.models.PresetRoutine;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.ui.ExerciseGuideBottomSheet;
import com.gymcore.app.ui.workout.ExploreCategoryChipUi;
import com.gymcore.app.ui.workout.ExploreRoutinesActions;
import com.gymcore.app.ui.workout.ExploreRoutinesComposeHost;
import com.gymcore.app.ui.workout.ExploreRoutinesUiState;
import com.gymcore.app.ui.workout.PresetExercisePreviewUi;
import com.gymcore.app.ui.workout.PresetRoutineUi;
import com.gymcore.app.util.PresetRoutineLoader;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ExploreRoutinesActivity extends AppCompatActivity {

    private static final String CATEGORY_ALL = "all";

    private MainViewModel viewModel;
    private final MutableLiveData<ExploreRoutinesUiState> uiStateLiveData =
            new MutableLiveData<>(new ExploreRoutinesUiState());
    private PresetRoutine.Catalog catalog;
    private final Map<String, PresetRoutine> routinesById = new HashMap<>();
    private String selectedCategoryId = CATEGORY_ALL;
    private final Set<String> clonedIds = new HashSet<>();
    private boolean isEnglish;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        isEnglish = LocaleHelper.isEnglish(this);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        setContentView(ExploreRoutinesComposeHost.createComposeView(
                this,
                uiStateLiveData,
                buildActions()));

        try {
            catalog = PresetRoutineLoader.loadFromAssets(this);
            routinesById.clear();
            if (catalog != null && catalog.routines != null) {
                for (PresetRoutine r : catalog.routines) {
                    routinesById.put(r.id, r);
                }
            }
            publishUiState();
        } catch (Exception exception) {
            UiHelper.showToast(this, getString(R.string.explore_load_error));
        }
    }

    private ExploreRoutinesActions buildActions() {
        return new ExploreRoutinesActions() {
            @Override
            public void onBack() {
                UiHelper.vibrateClick(ExploreRoutinesActivity.this);
                finish();
            }

            @Override
            public void onSelectCategory(@NonNull String categoryId) {
                if (!selectedCategoryId.equals(categoryId)) {
                    UiHelper.vibrateClick(ExploreRoutinesActivity.this);
                    selectedCategoryId = categoryId;
                    publishUiState();
                }
            }

            @Override
            public void onPreviewRoutine(@NonNull String routineId) {
                PresetRoutine routine = routinesById.get(routineId);
                if (routine == null) return;
                UiHelper.vibrateClick(ExploreRoutinesActivity.this);
                showRoutinePreviewDialog(routine);
            }

            @Override
            public void onImportRoutine(@NonNull String routineId) {
                PresetRoutine routine = routinesById.get(routineId);
                if (routine == null) return;
                clonePresetRoutine(routine);
            }
        };
    }

    private void publishUiState() {
        if (catalog == null) {
            return;
        }
        List<ExploreCategoryChipUi> categoryChips = new ArrayList<>();
        categoryChips.add(new ExploreCategoryChipUi(
                CATEGORY_ALL,
                getString(R.string.explore_category_all),
                CATEGORY_ALL.equals(selectedCategoryId)));
        for (PresetRoutine.PresetCategory category : catalog.categories) {
            categoryChips.add(new ExploreCategoryChipUi(
                    category.id,
                    category.getLocalizedName(isEnglish),
                    category.id.equals(selectedCategoryId)));
        }

        List<PresetRoutineUi> filtered = new ArrayList<>();
        for (PresetRoutine routine : catalog.routines) {
            if (CATEGORY_ALL.equals(selectedCategoryId) || selectedCategoryId.equals(routine.categoryId)) {
                int previewLimit = Math.min(3, routine.exercises.size());
                List<PresetExercisePreviewUi> previews = new ArrayList<>(previewLimit);
                for (int i = 0; i < previewLimit; i++) {
                    PresetRoutine.PresetExercise ex = routine.exercises.get(i);
                    previews.add(new PresetExercisePreviewUi(
                            ex.getLocalizedName(isEnglish),
                            ex.sets != null ? ex.sets : ""));
                }
                int extraCount = Math.max(0, routine.exercises.size() - previewLimit);
                filtered.add(new PresetRoutineUi(
                        routine.id,
                        routine.getLocalizedName(isEnglish),
                        routine.getLocalizedCategory(isEnglish),
                        getLocalizedLevel(routine.level),
                        getString(R.string.explore_days_per_week, routine.daysPerWeek),
                        routine.getLocalizedDescription(isEnglish),
                        previews,
                        extraCount,
                        clonedIds.contains(routine.id)));
            }
        }

        uiStateLiveData.setValue(new ExploreRoutinesUiState(
                getString(R.string.explore_subtitle, filtered.size()),
                categoryChips,
                filtered));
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

        // Lista agrupada limpia estilo Apple: un solo bloque sutil con divisores finos 0.5dp
        LinearLayout groupedBlock = new LinearLayout(this);
        groupedBlock.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable blockBg = new GradientDrawable();
        blockBg.setColor(ContextCompat.getColor(this, R.color.surface_elevated));
        blockBg.setCornerRadius(dp(16));
        groupedBlock.setBackground(blockBg);
        groupedBlock.setClipToOutline(true);

        int dividerColor = (ContextCompat.getColor(this, R.color.text_primary) & 0x00FFFFFF) | 0x1F000000;
        int hairlinePx = Math.max(1, Math.round(0.5f * getResources().getDisplayMetrics().density));

        for (int i = 0; i < routine.exercises.size(); i++) {
            PresetRoutine.PresetExercise ex = routine.exercises.get(i);
            String exerciseTitle = ex.getLocalizedName(isEnglish);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(12), dp(12));
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(dp(20), dp(20));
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
            groupedBlock.addView(row);

            if (i < routine.exercises.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(dividerColor);
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, hairlinePx);
                divLp.setMargins(dp(14), 0, 0, 0);
                divider.setLayoutParams(divLp);
                groupedBlock.addView(divider);
            }
        }
        content.addView(groupedBlock);

        AlertDialog previewDialog = new AlertDialog.Builder(this)
                .setTitle(routine.getLocalizedName(isEnglish))
                .setView(scrollView)
                .setNegativeButton(R.string.common_close, (d, w) -> UiHelper.vibrateClick(this))
                .setPositiveButton(R.string.explore_save_button, (d, w) -> {
                    clonePresetRoutine(routine);
                })
                .create();
        previewDialog.show();
        if (previewDialog.getWindow() != null) {
            previewDialog.getWindow().setDimAmount(0.72f);
        }
        DialogInsetsHelper.configureCenteredAlertDialog(previewDialog);
    }

    private void clonePresetRoutine(PresetRoutine routine) {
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
                publishUiState();
                UiHelper.showToast(this, getString(R.string.explore_saved_toast, localizedName));
            }
        });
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
