package org.lsposed.manager.data

import android.content.Intent
import android.net.Uri
import java.time.Instant

data class AppKey(val packageName: String, val userId: Int)

data class WearUser(val id: Int, val name: String)

data class FrameworkStatus(
    val versionName: String = "",
    val versionCode: Int = 0,
    val apiVersion: Int = 0,
    val systemServerActive: Boolean = false,
    val dex2oatCompatibility: Int = -1,
    val enabledModuleCount: Int = 0,
    val hyperOsRuntimeStatus: Int = 0,
    val safeMode: Boolean = false,
    val apiProtectionConfigured: Boolean = false,
    val apiProtectionRunning: Boolean = false,
    val supported: Boolean = false,
    val systemPropertiesIncorrect: Boolean = false,
)

data class ModuleEntry(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val userId: Int,
    val enabled: Boolean,
    val legacy: Boolean,
    val description: String = "",
    val minApi: Int = 0,
    val targetApi: Int = 0,
    val recommendedScope: Set<String> = emptySet(),
    val scope: Set<AppKey> = emptySet(),
    val apkPath: String = "",
    val availableUsers: Set<Int> = emptySet(),
    val staticScope: Boolean = false,
    val autoHotReload: Boolean = false,
    val readableLegacyPreferences: Boolean = false,
    val applicationInfo: android.content.pm.ApplicationInfo? = null,
    val launchable: Boolean = false,
) {
    val key: AppKey get() = AppKey(packageName, userId)
}

data class TargetApp(
    val key: AppKey,
    val label: String,
    val versionName: String = "",
    val system: Boolean = false,
    val module: Boolean = false,
    val applicationInfo: android.content.pm.ApplicationInfo? = null,
    val installedAt: Long = 0,
    val updatedAt: Long = 0,
    val launchable: Boolean = false,
    val versionCode: Long = 0,
)

enum class SettingKey {
    VERBOSE_LOG, STATUS_NOTIFICATION, API_CALL_PROTECTION,
    HOOK_DEBUG, LOG_TO_DAEMON, DEVELOPER_MODE, DISABLE_SAFE_MODE,
}

data class FrameworkSettings(
    val values: Map<SettingKey, Boolean> = emptyMap(),
) {
    operator fun get(key: SettingKey): Boolean = values[key] ?: false
}

@kotlinx.serialization.Serializable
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

data class ManagerState(
    val loading: Boolean = false,
    val busy: Boolean = false,
    val connected: Boolean = false,
    val status: FrameworkStatus? = null,
    val modules: List<ModuleEntry> = emptyList(),
    val apps: List<TargetApp> = emptyList(),
    val users: List<WearUser> = emptyList(),
    val settings: FrameworkSettings = FrameworkSettings(),
    val forceLauncherIcons: Boolean = true,
    val logText: String = "",
    val logVerbose: Boolean = false,
    val logLoading: Boolean = false,
    val logLoaded: Boolean = false,
    val logFailure: String? = null,
    val repository: List<RepoModule> = emptyList(),
    val repositoryLoading: Boolean = false,
    val repositoryFailure: String? = null,
    val repositoryLoaded: Boolean = false,
    val downloads: List<DownloadState> = emptyList(),
    val repositoryNetwork: RepositoryNetworkSettings = RepositoryNetworkSettings(),
    val repositoryDetails: Map<String, RepoDetailState> = emptyMap(),
    val inlineHookExclusions: Set<String> = emptySet(),
    val message: String? = null,
    val error: String? = null,
) {
    val frameworkAvailable: Boolean get() = connected && status?.supported == true
    val canManage: Boolean get() = frameworkAvailable && !busy

    internal fun withRepositoryIndex(modules: List<RepoModule>) = copy(
        repository = modules,
        repositoryLoaded = true,
        repositoryDetails = if (repositoryFailure == null || modules != repository) emptyMap() else repositoryDetails,
    )

    internal fun finishRepoDetail(packageName: String, request: RepoDetailState, result: RepoDetailState): ManagerState {
        // An index refresh can replace an in-flight request with an identical looking one.
        if (repositoryDetails[packageName] !== request) return this
        return copy(repositoryDetails = repositoryDetails + (packageName to result))
    }
}

sealed interface ManagerEffect {
    data class Feedback(val message: String) : ManagerEffect
    data class Launch(val intent: Intent) : ManagerEffect
    data class ExportDocument(val suggestedName: String, val mimeType: String) : ManagerEffect
}
