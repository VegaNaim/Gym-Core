package com.gymcore.app.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.gymcore.app.R;
import com.gymcore.app.billing.EntitlementsManager;

/**
 * Single unified accumulated-period selector for the Analytics screen.
 * Synchronizes training charts, muscle heat map/radar, and body measurements
 * while preserving Free/Pro gating via {@link EntitlementsManager}.
 */
public enum AnalyticsPeriodRange {
    DAYS_7(
            "DAYS_7",
            R.string.body_measurements_range_7d,
            "WEEK",
            MuscleVolumeCalculator.TimeRange.DAYS_7,
            BodyMeasurementAnalytics.TimeRange.DAYS_7,
            EntitlementsManager.Feature.WEEK_ANALYTICS
    ),
    DAYS_30(
            "DAYS_30",
            R.string.body_measurements_range_30d,
            "MONTH",
            MuscleVolumeCalculator.TimeRange.DAYS_30,
            BodyMeasurementAnalytics.TimeRange.DAYS_30,
            EntitlementsManager.Feature.MONTH_ANALYTICS
    ),
    MONTHS_3(
            "MONTHS_3",
            R.string.body_measurements_range_3m,
            "MONTHS_3",
            MuscleVolumeCalculator.TimeRange.MONTHS_3,
            BodyMeasurementAnalytics.TimeRange.MONTHS_3,
            EntitlementsManager.Feature.MONTH_ANALYTICS
    ),
    YEAR_1(
            "YEAR_1",
            R.string.body_measurements_range_1y,
            "YEAR",
            MuscleVolumeCalculator.TimeRange.YEAR_1,
            BodyMeasurementAnalytics.TimeRange.YEAR_1,
            EntitlementsManager.Feature.YEAR_ANALYTICS
    ),
    ALL(
            "ALL",
            R.string.body_measurements_range_all,
            "ALL",
            MuscleVolumeCalculator.TimeRange.ALL,
            BodyMeasurementAnalytics.TimeRange.ALL,
            EntitlementsManager.Feature.YEAR_ANALYTICS
    );

    @NonNull
    public final String key;
    @StringRes
    public final int labelRes;
    @NonNull
    public final String trainingPeriodKey;
    @NonNull
    public final MuscleVolumeCalculator.TimeRange muscleRange;
    @NonNull
    public final BodyMeasurementAnalytics.TimeRange bodyRange;
    @NonNull
    public final EntitlementsManager.Feature trainingFeature;

    AnalyticsPeriodRange(@NonNull String key,
                         @StringRes int labelRes,
                         @NonNull String trainingPeriodKey,
                         @NonNull MuscleVolumeCalculator.TimeRange muscleRange,
                         @NonNull BodyMeasurementAnalytics.TimeRange bodyRange,
                         @NonNull EntitlementsManager.Feature trainingFeature) {
        this.key = key;
        this.labelRes = labelRes;
        this.trainingPeriodKey = trainingPeriodKey;
        this.muscleRange = muscleRange;
        this.bodyRange = bodyRange;
        this.trainingFeature = trainingFeature;
    }

    public boolean isTrainingUnlocked(boolean isProUser) {
        return EntitlementsManager.hasAccess(trainingFeature, isProUser, false);
    }

    @NonNull
    public static AnalyticsPeriodRange fromKey(@Nullable String raw) {
        if (raw == null) {
            return DAYS_7;
        }
        String clean = raw.trim();
        for (AnalyticsPeriodRange range : values()) {
            if (range.key.equalsIgnoreCase(clean) || range.name().equalsIgnoreCase(clean)) {
                return range;
            }
        }
        return DAYS_7;
    }
}
