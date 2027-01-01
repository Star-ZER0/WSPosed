// Adapted from BakaSU Wear's WearLogsPage (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screen.logs

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearBadge
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearInfoCard
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearLoadFailureContent
import org.lsposed.manager.ui.component.WearRefreshItem
import org.lsposed.manager.ui.component.isAtWearListStart
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.LogsUiOptions
import org.lsposed.manager.ui.navigation.OperationsPage
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun LogsScreen(
    state: ManagerState,
    actions: ManagerActions,
    options: LogsUiOptions,
    navigate: (NavKey) -> Unit,
    onBack: () -> Unit,
    search: WearRoute.SearchInput? = null,
) {
    val s = uiStrings()
    val query = search?.query.orEmpty()
    val levelFilter = options.levelFilter
    val wrap = options.wrap
    val raw = options.raw
    val list = rememberTransformingLazyColumnState()
    val sourceEntries = remember(state.logText, state.logVerbose) { parseLogEntries(state.logText, state.logVerbose) }
    // Parsed cards put the newest record first; raw mode preserves the service's line order.
    val entries = remember(sourceEntries, raw) {
        if (raw) sourceEntries else sourceEntries.asReversed()
    }
    val visible = remember(entries, query, levelFilter) {
        entries.filter { entry ->
            (levelFilter.isEmpty() || levelFilter == entry.level) && entry.line.contains(query.trim(), ignoreCase = true)
        }
    }
    LaunchedEffect(state.frameworkAvailable) {
        if (state.frameworkAvailable && !state.logLoaded && !state.logLoading && state.logFailure == null) actions.refreshLogs(state.logVerbose)
    }
    LaunchedEffect(options.scrollCommand, list) {
        val command = options.scrollCommand ?: return@LaunchedEffect
        options.consumeScroll()
        val targetIndex = if (command.toBottom) (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0) else 0
        list.scrollToItem(targetIndex)
    }
    val tolerance = with(LocalDensity.current) { 2.dp.roundToPx() }
    val top = remember(list, tolerance) { derivedStateOf { list.isAtWearListStart(tolerance) } }.value
    var previous by remember { mutableStateOf(visible) }
    SideEffect {
        if (previous != visible && top && !list.isScrollInProgress) list.requestScrollToItem(0)
        previous = visible
    }
    val busy = state.busy || state.logLoading
    WearList(
        pageTitle = s(if (search == null) R.string.ui_logs else R.string.ui_search_logs),
        listState = list,
        isLoading = state.logLoading && !state.logLoaded,
        isRefreshing = state.logLoading && state.logLoaded,
        isBusy = state.busy,
        onBack = onBack,
        onOpenPanel = if (search == null) ({ navigate(WearRoute.Operations(OperationsPage.Logs)) }) else null,
        hasOperationsPanel = search == null,
        panelLabel = s(R.string.ui_operations),
    ) { spec ->
        if (search != null) {
            item("search") {
                WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search) }, colors = ButtonDefaults.filledTonalButtonColors())
            }
        }
        if (state.logFailure != null) {
            item("failure") {
                WearLoadFailureContent(spec, state.logFailure, title = s(R.string.ui_log_read_failed))
            }
        }
        if (state.logFailure == null && visible.isEmpty()) {
            item("empty") {
                WearEmptyState(
                    spec,
                    if (entries.isEmpty()) Icons.AutoMirrored.Rounded.Article else Icons.Rounded.SearchOff,
                    s(if (entries.isEmpty()) R.string.ui_log_empty else R.string.ui_no_results),
                )
            }
        }
        items(
            visible,
            key = { it.key },
            contentType = { entry ->
                when {
                    entry.section != null -> "log-section"
                    raw -> "log-raw"
                    else -> "log-parsed"
                }
            },
        ) { entry ->
            entry.section?.let { section ->
                WearRefreshItem(spec) {
                    Text(
                        "beginning of $section",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                return@items
            }
            if (raw) {
                WearInfoCard(spec) {
                    Text(
                        entry.line,
                        if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState()),
                        softWrap = wrap,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                return@items
            }
            val colors = MaterialTheme.colorScheme
            WearRefreshItem(spec) {
                TitleCard(
                    onClick = { navigate(WearRoute.LogDetail(entry.key)) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    transformation = SurfaceTransformation(spec),
                    title = {
                        val frame = entry.frame
                        if (frame == null) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        } else {
                            WearAutoMarqueeText(frame.target, style = MaterialTheme.typography.titleSmall)
                        }
                    },
                    subtitle = entry.level?.let { level ->
                        { WearBadge(level, containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer) }
                    },
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            entry.frame?.raw?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (entry.frame == null && entry.message.isNotEmpty()) {
                                Text(entry.message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (entry.time.isNotEmpty()) Text(entry.time, style = MaterialTheme.typography.bodyExtraSmall, color = colors.onSurfaceVariant)
                        }
                    },
                )
            }
        }
        if (state.logFailure != null) {
            item("retry") {
                WearSettingsJumpPageWidget(
                    spec,
                    s(R.string.ui_refresh),
                    { actions.refreshLogs(state.logVerbose) },
                    icon = Icons.Rounded.Refresh,
                    enabled = state.frameworkAvailable && !busy,
                )
            }
        }
    }
}
