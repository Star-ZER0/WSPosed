package org.lsposed.manager.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget

internal data class WearMenuCommand(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val closeBeforeAction: Boolean = true,
    val description: String? = null,
)

/** A single pending command belongs to this menu composition, never to a later page. */
@Composable
internal fun WearMenuPanel(
    itemCount: Int,
    onClose: () -> Unit,
    onClosing: () -> Unit,
    onParent: (() -> Unit)? = null,
    isBusy: Boolean = false,
    allowPanelGestures: Boolean = onParent == null,
    content: TransformingLazyColumnScope.(TransformationSpec, Boolean, (Boolean, () -> Unit) -> Unit) -> Unit,
) {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var closing by remember { mutableStateOf(false) }
    val active = LocalScreenIsActive.current
    SideEffect {
        if (!active && (pending != null || closing)) {
            pending = null
            closing = false
        }
    }
    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = (itemCount - 1).coerceAtLeast(0))
    val enabled = active && !isBusy && !closing && pending == null
    fun back() {
        if (!active || isBusy || closing || pending != null) return
        if (onParent != null) return onParent()
        if (!allowPanelGestures) {
            onClose()
            return
        }
        onClosing()
        closing = true
    }
    if (active) rememberWearOperationsBackHandler(true, ::back)
    val transitionState = if (!allowPanelGestures) {
        LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
            ?.transitionState?.collectAsStateWithLifecycle()
    } else {
        null
    }
    var entered by remember { mutableStateOf(allowPanelGestures) }
    if (!allowPanelGestures) {
        LaunchedEffect(Unit) { entered = true }
    }
    val enterProgressState = if (!allowPanelGestures) {
        animateFloatAsState(if (entered) 1f else 0f, tween(180), label = "menu-page-enter")
    } else {
        null
    }
    Box(
        Modifier.fillMaxSize().then(
            if (allowPanelGestures) {
                Modifier
            } else {
                Modifier.graphicsLayer {
                    val enterProgress = enterProgressState?.value ?: 1f
                    val transition = transitionState?.value
                    val backProgress = (transition as? NavigationEventTransitionState.InProgress)
                        ?.takeIf { it.direction == NavigationEventTransitionState.TRANSITIONING_BACK }
                        ?.latestEvent?.progress ?: 0f
                    translationX = (1f - enterProgress + backProgress) * size.width
                    alpha = (enterProgress * (1f - backProgress)).coerceIn(0f, 1f)
                    scaleX = 0.96f + 0.04f * enterProgress
                    scaleY = 0.96f + 0.04f * enterProgress
                }
            },
        ),
    ) {
        WearList(
            onBack = if (allowPanelGestures) onParent?.let { ::back } else ::back,
            onClosePanel = if (allowPanelGestures) {
                {
                    val action = pending
                    pending = null
                    onClose()
                    if (active && !isBusy) action?.invoke()
                }
            } else {
                null
            },
            onPanelClosing = if (allowPanelGestures) {
                {
                    if (!closing) onClosing()
                    closing = true
                }
            } else {
                null
            },
            closePanelRequested = allowPanelGestures && (closing || pending != null),
            panelGesturesEnabled = allowPanelGestures,
            isBusy = isBusy,
            listState = listState,
        ) { spec ->
            content(
                spec,
                enabled,
                dispatch@{ closeBeforeAction, action ->
                    if (!active || isBusy || closing || pending != null) return@dispatch
                    if (closeBeforeAction && allowPanelGestures) {
                        pending = action
                        return@dispatch
                    }
                    if (closeBeforeAction) onClose()
                    action()
                },
            )
        }
    }
}

@Composable
internal fun WearCommandPanel(
    commands: List<WearMenuCommand>,
    onClose: () -> Unit,
    onClosing: () -> Unit,
    onParent: (() -> Unit)? = null,
    isBusy: Boolean = false,
) {
    val currentCommands by rememberUpdatedState(commands)
    WearMenuPanel(commands.size, onClose, onClosing, onParent, isBusy, allowPanelGestures = onParent == null) { spec, enabled, submit ->
        items(commands, key = { it.id }, contentType = { "menu-command" }) { command ->
            WearSettingsJumpPageWidget(
                spec,
                command.label,
                onClick = {
                    submit(command.closeBeforeAction) {
                        currentCommands.firstOrNull { it.id == command.id && it.enabled }?.onClick?.invoke()
                    }
                },
                icon = command.icon,
                enabled = enabled && command.enabled,
                description = command.description,
            )
        }
    }
}
