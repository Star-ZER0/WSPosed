// Adapted from BakaSU Wear DownloadsPage, DownloadDetailPage and ModuleDownloadScreen
// (GPL-3.0), Hanhan_awa, 0b75f151 and 826956800.
package org.lsposed.manager.ui.screens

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
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.wear.compose.material3.FilledTonalIconButton
import java.text.DateFormat
import java.util.Date
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppCard
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.ui.components.WearOutlinedInfoCard
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.DownloadState
import org.lsposed.manager.data.DownloadStatus
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.ui.components.UiStrings
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.CatalogAppIcon
import org.lsposed.manager.ui.components.WearEdgeProgressIndicator
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearInfoCard
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.WearTimeText
import org.lsposed.manager.ui.components.readableBytes
import org.lsposed.manager.ui.components.rememberCatalogApps
import org.lsposed.manager.ui.components.uiStrings

@Serializable
internal data object DownloadsRoute : NavKey

@Serializable
internal data class DownloadRoute(val id: String) : NavKey

internal fun DownloadState.progressText(): String = fraction?.let { "${(it * 100).toInt()}%" }
    ?: readableBytes(downloadedBytes).ifEmpty { "0 B" }

internal fun DownloadState.summary(s: UiStrings): String = when (status) {
    DownloadStatus.PENDING -> s(R.string.ui_download_queued)
    DownloadStatus.DOWNLOADING -> "${s(R.string.ui_downloading)} · ${progressText()}"
    DownloadStatus.COMPLETED -> s(R.string.ui_downloaded)
    DownloadStatus.CANCELLED -> s(R.string.ui_download_cancelled)
    DownloadStatus.FAILED -> s(R.string.ui_download_failed)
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
            WearSettingsJumpPageWidget(
                spec = spec,
                title = task.moduleName.ifBlank { task.asset.name },
                onClick = { navigate(DownloadRoute(task.id)) },
                iconContent = {
                    CatalogAppIcon(task.packageName, icons, ButtonDefaults.IconSize, framed = true)
                },
                description = listOfNotNull(
                    task.summary(s), task.version, task.asset.name.takeIf { task.moduleName.isNotBlank() },
                ).filter(String::isNotBlank).joinToString(" · "),
            )
        }
    }
}

@Composable
internal fun DownloadDetailScreen(route: DownloadRoute, state: ManagerState, actions: ManagerActions, onBack: () -> Unit) {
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
    val isCompleted = task?.status == DownloadStatus.COMPLETED
    val primaryActionEnabled = when {
        task == null -> false
        isCompleted -> !state.busy
        else -> state.downloads.none { it.active && it.matches(task.asset) }
    }
    WearList(
        pageTitle = title,
        onBack = if (task == null) onBack else null,
        onConfirm = task?.let {
            {
                if (isCompleted) actions.exportDownload(it.id) else actions.retryDownload(it.id)
            }
        },
        confirmLabel = task?.let { s(if (isCompleted) R.string.ui_save_log else R.string.ui_download_retry) },
        confirmIcon = if (isCompleted) Icons.Rounded.Save else Icons.Rounded.Refresh,
        confirmEnabled = primaryActionEnabled,
    ) { spec ->
        if (task == null) {
            item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_download_record_missing)) }
            return@WearList
        }
        item("summary") {
            val received = readableBytes(task.downloadedBytes).ifEmpty { "0 B" }
            val total = readableBytes(task.totalBytes).ifEmpty { s(R.string.ui_unknown) }
            AppCard(
                appName = { Text(task.version.ifBlank { s(R.string.ui_downloads) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                appImage = { icon(CardDefaults.AppImageSize) },
                title = { Text(task.summary(s), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                time = if (task.totalBytes > 0) ({ Text(task.progressText()) }) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, spec)
                    .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("$received / $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    task.fraction?.let { fraction ->
                        LinearProgressIndicator(
                            progress = { fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    task.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        item("file") {
            WearOutlinedInfoCard(spec) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, Modifier.size(ButtonDefaults.IconSize), tint = MaterialTheme.colorScheme.primary)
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
            WearOutlinedInfoCard(spec) {
                Text(formattedTime, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
                    Text(s(if (task.status == DownloadStatus.PENDING) R.string.ui_download_queued else R.string.ui_downloading),
                        style = statusStyle, maxLines = 1)
                    Text(
                        task.progressText(),
                        style = MaterialTheme.typography.numeralMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                FilledTonalIconButton(
                    onClick = onCancel,
                    shapes = IconButtonDefaults.animatedShapes(),
                ) {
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
