// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Text
import org.lsposed.manager.R

/** Notices keep confirmation at the edge. */
@Composable
internal fun WearNoticeDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    icon: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmLabel: String? = null,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit = onDismissRequest,
) {
    if (LocalConfiguration.current.isScreenRound) {
        AlertDialog(
            verticalArrangement = WearDialogVerticalArrangement,
            visible = visible,
            onDismissRequest = onDismissRequest,
            title = title,
            icon = icon,
            text = text,
            contentPadding = wearDialogContentPadding(edgeButton = true),
            edgeButton = {
                EdgeButton(
                    onClick = onConfirm,
                    buttonSize = EdgeButtonSize.Medium,
                    enabled = confirmEnabled,
                ) {
                    if (confirmLabel == null) {
                        AlertDialogDefaults.ConfirmIcon(this)
                        return@EdgeButton
                    }
                    Text(confirmLabel)
                }
            },
        ) {}
        return
    }
    val layoutDirection = LocalLayoutDirection.current
    AlertDialog(
        verticalArrangement = WearDialogVerticalArrangement,
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = title,
        icon = icon,
        text = text,
        transformationSpec = rememberWearTransformationSpec(),
        contentPadding = { isScrollable ->
            val defaults = if (icon != null) {
                AlertDialogDefaults.buttonStackWithIconContentPadding(isScrollable)
            } else {
                AlertDialogDefaults.buttonStackContentPadding(isScrollable)
            }
            PaddingValues(
                start = defaults.calculateStartPadding(layoutDirection),
                top = AlertDialogDefaults.contentPadding().calculateTopPadding(),
                end = defaults.calculateEndPadding(layoutDirection),
                // The circular footer needs no round-screen space below the final item.
                bottom = 8.dp,
            )
        },
    ) {
        item {
            WearPageFooterButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                label = confirmLabel,
                contentDescription = confirmLabel ?: uiStrings()(R.string.ui_confirm),
            )
        }
    }
}
