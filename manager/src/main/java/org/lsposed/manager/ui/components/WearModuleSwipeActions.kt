// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.GestureInclusion
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RevealDirection
import androidx.wear.compose.material3.RevealValue
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.rememberRevealState
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val RevealHoldMillis = 400L

/**
 * A left swipe or a 0.4 s hold reveals actions without executing them.
 * Taps, vertical scrolling and right swipes on covered rows retain their ordinary meaning.
 */
@Composable
fun TransformingLazyColumnItemScope.WearModuleSwipeActions(
    transformationSpec: TransformationSpec,
    scrolling: Boolean,
    primary: WearIconAction,
    modifier: Modifier = Modifier,
    secondary: WearIconAction? = null,
    content: @Composable () -> Unit,
) {
    val state = rememberRevealState()
    val reduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    suspend fun moveTo(target: RevealValue) {
        if (reduceMotion) return state.snapTo(target)
        state.animateTo(target)
    }

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val active = LocalScreenIsActive.current
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val actionHeight = (with(density) { rowSize.height.toDp() } - 8.dp).coerceAtLeast(0.dp)
    val iconSize = (actionHeight * 0.7f).coerceAtMost(ButtonDefaults.LargeIconSize)
    val actionShapes = IconButtonDefaults.shapes(RoundedCornerShape(50))
    LaunchedEffect(scrolling, active) {
        if (!active) {
            state.snapTo(RevealValue.Covered)
            return@LaunchedEffect
        }
        if (scrolling) {
            moveTo(RevealValue.Covered)
        }
    }
    // The reveal component never drags the row itself; the gesture below opens and closes it.
    val gestureInclusion = remember {
        object : GestureInclusion {
            override fun ignoreGestureStart(offset: Offset, layoutCoordinates: LayoutCoordinates) = true
        }
    }
    val currentPrimary by rememberUpdatedState(primary)
    val currentSecondary by rememberUpdatedState(secondary)
    val currentActive by rememberUpdatedState(active)
    val currentScrolling by rememberUpdatedState(scrolling)
    fun run(action: WearIconAction, longPress: Boolean = false) {
        val isPrimary = action === primary
        scope.launch {
            // Finish covering the row before navigation can dispose it or retain it offscreen.
            moveTo(RevealValue.Covered)
            val current = if (isPrimary) currentPrimary else currentSecondary
            if (!currentActive || current == null || !current.enabled || current.label != action.label) return@launch
            if (longPress) current.onLongClick?.invoke() else current.onClick()
        }
    }
    SwipeToReveal(
        revealState = state,
        revealDirection = RevealDirection.RightToLeft,
        gestureInclusion = gestureInclusion,
        primaryAction = {
            FilledIconButton(
                onClick = { run(primary) },
                onLongClick = primary.onLongClick?.let { { run(primary, longPress = true) } },
                onLongClickLabel = primary.onLongClickLabel,
                enabled = primary.enabled,
                modifier = Modifier.fillMaxWidth().height(actionHeight),
                shapes = actionShapes,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (primary.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    contentColor = if (primary.destructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                ),
            ) { Icon(primary.icon, contentDescription = primary.label, modifier = Modifier.requiredSize(iconSize)) }
        },
        secondaryAction = secondary?.let { action ->
            {
                FilledTonalIconButton(
                    onClick = { run(action) },
                    onLongClick = action.onLongClick?.let { { run(action, longPress = true) } },
                    onLongClickLabel = action.onLongClickLabel,
                    enabled = action.enabled,
                    modifier = Modifier.fillMaxWidth().height(actionHeight),
                    shapes = actionShapes,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (action.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (action.destructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) { Icon(action.icon, contentDescription = action.label, modifier = Modifier.requiredSize(iconSize)) }
            }
        },
        // The row is never dragged by the component, so a full swipe cannot happen.
        onSwipePrimaryAction = {},
        // Avoid offscreen clipping of translated rows, as in the Wear 1.7 SwipeToReveal sample.
        modifier = modifier.transformedHeight(this, transformationSpec).graphicsLayer {
            with(transformationSpec) { applyContainerTransformation(scrollProgress) }
            compositingStrategy = CompositingStrategy.ModulateAlpha
            clip = false
        }.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding).pointerInput(state, active) {
            if (!active) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val covered = state.currentValue == RevealValue.Covered
                val swipe = if (covered) {
                    withTimeoutOrNull(RevealHoldMillis) { awaitRevealSwipe(down, true) }
                } else {
                    awaitRevealSwipe(down, false)
                }
                if (swipe == false || currentScrolling) return@awaitEachGesture
                if (swipe == null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                val target = if (covered) RevealValue.RightRevealing else RevealValue.Covered
                scope.launch { moveTo(target) }
                while (currentEvent.changes.any { it.pressed }) {
                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        }.semantics {
            customActions = listOfNotNull(primary, secondary).map { action ->
                CustomAccessibilityAction(action.label) {
                    if (action.enabled) run(action)
                    action.enabled
                }
            }
        },
        content = {
            // The module's own content determines its height; actions never stretch short rows.
            Box(Modifier.onSizeChanged { rowSize = it }) { content() }
        },
    )
}

@Composable
fun TransformingLazyColumnItemScope.WearModuleSwipeActions(
    transformationSpec: TransformationSpec?,
    scrolling: Boolean,
    label: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    content: @Composable () -> Unit,
) {
    WearModuleSwipeActions(
        transformationSpec ?: rememberWearTransformationSpec(), scrolling,
        WearIconAction(
            if (destructive) androidx.compose.material.icons.Icons.Rounded.Delete else androidx.compose.material.icons.Icons.Rounded.Tune,
            label, onOpen, destructive = destructive,
        ), modifier = modifier, content = content,
    )
}

private suspend fun AwaitPointerEventScope.awaitRevealSwipe(down: PointerInputChange, covered: Boolean): Boolean {
    val slop = viewConfiguration.touchSlop
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.singleOrNull() ?: return false
        if (change.id != down.id || !change.pressed || change.isConsumed) return false

        val delta = change.position - down.position
        val distance = if (covered) -delta.x else delta.x
        if (distance > slop / 2 && distance > abs(delta.y)) {
            change.consume()
            return true
        }
        if (covered && delta.getDistance() > slop) return false
        if (!covered && maxOf(abs(delta.x), abs(delta.y)) > slop / 2) return false
    } while (event.changes.any { it.pressed })
    return false
}
