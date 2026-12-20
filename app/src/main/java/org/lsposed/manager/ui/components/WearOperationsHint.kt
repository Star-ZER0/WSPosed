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

// Adapted from BakaSU Wear (GPL-3.0), for WSPosed.
package org.lsposed.manager.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeTextDefaults
import kotlin.math.sqrt

private val WearOperationsHintTop = 4.dp
private val WearOperationsHintHeight = 3.dp
internal val WearOperationsHintSpace = WearOperationsHintTop + WearOperationsHintHeight
internal val WearOperationsHintFollow = 20.dp
internal val WearOperationsHintExit = 8.dp

@Composable
internal fun animatedWearHintAmount(target: Float): State<Float> {
    return animateFloatAsState(
        target,
        animationSpec = if (LocalReduceMotion.current) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "wear-hint-amount",
    )
}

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
internal fun WearOperationsHintOverlay(amount: State<Float>, pull: State<Float>) {
    val round = LocalConfiguration.current.isScreenRound
    val timeWidth = rememberWearTimeTextWidth()
    val curvedLineHeight = TimeTextDefaults.timeTextStyle().lineHeight
    val roundLength = timeWidth + 3.dp
    val squareLength = with(LocalDensity.current) { (timeWidth.toPx() + curvedLineHeight.toPx()).toDp() }
    val hintLayer = Modifier.graphicsLayer {
        val visibility = amount.value
        val reveal = pull.value.coerceIn(0f, 1f)
        alpha = visibility * (1f - reveal)
        translationY = sqrt(reveal) * WearOperationsHintFollow.toPx() -
            (1f - visibility) * WearOperationsHintExit.toPx()
        blendMode = BlendMode.Difference
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (round) {
            Spacer(
                Modifier.fillMaxWidth().height(WearOperationsHintTop + WearOperationsHintHeight + WearOperationsHintTop)
                    .then(hintLayer)
                    .drawWithCache {
                        val strokePx = WearOperationsHintHeight.toPx()
                        val top = WearOperationsHintTop.toPx()
                        val radius = size.width / 2f - top - strokePx / 2f
                        val sweep = Math.toDegrees((roundLength.toPx() / radius).toDouble()).toFloat()
                        val startAngle = -90f - sweep / 2f
                        val topLeft = Offset(size.width / 2f - radius, top + strokePx / 2f)
                        val arcSize = Size(radius * 2f, radius * 2f)
                        val strokeStyle = Stroke(strokePx, cap = StrokeCap.Round)
                        onDrawBehind {
                            drawArc(
                                color = Color.White,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = strokeStyle,
                            )
                        }
                    }
                    .clearAndSetSemantics {},
            )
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

internal class WearHintEntry(
    val target: () -> Float,
    val pull: () -> Float,
    val menuOpen: () -> Boolean,
)

internal class WearHintRegistry {
    private val entries = mutableStateMapOf<Any, WearHintEntry>()

    fun register(key: Any, entry: WearHintEntry) {
        entries[key] = entry
    }

    fun release(key: Any, entry: WearHintEntry) {
        if (entries[key] === entry) entries.remove(key)
    }

    operator fun get(key: Any): WearHintEntry? = entries[key]
}

internal val LocalWearHintRegistry = compositionLocalOf<WearHintRegistry?> { null }
internal val LocalWearEntryKey = compositionLocalOf<Any?> { null }

@Composable
internal fun RegisterWearHint(entry: WearHintEntry) {
    val registry = LocalWearHintRegistry.current ?: return
    val key = LocalWearEntryKey.current ?: return
    DisposableEffect(registry, key, entry) {
        registry.register(key, entry)
        onDispose { registry.release(key, entry) }
    }
}
