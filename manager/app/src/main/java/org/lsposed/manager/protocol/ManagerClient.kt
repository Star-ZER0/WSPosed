package org.lsposed.manager.protocol

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.BadParcelableException
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import org.lsposed.manager.R
import org.lsposed.manager.data.io.FrameworkError
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.FrameworkSettings
import org.lsposed.manager.data.model.FrameworkStatus
import org.lsposed.manager.data.model.SettingKey
import org.lsposed.manager.data.model.WearUser
/** Wire adapter for the verified 7921, 7954 and 7971 services (API 102). Calls block. */
internal class ManagerClient(binder: IBinder) : AutoCloseable {
    private val transport = ParcelTransport(binder)
    private var registered = false
    private var verified = false

    fun status(): FrameworkStatus {
        val versionCode = integer(Transactions.VERSION_CODE)
        val versionName = transport.call(Transactions.VERSION_NAME) { readString().orEmpty() }
        val apiVersion = integer(Transactions.API_VERSION)
        verified = versionCode in setOf(7921, 7954, 7971) && apiVersion == 102
        if (!verified) return FrameworkStatus(versionName = versionName, versionCode = versionCode, apiVersion = apiVersion)
        val protectionFlags = integer(Transactions.DEX_FLAGS)
        val dexCompatibility = integer(Transactions.DEX2OAT_COMPATIBILITY)
        return FrameworkStatus(
            versionName = versionName, versionCode = versionCode, apiVersion = apiVersion,
            systemServerActive = boolean(Transactions.SYSTEM_SERVER),
            dex2oatCompatibility = dexCompatibility,
            systemPropertiesIncorrect = dexCompatibility != 0 && dexCompatibility != 3 && !boolean(Transactions.DEX2OAT_FLAGS),
            enabledModuleCount = integer(Transactions.ENABLED_MODULE_COUNT),
            hyperOsRuntimeStatus = integer(Transactions.HYPEROS_RUNTIME_STATUS), safeMode = boolean(Transactions.SAFE_MODE),
            apiProtectionConfigured = protectionFlags and 1 != 0,
            apiProtectionRunning = protectionFlags and 2 != 0, supported = true,
        )
    }

    private fun requireVerified() {
        if (!verified) throw FrameworkError(R.string.ui_unsupported_protocol)
    }

    private fun integer(code: Int): Int = transport.call(code) { readInt() }
    private fun boolean(code: Int): Boolean = transport.call(code) { readBooleanCompat() }

    fun settings(): FrameworkSettings = FrameworkSettings(
        mapOf(
            SettingKey.VERBOSE_LOG to boolean(Transactions.VERBOSE_ENABLED),
            SettingKey.STATUS_NOTIFICATION to boolean(Transactions.STATUS_NOTIFICATION),
            SettingKey.API_CALL_PROTECTION to (integer(Transactions.DEX_FLAGS) and 1 != 0),
            SettingKey.HOOK_DEBUG to boolean(Transactions.HOOK_DEBUG),
            SettingKey.LOG_TO_DAEMON to boolean(Transactions.LOG_TO_DAEMON),
            SettingKey.DEVELOPER_MODE to boolean(Transactions.DEVELOPER_MODE),
            SettingKey.DISABLE_SAFE_MODE to boolean(Transactions.SAFE_MODE_DISABLED),
        ),
    )

    fun setSetting(key: SettingKey, enabled: Boolean) {
        requireVerified()
        val code = when (key) {
            SettingKey.VERBOSE_LOG -> Transactions.SET_VERBOSE
            SettingKey.STATUS_NOTIFICATION -> Transactions.SET_STATUS_NOTIFICATION
            SettingKey.API_CALL_PROTECTION -> Transactions.SET_DEX_OBFUSCATION
            SettingKey.HOOK_DEBUG -> Transactions.SET_HOOK_DEBUG
            SettingKey.LOG_TO_DAEMON -> Transactions.SET_LOG_TO_DAEMON
            SettingKey.DEVELOPER_MODE -> Transactions.SET_DEVELOPER_MODE
            SettingKey.DISABLE_SAFE_MODE -> Transactions.SET_SAFE_MODE_DISABLED
        }
        transport.call(code, write = { writeBooleanCompat(enabled) }) {
            if (code == Transactions.SET_DEX_OBFUSCATION && !readBooleanCompat()) throw FrameworkError(R.string.ui_protection_failed)
        }
    }

    fun users(): List<WearUser> = transport.call(Transactions.USERS) {
        val count = boundedListCount()
        List(count) {
            require(readInt() != 0)
            readStableObject { WearUser(readInt(), readString().orEmpty()) }
        }
    }

    fun modules(userId: Int = -1): List<ModuleRecord> = transport.call(
        Transactions.MODULES,
        write = { writeInt(userId) },
    ) {
        ParcelableSlices.read(this) {
            val name = readString()
            if (name != ModuleRecord.PARCEL_CLASS) throw BadParcelableException("Unexpected module parcelable: $name")
            ModuleRecord.read(this)
        }
    }

    fun packages(): List<PackageInfo> = transport.call(
        Transactions.PACKAGES,
        // The shipping manager uses these exact flags: GET_PERMISSIONS | GET_META_DATA.
        write = {
            writeInt(0x2080)
            writeBooleanCompat(true)
        },
    ) {
        ParcelableSlices.read(this) {
            readPackageInfoParcelable() ?: throw BadParcelableException("Null installed package")
        }
    }

    fun packageInfo(app: AppKey): PackageInfo? = transport.call(
        Transactions.PACKAGE_INFO,
        write = {
            writeString(app.packageName)
            writeInt(PackageManager.GET_META_DATA)
            writeInt(app.userId)
        },
    ) { if (readInt() == 0) null else PackageInfo.CREATOR.createFromParcel(this) }

    fun enabledModules(): Set<AppKey> = transport.call(Transactions.ENABLED_MODULES) {
        buildSet {
            repeat(boundedListCount()) {
                require(readInt() != 0)
                readStableObject {
                    val user = readInt()
                    createStringArrayList().orEmpty().forEach { add(AppKey(it, user)) }
                }
            }
        }
    }

    fun scope(modulePackage: String): Set<AppKey> = transport.call(
        Transactions.GET_SCOPE,
        write = { writeString(modulePackage) },
        read = { readAppKeys().toSet() },
    )

    fun setModuleEnabled(app: AppKey, enabled: Boolean): Boolean {
        requireVerified()
        return transport.call(Transactions.SET_MODULE_ENABLED, write = {
            writeString(app.packageName)
            writeInt(app.userId)
            writeBooleanCompat(enabled)
        }) { readBooleanCompat() }
    }

    fun setScope(modulePackage: String, scope: Set<AppKey>): Boolean {
        requireVerified()
        return transport.call(Transactions.SET_SCOPE, write = {
            writeString(modulePackage)
            writeAppKeys(scope)
        }) { readBooleanCompat() }
    }

    fun updateScope(modulePackage: String, additions: Set<AppKey>, removals: Set<AppKey>): Boolean {
        requireVerified()
        return transport.call(Transactions.PATCH_SCOPE, write = {
            writeString(modulePackage)
            writeAppKeys(additions)
            writeAppKeys(removals)
        }) { readBooleanCompat() }
    }

    fun inlineHookExclusions(): List<String> = transport.call(Transactions.INLINE_HOOK_EXCLUSIONS) {
        createStringArrayList().orEmpty()
    }

    fun setInlineHooksDisabled(packageName: String, disabled: Boolean): Boolean {
        requireVerified()
        return transport.call(Transactions.SET_INLINE_HOOKS_DISABLED, write = {
            writeString(packageName)
            writeBooleanCompat(disabled)
        }) { readBooleanCompat() }
    }

    fun resetScopeRequestBlock(app: AppKey) {
        requireVerified()
        transport.call(Transactions.RESET_SCOPE_REQUEST_BLOCK, write = {
            writeString(app.packageName)
            writeInt(app.userId)
        }) {}
    }

    fun disableAllModules(): Int {
        requireVerified()
        return integer(Transactions.DISABLE_ALL_MODULES)
    }

    fun setHiddenIcon(hidden: Boolean) {
        requireVerified()
        transport.call(Transactions.HIDE_ICON, write = { writeBooleanCompat(hidden) }) {}
    }

    fun log(verbose: Boolean): ParcelFileDescriptor? = transport.call(
        if (verbose) Transactions.VERBOSE_LOG else Transactions.MODULE_LOG,
    ) { if (readInt() == 0) null else ParcelFileDescriptor.CREATOR.createFromParcel(this) }

    fun clearLogs(verbose: Boolean): Boolean {
        requireVerified()
        return transport.call(Transactions.CLEAR_LOG, write = { writeBooleanCompat(verbose) }) { readBooleanCompat() }
    }

    fun exportLogs(output: ParcelFileDescriptor) {
        requireVerified()
        transport.call(Transactions.EXPORT_LOGS, write = { writeTypedFileDescriptor(output) }) {}
    }

    fun exportDiagnostics(): String? {
        requireVerified()
        return transport.call(Transactions.EXPORT_DIAGNOSTICS) { readString() }
    }

    fun backup(output: ParcelFileDescriptor, module: AppKey?) {
        requireVerified()
        transport.call(Transactions.BACKUP, write = {
            writeTypedFileDescriptor(output)
            writeString(module?.packageName)
            writeInt(module?.userId ?: -1)
        }) {}
    }

    fun restore(input: ParcelFileDescriptor, module: AppKey?) {
        requireVerified()
        transport.call(Transactions.RESTORE, write = {
            writeTypedFileDescriptor(input)
            writeString(module?.packageName)
            writeInt(module?.userId ?: -1)
        }) {}
    }

    fun flashZip(path: String, output: ParcelFileDescriptor) {
        requireVerified()
        transport.oneway(Transactions.FLASH_ZIP) {
            writeString(path)
            writeTypedFileDescriptor(output)
        }
    }

    fun forceStop(app: AppKey) {
        requireVerified()
        transport.call(Transactions.FORCE_STOP, write = {
            writeString(app.packageName)
            writeInt(app.userId)
        }) {}
    }

    fun compile(packageName: String): Boolean {
        requireVerified()
        return transport.call(Transactions.COMPILE, write = { writeString(packageName) }) { readBooleanCompat() }
    }

    fun uninstall(app: AppKey): Boolean {
        requireVerified()
        return transport.call(Transactions.UNINSTALL, write = {
            writeString(app.packageName)
            writeInt(app.userId)
        }) { readBooleanCompat() }
    }

    fun installExisting(app: AppKey): Int {
        requireVerified()
        return transport.call(Transactions.INSTALL_EXISTING, write = {
            writeString(app.packageName)
            writeInt(app.userId)
        }) { readInt() }
    }

    private fun queryActivities(intent: Intent, userId: Int): List<ResolveInfo> = transport.call(
        Transactions.QUERY_ACTIVITIES,
        write = {
            writeInt(1)
            intent.writeToParcel(this, 0)
            writeInt(0)
            writeInt(userId)
        },
    ) {
        ParcelableSlices.read(this) {
            val name = readString()
            if (name != "android.content.pm.ResolveInfo") throw BadParcelableException("Unexpected resolve parcelable: $name")
            ResolveInfo.CREATOR.createFromParcel(this)
        }
    }

    fun launchablePackages(userId: Int): Set<String> = listOf("de.robv.android.xposed.category.MODULE_SETTINGS", Intent.CATEGORY_LAUNCHER)
        .flatMap { category -> queryActivities(Intent(Intent.ACTION_MAIN).addCategory(category), userId) }
        .map { it.activityInfo.packageName }.toSet()

    fun launchPackage(app: AppKey) {
        val settings = Intent(Intent.ACTION_MAIN).addCategory("de.robv.android.xposed.category.MODULE_SETTINGS").setPackage(app.packageName)
        val standard = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName)
        val match = queryActivities(settings, app.userId).firstOrNull()
            ?: queryActivities(standard, app.userId).firstOrNull()
            ?: throw FrameworkError(R.string.ui_launch_unavailable)
        val activity = requireNotNull(match.activityInfo)
        val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(activity.packageName, activity.name))
        startActivity(intent, app.userId)
    }

    // The remote service launches the target without a source Activity or task token.
    @SuppressLint("WearRecents")
    fun startActivity(intent: Intent, userId: Int) {
        requireVerified()
        val result = transport.call(Transactions.START_ACTIVITY, write = {
            writeInt(1)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).writeToParcel(this, 0)
            writeInt(userId)
        }) { readInt() }
        if (result < 0) throw FrameworkError(R.string.ui_start_failed, result)
    }

    fun reboot() {
        requireVerified()
        transport.call(Transactions.REBOOT) {}
    }

    fun registerForChanges() {
        requireVerified()
        if (registered) return
        transport.oneway(Transactions.REGISTER_DISPATCH) { writeStrongBinder(ManagerConnection.dispatchBinder) }
        registered = true
    }

    override fun close() {
        if (registered) {
            runCatching { transport.oneway(Transactions.UNREGISTER_DISPATCH) { writeStrongBinder(ManagerConnection.dispatchBinder) } }
            registered = false
        }
    }
}

private fun Parcel.boundedListCount(): Int {
    val count = readInt()
    require(count in -1..100_000) { "Invalid list size: $count" }
    return maxOf(0, count)
}

private fun Parcel.writeTypedFileDescriptor(fd: ParcelFileDescriptor) {
    writeInt(1)
    fd.writeToParcel(this, 0)
}
