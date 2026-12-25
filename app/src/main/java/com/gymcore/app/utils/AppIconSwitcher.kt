package com.gymcore.app.utils

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Switches the launcher icon between dark and light adaptive icon aliases
 * using PackageManager.DONT_KILL_APP without touching running services or drafts.
 */
object AppIconSwitcher {

    private const val ALIAS_DARK = "com.gymcore.app.MainActivityDark"
    private const val ALIAS_LIGHT = "com.gymcore.app.MainActivityLight"

    @JvmStatic
    fun applyIconForTheme(context: Context, isDarkTheme: Boolean) {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val darkAlias = ComponentName(appContext, ALIAS_DARK)
        val lightAlias = ComponentName(appContext, ALIAS_LIGHT)

        val darkState = pm.getComponentEnabledSetting(darkAlias)
        val lightState = pm.getComponentEnabledSetting(lightAlias)

        val darkCurrentlyEnabled = darkState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (darkState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT &&
                lightState != PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        val lightCurrentlyEnabled = lightState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        if (isDarkTheme && darkCurrentlyEnabled && !lightCurrentlyEnabled) return
        if (!isDarkTheme && lightCurrentlyEnabled && !darkCurrentlyEnabled) return

        pm.setComponentEnabledSetting(
            darkAlias,
            if (isDarkTheme) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            lightAlias,
            if (isDarkTheme) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}
