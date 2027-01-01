package org.lsposed.manager.ui.viewmodel

import android.net.Uri
import java.io.File
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadRepository
import org.lsposed.manager.data.io.BoundedStreams
import org.lsposed.manager.data.io.managerString
import org.lsposed.manager.data.model.ManagerEffect

internal class ExportCoordinator(
    private val runner: ManagerOperationRunner,
    private val downloads: DownloadRepository,
) {
    private var pendingExport: File? = null
    private var pendingDownload: String? = null

    fun exportGenerated(prefix: String, extension: String, mime: String, create: (File) -> Unit) = runner.operation {
        runner.requireWritable()
        val file = runner.exportFile(prefix, extension)
        try {
            create(file)
            clearPendingExport()
            pendingExport = file
            runner.effects.send(ManagerEffect.ExportDocument(file.name, mime))
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    fun exportDownload(id: String) = runner.operation {
        clearPendingExport()
        val file = downloads.beginExport(id)
        val mime = if (file.endsWith(".apk")) "application/vnd.android.package-archive" else "application/zip"
        pendingDownload = id
        runner.effects.send(ManagerEffect.ExportDocument(file, mime))
    }

    fun clearPendingExport() {
        pendingDownload?.let(downloads::endExport)
        pendingDownload = null
        pendingExport?.delete()
        pendingExport = null
    }

    fun cancelExport() = runner.operation(showBusy = false) { clearPendingExport() }

    fun saveExport(uri: Uri) = runner.operation {
        try {
            val file = pendingDownload?.let { downloads.verifiedFile(it) }
                ?: requireNotNull(pendingExport) { runner.context.managerString(R.string.ui_no_export) }
            val output = requireNotNull(runner.context.contentResolver.openOutputStream(uri, "wt")) {
                runner.context.managerString(R.string.ui_export_write)
            }
            output.use { destination -> file.inputStream().use { BoundedStreams.copy(it, destination, MAX_EXPORT_BYTES) } }
            runner.effects.send(ManagerEffect.Feedback(runner.context.managerString(R.string.ui_exported)))
        } finally {
            clearPendingExport()
        }
    }

    companion object {
        private const val MAX_EXPORT_BYTES = 512L * 1024 * 1024
    }
}
