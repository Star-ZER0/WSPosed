// Adapted from BakaSU Wear DownloadDetailPage and ModuleDownloadScreen (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screen.download

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import java.text.DateFormat
import java.util.Date
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadState
import org.lsposed.manager.data.download.DownloadStatus
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.RepositoryModuleIcon
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearEdgeProgressIndicator
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearInfoCard
import org.lsposed.manager.ui.component.WearInfoRow
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearTimeText
import org.lsposed.manager.ui.component.rememberCatalogApps
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun DownloadDetailScreen(route: WearRoute.DownloadDetail, state: ManagerState, actions: ManagerActions, onBack: () -> Unit) {
    val s = uiStrings()
    val task = state.downloads.firstOrNull { it.id == route.id }
    val icons = state.rememberCatalogApps()
    val iconUrl = remember(task?.packageName, task?.iconUrl, state.repository) {
        task?.iconUrl?.ifBlank { state.repository.firstOrNull { it.packageName == task.packageName }?.iconUrl.orEmpty() }.orEmpty()
    }
    val icon: @Composable (Dp) -> Unit = { size ->
        if (task != null) RepositoryModuleIcon(task.packageName, icons, size, iconUrl)
    }
    val title = task?.moduleName?.ifBlank { task.asset.name } ?: s(R.string.ui_downloads)
    if (task != null && (task.active || (route.live && task.failed))) {
        WearModuleDownloadScreen(task, icon)
        return
    }
    WearList(pageTitle = title, onBack = onBack) { spec ->
        if (task == null) {
            item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_download_record_missing)) }
            return@WearList
        }
        val failed = task.failed
        item {
            WearInfoCard(spec) {
                icon(24.dp)
                Text(
                    s(
                        when {
                            task.status == DownloadStatus.COMPLETED -> R.string.ui_download_complete
                            task.status == DownloadStatus.CANCELLED -> R.string.ui_download_cancelled
                            else -> R.string.ui_download_failed
                        },
                    ),
                )
                if (task.status == DownloadStatus.FAILED) Text(task.failureDetail(s))
                Text(
                    s(
                        R.string.ui_download_size,
                        formatFileSize(task.downloadedBytes),
                        if (task.totalBytes > 0) formatFileSize(task.totalBytes) else s(R.string.ui_unknown),
                    ),
                )
                if (task.totalBytes > 0) Text(s(R.string.ui_download_percent, task.progress))
            }
        }
        item {
            WearInfoCard(spec) {
                WearInfoRow(Icons.AutoMirrored.Rounded.InsertDriveFile, s(R.string.ui_download_file), task.asset.name)
            }
        }
        item("started-at") {
            val locale = LocalConfiguration.current.locales[0]
            val formattedTime = remember(task.startedAt, locale) {
                DateFormat.getDateTimeInstance(DateFormat.DEFAULT, DateFormat.DEFAULT, locale).format(Date(task.startedAt))
            }
            WearInfoCard(spec) {
                WearInfoRow(Icons.Rounded.Schedule, s(R.string.ui_download_started), formattedTime)
            }
        }
        item {
            if (failed) {
                WearActionButton(
                    spec,
                    Icons.Rounded.Refresh,
                    s(R.string.ui_download_retry),
                    { actions.retryDownload(task.id) },
                    enabled = state.downloads.none { it.active && it.matches(task.asset) },
                )
            } else {
                WearActionButton(spec, Icons.Rounded.Save, s(R.string.ui_save_log), { actions.exportDownload(task.id) }, enabled = !state.busy)
            }
        }
    }
}

@Composable
private fun WearModuleDownloadScreen(task: DownloadState, icon: @Composable (Dp) -> Unit) {
    val s = uiStrings()
    val failed = task.failed
    val reduceMotion = LocalReduceMotion.current
    val failedProgress = remember { Animatable(0f) }
    LaunchedEffect(failed, reduceMotion) {
        if (failed) {
            failedProgress.snapTo(task.fraction ?: 0f)
            failedProgress.animateTo(1f, if (reduceMotion) snap() else tween(200))
        } else {
            failedProgress.snapTo(0f)
        }
    }
    val failureTitle = s(R.string.ui_download_failed)
    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val statusStyle = MaterialTheme.typography.bodyMedium
    val statusHeight = with(LocalDensity.current) { statusStyle.lineHeight.toDp() + titleStyle.lineHeight.toDp() + 2.dp }
    val name = task.moduleName.ifBlank { task.asset.name }
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(contentPadding = PaddingValues(0.dp), timeText = { WearTimeText() }, overscrollEffect = null) {
            Column(
                modifier = Modifier.fillMaxSize().wrapContentHeight().fillMaxHeight(0.78f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    icon(minOf(maxWidth * 0.32f, maxHeight))
                }
                Text(
                    name,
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
                    if (failed) {
                        Text(
                            task.failureDetail(s),
                            style = statusStyle,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val progressText = task.fraction?.let { s(R.string.ui_download_percent, task.progress) }
                            ?: formatFileSize(task.downloadedBytes)
                        Text(s(R.string.ui_downloading), style = statusStyle, maxLines = 1)
                        Text(progressText, style = titleStyle, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
            }
        }
        WearEdgeProgressIndicator(
            progress = { if (failed) failedProgress.value else task.fraction ?: 0f },
            modifier = Modifier.semantics {
                if (failed) {
                    contentDescription = failureTitle
                } else {
                    progressBarRangeInfo = task.fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
                }
            },
            indicatorColor = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}
