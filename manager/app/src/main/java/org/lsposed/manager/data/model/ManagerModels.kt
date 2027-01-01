package org.lsposed.manager.data.model

import android.content.Intent
import org.lsposed.manager.data.download.DownloadState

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
