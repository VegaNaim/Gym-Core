package com.gymcore.app.utils;

import android.animation.LayoutTransition;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.gymcore.app.R;

public class UiHelper {

    public static void applyNotchSafePadding(AppCompatActivity activity, View rootView) {
        if (activity == null || rootView == null) {
            return;
        }

        boolean isNightMode = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        SystemBarStyle barStyle = isNightMode
                ? SystemBarStyle.dark(Color.TRANSPARENT)
                : SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT);
        EdgeToEdge.enable(activity, barStyle, barStyle);

        WindowInsetsControllerCompat insetsController =
                WindowCompat.getInsetsController(activity.getWindow(), activity.getWindow().getDecorView());
        if (insetsController != null) {
            insetsController.setAppearanceLightStatusBars(!isNightMode);
            insetsController.setAppearanceLightNavigationBars(!isNightMode);
        }

        final int baseLeft = rootView.getPaddingLeft();
        final int baseTop = rootView.getPaddingTop();
        final int baseRight = rootView.getPaddingRight();
        final int baseBottom = rootView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
                            | WindowInsetsCompat.Type.ime()
            );
            v.setPadding(
                    baseLeft + insets.left,
                    baseTop + insets.top,
                    baseRight + insets.right,
                    baseBottom + insets.bottom
            );
            return WindowInsetsCompat.CONSUMED;
        });

        HapticFeedbackHelper.enableGlobalTouchHaptics(rootView);
    }

    public static void enableSmoothLayoutTransitions(ViewGroup container) {
        if (container == null) {
            return;
        }
        LayoutTransition transition = new LayoutTransition();
        transition.setDuration(220L);
        transition.setInterpolator(LayoutTransition.APPEARING, new OvershootInterpolator(0.75f));
        transition.setInterpolator(LayoutTransition.DISAPPEARING, new FastOutSlowInInterpolator());
        transition.setInterpolator(LayoutTransition.CHANGE_APPEARING, new FastOutSlowInInterpolator());
        transition.setInterpolator(LayoutTransition.CHANGE_DISAPPEARING, new FastOutSlowInInterpolator());
        container.setLayoutTransition(transition);
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachPressAnimation(View... views) {
        if (views == null) {
            return;
        }
        for (View view : views) {
            if (view == null) {
                continue;
            }
            view.setTag(R.id.tag_global_haptic_attached, Boolean.TRUE);
            view.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    HapticFeedbackHelper.triggerTouchFeedback(v);
                    v.animate()
                            .scaleX(0.96f)
                            .scaleY(0.96f)
                            .setDuration(90L)
                            .setInterpolator(new FastOutSlowInInterpolator())
                            .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(160L)
                            .setInterpolator(new OvershootInterpolator(1.25f))
                            .start();
                }
                return false;
            });
        }
    }

    public static void animateProgressBar(ProgressBar bar, int targetProgress) {
        if (bar == null) {
            return;
        }
        int clamped = Math.max(0, Math.min(bar.getMax(), targetProgress));
        ObjectAnimator animator = ObjectAnimator.ofInt(bar, "progress", bar.getProgress(), clamped);
        animator.setDuration(420L);
        animator.setInterpolator(new FastOutSlowInInterpolator());
        animator.start();
    }

    public static void showToast(Context context, String message) {
        showToast(context, message, Toast.LENGTH_SHORT);
    }

    public static void showToast(Context context, String message, int duration) {
        if (context == null || message == null) {
            return;
        }
        try {
            View layout = LayoutInflater.from(context).inflate(R.layout.layout_custom_toast, null);
            TextView tv = layout.findViewById(R.id.tvToastMessage);
            tv.setText(message);
            Toast toast = new Toast(context.getApplicationContext());
            toast.setDuration(duration);
            int yOffset = Math.round(132 * context.getResources().getDisplayMetrics().density);
            toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, yOffset);
            toast.setView(layout);
            toast.show();
        } catch (Exception ignored) {
            Toast.makeText(context, message, duration).show();
        }
    }

    public static void showTopToast(Context context, String message) {
        if (context == null || message == null) {
            return;
        }
        try {
            View layout = LayoutInflater.from(context).inflate(R.layout.layout_custom_toast, null);
            TextView tv = layout.findViewById(R.id.tvToastMessage);
            tv.setText(message);
            Toast toast = new Toast(context.getApplicationContext());
            toast.setDuration(Toast.LENGTH_SHORT);
            int yOffset = Math.round(68 * context.getResources().getDisplayMetrics().density);
            toast.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, yOffset);
            toast.setView(layout);
            toast.show();
        } catch (Exception ignored) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        }
    }

    public static void vibrateClick(Context context) {
        if (HapticFeedbackHelper.wasRecentTouchHaptic(220L)) {
            return;
        }
        triggerVibration(context, 22, 130);
    }

    public static void vibrateSuccess(Context context) {
        triggerVibration(context, 40, 190);
    }

    public static void vibrateTimerEnd(Context context) {
        try {
            Vibrator vibrator = getVibrator(context);
            if (vibrator == null || !vibrator.hasVibrator()) return;

            long[] pattern = {
                    0, 100, 80, 100, 80, 100, 80, 100,
                    360,
                    100, 80, 100, 80, 100, 80, 100,
                    360,
                    100, 80, 100, 80, 100, 80, 100
            };
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                vibrator.vibrate(pattern, -1);
            }
        } catch (Exception ignored) {
        }
    }

    private static void triggerVibration(Context context, long durationMs, int amplitude) {
        try {
            Vibrator vibrator = getVibrator(context);
            if (vibrator == null || !vibrator.hasVibrator()) return;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int safeAmp = vibrator.hasAmplitudeControl() ? amplitude : VibrationEffect.DEFAULT_AMPLITUDE;
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, safeAmp));
            } else {
                vibrator.vibrate(durationMs);
            }
        } catch (Exception ignored) {
        }
    }

    private static Vibrator getVibrator(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return vm != null ? vm.getDefaultVibrator() : null;
        }
        return (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
    }

    // Temporizador clásico: 3 secuencias seguidas de 4 bips
    public static void playTimerFinishedSound(Context context) {
        vibrateTimerEnd(context);
        try {
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
            final Handler handler = new Handler(Looper.getMainLooper());

            long[] beepDelays = {
                    0L, 180L, 360L, 540L,
                    1000L, 1180L, 1360L, 1540L,
                    2000L, 2180L, 2360L, 2540L
            };

            for (long delayMs : beepDelays) {
                handler.postDelayed(() -> {
                    try {
                        tg.startTone(ToneGenerator.TONE_PROP_BEEP, 100);
                    } catch (Exception ignored) {
                    }
                }, delayMs);
            }

            handler.postDelayed(() -> {
                try {
                    tg.release();
                } catch (Exception ignored) {
                }
            }, 2900L);
        } catch (Exception ignored) {
        }
    }
}
