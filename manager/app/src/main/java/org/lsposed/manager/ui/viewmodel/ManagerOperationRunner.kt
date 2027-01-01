package org.lsposed.manager.ui.viewmodel

import android.app.Application
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.lsposed.manager.R
import org.lsposed.manager.data.framework.FrameworkRepository
import org.lsposed.manager.data.framework.ScopeEdits
import org.lsposed.manager.data.io.managerMessage
import org.lsposed.manager.data.io.managerString
import org.lsposed.manager.data.model.FrameworkSettings
import org.lsposed.manager.data.model.ManagerEffect
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.protocol.ManagerClient

internal class ManagerOperationRunner(
    val context: Application,
    val scope: CoroutineScope,
    val state: MutableStateFlow<ManagerState>,
    val effects: Channel<ManagerEffect>,
) {
    private val operationMutex = Mutex()
    val scopeEdits = ScopeEdits()
    var client: ManagerClient? = null
    var foreground = false

    fun operation(showBusy: Boolean = true, body: suspend () -> Unit) {
        scope.launch { operateNow(showBusy, body) }
    }

    suspend fun operateNow(showBusy: Boolean, body: suspend () -> Unit) {
        withContext(Dispatchers.IO) {
            operationMutex.withLock {
                if (showBusy) state.update { it.copy(busy = true, error = null) }
                try {
                    body()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    effects.send(ManagerEffect.Feedback(error.managerMessage(context) ?: error.javaClass.simpleName))
                } finally {
                    state.update { it.copy(busy = false, loading = false) }
                }
            }
        }
    }

    suspend fun <T> withOperationLock(body: suspend () -> T): T = withContext(Dispatchers.IO) {
        operationMutex.withLock { body() }
    }

    fun requireClient(): ManagerClient = requireNotNull(client) { context.managerString(R.string.ui_not_installed_summary) }

    fun requireWritable(): ManagerClient {
        val current = requireClient()
        check(current.status().supported) { context.managerString(R.string.ui_unsupported_protocol) }
        return current
    }

    suspend fun reload() {
        val current = client ?: return
        state.update { it.copy(loading = true) }
        val status = current.status()
        state.update { it.copy(connected = true, status = status, error = null) }
        if (!status.supported) {
            state.update {
                it.copy(
                    loading = false,
                    modules = emptyList(),
                    apps = emptyList(),
                    users = emptyList(),
                    settings = FrameworkSettings(),
                    inlineHookExclusions = emptySet(),
                    error = context.managerString(R.string.ui_unsupported_version, status.versionName, status.versionCode),
                )
            }
            return
        }
        if (foreground) current.registerForChanges()
        val snapshot = FrameworkRepository(context, current).snapshot()
        val settings = current.settings()
        val inlineHookExclusions = current.inlineHookExclusions().toSet()
        val forceLauncherIcons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            Settings.Global.getInt(context.contentResolver, "show_hidden_icon_apps_enabled", 1) != 0
        state.update {
            it.copy(
                loading = false, connected = true, status = status,
                modules = scopeEdits.refresh(snapshot.modules), apps = snapshot.apps, users = snapshot.users,
                settings = settings, inlineHookExclusions = inlineHookExclusions, forceLauncherIcons = forceLauncherIcons,
            )
        }
    }

    fun exportFile(prefix: String, extension: String): File {
        val directory = File(context.cacheDir, "export").apply { mkdirs() }
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        return File(directory, "wsposed-$prefix-$timestamp-${UUID.randomUUID().toString().take(8)}.$extension")
    }

    fun writeFd(file: File, action: (ParcelFileDescriptor) -> Unit) {
        ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY,
        ).use(action)
    }
}
