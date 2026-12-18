package org.lsposed.manager.ui.components

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.lazy.TransformationSpec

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
    content: TransformingLazyColumnScope.(TransformationSpec, Boolean, (Boolean, () -> Unit) -> Unit) -> Unit,
) {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var closing by remember { mutableStateOf(false) }
    val active = LocalScreenIsActive.current
    LaunchedEffect(active) {
        if (!active) {
            pending = null
            closing = false
        }
    }
    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = (itemCount - 1).coerceAtLeast(0))
    val enabled = active && !isBusy && !closing && pending == null
    fun back() {
        if (!active || isBusy || closing || pending != null) return
        if (onParent != null) return onParent()
        onClosing()
        closing = true
    }
    if (active) rememberWearOperationsBackHandler(true, ::back)
    WearList(
        onBack = onParent?.let { ::back },
        onClosePanel = {
            val action = pending
            pending = null
            onClose()
            if (active && !isBusy) action?.invoke()
        },
        onPanelClosing = {
            if (!closing) onClosing()
            closing = true
        },
        closePanelRequested = closing || pending != null,
        isBusy = isBusy,
        listState = listState,
    ) { spec ->
        content(spec, enabled, dispatch@ { closeBeforeAction, action ->
            if (!active || isBusy || closing || pending != null) return@dispatch
            if (closeBeforeAction) {
                pending = action
                return@dispatch
            }
            action()
        })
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
    WearMenuPanel(commands.size, onClose, onClosing, onParent, isBusy) { spec, enabled, submit ->
        items(commands, key = { it.id }) { command ->
            WearSettingsJumpPageWidget(
                spec, command.label,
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
