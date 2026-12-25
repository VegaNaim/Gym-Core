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
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.MutableLiveData;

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
import com.gymcore.app.R;
import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.ui.view.ExerciseVectorMotionView;
import com.gymcore.app.ui.workout.CustomExerciseMusclePickerDialog;
import com.gymcore.app.ui.workout.ExerciseGuideActions;
import com.gymcore.app.ui.workout.ExerciseGuideComposeHost;
import com.gymcore.app.ui.workout.ExerciseGuideUiState;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.util.ExerciseMediaLoader;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.GymBottomSheetHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ExerciseGuideBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_EXERCISE_NAME = "arg_exercise_name";
    private static final String FALLBACK_ANIMATION = "animations/anim_empty_routines.json";

    private final MutableLiveData<ExerciseGuideUiState> uiStateLiveData = new MutableLiveData<>();
    @Nullable
    private LottieAnimationView lottieMedia;
    @Nullable
    private ImageView ivAnimatedMedia;
    @Nullable
    private ExerciseVectorMotionView motionView;
    @Nullable
    private ExerciseGuide matchedGuide;
    private String queryName = "";
    private ExerciseVectorMotionView.MovementType resolvedMovement =
            ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL;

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
        Context context = requireContext();
        queryName = getArguments() != null
                ? getArguments().getString(ARG_EXERCISE_NAME, "") : "";
        matchedGuide = ExerciseCatalogMatcher.findBestMatch(context, queryName);
        String animAsset = matchedGuide != null ? matchedGuide.animationAsset : FALLBACK_ANIMATION;
        resolvedMovement = matchedGuide != null
                ? ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(
                        matchedGuide.motionType, animAsset)
                : ExerciseVectorMotionView.MovementType.GENERIC_DUMBBELL;

        uiStateLiveData.setValue(buildUiState(context, false));

        View composeView = ExerciseGuideComposeHost.createComposeView(
                context,
                uiStateLiveData,
                this::createEmbeddedMediaView,
                new ExerciseGuideActions() {
                    @Override
                    public void onTogglePlay() {
                        UiHelper.vibrateClick(requireContext());
                        toggleMediaPlayback();
                    }

                    @Override
                    public void onExpandFullscreen() {
                        UiHelper.vibrateClick(requireContext());
                        ExerciseGuideUiState st = uiStateLiveData.getValue();
                        String titleStr = st != null ? st.getTitle() : queryName;
                        String primaryStr = st != null ? st.getPrimaryMuscle() : "";
                        ExerciseFullscreenDialogFragment.newInstance(
                                        titleStr, primaryStr, queryName, resolvedMovement.name())
                                .show(getChildFragmentManager(), "exercise_fullscreen_viewer");
                    }

                    @Override
                    public void onEditCustomMuscles() {
                        UiHelper.vibrateClick(requireContext());
                        CustomExerciseMusclePickerDialog.showFull(requireContext(), queryName,
                                (primary, sec, equip, notes) -> {
                                    if (!isAdded()) return;
                                    ExerciseGuideUiState cur = uiStateLiveData.getValue();
                                    boolean paused = cur != null && cur.isMediaPaused();
                                    uiStateLiveData.setValue(buildUiState(requireContext(), paused));
                                    UiHelper.showToast(requireContext(), getString(
                                            R.string.custom_muscle_picker_saved_toast,
                                            queryName, getString(primary.labelRes)));
                                });
                    }

                    @Override
                    public void onClose() {
                        UiHelper.vibrateClick(requireContext());
                        dismiss();
                    }
                }
        );
        return GymBottomSheetHelper.wrapComposeWithDragHandle(requireContext(), composeView);
    }

    @Override
    public void onStart() {
        super.onStart();
        GymBottomSheetHelper.configure(getDialog(), null);
    }

    private ExerciseGuideUiState buildUiState(@NonNull Context context, boolean mediaPaused) {
        boolean english = LocaleHelper.isEnglish(context);
        if (matchedGuide != null) {
            String catalogName = matchedGuide.getLocalizedName(english);
            String title = queryName.isEmpty() ? catalogName : queryName;
            String subtitle = (!queryName.isEmpty() && !queryName.equalsIgnoreCase(catalogName))
                    ? getString(R.string.guide_matched_reference, catalogName) : "";
            return new ExerciseGuideUiState(
                    title,
                    subtitle,
                    getString(R.string.guide_primary_muscle,
                            matchedGuide.getLocalizedPrimaryMuscle(english)),
                    getString(R.string.guide_secondary_muscles,
                            matchedGuide.getLocalizedSecondaryMuscles(english)),
                    getString(R.string.guide_equipment,
                            matchedGuide.getLocalizedEquipment(english)),
                    matchedGuide.getLocalizedSteps(english),
                    matchedGuide.getLocalizedTip(english),
                    false,
                    mediaPaused
            );
        }

        String title = queryName.isEmpty() ? getString(R.string.guide_generic_title) : queryName;
        ExerciseMuscleResolver.ResolvedMuscles customMuscles =
                ExerciseMuscleResolver.resolve(context, queryName);
        String primaryText;
        String secondaryText;
        if (customMuscles != null) {
            primaryText = getString(R.string.guide_primary_muscle,
                    getString(customMuscles.primary.labelRes));
            if (customMuscles.secondary.isEmpty()) {
                secondaryText = getString(R.string.guide_secondary_muscles, "—");
            } else {
                List<String> secLabels = new ArrayList<>();
                for (MuscleGroup g : customMuscles.secondary) {
                    secLabels.add(getString(g.labelRes));
                }
                secondaryText = getString(R.string.guide_secondary_muscles,
                        String.join(", ", secLabels));
            }
        } else {
            primaryText = getString(R.string.guide_primary_muscle,
                    getString(R.string.guide_generic_primary));
            secondaryText = getString(R.string.guide_secondary_muscles,
                    getString(R.string.guide_generic_secondary));
        }

        return new ExerciseGuideUiState(
                title,
                getString(R.string.guide_generic_subtitle),
                primaryText,
                secondaryText,
                getString(R.string.guide_equipment, getString(R.string.guide_generic_equipment)),
                Arrays.asList(
                        getString(R.string.guide_generic_step_1),
                        getString(R.string.guide_generic_step_2),
                        getString(R.string.guide_generic_step_3)
                ),
                getString(R.string.guide_generic_tip),
                !queryName.trim().isEmpty(),
                mediaPaused
        );
    }

    private View createEmbeddedMediaView(@NonNull Context context) {
        FrameLayout frame = new FrameLayout(context);
        FrameLayout.LayoutParams match = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

        motionView = new ExerciseVectorMotionView(context);
        motionView.setLayoutParams(match);
        frame.addView(motionView);

        lottieMedia = new LottieAnimationView(context);
        lottieMedia.setLayoutParams(match);
        lottieMedia.setVisibility(View.GONE);
        frame.addView(lottieMedia);

        ivAnimatedMedia = new ImageView(context);
        ivAnimatedMedia.setLayoutParams(match);
        ivAnimatedMedia.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ivAnimatedMedia.setVisibility(View.GONE);
        frame.addView(ivAnimatedMedia);

        ProgressBar progress = new ProgressBar(context);
        FrameLayout.LayoutParams progLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progLp.gravity = Gravity.CENTER;
        progress.setLayoutParams(progLp);
        progress.setVisibility(View.GONE);
        frame.addView(progress);

        bindExerciseMediaPlayer(this, context, matchedGuide, resolvedMovement,
                lottieMedia, ivAnimatedMedia, motionView, progress);
        return frame;
    }

    private void toggleMediaPlayback() {
        ExerciseGuideUiState current = uiStateLiveData.getValue();
        boolean nextPaused = current == null || !current.isMediaPaused();
        if (current != null) {
            uiStateLiveData.setValue(new ExerciseGuideUiState(
                    current.getTitle(),
                    current.getSubtitle(),
                    current.getPrimaryMuscle(),
                    current.getSecondaryMuscles(),
                    current.getEquipment(),
                    current.getSteps(),
                    current.getTip(),
                    current.isCustomExercise(),
                    nextPaused
            ));
        }
        if (lottieMedia != null && lottieMedia.getVisibility() == View.VISIBLE) {
            if (nextPaused) lottieMedia.pauseAnimation();
            else lottieMedia.resumeAnimation();
        } else if (ivAnimatedMedia != null && ivAnimatedMedia.getVisibility() == View.VISIBLE) {
            Drawable d = ivAnimatedMedia.getDrawable();
            if (d instanceof Animatable) {
                if (nextPaused) ((Animatable) d).stop();
                else ((Animatable) d).start();
            }
        } else if (motionView != null && motionView.getVisibility() == View.VISIBLE) {
            if (nextPaused) motionView.stopAnimation();
            else motionView.startAnimation();
        }
    }

    /**
     * Universal media player shared by {@link ExerciseGuideBottomSheet} and
     * {@link ExerciseFullscreenDialogFragment}.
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
}
