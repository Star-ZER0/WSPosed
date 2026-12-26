// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.R

/** The caller owns visibility; closing always precedes the single confirmed submission. */
@Composable
internal fun WearConfirmDialog(
    title: String,
    message: String,
    subject: String? = null,
    destructive: Boolean = false,
    visible: Boolean = true,
    confirmEnabled: Boolean = true,
    onDismissRequest: () -> Unit,
    onCancel: () -> Unit = {},
    onConfirm: () -> Unit,
) {
    val s = uiStrings()
    var closed by remember(visible) { mutableStateOf(false) }
    val dismiss = {
        closed = true
        onDismissRequest()
    }
    val cancel = {
        if (!closed) {
            dismiss()
            onCancel()
        }
    }
    AlertDialog(
        visible = visible && !closed,
        onDismissRequest = cancel,
        verticalArrangement = WearDialogVerticalArrangement,
        contentPadding = wearDialogContentPadding(),
        transformationSpec = rememberWearTransformationSpec(),
        icon = {
            WearDialogIcon(
                if (destructive) Icons.Rounded.Error else Icons.Rounded.Info,
                tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(title) },
        text = subject?.let { { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) } },
        confirmButton = {
            // Match the Wear 1.7 confirm slot while exposing a real disabled button.
            FilledIconButton(
                enabled = confirmEnabled && !closed,
                modifier = Modifier.rotate(-45f).size(63.dp, 54.dp),
                shapes = IconButtonDefaults.shapes(CircleShape),
                onClick = {
                    if (!confirmEnabled || closed) return@FilledIconButton
                    dismiss()
                    onConfirm()
                },
                colors = if (destructive) IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) else IconButtonDefaults.filledIconButtonColors(),
            ) {
                Icon(Icons.Rounded.Check, s(R.string.ui_confirm), Modifier.rotate(45f))
            }
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = cancel) {
                Icon(Icons.Rounded.Close, s(R.string.ui_cancel))
            }
        },
    ) {
        if (message.isNotBlank()) item("message") {
            Text(message, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}
