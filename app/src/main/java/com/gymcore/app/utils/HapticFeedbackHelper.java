package com.gymcore.app.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageButton;

import androidx.core.content.ContextCompat;

import com.gymcore.app.R;

public final class HapticFeedbackHelper {
    private static final long TOUCH_HAPTIC_DEBOUNCE_MS = 40L;
    private static final long TOUCH_HAPTIC_DURATION_MS = 12L;
    private static final int TOUCH_HAPTIC_AMPLITUDE = 80;
    private static long lastTouchHapticUptimeMs = 0L;

    private HapticFeedbackHelper() {}

    public static void enableGlobalTouchHaptics(View rootView) {
        if (rootView == null) {
            return;
        }
        attachTouchHapticsRecursively(rootView);

        if (!Boolean.TRUE.equals(rootView.getTag(R.id.tag_global_haptic_observer))) {
            rootView.setTag(R.id.tag_global_haptic_observer, Boolean.TRUE);
            ViewTreeObserver observer = rootView.getViewTreeObserver();
            if (observer != null && observer.isAlive()) {
                observer.addOnGlobalLayoutListener(() -> attachTouchHapticsRecursively(rootView));
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private static void attachTouchHapticsRecursively(View view) {
        if (view == null) {
            return;
        }
        if (shouldAttachTouchHaptic(view)
                && !Boolean.TRUE.equals(view.getTag(R.id.tag_global_haptic_attached))) {
            view.setTag(R.id.tag_global_haptic_attached, Boolean.TRUE);
            view.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    triggerTouchFeedback(v);
                }
                return false;
            });
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int childCount = group.getChildCount();
            for (int i = 0; i < childCount; i++) {
                attachTouchHapticsRecursively(group.getChildAt(i));
            }
        }
    }

    private static boolean shouldAttachTouchHaptic(View view) {
        if (view instanceof EditText) {
            return false;
        }
        return view.hasOnClickListeners()
                || view instanceof Button
                || view instanceof ImageButton
                || view instanceof CompoundButton;
    }

    public static void triggerTouchFeedback(View view) {
        if (view == null || !view.isEnabled()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastTouchHapticUptimeMs < TOUCH_HAPTIC_DEBOUNCE_MS) {
            return;
        }
        lastTouchHapticUptimeMs = now;

        Context context = view.getContext();
        if (context != null) {
            try {
                Vibrator vibrator = getVibrator(context);
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        int safeAmplitude = vibrator.hasAmplitudeControl()
                                ? TOUCH_HAPTIC_AMPLITUDE
                                : VibrationEffect.DEFAULT_AMPLITUDE;
                        vibrator.vibrate(VibrationEffect.createOneShot(TOUCH_HAPTIC_DURATION_MS, safeAmplitude));
                    } else {
                        vibrator.vibrate(TOUCH_HAPTIC_DURATION_MS);
                    }
                    return;
                }
            } catch (Exception ignored) {
                // Fall back to View haptic feedback below
            }
        }
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    public static boolean wasRecentTouchHaptic(long windowMs) {
        return SystemClock.uptimeMillis() - lastTouchHapticUptimeMs < windowMs;
    }

    public static void setCompleted(Context context) {
        pulse(context, 35);
    }

    public static void primaryAction(Context context) {
        pulse(context, 28);
    }

    public static void cardTap(Context context) {
        pulse(context, 14);
    }

    public static void chipSelected(Context context) {
        pulse(context, 12);
    }

    public static void personalRecord(Context context) {
        vibrate(context, new long[]{0, 45, 70, 45});
    }

    public static void timerAdjusted(Context context) {
        pulse(context, 20);
    }

    public static void tabChanged(Context context) {
        pulse(context, 18);
    }

    public static void dragStarted(Context context) {
        pulse(context, 45);
    }

    private static void pulse(Context context, long durationMillis) {
        vibrate(context, new long[]{0, durationMillis});
    }

    private static Vibrator getVibrator(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            if (manager != null) {
                return manager.getDefaultVibrator();
            }
        }
        return ContextCompat.getSystemService(context, Vibrator.class);
    }

    private static void vibrate(Context context, long[] pattern) {
        Vibrator vibrator = getVibrator(context);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            long[] timings = pattern.clone();
            int[] amplitudes = new int[timings.length];
            for (int i = 0; i < amplitudes.length; i++) {
                amplitudes[i] = i % 2 == 0 ? 0 : VibrationEffect.DEFAULT_AMPLITUDE;
            }
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1));
        } else {
            vibrator.vibrate(pattern, -1);
        }
    }
}
