package com.gymcore.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Standardized Gym Core corner radii matching res/values/dimens.xml:
 * - extraLarge / large: 20dp (Hero Cards & dialogs)
 * - medium: 16dp (standard cards)
 * - small: 14dp (primary CTA buttons)
 * - extraSmall: 12dp (chips, inputs, compact buttons)
 */
val GymCoreShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp)
)
