package org.lsposed.manager.data.framework

import android.content.Context
import android.content.pm.ApplicationInfo
import org.lsposed.manager.R
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.TargetApp
import org.lsposed.manager.data.model.WearUser
import org.lsposed.manager.protocol.ManagerClient

internal data class FrameworkSnapshot(
    val modules: List<ModuleEntry>,
    val apps: List<TargetApp>,
    val users: List<WearUser>,
)

internal class FrameworkRepository(private val context: Context, private val client: ManagerClient) {
    fun snapshot(): FrameworkSnapshot {
        val users = client.users()
        val launchable = users.associate { it.id to client.launchablePackages(it.id) }
        val enabled = client.enabledModules()
        val records = client.modules()
        val modulePackages = records.map { it.packageName }.toSet()
        val packages = client.packages()
        // LSPosed represents the framework row with a cloned android PackageInfo. Keep the
        // real framework icon metadata while using the stable scope key "system" in the UI.
        val frameworkInfo = packages.firstOrNull { it.packageName == "android" }?.applicationInfo?.let {
            ApplicationInfo(it).apply { packageName = "system" }
        }
        val packageIndex = packages.associateBy { info ->
            AppKey(info.packageName, (info.applicationInfo?.uid ?: 0) / 100_000)
        }
        val modules = records.flatMap { record ->
            val scope = client.scope(record.packageName)
            record.installedUsers.map { user ->
                val key = AppKey(record.packageName, user)
                val info = packageIndex[key] ?: record.packageInfo ?: client.packageInfo(key)
                val appInfo = info?.applicationInfo
                val metadata = appInfo?.let { ModuleMetadata.read(context, it, record.legacy) }
                ModuleEntry(
                    packageName = record.packageName,
                    label = appInfo?.let(::label) ?: record.packageName,
                    versionName = info?.versionName.orEmpty(), versionCode = info?.longVersionCode ?: 0,
                    userId = user, enabled = key in enabled, legacy = record.legacy,
                    description = metadata?.description.orEmpty(), minApi = record.minimumApi, targetApi = record.targetApi,
                    recommendedScope = record.recommendedScope.ifEmpty { metadata?.recommendedScope.orEmpty() },
                    scope = scope, apkPath = record.apkPath, availableUsers = record.installedUsers,
                    staticScope = record.staticScope, autoHotReload = record.autoHotReload,
                    readableLegacyPreferences = record.readableLegacyPreferences, applicationInfo = appInfo,
                    launchable = record.packageName in launchable.getValue(user),
                )
            }
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        val apps = packages.map { info ->
            val app = info.applicationInfo
            TargetApp(
                AppKey(info.packageName, (app?.uid ?: 0) / 100_000),
                app?.let(::label) ?: info.packageName, info.versionName.orEmpty(),
                (app?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0,
                info.packageName in modulePackages, app, info.firstInstallTime, info.lastUpdateTime,
                launchable = info.packageName in launchable.getValue((app?.uid ?: 0) / 100_000),
                versionCode = info.longVersionCode,
            )
        }.filter { it.key.packageName != "android" }
            .plus(
                TargetApp(
                    AppKey("system", 0),
                    context.getString(R.string.ui_android_framework),
                    system = true,
                    applicationInfo = frameworkInfo,
                ),
            )
            .distinctBy { it.key }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        return FrameworkSnapshot(modules, apps, users)
    }

    private fun label(app: ApplicationInfo): String = runCatching { app.loadLabel(context.packageManager).toString() }.getOrDefault(app.packageName)
}
