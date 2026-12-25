package com.gymcore.app.utils;

import androidx.appcompat.app.AppCompatDelegate;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ThemePreferencesTest {

    @Test
    public void fromStorageKey_parsesKnownValuesAndFallsBackToSystem() {
        assertEquals(ThemePreferences.ThemeMode.SYSTEM,
                ThemePreferences.ThemeMode.fromStorageKey(null));
        assertEquals(ThemePreferences.ThemeMode.SYSTEM,
                ThemePreferences.ThemeMode.fromStorageKey(""));
        assertEquals(ThemePreferences.ThemeMode.SYSTEM,
                ThemePreferences.ThemeMode.fromStorageKey("UNKNOWN"));
        assertEquals(ThemePreferences.ThemeMode.DARK,
                ThemePreferences.ThemeMode.fromStorageKey("dark"));
        assertEquals(ThemePreferences.ThemeMode.DARK,
                ThemePreferences.ThemeMode.fromStorageKey(" DARK "));
        assertEquals(ThemePreferences.ThemeMode.LIGHT,
                ThemePreferences.ThemeMode.fromStorageKey("light"));
    }

    @Test
    public void resolveIsDark_respectsExplicitDarkLightAndSystem() {
        assertTrue(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.DARK, false));
        assertTrue(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.DARK, true));

        assertFalse(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.LIGHT, false));
        assertFalse(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.LIGHT, true));

        assertFalse(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.SYSTEM, false));
        assertTrue(ThemePreferences.resolveIsDark(ThemePreferences.ThemeMode.SYSTEM, true));
    }

    @Test
    public void themeModes_mapToExpectedAppCompatNightModes() {
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                ThemePreferences.ThemeMode.SYSTEM.nightMode);
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES,
                ThemePreferences.ThemeMode.DARK.nightMode);
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO,
                ThemePreferences.ThemeMode.LIGHT.nightMode);
    }
}
