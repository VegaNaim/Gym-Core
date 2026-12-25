package com.gymcore.app

import android.app.Application
import android.content.res.Configuration
import com.gymcore.app.utils.AppIconSwitcher
import com.gymcore.app.utils.ThemePreferences

class GymCoreApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemePreferences.applySavedTheme(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (ThemePreferences.getThemeMode(this) == ThemePreferences.ThemeMode.SYSTEM) {
            val systemDark = (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            AppIconSwitcher.applyIconForTheme(this, systemDark)
        }
    }
}
