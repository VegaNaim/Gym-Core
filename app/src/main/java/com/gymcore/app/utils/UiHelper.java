package com.gymcore.app.utils;

import android.content.Context;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class UiHelper {

    public static void applyNotchSafePadding(AppCompatActivity activity, View rootView) {
        EdgeToEdge.enable(
                activity,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );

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
    }

    public static void vibrateClick(Context context) {
        triggerVibration(context, 22, 130);
    }

    public static void vibrateSuccess(Context context) {
        triggerVibration(context, 40, 190);
    }

    public static void vibrateTimerEnd(Context context) {
        try {
            Vibrator vibrator = getVibrator(context);
            if (vibrator == null || !vibrator.hasVibrator()) return;

            // Sincronizado con las tres secuencias: (4 bips) + pausa + (4 bips) + pausa + (4 bips)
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
                    0L, 180L, 360L, 540L,       // Primera secuencia
                    1000L, 1180L, 1360L, 1540L, // Segunda secuencia
                    2000L, 2180L, 2360L, 2540L  // Tercera secuencia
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