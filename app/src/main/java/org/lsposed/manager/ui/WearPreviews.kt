package org.lsposed.manager.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.data.PackageAction
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.data.RepoModule
import org.lsposed.manager.data.RepoRelease
import org.lsposed.manager.data.RepositoryNetworkSettings
import org.lsposed.manager.data.SettingKey
import org.lsposed.manager.ui.screens.DashboardScreen
import org.lsposed.manager.ui.screens.SettingsScreen
import org.lsposed.manager.ui.screens.ThemeScreen
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.WearManagerTheme

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun OfflineDashboardPreview() {
    WearManagerTheme {
        AppScaffold { DashboardScreen(ManagerState(), PreviewActions, null) {} }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun SettingsPreview() {
    WearManagerTheme {
        AppScaffold { SettingsScreen(UiAppearance(), ManagerState()) {} }
    }
}

@WearPreviewDevices
@Composable
private fun ThemePreview() {
    WearManagerTheme {
        AppScaffold { ThemeScreen(UiAppearance(), back = {}, onAppearance = {}) }
    }
}

/** Only the real disconnected state is previewed; no simulated framework state ships in the app. */
private object PreviewActions : ManagerActions {
    override fun refresh() = Unit
    override fun dismissMessage() = Unit
    override fun setModuleEnabled(module: ModuleEntry, enabled: Boolean) = Unit
    override fun saveScope(module: ModuleEntry, scope: Set<AppKey>) = Unit
    override fun setSetting(key: SettingKey, enabled: Boolean) = Unit
    override fun setHiddenIcon(hidden: Boolean) = Unit
    override fun refreshLogs(verbose: Boolean) = Unit
    override fun clearLogs(verbose: Boolean) = Unit
    override fun shareLogs() = Unit
    override fun sendBugReport(description: String) = Unit
    override fun exportBackup(uri: Uri, module: ModuleEntry?) = Unit
    override fun restoreBackup(uri: Uri, module: ModuleEntry?) = Unit
    override fun refreshRepository(forceRefresh: Boolean) = Unit
    override fun setRepositoryNetwork(settings: RepositoryNetworkSettings) = Unit
    override fun loadRepoModule(packageName: String) = Unit
    override fun downloadAsset(module: RepoModule, release: RepoRelease, asset: RepoAsset) = ""
    override fun cancelDownload(id: String) = Unit
    override fun retryDownload(id: String) = Unit
    override fun exportDownload(id: String) = Unit
    override fun packageAction(app: AppKey, action: PackageAction) = Unit
    override fun installForUser(module: ModuleEntry, userId: Int) = Unit
    override fun installForUser(app: AppKey, userId: Int) = Unit
    override fun setInlineHooksDisabled(packageName: String, disabled: Boolean) = Unit
    override fun resetScopeRequestBlock(module: ModuleEntry) = Unit
    override fun disableAllModules() = Unit
    override fun dumpHookDebugInfo() = Unit
    override fun saveExport(uri: Uri) = Unit
}
