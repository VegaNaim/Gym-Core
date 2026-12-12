package com.gymcore.app.utils;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

public class UnitConverter {

    public static final String UNIT_KG = "KG";
    public static final String UNIT_LB = "LB";

    private static final double KG_TO_LB = 2.20462262185;
    private static final double LB_TO_KG = 0.45359237;

    private static final String PREFS_NAME = "gym_core_prefs";
    private static final String KEY_UNIT = "unit_system";

    public static String getPreferredUnit(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_UNIT, UNIT_KG);
    }

    public static void setPreferredUnit(Context context, String unit) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_UNIT, UNIT_LB.equals(unit) ? UNIT_LB : UNIT_KG).apply();
    }

    public static double fromStorageKg(double weightKg, String unit) {
        if (UNIT_LB.equals(unit)) {
            return weightKg * KG_TO_LB;
        }
        return weightKg;
    }

    public static double toStorageKg(double userInputWeight, String unit) {
        if (UNIT_LB.equals(unit)) {
            return userInputWeight * LB_TO_KG;
        }
        return userInputWeight;
    }

    public static String formatWeight(double weightKg, String unit) {
        double value = fromStorageKg(weightKg, unit);
        String suffix = UNIT_LB.equals(unit) ? "lb" : "kg";
        return String.format(Locale.US, "%.1f %s", value, suffix);
    }

    public static double calculateVolumeKg(double weightKg, int reps) {
        if (weightKg <= 0 || reps <= 0) return 0.0;
        return weightKg * reps;
    }

    public static double calculateEpley1RMKg(double weightKg, int reps) {
        if (weightKg <= 0 || reps <= 0) return 0.0;
        if (reps == 1) return weightKg;
        return weightKg * (1.0 + (reps / 30.0));
    }

    public static String formatDuration(long totalSeconds) {
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
    }
}