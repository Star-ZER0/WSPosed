package org.lsposed.manager.ui.screens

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

import androidx.compose.foundation.rememberScrollState
import androidx.core.text.HtmlCompat
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.runtime.rememberCoroutineScope
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CardDefaults
import androidx.compose.material.icons.rounded.Share
import kotlinx.coroutines.launch
import org.lsposed.manager.ui.components.PackageIcon
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearEmptyState
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearIconButtonGroup
import org.lsposed.manager.ui.components.WearInfoCard
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearLoadFailureContent
import org.lsposed.manager.ui.components.WearScaledItem
import org.lsposed.manager.ui.components.WearSectionHeader
import org.lsposed.manager.ui.components.rememberWearDocument
import org.lsposed.manager.ui.components.wearDocument
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.ui.components.SegmentedColumn
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.WearPanel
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
import org.lsposed.manager.ui.components.WearListScope
import org.lsposed.manager.ui.components.WearListScreen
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

internal fun WearListScope.repositorySortChoices(s: UiStrings, sort: RepositorySort, onSelect: (RepositorySort) -> Unit) {
    RepositorySort.entries.forEach { option ->
        choice(s(option.label), sort == option) { onSelect(option) }
    }
}

@Composable
internal fun RepositoryScreen(state: ManagerState, actions: ManagerActions, navigate: (NavKey) -> Unit, search: SearchInput? = null) {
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
    val installed = remember(state.modules) { state.modules.associateBy { it.packageName } }
    LaunchedEffect(state.repositoryNetwork) {
        if (state.repository.isEmpty() && !state.repositoryLoading && state.repositoryFailure == null) {
            actions.refreshRepository(forceRefresh = false)
        }
    }
    val failed = state.repositoryFailure != null
    WearListScreen(
        s(if (search == null) R.string.ui_repository else R.string.ui_search_repository),
        onOpenPanel = if (search == null) ({ panel = "menu" }) else null,
        isLoading = state.repository.isEmpty() && (state.repositoryLoading || (!state.repositoryLoaded && !failed)),
        isRefreshing = state.repositoryLoading && state.repository.isNotEmpty(),
        onConfirm = if (failed) ({ actions.refreshRepository() }) else null,
        confirmLabel = s(R.string.ui_try_again),
        confirmIcon = Icons.Rounded.Refresh,
        confirmEnabled = !state.repositoryLoading,
    ) {
        if (search != null) action(query, Icons.Rounded.Search) { navigate(search) }
        if (failed) {
            if (state.repository.isEmpty()) failureState(repositoryFailureReason(state.repositoryFailure, s), s(R.string.ui_repo_failed))
            if (state.repository.isNotEmpty()) note(repositoryFailureReason(state.repositoryFailure, s))
        }
        if (modules.isEmpty() && state.repositoryLoaded && !state.repositoryLoading && !failed) {
            if (query.isBlank()) {
                emptyState(Icons.Rounded.Cloud, s(R.string.ui_repository_empty), s(R.string.ui_repository_empty_help))
            } else {
                emptyState(Icons.Rounded.SearchOff, s(R.string.ui_no_results))
            }
        }
        segmented(modules) { module ->
            val local = installed[module.packageName]
            repositoryModule(
                key = module.packageName, label = module.name, enabled = local?.enabled == true,
                description = module.displaySummary(local),
            ) { navigate(Destination("repo_detail", module.packageName)) }
        }
    }
    val page = panel.ifEmpty { "menu" }
    WearPanel(
        panel.isNotEmpty(), { panel = "" }, page,
        onParent = if (page == "menu") null else ({ panel = "menu" }),
        initialAnchorItemIndex = when (page) {
            "menu" -> 3
            "sort" -> RepositorySort.entries.lastIndex
            else -> 0
        },
    ) { close ->
        when (page) {
            "menu" -> segmented(listOf(
                Triple(R.string.ui_search_repository, Icons.Filled.Search, "search"),
                Triple(R.string.ui_sort, Icons.Filled.FilterList, "sort"),
                Triple(R.string.ui_downloads, Icons.Filled.Download, "downloads"),
                Triple(R.string.ui_refresh, Icons.Rounded.Refresh, "refresh"),
            )) { (label, icon, target) ->
                action(s(label), icon, enabled = target != "refresh" || !state.repositoryLoading) {
                    if (target == "search") return@action close {
                        navigate(SearchInput(Destination("repository"), repositorySort = sort))
                    }
                    if (target == "refresh") return@action close { actions.refreshRepository() }
                    if (target == "downloads") return@action close { navigate(DownloadsRoute) }
                    panel = target
                }
            }
            "sort" -> repositorySortChoices(s, sort) { sort = it }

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
    val readmeState = rememberTransformingLazyColumnState()
    val listState = readmeState
    val document = rememberWearDocument(module)
    val horizontal = rememberScrollState()
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val failure = detail?.failure
    val loading = detail == null || detail.loading
    val channel = state.repositoryNetwork.channel
    val version = module?.let { it.latestReleases[channel] ?: it.latestRelease }.orEmpty()
    val local = state.modules.lastOrNull { it.packageName == destination.packageName }
    WearList(
        pageTitle = section?.let { s(it.label) } ?: if (module == null) s(R.string.ui_repository) else null,
        isLoading = loading && module == null,
        isRefreshing = loading && module != null,
        listState = listState,
        backToTop = true,
        onConfirm = if (failure != null) reload else null,
        confirmIcon = Icons.Rounded.Refresh,
        confirmLabel = s(R.string.ui_try_again),
        confirmEnabled = !loading,
    ) { spec ->
        if (module == null) {
            if (failure != null) item { WearLoadFailureContent(spec, repositoryFailureReason(failure, s), s(R.string.ui_repo_failed)) }
            return@WearList
        }
        if (section == null) {
            item(key = "identity") {
                WearScaledItem(spec, Modifier.fillMaxWidth().minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        PackageIcon(module.packageName, local?.applicationInfo, size = 52.dp, catalog = true)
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
            SegmentedColumn(RepositorySection.entries, { it.page }) { option ->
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
            RepositorySection.README -> wearDocument(spec, document, horizontal) { link ->
                if (!link.startsWith("#")) {
                    services.openLink(link)
                    return@wearDocument
                }
                val anchor = android.net.Uri.decode(link.drop(1))
                val index = document.orEmpty().indexOfFirst { anchor in it.anchors }
                if (index >= 0) scope.launch {
                    if (reduceMotion) readmeState.scrollToItem(index + 1) else readmeState.animateScrollToItem(index + 1)
                }
            }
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
            WearScaledItem(spec) { Text(repositoryFailureReason(failure, s), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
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
    val status = Regex("HTTP ([0-9]{3})").find(failure.orEmpty())?.groupValues?.get(1)
    return status?.let { strings(R.string.ui_repo_http_status, it) } ?: strings(R.string.ui_repository_error)
}
