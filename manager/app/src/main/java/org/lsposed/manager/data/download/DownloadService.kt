// Adapted from BakaSU DownloadService (GPL-3.0), Hanhan_awa, 826956800.
package org.lsposed.manager.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.lsposed.manager.R
import org.lsposed.manager.data.io.managerString

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val queue by lazy { DownloadRepository.get(application) }
    private var observer: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("downloads", managerString(R.string.ui_downloads), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val builder = Notification.Builder(this, "downloads")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(managerString(R.string.ui_downloading))
            .setOnlyAlertOnce(true).setOngoing(true)
        ServiceCompat.startForeground(this, 1, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        observer?.cancel()
        observer = scope.launch {
            queue.downloads.map { tasks ->
                val task = tasks.firstOrNull { it.status == DownloadStatus.DOWNLOADING } ?: tasks.firstOrNull { it.active }
                task?.let { it.asset.name to it.fraction?.let { fraction -> (fraction * 100).toInt() } }
            }.distinctUntilChanged().collect { progress ->
                if (progress == null) {
                    stopSelfResult(startId)
                    return@collect
                }
                ServiceCompat.startForeground(
                    this@DownloadService,
                    1,
                    builder.setContentText(progress.first)
                        .setProgress(100, progress.second ?: 0, progress.second == null).build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            }
        }
        queue.runPending(scope)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        queue.interrupt()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
