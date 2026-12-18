package org.lsposed.manager.ui.screens

import org.lsposed.manager.ui.components.WearInfoRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.automirrored.rounded.Sort

import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import org.lsposed.manager.data.TargetApp
import org.lsposed.manager.ui.components.PackageIcon
import org.lsposed.manager.ui.components.InstalledPackageCache
import org.lsposed.manager.ui.components.ScopePackageIcon
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.lsposed.manager.R
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.WearAutoMarqueeText
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearBadge
import org.lsposed.manager.ui.components.WearCommandPanel
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.LazySegmentedColumn
import org.lsposed.manager.ui.components.WearDescriptionText
import org.lsposed.manager.ui.components.WearSettingsTextFieldWidget
import org.lsposed.manager.ui.components.WearLoadFailureContent
import org.lsposed.manager.ui.components.WearMenuCommand
import org.lsposed.manager.ui.components.WearMenuPanel
import org.lsposed.manager.ui.components.WearModuleInfoCard
import org.lsposed.manager.ui.components.WearModuleSwipeActions
import org.lsposed.manager.ui.components.WearOperationsHost
import org.lsposed.manager.ui.components.WearScaledItem
import org.lsposed.manager.ui.components.WearSectionHeader
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.WearSettingsSwitchWidget
import org.lsposed.manager.ui.components.moduleApplication
import org.lsposed.manager.ui.components.uiStrings
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.data.PackageAction

@Composable
internal fun ScopeScreen(
    destination: Destination,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (NavKey) -> Unit,
    search: SearchInput?,
    back: () -> Unit,
) {
    val s = uiStrings()
    val module = state.modules.find { it.packageName == destination.packageName && it.userId == destination.userId }
    val selected = module?.scope.orEmpty()
    var initialScope by androidx.compose.runtime.remember(destination) { mutableStateOf<Set<AppKey>?>(null) }
    androidx.compose.runtime.SideEffect {
        if (initialScope == null && module != null) initialScope = selected
    }
    val baseline = initialScope ?: selected
    val query = search?.query.orEmpty()
    var user by rememberSaveable { mutableIntStateOf(search?.user ?: destination.userId) }
    var showSystem by rememberSaveable { mutableStateOf(search?.system ?: true) }
    var showModules by rememberSaveable { mutableStateOf(search?.modules ?: true) }
    var showGames by rememberSaveable { mutableStateOf(search?.games ?: true) }
    var order by rememberSaveable { mutableIntStateOf(search?.order ?: R.string.ui_sort_label) }
    var reverse by rememberSaveable { mutableStateOf(search?.reverse ?: false) }
    var panel by rememberSaveable { mutableStateOf("") }
    val writable = state.canManage && module != null
    val users = (state.users.map { it.id } + state.apps.map { it.key.userId } + selected.map { it.userId }).distinct().sorted()
    val iconCache = androidx.compose.runtime.remember(state.apps) { InstalledPackageCache(state.apps) }
    val appKeys = state.apps.map { it.key }.toSet()
    val comparator = when (order) {
        R.string.ui_sort_package -> compareBy<TargetApp> { it.key.packageName }
        R.string.ui_sort_install -> compareByDescending<TargetApp> { it.installedAt }
        R.string.ui_sort_updated -> compareByDescending<TargetApp> { it.updatedAt }
        else -> compareBy<TargetApp> { it.label.lowercase() }
    }
    val apps = state.apps.filter { app ->
        app.key.userId == user && (showSystem || !app.system) &&
            (showModules || !app.module) && (showGames || app.applicationInfo?.category != ApplicationInfo.CATEGORY_GAME) &&
            (module?.staticScope != true || app.key.packageName in module.recommendedScope || app.key in baseline) &&
            (query.isBlank() || app.label.contains(query, true) || app.key.packageName.contains(query, true))
    }.sortedWith(compareByDescending<TargetApp> { it.key in baseline && it.key in selected }
        .thenByDescending { it.key.packageName in module?.recommendedScope.orEmpty() }
        .then(if (reverse) comparator.reversed() else comparator))
    val unknown = (baseline + selected).filter { it !in appKeys && it.userId == user &&
        (query.isBlank() || it.packageName.contains(query, true)) }.sortedWith(compareBy<AppKey> { it.packageName }.thenBy { it.userId })
    fun select(key: AppKey, checked: Boolean) {
        if (module != null) actions.saveScope(module, if (checked) selected + key else selected - key)
    }
    var objectPackage by rememberSaveable { mutableStateOf("") }
    var objectUser by rememberSaveable { mutableIntStateOf(0) }
    val active = LocalScreenIsActive.current
    val listState = rememberTransformingLazyColumnState()
    val targetApp = state.apps.find { it.key.packageName == objectPackage && it.key.userId == objectUser }
    val page = panel.ifEmpty { "main" }
    val commands = when (page) {
        "module" -> module?.let { moduleCommands(it, state, actions, services, s, navigate) }.orEmpty()
        "app" -> targetApp?.let { appCommands(it, state, actions, services, s) }.orEmpty()
        "main" -> listOf(
            WearMenuCommand("search", s(R.string.ui_search_apps), Icons.Rounded.Search, {
                navigate((search ?: SearchInput(destination)).copy(
                    user = user, system = showSystem, games = showGames,
                    modules = showModules, order = order, reverse = reverse,
                ))
            }),
            WearMenuCommand("filter", s(R.string.ui_filter), Icons.Rounded.FilterAlt, { panel = "filter" }, closeBeforeAction = false),
            WearMenuCommand("sort", s(R.string.ui_sort), Icons.AutoMirrored.Rounded.Sort, { panel = "sort" }, closeBeforeAction = false),
            WearMenuCommand("scope", s(R.string.ui_scope_menu), Icons.AutoMirrored.Rounded.Rule, { panel = "actions" }, closeBeforeAction = false),
            WearMenuCommand("module", s(R.string.ui_module_menu), Icons.Rounded.Settings, { panel = "module" }, closeBeforeAction = false),
        )
        "actions" -> if (module == null) emptyList() else listOf(
            WearMenuCommand("recommended", s(R.string.ui_apply_recommended), Icons.Rounded.CheckCircle, {
                services.confirm(s(R.string.ui_apply_recommended), s(R.string.ui_recommendation_note),
                    subject = "${module.label} · ${s(R.string.ui_user, module.userId)}") {
                    actions.saveScope(module, selected + module.recommendedScope.map { AppKey(it, user) })
                }
            }, writable && module.recommendedScope.isNotEmpty()),
            WearMenuCommand("clear", s(R.string.ui_clear_selected), Icons.Rounded.Deselect, {
                services.confirm(s(R.string.ui_clear_selected), s(R.string.ui_clear_selected_text),
                    subject = "${module.label} · ${s(R.string.ui_user, module.userId)}", destructive = true) { actions.saveScope(module, emptySet()) }
            }, writable && selected.isNotEmpty()),
            WearMenuCommand("backup", s(R.string.ui_backup_module), Icons.Rounded.Backup, { services.exportBackup(module) }, writable),
            WearMenuCommand("restore", s(R.string.ui_restore_module), Icons.Rounded.Restore, { services.restoreBackup(module) }, writable),
            WearMenuCommand("reset-request", s(R.string.ui_reset_scope_request), Icons.Rounded.LockReset, {
                services.confirm(s(R.string.ui_reset_scope_request), s(R.string.ui_reset_scope_request_consequence),
                    subject = "${module.label} · ${s(R.string.ui_user, module.userId)}") {
                    actions.resetScopeRequestBlock(module)
                }
            }, writable),
        )
        else -> emptyList()
    }
    WearOperationsHost(
        menuKey = listOf(destination.packageName, destination.userId, page, objectPackage, objectUser),
        menuOpen = search == null && panel.isNotEmpty(),
        menuActive = active && search == null && panel.isNotEmpty(), showHint = search == null,
        menuContent = { onClosing ->
            val onParent: (() -> Unit)? = if (page in listOf("filter", "sort", "actions", "module")) ({ panel = "main" }) else null
            if (page !in listOf("filter", "sort")) {
                WearCommandPanel(commands, { panel = "" }, onClosing, onParent, state.busy)
            }
            if (page == "filter") WearMenuPanel(3 + if (users.size > 1) users.size else 0,
                { panel = "" }, onClosing, onParent, state.busy) { spec, enabled, _ ->
                item("system") { WearSettingsSwitchWidget(spec, s(R.string.ui_show_system), showSystem, { showSystem = it }, enabled) }
                item("games") { WearSettingsSwitchWidget(spec, s(R.string.ui_show_games), showGames, { showGames = it }, enabled) }
                item("modules") { WearSettingsSwitchWidget(spec, s(R.string.ui_show_modules), showModules, { showModules = it }, enabled) }
                if (users.size > 1) items(users, key = { "user:$it" }) { id ->
                    RadioButton(selected = user == id, onSelect = { user = id }, enabled = enabled,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec),
                        label = { WearAutoMarqueeText(s(R.string.ui_user, id)) })
                }
            }
            if (page == "sort") {
                val orders = listOf(R.string.ui_sort_label, R.string.ui_sort_package, R.string.ui_sort_install, R.string.ui_sort_updated)
                WearMenuPanel(orders.size + 1, { panel = "" }, onClosing, onParent, state.busy) { spec, enabled, _ ->
                    items(orders, key = { "order:$it" }) { id ->
                        RadioButton(selected = order == id, onSelect = { order = id }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec),
                            label = { WearAutoMarqueeText(s(id)) })
                    }
                    item("reverse") { WearSettingsSwitchWidget(spec, s(R.string.ui_sort_reverse), reverse, { reverse = it }, enabled) }
                }
            }
        },
    ) {
        WearList(
            onBack = back,
            onOpenPanel = if (module == null || search != null) null else ({ panel = "main" }),
            hasOperationsPanel = module != null && search == null, panelLabel = s(R.string.ui_operations),
            isLoading = state.loading && module == null,
            isRefreshing = state.loading && module != null, isBusy = state.busy || state.loading,
            listState = listState,
        ) { spec ->
            if (search != null) item("search") {
                WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search) }, colors = ButtonDefaults.filledTonalButtonColors())
            }
            if (module == null) {
                item("missing") { WearLoadFailureContent(spec, reason = state.error.orEmpty(), title = s(R.string.ui_module_missing)) }
                return@WearList
            }
            item("module-info") {
                WearModuleInfoCard(spec, compact = true) {
                    WearInfoRow(module.label, module.packageName, MaterialTheme.typography.titleMedium) {
                        PackageIcon(module.key, state.moduleApplication(module), ButtonDefaults.LargeIconSize)
                    }
                }
            }
            item("enable") {
                WearSettingsSwitchWidget(spec, s(R.string.ui_enable_module), module.enabled,
                    { actions.setModuleEnabled(module, it) }, writable)
            }
            items(apps, key = { "scope:${it.key.packageName}:${it.key.userId}" }) { app ->
                val checked = app.key in selected
                val recommended = app.key.packageName in module.recommendedScope
                val row: @Composable () -> Unit = {
                    ScopeAppItem(
                        spec, app.key, app, iconCache, checked,
                        enabled = writable && (!module.staticScope || recommended || checked),
                        recommended = recommended,
                        onClick = { select(app.key, !checked) },
                    )
                }
                if (app.key.packageName == "system") row()
                if (app.key.packageName != "system") WearModuleSwipeActions(spec, listState.isScrollInProgress,
                    WearIconAction(Icons.Rounded.Info, s(R.string.ui_app_details), { actions.packageAction(app.key, PackageAction.SETTINGS) }, writable),
                    secondary = WearIconAction(Icons.Rounded.MoreHoriz, s(R.string.ui_more), {
                        objectPackage = app.key.packageName
                        objectUser = app.key.userId
                        panel = "app"
                    }), content = row)
            }
            if (unknown.isNotEmpty()) {
                item("unknown-header") { WearSectionHeader(spec, s(R.string.ui_unknown_scope)) }
                item("unknown-help") { WearScaledItem(spec) {
                    Text(s(R.string.ui_unknown_scope_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } }
                items(unknown, key = { "unknown:${it.packageName}:${it.userId}" }) { key ->
                    val checked = key in selected
                    ScopeAppItem(spec, key, null, iconCache, checked, enabled = writable, recommended = false,
                        onClick = { select(key, !checked) })
                }
            }
            if (apps.isEmpty() && unknown.isEmpty()) item("empty") {
                WearEmptyState(spec, Icons.Rounded.SearchOff, s(R.string.ui_no_results))
            }
        }
    }
}

// Adapted from BakaSU WearAppItem (GPL-3.0), Hanhan_awa.
@Composable
private fun TransformingLazyColumnItemScope.ScopeAppItem(
    spec: TransformationSpec,
    key: AppKey,
    app: TargetApp?,
    iconCache: InstalledPackageCache,
    checked: Boolean,
    enabled: Boolean,
    recommended: Boolean,
    onClick: () -> Unit,
) {
    val s = uiStrings()
    val title = app?.label ?: key.packageName
    val packageName = if (key.packageName == "system" && key.userId == 0) "android" else key.packageName
    val tags = buildList {
        if (recommended) add(s(R.string.ui_requested_by_module))
    }
    WearSettingsJumpPageWidget(
        spec = spec,
        title = title,
        onClick = onClick,
        modifier = Modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
        },
        enabled = enabled,
        transformed = app == null || key.packageName == "system",
        colors = if (checked) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
        largeIcon = true,
        iconContent = { ScopePackageIcon(key, app?.updatedAt, iconCache) },
        titleContent = {
            Column(Modifier.fillMaxWidth().padding(end = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                WearAutoMarqueeText(title)
                WearAutoMarqueeText(
                    packageName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyExtraSmall,
                )
            }
        },
        secondaryLabelContent = if (tags.isNotEmpty()) {
            {
                val colors = MaterialTheme.colorScheme
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = 2,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    tags.forEach { tag ->
                        WearBadge(tag, horizontalPadding = 2.dp, marquee = true,
                            containerColor = colors.primary, contentColor = colors.onPrimary)
                    }
                }
            }
        } else null,
        trailingContent = {
            Icon(
                if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                contentDescription = null, modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
            )
        },
    )
}

@Composable
internal fun GlobalScopeScreen(state: ManagerState, actions: ManagerActions, back: () -> Unit) {
    val s = uiStrings()
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString()
    var system by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf(false) }
    val active = LocalScreenIsActive.current
    val packages = state.apps.groupBy { it.key.packageName }
    val names = (packages.keys + state.inlineHookExclusions).filter { packageName ->
        val apps = packages[packageName].orEmpty()
        (system || apps.isEmpty() || apps.any { !it.system } || packageName in state.inlineHookExclusions) &&
            (query.isBlank() || packageName.contains(query, true) || apps.any { it.label.contains(query, true) })
    }.sortedWith(compareByDescending<String> { it in state.inlineHookExclusions }.thenBy { packages[it]?.firstOrNull()?.label ?: it })
    WearOperationsHost(
        menuKey = "global_scope", menuOpen = panel, menuActive = active && panel,
        menuContent = { onClosing ->
                WearMenuPanel(2, { panel = false }, onClosing, allowPanelGestures = false) { spec, enabled, _ ->
                item("query") { WearSettingsTextFieldWidget(spec, s(R.string.ui_search_apps), queryState,
                    icon = Icons.Rounded.Search, enabled = enabled, placeholder = s(R.string.ui_search_input)) }
                item("system") { WearSettingsSwitchWidget(spec, s(R.string.ui_show_system), system, { system = it }, enabled) }
            }
        },
    ) {
        WearList(pageTitle = s(R.string.ui_global_scope), onBack = back, tonalFooter = true,
            onOpenPanel = { panel = true }, hasOperationsPanel = true, panelLabel = s(R.string.ui_filter)) { spec ->
            item("help") { WearDescriptionText(spec, s(R.string.ui_global_scope_help)) }
            item("filter") { WearSettingsJumpPageWidget(spec, query.ifBlank { s(R.string.ui_search_apps) }, { panel = true },
                colors = settingsRowColors(), icon = Icons.Rounded.Search, description = s(if (system) R.string.ui_show_system else R.string.ui_user_app)) }
            if (names.isEmpty()) item("empty") {
                WearEmptyState(spec, Icons.Rounded.SearchOff, s(if (query.isBlank()) R.string.ui_global_scope_empty else R.string.ui_no_results))
            }
            LazySegmentedColumn(names, { it }) { packageName ->
                val app = packages[packageName]?.firstOrNull()
                WearSettingsSwitchWidget(spec, app?.label ?: packageName, packageName in state.inlineHookExclusions,
                    { actions.setInlineHooksDisabled(packageName, it) }, enabled = state.canManage,
                    iconContent = {
                        if (app == null) Spacer(Modifier.size(ButtonDefaults.IconSize))
                        if (app != null) PackageIcon(app.key, app.applicationInfo, ButtonDefaults.IconSize, scopeUpdatedAt = app.updatedAt)
                    },
                    secondaryLabel = packageName.takeIf { app != null && app.label != packageName })
            }
        }
    }
}
