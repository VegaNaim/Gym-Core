package com.gymcore.app.ui.components

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Shared Compose guard that prevents Android's `CursorHandle` teardrop popup from
 * floating orphaned above text fields when the user physically drags a scrollable
 * list or dismisses the IME.
 *
 * IMPORTANT: Uses [InteractionSource.collectIsDraggedAsState] (user-initiated drag ONLY)
 * instead of `isScrollInProgress`, so programmatic `BringIntoView` / `animateScrollToItem`
 * relocations triggered by tapping a field or opening the keyboard NEVER steal focus or
 * lock the IME.
 */
@Composable
fun ClearFocusOnImeCloseAndUserDrag(interactionSource: InteractionSource) {
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var wasImeVisible by remember { mutableStateOf(false) }
    val isUserDragging by interactionSource.collectIsDraggedAsState()

    LaunchedEffect(imeBottomPx) {
        val visible = imeBottomPx > 0
        if (wasImeVisible && !visible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = visible
    }

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            focusManager.clearFocus(force = true)
        }
    }
}

/**
 * Keeps a local [TextFieldValue] synchronized with an external [text] state so cursor
 * position and selection handles never jump or desynchronize across recompositions.
 */
@Composable
fun rememberStableTextFieldValue(text: String): MutableState<TextFieldValue> {
    val state = remember {
        mutableStateOf(
            TextFieldValue(
                text = text,
                selection = TextRange(text.length)
            )
        )
    }
    LaunchedEffect(text) {
        if (text != state.value.text) {
            val clamped = state.value.selection.end.coerceIn(0, text.length)
            state.value = TextFieldValue(
                text = text,
                selection = TextRange(clamped)
            )
        }
    }
    return state
}
