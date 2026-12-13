package com.gymcore.app.utils;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

public class UnitConverter {

    public static final String UNIT_KG = "KG";
    public static final String UNIT_LB = "LB";
    public static final String UNIT_CM = "CM";
    public static final String UNIT_IN = "IN";

    private static final double KG_TO_LB = 2.20462262185;
    private static final double LB_TO_KG = 0.45359237;
    private static final double CM_TO_IN = 1.0 / 2.54;
    private static final double IN_TO_CM = 2.54;

    private static final String PREFS_NAME = "gym_core_prefs";
    private static final String KEY_UNIT = "unit_system";
    private static final String KEY_LENGTH_UNIT = "length_unit_system";

    public static String getPreferredUnit(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_UNIT, UNIT_KG);
    }

    public static void setPreferredUnit(Context context, String unit) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_UNIT, UNIT_LB.equals(unit) ? UNIT_LB : UNIT_KG).apply();
    }

    public static String getPreferredLengthUnit(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_LENGTH_UNIT, null);
        if (UNIT_CM.equals(saved) || UNIT_IN.equals(saved)) {
            return saved;
        }
        return UNIT_LB.equals(getPreferredUnit(context)) ? UNIT_IN : UNIT_CM;
    }

    public static void setPreferredLengthUnit(Context context, String unit) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_LENGTH_UNIT, UNIT_IN.equals(unit) ? UNIT_IN : UNIT_CM).apply();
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

    public static double fromStorageCm(double lengthCm, String lengthUnit) {
        if (UNIT_IN.equals(lengthUnit)) {
            return lengthCm * CM_TO_IN;
        }
        return lengthCm;
    }

    public static double toStorageCm(double userInputLength, String lengthUnit) {
        if (UNIT_IN.equals(lengthUnit)) {
            return userInputLength * IN_TO_CM;
        }
        return userInputLength;
    }

    public static String formatWeight(double weightKg, String unit) {
        double value = fromStorageKg(weightKg, unit);
        String suffix = UNIT_LB.equals(unit) ? "lb" : "kg";
        return String.format(Locale.US, "%.1f %s", value, suffix);
    }

    public static String formatLength(double lengthCm, String lengthUnit) {
        double value = fromStorageCm(lengthCm, lengthUnit);
        String suffix = UNIT_IN.equals(lengthUnit) ? "in" : "cm";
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