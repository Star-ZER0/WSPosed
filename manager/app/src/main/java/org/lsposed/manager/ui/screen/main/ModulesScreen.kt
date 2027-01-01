package org.lsposed.manager.ui.screen.main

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.PackageAction
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.PackageIcon
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearBadge
import org.lsposed.manager.ui.component.WearCommandPanel
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearIconAction
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearMenuCommand
import org.lsposed.manager.ui.component.WearMenuPanel
import org.lsposed.manager.ui.component.WearModuleSwipeActions
import org.lsposed.manager.ui.component.WearOperationsHost
import org.lsposed.manager.ui.component.WearOperationsState
import org.lsposed.manager.ui.component.moduleApplication
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.SearchTarget
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.screen.module.moduleCommands
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun ModulesScreen(
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (NavKey) -> Unit,
    search: WearRoute.SearchInput? = null,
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
    val editSearch = {
        navigate((search ?: WearRoute.SearchInput(SearchTarget.Modules)).copy(user = user, order = order, reverse = reverse))
    }
    val menuCommands = when (menu) {
        "object" -> target?.let { moduleCommands(it, state, actions, services, s, navigate) }.orEmpty()

        else -> buildList {
            add(WearMenuCommand("search", s(R.string.ui_search_modules), Icons.Rounded.Search, editSearch))
            if (users.size > 1) {
                add(
                    WearMenuCommand(
                        "users",
                        s(R.string.ui_select_user),
                        Icons.Rounded.SwitchAccount,
                        { menu = "users" },
                        closeBeforeAction = false,
                    ),
                )
            }
            add(WearMenuCommand("refresh", s(R.string.ui_refresh), Icons.Rounded.Refresh, actions::refresh, !state.loading))
        }
    }
    WearOperationsHost(
        menuKey = listOf("modules", menu, selectedPackage, selectedUser),
        menuOpen = search == null && menu.isNotEmpty(),
        menuActive = active && search == null && menu.isNotEmpty(),
        menuContent = { onClosing ->
            if (menu != "users") WearCommandPanel(menuCommands, { menu = "" }, onClosing, isBusy = state.busy)
            if (menu == "users") {
                WearMenuPanel(users.size, { menu = "" }, onClosing, { menu = "main" }, state.busy) { spec, enabled, submit ->
                    items(users, key = { "user:$it" }, contentType = { "user-choice" }) { id ->
                        RadioButton(
                            selected = user == id,
                            onSelect = { submit(true) { user = id } },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            label = { WearAutoMarqueeText(s(R.string.ui_user, id)) },
                        )
                    }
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
            if (search != null) {
                item("search") {
                    WearActionButton(spec, Icons.Rounded.Search, query, editSearch, colors = ButtonDefaults.filledTonalButtonColors())
                }
            }
            if (modules.isEmpty()) {
                item("empty") {
                    WearEmptyState(
                        spec,
                        if (query.isBlank()) Icons.Rounded.Extension else Icons.Rounded.SearchOff,
                        s(if (query.isBlank()) R.string.ui_no_modules else R.string.ui_no_results),
                    )
                }
            }
            items(modules, key = { "module:${it.packageName}:${it.userId}" }, contentType = { "module" }) { entry ->
                WearModuleSwipeActions(
                    spec,
                    isScrolling,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    primary = WearIconAction(Icons.Rounded.MoreHoriz, s(R.string.ui_module_menu), {
                        selectedPackage = entry.packageName
                        selectedUser = entry.userId
                        menu = "object"
                    }),
                    secondary = if (entry.launchable) {
                        WearIconAction(
                            Icons.Rounded.Settings,
                            s(R.string.ui_module_settings),
                            { actions.packageAction(entry.key, PackageAction.LAUNCH) },
                            state.canManage,
                        )
                    } else {
                        null
                    },
                ) {
                    val version = entry.versionName.ifBlank { entry.packageName }
                    val legacy = entry.targetApi < 100
                    val description = listOf(
                        if (users.size > 1) "$version · ${s(R.string.ui_user, entry.userId)}" else version,
                        entry.description.trim(),
                    ).filter(String::isNotBlank).joinToString(" · ")
                    WearSettingsJumpPageWidget(
                        spec, entry.label, { navigate(WearRoute.Scope(entry.packageName, entry.userId)) },
                        transformed = false,
                        largeIcon = true,
                        iconContent = { PackageIcon(entry.key, state.moduleApplication(entry), ButtonDefaults.LargeIconSize) },
                        colors = if (entry.enabled) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
                        titleContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WearAutoMarqueeText(entry.label, Modifier.weight(1f))
                                if (legacy) LegacyWarning(s(R.string.ui_legacy_api_badge))
                                if (!legacy) {
                                    WearBadge(
                                        "${s(R.string.ui_api)} ${entry.targetApi}",
                                        horizontalPadding = 2.dp,
                                        style = MaterialTheme.typography.bodyExtraSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                                    )
                                }
                            }
                        },
                        secondaryLabelContent = {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                WearAutoMarqueeText(
                                    description,
                                    Modifier.weight(1f, fill = false),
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
    val ink = Color(0xFF341900)
    WearBadge(
        text,
        containerColor = Color(0xFFFFAD55),
        contentColor = ink,
        horizontalPadding = 4.dp,
    )
}
