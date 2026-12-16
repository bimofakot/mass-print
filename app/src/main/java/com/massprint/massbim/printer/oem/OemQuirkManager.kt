package com.massprint.massbim.printer.oem

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.massprint.massbim.core.workspace.AppVersionInfo
import com.massprint.massbim.printer.model.DiscoveredPrinter
import java.util.Locale

enum class OemFamily(val label: String) {
    COLOR_OS_BBK("OPPO / Vivo / Realme / OnePlus / iQOO"),
    XIAOMI_HYPEROS_MIUI("Xiaomi / Redmi / POCO (HyperOS / MIUI)"),
    SAMSUNG_ONE_UI("Samsung Galaxy (One UI)"),
    STANDARD_ANDROID("Android Standar"),
}

enum class OemShortcutAction {
    OPEN_OTG_SETTINGS,
    OPEN_BATTERY_OPTIMIZATION,
    OPEN_APP_DETAILS,
    NONE,
}

data class OemQuirkProfile(
    val family: OemFamily,
    val manufacturerDisplay: String,
    val title: String,
    val badgeLabel: String,
    val summary: String,
    val steps: List<String>,
    val primaryActionLabel: String?,
    val primaryAction: OemShortcutAction,
    val secondaryActionLabel: String? = null,
    val secondaryAction: OemShortcutAction = OemShortcutAction.NONE,
    val usbStabilizationDelayMs: Long = 0L,
)

/**
 * Detects vendor-specific Android quirks for USB OTG power cutoffs, MIUI/HyperOS battery
 * restrictions, and Samsung USB endpoint stabilization, and provides safe settings shortcuts.
 */
object OemQuirkManager {

    private val bbkBrands = setOf("oppo", "vivo", "realme", "oneplus", "iqoo")
    private val xiaomiBrands = setOf("xiaomi", "redmi", "poco")

    fun inspectDevice(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): OemQuirkProfile {
        val mfgLower = manufacturer.trim().lowercase(Locale.US)
        val brandLower = brand.trim().lowercase(Locale.US)
        val combined = "$mfgLower $brandLower"
        val displayMfg = listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .ifBlank { "Perangkat Android" }

        return when {
            bbkBrands.any { combined.contains(it) } -> OemQuirkProfile(
                family = OemFamily.COLOR_OS_BBK,
                manufacturerDisplay = displayMfg,
                title = "Aktifkan Koneksi OTG (${manufacturer.ifBlank { brand }})",
                badgeLabel = "Perhatian OTG",
                summary = "HP OPPO, Vivo, Realme, OnePlus, dan iQOO mematikan daya port USB OTG secara otomatis bila tidak dipakai 10 menit.",
                steps = listOf(
                    "Ketuk tombol Buka Pengaturan OTG di bawah (atau buka Pengaturan → Pengaturan Tambahan / Perangkat Terhubung).",
                    "Aktifkan sakelar Koneksi OTG sebelum mencolokkan kabel printer.",
                    "Jika printer terputus setelah jeda lama, aktifkan kembali sakelar OTG lalu tekan Segarkan USB.",
                ),
                primaryActionLabel = "Buka Pengaturan OTG",
                primaryAction = OemShortcutAction.OPEN_OTG_SETTINGS,
                secondaryActionLabel = "Info Aplikasi",
                secondaryAction = OemShortcutAction.OPEN_APP_DETAILS,
                usbStabilizationDelayMs = 0L,
            )

            xiaomiBrands.any { combined.contains(it) } -> OemQuirkProfile(
                family = OemFamily.XIAOMI_HYPEROS_MIUI,
                manufacturerDisplay = displayMfg,
                title = "Panduan Baterai & Pasang (${manufacturer.ifBlank { brand }})",
                badgeLabel = "HyperOS / MIUI",
                summary = "HyperOS dan MIUI dapat membatasi proses kirim latar belakang saat layar redup serta meminta izin ekstra saat pemasangan APK pembaruan.",
                steps = listOf(
                    "Buka Info Aplikasi → Penghemat Baterai → pilih Tidak Ada Pembatasan agar pengiriman halaman panjang tidak terpotong.",
                    "Untuk Bluetooth Thermal, aktifkan Mulai Otomatis bila tersedia di halaman keamanan aplikasi.",
                    if (sdkInt >= Build.VERSION_CODES.O) {
                        "Saat memperbarui aplikasi, izinkan pemasangan dari sumber Mass Print dan konfirmasi dialog keamanan MIUI selama 10 detik."
                    } else {
                        "Pastikan opsi Sumber Tidak Dikenal aktif di Pengaturan Keamanan saat memperbarui APK."
                    },
                ),
                primaryActionLabel = "Atur Baterai Aplikasi",
                primaryAction = OemShortcutAction.OPEN_BATTERY_OPTIMIZATION,
                secondaryActionLabel = "Buka Detail Aplikasi",
                secondaryAction = OemShortcutAction.OPEN_APP_DETAILS,
                usbStabilizationDelayMs = 0L,
            )

            mfgLower.contains("samsung") || brandLower.contains("samsung") -> OemQuirkProfile(
                family = OemFamily.SAMSUNG_ONE_UI,
                manufacturerDisplay = displayMfg,
                title = "Stabilisasi USB Samsung One UI Aktif",
                badgeLabel = "Jeda 150 ms Aktif",
                summary = "Mass Print otomatis menambahkan jeda stabilisasi 150 ms setelah klaim antarmuka USB Class 7 agar port USB-C Samsung mengenali endpoint printer dengan stabil.",
                steps = listOf(
                    "Tidak perlu pengaturan khusus — jeda stabilisasi 150 ms berjalan otomatis setiap Anda mencetak via kabel OTG.",
                    "Gunakan adaptor USB-C ke USB-A yang mendukung transfer data (bukan kabel charger saja).",
                    "Jika muncul dialog sistem USB saat kabel dicolok, centang Selalu buka Mass Print lalu ketuk OK.",
                ),
                primaryActionLabel = "Buka Detail Aplikasi",
                primaryAction = OemShortcutAction.OPEN_APP_DETAILS,
                usbStabilizationDelayMs = 150L,
            )

            else -> OemQuirkProfile(
                family = OemFamily.STANDARD_ANDROID,
                manufacturerDisplay = displayMfg,
                title = "Konfigurasi Android Standar Optimal",
                badgeLabel = "Siap Cetak",
                summary = "Perangkat ini menggunakan manajemen USB Host dan Bluetooth bawaan Android tanpa pembatasan port OTG khusus.",
                steps = listOf(
                    "Untuk USB: pastikan adaptor OTG terhubung erat dan pilih Izinkan saat pop-up izin USB muncul.",
                    "Untuk Bluetooth Thermal: pasangkan (pair) printer di menu Bluetooth HP terlebih dahulu jika belum muncul.",
                    "Untuk Wi-Fi IPP: pastikan HP dan printer terhubung ke jaringan Wi-Fi yang sama.",
                ),
                primaryActionLabel = "Detail Izin Aplikasi",
                primaryAction = OemShortcutAction.OPEN_APP_DETAILS,
                usbStabilizationDelayMs = 0L,
            )
        }
    }

    fun buildCandidateIntents(
        context: Context,
        action: OemShortcutAction,
    ): List<Intent> {
        val pkgName = context.packageName
        return when (action) {
            OemShortcutAction.OPEN_OTG_SETTINGS -> listOf(
                Intent().setComponent(
                    ComponentName("com.android.settings", "com.android.settings.Settings\$OtgSettingsActivity"),
                ),
                Intent().setComponent(
                    ComponentName("com.coloros.settings", "com.coloros.settings.feature.othersettings.OtgSettingsActivity"),
                ),
                Intent().setComponent(
                    ComponentName("com.oplus.settings", "com.oplus.settings.feature.othersettings.OtgSettingsActivity"),
                ),
                Intent().setComponent(
                    ComponentName("com.vivo.settings", "com.vivo.settings.VivoOtgSettingsActivity"),
                ),
                Intent(Settings.ACTION_WIRELESS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )

            OemShortcutAction.OPEN_BATTERY_OPTIMIZATION -> listOf(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", pkgName, null)
                },
                Intent(Settings.ACTION_SETTINGS),
            )

            OemShortcutAction.OPEN_APP_DETAILS -> listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", pkgName, null)
                },
                Intent(Settings.ACTION_SETTINGS),
            )

            OemShortcutAction.NONE -> emptyList()
        }.map { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchShortcut(context: Context, action: OemShortcutAction): Boolean {
        val candidates = buildCandidateIntents(context, action)
        val pm = context.packageManager
        for (candidate in candidates) {
            val resolved = runCatching { pm.resolveActivity(candidate, 0) }.getOrNull()
            if (resolved != null) {
                val started = runCatching {
                    context.startActivity(candidate)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        return false
    }

    fun buildFullDiagnosticsReport(
        usbPrinters: List<DiscoveredPrinter>,
        bluetoothPrinters: List<DiscoveredPrinter>,
        wifiPrinters: List<DiscoveredPrinter>,
        cachedDriverCount: Int,
        workspaceCacheLabel: String,
        hasCrashReport: Boolean,
        versionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
        versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
    ): String {
        val quirk = inspectDevice()
        return buildString {
            appendLine("=== Diagnostik Teknis Mass Print v$versionName ($versionCode) ===")
            appendLine("Perangkat      : ${Build.MANUFACTURER} ${Build.MODEL} (${Build.BRAND})")
            appendLine("Sistem Android : Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Profil OEM     : ${quirk.family.label} [${quirk.badgeLabel}]")
            if (quirk.usbStabilizationDelayMs > 0L) {
                appendLine("Jeda USB       : ${quirk.usbStabilizationDelayMs} ms (aktif otomatis)")
            }
            appendLine("Cache Driver   : $cachedDriverCount profil offline")
            appendLine("Cache Dokumen  : $workspaceCacheLabel")
            appendLine("Log Crash      : ${if (hasCrashReport) "Tersedia (cacheDir/last_crash.txt)" else "Tidak ada"}")
            appendLine()
            appendLine("USB OTG Class 7 (${usbPrinters.size}):")
            if (usbPrinters.isEmpty()) {
                appendLine("  - (tidak ada printer USB terdeteksi)")
            } else {
                usbPrinters.forEach { p ->
                    val vidHex = p.vendorId?.let { "0x${it.toString(16).uppercase(Locale.US).padStart(4, '0')}" } ?: "-"
                    val pidHex = p.productId?.let { "0x${it.toString(16).uppercase(Locale.US).padStart(4, '0')}" } ?: "-"
                    appendLine("  - ${p.displayName} | VID=$vidHex PID=$pidHex | proto=${p.protocolFamily.label} | CMD=${p.commandSets.joinToString(",")}")
                }
            }
            appendLine("Bluetooth (${bluetoothPrinters.size}):")
            if (bluetoothPrinters.isEmpty()) {
                appendLine("  - (belum dipindai / tidak ada perangkat)")
            } else {
                bluetoothPrinters.forEach { p ->
                    appendLine("  - ${p.displayName} | ${p.protocolFamily.label}")
                }
            }
            appendLine("Wi-Fi IPP (${wifiPrinters.size}):")
            if (wifiPrinters.isEmpty()) {
                appendLine("  - (belum dipindai / tidak ada perangkat)")
            } else {
                wifiPrinters.forEach { p ->
                    appendLine("  - ${p.displayName} | ${p.wifiHost}:${p.wifiPort ?: 631}")
                }
            }
        }.trimEnd()
    }
}
