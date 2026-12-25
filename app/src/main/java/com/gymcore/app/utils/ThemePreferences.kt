package com.gymcore.app.utils

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.gymcore.app.R
import java.util.Locale

/**
 * Manages Gym Core's user-selected visual theme (SYSTEM / DARK / LIGHT),
 * persists it in SharedPreferences, applies AppCompatDelegate night mode,
 * updates system bar contrast, and notifies Jetpack Compose immediately.
 */
object ThemePreferences {

    enum class ThemeMode(
        @JvmField val storageKey: String,
        @JvmField val nightMode: Int
    ) {
        SYSTEM("SYSTEM", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        DARK("DARK", AppCompatDelegate.MODE_NIGHT_YES),
        LIGHT("LIGHT", AppCompatDelegate.MODE_NIGHT_NO);

        companion object {
            @JvmStatic
            fun fromStorageKey(raw: String?): ThemeMode {
                if (raw == null) return SYSTEM
                return when (raw.trim().uppercase(Locale.US)) {
                    "DARK" -> DARK
                    "LIGHT" -> LIGHT
                    else -> SYSTEM
                }
            }
        }
    }

    private const val PREFS_NAME = "gym_core_theme_prefs"
    private const val KEY_THEME_MODE = "theme_mode"

    private val LIVE_MODE = MutableLiveData(ThemeMode.SYSTEM)

    @JvmStatic
    fun getThemeMode(context: Context): ThemeMode {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = ThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageKey))
        if (LIVE_MODE.value != mode) {
            LIVE_MODE.postValue(mode)
        }
        return mode
    }

    @JvmStatic
    fun setThemeMode(context: Context, mode: ThemeMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.storageKey)
            .apply()
        LIVE_MODE.postValue(mode)
        AppCompatDelegate.setDefaultNightMode(mode.nightMode)
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val systemDark = uiMode == Configuration.UI_MODE_NIGHT_YES
        AppIconSwitcher.applyIconForTheme(context, resolveIsDark(mode, systemDark))
    }

    @JvmStatic
    fun applySavedTheme(context: Context) {
        val mode = getThemeMode(context)
        LIVE_MODE.postValue(mode)
        AppCompatDelegate.setDefaultNightMode(mode.nightMode)
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val systemDark = uiMode == Configuration.UI_MODE_NIGHT_YES
        AppIconSwitcher.applyIconForTheme(context, resolveIsDark(mode, systemDark))
    }

    @JvmStatic
    fun observeThemeMode(): LiveData<ThemeMode> = LIVE_MODE

    /** Pure JVM-testable resolution of dark theme state. */
    @JvmStatic
    fun resolveIsDark(mode: ThemeMode, systemIsDark: Boolean): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemIsDark
    }

    @JvmStatic
    fun isDarkActive(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val systemDark = uiMode == Configuration.UI_MODE_NIGHT_YES
        return resolveIsDark(getThemeMode(context), systemDark)
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun applySystemBars(activity: Activity?, isDark: Boolean) {
        val window = activity?.window ?: return
        val bgColor = if (isDark) 0xFF000000.toInt() else ContextCompat.getColor(activity, R.color.bg_primary)
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }

    @JvmStatic
    fun getLabelRes(mode: ThemeMode): Int = when (mode) {
        ThemeMode.DARK -> R.string.theme_option_dark
        ThemeMode.LIGHT -> R.string.theme_option_light
        ThemeMode.SYSTEM -> R.string.theme_option_system
    }
}
