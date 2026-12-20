// Adapted from BakaSU Wear's WearLogsPage (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screens

import org.lsposed.manager.ui.components.WearActionButton
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextToggleButton
import androidx.wear.compose.material3.TextToggleButtonDefaults
import androidx.wear.compose.material3.TitleCard
import org.lsposed.manager.ui.components.WearOutlinedInfoCard
import org.lsposed.manager.ui.components.WearScaledItem
import kotlinx.coroutines.launch
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.WearAutoMarqueeText
import org.lsposed.manager.ui.components.WearBadge
import org.lsposed.manager.ui.components.WearCommandPanel
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearIconButtonGroup
import org.lsposed.manager.ui.components.WearInfoCard
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearLoadFailureContent
import org.lsposed.manager.ui.components.WearMenuCommand
import org.lsposed.manager.ui.components.WearMenuPanel
import org.lsposed.manager.ui.components.WearOperationsHost
import org.lsposed.manager.ui.components.WearPageHeader
import org.lsposed.manager.ui.components.WearRefreshItem
import org.lsposed.manager.ui.components.WearSectionHeader
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.WearSettingsSwitchWidget
import org.lsposed.manager.ui.components.isAtWearListStart
import org.lsposed.manager.ui.components.uiStrings

private val logHeader = Regex("""^\[\s*([^]]+)]\s*(.*)$""")
private val timestamp = Regex("""^((?:\d{4}-)?\d\d-\d\d\s+\d\d:\d\d:\d\d[.,]?\d*)""")
private val source = Regex("""(?:^|\s)([VDIWEFA])/([^/]+)$""")
private val stackFrame = Regex("""^\s*(at)\s+(.+)$""")
private val logSection = Regex("""^-+\s+beginning of\s+(.+)$""", RegexOption.IGNORE_CASE)

private data class StackFrame(val target: String, val raw: String)

private data class LogEntry(val line: String, val occurrence: Int, val verbose: Boolean) {
    val key = "$verbose:$occurrence:$line"
    private val match = logHeader.matchEntire(line)
    private val header = match?.groupValues?.get(1).orEmpty().trim()
    val time = timestamp.find(header)?.value.orEmpty()
    private val tag = source.find(header)
    val title = tag?.groupValues?.get(2) ?: header.ifEmpty { line }
    val level = tag?.groupValues?.get(1)
    val message = match?.groupValues?.get(2).orEmpty()
    val frame = stackFrame.matchEntire(message.ifEmpty { line })?.let {
        StackFrame(it.groupValues[2], message.ifEmpty { line })
    }
    val section = logSection.matchEntire(line.trim())?.groupValues?.get(1)
}

private fun parseLogEntries(text: String, verbose: Boolean): List<LogEntry> {
    val seen = mutableMapOf<String, Int>()
    return text.lineSequence().filterNot(String::isBlank).map { line ->
        val occurrence = seen.getOrDefault(line, 0)
        seen[line] = occurrence + 1
        LogEntry(line, occurrence, verbose)
    }.toList()
}

@Composable
internal fun LogsScreen(
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (NavKey) -> Unit,
    onBack: () -> Unit,
    search: SearchInput? = null,
) {
    val s = uiStrings()
    val mode = s(if (state.logVerbose) R.string.ui_verbose_log else R.string.ui_normal_log)
    var menu by rememberSaveable { mutableStateOf("") }
    val query = search?.query.orEmpty()
    var levelFilter by rememberSaveable(state.logVerbose) { mutableStateOf(search?.level.orEmpty()) }
    var wrap by rememberSaveable { mutableStateOf(true) }
    var raw by rememberSaveable { mutableStateOf(false) }
    val list = rememberTransformingLazyColumnState()
    val scope = rememberCoroutineScope()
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
    val tolerance = with(LocalDensity.current) { 2.dp.roundToPx() }
    val top = remember(list, tolerance) { derivedStateOf { list.isAtWearListStart(tolerance) } }.value
    var previous by remember { mutableStateOf(visible) }
    SideEffect {
        if (previous != visible && top && !list.isScrollInProgress) list.requestScrollToItem(0)
        previous = visible
    }
    val busy = state.busy || state.logLoading
    val active = LocalScreenIsActive.current
    val commands = listOf(
        WearMenuCommand("search", s(R.string.ui_search_logs), Icons.Rounded.Search,
            { navigate(SearchInput(Destination("logs"), query = query, level = levelFilter)) }),
        WearMenuCommand("filter", s(R.string.ui_filter), Icons.Rounded.FilterAlt, { menu = "filter" },
            closeBeforeAction = false, description = listOf(mode, levelFilter).filter(String::isNotEmpty).joinToString(" · ")),
        WearMenuCommand("display", s(R.string.ui_log_view), Icons.AutoMirrored.Rounded.ViewList, { menu = "display" }, closeBeforeAction = false),
        WearMenuCommand("refresh", s(R.string.ui_refresh), Icons.Rounded.Refresh,
            { actions.refreshLogs(state.logVerbose) }, state.frameworkAvailable),
        WearMenuCommand("save", s(R.string.ui_save_log), Icons.Rounded.Save, actions::shareLogs, state.canManage),
        WearMenuCommand("clear", s(R.string.ui_clear_log), Icons.Rounded.DeleteSweep, {
            services.confirm(s(R.string.ui_clear_log), s(R.string.ui_clear_log_consequence), subject = mode, destructive = true) { actions.clearLogs(state.logVerbose) }
        }, state.canManage && entries.isNotEmpty()),
    )
    WearOperationsHost(
        menuKey = listOf("logs", menu), menuOpen = search == null && menu.isNotEmpty(),
        menuActive = active && search == null && menu.isNotEmpty(), showHint = search == null,
        menuContent = { onClosing ->
            if (menu == "main" || menu.isEmpty()) WearCommandPanel(commands, { menu = "" }, onClosing, isBusy = busy)
            if (menu == "filter") WearMenuPanel(7, { menu = "" }, onClosing, { menu = "main" }, busy) { spec, enabled, submit ->
                item("mode") { WearSectionHeader(spec, s(R.string.ui_log_mode)) }
                items(listOf(false, true), key = { "mode:$it" }, contentType = { "radio-choice" }) { verbose ->
                    WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                        RadioButton(
                            selected = state.logVerbose == verbose,
                            onSelect = { submit(true) { actions.refreshLogs(verbose) } }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth(), transformation = SurfaceTransformation(spec),
                            label = { WearAutoMarqueeText(s(if (verbose) R.string.ui_verbose_log else R.string.ui_normal_log)) },
                        )
                    }
                }
                item("level") { WearSectionHeader(spec, s(R.string.ui_filter)) }
                item("level:all") {
                    WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                        RadioButton(
                            selected = levelFilter.isEmpty(),
                            onSelect = { submit(true) { levelFilter = "" } },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                            transformation = SurfaceTransformation(spec),
                            label = { WearAutoMarqueeText(s(R.string.ui_all_channels)) },
                        )
                    }
                }
                listOf(listOf("V", "D", "I"), listOf("W", "E", "F")).forEachIndexed { rowIndex, levels ->
                    item("level-row:$rowIndex", contentType = "level-toggle-row") {
                        WearScaledItem(spec) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                levels.forEach { level ->
                                    TextToggleButton(
                                        checked = levelFilter == level,
                                        onCheckedChange = { checked -> submit(true) { levelFilter = if (checked) level else "" } },
                                        enabled = enabled,
                                        shapes = TextToggleButtonDefaults.variantAnimatedShapes(),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(level)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (menu == "display") WearMenuPanel(if (raw) 5 else 4, { menu = "" }, onClosing, { menu = "main" }, busy) { spec, enabled, submit ->
                items(listOf(false, true), key = { "raw:$it" }, contentType = { "radio-choice" }) { value ->
                    WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                        RadioButton(
                            selected = raw == value, onSelect = { submit(false) { raw = value } }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth(), transformation = SurfaceTransformation(spec),
                            label = { WearAutoMarqueeText(s(if (value) R.string.ui_log_raw else R.string.ui_log_parsed)) },
                        )
                    }
                }
                if (raw) item("wrap") {
                    WearSettingsSwitchWidget(spec, s(R.string.ui_log_wrap), wrap, { wrap = it }, enabled)
                }
                item("top") {
                    WearSettingsJumpPageWidget(spec, s(R.string.ui_log_top), {
                        submit(true) { scope.launch { list.scrollToItem(0) } }
                    }, icon = Icons.Rounded.VerticalAlignTop, enabled = enabled)
                }
                item("bottom") {
                    WearSettingsJumpPageWidget(spec, s(R.string.ui_log_bottom), {
                        submit(true) { scope.launch { list.scrollToItem(list.layoutInfo.totalItemsCount - 1) } }
                    }, icon = Icons.Rounded.VerticalAlignBottom, enabled = enabled)
                }
            }
        },
    ) {
        WearList(
            pageTitle = s(R.string.ui_logs), listState = list,
            isLoading = state.logLoading && !state.logLoaded,
            isRefreshing = state.logLoading && state.logLoaded,
            isBusy = state.busy, onBack = onBack,
            onOpenPanel = if (search == null) ({ menu = "main" }) else null,
            hasOperationsPanel = search == null, panelLabel = s(R.string.ui_operations),
        ) { spec ->
            if (search != null) item("search", contentType = "action") {
                WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search.copy(level = levelFilter)) }, colors = ButtonDefaults.filledTonalButtonColors())
            }
            if (search == null) item("log-actions", contentType = "button-group") {
                WearIconButtonGroup(
                    spec = spec,
                    actions = listOf(
                        WearIconAction(
                            icon = Icons.Rounded.Search,
                            label = s(R.string.ui_search_logs),
                            onClick = { navigate(SearchInput(Destination("logs"), query = query, level = levelFilter)) },
                            primary = true,
                        ),
                        WearIconAction(Icons.Rounded.FilterAlt, s(R.string.ui_filter), { menu = "filter" }),
                        WearIconAction(Icons.AutoMirrored.Rounded.ViewList, s(R.string.ui_log_view), { menu = "display" }),
                    ),
                )
            }
            if (levelFilter.isNotEmpty()) item("filter", contentType = "action") {
                WearSettingsJumpPageWidget(spec, levelFilter, { menu = "filter" }, icon = Icons.Rounded.FilterAlt, enabled = !busy)
            }
            if (state.logFailure != null) item("failure") {
                WearLoadFailureContent(spec, state.logFailure, title = s(R.string.ui_log_read_failed))
            }
            if (state.logFailure == null && visible.isEmpty()) item("empty") {
                WearEmptyState(spec,
                    if (entries.isEmpty()) Icons.AutoMirrored.Rounded.Article else Icons.Rounded.SearchOff,
                    s(if (entries.isEmpty()) R.string.ui_log_empty else R.string.ui_no_results))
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
                    WearOutlinedInfoCard(spec) {
                        Text(entry.line, if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState()),
                            softWrap = wrap, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                    return@items
                }
                val colors = MaterialTheme.colorScheme
                WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)) {
                        TitleCard(
                            onClick = { navigate(Destination("log_detail", tag = entry.key)) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), transformation = SurfaceTransformation(spec),
                            title = {
                                val frame = entry.frame
                                if (frame == null) {
                                    Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                } else {
                                    WearAutoMarqueeText(frame.target, style = MaterialTheme.typography.titleSmall)
                                }
                            },
                            subtitle = entry.level?.let { level ->
                                {
                                    val (badgeBg, badgeFg) = when (level) {
                                        "E", "F", "A" -> colors.errorContainer to colors.onErrorContainer
                                        "W" -> colors.tertiaryContainer to colors.onTertiaryContainer
                                        "I" -> colors.primaryContainer to colors.onPrimaryContainer
                                        else -> colors.secondaryContainer to colors.onSecondaryContainer
                                    }
                                    WearBadge(level, containerColor = badgeBg, contentColor = badgeFg)
                                }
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
            if (state.logFailure != null) item("retry") {
                WearSettingsJumpPageWidget(spec, s(R.string.ui_refresh), { actions.refreshLogs(state.logVerbose) },
                    icon = Icons.Rounded.Refresh, enabled = state.frameworkAvailable && !busy)
            }
        }
    }
}

@Composable
internal fun LogDetailScreen(state: ManagerState, key: String, onBack: () -> Unit) {
    val entry = remember(state.logText, state.logVerbose, key) {
        parseLogEntries(state.logText, state.logVerbose).asReversed().firstOrNull { it.key == key }
    }
    WearList(onBack = onBack) { spec ->
        if (entry == null) {
            item { WearEmptyState(spec, Icons.AutoMirrored.Rounded.Article, uiStrings()(R.string.ui_log_empty)) }
            return@WearList
        }
        item { WearPageHeader(spec, entry.frame?.target ?: entry.title) }
        item {
            WearOutlinedInfoCard(spec) {
                Text(entry.line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}
