package com.gymcore.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.R
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
data class GymOverflowMenuItem(
    val label: String,
    val isDestructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

@Composable
fun GymOverflowMenu(
    items: List<GymOverflowMenuItem>,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.cd_more_options),
    showBorder: Boolean = false,
    buttonSize: Dp = 40.dp,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    menuOffset: DpOffset = DpOffset(0.dp, 4.dp)
) {
    if (items.isEmpty()) return

    var expanded by remember { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val haptics = rememberGymHaptics()

    Box(modifier = modifier) {
        Surface(
            onClick = {
                haptics.click()
                expanded = true
            },
            shape = RoundedCornerShape(10.dp),
            color = if (showBorder) colorScheme.surfaceVariant else Color.Transparent,
            border = if (showBorder) BorderStroke(1.dp, colorScheme.outlineVariant) else null,
            modifier = Modifier
                .size(buttonSize)
                .semantics { this.contentDescription = contentDescription }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            offset = menuOffset,
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.surface,
            border = BorderStroke(1.dp, accents.borderSubtle),
            shadowElevation = 6.dp
        ) {
            items.forEach { item ->
                val textColor = when {
                    !item.enabled -> colorScheme.onSurface.copy(alpha = 0.38f)
                    item.isDestructive -> accents.negativeDrop
                    else -> colorScheme.onSurface
                }
                DropdownMenuItem(
                    enabled = item.enabled,
                    text = {
                        Text(
                            text = item.label,
                            fontSize = 14.sp,
                            fontWeight = if (item.isDestructive) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor
                        )
                    },
                    onClick = {
                        haptics.click()
                        expanded = false
                        item.onClick()
                    }
                )
            }
        }
    }
}
