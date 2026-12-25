package com.gymcore.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * High-contrast Neon palette for Gym Core, 1-to-1 synchronized with
 * res/values/colors.xml (Light) and res/values-night/colors.xml (Dark).
 */
object GymCoreColors {
    // Light high-contrast tokens
    val LightBgPrimary = Color(0xFFFAFAFC)
    val LightSurfaceCard = Color(0xFFFFFFFF)
    val LightSurfaceElevated = Color(0xFFF2F2F7)
    val LightBorderSubtle = Color(0xFFE2E2EC)
    val LightTextPrimary = Color(0xFF09090B)
    val LightTextSecondary = Color(0xFF3F3F46)
    val LightTextMuted = Color(0xFF6B6B76)
    val LightSecondaryBtnBg = Color(0xFFF2F2F7)
    val LightSecondaryBtnStroke = Color(0xFFD4D4E0)
    val LightNavPillActive = Color(0xFFE5E5F0)
    val LightCompletedSetBg = Color(0xFFE8FDF3)

    // Light vivid semantic accents
    val LightAccentWorkout = Color(0xFF0070F3)
    val LightAccentNutrition = Color(0xFF00B86B)
    val LightOnAccentNutrition = Color(0xFFFFFFFF)
    val LightAccentAnalytics = Color(0xFF7C2AE8)
    val LightAccentPro = Color(0xFFE6A800)
    val LightSecondaryOrange = Color(0xFFEA580C)
    val LightPositiveGain = Color(0xFF00B86B)
    val LightNegativeDrop = Color(0xFFE11D48)

    // Dark pure-black / deep-charcoal tokens with crisp white text
    val DarkBgPrimary = Color(0xFF000000)
    val DarkSurfaceCard = Color(0xFF08080A)
    val DarkSurfaceElevated = Color(0xFF121218)
    val DarkBorderSubtle = Color(0xFF22222C)
    val DarkTextPrimary = Color(0xFFFFFFFF)
    val DarkTextSecondary = Color(0xFFD4D4DD)
    val DarkTextMuted = Color(0xFF8E8E9E)
    val DarkPrimaryCta = Color(0xFFFFFFFF)
    val DarkSecondaryBtnBg = Color(0xFF14141B)
    val DarkSecondaryBtnStroke = Color(0xFF2C2C38)
    val DarkNavPillActive = Color(0xFF1C1C26)
    val DarkCompletedSetBg = Color(0xFF06291D)

    // Dark vivid neon semantic accents
    val DarkAccentWorkout = Color(0xFF00B4FF)
    val DarkAccentNutrition = Color(0xFF00F59B)
    val DarkOnAccentNutrition = Color(0xFF000000)
    val DarkAccentAnalytics = Color(0xFFB55CFF)
    val DarkAccentPro = Color(0xFFFFD600)
    val DarkSecondaryOrange = Color(0xFFFF7A00)
    val DarkPositiveGain = Color(0xFF00F59B)
    val DarkNegativeDrop = Color(0xFFFF2E54)
}
