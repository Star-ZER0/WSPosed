// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.component

import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.lsposed.manager.R

internal val WearPullThreshold = 48.dp

/** Round-screen transformations can leave the first item slightly above its content padding. */
internal fun TransformingLazyColumnState.isAtWearListStart(tolerancePx: Int): Boolean = !canScrollBackward ||
    layoutInfo.visibleItems.firstOrNull()?.let { it.index == 0 && it.offset >= layoutInfo.beforeContentPadding - tolerancePx } == true

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

/**
 * Opens a panel by pulling down at the list start. [closePanelOnPullDown] uses that gesture to
 * close instead; other panels close by pulling up at the end. Touch release commits past 48dp.
 * Turning the crown up at the start opens a panel; turning it down at the end closes either panel type.
 *
 * Apply to the stationary screen, including its edge button. Apply [displacement] only to the
 * list so gesture coordinates stay fixed. [pullProgress] is relative to the threshold for
 * touch or crown input, positive for downward pulls and negative for upward pulls.
 */
@Composable
internal fun Modifier.wearRefreshGesture(
    listState: TransformingLazyColumnState,
    displacement: MutableFloatState,
    pullProgress: MutableFloatState,
    enabled: Boolean,
    onOpenPanel: (() -> Unit)? = null,
    onClosePanel: (() -> Unit)? = null,
    closePanelOnPullDown: Boolean = false,
    onPanelBack: (() -> Unit)? = null,
    panelLabel: String? = null,
    currentPanelPull: () -> Float = { 0f },
    onPullStart: () -> Float = { 0f },
    onPullEnd: () -> Unit = {},
): Modifier {
    if (onOpenPanel == null && onClosePanel == null) return this
    val active by rememberUpdatedState(enabled)
    val panel by rememberUpdatedState(onOpenPanel)
    val closePanel by rememberUpdatedState(onClosePanel)
    val downAction by rememberUpdatedState(if (closePanelOnPullDown) onClosePanel else onOpenPanel)
    val upAction by rememberUpdatedState(if (closePanelOnPullDown) null else onClosePanel)
    val heldPanelPull by rememberUpdatedState(currentPanelPull)
    val pullStart by rememberUpdatedState(onPullStart)
    val pullEnd by rememberUpdatedState(onPullEnd)
    val haptic = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { WearPullThreshold.toPx() }
    val topTolerance = with(LocalDensity.current) { 2.dp.roundToPx() }
    val backLabel = stringResource(R.string.ui_back)
    // Crown input needs three times the touch threshold and resets after a pause.
    val crownTarget = threshold * 3
    val crown = remember { CrownPull() }
    val scope = rememberCoroutineScope()

    fun resetInput() {
        crown.timeout?.cancel()
        crown.accumulated = 0f
        crown.committed = false
        displacement.floatValue = 0f
        pullProgress.floatValue = 0f
    }

    suspend fun AwaitPointerEventScope.trackPanelPull(down: PointerInputChange) {
        if (!active) return
        val startedAtTop = listState.isAtWearListStart(topTolerance)
        val startedAtEnd = !listState.canScrollForward
        val heldPull = heldPanelPull()
        val slop = viewConfiguration.touchSlop

        suspend fun AwaitPointerEventScope.nextPointer(): PointerInputChange? = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()?.takeIf { active && it.id == down.id }

        var pointer: PointerInputChange
        var delta: Offset
        do {
            pointer = nextPointer() ?: return
            if (!pointer.pressed) return
            delta = pointer.position - down.position
        } while (abs(delta.x) <= slop && abs(delta.y) <= slop)
        if (pointer.isConsumed || abs(delta.x) >= abs(delta.y)) return

        val pullingDown = if (heldPull != 0f) heldPull > 0f else delta.y > 0f
        val canPull = if (pullingDown) {
            downAction != null && startedAtTop && listState.isAtWearListStart(topTolerance)
        } else {
            upAction != null && startedAtEnd && !listState.canScrollForward
        }
        if (!canPull) return

        val sign = if (pullingDown) 1f else -1f
        var pull = (sign * pullStart()).coerceAtLeast(0f)
        var dy = delta.y
        var crossed = false
        while (pointer.pressed) {
            pull = (pull + sign * dy).coerceAtLeast(0f)
            if (pull >= threshold && !crossed) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            crossed = pull >= threshold
            displacement.floatValue = sign * pull
            pullProgress.floatValue = sign * pull / threshold
            pointer.consume()
            pointer = nextPointer() ?: return
            dy = pointer.position.y - pointer.previousPosition.y
        }
        if (!crossed) return
        if (pullingDown) downAction?.invoke() else upAction?.invoke()
    }

    LaunchedEffect(enabled, listState, onClosePanel != null, closePanelOnPullDown, threshold) {
        resetInput()
        pullEnd()
    }
    DisposableEffect(crown) {
        onDispose { crown.timeout?.cancel() }
    }
    val back by rememberUpdatedState(onPanelBack ?: onClosePanel)
    // Home swipes belong to the pager. API 36+ delivers Back through NavigationEventHandler.
    val swipeBack = Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA && (LocalWearPagePresentation.current == null || onPanelBack != null)
    val menuDrag = if (back == null) {
        Modifier
    } else {
        Modifier.pointerInput(enabled, swipeBack) {
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onDragEnd = {
                    if (active && swipeBack && distance >= threshold) back?.invoke()
                },
            ) { change, dx ->
                change.consume()
                distance += dx
            }
        }
    }
    return this.then(menuDrag).onPreRotaryScrollEvent { event ->
        if (crown.committed && active) return@onPreRotaryScrollEvent true
        val closing = closePanel != null
        val action = closePanel ?: panel
        val atBoundary = if (closing) !listState.canScrollForward else listState.isAtWearListStart(topTolerance)
        val delta = if (closing) event.verticalScrollPixels else -event.verticalScrollPixels
        val sign = if (closing && !closePanelOnPullDown) -1f else 1f
        if (action == null || !active || !atBoundary || delta <= 0f) {
            resetInput()
            pullEnd()
            return@onPreRotaryScrollEvent false
        }
        crown.timeout?.cancel()
        if (crown.accumulated == 0f) {
            pullStart()
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        crown.accumulated += delta
        if (crown.accumulated >= crownTarget) {
            crown.committed = true
            crown.accumulated = 0f
            displacement.floatValue = 0f
            pullProgress.floatValue = 0f
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            pullEnd()
            action()
        } else {
            pullProgress.floatValue = sign * crown.accumulated / crownTarget
            displacement.floatValue = pullProgress.floatValue * threshold
            crown.timeout = scope.launch {
                delay(180)
                crown.accumulated = 0f
                displacement.floatValue = 0f
                pullProgress.floatValue = 0f
                pullEnd()
            }
        }
        true
    }.pointerInput(listState, threshold, topTolerance, enabled, closePanelOnPullDown, onClosePanel != null) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            resetInput()
            try {
                trackPanelPull(down)
            } finally {
                displacement.floatValue = 0f
                pullProgress.floatValue = 0f
                pullEnd()
            }
        }
    }.semantics {
        if (enabled) {
            customActions = buildList {
                if (onOpenPanel != null && panelLabel != null) {
                    add(
                        CustomAccessibilityAction(panelLabel) {
                            onOpenPanel()
                            true
                        },
                    )
                }
                if (onClosePanel != null) {
                    add(
                        CustomAccessibilityAction(backLabel) {
                            back?.invoke()
                            true
                        },
                    )
                }
            }
        }
    }
}

/** Crown rotation collected past a list boundary, released even if no further event arrives. */
private class CrownPull {
    var accumulated = 0f
    var committed = false
    var timeout: Job? = null
}
