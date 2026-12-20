package org.lsposed.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SplitSwitchButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.data.PackageAction
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.PackageIcon
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearAutoMarqueeText
import org.lsposed.manager.ui.components.WearBadge
import org.lsposed.manager.ui.components.WearCommandPanel
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearIconButtonGroup
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearMenuCommand
import org.lsposed.manager.ui.components.WearMenuPanel
import org.lsposed.manager.ui.components.WearModuleSwipeActions
import org.lsposed.manager.ui.components.WearOperationsHost
import org.lsposed.manager.ui.components.WearOperationsState
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.moduleApplication
import org.lsposed.manager.ui.components.uiStrings

@Composable
internal fun ModulesScreen(
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (NavKey) -> Unit,
    search: SearchInput? = null,
    presentation: WearOperationsState? = null,
) {
    val s = uiStrings()
    val query = search?.query.orEmpty()
    var user by rememberSaveable { mutableIntStateOf(search?.user ?: 0) }
    var menu by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableIntStateOf(search?.order ?: R.string.ui_sort_label) }
    var reverse by rememberSaveable { mutableStateOf(search?.reverse ?: false) }
    var selectedPackage by rememberSaveable { mutableStateOf("") }
    var selectedUser by rememberSaveable { mutableIntStateOf(0) }
    val users = remember(state.users, state.modules) {
        (state.users.map { it.id } + state.modules.map { it.userId }).distinct().sorted()
    }
    val modules = remember(state.modules, user, query, search != null, order, reverse) {
        val filteredModules = state.modules.filter {
            user == it.userId && (query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true))
        }
        if (search == null) {
            filteredModules.sortedWith(compareByDescending<ModuleEntry> { it.enabled }.thenBy { it.label.lowercase() })
        } else {
            val comparator = when (order) {
                R.string.ui_sort_package -> compareBy<ModuleEntry> { it.packageName.lowercase() }
                else -> compareBy<ModuleEntry> { it.label.lowercase() }
            }
            filteredModules.sortedWith(if (reverse) comparator.reversed() else comparator)
        }
    }
    val target = remember(state.modules, selectedPackage, selectedUser) {
        state.modules.find { it.packageName == selectedPackage && it.userId == selectedUser }
    }
    val listState = rememberTransformingLazyColumnState()
    val isScrolling = remember(listState) { { listState.isScrollInProgress } }
    val active = LocalScreenIsActive.current
    val reduceMotion = LocalReduceMotion.current
    val editSearch = {
        navigate((search ?: SearchInput(Destination("modules"))).copy(user = user, order = order, reverse = reverse))
    }
    val menuCommands = when (menu) {
        "object" -> target?.let { moduleCommands(it, state, actions, services, s, navigate) }.orEmpty()
        else -> buildList {
            add(WearMenuCommand("search", s(R.string.ui_search_modules), Icons.Rounded.Search, editSearch))
            if (users.size > 1) add(WearMenuCommand("users", s(R.string.ui_select_user), Icons.Rounded.SwitchAccount,
                { menu = "users" }, closeBeforeAction = false))
            add(WearMenuCommand("refresh", s(R.string.ui_refresh), Icons.Rounded.Refresh, actions::refresh, !state.loading))
        }
    }
    WearOperationsHost(
        menuKey = listOf("modules", menu, selectedPackage, selectedUser),
        menuOpen = search == null && menu.isNotEmpty(),
        menuActive = active && search == null && menu.isNotEmpty(),
        menuContent = { onClosing ->
            if (menu != "users") WearCommandPanel(menuCommands, { menu = "" }, onClosing, isBusy = state.busy)
            if (menu == "users") WearMenuPanel(users.size, { menu = "" }, onClosing, { menu = "main" }, state.busy) { spec, enabled, submit ->
                items(users, key = { "user:$it" }, contentType = { "user-choice" }) { id ->
                    RadioButton(
                        selected = user == id,
                        onSelect = { submit(true) { user = id } },
                        enabled = enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        label = { WearAutoMarqueeText(s(R.string.ui_user, id)) },
                    )
                }
            }
        },
        showHint = presentation == null && search == null,
        presentation = presentation,
    ) {
        WearList(
            pageTitle = s(if (search == null) R.string.ui_modules else R.string.ui_search_modules),
            onOpenPanel = if (search == null) ({ menu = "main" }) else null,
            hasOperationsPanel = search == null, panelLabel = s(R.string.ui_operations),
            isLoading = state.loading && state.modules.isEmpty(),
            isRefreshing = state.loading && state.modules.isNotEmpty(), isBusy = state.busy || state.loading,
            backToTop = true, listState = listState,
        ) { spec ->
            if (search != null) item("search", contentType = "action") {
                WearActionButton(spec, Icons.Rounded.Search, query, editSearch, colors = ButtonDefaults.filledTonalButtonColors())
            }
            if (search == null) item("module-actions", contentType = "button-group") {
                WearIconButtonGroup(
                    spec = spec,
                    actions = buildList {
                        add(WearIconAction(Icons.Rounded.Search, s(R.string.ui_search_modules), editSearch, primary = true))
                        if (users.size > 1) {
                            add(WearIconAction(Icons.Rounded.SwitchAccount, s(R.string.ui_select_user), { menu = "users" }))
                        }
                        add(WearIconAction(Icons.Rounded.Refresh, s(R.string.ui_refresh), actions::refresh, enabled = !state.loading))
                    },
                )
            }
            if (modules.isEmpty()) item("empty", contentType = "empty") {
                WearEmptyState(spec, if (query.isBlank()) Icons.Rounded.Extension else Icons.Rounded.SearchOff,
                    s(if (query.isBlank()) R.string.ui_no_modules else R.string.ui_no_results))
            }
            items(modules, key = { "module:${it.packageName}:${it.userId}" }, contentType = { "module" }) { entry ->
                WearModuleSwipeActions(
                    spec, isScrolling,
                    modifier = Modifier.padding(horizontal = 4.dp)
                        .then(if (reduceMotion) Modifier else Modifier.animateItem()),
                    primary = WearIconAction(Icons.Rounded.MoreHoriz, s(R.string.ui_module_menu), {
                        selectedPackage = entry.packageName
                        selectedUser = entry.userId
                        menu = "object"
                    }),
                    secondary = if (entry.launchable) WearIconAction(Icons.Rounded.Settings, s(R.string.ui_module_settings),
                        { actions.packageAction(entry.key, PackageAction.LAUNCH) }, state.canManage) else null,
                ) {
                    val version = entry.versionName.ifBlank { entry.packageName }
                    val legacy = entry.targetApi < 100
                    val description = listOf(
                        if (users.size > 1) "$version · ${s(R.string.ui_user, entry.userId)}" else version,
                        entry.description.trim(),
                    ).filter(String::isNotBlank).joinToString(" · ")
                    SplitSwitchButton(
                        checked = entry.enabled,
                        onCheckedChange = { actions.setModuleEnabled(entry, it) },
                        toggleContentDescription = entry.label,
                        onContainerClick = { navigate(Destination("scope", entry.packageName, entry.userId)) },
                        enabled = state.canManage,
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PackageIcon(entry.key, state.moduleApplication(entry), ButtonDefaults.SmallIconSize)
                                WearAutoMarqueeText(entry.label, Modifier.weight(1f))
                                if (legacy) LegacyWarning(s(R.string.ui_legacy_api_badge))
                                if (!legacy) WearBadge(
                                    "${s(R.string.ui_api)} ${entry.targetApi}",
                                    containerColor = if (entry.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (entry.enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                    horizontalPadding = 5.dp,
                                    style = MaterialTheme.typography.bodyExtraSmall,
                                )
                            }
                        },
                        secondaryLabel = {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                WearAutoMarqueeText(
                                    description, Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.bodyExtraSmall,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LegacyWarning(text: String) {
    WearBadge(
        text,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        horizontalPadding = 5.dp,
        style = MaterialTheme.typography.bodyExtraSmall,
    )
}
