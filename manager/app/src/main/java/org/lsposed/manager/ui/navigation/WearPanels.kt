// Adapted from BakaSU Wear Panels (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.R
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearLoadFailureContent
import org.lsposed.manager.ui.component.WearRefreshItem
import org.lsposed.manager.ui.component.WearSectionHeader
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.settings.WearSettingsSwitchWidget
import org.lsposed.manager.ui.component.settings.WearSettingsTextFieldWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.screen.repository.repositorySortChoices
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Stable
internal class ScopeUiOptions(initialUser: Int) {
    var user by mutableIntStateOf(initialUser)
    var showSystem by mutableStateOf(true)
    var showModules by mutableStateOf(true)
    var showGames by mutableStateOf(true)
    var order by mutableIntStateOf(R.string.ui_sort_label)
    var reverse by mutableStateOf(false)
}

internal data class LogScrollCommand(val id: Int, val toBottom: Boolean)

@Stable
internal class LogsUiOptions {
    var levelFilter by mutableStateOf("")
    var wrap by mutableStateOf(true)
    var raw by mutableStateOf(false)
    var scrollCommand by mutableStateOf<LogScrollCommand?>(null)
        private set
    private var nextScrollId = 0

    fun requestScroll(toBottom: Boolean) {
        scrollCommand = LogScrollCommand(++nextScrollId, toBottom)
    }

    fun consumeScroll() {
        scrollCommand = null
    }
}

@Stable
internal class GlobalScopeUiOptions {
    val queryState = TextFieldState()
    var showSystem by mutableStateOf(false)
}

@Stable
internal class WearUiOptions {
    var modulesUser by mutableIntStateOf(0)
    var repositorySort by mutableStateOf(RepositorySort.UPDATED)
    val logs = LogsUiOptions()
    val globalScope = GlobalScopeUiOptions()
    private val scopes = mutableMapOf<String, ScopeUiOptions>()

    fun scope(packageName: String, userId: Int): ScopeUiOptions = scopes.getOrPut("$packageName:$userId") { ScopeUiOptions(userId) }
}

private data class OperationsAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val closeBeforeAction: Boolean = false,
    val description: String? = null,
)

@Composable
internal fun WearOperationsPanel(
    page: OperationsPage,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    options: WearUiOptions,
    onClose: () -> Unit,
    onClosing: () -> Unit,
    onOpen: (NavKey) -> Unit,
) {
    val s = uiStrings()
    if (page == OperationsPage.GlobalScope) {
        val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = 1)
        Box(Modifier.imePadding()) {
            WearList(
                onClosePanel = onClose,
                onPanelClosing = onClosing,
                isBusy = state.busy,
                listState = listState,
            ) { spec ->
                item("query") {
                    WearSettingsTextFieldWidget(
                        spec,
                        s(R.string.ui_search_apps),
                        options.globalScope.queryState,
                        icon = Icons.Rounded.Search,
                        enabled = !state.busy,
                        placeholder = s(R.string.ui_search_input),
                    )
                }
                item("system") {
                    WearSettingsSwitchWidget(
                        spec,
                        s(R.string.ui_show_system),
                        options.globalScope.showSystem,
                        { options.globalScope.showSystem = it },
                        enabled = !state.busy,
                    )
                }
            }
        }
        return
    }

    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val moduleUsers = remember(state.users, state.modules) {
        (state.users.map { it.id } + state.modules.map { it.userId }).distinct().sorted()
    }
    val mode = s(if (state.logVerbose) R.string.ui_verbose_log else R.string.ui_normal_log)
    val isBusy = when (page) {
        OperationsPage.Logs -> state.busy || state.logLoading
        OperationsPage.Repository -> state.busy
        else -> state.busy
    }
    val menuActions = when (page) {
        OperationsPage.Modules -> buildList {
            add(
                OperationsAction(
                    "search",
                    s(R.string.ui_search_modules),
                    Icons.Rounded.Search,
                    { onOpen(WearRoute.SearchInput(SearchTarget.Modules)) },
                ),
            )
            if (moduleUsers.size > 1) {
                add(
                    OperationsAction(
                        "users",
                        s(R.string.ui_select_user),
                        Icons.Rounded.SwitchAccount,
                        { onOpen(WearRoute.ModuleUsers) },
                    ),
                )
            }
            add(
                OperationsAction(
                    "refresh",
                    s(R.string.ui_refresh),
                    Icons.Rounded.Refresh,
                    actions::refresh,
                    enabled = !state.loading,
                    closeBeforeAction = true,
                ),
            )
        }

        OperationsPage.Repository -> listOf(
            OperationsAction(
                "search",
                s(R.string.ui_search_repository),
                Icons.Rounded.Search,
                { onOpen(WearRoute.SearchInput(SearchTarget.Repository)) },
            ),
            OperationsAction(
                "sort",
                s(R.string.ui_sort),
                Icons.AutoMirrored.Rounded.Sort,
                { onOpen(WearRoute.RepositorySortPage) },
            ),
            OperationsAction(
                "downloads",
                s(R.string.ui_downloads),
                Icons.Rounded.Download,
                { onOpen(WearRoute.Downloads) },
            ),
            OperationsAction(
                "refresh",
                s(R.string.ui_refresh),
                Icons.Rounded.Refresh,
                { actions.refreshRepository() },
                enabled = !state.repositoryLoading,
                closeBeforeAction = true,
            ),
        )

        is OperationsPage.Scope -> listOf(
            OperationsAction(
                "search",
                s(R.string.ui_search_apps),
                Icons.Rounded.Search,
                { onOpen(WearRoute.SearchInput(SearchTarget.Scope(page.packageName, page.userId))) },
            ),
            OperationsAction(
                "filter",
                s(R.string.ui_filter),
                Icons.Rounded.FilterAlt,
                { onOpen(WearRoute.ScopeFilter(page.packageName, page.userId)) },
            ),
            OperationsAction(
                "sort",
                s(R.string.ui_sort),
                Icons.AutoMirrored.Rounded.Sort,
                { onOpen(WearRoute.ScopeSort(page.packageName, page.userId)) },
            ),
            OperationsAction(
                "scope",
                s(R.string.ui_scope_menu),
                Icons.AutoMirrored.Rounded.Rule,
                { onOpen(WearRoute.ScopeActions(page.packageName, page.userId)) },
            ),
        )

        OperationsPage.Logs -> listOf(
            OperationsAction(
                "search",
                s(R.string.ui_search_logs),
                Icons.Rounded.Search,
                { onOpen(WearRoute.SearchInput(SearchTarget.Logs)) },
            ),
            OperationsAction(
                "filter",
                s(R.string.ui_filter),
                Icons.Rounded.FilterAlt,
                { onOpen(WearRoute.LogFilter) },
                description = listOf(mode, options.logs.levelFilter).filter(String::isNotEmpty).joinToString(" · "),
            ),
            OperationsAction(
                "display",
                s(R.string.ui_log_view),
                Icons.AutoMirrored.Rounded.ViewList,
                { onOpen(WearRoute.LogDisplay) },
            ),
            OperationsAction(
                "refresh",
                s(R.string.ui_refresh),
                Icons.Rounded.Refresh,
                { actions.refreshLogs(state.logVerbose) },
                enabled = state.frameworkAvailable,
                closeBeforeAction = true,
            ),
            OperationsAction(
                "save",
                s(R.string.ui_save_log),
                Icons.Rounded.Save,
                actions::shareLogs,
                enabled = state.canManage,
                closeBeforeAction = true,
            ),
            OperationsAction(
                "clear",
                s(R.string.ui_clear_log),
                Icons.Rounded.DeleteSweep,
                {
                    services.confirm(
                        s(R.string.ui_clear_log),
                        s(R.string.ui_clear_log_consequence),
                        subject = mode,
                        destructive = true,
                    ) { actions.clearLogs(state.logVerbose) }
                },
                enabled = state.canManage && state.logText.isNotBlank(),
                closeBeforeAction = true,
            ),
        )

        OperationsPage.GlobalScope -> emptyList()
    }
    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = menuActions.lastIndex.coerceAtLeast(0))
    WearList(
        onClosePanel = {
            val action = pendingAction
            pendingAction = null
            onClose()
            action?.invoke()
        },
        onPanelClosing = onClosing,
        closePanelRequested = pendingAction != null,
        isBusy = isBusy,
        listState = listState,
    ) { spec ->
        LazySegmentedColumn(menuActions, { it.id }, contentType = { "panel-action" }) { action ->
            WearSettingsJumpPageWidget(
                spec,
                action.label,
                onClick = {
                    if (action.closeBeforeAction) {
                        pendingAction = action.onClick
                    } else {
                        action.onClick()
                    }
                },
                icon = action.icon,
                enabled = action.enabled && !isBusy && pendingAction == null,
                description = action.description,
            )
        }
    }
}

@Composable
internal fun ModuleUsersScreen(state: ManagerState, options: WearUiOptions, onBack: () -> Unit) {
    val s = uiStrings()
    val users = remember(state.users, state.modules) {
        (state.users.map { it.id } + state.modules.map { it.userId }).distinct().sorted()
    }
    WearList(pageTitle = s(R.string.ui_select_user), onBack = onBack, tonalFooter = true) { spec ->
        items(users, key = { "user:$it" }, contentType = { "user-choice" }) { id ->
            WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                RadioButton(
                    selected = options.modulesUser == id,
                    onSelect = {
                        options.modulesUser = id
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    transformation = SurfaceTransformation(spec),
                    label = { WearAutoMarqueeText(s(R.string.ui_user, id)) },
                )
            }
        }
    }
}

@Composable
internal fun RepositorySortScreen(options: WearUiOptions, onBack: () -> Unit) {
    val s = uiStrings()
    WearList(pageTitle = s(R.string.ui_sort), onBack = onBack, tonalFooter = true) { spec ->
        repositorySortChoices(spec, s, options.repositorySort) { options.repositorySort = it }
    }
}

@Composable
internal fun ScopeFilterScreen(
    route: WearRoute.ScopeFilter,
    state: ManagerState,
    options: WearUiOptions,
    onBack: () -> Unit,
) {
    val s = uiStrings()
    val scopeOptions = options.scope(route.packageName, route.userId)
    val module = remember(state.modules, route.packageName, route.userId) {
        state.modules.find { it.packageName == route.packageName && it.userId == route.userId }
    }
    val selected = module?.scope.orEmpty()
    val users = remember(state.users, state.apps, selected) {
        (state.users.map { it.id } + state.apps.map { it.key.userId } + selected.map { it.userId }).distinct().sorted()
    }
    WearList(pageTitle = s(R.string.ui_filter), onBack = onBack, tonalFooter = true, isBusy = state.busy) { spec ->
        item("system") {
            WearSettingsSwitchWidget(spec, s(R.string.ui_show_system), scopeOptions.showSystem, { scopeOptions.showSystem = it }, !state.busy)
        }
        item("games") {
            WearSettingsSwitchWidget(spec, s(R.string.ui_show_games), scopeOptions.showGames, { scopeOptions.showGames = it }, !state.busy)
        }
        item("modules") {
            WearSettingsSwitchWidget(spec, s(R.string.ui_show_modules), scopeOptions.showModules, { scopeOptions.showModules = it }, !state.busy)
        }
        if (users.size > 1) {
            items(users, key = { "user:$it" }, contentType = { "user-choice" }) { id ->
                WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                    RadioButton(
                        selected = scopeOptions.user == id,
                        onSelect = { scopeOptions.user = id },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                        transformation = SurfaceTransformation(spec),
                        label = { WearAutoMarqueeText(s(R.string.ui_user, id)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun ScopeSortScreen(
    route: WearRoute.ScopeSort,
    options: WearUiOptions,
    onBack: () -> Unit,
) {
    val s = uiStrings()
    val scopeOptions = options.scope(route.packageName, route.userId)
    val orders = listOf(R.string.ui_sort_label, R.string.ui_sort_package, R.string.ui_sort_install, R.string.ui_sort_updated)
    WearList(pageTitle = s(R.string.ui_sort), onBack = onBack, tonalFooter = true) { spec ->
        items(orders, key = { "order:$it" }, contentType = { "sort-choice" }) { id ->
            WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                RadioButton(
                    selected = scopeOptions.order == id,
                    onSelect = { scopeOptions.order = id },
                    modifier = Modifier.fillMaxWidth(),
                    transformation = SurfaceTransformation(spec),
                    label = { WearAutoMarqueeText(s(id)) },
                )
            }
        }
        item("reverse") {
            WearSettingsSwitchWidget(spec, s(R.string.ui_sort_reverse), scopeOptions.reverse, { scopeOptions.reverse = it })
        }
    }
}

@Composable
internal fun ScopeActionsScreen(
    route: WearRoute.ScopeActions,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    options: WearUiOptions,
    onBack: () -> Unit,
) {
    val s = uiStrings()
    val scopeOptions = options.scope(route.packageName, route.userId)
    val module = remember(state.modules, route.packageName, route.userId) {
        state.modules.find { it.packageName == route.packageName && it.userId == route.userId }
    }
    val selected = module?.scope.orEmpty()
    val writable = state.canManage && module != null
    val commands = if (module == null) {
        emptyList()
    } else {
        listOf(
            OperationsAction(
                "recommended",
                s(R.string.ui_apply_recommended),
                Icons.Rounded.CheckCircle,
                {
                    services.confirm(
                        s(R.string.ui_apply_recommended),
                        s(R.string.ui_recommendation_note),
                        subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                    ) {
                        actions.saveScope(module, selected + module.recommendedScope.map { AppKey(it, scopeOptions.user) })
                    }
                },
                enabled = writable && module.recommendedScope.isNotEmpty(),
            ),
            OperationsAction(
                "clear",
                s(R.string.ui_clear_selected),
                Icons.Rounded.Deselect,
                {
                    services.confirm(
                        s(R.string.ui_clear_selected),
                        s(R.string.ui_clear_selected_text),
                        subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                        destructive = true,
                    ) { actions.saveScope(module, emptySet()) }
                },
                enabled = writable && selected.isNotEmpty(),
            ),
            OperationsAction("backup", s(R.string.ui_backup_module), Icons.Rounded.Backup, { services.exportBackup(module) }, enabled = writable),
            OperationsAction("restore", s(R.string.ui_restore_module), Icons.Rounded.Restore, { services.restoreBackup(module) }, enabled = writable),
            OperationsAction(
                "reset-request",
                s(R.string.ui_reset_scope_request),
                Icons.Rounded.LockReset,
                {
                    services.confirm(
                        s(R.string.ui_reset_scope_request),
                        s(R.string.ui_reset_scope_request_consequence),
                        subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                    ) {
                        actions.resetScopeRequestBlock(module)
                    }
                },
                enabled = writable,
            ),
        )
    }
    WearList(pageTitle = s(R.string.ui_scope_menu), onBack = onBack, tonalFooter = true, isBusy = state.busy) { spec ->
        if (module == null) {
            item("missing") { WearLoadFailureContent(spec, reason = state.error.orEmpty(), title = s(R.string.ui_module_missing)) }
            return@WearList
        }
        LazySegmentedColumn(commands, { it.id }, contentType = { "scope-action" }) { command ->
            WearSettingsJumpPageWidget(
                spec,
                command.label,
                command.onClick,
                icon = command.icon,
                enabled = command.enabled && !state.busy,
            )
        }
    }
}

@Composable
internal fun LogFilterScreen(
    state: ManagerState,
    actions: ManagerActions,
    options: WearUiOptions,
    onBack: () -> Unit,
) {
    val s = uiStrings()
    val busy = state.busy || state.logLoading
    WearList(pageTitle = s(R.string.ui_filter), onBack = onBack, tonalFooter = true, isBusy = busy) { spec ->
        item("mode") { WearSectionHeader(spec, s(R.string.ui_log_mode)) }
        items(listOf(false, true), key = { "mode:$it" }, contentType = { "radio-choice" }) { verbose ->
            WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                RadioButton(
                    selected = state.logVerbose == verbose,
                    onSelect = {
                        if (state.logVerbose != verbose) options.logs.levelFilter = ""
                        actions.refreshLogs(verbose)
                        onBack()
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    transformation = SurfaceTransformation(spec),
                    label = { WearAutoMarqueeText(s(if (verbose) R.string.ui_verbose_log else R.string.ui_normal_log)) },
                )
            }
        }
        item("level") { WearSectionHeader(spec, s(R.string.ui_filter)) }
        items(listOf("", "V", "D", "I", "W", "E", "F"), key = { "level:$it" }, contentType = { "radio-choice" }) { level ->
            WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                RadioButton(
                    selected = options.logs.levelFilter == level,
                    onSelect = {
                        options.logs.levelFilter = level
                        onBack()
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    transformation = SurfaceTransformation(spec),
                    label = { WearAutoMarqueeText(level.ifEmpty { s(R.string.ui_all_channels) }) },
                )
            }
        }
    }
}

@Composable
internal fun LogDisplayScreen(
    state: ManagerState,
    options: WearUiOptions,
    onBack: () -> Unit,
    onScrollToLogs: (toBottom: Boolean) -> Unit,
) {
    val s = uiStrings()
    val busy = state.busy || state.logLoading
    WearList(pageTitle = s(R.string.ui_log_view), onBack = onBack, tonalFooter = true, isBusy = busy) { spec ->
        items(listOf(false, true), key = { "raw:$it" }, contentType = { "radio-choice" }) { value ->
            WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
                RadioButton(
                    selected = options.logs.raw == value,
                    onSelect = { options.logs.raw = value },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    transformation = SurfaceTransformation(spec),
                    label = { WearAutoMarqueeText(s(if (value) R.string.ui_log_raw else R.string.ui_log_parsed)) },
                )
            }
        }
        if (options.logs.raw) {
            item("wrap") {
                WearSettingsSwitchWidget(spec, s(R.string.ui_log_wrap), options.logs.wrap, { options.logs.wrap = it }, !busy)
            }
        }
        item("top") {
            WearSettingsJumpPageWidget(spec, s(R.string.ui_log_top), { onScrollToLogs(false) }, icon = Icons.Rounded.VerticalAlignTop, enabled = !busy)
        }
        item("bottom") {
            WearSettingsJumpPageWidget(spec, s(R.string.ui_log_bottom), { onScrollToLogs(true) }, icon = Icons.Rounded.VerticalAlignBottom, enabled = !busy)
        }
    }
}
