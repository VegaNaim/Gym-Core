package com.gymcore.app.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Local anthropometric profile (height in cm, age in years, biological sex for body-fat equations)
 * editable directly inside the Body Measurements modal.
 */
public final class AnthropometricProfileStore {

    private static final String PREFS_NAME = "anthropometric_profile_v1";
    private static final String KEY_HEIGHT_CM = "height_cm";
    private static final String KEY_AGE_YEARS = "age_years";
    private static final String KEY_GENDER = "gender";

    private AnthropometricProfileStore() {
    }

    public enum Gender {
        MALE("MALE"),
        FEMALE("FEMALE");

        @NonNull
        public final String key;

        Gender(@NonNull String key) {
            this.key = key;
        }

        @NonNull
        public static Gender fromKey(@Nullable String raw) {
            if (raw != null && "FEMALE".equalsIgnoreCase(raw.trim())) {
                return FEMALE;
            }
            return MALE;
        }
    }

    public static final class Profile {
        public final double heightCm;
        public final int ageYears;
        @NonNull
        public final Gender gender;

        public Profile(double heightCm, int ageYears, @NonNull Gender gender) {
            this.heightCm = Double.isFinite(heightCm) && heightCm > 0.0 ? heightCm : 0.0;
            this.ageYears = Math.max(0, ageYears);
            this.gender = gender;
        }

        public boolean hasValidHeight() {
            return heightCm >= 100.0 && heightCm <= 250.0;
        }

        public boolean hasValidAge() {
            return ageYears >= 12 && ageYears <= 110;
        }
    }

    @NonNull
    public static Profile load(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        float height = prefs.getFloat(KEY_HEIGHT_CM, 0f);
        int age = prefs.getInt(KEY_AGE_YEARS, 0);
        Gender gender = Gender.fromKey(prefs.getString(KEY_GENDER, Gender.MALE.key));
        return new Profile(height, age, gender);
    }

    public static void save(@NonNull Context context, @NonNull Profile profile) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putFloat(KEY_HEIGHT_CM, (float) profile.heightCm)
                .putInt(KEY_AGE_YEARS, profile.ageYears)
                .putString(KEY_GENDER, profile.gender.key)
                .apply();
    }

    public static double feetInchesToCm(int feet, double inches) {
        double totalInches = (Math.max(0, feet) * 12.0) + Math.max(0.0, inches);
        return totalInches * 2.54;
    }

    public static int cmToWholeFeet(double cm) {
        if (!Double.isFinite(cm) || cm <= 0.0) {
            return 0;
        }
        double totalInches = cm / 2.54;
        return (int) Math.floor(totalInches / 12.0);
    }

    public static double cmToRemainingInches(double cm) {
        if (!Double.isFinite(cm) || cm <= 0.0) {
            return 0.0;
        }
        double totalInches = cm / 2.54;
        int feet = (int) Math.floor(totalInches / 12.0);
        return Math.max(0.0, totalInches - (feet * 12.0));
    }

    @NonNull
    public static String formatHeightDisplay(double heightCm, boolean imperial) {
        if (!Double.isFinite(heightCm) || heightCm <= 0.0) {
            return "—";
        }
        if (imperial) {
            int ft = cmToWholeFeet(heightCm);
            double in = cmToRemainingInches(heightCm);
            return String.format(Locale.US, "%d' %.1f\"", ft, in);
        }
        return String.format(Locale.US, "%.1f cm", heightCm);
    }
}
