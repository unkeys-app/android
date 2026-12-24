package com.unkeys.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.unkeys.R
import com.unkeys.UnkeysApp
import com.unkeys.ui.MainActivity

/**
 * Keeps the app process alive with a progress notification while ONNX speech models
 * are being downloaded from Hugging Face.
 */
class ModelDownloadService : Service() {

    private var isForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val modelId = intent.getStringExtra(EXTRA_MODEL_ID)
                val app = application as UnkeysApp
                if (!modelId.isNullOrBlank()) {
                    app.modelManager.cancelDownload(modelId)
                } else {
                    app.modelManager.cancelAllDownloads()
                }
                stopSelfSafely()
            }

            ACTION_UPDATE -> {
                val modelId = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty()
                val modelName = intent.getStringExtra(EXTRA_MODEL_NAME).orEmpty()
                val doneMb = intent.getIntExtra(EXTRA_DONE_MB, 0)
                val totalMb = intent.getIntExtra(EXTRA_TOTAL_MB, 0)
                val progress = intent.getFloatExtra(EXTRA_PROGRESS, 0f).coerceIn(0f, 1f)
                val activeCount = intent.getIntExtra(EXTRA_ACTIVE_COUNT, 1)

                val notification = buildNotification(
                    modelId = modelId,
                    modelName = modelName,
                    doneMb = doneMb,
                    totalMb = totalMb,
                    progress = progress,
                    activeCount = activeCount,
                )
                promoteOrNotify(notification)
            }

            ACTION_STOP -> {
                stopSelfSafely()
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteOrNotify(notification: Notification) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!isForeground) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                isForeground = true
            } catch (_: Exception) {
                // On Android 12+ if background start is disallowed, still post best-effort notification
                runCatching { nm.notify(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { nm.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun stopSelfSafely() {
        isForeground = false
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun buildNotification(
        modelId: String,
        modelName: String,
        doneMb: Int,
        totalMb: Int,
        progress: Float,
        activeCount: Int,
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val cancelIntent = Intent(this, ModelDownloadService::class.java).apply {
            action = ACTION_CANCEL
            if (activeCount == 1 && modelId.isNotEmpty()) {
                putExtra(EXTRA_MODEL_ID, modelId)
            }
        }
        val cancelPi = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (activeCount > 1) {
            getString(R.string.notif_downloading_multiple, activeCount)
        } else {
            getString(R.string.notif_downloading_model, modelName.ifBlank { getString(R.string.app_name) })
        }
        val pct = (progress * 100f).toInt().coerceIn(0, 100)
        val content = if (totalMb > 0) {
            "$pct% · ${getString(R.string.download_progress, doneMb, totalMb)}"
        } else {
            "$pct%"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ui_download)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, pct, totalMb <= 0)
            .setContentIntent(openPi)
            .addAction(0, getString(R.string.action_cancel), cancelPi)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notif_channel_downloads_desc)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "model_downloads"
        private const val NOTIFICATION_ID = 4102

        const val ACTION_UPDATE = "com.unkeys.action.DOWNLOAD_UPDATE"
        const val ACTION_STOP = "com.unkeys.action.DOWNLOAD_STOP"
        const val ACTION_CANCEL = "com.unkeys.action.DOWNLOAD_CANCEL"

        const val EXTRA_MODEL_ID = "model_id"
        const val EXTRA_MODEL_NAME = "model_name"
        const val EXTRA_DONE_MB = "done_mb"
        const val EXTRA_TOTAL_MB = "total_mb"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_ACTIVE_COUNT = "active_count"

        fun updateProgress(
            context: Context,
            modelId: String,
            modelName: String,
            doneMb: Int,
            totalMb: Int,
            progress: Float,
            activeCount: Int,
        ) {
            val intent = Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_MODEL_ID, modelId)
                putExtra(EXTRA_MODEL_NAME, modelName)
                putExtra(EXTRA_DONE_MB, doneMb)
                putExtra(EXTRA_TOTAL_MB, totalMb)
                putExtra(EXTRA_PROGRESS, progress)
                putExtra(EXTRA_ACTIVE_COUNT, activeCount)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Fallback safely if OS rejects FGS launch
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }
    }
}
