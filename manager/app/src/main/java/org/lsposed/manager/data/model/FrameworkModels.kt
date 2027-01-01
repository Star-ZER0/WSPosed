package org.lsposed.manager.data.model

import android.content.pm.ApplicationInfo

data class AppKey(val packageName: String, val userId: Int)

data class WearUser(val id: Int, val name: String)

enum class PackageAction { LAUNCH, OTHER_APP, SETTINGS, FORCE_STOP, COMPILE, UNINSTALL }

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
    val applicationInfo: ApplicationInfo? = null,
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
    val applicationInfo: ApplicationInfo? = null,
    val installedAt: Long = 0,
    val updatedAt: Long = 0,
    val launchable: Boolean = false,
    val versionCode: Long = 0,
)

enum class SettingKey {
    VERBOSE_LOG,
    STATUS_NOTIFICATION,
    API_CALL_PROTECTION,
    HOOK_DEBUG,
    LOG_TO_DAEMON,
    DEVELOPER_MODE,
    DISABLE_SAFE_MODE,
}

data class FrameworkSettings(
    val values: Map<SettingKey, Boolean> = emptyMap(),
) {
    operator fun get(key: SettingKey): Boolean = values[key] ?: false
}
