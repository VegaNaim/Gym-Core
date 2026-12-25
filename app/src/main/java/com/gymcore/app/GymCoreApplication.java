package com.gymcore.app;

import android.app.Application;
import android.content.res.Configuration;

import androidx.annotation.NonNull;

import com.gymcore.app.utils.AppIconSwitcher;
import com.gymcore.app.utils.ThemePreferences;

public class GymCoreApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ThemePreferences.applySavedTheme(this);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (ThemePreferences.getThemeMode(this) == ThemePreferences.ThemeMode.SYSTEM) {
            boolean systemDark = (newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            AppIconSwitcher.applyIconForTheme(this, systemDark);
        }
    }
}
