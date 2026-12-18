package org.lsposed.manager.data

import android.net.Uri

enum class PackageAction { LAUNCH, SETTINGS, FORCE_STOP, COMPILE, UNINSTALL }

interface ManagerActions {
    fun refresh()
    fun dismissMessage()
    fun setModuleEnabled(module: ModuleEntry, enabled: Boolean)
    fun saveScope(module: ModuleEntry, scope: Set<AppKey>)
    fun setSetting(key: SettingKey, enabled: Boolean)
    fun setHiddenIcon(hidden: Boolean)
    fun refreshLogs(verbose: Boolean)
    fun clearLogs(verbose: Boolean)
    fun shareLogs()
    fun sendBugReport(description: String)
    fun saveExport(uri: Uri)
    fun exportBackup(uri: Uri, module: ModuleEntry? = null)
    fun restoreBackup(uri: Uri, module: ModuleEntry? = null)
    fun refreshRepository(forceRefresh: Boolean = true)
    fun setRepositoryNetwork(settings: RepositoryNetworkSettings)
    fun loadRepoModule(packageName: String)
    fun downloadAsset(module: RepoModule, release: RepoRelease, asset: RepoAsset): String
    fun cancelDownload(id: String)
    fun retryDownload(id: String)
    fun exportDownload(id: String)
    fun packageAction(app: AppKey, action: PackageAction)
    fun installForUser(module: ModuleEntry, userId: Int)
    fun installForUser(app: AppKey, userId: Int)
    fun setInlineHooksDisabled(packageName: String, disabled: Boolean)
    fun resetScopeRequestBlock(module: ModuleEntry)
    fun disableAllModules()
    fun dumpHookDebugInfo()
}
