package com.gymcore.app;

import android.app.Application;

import com.gymcore.app.utils.ThemePreferences;

public class GymCoreApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ThemePreferences.applySavedTheme(this);
    }
}
