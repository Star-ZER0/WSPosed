package org.lsposed.manager.data.model

import java.time.Instant
import kotlinx.serialization.Serializable

@Serializable
data class RepoAsset(val name: String, val url: String, val size: Long = 0, val sha256: String? = null)

data class RepoRelease(
    val name: String,
    val tag: String,
    val description: String = "",
    val prerelease: Boolean = false,
    val publishedAt: String = "",
    val assets: List<RepoAsset> = emptyList(),
    val channel: String = if (prerelease) "beta" else "stable",
)

data class RepoAuthor(
    val name: String,
    val login: String = "",
    val url: String = "",
    val avatarUrl: String = "",
)

data class RepoModule(
    val packageName: String,
    val name: String,
    val description: String = "",
    val homepage: String = "",
    val latestRelease: String = "",
    val latestReleases: Map<String, String> = emptyMap(),
    val releases: List<RepoRelease> = emptyList(),
    val readme: String = "",
    val readmeHtml: Boolean = false,
    val readmeUrl: String = "",
    val iconUrl: String = "",
    val stars: Int = 0,
    val authors: List<RepoAuthor> = emptyList(),
    val additionalAuthors: List<RepoAuthor> = emptyList(),
    val source: String = "",
    val latestReleaseTime: Instant? = null,
    val latestBetaReleaseTime: Instant? = null,
    val latestSnapshotReleaseTime: Instant? = null,
) {
    fun releaseTime(channel: String): Instant? = when (channel) {
        "nightly" -> latestSnapshotReleaseTime ?: latestBetaReleaseTime ?: latestReleaseTime
        "beta" -> latestBetaReleaseTime ?: latestReleaseTime
        else -> latestReleaseTime
    }
}

enum class RepositoryCdn { AUTO, PRIMARY, BACKUP }

data class RepositoryNetworkSettings(
    val cdn: RepositoryCdn = RepositoryCdn.PRIMARY,
    val dnsOverHttps: Boolean = false,
    val channel: String = "stable",
)

data class RepoDetailState(
    val module: RepoModule? = null,
    val loading: Boolean = false,
    val failure: String? = null,
)
