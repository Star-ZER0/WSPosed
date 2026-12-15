// Adapted from BakaSU Wear's WearDownloadsPage and WearDownloadDetailPage (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import org.lsposed.manager.ui.components.WearTimeText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearInfoCard
import org.lsposed.manager.ui.components.WearInfoRow
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearPageHeader
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.uiStrings

@Serializable
internal data object DownloadsRoute : NavKey

@Serializable
internal data class DownloadRoute(val url: String) : NavKey

// URL is the existing download history identity; names and list positions are not unique.
internal fun ManagerState.findDownload(url: String): RepoAsset? =
    downloading?.takeIf { it.url == url } ?: downloads.firstOrNull { it.url == url }

@Composable
internal fun DownloadsScreen(state: ManagerState, onBack: () -> Unit, navigate: (NavKey) -> Unit) {
    val s = uiStrings()
    val listState = rememberTransformingLazyColumnState()
    val tasks = (listOfNotNull(state.downloading) + state.downloads).distinctBy { it.url }
    WearList(onBack = onBack, listState = listState) { spec ->
        item { WearPageHeader(spec, s(R.string.ui_downloads)) }
        if (tasks.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_downloads)) }
        items(tasks, key = { it.url }) { task ->
            WearSettingsJumpPageWidget(
                spec = spec,
                title = task.name,
                onClick = { navigate(DownloadRoute(task.url)) },
                icon = Icons.Rounded.Download,
                description = s(if (state.downloading?.url == task.url) R.string.ui_working else R.string.ui_downloaded),
            )
        }
    }
}

@Composable
internal fun DownloadDetailScreen(route: DownloadRoute, state: ManagerState, onBack: () -> Unit) {
    val s = uiStrings()
    val task = state.findDownload(route.url)
    if (task != null && state.downloading?.url == task.url) {
        WearModuleDownloadScreen(task.name)
        return
    }
    WearList(onBack = onBack) { spec ->
        item { WearPageHeader(spec, task?.name ?: s(R.string.ui_downloads)) }
        if (task == null) {
            item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_download_record_missing)) }
        }
        if (task != null) {
            item {
                WearInfoCard(spec) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Text(s(if (state.downloading?.url == task.url) R.string.ui_working else R.string.ui_downloaded))
                }
            }
            item {
                WearInfoCard(spec) {
                    WearInfoRow(Icons.AutoMirrored.Rounded.InsertDriveFile, s(R.string.ui_download_file), task.name)
                }
            }
        }
    }
}

// Presentation extracted from BakaSU WearModuleDownloadScreen (GPL-3.0).
// A exposes neither transferred bytes nor a progress fraction.
@Composable
private fun WearModuleDownloadScreen(name: String) {
    val s = uiStrings()
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            contentPadding = PaddingValues(0.dp),
            timeText = { WearTimeText() },
            overscrollEffect = null,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val iconSize = minOf(maxWidth * 0.32f, maxHeight * 0.24f)
                Column(
                    Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = maxWidth * 0.14f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(iconSize))
                    Text(
                        name,
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(s(R.string.ui_working), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
            }
        }
        CircularProgressIndicator(Modifier.fillMaxSize())
    }
}
