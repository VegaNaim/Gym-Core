package com.gymcore.app.utils;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.core.content.ContextCompat;

public final class HapticFeedbackHelper {
    private HapticFeedbackHelper() {}

    public static void setCompleted(Context context) {
        pulse(context, 35);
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

    private static void vibrate(Context context, long[] pattern) {
        Vibrator vibrator = ContextCompat.getSystemService(context, Vibrator.class);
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
