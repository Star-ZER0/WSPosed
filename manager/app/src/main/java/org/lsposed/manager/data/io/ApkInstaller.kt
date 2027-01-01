package org.lsposed.manager.data.io

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.util.UUID
import org.lsposed.manager.R

/** PackageInstaller sessions also work when this APK is loaded into the shell process.
 * A manifest FileProvider is unavailable in that process, so never build an install URI for it.
 */
internal class ApkInstaller(
    private val context: Context,
    private val launch: (Intent) -> Unit,
    private val completed: (Boolean, String) -> Unit,
) : AutoCloseable {
    private val receivers = mutableSetOf<BroadcastReceiver>()

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun install(file: File) {
        require(file.extension.equals("apk", true)) { context.managerString(R.string.ui_select_apk) }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        val sessionId = installer.createSession(params)
        val action = "org.lsposed.manager.INSTALL_RESULT.${UUID.randomUUID()}"
        lateinit var callback: BroadcastReceiver
        callback = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != action) return
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    @Suppress("DEPRECATION")
                    val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (confirmation != null) {
                        launch(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } else {
                        finish(false, context.managerString(R.string.ui_no_confirmation))
                    }
                } else {
                    finish(
                        status == PackageInstaller.STATUS_SUCCESS,
                        if (status == PackageInstaller.STATUS_SUCCESS) {
                            context.managerString(R.string.ui_success)
                        } else {
                            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: context.managerString(R.string.ui_install_status, status)
                        },
                    )
                }
            }

            private fun finish(success: Boolean, message: String) {
                remove(callback)
                completed(success, message)
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(callback, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            } else {
                // ContextCompat's pre-33 private permission belongs to the APK package and is
                // absent when running as the shell host. The random, package-scoped result
                // action below is delivered through our own PendingIntent instead.
                @Suppress("DEPRECATION")
                context.registerReceiver(callback, IntentFilter(action))
            }
            synchronized(receivers) { receivers += callback }
            val resultIntent = Intent(action).setPackage(context.packageName)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                resultIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { output ->
                    file.inputStream().use { input -> BoundedStreams.copy(input, output, MAX_APK_BYTES) }
                    session.fsync(output)
                }
                session.commit(pendingIntent.intentSender)
            }
        } catch (error: Exception) {
            remove(callback)
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
    }

    private fun remove(receiver: BroadcastReceiver) {
        synchronized(receivers) {
            if (receivers.remove(receiver)) context.unregisterReceiver(receiver)
        }
    }

    override fun close() {
        synchronized(receivers) {
            receivers.toList().forEach { context.unregisterReceiver(it) }
            receivers.clear()
        }
    }

    companion object {
        const val MAX_APK_BYTES = 256L * 1024 * 1024
    }
}
