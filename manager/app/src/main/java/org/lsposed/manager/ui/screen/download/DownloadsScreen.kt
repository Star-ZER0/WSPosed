// Adapted from BakaSU Wear DownloadsPage (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screen.download

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import java.util.Locale
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadFailure
import org.lsposed.manager.data.download.DownloadState
import org.lsposed.manager.data.download.DownloadStatus
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.repository.MAX_DOWNLOAD_BYTES
import org.lsposed.manager.ui.component.RepositoryModuleIcon
import org.lsposed.manager.ui.component.UiStrings
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearConfirmDialog
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearIconAction
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearModuleSwipeActions
import org.lsposed.manager.ui.component.rememberCatalogApps
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.viewmodel.ManagerActions

internal fun formatFileSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    val tb = gb * 1024
    return when {
        safe >= tb -> String.format(Locale.US, "%.2f TB", safe / tb)
        safe >= gb -> String.format(Locale.US, "%.2f GB", safe / gb)
        safe >= mb -> String.format(Locale.US, "%.2f MB", safe / mb)
        safe >= kb -> String.format(Locale.US, "%.2f KB", safe / kb)
        else -> "$safe B"
    }
}

internal fun DownloadState.summary(s: UiStrings): String = when (status) {
    DownloadStatus.PENDING,
    DownloadStatus.DOWNLOADING,
    -> if (totalBytes > 0) s(R.string.ui_download_percent, progress) else s(R.string.ui_downloading)

    DownloadStatus.COMPLETED -> s(R.string.ui_download_complete)

    DownloadStatus.CANCELLED -> s(R.string.ui_download_cancelled)

    DownloadStatus.FAILED -> when (failure) {
        DownloadFailure.VERIFY_FAILED -> s(R.string.ui_download_verify_failed)
        else -> s(R.string.ui_download_failed)
    }
}

internal fun DownloadState.failureDetail(s: UiStrings): String = when (failure) {
    DownloadFailure.VERIFY_FAILED -> s(R.string.ui_download_verify_failed_content, asset.name)
    DownloadFailure.INTERRUPTED -> s(R.string.ui_download_interrupted)
    DownloadFailure.MISSING -> s(R.string.ui_download_missing)
    DownloadFailure.SIZE_LIMIT -> s(R.string.ui_size_limit, MAX_DOWNLOAD_BYTES / 1024 / 1024)
    null -> s(R.string.ui_download_failed_content, asset.name)
}

@Composable
internal fun DownloadsScreen(
    state: ManagerState,
    actions: ManagerActions,
    onBack: () -> Unit,
    navigate: (NavKey) -> Unit,
) {
    val s = uiStrings()
    val listState = rememberTransformingLazyColumnState()
    val icons = state.rememberCatalogApps()
    val repoIcons = remember(state.repository) {
        state.repository.associate { it.packageName to it.iconUrl }
    }
    val tasks = state.downloads
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val deleteLabel = s(R.string.ui_delete_history)
    WearList(
        pageTitle = s(R.string.ui_downloads),
        onBack = onBack,
        listState = listState,
        onConfirm = { confirmClear = true }.takeIf { tasks.isNotEmpty() },
        confirmLabel = s(R.string.ui_download_clear_all).takeIf { tasks.isNotEmpty() },
    ) { spec ->
        if (tasks.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_downloads)) }
        items(tasks, key = { it.id }, contentType = { "download" }) { task ->
            val iconUrl = task.iconUrl.ifBlank { repoIcons[task.packageName].orEmpty() }
            WearModuleSwipeActions(
                spec,
                { listState.isScrollInProgress },
                primary = WearIconAction(
                    Icons.Rounded.Delete,
                    deleteLabel,
                    { pendingRemoval = task.id },
                    destructive = true,
                ),
            ) {
                WearSettingsJumpPageWidget(
                    spec = spec,
                    title = task.moduleName.ifBlank { task.asset.name },
                    onClick = { navigate(WearRoute.DownloadDetail(task.id)) },
                    transformed = false,
                    iconContent = {
                        RepositoryModuleIcon(task.packageName, icons, ButtonDefaults.IconSize, iconUrl)
                    },
                    secondaryLabelContent = {
                        WearAutoMarqueeText(task.summary(s), maxLines = 2)
                    },
                )
            }
        }
    }
    val removalTarget = pendingRemoval
    key(removalTarget) {
        WearConfirmDialog(
            title = s(R.string.ui_download_remove_title),
            message = s(R.string.ui_download_remove_message),
            destructive = true,
            visible = removalTarget != null,
            onDismissRequest = { pendingRemoval = null },
            onConfirm = { removalTarget?.let(actions::removeDownload) },
        )
    }
    WearConfirmDialog(
        title = s(R.string.ui_download_clear_all),
        message = s(R.string.ui_download_clear_message),
        destructive = true,
        visible = confirmClear,
        onDismissRequest = { confirmClear = false },
        onConfirm = actions::clearDownloads,
    )
}
