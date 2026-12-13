package com.gymcore.app.ui;

import android.content.Context;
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
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gymcore.app.R;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.view.ExerciseVectorMotionView;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ExerciseGuideBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_EXERCISE_NAME = "arg_exercise_name";
    private static final String FALLBACK_ANIMATION = "animations/anim_empty_routines.json";

    public static ExerciseGuideBottomSheet newInstance(String exerciseName) {
        ExerciseGuideBottomSheet sheet = new ExerciseGuideBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_EXERCISE_NAME, exerciseName);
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
        return inflater.inflate(R.layout.bottom_sheet_exercise_guide, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        View scrollInner = view.findViewById(R.id.layoutGuideScrollInner);
        if (scrollInner != null) {
            final int baseBottom = scrollInner.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(scrollInner, (v, windowInsets) -> {
                Insets navInsets = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
                        v.getPaddingRight(), baseBottom + navInsets.bottom);
                return windowInsets;
            });
        }
        boolean english = LocaleHelper.isEnglish(context);
        String queryName = getArguments() != null
                ? getArguments().getString(ARG_EXERCISE_NAME, "")
                : "";

        TextView tvTitle = view.findViewById(R.id.tvGuideTitle);
        TextView tvSubtitle = view.findViewById(R.id.tvGuideSubtitle);
        ExerciseVectorMotionView motionView = view.findViewById(R.id.viewExerciseVectorMotion);
        TextView tvPrimary = view.findViewById(R.id.tvGuidePrimaryMuscle);
        TextView tvSecondary = view.findViewById(R.id.tvGuideSecondaryMuscles);
        TextView tvEquipment = view.findViewById(R.id.tvGuideEquipment);
        LinearLayout layoutSteps = view.findViewById(R.id.layoutGuideSteps);
        TextView tvTip = view.findViewById(R.id.tvGuideTip);
        Button btnClose = view.findViewById(R.id.btnCloseGuide);

        ExerciseGuide guide = ExerciseCatalogMatcher.findBestMatch(context, queryName);

        String animAsset;
        String motionType = null;
        List<String> steps;
        String tip;

        if (guide != null) {
            String catalogName = guide.getLocalizedName(english);
            tvTitle.setText(queryName.isEmpty() ? catalogName : queryName);
            if (!queryName.isEmpty() && !queryName.equalsIgnoreCase(catalogName)) {
                tvSubtitle.setText(getString(R.string.guide_matched_reference, catalogName));
                tvSubtitle.setVisibility(View.VISIBLE);
            }
            tvPrimary.setText(getString(R.string.guide_primary_muscle,
                    guide.getLocalizedPrimaryMuscle(english)));
            tvSecondary.setText(getString(R.string.guide_secondary_muscles,
                    guide.getLocalizedSecondaryMuscles(english)));
            tvEquipment.setText(getString(R.string.guide_equipment,
                    guide.getLocalizedEquipment(english)));
            animAsset = guide.animationAsset;
            motionType = guide.motionType;
            steps = guide.getLocalizedSteps(english);
            tip = guide.getLocalizedTip(english);
        } else {
            tvTitle.setText(queryName.isEmpty()
                    ? getString(R.string.guide_generic_title) : queryName);
            tvSubtitle.setText(R.string.guide_generic_subtitle);
            tvSubtitle.setVisibility(View.VISIBLE);
            ExerciseMuscleResolver.ResolvedMuscles customMuscles =
                    ExerciseMuscleResolver.resolve(context, queryName);
            if (customMuscles != null) {
                tvPrimary.setText(getString(R.string.guide_primary_muscle,
                        getString(customMuscles.primary.labelRes)));
                if (customMuscles.secondary.isEmpty()) {
                    tvSecondary.setText(getString(R.string.guide_secondary_muscles, "—"));
                } else {
                    List<String> secLabels = new ArrayList<>();
                    for (MuscleGroup g : customMuscles.secondary) {
                        secLabels.add(getString(g.labelRes));
                    }
                    tvSecondary.setText(getString(R.string.guide_secondary_muscles,
                            String.join(", ", secLabels)));
                }
            } else {
                tvPrimary.setText(getString(R.string.guide_primary_muscle,
                        getString(R.string.guide_generic_primary)));
                tvSecondary.setText(getString(R.string.guide_secondary_muscles,
                        getString(R.string.guide_generic_secondary)));
            }
            tvEquipment.setText(getString(R.string.guide_equipment,
                    getString(R.string.guide_generic_equipment)));
            animAsset = FALLBACK_ANIMATION;
            steps = Arrays.asList(
                    getString(R.string.guide_generic_step_1),
                    getString(R.string.guide_generic_step_2),
                    getString(R.string.guide_generic_step_3)
            );
            tip = getString(R.string.guide_generic_tip);
        }

        // Demostración biomecánica vectorial dedicada a 60 fps adaptada a Modo Claro y Modo Oscuro
        motionView.refreshLocalizedLegend(context);
        motionView.setMovementType(guide != null
                ? ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(motionType, animAsset)
                : ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL);
        motionView.startAnimation();
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);

        // Pasos numerados de ejecución técnica
        layoutSteps.removeAllViews();
        int stepPaddingBottom = dp(8);
        for (int i = 0; i < steps.size(); i++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 0, 0, i == steps.size() - 1 ? 0 : stepPaddingBottom);

            TextView badge = new TextView(context);
            badge.setText(String.valueOf(i + 1));
            badge.setGravity(android.view.Gravity.CENTER);
            badge.setTextColor(ContextCompat.getColor(context, R.color.accent_workout));
            badge.setTextSize(12f);
            badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);
            android.graphics.drawable.GradientDrawable circle =
                    new android.graphics.drawable.GradientDrawable();
            circle.setColor(ContextCompat.getColor(context, R.color.surface_elevated));
            circle.setCornerRadius(dp(11));
            badge.setBackground(circle);
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(22), dp(22));
            badgeParams.setMargins(0, dp(1), dp(10), 0);
            badge.setLayoutParams(badgeParams);

            TextView text = new TextView(context);
            text.setText(steps.get(i));
            text.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            text.setTextSize(13.5f);
            text.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            row.addView(badge);
            row.addView(text);
            layoutSteps.addView(row);
        }

        tvTip.setText(tip);

        UiHelper.attachPressAnimation(btnClose);
        btnClose.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            dismiss();
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
