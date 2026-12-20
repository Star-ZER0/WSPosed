package org.lsposed.manager.ui.screens

import org.lsposed.manager.ui.components.WearItemSpacing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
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
import androidx.compose.material.icons.rounded.Person

import androidx.core.text.HtmlCompat
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.wear.compose.material3.CardDefaults
import org.lsposed.manager.ui.components.RepositoryModuleIcon
import org.lsposed.manager.ui.components.RemoteImage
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
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.CompactButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.compose.foundation.layout.size
import org.lsposed.manager.ui.components.WearOutlinedInfoCard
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
import org.lsposed.manager.data.RepoRelease
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.data.RepoAuthor
import org.lsposed.manager.ui.components.WearConfirmDialog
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

private fun RepoModule.catalogAuthors(): List<RepoAuthor> =
    (authors + additionalAuthors).filter { it.name.isNotBlank() }
        .distinctBy { it.login.ifBlank { it.url.ifBlank { it.name } } }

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
            if (search != null) item("search", contentType = "action") {
                WearActionButton(spec, Icons.Rounded.Search, query, { navigate(search) }, colors = ButtonDefaults.filledTonalButtonColors())
            }
            if (search == null) item("repo-actions", contentType = "button-group") {
                WearIconButtonGroup(
                    spec = spec,
                    actions = listOf(
                        WearIconAction(
                            icon = Icons.Rounded.Search,
                            label = s(R.string.ui_search_repository),
                            onClick = { navigate(SearchInput(Destination("repository"), repositorySort = sort)) },
                            primary = true,
                        ),
                        WearIconAction(Icons.AutoMirrored.Rounded.Sort, s(R.string.ui_sort), { panel = "sort" }),
                        WearIconAction(Icons.Rounded.Download, s(R.string.ui_downloads), { navigate(DownloadsRoute) }),
                    ),
                )
            }
            if (failure != null) item("retry", contentType = "retry") {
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
            LazySegmentedColumn(modules, { it.packageName }, contentType = { "repo-module" }) { module ->
                val local = installed[module.packageName]
                WearSettingsJumpPageWidget(
                    spec, module.name, { navigate(Destination("repo_detail", module.packageName)) },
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

@Composable
internal fun RepositoryDetailScreen(destination: Destination, state: ManagerState, actions: ManagerActions, services: UiServices, navigate: (NavKey) -> Unit = {}) {
    val s = uiStrings()
    val detail = state.repositoryDetails[destination.packageName]
    val module = detail?.module ?: state.repository.firstOrNull { it.packageName == destination.packageName }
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
        module.takeIf { section == RepositorySection.README }, listState, services.openLink,
    )
    val channel = state.repositoryNetwork.channel
    val latest = remember(module, channel) { module?.downloadRelease(channel) }
    val version = latest?.name?.ifBlank { latest.tag } ?: module?.let { it.latestReleases[channel] ?: it.latestRelease }.orEmpty()
    var pending by remember(module, section) { mutableStateOf<Pair<RepoRelease, RepoAsset>?>(null) }
    fun requestDownload(release: RepoRelease, asset: RepoAsset) {
        val existing = state.downloads.firstOrNull { it.matches(asset) }
        if (existing != null) {
            navigate(DownloadRoute(existing.id))
            return
        }
        pending = release to asset
    }
    if (module != null) pending?.let { (release, asset) ->
        WearConfirmDialog(
            title = s(R.string.ui_download),
            subject = release.name.ifBlank { release.tag },
            message = listOf(asset.name, readableBytes(asset.size)).filter(String::isNotEmpty).joinToString("\n"),
            onDismissRequest = { pending = null },
            onConfirm = { navigate(DownloadRoute(actions.downloadAsset(module, release, asset))) },
        )
    }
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
                        RepositoryModuleIcon(module.packageName, icons, 52.dp, module.iconUrl)
                        Text(
                            module.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        val authors = module.catalogAuthors()
                        if (authors.isNotEmpty()) Text(
                            authors.joinToString(", ", transform = RepoAuthor::name), Modifier.padding(top = 2.dp),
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
                WearIconAction(Icons.Rounded.Download, s(R.string.ui_download), {
                    if (latest != null) requestDownload(latest, latest.assets.first())
                }, enabled = latest != null, primary = true),
                module.source.takeIf(String::isNotBlank)?.let { url ->
                    WearIconAction(Icons.Rounded.Code, s(R.string.ui_source), { services.openLink(url) })
                },
                module.homepage.takeIf(String::isNotBlank)?.let { url ->
                    WearIconAction(Icons.AutoMirrored.Rounded.OpenInNew, s(R.string.ui_homepage), { services.openLink(url) })
                },
            )
            item { WearIconButtonGroup(spec, operations) }
            val current = state.downloads.firstOrNull { it.packageName == module.packageName }
            if (current != null) item("download") {
                WearSettingsJumpPageWidget(spec, current.asset.name, { navigate(DownloadRoute(current.id)) },
                    description = listOfNotNull(current.version, current.summary(s), current.error).joinToString(" · "))
            }
            item { WearSectionHeader(spec, s(R.string.ui_repo_data)) }
            LazySegmentedColumn(RepositorySection.entries, { it.page }) { option ->
                WearSettingsJumpPageWidget(spec, s(option.label),
                    { navigate(destination.copy(page = option.page)) },
                    icon = option.icon, description = s(option.summary))
            }
            val authors = module.catalogAuthors()
            if (authors.isNotEmpty()) item {
                WearSectionHeader(spec, s(R.string.ui_repo_authors))
            }
            LazySegmentedColumn(authors, { "${it.name}:${it.url}" }) { author ->
                val colors = ButtonDefaults.filledTonalButtonColors()
                WearSettingsJumpPageWidget(
                    spec,
                    author.name,
                    { if (author.url.isNotBlank()) services.openLink(author.url) },
                    icon = if (author.avatarUrl.isBlank()) Icons.Rounded.Person else null,
                    iconContent = author.avatarUrl.takeIf(String::isNotBlank)?.let { url ->
                        { RemoteImage(url, author.name, ButtonDefaults.IconSize, circle = true, fallbackIcon = Icons.Rounded.Person) }
                    },
                    description = author.login.takeIf(String::isNotBlank)?.let { "@$it" }
                        ?: s(R.string.wear_author_summary),
                    enabled = author.url.isNotBlank(),
                    colors = colors.copy(
                        disabledContainerColor = colors.containerColor,
                        disabledContentColor = colors.contentColor,
                        disabledSecondaryContentColor = colors.secondaryContentColor,
                        disabledIconColor = colors.iconColor,
                    ),
                )
            }
        }
        when (section) {
            RepositorySection.VERSIONS -> {
                if (module.releases.isEmpty()) item { WearEmptyState(spec, Icons.Rounded.Tag, s(R.string.ui_no_releases)) }
                module.releases.forEach { release ->
                    val key = "${release.channel}:${release.tag}"
                    val isExpanded = key in expanded
                    item(key = "release:$key") { WearSectionHeader(spec, release.name.ifBlank { release.tag }) }
                    item(key = "release_info:$key") {
                        TitleCard(
                            title = { Text(release.name.ifBlank { release.tag }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            time = release.publishedAt.takeIf(String::isNotBlank)?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                            subtitle = {
                                Text(
                                    listOfNotNull(
                                        s(R.string.ui_release_channel, s.channelLabel(release.channel)),
                                        s(R.string.ui_prerelease).takeIf { release.prerelease },
                                    ).joinToString(" · "),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                        ) {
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
                        CompactButton(
                            onClick = { expanded = if (isExpanded) expanded - key else expanded + key },
                            colors = if (isExpanded) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.outlinedButtonColors(),
                            border = if (isExpanded) null else ButtonDefaults.outlinedButtonBorder(enabled = true),
                            modifier = Modifier
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(CompactButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            icon = {
                                Icon(
                                    Icons.Filled.Description,
                                    contentDescription = null,
                                    modifier = Modifier.size(CompactButtonDefaults.ExtraSmallIconSize),
                                )
                            },
                            label = {
                                Text(
                                    s(if (isExpanded) R.string.ui_collapse_release_notes else R.string.ui_release_notes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                    if (release.assets.isEmpty()) item(key = "no_assets:$key") {
                        WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_assets))
                    }
                    release.assets.forEachIndexed { index, asset ->
                        item(key = "asset:$key:$index") {
                            val task = state.downloads.firstOrNull { it.matches(asset) }
                            WearActionButton(spec, Icons.Rounded.Download, asset.name,
                                { requestDownload(release, asset) }, secondaryText = task?.summary(s) ?: readableBytes(asset.size))
                        }
                    }
                }
            }
            RepositorySection.README -> document(spec)
            null -> Unit
            RepositorySection.INFORMATION -> {
                item(key = "information") {
                    WearOutlinedInfoCard(spec) {
                        Text(module.packageName, style = MaterialTheme.typography.titleSmall)
                        module.displaySummary(local)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (version.isNotBlank()) Text(version, style = MaterialTheme.typography.labelSmall)
                        val authors = module.catalogAuthors()
                        if (authors.isNotEmpty()) Text(authors.joinToString(", ", transform = RepoAuthor::name), style = MaterialTheme.typography.bodySmall)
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
