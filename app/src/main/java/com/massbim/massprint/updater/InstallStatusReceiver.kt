package com.massbim.massprint.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface PackageInstallEvent {
    data class PendingUserAction(val confirmIntent: Intent) : PackageInstallEvent
    data object Success : PackageInstallEvent
    data class Failure(val statusCode: Int, val message: String) : PackageInstallEvent
}

object UpdaterInstallBus {
    private val _events = MutableSharedFlow<PackageInstallEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PackageInstallEvent> = _events.asSharedFlow()

    fun emit(event: PackageInstallEvent) {
        _events.tryEmit(event)
    }
}

/**
 * Non-exported receiver for PackageInstaller.Session commit callbacks.
 */
class InstallStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != ACTION_INSTALL_STATUS) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        val rawMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java,
                )
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { context.startActivity(confirmIntent) } catch (_: Throwable) {}
                    UpdaterInstallBus.emit(PackageInstallEvent.PendingUserAction(confirmIntent))
                } else {
                    UpdaterInstallBus.emit(
                        PackageInstallEvent.Failure(
                            statusCode = status,
                            message = "Dialog konfirmasi pemasangan sistem tidak tersedia.",
                        ),
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                GitHubAppUpdater.cleanupUpdateCacheDir(context.cacheDir)
                UpdaterInstallBus.emit(PackageInstallEvent.Success)
            }

            else -> {
                UpdaterInstallBus.emit(
                    PackageInstallEvent.Failure(
                        statusCode = status,
                        message = mapInstallErrorMessage(status, rawMsg),
                    ),
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.massbim.massprint.ACTION_APK_INSTALL_STATUS"

        fun mapInstallErrorMessage(status: Int, rawMessage: String): String {
            return when (status) {
                PackageInstaller.STATUS_FAILURE_ABORTED ->
                    "Pemasangan pembaruan dibatalkan oleh pengguna."
                PackageInstaller.STATUS_FAILURE_BLOCKED ->
                    "Pemasangan diblokir oleh kebijakan keamanan perangkat."
                PackageInstaller.STATUS_FAILURE_CONFLICT ->
                    "Tanda tangan APK tidak cocok dengan aplikasi terpasang. Pasang manual dari GitHub Releases."
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                    "Berkas pembaruan tidak kompatibel dengan perangkat atau versi Android ini."
                PackageInstaller.STATUS_FAILURE_INVALID ->
                    "Berkas APK pembaruan rusak atau tidak valid."
                PackageInstaller.STATUS_FAILURE_STORAGE ->
                    "Penyimpanan perangkat penuh. Kosongkan ruang lalu coba lagi."
                else -> rawMessage.ifBlank {
                    "Pemasangan pembaruan gagal (kode $status)."
                }
            }
        }
    }
}
