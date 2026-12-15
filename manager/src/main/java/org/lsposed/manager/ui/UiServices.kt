package org.lsposed.manager.ui

import org.lsposed.manager.data.ModuleEntry

internal class UiServices(
    val openLink: (String) -> Unit,
    val copy: (String) -> Unit,
    val exportBackup: (ModuleEntry?) -> Unit,
    val restoreBackup: (ModuleEntry?) -> Unit,
    private val requestConfirmation: (UiConfirmation) -> Unit,
    val shareLink: (String) -> Unit,
    val notice: (String, String) -> Unit,
) {
    fun confirm(
        title: String,
        text: String,
        requiresConnection: Boolean = true,
        subject: String? = null,
        destructive: Boolean = false,
        onConfirm: () -> Unit,
    ) = requestConfirmation(UiConfirmation(title, text, requiresConnection, subject, destructive, onConfirm))
}

internal data class UiConfirmation(
    val title: String,
    val text: String,
    val requiresConnection: Boolean,
    val subject: String?,
    val destructive: Boolean,
    val action: () -> Unit,
)

internal class BackGuard {
    var intercept: (() -> Boolean)? = null
}

internal data class UiNotice(val title: String, val text: String)
