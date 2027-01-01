package org.lsposed.manager.ui.screen.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import org.lsposed.manager.R
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.LocalWearPagePresentation
import org.lsposed.manager.ui.component.PackageIcon
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearActionMenu
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearBadge
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearOperationsState
import org.lsposed.manager.ui.component.moduleApplication
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.OperationsPage
import org.lsposed.manager.ui.navigation.SearchTarget
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.navigation.WearUiOptions
import org.lsposed.manager.ui.screen.module.moduleCommands
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun ModulesScreen(
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    options: WearUiOptions,
    navigate: (NavKey) -> Unit,
    search: WearRoute.SearchInput? = null,
    presentation: WearOperationsState? = null,
) {
    val s = uiStrings()
    val moreLabel = s(R.string.ui_more)
    val query = search?.query.orEmpty()
    val user = options.modulesUser
    val users = remember(state.users, state.modules) {
        (state.users.map { it.id } + state.modules.map { it.userId }).distinct().sorted()
    }
    val modules = remember(state.modules, user, query) {
        state.modules.filter {
            user == it.userId && (query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true))
        }.sortedWith(compareByDescending<ModuleEntry> { it.enabled }.thenBy { it.label.lowercase() })
    }
    var menuModuleKey by remember { mutableStateOf<AppKey?>(null) }
    val menuModule = remember(state.modules, menuModuleKey) {
        menuModuleKey?.let { key -> state.modules.find { it.key == key } }
    }
    val menuItems = remember(menuModule, state.users, state.canManage, s) {
        menuModule?.let { moduleCommands(it, state, actions, services, s, navigate) }.orEmpty()
    }
    val listState = rememberTransformingLazyColumnState()
    val editSearch = {
        navigate(search ?: WearRoute.SearchInput(SearchTarget.Modules))
    }
    CompositionLocalProvider(LocalWearPagePresentation provides presentation) {
        WearList(
            pageTitle = s(if (search == null) R.string.ui_modules else R.string.ui_search_modules),
            onOpenPanel = if (search == null) ({ navigate(WearRoute.Operations(OperationsPage.Modules)) }) else null,
            hasOperationsPanel = search == null,
            panelLabel = s(R.string.ui_operations),
            isLoading = state.loading && state.modules.isEmpty(),
            isRefreshing = state.loading && state.modules.isNotEmpty(),
            isBusy = state.busy || state.loading,
            backToTop = true,
            listState = listState,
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
                val version = entry.versionName.ifBlank { entry.packageName }
                val legacy = entry.targetApi < 100
                val description = listOf(
                    if (users.size > 1) "$version · ${s(R.string.ui_user, entry.userId)}" else version,
                    entry.description.trim(),
                ).filter(String::isNotBlank).joinToString(" · ")
                WearSettingsJumpPageWidget(
                    spec = spec,
                    title = entry.label,
                    onClick = { navigate(WearRoute.Scope(entry.packageName, entry.userId)) },
                    onLongClick = { menuModuleKey = entry.key },
                    onLongClickLabel = moreLabel,
                    transformed = true,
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
    WearActionMenu(
        visible = menuModule != null && menuItems.isNotEmpty(),
        title = menuModule?.label.orEmpty(),
        items = menuItems,
        onDismissRequest = { menuModuleKey = null },
    )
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
