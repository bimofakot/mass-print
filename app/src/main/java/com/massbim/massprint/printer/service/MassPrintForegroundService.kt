package com.massbim.massprint.printer.service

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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.massbim.massprint.MainActivity
import com.massbim.massprint.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Foreground Service (foregroundServiceType="connectedDevice") that keeps active
 * USB/Bluetooth/Wi-Fi hardware print transfers alive and provides a "Batalkan Cetak"
 * notification action + PARTIAL_WAKE_LOCK released deterministically in finally/onDestroy.
 */
class MassPrintForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_PRINT -> {
                _cancelRequests.tryEmit(Unit)
                releaseWakeLockSafely()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_PRINT -> {
                releaseWakeLockSafely()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Mencetak Dokumen"
                val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: "Menyiapkan Halaman..."
                val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0)?.coerceIn(0, 100) ?: 0
                val ongoing = intent?.getBooleanExtra(EXTRA_ONGOING, true) ?: true

                acquireWakeLockIfNeeded()
                val notification = buildNotification(
                    title = title,
                    detail = detail,
                    progress = progress,
                    ongoing = ongoing,
                )
                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLockSafely()
        super.onDestroy()
    }

    private fun acquireWakeLockIfNeeded() {
        if (wakeLock?.isHeld == true) return
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L) // 10 min safety cap
            }
            wakeLock = lock
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLockSafely() {
        try {
            wakeLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        } catch (_: Throwable) {
            // Ignore double-release edge cases
        } finally {
            wakeLock = null
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_print_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notif_channel_print_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(
        title: String,
        detail: String,
        progress: Int,
        ongoing: Boolean,
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val immutableFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openPending = PendingIntent.getActivity(this, 4100, openAppIntent, immutableFlags)

        val cancelIntent = Intent(this, MassPrintForegroundService::class.java).apply {
            action = ACTION_CANCEL_PRINT
        }
        val cancelPending = PendingIntent.getService(this, 4101, cancelIntent, immutableFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(openPending)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0)
            .apply {
                if (ongoing) {
                    addAction(
                        0,
                        getString(R.string.action_cancel_print),
                        cancelPending,
                    )
                }
            }
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "mass_print_jobs"
        private const val NOTIFICATION_ID = 4040
        private const val WAKE_LOCK_TAG = "MassPrint:ConnectedDeviceWakeLock"

        const val ACTION_UPDATE_PROGRESS = "com.massbim.massprint.action.UPDATE_PRINT_PROGRESS"
        const val ACTION_STOP_PRINT = "com.massbim.massprint.action.STOP_PRINT_SERVICE"
        const val ACTION_CANCEL_PRINT = "com.massbim.massprint.action.CANCEL_PRINT_FROM_NOTIF"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_DETAIL = "extra_detail"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_ONGOING = "extra_ongoing"

        private val _cancelRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val cancelRequests: SharedFlow<Unit> = _cancelRequests.asSharedFlow()

        fun startOrUpdate(
            context: Context,
            title: String,
            detail: String,
            progressPercent: Int,
            ongoing: Boolean = true,
        ) {
            try {
                val intent = Intent(context, MassPrintForegroundService::class.java).apply {
                    action = ACTION_UPDATE_PROGRESS
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_DETAIL, detail)
                    putExtra(EXTRA_PROGRESS, progressPercent)
                    putExtra(EXTRA_ONGOING, ongoing)
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Throwable) {}
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, MassPrintForegroundService::class.java).apply {
                    action = ACTION_STOP_PRINT
                }
                context.startService(intent)
            } catch (_: Throwable) {}
        }
    }
}
