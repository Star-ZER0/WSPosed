package org.lsposed.manager.ui.viewmodel

import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.data.io.BoundedStreams
import org.lsposed.manager.data.io.managerMessage
import org.lsposed.manager.data.io.managerString
import org.lsposed.manager.data.model.ManagerEffect

internal class LogCoordinator(
    private val runner: ManagerOperationRunner,
    private val exporter: ExportCoordinator,
) {
    fun refreshLogs(verbose: Boolean) = runner.operation(showBusy = false) {
        runner.state.update {
            it.copy(
                logLoading = true,
                logFailure = null,
                logVerbose = verbose,
                logText = if (it.logVerbose == verbose) it.logText else "",
                logLoaded = it.logVerbose == verbose && it.logLoaded,
            )
        }
        try {
            val text = readLog(verbose)
            runner.state.update { it.copy(logText = text, logLoaded = true) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            runner.state.update { it.copy(logFailure = error.managerMessage(runner.context) ?: error.javaClass.simpleName) }
        } finally {
            runner.state.update { it.copy(logLoading = false) }
        }
    }

    fun clearLogs(verbose: Boolean) = runner.operation {
        check(runner.requireWritable().clearLogs(verbose)) { runner.context.managerString(R.string.ui_clear_failed) }
        runner.state.update { it.copy(logText = "", logVerbose = verbose, logLoaded = true, logFailure = null) }
    }

    fun shareLogs() = exporter.exportGenerated("logs", "zip", "application/zip") { target ->
        runner.writeFd(target) { runner.requireClient().exportLogs(it) }
    }

    fun sendBugReport(description: String) = runner.operation {
        val current = runner.state.value
        val context = runner.context
        val logs = if (current.frameworkAvailable) {
            readLog(current.logVerbose)
        } else {
            context.managerString(R.string.ui_report_logs_unavailable)
        }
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
        runner.effects.send(
            ManagerEffect.Launch(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, context.managerString(R.string.ui_report_subject))
                        putExtra(Intent.EXTRA_TEXT, body)
                    },
                    context.managerString(R.string.ui_report),
                ),
            ),
        )
    }

    fun dumpHookDebugInfo() = runner.operation {
        val path = runner.requireWritable().exportDiagnostics()
        check(!path.isNullOrBlank()) { runner.context.managerString(R.string.ui_dump_failed) }
        runner.effects.send(ManagerEffect.Feedback(runner.context.managerString(R.string.ui_dump_done, path)))
    }

    private fun readLog(verbose: Boolean): String = runner.requireClient().log(verbose)?.use { fd ->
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

    companion object {
        private const val LOG_PREVIEW_BYTES = 256 * 1024
    }
}
