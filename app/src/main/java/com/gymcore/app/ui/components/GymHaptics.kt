package com.gymcore.app.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.gymcore.app.R

/**
 * Lightweight Compose haptic feedback wrapper that respects the user's system
 * haptic/vibration settings via Android's [View.performHapticFeedback].
 */
@Immutable
class GymHaptics(private val view: View) {
    fun click() {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun tick() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun wrap(action: () -> Unit): () -> Unit = {
        click()
        action()
    }
}

@Composable
fun rememberGymHaptics(): GymHaptics {
    val view = LocalView.current
    return remember(view) { GymHaptics(view) }
}

/**
 * Minimalist geometric digital arrow button with zero box, zero border, and
 * comfortable 40dp × 40dp circular ripple touch target + haptic feedback.
 */
@Composable
fun GymDigitalArrowButton(
    isLeft: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tint = if (isDark) Color(0xFFFFFFFF) else Color(0xFF09090B)
    val haptics = rememberGymHaptics()

    IconButton(
        onClick = {
            haptics.click()
            onClick()
        },
        modifier = modifier.size(40.dp)
    ) {
        Icon(
            painter = painterResource(
                if (isLeft) R.drawable.ic_arrow_digital_left
                else R.drawable.ic_arrow_digital_right
            ),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}
