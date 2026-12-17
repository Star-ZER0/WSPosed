package org.lsposed.manager.ui.screens

import org.lsposed.manager.ui.components.WearItemSpacing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tag

import androidx.core.text.HtmlCompat
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.wear.compose.material3.CardDefaults
import androidx.compose.material.icons.rounded.Share
import org.lsposed.manager.ui.components.CatalogAppIcon
import org.lsposed.manager.ui.components.rememberCatalogApps
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearIconButtonGroup
import org.lsposed.manager.ui.components.WearInfoCard
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearRetryButton
import org.lsposed.manager.ui.components.WearScaledItem
import org.lsposed.manager.ui.components.WearSectionHeader
import org.lsposed.manager.ui.components.rememberWearDocumentContent
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.lsposed.manager.ui.components.LazySegmentedColumn
import org.lsposed.manager.ui.components.WearChoicePage
import org.lsposed.manager.ui.components.WearCommandPanel
import org.lsposed.manager.ui.components.WearMenuCommand
import org.lsposed.manager.ui.components.WearMenuPanel
import org.lsposed.manager.ui.components.WearOperationsHost
import org.lsposed.manager.ui.components.WearOperationsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.data.RepoModule
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.UiStrings
import org.lsposed.manager.ui.components.readableBytes
import org.lsposed.manager.ui.components.uiStrings

@Serializable
internal enum class RepositorySort(val label: Int) {
    UPDATED(R.string.ui_recently_updated), NAME(R.string.ui_sort_label), STARS(R.string.ui_stars_first),
}

private fun RepoModule.displaySummary(installed: ModuleEntry?): String? {
    fun usable(text: String) = text.isNotBlank() && text != name
    return description.takeIf(::usable) ?: installed?.description?.takeIf(::usable)
}

internal fun TransformingLazyColumnScope.repositorySortChoices(
    spec: TransformationSpec, s: UiStrings, sort: RepositorySort,
    enabled: Boolean = true, onSelect: (RepositorySort) -> Unit,
) {
    WearChoicePage(spec, RepositorySort.entries, { it.name }, sort,
        label = { s(it.label) }, enabled = enabled, onChoose = onSelect)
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
        val filtered = if (query.isBlank()) state.repository else state.repository.filter {
            it.name.contains(query, true) || it.packageName.contains(query, true) || it.description.contains(query, true)
        }
        when (sort) {
            RepositorySort.UPDATED -> filtered.sortedByDescending { it.releaseTime(channel) }
            RepositorySort.NAME -> filtered // The index is already ordered by name.
            RepositorySort.STARS -> filtered.sortedByDescending { it.stars }
        }
    }
    val icons = state.rememberCatalogApps()
    val installed = remember(state.modules) { state.modules.associateBy { it.packageName } }
    LaunchedEffect(state.repositoryNetwork) {
        if (state.repository.isEmpty() && !state.repositoryLoading && state.repositoryFailure == null) {
            actions.refreshRepository(forceRefresh = false)
        }
    }
    val failure = state.repositoryFailure
    val loading = state.repositoryLoading
    val commands = listOf(
        WearMenuCommand("search", s(R.string.ui_search_repository), Icons.Filled.Search, {
            navigate(SearchInput(Destination("repository"), repositorySort = sort))
        }),
        WearMenuCommand("sort", s(R.string.ui_sort), Icons.Filled.FilterList, { panel = "sort" }, closeBeforeAction = false),
        WearMenuCommand("downloads", s(R.string.ui_downloads), Icons.Filled.Download, { navigate(DownloadsRoute) }),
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
            if (panel == "sort") WearMenuPanel(RepositorySort.entries.size, { panel = "" }, onClosing,
                onParent = { panel = "menu" }) { spec, enabled, submit ->
                repositorySortChoices(spec, s, sort, enabled) { submit(false) { sort = it } }
            }
        },
    ) {
        WearList(
            pageTitle = s(if (search == null) R.string.ui_repository else R.string.ui_search_repository),
            onOpenPanel = if (search == null) ({ panel = "menu" }) else null,
            hasOperationsPanel = search == null, panelLabel = s(R.string.ui_operations),
            isLoading = state.repository.isEmpty() && (loading || (!state.repositoryLoaded && failure == null)),
            isRefreshing = loading && state.repository.isNotEmpty(),
            isBusy = loading || state.busy || state.loading, backToTop = true,
        ) { spec ->
            if (search != null) item("search") {
                WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search) }, colors = ButtonDefaults.filledTonalButtonColors())
            }
            if (failure != null) item("retry") {
                WearRetryButton(spec, s(R.string.ui_repo_failed), repositoryFailureReason(failure, s), !loading) {
                    actions.refreshRepository()
                }
            }
            if (modules.isEmpty() && state.repositoryLoaded && !loading && failure == null) item("empty") {
                if (query.isBlank()) {
                    WearEmptyState(spec, Icons.Rounded.Cloud, s(R.string.ui_repository_empty), s(R.string.ui_repository_empty_help))
                    return@item
                }
                WearEmptyState(spec, Icons.Rounded.SearchOff, s(R.string.ui_no_results))
            }
            LazySegmentedColumn(modules, { it.packageName }) { module ->
                val local = installed[module.packageName]
                WearSettingsJumpPageWidget(
                    spec, module.name, { navigate(Destination("repo_detail", module.packageName)) },
                    iconContent = {
                        val iconSize = with(LocalDensity.current) {
                            MaterialTheme.typography.labelMedium.lineHeight.toDp() + MaterialTheme.typography.labelSmall.lineHeight.toDp()
                        }.coerceAtLeast(ButtonDefaults.LargeIconSize)
                        CatalogAppIcon(module.packageName, icons, iconSize)
                    },
                    largeIcon = true,
                    description = module.displaySummary(local),
                    colors = if (local?.enabled == true) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
    }
}

internal enum class RepositorySection(val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    README(R.string.ui_readme, Icons.Filled.Description),
    VERSIONS(R.string.ui_releases, Icons.Rounded.Tag),
    INFORMATION(R.string.ui_repo_info, Icons.Filled.Info);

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

@Composable
internal fun RepositoryDetailScreen(destination: Destination, state: ManagerState, actions: ManagerActions, services: UiServices, navigate: (NavKey) -> Unit = {}) {
    val s = uiStrings()
    val detail = state.repositoryDetails[destination.packageName]
    val module = detail?.module
    val reload = { actions.loadRepoModule(destination.packageName) }
    LaunchedEffect(destination.packageName) {
        if (detail == null) reload()
    }
    val section = RepositorySection.entries.firstOrNull { it.page == destination.page }
    var expanded by rememberSaveable(destination.packageName) { mutableStateOf(emptyList<String>()) }
    val failure = detail?.failure
    val loading = detail == null || detail.loading
    val listState = rememberTransformingLazyColumnState()
    val document = rememberWearDocumentContent(
        module.takeIf { section == null || section == RepositorySection.README }, listState, services.openLink,
    )
    val channel = state.repositoryNetwork.channel
    val version = module?.let { it.latestReleases[channel] ?: it.latestRelease }.orEmpty()
    val icons = state.rememberCatalogApps()
    val local = state.modules.lastOrNull { it.packageName == destination.packageName }
    WearList(
        pageTitle = section?.let { s(it.label) } ?: if (module == null) s(R.string.ui_repository) else null,
        isLoading = loading && module == null,
        isRefreshing = loading && module != null,
        listState = listState,
        itemSpacing = if (section == RepositorySection.README) 0.dp else WearItemSpacing,
        backToTop = true,
    ) { spec ->
        if (module == null) {
            if (failure != null) item { WearRetryButton(spec, s(R.string.ui_repo_failed), repositoryFailureReason(failure, s), !loading, reload) }
            return@WearList
        }
        if (section == null) {
            item(key = "identity") {
                WearScaledItem(spec, Modifier.minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CatalogAppIcon(module.packageName, icons, 52.dp)
                        Text(
                            module.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        val authors = (module.authors + module.additionalAuthors).filter(String::isNotBlank).distinct()
                        if (authors.isNotEmpty()) Text(
                            authors.joinToString(", "), Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (version.isNotBlank()) Text(
                            version, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val operations = listOfNotNull(
                module.source.takeIf(String::isNotBlank)?.let { url ->
                    WearIconAction(Icons.Rounded.Code, s(R.string.ui_source), { services.openLink(url) })
                },
                module.homepage.takeIf(String::isNotBlank)?.let { url ->
                    WearIconAction(Icons.AutoMirrored.Rounded.OpenInNew, s(R.string.ui_homepage), { services.openLink(url) })
                },
            )
            if (operations.isNotEmpty()) item { WearIconButtonGroup(spec, operations) }
            item { WearSectionHeader(spec, s(R.string.ui_repo_data)) }
            LazySegmentedColumn(RepositorySection.entries, { it.page }) { option ->
                WearSettingsJumpPageWidget(spec, s(option.label),
                    { navigate(destination.copy(page = option.page)) },
                    icon = option.icon, description = s(option.summary))
            }
            val authors = (module.authors + module.additionalAuthors).filter(String::isNotBlank).distinct()
            if (authors.isNotEmpty()) item {
                WearSectionHeader(spec, s(R.string.ui_repo_authors))
            }
            authors.forEach { author -> item {
                WearInfoCard(spec) { Text(author, style = MaterialTheme.typography.bodySmall) }
            } }
        }
        when (section) {
            RepositorySection.VERSIONS -> {
                if (module.releases.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Tag, s(R.string.ui_no_releases)) }
                module.releases.forEach { release ->
                    val key = "${release.channel}:${release.tag}"
                    val isExpanded = key in expanded
                    item(key = "release:$key") { WearSectionHeader(spec, release.name.ifBlank { release.tag }) }
                    item(key = "release_info:$key") {
                        WearInfoCard(spec) {
                            if (release.publishedAt.isNotBlank()) Text(release.publishedAt, style = MaterialTheme.typography.labelSmall)
                            Text(s(R.string.ui_release_channel, s.channelLabel(release.channel)), style = MaterialTheme.typography.labelSmall)
                            if (release.prerelease) Text(s(R.string.ui_prerelease), style = MaterialTheme.typography.labelSmall)
                            if (isExpanded && release.description.isNotBlank()) {
                                val description = remember(release.description) {
                                    if (release.description.trimStart().startsWith("<")) {
                                        HtmlCompat.fromHtml(release.description, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
                                    } else release.description
                                        .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "")
                                        .replace(Regex("\\[([^]]+)]\\(([^)]+)\\)"), "$1 ($2)")
                                        .replace(Regex("(?m)^#{1,6}\\s+"), "")
                                        .replace("**", "").replace("```", "")
                                }
                                Text(description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (release.description.isNotBlank()) item(key = "release_expand:$key") {
                        WearActionButton(spec, Icons.Filled.Description,
                            s(if (isExpanded) R.string.ui_collapse_release_notes else R.string.ui_release_notes),
                            { expanded = if (isExpanded) expanded - key else expanded + key })
                    }
                    if (release.assets.isEmpty()) item(key = "no_assets:$key") {
                        WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_assets))
                    }
                    release.assets.forEachIndexed { index, asset ->
                        item(key = "asset:$key:$index") {
                            WearActionButton(spec, Icons.AutoMirrored.Rounded.OpenInNew, asset.name,
                                { services.openLink(asset.url) }, secondaryText = readableBytes(asset.size))
                        }
                        item(key = "share:$key:$index") {
                            WearActionButton(spec, Icons.Rounded.Share, s(R.string.ui_share_asset, asset.name),
                                { services.shareLink(asset.url) })
                        }
                    }
                }
            }
            RepositorySection.README -> document(spec)
            null -> Unit
            RepositorySection.INFORMATION -> {
                item(key = "information") {
                    WearInfoCard(spec) {
                        Text(module.packageName, style = MaterialTheme.typography.titleSmall)
                        module.displaySummary(local)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (version.isNotBlank()) Text(version, style = MaterialTheme.typography.labelSmall)
                        val authors = (module.authors + module.additionalAuthors).filter(String::isNotBlank).distinct()
                        if (authors.isNotEmpty()) Text(authors.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (module.homepage.isNotBlank()) item(key = "homepage") {
                    WearActionButton(spec, Icons.AutoMirrored.Rounded.OpenInNew, s(R.string.ui_homepage), { services.openLink(module.homepage) })
                }
                if (module.source.isNotBlank()) item(key = "source") {
                    WearActionButton(spec, Icons.Rounded.Code, s(R.string.ui_source), { services.openLink(module.source) })
                }
            }
        }
        if (failure != null) item(key = "refresh_failure") {
            WearRetryButton(spec, s(R.string.ui_repo_failed), repositoryFailureReason(failure, s), !loading, reload)
        }
    }
}


internal fun UiStrings.channelLabel(value: String): String = this(when (value.lowercase()) {
    "all" -> R.string.ui_all_channels
    "stable" -> R.string.ui_channel_stable
    "beta" -> R.string.ui_channel_beta
    "nightly" -> R.string.ui_channel_nightly
    else -> R.string.ui_unknown
})

private fun repositoryFailureReason(failure: String?, strings: UiStrings): String {
    return strings(R.string.ui_repository_error, failure?.takeIf { it.isNotBlank() } ?: strings(R.string.ui_unknown))
}
