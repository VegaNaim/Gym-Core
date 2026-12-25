package com.gymcore.app.utils;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;

/**
 * Switches the launcher icon between dark and light adaptive icon aliases
 * using PackageManager.DONT_KILL_APP without touching running services or drafts.
 */
public final class AppIconSwitcher {

    private static final String ALIAS_DARK = "com.gymcore.app.MainActivityDark";
    private static final String ALIAS_LIGHT = "com.gymcore.app.MainActivityLight";

    private AppIconSwitcher() {
    }

    public static void applyIconForTheme(@NonNull Context context, boolean isDarkTheme) {
        Context appContext = context.getApplicationContext();
        PackageManager pm = appContext.getPackageManager();
        ComponentName darkAlias = new ComponentName(appContext, ALIAS_DARK);
        ComponentName lightAlias = new ComponentName(appContext, ALIAS_LIGHT);

        int darkState = pm.getComponentEnabledSetting(darkAlias);
        int lightState = pm.getComponentEnabledSetting(lightAlias);

        boolean darkCurrentlyEnabled = darkState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (darkState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                && lightState != PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        boolean lightCurrentlyEnabled = lightState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;

        if (isDarkTheme && darkCurrentlyEnabled && !lightCurrentlyEnabled) {
            return;
        }
        if (!isDarkTheme && lightCurrentlyEnabled && !darkCurrentlyEnabled) {
            return;
        }

        pm.setComponentEnabledSetting(
                darkAlias,
                isDarkTheme
                        ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
        );
        pm.setComponentEnabledSetting(
                lightAlias,
                isDarkTheme
                        ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
        );
    }
}
