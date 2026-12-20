package com.ritesh.smartdownloadaccelerator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future

class DownloadService : Service() {
    companion object {
        const val ACTION_START = "com.ritesh.smartdownloadaccelerator.START"
        const val ACTION_PAUSE = "com.ritesh.smartdownloadaccelerator.PAUSE"
        const val ACTION_RESUME = "com.ritesh.smartdownloadaccelerator.RESUME"
        const val ACTION_CANCEL = "com.ritesh.smartdownloadaccelerator.CANCEL"
        const val EXTRA_ID = "download_id"
        private const val CHANNEL_ID = "smart_downloads"
        private const val NOTIFICATION_ID = 401

        fun command(context: Context, action: String, id: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                this.action = action
                putExtra(EXTRA_ID, id)
            }
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
    }

    private val store by lazy { DownloadStore(this) }
    private val executor = Executors.newFixedThreadPool(2)
    private val jobs = ConcurrentHashMap<Long, Future<*>>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification("Preparing downloads…"))
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_START, ACTION_RESUME -> if (id > 0) startItem(id)
            ACTION_PAUSE -> if (id > 0) pauseItem(id)
            ACTION_CANCEL -> if (id > 0) cancelItem(id)
        }
        return START_NOT_STICKY
    }

    private fun startItem(id: Long) {
        if (jobs[id]?.isDone == false) return
        val item = store.get(id) ?: return
        store.updateStatus(id, "DOWNLOADING")
        val future = executor.submit {
            try {
                val latest = store.get(id) ?: return@submit
                val file = DownloadEngine.run(
                    this,
                    latest,
                    { store.get(id)?.status != "DOWNLOADING" },
                    { bytes, total ->
                        store.updateProgress(id, bytes, total)
                        updateNotification()
                    }
                )
                store.complete(id, file.absolutePath, file.length())
            } catch (e: InterruptedException) {
                if (store.get(id)?.status == "DOWNLOADING") store.updateStatus(id, "PAUSED", "Download paused.")
            } catch (e: Exception) {
                if (store.get(id)?.status == "DOWNLOADING") {
                    store.updateStatus(id, "FAILED", e.message ?: "Download failed.")
                }
            } finally {
                jobs.remove(id)
                finishIfIdle()
            }
        }
        jobs[id] = future
        updateNotification()
    }

    private fun pauseItem(id: Long) {
        store.updateStatus(id, "PAUSED", "Paused by user.")
        jobs.remove(id)?.cancel(true)
        finishIfIdle()
    }

    private fun cancelItem(id: Long) {
        store.updateStatus(id, "CANCELLED")
        jobs.remove(id)?.cancel(true)
        val item = store.get(id)
        if (item != null) {
            val root = getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: filesDir
            listOf("part", "merge", "seg0", "seg1", "seg2", "seg3", "seg4", "seg5", "seg6", "seg7")
                .forEach { File(root, "sda_" + id + "." + it).delete() }
        }
        finishIfIdle()
    }

    private fun finishIfIdle() {
        if (jobs.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            updateNotification()
        }
    }

    private fun updateNotification() {
        val count = jobs.size
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification(if (count == 0) "Download manager ready" else count.toString() + " active download(s)"))
    }

    private fun notification(message: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Smart Download Accelerator")
            .setContentText(message)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        jobs.values.forEach { it.cancel(true) }
        executor.shutdownNow()
        super.onDestroy()
    }
}
