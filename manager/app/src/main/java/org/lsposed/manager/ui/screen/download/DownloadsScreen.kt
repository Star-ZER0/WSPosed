// Adapted from BakaSU Wear DownloadsPage (GPL-3.0), Hanhan_awa, 0b75f151 and 826956800.
package org.lsposed.manager.ui.screen.download

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadFailure
import org.lsposed.manager.data.download.DownloadState
import org.lsposed.manager.data.download.DownloadStatus
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.repository.MAX_DOWNLOAD_BYTES
import org.lsposed.manager.ui.component.CatalogAppIcon
import org.lsposed.manager.ui.component.UiStrings
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.readableBytes
import org.lsposed.manager.ui.component.rememberCatalogApps
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.WearRoute

internal fun DownloadState.progressText(): String = fraction?.let { "${(it * 100).toInt()}%" }
    ?: readableBytes(downloadedBytes).ifEmpty { "0 B" }

internal fun DownloadState.summary(s: UiStrings): String = when (status) {
    DownloadStatus.PENDING -> s(R.string.ui_download_queued)

    DownloadStatus.DOWNLOADING -> "${s(R.string.ui_downloading)} · ${progressText()}"

    DownloadStatus.COMPLETED -> s(R.string.ui_downloaded)

    DownloadStatus.CANCELLED -> s(R.string.ui_download_cancelled)

    DownloadStatus.FAILED -> when (failure) {
        DownloadFailure.INTERRUPTED -> s(R.string.ui_download_interrupted)
        DownloadFailure.MISSING -> s(R.string.ui_download_missing)
        DownloadFailure.SIZE_LIMIT -> s(R.string.ui_size_limit, MAX_DOWNLOAD_BYTES / 1024 / 1024)
        null -> s(R.string.ui_download_failed)
    }
}

@Composable
internal fun DownloadsScreen(state: ManagerState, onBack: () -> Unit, navigate: (NavKey) -> Unit) {
    val s = uiStrings()
    val listState = rememberTransformingLazyColumnState()
    val icons = state.rememberCatalogApps()
    val tasks = state.downloads
    WearList(pageTitle = s(R.string.ui_downloads), onBack = onBack, listState = listState) { spec ->
        if (tasks.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_downloads)) }
        items(tasks, key = { it.id }, contentType = { "download" }) { task ->
            // The upstream swipe container owns this transform. There is no delete action here.
            Box(
                Modifier.transformedHeight(this, spec).graphicsLayer {
                    with(spec) { applyContainerTransformation(scrollProgress) }
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    clip = false
                }.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
            ) {
                WearSettingsJumpPageWidget(
                    spec = spec,
                    title = task.moduleName.ifBlank { task.asset.name },
                    onClick = { navigate(WearRoute.DownloadDetail(task.id)) },
                    transformed = false,
                    iconContent = {
                        CatalogAppIcon(task.packageName, icons, ButtonDefaults.IconSize, framed = true)
                    },
                    description = listOfNotNull(
                        task.summary(s),
                        task.version,
                        task.asset.name.takeIf { task.moduleName.isNotBlank() },
                    ).filter(String::isNotBlank).joinToString(" · "),
                )
            }
        }
    }
}
