package com.gymcore.app.ui.components

import androidx.compose.ui.graphics.Color
import com.gymcore.app.ui.theme.GymCoreSemanticAccents

/**
 * Resolves the canonical neon color for each set type label (Spanish & English):
 * - Efectiva / Working: Blue (accents.workout)
 * - Drop set: Purple (accents.analytics)
 * - Calentamiento / Warm-up: Green (accents.nutrition)
 * - Al fallo / To failure: Orange (accents.secondaryOrange)
 */
fun resolveSetTypeColor(
    typeLabel: String,
    isWarmup: Boolean,
    accents: GymCoreSemanticAccents
): Color {
    if (isWarmup) return accents.nutrition
    val normalized = typeLabel.trim().lowercase()
    return when {
        normalized.contains("drop") -> accents.analytics
        normalized.contains("calent") || normalized.contains("warm") -> accents.nutrition
        normalized.contains("fallo") || normalized.contains("fail") -> accents.secondaryOrange
        else -> accents.workout
    }
}
