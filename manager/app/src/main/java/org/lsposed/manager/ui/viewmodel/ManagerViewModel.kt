package org.lsposed.manager.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadRepository
import org.lsposed.manager.data.io.managerMessage
import org.lsposed.manager.data.io.managerString
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.FrameworkSettings
import org.lsposed.manager.data.model.ManagerEffect
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.PackageAction
import org.lsposed.manager.data.model.RepoAsset
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.model.RepoRelease
import org.lsposed.manager.data.model.RepositoryNetworkSettings
import org.lsposed.manager.data.model.SettingKey
import org.lsposed.manager.protocol.ManagerClient
import org.lsposed.manager.protocol.ManagerConnection

class ManagerViewModel(application: Application) :
    AndroidViewModel(application),
    ManagerActions {
    private val mutableState = MutableStateFlow(ManagerState(loading = ManagerConnection.binder.value != null))
    val state = mutableState.asStateFlow()
    private val effectChannel = Channel<ManagerEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()

    private val downloads = DownloadRepository.get(application)
    private val runner = ManagerOperationRunner(application, viewModelScope, mutableState, effectChannel)
    private val exporter = ExportCoordinator(runner, downloads)
    private val framework = FrameworkCoordinator(runner)
    private val logs = LogCoordinator(runner, exporter)
    private val repository = RepositoryCoordinator(runner, downloads, exporter)

    init {
        viewModelScope.coroutineContext.job.invokeOnCompletion { exporter.clearPendingExport() }
        viewModelScope.launch {
            downloads.downloads.collect { tasks -> mutableState.update { it.copy(downloads = tasks) } }
        }
        mutableState.update { it.copy(repositoryNetwork = downloads.repository.networkSettings()) }
        viewModelScope.launch {
            ManagerConnection.changes.conflate().collect { runner.operateNow(showBusy = false) { runner.reload() } }
        }
        viewModelScope.launch {
            ManagerConnection.binder.collectLatest { binder ->
                runner.withOperationLock {
                    runner.client?.close()
                    runner.client = binder?.let { ManagerClient(it) }
                    if (runner.client == null) {
                        mutableState.update {
                            it.copy(
                                loading = false, busy = false, connected = false, status = null, logText = "", logVerbose = false,
                                logLoading = false, logLoaded = false, logFailure = null,
                                modules = emptyList(), apps = emptyList(), users = emptyList(),
                                settings = FrameworkSettings(), inlineHookExclusions = emptySet(),
                            )
                        }
                    } else {
                        mutableState.update { it.copy(connected = true, loading = true, status = null, error = null) }
                        try {
                            runner.reload()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            val message = error.managerMessage(application) ?: application.managerString(R.string.ui_read_framework)
                            mutableState.update { it.copy(loading = false, error = message) }
                            effectChannel.send(ManagerEffect.Feedback(message))
                        }
                    }
                }
            }
        }
    }

    override fun dismissMessage() = mutableState.update { it.copy(message = null, error = null) }

    override fun refresh() = runner.operation(showBusy = false) { runner.reload() }

    fun onForegroundChanged(active: Boolean) = runner.operation(showBusy = false) {
        runner.foreground = active
        val current = runner.client ?: return@operation
        if (active && mutableState.value.status?.supported != false) {
            runner.reload()
        } else {
            current.close()
        }
    }

    fun cancelExport() = exporter.cancelExport()

    override fun setModuleEnabled(module: ModuleEntry, enabled: Boolean) = framework.setModuleEnabled(module, enabled)
    override fun saveScope(module: ModuleEntry, scope: Set<AppKey>) = framework.saveScope(module, scope)
    override fun setSetting(key: SettingKey, enabled: Boolean) = framework.setSetting(key, enabled)
    override fun setHiddenIcon(hidden: Boolean) = framework.setHiddenIcon(hidden)
    override fun exportBackup(uri: Uri, module: ModuleEntry?) = framework.exportBackup(uri, module)
    override fun restoreBackup(uri: Uri, module: ModuleEntry?) = framework.restoreBackup(uri, module)
    override fun packageAction(app: AppKey, action: PackageAction) = framework.packageAction(app, action)
    override fun installForUser(module: ModuleEntry, userId: Int) = framework.installForUser(module.key, userId)
    override fun installForUser(app: AppKey, userId: Int) = framework.installForUser(app, userId)
    override fun setInlineHooksDisabled(packageName: String, disabled: Boolean) = framework.setInlineHooksDisabled(packageName, disabled)
    override fun resetScopeRequestBlock(module: ModuleEntry) = framework.resetScopeRequestBlock(module)
    override fun disableAllModules() = framework.disableAllModules()

    override fun refreshLogs(verbose: Boolean) = logs.refreshLogs(verbose)
    override fun clearLogs(verbose: Boolean) = logs.clearLogs(verbose)
    override fun shareLogs() = logs.shareLogs()
    override fun sendBugReport(description: String) = logs.sendBugReport(description)
    override fun dumpHookDebugInfo() = logs.dumpHookDebugInfo()

    override fun saveExport(uri: Uri) = exporter.saveExport(uri)

    override fun refreshRepository(forceRefresh: Boolean) = repository.refreshRepository(forceRefresh)
    override fun setRepositoryNetwork(settings: RepositoryNetworkSettings) = repository.setRepositoryNetwork(settings)
    override fun loadRepoModule(packageName: String) = repository.loadRepoModule(packageName)
    override fun downloadAsset(module: RepoModule, release: RepoRelease, asset: RepoAsset) = repository.downloadAsset(module, release, asset)
    override fun cancelDownload(id: String) = repository.cancelDownload(id)
    override fun removeDownload(id: String) = repository.removeDownload(id)
    override fun clearDownloads() = repository.clearDownloads()
    override fun retryDownload(id: String) = repository.retryDownload(id)
    override fun exportDownload(id: String) = repository.exportDownload(id)

    override fun onCleared() {
        runner.client?.close()
        framework.close()
        effectChannel.close()
    }
}
