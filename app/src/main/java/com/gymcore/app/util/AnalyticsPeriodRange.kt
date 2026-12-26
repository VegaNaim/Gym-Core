package com.gymcore.app.util

import androidx.annotation.StringRes
import com.gymcore.app.R
import com.gymcore.app.billing.EntitlementsManager

/**
 * Single unified accumulated-period selector for the Analytics screen.
 * Synchronizes training charts, muscle heat map/radar, and body measurements
 * while preserving Free/Pro gating via [EntitlementsManager].
 */
enum class AnalyticsPeriodRange(
    @JvmField val key: String,
    @JvmField @StringRes val labelRes: Int,
    @JvmField @StringRes val fullLabelRes: Int,
    @JvmField val trainingPeriodKey: String,
    @JvmField val muscleRange: MuscleVolumeCalculator.TimeRange,
    @JvmField val bodyRange: BodyMeasurementAnalytics.TimeRange,
    @JvmField val trainingFeature: EntitlementsManager.Feature
) {
    DAYS_7(
        "DAYS_7",
        R.string.body_measurements_range_7d,
        R.string.analytics_period_full_7d,
        "WEEK",
        MuscleVolumeCalculator.TimeRange.DAYS_7,
        BodyMeasurementAnalytics.TimeRange.DAYS_7,
        EntitlementsManager.Feature.WEEK_ANALYTICS
    ),
    DAYS_30(
        "DAYS_30",
        R.string.body_measurements_range_30d,
        R.string.analytics_period_full_30d,
        "MONTH",
        MuscleVolumeCalculator.TimeRange.DAYS_30,
        BodyMeasurementAnalytics.TimeRange.DAYS_30,
        EntitlementsManager.Feature.MONTH_ANALYTICS
    ),
    MONTHS_3(
        "MONTHS_3",
        R.string.body_measurements_range_3m,
        R.string.analytics_period_full_3m,
        "MONTHS_3",
        MuscleVolumeCalculator.TimeRange.MONTHS_3,
        BodyMeasurementAnalytics.TimeRange.MONTHS_3,
        EntitlementsManager.Feature.MONTH_ANALYTICS
    ),
    YEAR_1(
        "YEAR_1",
        R.string.body_measurements_range_1y,
        R.string.analytics_period_full_1y,
        "YEAR",
        MuscleVolumeCalculator.TimeRange.YEAR_1,
        BodyMeasurementAnalytics.TimeRange.YEAR_1,
        EntitlementsManager.Feature.YEAR_ANALYTICS
    ),
    ALL(
        "ALL",
        R.string.body_measurements_range_all,
        R.string.analytics_period_full_all,
        "ALL",
        MuscleVolumeCalculator.TimeRange.ALL,
        BodyMeasurementAnalytics.TimeRange.ALL,
        EntitlementsManager.Feature.YEAR_ANALYTICS
    );

    fun isTrainingUnlocked(isProUser: Boolean): Boolean =
        EntitlementsManager.hasAccess(trainingFeature, isProUser, false)

    companion object {
        @JvmStatic
        fun fromKey(raw: String?): AnalyticsPeriodRange {
            if (raw == null) return DAYS_7
            val clean = raw.trim()
            return values().firstOrNull {
                it.key.equals(clean, ignoreCase = true) || it.name.equals(clean, ignoreCase = true)
            } ?: DAYS_7
        }
    }
}
