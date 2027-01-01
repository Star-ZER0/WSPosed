package org.lsposed.manager.ui.screen.scope

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.ButtonDefaults
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.PackageIcon
import org.lsposed.manager.ui.component.WearDescriptionText
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.settings.WearSettingsSwitchWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.GlobalScopeUiOptions
import org.lsposed.manager.ui.navigation.OperationsPage
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun GlobalScopeScreen(
    state: ManagerState,
    actions: ManagerActions,
    options: GlobalScopeUiOptions,
    navigate: (NavKey) -> Unit,
    back: () -> Unit,
) {
    val s = uiStrings()
    val query = options.queryState.text.toString()
    val system = options.showSystem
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
    WearList(
        pageTitle = s(R.string.ui_global_scope),
        onBack = back,
        tonalFooter = true,
        onOpenPanel = { navigate(WearRoute.Operations(OperationsPage.GlobalScope)) },
        hasOperationsPanel = true,
        panelLabel = s(R.string.ui_filter),
    ) { spec ->
        item("help") { WearDescriptionText(spec, s(R.string.ui_global_scope_help)) }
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
