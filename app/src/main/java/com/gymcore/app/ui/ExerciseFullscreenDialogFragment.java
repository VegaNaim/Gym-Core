package com.gymcore.app.ui;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.DialogFragment;

import com.airbnb.lottie.LottieAnimationView;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.ui.view.ExerciseVectorMotionView;
import com.gymcore.app.ui.view.ZoomableFrameLayout;
import com.gymcore.app.util.ExerciseCatalogMatcher;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;

/**
 * Fullscreen pinch-to-zoom viewer for exercise demonstrations (Lottie, high-res WebP/GIF, or
 * hardware-accelerated {@link ExerciseVectorMotionView}).
 */
public class ExerciseFullscreenDialogFragment extends DialogFragment {

    private static final String ARG_TITLE = "arg_title";
    private static final String ARG_SUBTITLE = "arg_subtitle";
    private static final String ARG_EXERCISE_QUERY = "arg_exercise_query";
    private static final String ARG_MOVEMENT_NAME = "arg_movement_name";

    public static ExerciseFullscreenDialogFragment newInstance(@NonNull String title,
                                                             @NonNull String subtitle,
                                                             @NonNull String exerciseQuery,
                                                             @NonNull String movementTypeName) {
        ExerciseFullscreenDialogFragment fragment = new ExerciseFullscreenDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title);
        args.putString(ARG_SUBTITLE, subtitle);
        args.putString(ARG_EXERCISE_QUERY, exerciseQuery);
        args.putString(ARG_MOVEMENT_NAME, movementTypeName);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_FRAME, R.style.Theme_GymCore);
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog != null && dialog.getWindow() != null) {
            Window window = dialog.getWindow();
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_exercise_fullscreen, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        View root = view.findViewById(R.id.rootExerciseFullscreen);
        if (root != null) {
            final int baseL = root.getPaddingLeft();
            final int baseT = root.getPaddingTop();
            final int baseR = root.getPaddingRight();
            final int baseB = root.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
                Insets bars = windowInsets.getInsets(
                        WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                v.setPadding(baseL + bars.left, baseT + bars.top, baseR + bars.right, baseB + bars.bottom);
                return windowInsets;
            });
            ViewCompat.requestApplyInsets(root);
        }

        Bundle args = getArguments();
        String title = args != null ? args.getString(ARG_TITLE, "") : "";
        String subtitle = args != null ? args.getString(ARG_SUBTITLE, "") : "";
        String queryName = args != null ? args.getString(ARG_EXERCISE_QUERY, "") : "";
        String movementName = args != null ? args.getString(ARG_MOVEMENT_NAME, "") : "";

        TextView tvTitle = view.findViewById(R.id.tvFullscreenTitle);
        TextView tvSubtitle = view.findViewById(R.id.tvFullscreenSubtitle);
        MaterialButton btnResetZoom = view.findViewById(R.id.btnFullscreenResetZoom);
        MaterialButton btnClose = view.findViewById(R.id.btnFullscreenClose);
        ZoomableFrameLayout zoomContainer = view.findViewById(R.id.zoomExerciseContainer);
        ExerciseVectorMotionView motionView = view.findViewById(R.id.viewFullscreenVectorMotion);
        LottieAnimationView lottieView = view.findViewById(R.id.lottieFullscreenMedia);
        ImageView ivAnimated = view.findViewById(R.id.ivFullscreenAnimatedMedia);
        ProgressBar progressBar = view.findViewById(R.id.progressFullscreenMedia);

        tvTitle.setText(title);
        if (subtitle.isEmpty()) {
            tvSubtitle.setVisibility(View.GONE);
        } else {
            tvSubtitle.setText(subtitle);
            tvSubtitle.setVisibility(View.VISIBLE);
        }

        ExerciseGuide guide = ExerciseCatalogMatcher.findBestMatch(context, queryName);
        ExerciseVectorMotionView.MovementType movementType =
                ExerciseVectorMotionView.MovementType.fromMotionTypeOrFallback(
                        movementName, guide != null ? guide.animationAsset : null);

        ExerciseGuideBottomSheet.bindExerciseMediaPlayer(
                this, context, guide, movementType,
                lottieView, ivAnimated, motionView, progressBar);

        UiHelper.attachPressAnimation(btnResetZoom, btnClose);
        btnResetZoom.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            zoomContainer.resetZoom();
        });
        btnClose.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            dismiss();
        });
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);
    }
}
