// Adapted from BakaSU DownloadRepository, DownloadState and ModuleDownloadUiState
// (GPL-3.0), Hanhan_awa, 826956800.
package org.lsposed.manager.data

import android.app.Application
import android.content.Intent
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R

enum class DownloadStatus { PENDING, DOWNLOADING, COMPLETED, FAILED, CANCELLED }

enum class DownloadFailure { INTERRUPTED, MISSING, SIZE_LIMIT }

@Serializable
data class DownloadState(
    val id: String,
    val asset: RepoAsset,
    val packageName: String,
    val moduleName: String,
    val version: String,
    val startedAt: Long,
    val status: DownloadStatus = DownloadStatus.PENDING,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = asset.size,
    val resultName: String? = null,
    val sha256: String? = null,
    val failure: DownloadFailure? = null,
) {
    val active get() = status == DownloadStatus.PENDING || status == DownloadStatus.DOWNLOADING
    val fraction get() = totalBytes.takeIf { it > 0 }?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) }

    fun matches(other: RepoAsset) = asset.url == other.url && asset.sha256 == other.sha256 &&
        asset.size == other.size && asset.name.substringAfterLast('.').equals(other.name.substringAfterLast('.'), true)
}

private val historyJson = Json { ignoreUnknownKeys = true }

internal fun decodeDownloadHistory(value: Any?): List<DownloadState> {
    if (value !is String) return emptyList()
    val records = try {
        historyJson.parseToJsonElement(value) as? JsonArray ?: return emptyList()
    } catch (_: IllegalArgumentException) {
        return emptyList()
    }
    return records.mapNotNull { record ->
        try {
            historyJson.decodeFromJsonElement<DownloadState>(record)
        } catch (_: IllegalArgumentException) {
            null
        }
    }.distinctBy { it.id }
}

internal class DownloadRepository(
    private val application: Application,
    val repository: ModuleRepository,
) {
    private val history = application.getSharedPreferences("module-downloads", 0)
    private val jobs = mutableMapOf<String, Job>()
    private val mutableDownloads = MutableStateFlow(
        decodeDownloadHistory(history.all["history"]).map { task ->
            when {
                task.active -> task.copy(status = DownloadStatus.FAILED, failure = DownloadFailure.INTERRUPTED)
                task.status == DownloadStatus.COMPLETED && (task.resultName.isNullOrBlank() ||
                    task.resultName != File(task.resultName).name || !File(repository.downloadsDir, task.resultName).isFile) ->
                    task.copy(status = DownloadStatus.FAILED, resultName = null, failure = DownloadFailure.MISSING)
                else -> task
            }
        },
    )
    val downloads = mutableDownloads.asStateFlow()

    @Synchronized
    fun enqueue(module: RepoModule, release: RepoRelease, asset: RepoAsset): String {
        downloads.value.firstOrNull { it.active && it.matches(asset) }?.let { return it.id }
        val task = DownloadState(
            UUID.randomUUID().toString(), asset, module.packageName, module.name,
            release.name.ifBlank { release.tag }, System.currentTimeMillis(),
        )
        start(task)
        return task.id
    }

    @Synchronized
    fun retry(id: String) {
        val task = downloads.value.firstOrNull { it.id == id && !it.active && it.resultName == null } ?: return
        if (downloads.value.any { it.active && it.matches(task.asset) }) return
        start(task.copy(
            status = DownloadStatus.PENDING, downloadedBytes = 0, totalBytes = task.asset.size,
            startedAt = System.currentTimeMillis(), failure = null, sha256 = null,
        ))
    }

    private fun start(task: DownloadState) {
        publish(listOf(task) + downloads.value.filterNot { it.id == task.id })
        // A parasitic manager has no service registered in its host's manifest.
        if (application.packageName != BuildConfig.APPLICATION_ID) {
            runPending(hostScope)
            return
        }
        try {
            application.startForegroundService(Intent(application, DownloadService::class.java))
        } catch (_: RuntimeException) {
            fail(task.id)
        }
    }

    @Synchronized
    fun runPending(scope: CoroutineScope) {
        for (task in downloads.value.asReversed()) {
            if (task.status != DownloadStatus.PENDING || task.id in jobs) continue
            val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { transfer(task) }
            jobs[task.id] = job
            job.invokeOnCompletion { cause ->
                synchronized(this) {
                    if (jobs.remove(task.id, job) && cause is CancellationException) {
                        fail(task.id, DownloadFailure.INTERRUPTED)
                    }
                }
            }
            job.start()
        }
    }

    private suspend fun transfer(task: DownloadState) {
        val owner = coroutineContext.job
        var checkpoint = 0L
        try {
            val result = repository.download(task.asset) { bytes, total ->
                synchronized(this) {
                    // A cancelled call may still be unwinding when a retry starts with the same ID.
                    if (jobs[task.id] !== owner) return@download
                    val persist = bytes == 0L || bytes - checkpoint >= 1024 * 1024
                    if (persist) checkpoint = bytes
                    replace(task.copy(
                        status = DownloadStatus.DOWNLOADING, downloadedBytes = bytes, totalBytes = total,
                    ), persist)
                }
            }
            synchronized(this) {
                if (!jobs.remove(task.id, owner)) return
                val size = result.file.length()
                replace(task.copy(
                    status = DownloadStatus.COMPLETED, downloadedBytes = size, totalBytes = size,
                    resultName = result.file.name, sha256 = result.sha256,
                ))
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            synchronized(this) {
                if (jobs.remove(task.id, owner)) {
                    fail(task.id, if (error is SizeLimitException) DownloadFailure.SIZE_LIMIT else null)
                }
            }
        }
    }

    @Synchronized
    fun cancel(id: String) {
        val task = downloads.value.firstOrNull { it.id == id && it.active } ?: return
        jobs.remove(id)?.cancel()
        replace(task.copy(status = DownloadStatus.CANCELLED))
    }

    @Synchronized
    fun interrupt() {
        for (task in downloads.value.filter { it.active }) {
            jobs.remove(task.id)?.cancel()
            fail(task.id, DownloadFailure.INTERRUPTED)
        }
    }

    suspend fun verifiedFile(id: String): File {
        val task = downloads.value.first { it.id == id }
        val file = File(repository.downloadsDir, requireNotNull(task.resultName))
        try {
            if (repository.sha256(file) != task.sha256) throw IOException("SHA-256 mismatch")
            return file
        } catch (error: IOException) {
            val failure = when {
                error is SizeLimitException -> DownloadFailure.SIZE_LIMIT
                !file.isFile -> DownloadFailure.MISSING
                else -> null
            }
            synchronized(this) { fail(id, failure) }
            if (error is SizeLimitException) throw error
            throw InputError(if (failure == DownloadFailure.MISSING) R.string.ui_download_missing else R.string.ui_download_failed)
        }
    }

    private fun fail(id: String, failure: DownloadFailure? = null) {
        val task = downloads.value.first { it.id == id }
        replace(task.copy(
            status = DownloadStatus.FAILED, resultName = null,
            failure = failure,
        ))
    }

    private fun replace(task: DownloadState, persist: Boolean = true) {
        publish(downloads.value.map { if (it.id == task.id) task else it }, persist)
    }

    private fun publish(tasks: List<DownloadState>, persist: Boolean = true) {
        val retained = tasks.filter { it.active } + tasks.filterNot { it.active }.sortedByDescending { it.startedAt }.take(30)
        if (persist) history.edit { putString("history", Json.encodeToString(retained)) }
        mutableDownloads.value = retained
    }

    companion object {
        private val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var instance: DownloadRepository? = null

        @Synchronized
        fun get(application: Application): DownloadRepository =
            instance ?: DownloadRepository(application, ModuleRepository(application)).also { instance = it }
    }
}
