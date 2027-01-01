package org.lsposed.manager.ui.screen.scope

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.material3.ButtonDefaults
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.PackageIcon
import org.lsposed.manager.ui.component.WearDescriptionText
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearMenuPanel
import org.lsposed.manager.ui.component.WearOperationsHost
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.settings.WearSettingsSwitchWidget
import org.lsposed.manager.ui.component.settings.WearSettingsTextFieldWidget
import org.lsposed.manager.ui.component.settings.settingsRowColors
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun GlobalScopeScreen(state: ManagerState, actions: ManagerActions, back: () -> Unit) {
    val s = uiStrings()
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString()
    var system by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf(false) }
    val active = LocalScreenIsActive.current
    val packages = remember(state.apps) { state.apps.groupBy { it.key.packageName } }
    val names = remember(packages, state.inlineHookExclusions, system, query) {
        (packages.keys + state.inlineHookExclusions).filter { packageName ->
            val apps = packages[packageName].orEmpty()
            (system || apps.isEmpty() || apps.any { !it.system } || packageName in state.inlineHookExclusions) &&
                (query.isBlank() || packageName.contains(query, true) || apps.any { it.label.contains(query, true) })
        }.sortedWith(
            compareByDescending<String> { it in state.inlineHookExclusions }
                .thenBy { packages[it]?.firstOrNull()?.label ?: it },
        )
    }
    WearOperationsHost(
        menuKey = "global_scope",
        menuOpen = panel,
        menuActive = active && panel,
        menuContent = { onClosing ->
            WearMenuPanel(2, { panel = false }, onClosing, allowPanelGestures = false) { spec, enabled, _ ->
                item("query") {
                    WearSettingsTextFieldWidget(
                        spec,
                        s(R.string.ui_search_apps),
                        queryState,
                        icon = Icons.Rounded.Search,
                        enabled = enabled,
                        placeholder = s(R.string.ui_search_input),
                    )
                }
                item("system") { WearSettingsSwitchWidget(spec, s(R.string.ui_show_system), system, { system = it }, enabled) }
            }
        },
    ) {
        WearList(
            pageTitle = s(R.string.ui_global_scope),
            onBack = back,
            tonalFooter = true,
            onOpenPanel = { panel = true },
            hasOperationsPanel = true,
            panelLabel = s(R.string.ui_filter),
        ) { spec ->
            item("help") { WearDescriptionText(spec, s(R.string.ui_global_scope_help)) }
            item("filter") {
                WearSettingsJumpPageWidget(
                    spec,
                    query.ifBlank { s(R.string.ui_search_apps) },
                    { panel = true },
                    colors = settingsRowColors(),
                    icon = Icons.Rounded.Search,
                    description = s(if (system) R.string.ui_show_system else R.string.ui_user_app),
                )
            }
            if (names.isEmpty()) {
                item("empty") {
                    WearEmptyState(spec, Icons.Rounded.SearchOff, s(if (query.isBlank()) R.string.ui_global_scope_empty else R.string.ui_no_results))
                }
            }
            LazySegmentedColumn(names, { it }, contentType = { "global-scope-app" }) { packageName ->
                val app = packages[packageName]?.firstOrNull()
                WearSettingsSwitchWidget(
                    spec,
                    app?.label ?: packageName,
                    packageName in state.inlineHookExclusions,
                    { actions.setInlineHooksDisabled(packageName, it) },
                    enabled = state.canManage,
                    iconContent = {
                        if (app == null) Spacer(Modifier.size(ButtonDefaults.IconSize))
                        if (app != null) PackageIcon(app.key, app.applicationInfo, ButtonDefaults.IconSize, scopeUpdatedAt = app.updatedAt)
                    },
                    secondaryLabel = packageName.takeIf { app != null && app.label != packageName },
                )
            }
        }
    }
}
