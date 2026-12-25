package com.gymcore.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Draws a subtle, always-visible vertical scrollbar thumb when a [ScrollState] can scroll.
 */
fun Modifier.verticalScrollbar(
    scrollState: ScrollState,
    color: Color,
    width: Dp = 4.dp,
    endPadding: Dp = 3.dp,
    verticalPadding: Dp = 6.dp
): Modifier = drawWithContent {
    drawContent()
    val maxScroll = scrollState.maxValue
    if (maxScroll <= 0) return@drawWithContent

    val padV = verticalPadding.toPx()
    val trackHeight = (size.height - padV * 2f).coerceAtLeast(1f)
    val contentHeight = trackHeight + maxScroll
    val thumbHeight = (trackHeight * (trackHeight / contentHeight))
        .coerceIn(28.dp.toPx(), trackHeight)
    val scrollableTrack = (trackHeight - thumbHeight).coerceAtLeast(0f)
    val fraction = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
    val thumbY = padV + scrollableTrack * fraction
    val barWidth = width.toPx()
    val barX = size.width - barWidth - endPadding.toPx()

    drawRoundRect(
        color = color.copy(alpha = 0.45f),
        topLeft = Offset(barX, thumbY),
        size = Size(barWidth, thumbHeight),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
    )
}

/**
 * Draws a subtle, always-visible vertical scrollbar thumb when a [LazyListState] has scrollable items.
 */
fun Modifier.verticalLazyScrollbar(
    listState: LazyListState,
    color: Color,
    width: Dp = 4.dp,
    endPadding: Dp = 3.dp,
    verticalPadding: Dp = 6.dp
): Modifier = drawWithContent {
    drawContent()
    val layoutInfo = listState.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo
    if (totalItems == 0 || visibleItems.isEmpty()) return@drawWithContent
    if (!listState.canScrollForward && !listState.canScrollBackward) return@drawWithContent

    val padV = verticalPadding.toPx()
    val trackHeight = (size.height - padV * 2f).coerceAtLeast(1f)
    val avgItemHeight = visibleItems.map { it.size }.average().toFloat().coerceAtLeast(1f)
    val estimatedTotalHeight = (avgItemHeight * totalItems).coerceAtLeast(trackHeight + 1f)
    val thumbHeight = (trackHeight * (trackHeight / estimatedTotalHeight))
        .coerceIn(32.dp.toPx(), trackHeight * 0.85f)

    val firstIndex = listState.firstVisibleItemIndex.toFloat()
    val firstOffsetFraction = (listState.firstVisibleItemScrollOffset / avgItemHeight).coerceIn(0f, 1f)
    val visibleCount = visibleItems.size.toFloat().coerceAtLeast(1f)
    val scrollableItems = (totalItems - visibleCount).coerceAtLeast(1f)
    val progress = ((firstIndex + firstOffsetFraction) / scrollableItems).coerceIn(0f, 1f)

    val scrollableTrack = (trackHeight - thumbHeight).coerceAtLeast(0f)
    val thumbY = padV + scrollableTrack * progress
    val barWidth = width.toPx()
    val barX = size.width - barWidth - endPadding.toPx()

    drawRoundRect(
        color = color.copy(alpha = 0.45f),
        topLeft = Offset(barX, thumbY),
        size = Size(barWidth, thumbHeight),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
    )
}
