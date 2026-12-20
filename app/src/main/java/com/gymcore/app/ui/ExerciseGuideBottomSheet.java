package com.gymcore.app.ui;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.airbnb.lottie.RenderMode;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.view.ExerciseVectorMotionView;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.ExerciseMediaLoader;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.utils.DialogInsetsHelper;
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
        View root = getView();
        View inner = root != null ? root.findViewById(R.id.layoutGuideScrollInner) : null;
        DialogInsetsHelper.configureBottomSheet(getDialog(), inner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        boolean english = LocaleHelper.isEnglish(context);
        String queryName = getArguments() != null
                ? getArguments().getString(ARG_EXERCISE_NAME, "")
                : "";

        TextView tvTitle = view.findViewById(R.id.tvGuideTitle);
        TextView tvSubtitle = view.findViewById(R.id.tvGuideSubtitle);
        View frameMedia = view.findViewById(R.id.frameExerciseMediaContainer);
        MaterialButton btnTogglePlay = view.findViewById(R.id.btnTogglePlayExerciseMedia);
        MaterialButton btnExpand = view.findViewById(R.id.btnExpandExerciseMedia);
        ExerciseVectorMotionView motionView = view.findViewById(R.id.viewExerciseVectorMotion);
        LottieAnimationView lottieMedia = view.findViewById(R.id.lottieExerciseMedia);
        ImageView ivAnimatedMedia = view.findViewById(R.id.ivExerciseAnimatedMedia);
        ProgressBar progressMedia = view.findViewById(R.id.progressExerciseMedia);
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
        String primaryText;

        if (guide != null) {
            String catalogName = guide.getLocalizedName(english);
            tvTitle.setText(queryName.isEmpty() ? catalogName : queryName);
            if (!queryName.isEmpty() && !queryName.equalsIgnoreCase(catalogName)) {
                tvSubtitle.setText(getString(R.string.guide_matched_reference, catalogName));
                tvSubtitle.setVisibility(View.VISIBLE);
            }
            primaryText = getString(R.string.guide_primary_muscle,
                    guide.getLocalizedPrimaryMuscle(english));
            tvPrimary.setText(primaryText);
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
                primaryText = getString(R.string.guide_primary_muscle,
                        getString(customMuscles.primary.labelRes));
                tvPrimary.setText(primaryText);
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
                primaryText = getString(R.string.guide_primary_muscle,
                        getString(R.string.guide_generic_primary));
                tvPrimary.setText(primaryText);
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

        final ExerciseVectorMotionView.MovementType resolvedMovement = guide != null
                ? ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(motionType, animAsset)
                : ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL;

        bindExerciseMediaPlayer(this, context, guide, resolvedMovement,
                lottieMedia, ivAnimatedMedia, motionView, progressMedia);

        final boolean[] mediaPaused = {false};
        if (btnTogglePlay != null) {
            UiHelper.attachPressAnimation(btnTogglePlay);
            btnTogglePlay.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                mediaPaused[0] = !mediaPaused[0];
                btnTogglePlay.setText(mediaPaused[0]
                        ? R.string.guide_media_resume : R.string.guide_media_pause);
                if (lottieMedia.getVisibility() == View.VISIBLE) {
                    if (mediaPaused[0]) {
                        lottieMedia.pauseAnimation();
                    } else {
                        lottieMedia.resumeAnimation();
                    }
                } else if (ivAnimatedMedia.getVisibility() == View.VISIBLE) {
                    Drawable d = ivAnimatedMedia.getDrawable();
                    if (d instanceof Animatable) {
                        if (mediaPaused[0]) {
                            ((Animatable) d).stop();
                        } else {
                            ((Animatable) d).start();
                        }
                    }
                } else if (motionView.getVisibility() == View.VISIBLE) {
                    if (mediaPaused[0]) {
                        motionView.stopAnimation();
                    } else {
                        motionView.startAnimation();
                    }
                }
            });
        }

        View.OnClickListener openFullscreen = v -> {
            UiHelper.vibrateClick(context);
            String titleStr = tvTitle.getText() == null ? "" : tvTitle.getText().toString();
            ExerciseFullscreenDialogFragment.newInstance(
                            titleStr, primaryText, queryName, resolvedMovement.name())
                    .show(getChildFragmentManager(), "exercise_fullscreen_viewer");
        };
        frameMedia.setOnClickListener(openFullscreen);
        btnExpand.setOnClickListener(openFullscreen);
        UiHelper.attachPressAnimation(btnExpand);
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

    /**
     * Universal media player shared by {@link ExerciseGuideBottomSheet} and
     * {@link ExerciseFullscreenDialogFragment}:
     * 1. {@code <motionType>.webp} / {@code .gif} -> Glide {@link Target#SIZE_ORIGINAL} +
     *    {@link DiskCacheStrategy#NONE} + {@code dontTransform()} (+ ImageDecoder promotion for animated WebP)
     * 2. {@code <motionType>.json} -> {@link LottieAnimationView} (RenderMode.HARDWARE, infinite loop)
     * 3. Fallback -> hardware-accelerated {@link ExerciseVectorMotionView}
     */
    static void bindExerciseMediaPlayer(
            @NonNull Fragment fragment,
            @NonNull Context context,
            @Nullable ExerciseGuide guide,
            @NonNull ExerciseVectorMotionView.MovementType resolvedMovement,
            @NonNull LottieAnimationView lottieView,
            @NonNull ImageView imageView,
            @NonNull ExerciseVectorMotionView motionView,
            @NonNull ProgressBar progressBar
    ) {
        Runnable showVectorFallback = () -> {
            if (!fragment.isAdded()) return;
            progressBar.setVisibility(View.GONE);
            lottieView.cancelAnimation();
            lottieView.setVisibility(View.GONE);
            imageView.setVisibility(View.GONE);
            motionView.setVisibility(View.VISIBLE);
            motionView.refreshLocalizedLegend(context);
            motionView.setMovementType(resolvedMovement);
            motionView.startAnimation();
        };

        ExerciseMediaLoader.ResolvedMedia media = ExerciseMediaLoader.resolve(context, guide);
        if (media == null) {
            showVectorFallback.run();
            return;
        }

        motionView.stopAnimation();
        motionView.setVisibility(View.GONE);

        if (media.format == ExerciseMediaLoader.MediaFormat.LOTTIE_JSON) {
            progressBar.setVisibility(View.GONE);
            imageView.setVisibility(View.GONE);
            lottieView.setVisibility(View.VISIBLE);
            lottieView.setRenderMode(RenderMode.HARDWARE);
            lottieView.setRepeatCount(LottieDrawable.INFINITE);
            lottieView.setFailureListener(throwable -> showVectorFallback.run());
            lottieView.setAnimation(media.assetRelativePath);
            lottieView.playAnimation();
            return;
        }

        lottieView.cancelAnimation();
        lottieView.setVisibility(View.GONE);
        imageView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);

        Glide.with(fragment)
                .load(media.assetUri)
                .override(Target.SIZE_ORIGINAL, Target.SIZE_ORIGINAL)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .dontTransform()
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model,
                                                Target<Drawable> target, boolean isFirstResource) {
                        showVectorFallback.run();
                        return true;
                    }

                    @Override
                    public boolean onResourceReady(Drawable resource, Object model,
                                                   Target<Drawable> target, DataSource dataSource,
                                                   boolean isFirstResource) {
                        if (media.format == ExerciseMediaLoader.MediaFormat.ANIMATED_WEBP
                                && !(resource instanceof Animatable)
                                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            promoteAnimatedWebpViaImageDecoder(
                                    fragment, context, media, imageView, progressBar, showVectorFallback);
                            return true;
                        }
                        progressBar.setVisibility(View.GONE);
                        if (resource instanceof Animatable) {
                            ((Animatable) resource).start();
                        }
                        return false;
                    }
                })
                .into(imageView);
    }

    private static void promoteAnimatedWebpViaImageDecoder(
            @NonNull Fragment fragment,
            @NonNull Context context,
            @NonNull ExerciseMediaLoader.ResolvedMedia media,
            @NonNull ImageView imageView,
            @NonNull ProgressBar progressBar,
            @NonNull Runnable showVectorFallback
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            progressBar.setVisibility(View.GONE);
            return;
        }
        Context appContext = context.getApplicationContext();
        Handler mainHandler = new Handler(Looper.getMainLooper());
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(
                        appContext.getAssets(), media.assetRelativePath);
                Drawable drawable = ImageDecoder.decodeDrawable(src, (decoder, info, s) ->
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_HARDWARE));
                mainHandler.post(() -> {
                    if (!fragment.isAdded() || fragment.getView() == null) return;
                    progressBar.setVisibility(View.GONE);
                    imageView.setImageDrawable(drawable);
                    if (drawable instanceof AnimatedImageDrawable) {
                        AnimatedImageDrawable anim = (AnimatedImageDrawable) drawable;
                        anim.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                        anim.start();
                    }
                });
            } catch (Exception ignored) {
                mainHandler.post(showVectorFallback);
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
