package com.gymcore.app.ui.components

import android.app.Dialog
import android.content.Context
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.gymcore.app.utils.ThemePreferences
import kotlin.math.roundToInt

/**
 * Configures a pure-Compose [DialogFragment] window with 1:1 edge-to-edge coordinates
 * (no `CoordinatorLayout`, no `BottomSheetBehavior`, no display-cutout mismatch) so
 * Compose `CursorHandle` popups align pixel-perfectly and `WindowInsets.ime` is the
 * single source of truth for keyboard insets.
 */
object GymComposeModalSheetHelper {

    @JvmStatic
    fun configureWindow(dialog: Dialog?, context: Context) {
        val window = dialog?.window ?: return
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.setDimAmount(0.72f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = window.attributes
            attrs.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attrs
        }
        val isDark = ThemePreferences.isDarkActive(context)
        WindowCompat.getInsetsController(window, window.decorView)?.let { controller ->
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }
}

/**
 * Pure Jetpack Compose modal bottom sheet container hosted inside a `DialogFragment`.
 *
 * Eliminates `CoordinatorLayout` / `BottomSheetBehavior` offset bugs completely:
 * - Single IME source of truth via `WindowInsets.navigationBars.union(WindowInsets.ime)`.
 * - Top drag handle dismisses in one smooth swipe when IME is closed, or cleanly hides
 *   the keyboard if dragged while IME is open.
 * - Tapping outside scrim clears focus and triggers [onDismissRequest].
 */
@Composable
fun GymComposeModalSheetScaffold(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val sheetBg = if (isDark) Color(0xFF0C0C0E) else Color(0xFFFFFFFF)
    val pillColor = if (isDark) Color(0xFF3A3A46) else Color(0xFFD0D0DC)

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val dismissThresholdPx = with(density) { 72.dp.toPx() }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    Box(modifier = modifier.fillMaxSize()) {
        // Scrim touch target outside sheet
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onDismissRequest()
                }
        )

        Surface(
            color = sheetBg,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 12.dp)
                .offset { IntOffset(0, dragOffsetPx.roundToInt().coerceAtLeast(0)) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            ) {
                // Dedicated top drag handle strip (never steals touches from fields/lists)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .pointerInput(isImeVisible) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    focusManager.clearFocus(force = true)
                                    if (isImeVisible) {
                                        keyboardController?.hide()
                                    }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    if (!isImeVisible) {
                                        dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                                    }
                                },
                                onDragEnd = {
                                    if (!isImeVisible && dragOffsetPx >= dismissThresholdPx) {
                                        dragOffsetPx = 0f
                                        onDismissRequest()
                                    } else {
                                        dragOffsetPx = 0f
                                    }
                                },
                                onDragCancel = {
                                    dragOffsetPx = 0f
                                }
                            )
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillColor)
                    )
                }

                content()
            }
        }
    }
}
