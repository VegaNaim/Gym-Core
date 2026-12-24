package com.gymcore.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Gym Core typographic hierarchy mirroring res/values/styles.xml with tabular
 * numerals ("tnum") for weights, reps, timers, percentages, and data tables.
 */
object GymCoreTextStyles {
    val DisplayMetric = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontFeatureSettings = "tnum"
    )

    val SectionTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    val CardTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    )

    val BodyCompact = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 16.sp
    )

    val CaptionMuted = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 14.sp
    )

    val TabularMetric = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    )
}

val GymCoreTypography = Typography(
    displaySmall = GymCoreTextStyles.DisplayMetric,
    titleMedium = GymCoreTextStyles.CardTitle,
    titleSmall = GymCoreTextStyles.SectionTitle,
    bodyMedium = GymCoreTextStyles.BodyCompact,
    bodySmall = GymCoreTextStyles.CaptionMuted,
    labelMedium = GymCoreTextStyles.TabularMetric
)
