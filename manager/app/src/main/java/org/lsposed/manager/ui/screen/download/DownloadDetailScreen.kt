// Adapted from BakaSU Wear DownloadDetailPage and ModuleDownloadScreen
// (GPL-3.0), Hanhan_awa, 0b75f151 and 826956800.
package org.lsposed.manager.ui.screen.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.progressSemantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import java.text.DateFormat
import java.util.Date
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadState
import org.lsposed.manager.data.download.DownloadStatus
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.CatalogAppIcon
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearEdgeProgressIndicator
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearInfoCard
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearTimeText
import org.lsposed.manager.ui.component.readableBytes
import org.lsposed.manager.ui.component.rememberCatalogApps
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun DownloadDetailScreen(route: WearRoute.DownloadDetail, state: ManagerState, actions: ManagerActions, onBack: () -> Unit) {
    val s = uiStrings()
    val task = state.downloads.firstOrNull { it.id == route.id }
    val icons = state.rememberCatalogApps()
    val icon: @Composable (Dp) -> Unit = { size ->
        CatalogAppIcon(task?.packageName, icons, size, framed = true)
    }
    val title = task?.moduleName?.ifBlank { task.asset.name } ?: s(R.string.ui_downloads)
    if (task != null && task.active) {
        WearModuleDownloadScreen(task, icon) { actions.cancelDownload(task.id) }
        return
    }
    WearList(pageTitle = title, onBack = onBack) { spec ->
        if (task == null) {
            item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_download_record_missing)) }
            return@WearList
        }
        item {
            WearInfoCard(spec) {
                icon(24.dp)
                Text(
                    task.summary(s),
                    color = if (task.status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
                if (task.version.isNotBlank()) Text(task.version)
                val received = readableBytes(task.downloadedBytes).ifEmpty { "0 B" }
                val total = readableBytes(task.totalBytes).ifEmpty { s(R.string.ui_unknown) }
                Text("$received / $total")
                if (task.totalBytes > 0) Text(task.progressText())
            }
        }
        item {
            WearInfoCard(spec) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Column(Modifier.weight(1f)) {
                        Text(s(R.string.ui_download_file), style = MaterialTheme.typography.labelMedium)
                        Text(task.asset.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item("started-at") {
            val locale = LocalConfiguration.current.locales[0]
            val formattedTime = remember(task.startedAt, locale) {
                DateFormat.getDateTimeInstance(DateFormat.DEFAULT, DateFormat.DEFAULT, locale).format(Date(task.startedAt))
            }
            WearInfoCard(spec) {
                Text(formattedTime)
            }
        }
        item {
            if (task.status == DownloadStatus.COMPLETED) {
                WearActionButton(spec, Icons.Rounded.Save, s(R.string.ui_save_log), { actions.exportDownload(task.id) }, enabled = !state.busy)
                return@item
            }
            WearActionButton(
                spec,
                Icons.Rounded.Refresh,
                s(R.string.ui_download_retry),
                { actions.retryDownload(task.id) },
                enabled = state.downloads.none { it.active && it.matches(task.asset) },
            )
        }
    }
}

@Composable
private fun WearModuleDownloadScreen(task: DownloadState, icon: @Composable (Dp) -> Unit, onCancel: () -> Unit) {
    val s = uiStrings()
    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val statusStyle = MaterialTheme.typography.bodyMedium
    val statusHeight = with(LocalDensity.current) { statusStyle.lineHeight.toDp() + titleStyle.lineHeight.toDp() + 2.dp }
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(contentPadding = PaddingValues(0.dp), timeText = { WearTimeText() }, overscrollEffect = null) {
            Column(
                modifier = Modifier.fillMaxSize().wrapContentHeight().fillMaxHeight(0.84f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    icon(minOf(maxWidth * 0.32f, maxHeight))
                }
                Text(
                    task.moduleName.ifBlank { task.asset.name },
                    modifier = Modifier.fillMaxWidth(0.72f),
                    style = titleStyle,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(0.72f).heightIn(min = statusHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Text(
                        s(if (task.status == DownloadStatus.PENDING) R.string.ui_download_queued else R.string.ui_downloading),
                        style = statusStyle,
                        maxLines = 1,
                    )
                    Text(
                        task.progressText(),
                        style = titleStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                FilledTonalIconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, s(R.string.ui_cancel))
                }
            }
        }
        WearEdgeProgressIndicator(
            progress = { task.fraction ?: 0f },
            modifier = task.fraction?.let { Modifier.progressSemantics(it) } ?: Modifier.progressSemantics(),
        )
    }
}
