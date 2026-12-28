package com.gymcore.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import com.gymcore.app.utils.ThemePreferences

@Immutable
data class GymCoreSemanticAccents(
    val workout: Color,
    val nutrition: Color,
    val onNutrition: Color,
    val analytics: Color,
    val pro: Color,
    val secondaryOrange: Color,
    val positiveGain: Color,
    val negativeDrop: Color,
    val borderSubtle: Color,
    val textMuted: Color,
    val completedSetBg: Color
)

private val LightSemanticAccents = GymCoreSemanticAccents(
    workout = GymCoreColors.LightAccentWorkout,
    nutrition = GymCoreColors.LightAccentNutrition,
    onNutrition = GymCoreColors.LightOnAccentNutrition,
    analytics = GymCoreColors.LightAccentAnalytics,
    pro = GymCoreColors.LightAccentPro,
    secondaryOrange = GymCoreColors.LightSecondaryOrange,
    positiveGain = GymCoreColors.LightPositiveGain,
    negativeDrop = GymCoreColors.LightNegativeDrop,
    borderSubtle = GymCoreColors.LightBorderSubtle,
    textMuted = GymCoreColors.LightTextMuted,
    completedSetBg = GymCoreColors.LightCompletedSetBg
)

private val DarkSemanticAccents = GymCoreSemanticAccents(
    workout = GymCoreColors.DarkAccentWorkout,
    nutrition = GymCoreColors.DarkAccentNutrition,
    onNutrition = GymCoreColors.DarkOnAccentNutrition,
    analytics = GymCoreColors.DarkAccentAnalytics,
    pro = GymCoreColors.DarkAccentPro,
    secondaryOrange = GymCoreColors.DarkSecondaryOrange,
    positiveGain = GymCoreColors.DarkPositiveGain,
    negativeDrop = GymCoreColors.DarkNegativeDrop,
    borderSubtle = GymCoreColors.DarkBorderSubtle,
    textMuted = GymCoreColors.DarkTextMuted,
    completedSetBg = GymCoreColors.DarkCompletedSetBg
)

val LocalGymCoreAccents = staticCompositionLocalOf { LightSemanticAccents }

private val LightColorScheme = lightColorScheme(
    primary = GymCoreColors.LightTextPrimary,
    onPrimary = GymCoreColors.LightBgPrimary,
    secondary = GymCoreColors.LightAccentWorkout,
    onSecondary = Color.White,
    tertiary = GymCoreColors.LightAccentAnalytics,
    onTertiary = Color.White,
    background = GymCoreColors.LightBgPrimary,
    onBackground = GymCoreColors.LightTextPrimary,
    surface = GymCoreColors.LightSurfaceCard,
    onSurface = GymCoreColors.LightTextPrimary,
    surfaceVariant = GymCoreColors.LightSurfaceElevated,
    onSurfaceVariant = GymCoreColors.LightTextSecondary,
    outline = GymCoreColors.LightBorderSubtle,
    outlineVariant = GymCoreColors.LightSecondaryBtnStroke,
    error = GymCoreColors.LightNegativeDrop,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = GymCoreColors.DarkPrimaryCta,
    onPrimary = GymCoreColors.DarkBgPrimary,
    secondary = GymCoreColors.DarkAccentWorkout,
    onSecondary = GymCoreColors.DarkBgPrimary,
    tertiary = GymCoreColors.DarkAccentAnalytics,
    onTertiary = GymCoreColors.DarkBgPrimary,
    background = GymCoreColors.DarkBgPrimary,
    onBackground = GymCoreColors.DarkTextPrimary,
    surface = GymCoreColors.DarkSurfaceCard,
    onSurface = GymCoreColors.DarkTextPrimary,
    surfaceVariant = GymCoreColors.DarkSurfaceElevated,
    onSurfaceVariant = GymCoreColors.DarkTextSecondary,
    outline = GymCoreColors.DarkBorderSubtle,
    outlineVariant = GymCoreColors.DarkSecondaryBtnStroke,
    error = GymCoreColors.DarkNegativeDrop,
    onError = Color.White
)

@Composable
fun GymCoreTheme(
    darkTheme: Boolean? = null,
    moduleAccent: Color? = null,
    accentSelector: ((GymCoreSemanticAccents) -> Color)? = null,
    content: @Composable () -> Unit
) {
    val inPreview = LocalInspectionMode.current
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current

    val resolvedDark = if (darkTheme != null) {
        darkTheme
    } else if (inPreview) {
        systemDark
    } else {
        val observedMode by ThemePreferences.observeThemeMode()
            .observeAsState(initial = ThemePreferences.getThemeMode(context))
        ThemePreferences.resolveIsDark(observedMode, systemDark)
    }

    if (!inPreview) {
        SideEffect {
            val activity = context.findActivity()
            ThemePreferences.applySystemBars(activity, resolvedDark)
        }
    }

    val colorScheme = if (resolvedDark) DarkColorScheme else LightColorScheme
    val accents = if (resolvedDark) DarkSemanticAccents else LightSemanticAccents
    val resolvedAccent = moduleAccent ?: accentSelector?.invoke(accents) ?: accents.workout
    val selectionColors = TextSelectionColors(
        handleColor = resolvedAccent,
        backgroundColor = resolvedAccent.copy(alpha = 0.28f)
    )

    CompositionLocalProvider(LocalGymCoreAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GymCoreTypography,
            shapes = GymCoreShapes
        ) {
            // Provide LocalTextSelectionColors INSIDE MaterialTheme so MaterialTheme's
            // internal primary-based TextSelectionColors never overwrites the module accent.
            CompositionLocalProvider(
                LocalTextSelectionColors provides selectionColors,
                content = content
            )
        }
    }
}

@Composable
fun GymCoreAccentScope(
    accent: Color,
    content: @Composable () -> Unit
) {
    SectionTextSelectionScope(accent = accent, content = content)
}

@Composable
fun SectionTextSelectionScope(
    accent: Color,
    content: @Composable () -> Unit
) {
    val selectionColors = TextSelectionColors(
        handleColor = accent,
        backgroundColor = accent.copy(alpha = 0.28f)
    )
    CompositionLocalProvider(
        LocalTextSelectionColors provides selectionColors,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
