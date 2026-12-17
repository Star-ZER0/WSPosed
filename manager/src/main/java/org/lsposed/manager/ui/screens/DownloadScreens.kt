// Adapted from BakaSU Wear DownloadsPage, DownloadDetailPage and ModuleDownloadScreen
// (GPL-3.0), Hanhan_awa, 0b75f151.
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.data.RepoModule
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
internal data class DownloadRoute(val url: String) : NavKey

// URL is the existing download history identity; names and list positions are not unique.
internal fun ManagerState.findDownload(url: String): RepoAsset? =
    downloading?.takeIf { it.url == url } ?: downloads.firstOrNull { it.url == url }

internal fun ManagerState.downloadModule(url: String): RepoModule? =
    (repositoryDetails.values.asSequence().mapNotNull { it.module } + repository.asSequence())
        .filter { module -> module.releases.any { release -> release.assets.any { it.url == url } } }
        .distinctBy { it.packageName }
        .singleOrNull()

@Composable
internal fun DownloadsScreen(state: ManagerState, onBack: () -> Unit, navigate: (NavKey) -> Unit) {
    val s = uiStrings()
    val listState = rememberTransformingLazyColumnState()
    val icons = state.rememberCatalogApps()
    val tasks = (listOfNotNull(state.downloading) + state.downloads).distinctBy { it.url }
    WearList(pageTitle = s(R.string.ui_downloads), onBack = onBack, listState = listState) { spec ->
        if (tasks.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_downloads)) }
        items(tasks, key = { it.url }) { task ->
            val module = remember(task.url, state.repositoryDetails, state.repository) { state.downloadModule(task.url) }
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
                    title = module?.name?.takeIf { it.isNotBlank() } ?: task.name,
                    onClick = { navigate(DownloadRoute(task.url)) },
                    transformed = false,
                    iconContent = {
                        CatalogAppIcon(module?.packageName, icons, ButtonDefaults.IconSize, framed = true)
                    },
                    description = s(if (state.downloading?.url == task.url) R.string.ui_downloading else R.string.ui_downloaded),
                )
            }
        }
    }
}

@Composable
internal fun DownloadDetailScreen(route: DownloadRoute, state: ManagerState, onBack: () -> Unit) {
    val s = uiStrings()
    val task = state.findDownload(route.url)
    val module = remember(task?.url, state.repositoryDetails, state.repository) {
        task?.let { state.downloadModule(it.url) }
    }
    val icons = state.rememberCatalogApps()
    val icon: @Composable (Dp) -> Unit = { size ->
        CatalogAppIcon(module?.packageName, icons, size, framed = true)
    }
    val title = module?.name?.takeIf { it.isNotBlank() } ?: task?.name ?: s(R.string.ui_downloads)
    if (task != null && state.downloading?.url == task.url) {
        WearModuleDownloadScreen(title, icon)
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
                Text(s(R.string.ui_downloaded))
                if (task.size > 0) Text(readableBytes(task.size))
            }
        }
        item {
            WearInfoCard(spec) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Column(Modifier.weight(1f)) {
                        Text(s(R.string.ui_download_file), style = MaterialTheme.typography.labelMedium)
                        Text(task.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun WearModuleDownloadScreen(name: String, icon: @Composable (Dp) -> Unit) {
    val s = uiStrings()
    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val statusStyle = MaterialTheme.typography.bodyMedium
    val statusHeight = with(LocalDensity.current) { statusStyle.lineHeight.toDp() + titleStyle.lineHeight.toDp() + 2.dp }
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
                    Text(s(R.string.ui_downloading), style = statusStyle, maxLines = 1)
                    // Keep the value line's space; RepoAsset has no received byte count.
                    Text(
                        " ",
                        modifier = Modifier.clearAndSetSemantics {},
                        style = titleStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
        WearEdgeProgressIndicator(progress = { 0f }, modifier = Modifier.progressSemantics())
    }
}
