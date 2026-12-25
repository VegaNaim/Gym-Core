package com.gymcore.app.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.gymcore.app.R;

/**
 * Manages Gym Core's user-selected visual theme (SYSTEM / DARK / LIGHT),
 * persists it in SharedPreferences, applies AppCompatDelegate night mode,
 * updates system bar contrast, and notifies Jetpack Compose immediately.
 */
public final class ThemePreferences {

    public enum ThemeMode {
        SYSTEM("SYSTEM", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        DARK("DARK", AppCompatDelegate.MODE_NIGHT_YES),
        LIGHT("LIGHT", AppCompatDelegate.MODE_NIGHT_NO);

        public final String storageKey;
        public final int nightMode;

        ThemeMode(@NonNull String storageKey, int nightMode) {
            this.storageKey = storageKey;
            this.nightMode = nightMode;
        }

        @NonNull
        public static ThemeMode fromStorageKey(@Nullable String raw) {
            if (raw == null) {
                return SYSTEM;
            }
            String clean = raw.trim().toUpperCase(java.util.Locale.US);
            if ("DARK".equals(clean)) {
                return DARK;
            }
            if ("LIGHT".equals(clean)) {
                return LIGHT;
            }
            return SYSTEM;
        }
    }

    private static final String PREFS_NAME = "gym_core_theme_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";

    private static final MutableLiveData<ThemeMode> LIVE_MODE = new MutableLiveData<>(ThemeMode.SYSTEM);

    private ThemePreferences() {
    }

    @NonNull
    public static ThemeMode getThemeMode(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        ThemeMode mode = ThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageKey));
        if (LIVE_MODE.getValue() != mode) {
            LIVE_MODE.postValue(mode);
        }
        return mode;
    }

    public static void setThemeMode(@NonNull Context context, @NonNull ThemeMode mode) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_THEME_MODE, mode.storageKey).apply();
        LIVE_MODE.postValue(mode);
        AppCompatDelegate.setDefaultNightMode(mode.nightMode);
        int uiMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean systemDark = uiMode == Configuration.UI_MODE_NIGHT_YES;
        AppIconSwitcher.applyIconForTheme(context, resolveIsDark(mode, systemDark));
    }

    public static void applySavedTheme(@NonNull Context context) {
        ThemeMode mode = getThemeMode(context);
        LIVE_MODE.postValue(mode);
        AppCompatDelegate.setDefaultNightMode(mode.nightMode);
        int uiMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean systemDark = uiMode == Configuration.UI_MODE_NIGHT_YES;
        AppIconSwitcher.applyIconForTheme(context, resolveIsDark(mode, systemDark));
    }

    @NonNull
    public static LiveData<ThemeMode> observeThemeMode() {
        return LIVE_MODE;
    }

    /** Pure JVM-testable resolution of dark theme state. */
    public static boolean resolveIsDark(@NonNull ThemeMode mode, boolean systemIsDark) {
        switch (mode) {
            case DARK:
                return true;
            case LIGHT:
                return false;
            case SYSTEM:
            default:
                return systemIsDark;
        }
    }

    public static boolean isDarkActive(@NonNull Context context) {
        int uiMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean systemDark = uiMode == Configuration.UI_MODE_NIGHT_YES;
        return resolveIsDark(getThemeMode(context), systemDark);
    }

    public static void applySystemBars(@Nullable Activity activity, boolean isDark) {
        if (activity == null) {
            return;
        }
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        int bgColor = isDark ? 0xFF000000 : ContextCompat.getColor(activity, R.color.bg_primary);
        window.setStatusBarColor(bgColor);
        window.setNavigationBarColor(bgColor);
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(!isDark);
        controller.setAppearanceLightNavigationBars(!isDark);
    }

    public static int getLabelRes(@NonNull ThemeMode mode) {
        switch (mode) {
            case DARK:
                return R.string.theme_option_dark;
            case LIGHT:
                return R.string.theme_option_light;
            case SYSTEM:
            default:
                return R.string.theme_option_system;
        }
    }
}
