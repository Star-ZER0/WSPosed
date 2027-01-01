package org.lsposed.manager.ui.viewmodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadRepository
import org.lsposed.manager.data.io.managerMessage
import org.lsposed.manager.data.io.managerString
import org.lsposed.manager.data.model.RepoAsset
import org.lsposed.manager.data.model.RepoDetailState
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.model.RepoRelease
import org.lsposed.manager.data.model.RepositoryNetworkSettings

internal class RepositoryCoordinator(
    private val runner: ManagerOperationRunner,
    private val downloads: DownloadRepository,
    private val exporter: ExportCoordinator,
) {
    private val repository = downloads.repository
    private val networkMutex = Mutex()

    fun refreshRepository(forceRefresh: Boolean) {
        runner.scope.launch(Dispatchers.IO) {
            if (!networkMutex.tryLock()) return@launch
            runner.state.update { it.copy(repositoryLoading = true, repositoryFailure = null) }
            try {
                val modules = repository.modules(forceRefresh) { error ->
                    runner.state.update { it.copy(repositoryFailure = error.managerMessage(runner.context)) }
                }
                runner.state.update { it.withRepositoryIndex(modules) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                runner.state.update {
                    it.copy(repositoryFailure = error.managerMessage(runner.context) ?: runner.context.managerString(R.string.ui_repo_failed))
                }
            } finally {
                runner.state.update { it.copy(repositoryLoading = false) }
                networkMutex.unlock()
            }
        }
    }

    fun setRepositoryNetwork(settings: RepositoryNetworkSettings) {
        repository.updateNetworkSettings(settings)
        runner.state.update { it.copy(repositoryNetwork = settings, repositoryFailure = null) }
    }

    fun loadRepoModule(packageName: String) {
        val request = RepoDetailState(loading = true)
        runner.state.update { state ->
            if (state.repositoryDetails[packageName]?.loading == true) {
                state
            } else {
                state.copy(repositoryDetails = state.repositoryDetails + (packageName to request))
            }
        }
        if (runner.state.value.repositoryDetails[packageName] !== request) return
        runner.scope.launch(Dispatchers.IO) {
            val result = try {
                var failure: String? = null
                val module = repository.details(packageName, forceRefresh = true) { error ->
                    failure = error.managerMessage(runner.context) ?: runner.context.managerString(R.string.ui_repo_failed)
                }
                RepoDetailState(module = module, failure = failure)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                RepoDetailState(failure = error.managerMessage(runner.context) ?: runner.context.managerString(R.string.ui_repo_failed))
            }
            runner.state.update { it.finishRepoDetail(packageName, request, result) }
        }
    }

    fun downloadAsset(module: RepoModule, release: RepoRelease, asset: RepoAsset): String = downloads.enqueue(module, release, asset)

    fun cancelDownload(id: String) = downloads.cancel(id)

    fun removeDownload(id: String) = downloads.remove(id)

    fun clearDownloads() = downloads.clear()

    fun retryDownload(id: String) = downloads.retry(id)

    fun exportDownload(id: String) = exporter.exportDownload(id)
}
