/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Adapted from BakaSU Wear (GPL-3.0), for Wear LSPosed.
package org.lsposed.manager.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.material3.HorizontalPageIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.PageIndicatorDefaults
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.ScrollIndicatorDefaults
import androidx.wear.compose.material3.TimeTextDefaults
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

private val WearOperationsHintTop = 4.dp
private val WearOperationsHintHeight = 3.dp
internal val WearOperationsHintSpace = WearOperationsHintTop + WearOperationsHintHeight
internal val WearOperationsHintFollow = 20.dp
internal val WearOperationsHintExit = 8.dp

@Composable
internal fun animatedWearHintAmount(visible: Boolean): State<Float> =
    animateFloatAsState(
        if (visible) 1f else 0f,
        animationSpec = if (LocalReduceMotion.current) androidx.compose.animation.core.snap() else tween(240, easing = LinearEasing),
        label = "wear-hint-amount",
    )

// The active page changes halfway through a swipe. Sample both pages at the same continuous position.
internal inline fun PagerState.interpolateHint(
    menus: List<WearOperationsState>,
    value: (WearOperationsState) -> Float,
): Float {
    val page = (currentPage + currentPageOffsetFraction).coerceIn(0f, menus.lastIndex.toFloat())
    val left = page.toInt()
    val start = value(menus[left])
    if (page == left.toFloat()) return start
    return lerp(start, value(menus[left + 1]), page - left)
}

@Composable
internal fun WearOperationsHintOverlay(amount: () -> Float, pull: () -> Float) {
    val round = LocalConfiguration.current.isScreenRound
    val timeWidth = rememberWearTimeTextWidth()
    val curvedLineHeight = TimeTextDefaults.timeTextStyle().lineHeight
    val roundLength = timeWidth + 3.dp
    val squareLength = with(LocalDensity.current) { (timeWidth.toPx() + curvedLineHeight.toPx()).toDp() }
    val hintLayer = Modifier.graphicsLayer {
        val visibility = amount()
        val reveal = pull().coerceIn(0f, 1f)
        alpha = visibility * (1f - reveal)
        translationY = sqrt(reveal) * WearOperationsHintFollow.toPx() -
            (1f - visibility) * WearOperationsHintExit.toPx()
        blendMode = BlendMode.Difference
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (round) {
            Canvas(
                Modifier.fillMaxWidth().height(WearOperationsHintTop + WearOperationsHintHeight + WearOperationsHintTop)
                    .then(hintLayer).clearAndSetSemantics {},
            ) {
                val stroke = WearOperationsHintHeight.toPx()
                val top = WearOperationsHintTop.toPx()
                val radius = size.width / 2f - top - stroke / 2f
                val sweep = Math.toDegrees((roundLength.toPx() / radius).toDouble()).toFloat()
                drawArc(
                    color = Color.White,
                    startAngle = -90f - sweep / 2f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(size.width / 2f - radius, top + stroke / 2f),
                    size = Size(radius * 2f, radius * 2f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        } else {
            val shape = RoundedCornerShape(50)
            Box(
                Modifier.padding(top = WearOperationsHintTop).size(width = squareLength, height = WearOperationsHintHeight)
                    .then(hintLayer)
                    .background(Color.White, shape)
                    .border(0.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                    .clearAndSetSemantics {},
            )
        }
    }
}

@Composable
internal fun rememberWearTimeTextWidth(): Dp {
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val style = TimeTextDefaults.timeTextStyle()
    val flatStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = style.fontSize,
        fontFamily = style.fontFamily,
        fontWeight = style.fontWeight,
        letterSpacing = style.letterSpacing,
        lineHeight = style.lineHeight,
    )
    val measurer = rememberTextMeasurer()
    return with(LocalDensity.current) {
        measurer.measure(AnnotatedString(time), style = flatStyle, maxLines = 1, overflow = TextOverflow.Clip).size.width.toDp()
    }
}

@Composable
fun WearHorizontalPageIndicator(state: PagerState) {
    val pageCount = state.pageCount
    if (pageCount <= 1) return
    if (LocalConfiguration.current.isScreenRound) {
        HorizontalPageIndicator(state)
    } else {
        val selectedColor = PageIndicatorDefaults.selectedColor
        val unselectedColor = PageIndicatorDefaults.unselectedColor
        val backgroundColor = PageIndicatorDefaults.backgroundColor
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Canvas(
            Modifier.padding(bottom = WearChromeEdgePadding).size(width = (pageCount * 10 + 2).dp, height = 12.dp)
                .clearAndSetSemantics {},
        ) {
            // Wear M3 uses 6dp dots, 4dp gaps and 3dp background padding.
            val radius = 3.dp.toPx()
            val step = 10.dp.toPx()
            fun pageX(page: Float): Float {
                val x = 6.dp.toPx() + page * step
                return if (rtl) size.width - x else x
            }
            drawRoundRect(backgroundColor, cornerRadius = CornerRadius(size.height / 2f))
            // Read during drawing so the selection stretches with the swipe without recomposition.
            val position = (state.currentPage + state.currentPageOffsetFraction).coerceIn(0f, pageCount - 1f)
            val page = floor(position).toInt().coerceAtMost(pageCount - 2)
            val offset = position - page
            // M3 shrinks, fades and moves the two dots as the selected segment reaches them.
            // For 6dp dots and 4dp gaps the shrink interval is 0.1..0.4 of a page.
            val shrinkPrevious = ((0.9f - offset) / 0.3f).coerceIn(0f, 1f)
            val shrinkNext = ((offset - 0.1f) / 0.3f).coerceIn(0f, 1f)
            repeat(pageCount) { index ->
                val shrink = when (index) {
                    page -> shrinkPrevious
                    page + 1 -> shrinkNext
                    else -> 0f
                }
                val shift = when (index) {
                    page -> -shrinkPrevious / 3f
                    page + 1 -> shrinkNext / 3f
                    else -> 0f
                }
                val scale = 1f - shrink
                drawCircle(
                    color = unselectedColor.copy(alpha = unselectedColor.alpha * (scale * 2f).coerceAtMost(1f)),
                    radius = radius * scale,
                    center = Offset(pageX(index + shift), center.y),
                )
            }
            val start = pageX(page + (offset * 2f - 1f).coerceIn(0f, 1f))
            val end = pageX(page + (offset * 2f).coerceIn(0f, 1f))
            drawRoundRect(
                color = selectedColor,
                topLeft = Offset(minOf(start, end) - radius, center.y - radius),
                size = Size(abs(end - start) + radius * 2f, radius * 2f),
                cornerRadius = CornerRadius(radius),
            )
        }
    }
}

private data class ScrollMetrics(
    val position: Float,
    val sizeFraction: Float,
    val itemCount: Int,
    val viewport: IntSize,
    val reverseLayout: Boolean,
)

/** Visible item fractions follow the AndroidX TransformingLazyColumn indicator adapter. */
@Composable
fun WearScrollIndicator(state: TransformingLazyColumnState) {
    if (LocalConfiguration.current.isScreenRound) {
        ScrollIndicator(state)
    } else {
        val colors = ScrollIndicatorDefaults.colors()
        val configuration = LocalConfiguration.current
        val density = LocalDensity.current
        val strokeWidth = if (configuration.screenWidthDp >= 225) 6.dp else 5.dp
        val metrics by remember(state) {
            derivedStateOf {
                val info = state.layoutInfo
                val first = info.visibleItems.firstOrNull()
                val last = info.visibleItems.lastOrNull()
                if ((!state.canScrollBackward && !state.canScrollForward) || first == null || last == null || info.viewportSize.height <= 0) {
                    null
                } else {
                    val startPadding = if (first.index == 0) info.beforeContentPadding else 0
                    val endPadding = if (last.index == info.totalItemsCount - 1) info.afterContentPadding else 0
                    val start = first.index - (first.offset - startPadding).coerceAtMost(0).toFloat() /
                        (first.transformedHeight + startPadding).coerceAtLeast(1)
                    val end = last.index + (info.viewportSize.height - last.offset)
                        .coerceIn(0, last.transformedHeight + endPadding).toFloat() /
                        (last.transformedHeight + endPadding).coerceAtLeast(1)
                    val remaining = start + info.totalItemsCount - end
                    val position = when {
                        !state.canScrollBackward -> 0f
                        !state.canScrollForward -> 1f
                        remaining <= 0f -> 0f
                        else -> (start / remaining).coerceIn(0f, 1f)
                    }
                    ScrollMetrics(
                        position,
                        ((end - start) / info.totalItemsCount.coerceAtLeast(1)).coerceIn(0.3f, 0.7f),
                        info.totalItemsCount, info.viewportSize, info.reverseLayout,
                    )
                }
            }
        }
        val currentMetrics = metrics ?: return
        // Like the M3 adapter, keep the thumb size stable while scrolling through items of
        // different heights. Recalculate after a data or viewport change, not at every edge.
        val sizeFraction = remember(state, currentMetrics.itemCount, currentMetrics.viewport, density) { currentMetrics.sizeFraction }
        val reverseLayout = currentMetrics.reverseLayout
        val position by animateFloatAsState(currentMetrics.position, ScrollIndicatorDefaults.PositionAnimationSpec, label = "squareScrollPosition")
        val fraction by animateFloatAsState(sizeFraction, ScrollIndicatorDefaults.PositionAnimationSpec, label = "squareScrollSize")
        Canvas(Modifier.padding(end = WearChromeEdgePadding).size(strokeWidth, 50.dp + strokeWidth).clearAndSetSemantics {}) {
            val stroke = strokeWidth.toPx()
            // Unroll M3's three arc segments onto a straight track. Each segment gives up
            // half a gap at both ends, leaving a 3dp visible gap after the round caps.
            val gap = 3.dp.toPx() + stroke
            val trackLength = 50.dp.toPx() + gap
            val top = (size.height - trackLength) / 2f
            val visualPosition = if (reverseLayout) 1f - position else position
            val before = visualPosition * (1f - fraction) * trackLength
            val thumb = fraction * trackLength
            drawWearScrollSegment(top, before, colors.trackColor, stroke, gap)
            drawWearScrollSegment(top + before, thumb, colors.indicatorColor, stroke, gap)
            drawWearScrollSegment(top + before + thumb, trackLength - before - thumb, colors.trackColor, stroke, gap)
        }
    }
}

/** M3 turns a short segment into a shrinking, fading dot instead of removing a full-width cap. */
private fun DrawScope.drawWearScrollSegment(start: Float, length: Float, color: Color, stroke: Float, gap: Float) {
    if (length <= gap) {
        val fraction = (length / gap).coerceIn(0f, 1f)
        drawCircle(
            color = color.copy(alpha = color.alpha * fraction),
            radius = stroke / 2f * fraction,
            center = Offset(center.x, start + length / 2f),
        )
    } else {
        drawLine(
            color = color,
            start = Offset(center.x, start + gap / 2f),
            end = Offset(center.x, start + length - gap / 2f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

// AndroidX Wear Compose M3 1.7.1's PaddingDefaults.edgePadding is internal.
private val WearChromeEdgePadding = 2.dp
