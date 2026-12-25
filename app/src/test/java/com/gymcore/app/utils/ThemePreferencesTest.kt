package com.gymcore.app.utils

import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePreferencesTest {

    @Test
    fun fromStorageKey_parsesKnownValuesAndFallsBackToSystem() {
        assertEquals(ThemePreferences.ThemeMode.SYSTEM, ThemePreferences.ThemeMode.fromStorageKey(null))
        assertEquals(ThemePreferences.ThemeMode.SYSTEM, ThemePreferences.ThemeMode.fromStorageKey(""))
        assertEquals(ThemePreferences.ThemeMode.SYSTEM, ThemePreferences.ThemeMode.fromStorageKey("UNKNOWN"))
        assertEquals(ThemePreferences.ThemeMode.DARK, ThemePreferences.ThemeMode.fromStorageKey("dark"))
        assertEquals(ThemePreferences.ThemeMode.DARK, ThemePreferences.ThemeMode.fromStorageKey(" DARK "))
        assertEquals(ThemePreferences.ThemeMode.LIGHT, ThemePreferences.ThemeMode.fromStorageKey("light"))
    }

    @Test
    fun resolveIsDark_respectsExplicitDarkLightAndSystem() {
        assertTrue(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.DARK, false))
        assertTrue(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.DARK, true))

        assertFalse(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.LIGHT, false))
        assertFalse(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.LIGHT, true))

        assertFalse(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.SYSTEM, false))
        assertTrue(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.SYSTEM, true))
    }

    @Test
    fun themeModes_mapToExpectedAppCompatNightModes() {
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, ThemePreferences.ThemeMode.SYSTEM.nightMode)
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ThemePreferences.ThemeMode.DARK.nightMode)
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ThemePreferences.ThemeMode.LIGHT.nightMode)
    }
}
