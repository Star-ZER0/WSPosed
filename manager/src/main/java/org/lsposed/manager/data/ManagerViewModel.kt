package org.lsposed.manager.data

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.protocol.ManagerClient
import org.lsposed.manager.protocol.ManagerConnection

class ManagerViewModel(application: Application) : AndroidViewModel(application), ManagerActions {
    private val context: Application = application
    private val mutableState = MutableStateFlow(ManagerState(loading = ManagerConnection.binder.value != null))
    val state = mutableState.asStateFlow()
    private val effectChannel = Channel<ManagerEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private val operationMutex = Mutex()
    private val networkMutex = Mutex()
    private val scopeEdits = ScopeEdits()
    private val scopeQueue = Channel<ScopeEdits.Edit>(Channel.UNLIMITED)
    private val repository = ModuleRepository(context)
    private var client: ManagerClient? = null
    private var pendingExport: File? = null
    private var foreground = false
    private val installer = ApkInstaller(
        context,
        launch = { intent -> viewModelScope.launch { effectChannel.send(ManagerEffect.Launch(intent)) } },
        completed = { success, message ->
            viewModelScope.launch { effectChannel.send(ManagerEffect.Feedback(message)) }
            if (success) refresh()
        },
    )

    init {
        viewModelScope.launch {
            for (edit in scopeQueue) {
                operateNow(showBusy = false) {
                    try {
                        check(requireWritable().updateScope(edit.packageName, edit.additions, edit.removals)) {
                            context.managerString(R.string.ui_scope_save_failed)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        scopeEdits.complete(edit, success = false)
                        mutableState.update { it.copy(modules = scopeEdits.project(it.modules)) }
                        throw error
                    }
                    scopeEdits.complete(edit, success = true)
                    mutableState.update { it.copy(modules = scopeEdits.project(it.modules)) }
                }
            }
        }

        mutableState.update { it.copy(repositoryNetwork = repository.networkSettings()) }
        viewModelScope.launch {
            ManagerConnection.changes.conflate().collect { operateNow(showBusy = false) { reload() } }
        }
        viewModelScope.launch {
            ManagerConnection.binder.collectLatest { binder ->
                withContext(Dispatchers.IO) {
                    operationMutex.withLock {
                        client?.close()
                        client = binder?.let { ManagerClient(it) }
                        if (client == null) {
                            mutableState.update {
                                it.copy(
                                    loading = false, busy = false, connected = false, status = null, logText = "", logVerbose = false,
                                    logLoading = false, logLoaded = false, logFailure = null,
                                    modules = emptyList(), apps = emptyList(), users = emptyList(),
                                    settings = FrameworkSettings(), inlineHookExclusions = emptySet(),
                                )
                            }
                        } else {
                            try {
                                reload()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                mutableState.update { it.copy(loading = false, error = error.managerMessage(context) ?: context.managerString(R.string.ui_read_framework)) }
                                effectChannel.send(ManagerEffect.Feedback(error.managerMessage(context) ?: context.managerString(R.string.ui_read_framework)))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun dismissMessage() = mutableState.update { it.copy(message = null, error = null) }

    override fun refresh() = operation(showBusy = false) { reload() }

    fun onForegroundChanged(active: Boolean) = operation(showBusy = false) {
        foreground = active
        val current = client ?: return@operation
        if (active && mutableState.value.status?.supported == true) {
            current.registerForChanges()
            reload()
        } else {
            current.close()
        }
    }

    private fun operation(showBusy: Boolean = true, body: suspend () -> Unit) {
        viewModelScope.launch { operateNow(showBusy, body) }
    }

    private suspend fun operateNow(showBusy: Boolean, body: suspend () -> Unit) {
        withContext(Dispatchers.IO) {
            operationMutex.withLock {
                if (showBusy) mutableState.update { it.copy(busy = true, error = null) }
                try {
                    body()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    effectChannel.send(ManagerEffect.Feedback(error.managerMessage(context) ?: error.javaClass.simpleName))
                } finally {
                    mutableState.update { it.copy(busy = false, loading = false) }
                }
            }
        }
    }

    private fun requireClient(): ManagerClient = requireNotNull(client) { context.managerString(R.string.ui_not_installed_summary) }

    private fun requireWritable(): ManagerClient {
        val current = requireClient()
        check(current.status().supported) { context.managerString(R.string.ui_unsupported_protocol) }
        return current
    }

    private suspend fun reload() {
        val current = client ?: return
        mutableState.update { it.copy(loading = true) }
        val status = current.status()
        mutableState.update { it.copy(connected = true, status = status) }
        if (!status.supported) {
            mutableState.update {
                it.copy(
                    loading = false, modules = emptyList(), apps = emptyList(), users = emptyList(),
                    settings = FrameworkSettings(), inlineHookExclusions = emptySet(),
                    error = context.managerString(R.string.ui_unsupported_version, status.versionName, status.versionCode),
                )
            }
            return
        }
        if (foreground) current.registerForChanges()
        val snapshot = FrameworkRepository(context, current).snapshot()
        val settings = current.settings()
        val inlineHookExclusions = current.inlineHookExclusions().toSet()
        val forceLauncherIcons = Build.VERSION.SDK_INT >= 29 &&
            Settings.Global.getInt(context.contentResolver, "show_hidden_icon_apps_enabled", 1) != 0
        mutableState.update {
            it.copy(
                loading = false, connected = true, status = status,
                modules = scopeEdits.refresh(snapshot.modules), apps = snapshot.apps, users = snapshot.users,
                settings = settings, inlineHookExclusions = inlineHookExclusions, forceLauncherIcons = forceLauncherIcons,
            )
        }
    }

    override fun setModuleEnabled(module: ModuleEntry, enabled: Boolean) = operation {
        check(requireWritable().setModuleEnabled(module.key, enabled)) { context.managerString(R.string.ui_state_rejected) }
        reload()
        effectChannel.send(ManagerEffect.Feedback(context.managerString(if (enabled) R.string.ui_module_on else R.string.ui_module_off, module.label)))
    }

    override fun saveScope(module: ModuleEntry, scope: Set<AppKey>) {
        val edit = scopeEdits.enqueue(module, scope)
        mutableState.update { it.copy(modules = scopeEdits.project(it.modules)) }
        scopeQueue.trySend(edit).getOrThrow()
    }

    override fun setSetting(key: SettingKey, enabled: Boolean) = operation {
        val current = requireWritable()
        current.setSetting(key, enabled)
        val settings = current.settings()
        val status = current.status()
        mutableState.update { it.copy(settings = settings, status = status) }
    }

    override fun setHiddenIcon(hidden: Boolean) = operation {
        requireWritable().setHiddenIcon(hidden)
        mutableState.update { it.copy(forceLauncherIcons = !hidden) }
    }

    override fun refreshLogs(verbose: Boolean) = operation(showBusy = false) {
        mutableState.update {
            it.copy(
                logLoading = true, logFailure = null, logVerbose = verbose,
                logText = if (it.logVerbose == verbose) it.logText else "",
                logLoaded = it.logVerbose == verbose && it.logLoaded,
            )
        }
        try {
            val text = readLog(verbose)
            mutableState.update { it.copy(logText = text, logLoaded = true) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.update { it.copy(logFailure = error.managerMessage(context) ?: error.javaClass.simpleName) }
        } finally {
            mutableState.update { it.copy(logLoading = false) }
        }
    }

    private fun readLog(verbose: Boolean): String = requireClient().log(verbose)?.use { fd ->
        ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
            // Seek to the tail for large regular logs; retain at most 256 KiB on a watch.
            val size = fd.statSize
            if (size > LOG_PREVIEW_BYTES) {
                var remaining = size - LOG_PREVIEW_BYTES
                while (remaining > 0) {
                    val skipped = input.skip(remaining)
                    if (skipped <= 0) break
                    remaining -= skipped
                }
            }
            BoundedStreams.prefix(input, LOG_PREVIEW_BYTES).toString(Charsets.UTF_8)
        }
    }.orEmpty()

    override fun clearLogs(verbose: Boolean) = operation {
        check(requireWritable().clearLogs(verbose)) { context.managerString(R.string.ui_clear_failed) }
        mutableState.update { it.copy(logText = "", logVerbose = verbose, logLoaded = true, logFailure = null) }
    }

    override fun shareLogs() = exportGenerated("logs", "zip", "application/zip") { target ->
        writeFd(target) { requireClient().exportLogs(it) }
    }

    override fun sendBugReport(description: String) = operation {
        val current = mutableState.value
        val logs = if (current.frameworkAvailable) readLog(current.logVerbose) else context.managerString(R.string.ui_report_logs_unavailable)
        val body = buildString {
            appendLine(description)
            appendLine()
            appendLine("${context.managerString(R.string.ui_manager_version)}: ${BuildConfig.VERSION_NAME}")
            appendLine("${context.managerString(R.string.ui_device)}: ${Build.MODEL}")
            appendLine("${context.managerString(R.string.ui_android_version)}: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            current.status?.let { appendLine("${context.managerString(R.string.ui_framework_version)}: ${it.versionName} (${it.versionCode})") }
            appendLine()
            appendLine(context.managerString(if (current.logVerbose) R.string.ui_verbose_log else R.string.ui_normal_log))
            append(logs)
        }
        effectChannel.send(ManagerEffect.Launch(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.managerString(R.string.ui_report_subject))
            putExtra(Intent.EXTRA_TEXT, body)
        }, context.managerString(R.string.ui_report))))
    }

    override fun dumpHookDebugInfo() = operation {
        val path = requireWritable().exportDiagnostics()
        check(!path.isNullOrBlank()) { context.managerString(R.string.ui_dump_failed) }
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_dump_done, path)))
    }

    private fun exportGenerated(prefix: String, extension: String, mime: String, create: (File) -> Unit) = operation {
        requireWritable()
        val file = exportFile(prefix, extension)
        try {
            create(file)
            pendingExport?.delete()
            pendingExport = file
            effectChannel.send(ManagerEffect.ExportDocument(file.name, mime))
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    override fun saveExport(uri: Uri) = operation {
        val file = requireNotNull(pendingExport) { context.managerString(R.string.ui_no_export) }
        val output = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { context.managerString(R.string.ui_export_write) }
        output.use { destination -> file.inputStream().use { BoundedStreams.copy(it, destination, MAX_EXPORT_BYTES) } }
        pendingExport = null
        file.delete()
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_exported)))
    }

    override fun exportBackup(uri: Uri, module: ModuleEntry?) = operation {
        val fd = requireNotNull(context.contentResolver.openFileDescriptor(uri, "wt")) { context.managerString(R.string.ui_backup_write) }
        fd.use { requireWritable().backup(it, module?.key) }
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_backup_saved)))
    }

    override fun restoreBackup(uri: Uri, module: ModuleEntry?) = operation {
        val data = requireNotNull(context.contentResolver.openInputStream(uri)).use { BackupCodec.expand(it) }
        val json = JSONObject(data.toString(Charsets.UTF_8))
        require(json.getInt("version") in 1..3 && json.has("modules")) { context.managerString(R.string.ui_backup_invalid) }
        val temporary = exportFile("restore", "json")
        try {
            temporary.writeBytes(data)
            ParcelFileDescriptor.open(temporary, ParcelFileDescriptor.MODE_READ_ONLY).use {
                requireWritable().restore(it, module?.key)
            }
        } finally {
            temporary.delete()
        }
        reload()
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_restored)))
    }

    override fun refreshRepository(forceRefresh: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!networkMutex.tryLock()) return@launch
            mutableState.update { it.copy(repositoryLoading = true, repositoryFailure = null) }
            try {
                val modules = repository.modules(forceRefresh) { error ->
                    mutableState.update { it.copy(repositoryFailure = error.managerMessage(context)) }
                }
                mutableState.update { it.copy(repository = modules, repositoryLoaded = true) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(repositoryFailure = error.managerMessage(context) ?: context.managerString(R.string.ui_repo_failed)) }
            } finally {
                mutableState.update { it.copy(repositoryLoading = false) }
                networkMutex.unlock()
            }
        }
    }

    override fun setRepositoryNetwork(settings: RepositoryNetworkSettings) {
        repository.updateNetworkSettings(settings)
        mutableState.update { it.copy(repositoryNetwork = settings, repositoryFailure = null) }
    }

    override fun loadRepoModule(packageName: String) {
        val detail = mutableState.value.repositoryDetails[packageName] ?: RepoDetailState()
        if (detail.loading) return
        mutableState.update {
            it.copy(repositoryDetails = it.repositoryDetails + (packageName to detail.copy(loading = true, failure = null)))
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val module = repository.details(packageName, forceRefresh = true) { error ->
                    mutableState.update {
                        it.copy(repositoryDetails = it.repositoryDetails +
                            (packageName to it.repositoryDetails.getValue(packageName).copy(failure = error.managerMessage(context))))
                    }
                }
                mutableState.update {
                    it.copy(repositoryDetails = it.repositoryDetails +
                        (packageName to it.repositoryDetails.getValue(packageName).copy(module = module)))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(repositoryDetails = it.repositoryDetails +
                        (packageName to it.repositoryDetails.getValue(packageName).copy(failure = error.managerMessage(context) ?: context.managerString(R.string.ui_repo_failed))))
                }
            } finally {
                mutableState.update {
                    it.copy(repositoryDetails = it.repositoryDetails +
                        (packageName to it.repositoryDetails.getValue(packageName).copy(loading = false)))
                }
            }
        }
    }

    override fun installAsset(asset: RepoAsset) = operation {
        require(asset.name.endsWith(".apk", ignoreCase = true)) { context.managerString(R.string.ui_select_apk) }
        mutableState.update { it.copy(downloading = asset) }
        try {
            val file = repository.download(asset)
            try {
                installer.install(file)
            } finally {
                file.delete()
            }
            mutableState.update {
                it.copy(
                    downloads = (listOf(asset) + it.downloads).distinctBy { entry -> entry.url }.take(30),
                )
            }
            effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_confirm_install)))
        } finally {
            mutableState.update { it.copy(downloading = null) }
        }
    }

    override fun packageAction(app: AppKey, action: PackageAction) = operation {
        check(app.packageName != "system") { context.managerString(R.string.ui_system_scope_action) }
        val current = requireWritable()
        when (action) {
            PackageAction.LAUNCH -> current.launchPackage(app)
            PackageAction.SETTINGS -> current.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${app.packageName}".toUri()), app.userId,
            )
            PackageAction.FORCE_STOP -> current.forceStop(app)
            PackageAction.COMPILE -> check(current.compile(app.packageName)) { context.managerString(R.string.ui_compile_error) }
            PackageAction.UNINSTALL -> {
                check(app.packageName != "android" && app.packageName != context.packageName) { context.managerString(R.string.ui_protected_uninstall) }
                check(current.uninstall(app)) { context.managerString(R.string.ui_uninstall_failed) }
                reload()
            }
        }
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_success)))
    }

    override fun installForUser(module: ModuleEntry, userId: Int) = installForUser(module.key, userId)

    override fun installForUser(app: AppKey, userId: Int) = operation {
        check(requireWritable().installExisting(AppKey(app.packageName, userId)) == 1) { context.managerString(R.string.ui_install_failed) }
        reload()
    }

    override fun setInlineHooksDisabled(packageName: String, disabled: Boolean) = operation {
        check(requireWritable().setInlineHooksDisabled(packageName, disabled)) { context.managerString(R.string.ui_inline_save) }
        val exclusions = requireClient().inlineHookExclusions().toSet()
        mutableState.update { it.copy(inlineHookExclusions = exclusions) }
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_saved_restart)))
    }

    override fun resetScopeRequestBlock(module: ModuleEntry) = operation {
        requireWritable().resetScopeRequestBlock(module.key)
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_scope_allowed)))
    }

    override fun disableAllModules() = operation {
        val count = requireWritable().disableAllModules()
        reload()
        effectChannel.send(ManagerEffect.Feedback(context.managerString(R.string.ui_disabled_all, count)))
    }

    private fun exportFile(prefix: String, extension: String): File {
        val directory = File(context.cacheDir, "export").apply { mkdirs() }
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        return File(directory, "wear-lsposed-$prefix-$timestamp-${UUID.randomUUID().toString().take(8)}.$extension")
    }

    private fun writeFd(file: File, action: (ParcelFileDescriptor) -> Unit) {
        ParcelFileDescriptor.open(
            file, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY,
        ).use(action)
    }

    override fun onCleared() {
        installer.close()
        client?.close()
        scopeQueue.close()
        effectChannel.close()
    }

    companion object {
        private const val LOG_PREVIEW_BYTES = 256 * 1024
        private const val MAX_EXPORT_BYTES = 512L * 1024 * 1024
    }
}
