package org.lsposed.manager.ui.screen.scope

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import coil.ImageLoader
import kotlinx.coroutines.flow.distinctUntilChanged
import org.lsposed.manager.R
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.TargetApp
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.InstalledPackageCache
import org.lsposed.manager.ui.component.PackageIcon
import org.lsposed.manager.ui.component.ScopeIcons
import org.lsposed.manager.ui.component.ScopePackageIcon
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearActionMenu
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearBadge
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearInfoRow
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearLoadFailureContent
import org.lsposed.manager.ui.component.WearModuleInfoCard
import org.lsposed.manager.ui.component.WearScaledItem
import org.lsposed.manager.ui.component.WearSectionHeader
import org.lsposed.manager.ui.component.moduleApplication
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.settings.WearSettingsSwitchWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.OperationsPage
import org.lsposed.manager.ui.navigation.ScopeUiOptions
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.screen.module.appCommands
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun ScopeScreen(
    destination: WearRoute.Scope,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    options: ScopeUiOptions,
    navigate: (NavKey) -> Unit,
    search: WearRoute.SearchInput?,
    back: () -> Unit,
) {
    val s = uiStrings()
    val appContext = LocalContext.current.applicationContext
    val imageLoader = remember(appContext) { ScopeIcons.imageLoader(appContext) }
    val requestedLabel = s(R.string.ui_requested_by_module)
    val moreLabel = s(R.string.ui_more)
    val module = remember(state.modules, destination.packageName, destination.userId) {
        state.modules.find { it.packageName == destination.packageName && it.userId == destination.userId }
    }
    val selected = module?.scope.orEmpty()
    var initialScope by remember(destination) { mutableStateOf<Set<AppKey>?>(null) }
    SideEffect {
        if (initialScope == null && module != null) initialScope = selected
    }
    val baseline = initialScope ?: selected
    val query = search?.query.orEmpty()
    val user = options.user
    val showSystem = options.showSystem
    val showModules = options.showModules
    val showGames = options.showGames
    val order = options.order
    val reverse = options.reverse
    val writable = state.canManage && module != null
    val iconCache = remember(state.apps) { ScopeIcons.packageCache(state.apps) }
    val appKeys = remember(state.apps) { state.apps.mapTo(HashSet(state.apps.size)) { it.key } }
    val staticScope = module?.staticScope == true
    val recommendedScope = module?.recommendedScope.orEmpty()
    val pinnedSelected = remember(baseline, selected) { baseline.intersect(selected) }
    val apps = remember(
        state.apps, user, showSystem, showModules, showGames, staticScope,
        recommendedScope, baseline, pinnedSelected, query, order, reverse,
    ) {
        val comparator = when (order) {
            R.string.ui_sort_package -> compareBy<TargetApp> { it.key.packageName }
            R.string.ui_sort_install -> compareByDescending<TargetApp> { it.installedAt }
            R.string.ui_sort_updated -> compareByDescending<TargetApp> { it.updatedAt }
            else -> compareBy<TargetApp> { it.label.lowercase() }
        }
        state.apps.filter { app ->
            app.key.userId == user && (showSystem || !app.system) &&
                (showModules || !app.module) && (showGames || app.applicationInfo?.category != ApplicationInfo.CATEGORY_GAME) &&
                (!staticScope || app.key.packageName in recommendedScope || app.key in baseline) &&
                (query.isBlank() || app.label.contains(query, true) || app.key.packageName.contains(query, true))
        }.sortedWith(
            compareByDescending<TargetApp> { it.key in pinnedSelected }
                .thenByDescending { it.key.packageName in recommendedScope }
                .then(if (reverse) comparator.reversed() else comparator),
        )
    }
    val unknown = remember(baseline, selected, appKeys, user, query) {
        (baseline + selected).filter {
            it !in appKeys && it.userId == user &&
                (query.isBlank() || it.packageName.contains(query, true))
        }.sortedWith(compareBy<AppKey> { it.packageName }.thenBy { it.userId })
    }
    fun select(key: AppKey, checked: Boolean) {
        if (module != null) actions.saveScope(module, if (checked) selected + key else selected - key)
    }
    var menuAppKey by remember { mutableStateOf<AppKey?>(null) }
    val menuApp = remember(state.apps, menuAppKey) {
        menuAppKey?.let { key -> state.apps.find { it.key == key } }
    }
    val menuItems = remember(menuApp, state.apps, state.users, state.canManage, s) {
        menuApp?.let { appCommands(it, state, actions, services, s) }.orEmpty()
    }
    val listState = rememberTransformingLazyColumnState()
    val headerItemCount = if (search != null) 3 else 2
    LaunchedEffect(listState, apps, iconCache, imageLoader, appContext, headerItemCount) {
        if (apps.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItems
            if (visible.isEmpty()) null else visible.first().index to visible.last().index
        }.distinctUntilChanged().collect { range ->
            if (range == null) return@collect
            val start = (range.first - headerItemCount - 4).coerceAtLeast(0)
            val end = (range.second - headerItemCount + 8).coerceAtMost(apps.lastIndex)
            for (i in start..end) {
                val appKey = apps[i].key
                val lookup = if (appKey.packageName == "system" && appKey.userId == 0) AppKey("android", 0) else appKey
                val entry = iconCache.find(lookup)
                if (entry != null && entry.matchesTarget && entry.iconRes != 0) {
                    imageLoader.enqueue(ScopeIcons.request(appContext, entry))
                }
            }
        }
    }
    WearList(
        onBack = back,
        onOpenPanel = if (module == null || search != null) {
            null
        } else {
            { navigate(WearRoute.Operations(OperationsPage.Scope(destination.packageName, destination.userId))) }
        },
        hasOperationsPanel = module != null && search == null,
        panelLabel = s(R.string.ui_operations),
        isLoading = state.loading && module == null,
        isRefreshing = state.loading && module != null,
        isBusy = state.busy || state.loading,
        listState = listState,
    ) { spec ->
        if (search != null) {
            item("search") {
                WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search) }, colors = ButtonDefaults.filledTonalButtonColors())
            }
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
            WearSettingsSwitchWidget(
                spec,
                s(R.string.ui_enable_module),
                module.enabled,
                { actions.setModuleEnabled(module, it) },
                writable,
            )
        }
        items(
            apps,
            key = { "scope:${it.key.packageName}:${it.key.userId}" },
            contentType = { if (it.key.packageName == "system") "scope-system" else "scope-app" },
        ) { app ->
            val checked = app.key in selected
            val recommended = app.key.packageName in recommendedScope
            ScopeAppItem(
                spec = spec,
                key = app.key,
                app = app,
                iconCache = iconCache,
                context = appContext,
                imageLoader = imageLoader,
                requestedLabel = requestedLabel,
                checked = checked,
                enabled = writable && (!staticScope || recommended || checked),
                recommended = recommended,
                onClick = { select(app.key, !checked) },
                onLongClick = if (app.key.packageName != "system") {
                    { menuAppKey = app.key }
                } else {
                    null
                },
                onLongClickLabel = moreLabel.takeIf { app.key.packageName != "system" },
            )
        }
        if (unknown.isNotEmpty()) {
            item("unknown-header", contentType = "section-header") { WearSectionHeader(spec, s(R.string.ui_unknown_scope)) }
            item("unknown-help", contentType = "description") {
                WearScaledItem(spec) {
                    Text(s(R.string.ui_unknown_scope_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(unknown, key = { "unknown:${it.packageName}:${it.userId}" }, contentType = { "scope-unknown" }) { key ->
                val checked = key in selected
                ScopeAppItem(
                    spec = spec,
                    key = key,
                    app = null,
                    iconCache = iconCache,
                    context = appContext,
                    imageLoader = imageLoader,
                    requestedLabel = requestedLabel,
                    checked = checked,
                    enabled = writable,
                    recommended = false,
                    onClick = { select(key, !checked) },
                )
            }
        }
        if (apps.isEmpty() && unknown.isEmpty()) {
            item("empty", contentType = "empty") {
                WearEmptyState(spec, Icons.Rounded.SearchOff, s(R.string.ui_no_results))
            }
        }
    }
    WearActionMenu(
        visible = menuApp != null && menuItems.isNotEmpty(),
        title = menuApp?.label.orEmpty(),
        items = menuItems,
        onDismissRequest = { menuAppKey = null },
    )
}

// Adapted from BakaSU WearAppItem (GPL-3.0), Hanhan_awa.
@Composable
private fun TransformingLazyColumnItemScope.ScopeAppItem(
    spec: TransformationSpec,
    key: AppKey,
    app: TargetApp?,
    iconCache: InstalledPackageCache,
    context: Context,
    imageLoader: ImageLoader,
    requestedLabel: String,
    checked: Boolean,
    enabled: Boolean,
    recommended: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val title = app?.label ?: key.packageName
    val packageName = if (key.packageName == "system" && key.userId == 0) "android" else key.packageName
    WearSettingsJumpPageWidget(
        spec = spec,
        title = title,
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        modifier = Modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
        },
        enabled = enabled,
        transformed = true,
        colors = if (checked) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
        largeIcon = true,
        iconContent = { ScopePackageIcon(key, app?.updatedAt, iconCache, context, imageLoader) },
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
        secondaryLabelContent = if (recommended) {
            {
                val colors = MaterialTheme.colorScheme
                WearBadge(
                    requestedLabel,
                    horizontalPadding = 2.dp,
                    marquee = true,
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                )
            }
        } else {
            null
        },
        trailingContent = {
            Icon(
                if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                contentDescription = null,
                modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
            )
        },
    )
}
