package org.lsposed.manager.ui.screen.repository

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.RepoAsset
import org.lsposed.manager.data.model.RepoAuthor
import org.lsposed.manager.data.model.RepoRelease
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.RemoteImage
import org.lsposed.manager.ui.component.RepositoryModuleIcon
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearConfirmDialog
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearIconAction
import org.lsposed.manager.ui.component.WearIconButtonGroup
import org.lsposed.manager.ui.component.WearInfoCard
import org.lsposed.manager.ui.component.WearItemSpacing
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearScaledItem
import org.lsposed.manager.ui.component.WearSectionHeader
import org.lsposed.manager.ui.component.readableBytes
import org.lsposed.manager.ui.component.rememberCatalogApps
import org.lsposed.manager.ui.component.rememberWearDocumentContent
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.settings.WearRetryButton
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.screen.download.summary
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun RepositoryDetailScreen(
    destination: WearRoute.RepositoryDetail,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (NavKey) -> Unit = {},
) {
    val s = uiStrings()
    val detail = state.repositoryDetails[destination.packageName]
    val module = detail?.module ?: state.repository.firstOrNull { it.packageName == destination.packageName }
    val reload = { actions.loadRepoModule(destination.packageName) }
    LaunchedEffect(destination.packageName) {
        if (detail == null) reload()
    }
    val section = RepositorySection.entries.firstOrNull { it.page == destination.section }
    var expanded by rememberSaveable(destination.packageName) { mutableStateOf(emptyList<String>()) }
    val failure = detail?.failure
    val loading = detail == null || detail.loading
    val listState = rememberTransformingLazyColumnState()
    val document = rememberWearDocumentContent(
        module.takeIf { section == RepositorySection.README },
        listState,
        services.openLink,
    )
    val channel = state.repositoryNetwork.channel
    val latest = remember(module, channel) { module?.downloadRelease(channel) }
    val version = latest?.name?.ifBlank { latest.tag } ?: module?.let { it.latestReleases[channel] ?: it.latestRelease }.orEmpty()
    var pending by remember(module, section) { mutableStateOf<Pair<RepoRelease, RepoAsset>?>(null) }
    fun requestDownload(release: RepoRelease, asset: RepoAsset) {
        val existing = state.downloads.firstOrNull { it.matches(asset) }
        if (existing != null) {
            navigate(WearRoute.DownloadDetail(existing.id))
            return
        }
        pending = release to asset
    }
    if (module != null) {
        pending?.let { (release, asset) ->
            WearConfirmDialog(
                title = s(R.string.ui_download),
                subject = release.name.ifBlank { release.tag },
                message = listOf(asset.name, readableBytes(asset.size)).filter(String::isNotEmpty).joinToString("\n"),
                onDismissRequest = { pending = null },
                onConfirm = { navigate(WearRoute.DownloadDetail(actions.downloadAsset(module, release, asset))) },
            )
        }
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
                            module.name,
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val authors = module.catalogAuthors()
                        if (authors.isNotEmpty()) {
                            Text(
                                authors.joinToString(", ", transform = RepoAuthor::name),
                                Modifier.padding(top = 2.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (version.isNotBlank()) {
                            Text(
                                version,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
            if (current != null) {
                item("download") {
                    WearSettingsJumpPageWidget(
                        spec,
                        current.asset.name,
                        { navigate(WearRoute.DownloadDetail(current.id)) },
                        description = listOf(current.version, current.summary(s)).filter(String::isNotBlank).joinToString(" · "),
                    )
                }
            }
            item { WearSectionHeader(spec, s(R.string.ui_repo_data)) }
            LazySegmentedColumn(RepositorySection.entries, { it.page.name }) { option ->
                WearSettingsJumpPageWidget(
                    spec,
                    s(option.label),
                    { navigate(destination.copy(section = option.page)) },
                    icon = option.icon,
                    description = s(option.summary),
                )
            }
            val authors = module.catalogAuthors()
            if (authors.isNotEmpty()) {
                item {
                    WearSectionHeader(spec, s(R.string.ui_repo_authors))
                }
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
                        WearInfoCard(spec) {
                            if (release.publishedAt.isNotBlank()) Text(release.publishedAt, style = MaterialTheme.typography.labelSmall)
                            Text(s(R.string.ui_release_channel, s.channelLabel(release.channel)), style = MaterialTheme.typography.labelSmall)
                            if (release.prerelease) Text(s(R.string.ui_prerelease), style = MaterialTheme.typography.labelSmall)
                            if (isExpanded && release.description.isNotBlank()) {
                                val description = remember(release.description) {
                                    if (release.description.trimStart().startsWith("<")) {
                                        HtmlCompat.fromHtml(release.description, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
                                    } else {
                                        release.description
                                            .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "")
                                            .replace(Regex("\\[([^]]+)]\\(([^)]+)\\)"), "$1 ($2)")
                                            .replace(Regex("(?m)^#{1,6}\\s+"), "")
                                            .replace("**", "").replace("```", "")
                                    }
                                }
                                Text(description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (release.description.isNotBlank()) {
                        item(key = "release_expand:$key") {
                            WearActionButton(
                                spec,
                                Icons.Filled.Description,
                                s(if (isExpanded) R.string.ui_collapse_release_notes else R.string.ui_release_notes),
                                { expanded = if (isExpanded) expanded - key else expanded + key },
                            )
                        }
                    }
                    if (release.assets.isEmpty()) {
                        item(key = "no_assets:$key") {
                            WearEmptyState(spec, Icons.Rounded.Download, s(R.string.ui_no_assets))
                        }
                    }
                    release.assets.forEachIndexed { index, asset ->
                        item(key = "asset:$key:$index") {
                            val task = state.downloads.firstOrNull { it.matches(asset) }
                            WearActionButton(
                                spec,
                                Icons.Rounded.Download,
                                asset.name,
                                { requestDownload(release, asset) },
                                secondaryText = task?.summary(s) ?: readableBytes(asset.size),
                            )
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
                        val authors = module.catalogAuthors()
                        if (authors.isNotEmpty()) Text(authors.joinToString(", ", transform = RepoAuthor::name), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (module.homepage.isNotBlank()) {
                    item(key = "homepage") {
                        WearActionButton(spec, Icons.AutoMirrored.Rounded.OpenInNew, s(R.string.ui_homepage), { services.openLink(module.homepage) })
                    }
                }
                if (module.source.isNotBlank()) {
                    item(key = "source") {
                        WearActionButton(spec, Icons.Rounded.Code, s(R.string.ui_source), { services.openLink(module.source) })
                    }
                }
            }
        }
        if (failure != null) {
            item(key = "refresh_failure") {
                WearRetryButton(spec, s(R.string.ui_repo_failed), repositoryFailureReason(failure, s), !loading, reload)
            }
        }
    }
}
