package org.lsposed.manager.ui.screen.repository

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.RepoAuthor
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.model.RepoRelease
import org.lsposed.manager.ui.component.RepositoryModuleIcon
import org.lsposed.manager.ui.component.UiStrings
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearCommandPanel
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearMenuCommand
import org.lsposed.manager.ui.component.WearMenuPanel
import org.lsposed.manager.ui.component.WearOperationsHost
import org.lsposed.manager.ui.component.WearOperationsState
import org.lsposed.manager.ui.component.rememberCatalogApps
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.settings.WearRetryButton
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.settings.wearChoicePage
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.Destination
import org.lsposed.manager.ui.navigation.DownloadsRoute
import org.lsposed.manager.ui.navigation.RepositorySort
import org.lsposed.manager.ui.navigation.SearchInput
import org.lsposed.manager.ui.viewmodel.ManagerActions

internal fun RepoModule.displaySummary(installed: ModuleEntry?): String? {
    fun usable(text: String) = text.isNotBlank() && text != name
    return description.takeIf(::usable) ?: installed?.description?.takeIf(::usable)
}

internal fun RepoModule.catalogAuthors(): List<RepoAuthor> = (authors + additionalAuthors).filter { it.name.isNotBlank() }
    .distinctBy { it.login.ifBlank { it.url.ifBlank { it.name } } }

internal fun TransformingLazyColumnScope.repositorySortChoices(
    spec: TransformationSpec,
    s: UiStrings,
    sort: RepositorySort,
    enabled: Boolean = true,
    onSelect: (RepositorySort) -> Unit,
) {
    wearChoicePage(
        spec,
        RepositorySort.entries,
        { it.name },
        sort,
        label = { s(it.label) },
        enabled = enabled,
        onChoose = onSelect,
    )
}

@Composable
internal fun RepositoryScreen(
    state: ManagerState,
    actions: ManagerActions,
    navigate: (NavKey) -> Unit,
    search: SearchInput? = null,
    presentation: WearOperationsState? = null,
) {
    val s = uiStrings()
    val query = search?.query.orEmpty()
    val channel = state.repositoryNetwork.channel
    var panel by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(search?.repositorySort ?: RepositorySort.UPDATED) }
    val modules = remember(state.repository, query, sort, channel) {
        val filtered = if (query.isBlank()) {
            state.repository
        } else {
            state.repository.filter {
                it.name.contains(query, true) || it.packageName.contains(query, true) || it.description.contains(query, true)
            }
        }
        when (sort) {
            RepositorySort.UPDATED -> filtered.sortedByDescending { it.releaseTime(channel) }

            RepositorySort.NAME -> filtered

            // The index is already ordered by name.
            RepositorySort.STARS -> filtered.sortedByDescending { it.stars }
        }
    }
    val icons = state.rememberCatalogApps()
    val installed = remember(state.modules) { state.modules.associateBy { it.packageName } }
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val repoIconSize = remember(density, typography) {
        with(density) {
            (typography.labelMedium.lineHeight.toDp() + typography.labelSmall.lineHeight.toDp())
                .coerceAtLeast(ButtonDefaults.LargeIconSize)
        }
    }
    LaunchedEffect(state.repositoryNetwork) {
        if (state.repository.isEmpty() && !state.repositoryLoading && state.repositoryFailure == null) {
            actions.refreshRepository(forceRefresh = false)
        }
    }
    val failure = state.repositoryFailure
    val loading = state.repositoryLoading
    val commands = listOf(
        WearMenuCommand("search", s(R.string.ui_search_repository), Icons.Rounded.Search, {
            navigate(SearchInput(Destination("repository"), repositorySort = sort))
        }),
        WearMenuCommand("sort", s(R.string.ui_sort), Icons.AutoMirrored.Rounded.Sort, { panel = "sort" }, closeBeforeAction = false),
        WearMenuCommand("downloads", s(R.string.ui_downloads), Icons.Rounded.Download, { navigate(DownloadsRoute) }),
        WearMenuCommand("refresh", s(R.string.ui_refresh), Icons.Rounded.Refresh, { actions.refreshRepository() }, !loading),
    )
    WearOperationsHost(
        menuKey = panel.ifEmpty { "menu" },
        menuOpen = panel.isNotEmpty(),
        menuActive = LocalScreenIsActive.current && panel.isNotEmpty(),
        presentation = presentation,
        showHint = presentation == null && search == null,
        menuContent = { onClosing ->
            if (panel != "sort") WearCommandPanel(commands, { panel = "" }, onClosing)
            if (panel == "sort") {
                WearMenuPanel(
                    RepositorySort.entries.size,
                    { panel = "" },
                    onClosing,
                    onParent = { panel = "menu" },
                ) { spec, enabled, submit ->
                    repositorySortChoices(spec, s, sort, enabled) { submit(false) { sort = it } }
                }
            }
        },
    ) {
        WearList(
            pageTitle = s(if (search == null) R.string.ui_repository else R.string.ui_search_repository),
            onOpenPanel = if (search == null) ({ panel = "menu" }) else null,
            hasOperationsPanel = search == null,
            panelLabel = s(R.string.ui_operations),
            isLoading = state.repository.isEmpty() && (loading || (!state.repositoryLoaded && failure == null)),
            isRefreshing = loading && state.repository.isNotEmpty(),
            isBusy = loading || state.busy || state.loading,
            backToTop = true,
        ) { spec ->
            if (search != null) {
                item("search") {
                    WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search) }, colors = ButtonDefaults.filledTonalButtonColors())
                }
            }
            if (failure != null) {
                item("retry") {
                    WearRetryButton(spec, s(R.string.ui_repo_failed), repositoryFailureReason(failure, s), !loading) {
                        actions.refreshRepository()
                    }
                }
            }
            if (modules.isEmpty() && state.repositoryLoaded && !loading && failure == null) {
                item("empty") {
                    if (query.isBlank()) {
                        WearEmptyState(spec, Icons.Rounded.Cloud, s(R.string.ui_repository_empty), s(R.string.ui_repository_empty_help))
                        return@item
                    }
                    WearEmptyState(spec, Icons.Rounded.SearchOff, s(R.string.ui_no_results))
                }
            }
            LazySegmentedColumn(modules, { it.packageName }, contentType = { "repo-module" }) { module ->
                val local = installed[module.packageName]
                WearSettingsJumpPageWidget(
                    spec,
                    module.name,
                    { navigate(Destination("repo_detail", module.packageName)) },
                    iconContent = {
                        RepositoryModuleIcon(module.packageName, icons, repoIconSize, module.iconUrl)
                    },
                    largeIcon = true,
                    description = module.displaySummary(local),
                    colors = if (local?.enabled == true) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
    }
}

internal enum class RepositorySection(val label: Int, val icon: ImageVector) {
    README(R.string.ui_readme, Icons.Filled.Description),
    VERSIONS(R.string.ui_releases, Icons.Rounded.Tag),
    INFORMATION(R.string.ui_repo_info, Icons.Filled.Info),
    ;

    val page: String get() = when (this) {
        README -> "repo_readme"
        VERSIONS -> "repo_releases"
        INFORMATION -> "repo_information"
    }
    val summary: Int get() = when (this) {
        README -> R.string.ui_readme_summary
        VERSIONS -> R.string.ui_release_summary
        INFORMATION -> R.string.ui_repo_info_summary
    }
}

// BakaSU WearModuleRepoPage (GPL-3.0), Hanhan_awa, 826956800. Keep the
// selected channel's file and version together, including when falling back to stable.
internal fun RepoModule.downloadRelease(channel: String): RepoRelease? {
    val channels = when (channel) {
        "nightly" -> listOf("nightly", "beta", "stable")
        "beta" -> listOf("beta", "stable")
        else -> listOf("stable")
    }
    return channels.firstNotNullOfOrNull { candidate ->
        val available = releases.filter {
            it.channel == candidate && (candidate != "stable" || !it.prerelease) && it.assets.isNotEmpty()
        }
        val latest = latestReleases[candidate]
        available.firstOrNull { it.tag == latest || it.name == latest } ?: available.firstOrNull()
    }
}

internal fun UiStrings.channelLabel(value: String): String = this(
    when (value.lowercase()) {
        "all" -> R.string.ui_all_channels
        "stable" -> R.string.ui_channel_stable
        "beta" -> R.string.ui_channel_beta
        "nightly" -> R.string.ui_channel_nightly
        else -> R.string.ui_unknown
    },
)

internal fun repositoryFailureReason(failure: String?, strings: UiStrings): String = strings(R.string.ui_repository_error, failure?.takeIf { it.isNotBlank() } ?: strings(R.string.ui_unknown))
