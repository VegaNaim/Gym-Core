package com.gymcore.app.ui.theme

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Interactive neon vertical scrollbar for [ScrollState]:
 * - 6dp thick rounded pill with subtle neon glow halo and faint track.
 * - Dark mode: neon white (#FFFFFF) on #1FFFFFFF track.
 * - Light mode: deep charcoal (#09090B) on #1A09090B track.
 * - Invisible 24dp right-edge hit area supports direct tap & vertical drag scrolling
 *   with haptic boundary ticks respecting system vibration settings.
 */
fun Modifier.gymNeonScrollbar(
    scrollState: ScrollState,
    topPadding: Dp = 10.dp,
    bottomPadding: Dp = 10.dp,
    endPadding: Dp = 3.dp,
    barWidth: Dp = 6.dp
): Modifier = composed {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val thumbColor = if (isDark) Color(0xFFFFFFFF) else Color(0xFF09090B)
    val glowColor = if (isDark) Color(0x45FFFFFF) else Color(0x2209090B)
    val trackColor = if (isDark) Color(0x1FFFFFFF) else Color(0x1A09090B)

    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val touchBandPx = with(density) { 24.dp.toPx() }
    val topPadPx = with(density) { topPadding.toPx() }
    val bottomPadPx = with(density) { bottomPadding.toPx() }

    var isDragging by remember { mutableStateOf(false) }
    var lastBoundary by remember { mutableIntStateOf(0) } // -1 top, 1 bottom, 0 mid

    fun scrollToY(yPx: Float, containerHeightPx: Float) {
        val maxScroll = scrollState.maxValue
        if (maxScroll <= 0) return
        val usable = (containerHeightPx - topPadPx - bottomPadPx).coerceAtLeast(1f)
        val fraction = ((yPx - topPadPx) / usable).coerceIn(0f, 1f)
        val target = (fraction * maxScroll).roundToInt()

        val boundary = when {
            fraction <= 0.005f -> -1
            fraction >= 0.995f -> 1
            else -> 0
        }
        if (boundary != 0 && boundary != lastBoundary) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        lastBoundary = boundary

        scope.launch {
            scrollState.scrollTo(target)
        }
    }

    this
        .pointerInput(scrollState, topPadPx, bottomPadPx) {
            detectTapGestures { offset ->
                if (scrollState.maxValue > 0 && offset.x >= size.width - touchBandPx) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    scrollToY(offset.y, size.height.toFloat())
                }
            }
        }
        .pointerInput(scrollState, topPadPx, bottomPadPx) {
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    if (scrollState.maxValue > 0 && offset.x >= size.width - touchBandPx) {
                        isDragging = true
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        scrollToY(offset.y, size.height.toFloat())
                    }
                },
                onDragEnd = { isDragging = false; lastBoundary = 0 },
                onDragCancel = { isDragging = false; lastBoundary = 0 },
                onVerticalDrag = { change, _ ->
                    if (isDragging) {
                        change.consume()
                        scrollToY(change.position.y, size.height.toFloat())
                    }
                }
            )
        }
        .drawWithContent {
            drawContent()
            val maxScroll = scrollState.maxValue
            if (maxScroll <= 0) return@drawWithContent

            val padTop = topPadding.toPx()
            val padBottom = bottomPadding.toPx()
            val trackHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)
            val contentHeight = trackHeight + maxScroll
            val thumbHeight = (trackHeight * (trackHeight / contentHeight))
                .coerceIn(36.dp.toPx(), trackHeight * 0.85f)
            val scrollableTrack = (trackHeight - thumbHeight).coerceAtLeast(0f)
            val fraction = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
            val thumbY = padTop + scrollableTrack * fraction

            val activeWidth = if (isDragging) (barWidth + 1.5.dp).toPx() else barWidth.toPx()
            val barX = size.width - activeWidth - endPadding.toPx()
            val radius = CornerRadius(activeWidth / 2f, activeWidth / 2f)

            // Faint translucent track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(barX, padTop),
                size = Size(activeWidth, trackHeight),
                cornerRadius = radius
            )

            // Subtle neon halo behind thumb
            val haloPad = 2.dp.toPx()
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(barX - haloPad, (thumbY - haloPad).coerceAtLeast(padTop)),
                size = Size(activeWidth + haloPad * 2f, (thumbHeight + haloPad * 2f).coerceAtMost(trackHeight)),
                cornerRadius = CornerRadius((activeWidth + haloPad * 2f) / 2f, (activeWidth + haloPad * 2f) / 2f)
            )

            // Crisp neon thumb
            drawRoundRect(
                color = thumbColor.copy(alpha = if (isDragging) 1f else 0.90f),
                topLeft = Offset(barX, thumbY),
                size = Size(activeWidth, thumbHeight),
                cornerRadius = radius
            )
        }
}

/**
 * Interactive neon vertical scrollbar for [LazyListState] (`LazyColumn`).
 */
fun Modifier.gymNeonScrollbar(
    listState: LazyListState,
    topPadding: Dp = 10.dp,
    bottomPadding: Dp = 10.dp,
    endPadding: Dp = 3.dp,
    barWidth: Dp = 6.dp
): Modifier = composed {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val thumbColor = if (isDark) Color(0xFFFFFFFF) else Color(0xFF09090B)
    val glowColor = if (isDark) Color(0x45FFFFFF) else Color(0x2209090B)
    val trackColor = if (isDark) Color(0x1FFFFFFF) else Color(0x1A09090B)

    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val touchBandPx = with(density) { 24.dp.toPx() }
    val topPadPx = with(density) { topPadding.toPx() }
    val bottomPadPx = with(density) { bottomPadding.toPx() }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var lastBoundary by remember { mutableIntStateOf(0) }

    fun canScrollNow(): Boolean {
        val info = listState.layoutInfo
        return info.totalItemsCount > 0 &&
            info.visibleItemsInfo.isNotEmpty() &&
            (listState.canScrollForward || listState.canScrollBackward)
    }

    fun scrollLazyToY(yPx: Float, containerHeightPx: Float) {
        val info = listState.layoutInfo
        val totalItems = info.totalItemsCount
        if (totalItems <= 1) return
        val usable = (containerHeightPx - topPadPx - bottomPadPx).coerceAtLeast(1f)
        val fraction = ((yPx - topPadPx) / usable).coerceIn(0f, 1f)
        dragFraction = fraction

        val boundary = when {
            fraction <= 0.005f -> -1
            fraction >= 0.995f -> 1
            else -> 0
        }
        if (boundary != 0 && boundary != lastBoundary) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        lastBoundary = boundary

        val targetIndex = (fraction * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1)
        scope.launch {
            listState.scrollToItem(targetIndex)
        }
    }

    this
        .pointerInput(listState, topPadPx, bottomPadPx) {
            detectTapGestures { offset ->
                if (canScrollNow() && offset.x >= size.width - touchBandPx) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    scrollLazyToY(offset.y, size.height.toFloat())
                }
            }
        }
        .pointerInput(listState, topPadPx, bottomPadPx) {
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    if (canScrollNow() && offset.x >= size.width - touchBandPx) {
                        isDragging = true
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        scrollLazyToY(offset.y, size.height.toFloat())
                    }
                },
                onDragEnd = { isDragging = false; lastBoundary = 0 },
                onDragCancel = { isDragging = false; lastBoundary = 0 },
                onVerticalDrag = { change, _ ->
                    if (isDragging) {
                        change.consume()
                        scrollLazyToY(change.position.y, size.height.toFloat())
                    }
                }
            )
        }
        .drawWithContent {
            drawContent()
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            if (totalItems == 0 || visibleItems.isEmpty()) return@drawWithContent
            if (!listState.canScrollForward && !listState.canScrollBackward) return@drawWithContent

            val padTop = topPadding.toPx()
            val padBottom = bottomPadding.toPx()
            val trackHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)
            val avgItemHeight = visibleItems.map { it.size }.average().toFloat().coerceAtLeast(1f)
            val estimatedTotalHeight = (avgItemHeight * totalItems).coerceAtLeast(trackHeight + 1f)
            val thumbHeight = (trackHeight * (trackHeight / estimatedTotalHeight))
                .coerceIn(38.dp.toPx(), trackHeight * 0.85f)

            val progress = if (isDragging) {
                dragFraction
            } else {
                val firstIndex = listState.firstVisibleItemIndex.toFloat()
                val firstOffsetFraction = (listState.firstVisibleItemScrollOffset / avgItemHeight)
                    .coerceIn(0f, 1f)
                val visibleCount = visibleItems.size.toFloat().coerceAtLeast(1f)
                val scrollableItems = (totalItems - visibleCount).coerceAtLeast(1f)
                ((firstIndex + firstOffsetFraction) / scrollableItems).coerceIn(0f, 1f)
            }

            val scrollableTrack = (trackHeight - thumbHeight).coerceAtLeast(0f)
            val thumbY = padTop + scrollableTrack * progress

            val activeWidth = if (isDragging) (barWidth + 1.5.dp).toPx() else barWidth.toPx()
            val barX = size.width - activeWidth - endPadding.toPx()
            val radius = CornerRadius(activeWidth / 2f, activeWidth / 2f)

            // Faint translucent track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(barX, padTop),
                size = Size(activeWidth, trackHeight),
                cornerRadius = radius
            )

            // Subtle neon halo behind thumb
            val haloPad = 2.dp.toPx()
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(barX - haloPad, (thumbY - haloPad).coerceAtLeast(padTop)),
                size = Size(activeWidth + haloPad * 2f, (thumbHeight + haloPad * 2f).coerceAtMost(trackHeight)),
                cornerRadius = CornerRadius((activeWidth + haloPad * 2f) / 2f, (activeWidth + haloPad * 2f) / 2f)
            )

            // Crisp neon thumb
            drawRoundRect(
                color = thumbColor.copy(alpha = if (isDragging) 1f else 0.90f),
                topLeft = Offset(barX, thumbY),
                size = Size(activeWidth, thumbHeight),
                cornerRadius = radius
            )
        }
}
