package org.lsposed.manager.ui.viewmodel

import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.lsposed.manager.R
import org.lsposed.manager.data.framework.ScopeEdits
import org.lsposed.manager.data.io.BackupCodec
import org.lsposed.manager.data.io.managerString
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.PackageAction
import org.lsposed.manager.data.model.SettingKey

internal class FrameworkCoordinator(private val runner: ManagerOperationRunner) {
    private val scopeQueue = Channel<ScopeEdits.Edit>(Channel.UNLIMITED)

    init {
        runner.scope.launch {
            for (edit in scopeQueue) {
                runner.operateNow(showBusy = false) {
                    try {
                        check(runner.requireWritable().updateScope(edit.packageName, edit.additions, edit.removals)) {
                            runner.context.managerString(R.string.ui_scope_save_failed)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        runner.scopeEdits.complete(edit, success = false)
                        runner.state.update { it.copy(modules = runner.scopeEdits.project(it.modules)) }
                        throw error
                    }
                    runner.scopeEdits.complete(edit, success = true)
                    runner.state.update { it.copy(modules = runner.scopeEdits.project(it.modules)) }
                }
            }
        }
    }

    fun setModuleEnabled(module: ModuleEntry, enabled: Boolean) = runner.operation {
        check(runner.requireWritable().setModuleEnabled(module.key, enabled)) {
            runner.context.managerString(R.string.ui_state_rejected)
        }
        runner.reload()
    }

    fun saveScope(module: ModuleEntry, scope: Set<AppKey>) {
        val edit = runner.scopeEdits.enqueue(module, scope)
        runner.state.update { it.copy(modules = runner.scopeEdits.project(it.modules)) }
        scopeQueue.trySend(edit).getOrThrow()
    }

    fun setSetting(key: SettingKey, enabled: Boolean) = runner.operation {
        val current = runner.requireWritable()
        current.setSetting(key, enabled)
        val settings = current.settings()
        val status = current.status()
        runner.state.update { it.copy(settings = settings, status = status) }
    }

    fun setHiddenIcon(hidden: Boolean) = runner.operation {
        runner.requireWritable().setHiddenIcon(hidden)
        runner.state.update { it.copy(forceLauncherIcons = !hidden) }
    }

    fun exportBackup(uri: Uri, module: ModuleEntry?) = runner.operation {
        val fd = requireNotNull(runner.context.contentResolver.openFileDescriptor(uri, "wt")) {
            runner.context.managerString(R.string.ui_backup_write)
        }
        fd.use { runner.requireWritable().backup(it, module?.key) }
    }

    fun restoreBackup(uri: Uri, module: ModuleEntry?) = runner.operation {
        val data = requireNotNull(runner.context.contentResolver.openInputStream(uri)).use { BackupCodec.expand(it) }
        val json = JSONObject(data.toString(Charsets.UTF_8))
        require(json.getInt("version") in 1..3 && json.has("modules")) {
            runner.context.managerString(R.string.ui_backup_invalid)
        }
        val temporary = runner.exportFile("restore", "json")
        try {
            temporary.writeBytes(data)
            ParcelFileDescriptor.open(temporary, ParcelFileDescriptor.MODE_READ_ONLY).use {
                runner.requireWritable().restore(it, module?.key)
            }
        } finally {
            temporary.delete()
        }
        runner.reload()
    }

    fun packageAction(app: AppKey, action: PackageAction) = runner.operation {
        check(app.packageName != "system") { runner.context.managerString(R.string.ui_system_scope_action) }
        val current = runner.requireWritable()
        when (action) {
            PackageAction.LAUNCH -> current.launchPackage(app)

            PackageAction.OTHER_APP -> current.startActivity(
                Intent(Intent.ACTION_SHOW_APP_INFO).putExtra(Intent.EXTRA_PACKAGE_NAME, app.packageName),
                app.userId,
            )

            PackageAction.SETTINGS -> current.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${app.packageName}".toUri()),
                app.userId,
            )

            PackageAction.FORCE_STOP -> current.forceStop(app)

            PackageAction.COMPILE -> check(current.compile(app.packageName)) {
                runner.context.managerString(R.string.ui_compile_error)
            }

            PackageAction.UNINSTALL -> {
                check(app.packageName != "android" && app.packageName != runner.context.packageName) {
                    runner.context.managerString(R.string.ui_protected_uninstall)
                }
                check(current.uninstall(app)) { runner.context.managerString(R.string.ui_uninstall_failed) }
                runner.reload()
            }
        }
    }

    fun installForUser(app: AppKey, userId: Int) = runner.operation {
        check(runner.requireWritable().installExisting(AppKey(app.packageName, userId)) == 1) {
            runner.context.managerString(R.string.ui_install_failed)
        }
        runner.reload()
    }

    fun setInlineHooksDisabled(packageName: String, disabled: Boolean) = runner.operation {
        check(runner.requireWritable().setInlineHooksDisabled(packageName, disabled)) {
            runner.context.managerString(R.string.ui_inline_save)
        }
        val exclusions = runner.requireClient().inlineHookExclusions().toSet()
        runner.state.update { it.copy(inlineHookExclusions = exclusions) }
    }

    fun resetScopeRequestBlock(module: ModuleEntry) = runner.operation {
        runner.requireWritable().resetScopeRequestBlock(module.key)
    }

    fun disableAllModules() = runner.operation {
        runner.requireWritable().disableAllModules()
        runner.reload()
    }

    fun close() {
        scopeQueue.close()
    }
}
