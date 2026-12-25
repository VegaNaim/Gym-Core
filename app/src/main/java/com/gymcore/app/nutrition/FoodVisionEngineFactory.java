package com.gymcore.app.nutrition;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Safely constructs on-device food vision engines while preserving {@code minSdk 24} compatibility.
 * {@link GeminiNanoEngine} is only referenced and instantiated when {@code Build.VERSION.SDK_INT >= 26}.
 */
public final class FoodVisionEngineFactory {

    private static final String TAG = "FoodVisionFactory";

    private FoodVisionEngineFactory() {
    }

    @Nullable
    public static FoodVisionEngine createGeminiNanoEngineOrNull(
            @NonNull Context appContext,
            @NonNull AtomicBoolean foregroundFlag
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        try {
            return new GeminiNanoEngine(() ->
                    foregroundFlag.get() && isProcessInForeground(appContext));
        } catch (Exception e) {
            Log.w(TAG, "Unable to create GeminiNanoEngine: " + e.getMessage(), e);
            return null;
        } catch (LinkageError e) {
            Log.e(TAG, "Linkage error creating GeminiNanoEngine: " + e.getMessage(), e);
            return null;
        }
    }

    @NonNull
    public static FoodVisionEngine createLabelingEngine() {
        return new LabelingEngine();
    }

    public static boolean isProcessInForeground(@NonNull Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) {
                return true;
            }
            List<ActivityManager.RunningAppProcessInfo> processes = am.getRunningAppProcesses();
            if (processes == null) {
                return true;
            }
            String pkg = context.getPackageName();
            for (ActivityManager.RunningAppProcessInfo info : processes) {
                if (pkg.equals(info.processName)) {
                    return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
                }
            }
            return false;
        } catch (Exception e) {
            Log.w(TAG, "Failed checking process foreground state: " + e.getMessage());
            return true;
        }
    }
}
