package com.massbim.massprint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massbim.massprint.core.ui.theme.ThemeMode
import com.massbim.massprint.core.workspace.AppSettingsState
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.core.workspace.ChangelogCatalog
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintQuality
import com.massbim.massprint.core.workspace.SettingsRepository
import com.massbim.massprint.printer.oem.OemFamily
import com.massbim.massprint.printer.oem.OemQuirkManager
import com.massbim.massprint.printer.oem.OemShortcutAction
import com.massbim.massprint.report.BugReportRepository
import com.massbim.massprint.report.BugReportSubmissionRequest
import com.massbim.massprint.report.BugReportSubmitOutcome
import com.massbim.massprint.report.BugReportTransport
import com.massbim.massprint.report.BugReportValidationResult
import com.massbim.massprint.report.CompressedBugAttachment
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsOemReportTest {

    @Test
    fun settingsRepositoryPersistsAtomicallyAndMigratesLegacyPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = File(context.cacheDir, "settings_repo_test_${System.nanoTime()}").apply { mkdirs() }
        val legacyPrefs = context.getSharedPreferences("test_legacy_ws_${System.nanoTime()}", Context.MODE_PRIVATE)
        legacyPrefs.edit()
            .putInt("theme_mode", ThemeMode.DARK.ordinal)
            .putBoolean("elderly_mode", true)
            .putBoolean("dynamic_color", true)
            .apply()

        try {
            val repo1 = SettingsRepository(filesDir = tempRoot, legacyPrefs = legacyPrefs)
            val initial = repo1.settingsFlow.value
            assertEquals(ThemeMode.DARK, initial.themeMode)
            assertTrue(initial.elderlyMode)
            assertTrue(initial.dynamicColor)
            assertTrue(repo1.getSettingsFile().exists())

            repo1.updateSettings {
                it.copy(
                    defaultPaperSize = PaperSize.F4,
                    defaultColorMode = PrintColorMode.MONOCHROME,
                    defaultQuality = PrintQuality.SHARP_PHOTO,
                    autoSmartGuardF4 = false,
                    autoKeepScreenOn = false,
                    autoDownloadDriverCdn = false,
                    lastSeenChangelogVersionCode = 600,
                )
            }

            // Re-open fresh repository from same filesDir
            val repo2 = SettingsRepository(filesDir = tempRoot, legacyPrefs = null)
            val reloaded = repo2.loadSettings()
            assertEquals(PaperSize.F4, reloaded.defaultPaperSize)
            assertEquals(PrintColorMode.MONOCHROME, reloaded.defaultColorMode)
            assertEquals(PrintQuality.SHARP_PHOTO, reloaded.defaultQuality)
            assertFalse(reloaded.autoSmartGuardF4)
            assertFalse(reloaded.autoKeepScreenOn)
            assertFalse(reloaded.autoDownloadDriverCdn)
            assertEquals(600, reloaded.lastSeenChangelogVersionCode)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun settingsRepositoryIgnoresLegacySimulationKeysGracefully() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = File(context.cacheDir, "settings_legacy_sim_${System.nanoTime()}").apply { mkdirs() }
        try {
            File(tempRoot, SettingsRepository.SETTINGS_FILE_NAME).writeText(
                """
                {
                  "schemaVersion": 1,
                  "simulationEnabled": true,
                  "selectedPrinter": "EPSON_L350_SIM",
                  "defaultPaperSize": "F4",
                  "defaultColorMode": "MONOCHROME"
                }
                """.trimIndent(),
            )
            val repo = SettingsRepository(filesDir = tempRoot, legacyPrefs = null)
            val loaded = repo.loadSettings()
            assertEquals(PaperSize.F4, loaded.defaultPaperSize)
            assertEquals(PrintColorMode.MONOCHROME, loaded.defaultColorMode)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun oemQuirkManagerDetectsBbkXiaomiSamsungAndStandard() {
        val oppo = OemQuirkManager.inspectDevice(manufacturer = "OPPO", brand = "OPPO", model = "CPH2477", sdkInt = 34)
        assertEquals(OemFamily.COLOR_OS_BBK, oppo.family)
        assertEquals(OemShortcutAction.OPEN_OTG_SETTINGS, oppo.primaryAction)

        val vivo = OemQuirkManager.inspectDevice(manufacturer = "vivo", brand = "iQOO", model = "I2218", sdkInt = 35)
        assertEquals(OemFamily.COLOR_OS_BBK, vivo.family)
        assertEquals(OemShortcutAction.OPEN_OTG_SETTINGS, vivo.primaryAction)

        val poco = OemQuirkManager.inspectDevice(manufacturer = "Xiaomi", brand = "POCO", model = "2311DRK48G", sdkInt = 34)
        assertEquals(OemFamily.XIAOMI_HYPEROS_MIUI, poco.family)
        assertEquals(OemShortcutAction.OPEN_BATTERY_OPTIMIZATION, poco.primaryAction)

        val samsung = OemQuirkManager.inspectDevice(manufacturer = "samsung", brand = "samsung", model = "SM-A546E", sdkInt = 35)
        assertEquals(OemFamily.SAMSUNG_ONE_UI, samsung.family)
        assertEquals(150L, samsung.usbStabilizationDelayMs)

        val pixel = OemQuirkManager.inspectDevice(manufacturer = "Google", brand = "google", model = "Pixel 8", sdkInt = 36)
        assertEquals(OemFamily.STANDARD_ANDROID, pixel.family)
    }

    @Test
    fun changelogCatalogSyncsVersionAndControlsOneTimeGreeting() {
        assertEquals(AppVersionInfo.CURRENT_VERSION_CODE, ChangelogCatalog.latestRelease.versionCode)
        assertEquals(AppVersionInfo.CURRENT_VERSION_NAME, ChangelogCatalog.latestRelease.versionName)
        assertTrue(ChangelogCatalog.shouldShowVersionGreeting(900, 800))
        assertFalse(ChangelogCatalog.shouldShowVersionGreeting(900, 900))
    }

    @Test
    fun bugReportValidatesMinimumWordsEmailAndCooldownAndCompressesImages() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheRoot = File(context.cacheDir, "bug_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            // Less than 10 words must fail
            val tooShort = BugReportRepository.validateReportInput(
                message = "Printer USB tidak terbaca di HP saya.",
                replyEmail = "",
                attachmentCount = 0,
            )
            assertTrue(tooShort is BugReportValidationResult.Invalid)

            // Invalid email fails
            val badEmail = BugReportRepository.validateReportInput(
                message = "Printer USB saya tidak terdeteksi saat kabel OTG dicolokkan ke HP Android.",
                replyEmail = "bukan-email",
                attachmentCount = 0,
            )
            assertTrue(badEmail is BugReportValidationResult.Invalid)

            // Cooldown calculation: 60s window
            val now = 1_700_000_060_000L
            assertEquals(45, BugReportRepository.calculateRemainingCooldownSec(now - 15_000L, now))
            assertEquals(0, BugReportRepository.calculateRemainingCooldownSec(now - 61_000L, now))

            // Compress large bitmap <= 1080px and <= 500 KB
            val largeBmp = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
            Canvas(largeBmp).drawColor(Color.CYAN)
            var capturedHeaders: Map<String, String> = emptyMap()
            var capturedFields: Map<String, String> = emptyMap()
            val fakeTransport = BugReportTransport { url, headers, fields, _ ->
                assertEquals(AppVersionInfo.REPORT_ENDPOINT, url)
                capturedHeaders = headers
                capturedFields = fields
                200 to "{\"ok\":true}"
            }
            val repo = BugReportRepository(cacheDir = cacheRoot, transport = fakeTransport)
            val compressed = repo.compressBitmapForTesting(largeBmp, "foto_printer.jpg")
            largeBmp.recycle()

            assertTrue(compressed.widthPx <= BugReportRepository.MAX_DIMENSION_PX)
            assertTrue(compressed.heightPx <= BugReportRepository.MAX_DIMENSION_PX)
            assertTrue(compressed.sizeBytes in 1L..BugReportRepository.MAX_IMAGE_BYTES.toLong())

            val outcome = repo.submitReport(
                BugReportSubmissionRequest(
                    categoryLabel = "Printer USB tidak terdeteksi",
                    message = "Printer USB Epson L350 saya tidak terdeteksi saat kabel OTG dihubungkan ke HP OPPO.",
                    replyEmail = "pengguna@example.com",
                    includeDeviceAndPrinterInfo = true,
                    deviceAndPrinterSummary = "OPPO CPH2477",
                    includeCrashLog = false,
                    crashLogText = null,
                    attachments = listOf(compressed),
                    versionName = "0.6.0",
                    versionCode = 600,
                ),
            )
            assertTrue(outcome is BugReportSubmitOutcome.Sent)
            assertEquals("massprint-android-v1", capturedHeaders["X-MassPrint-Client"])
            assertEquals("0.6.0", capturedHeaders["X-MassPrint-App-Version"])
            assertEquals("600", capturedHeaders["X-MassPrint-Version-Code"])
            assertEquals("OPPO CPH2477", capturedFields["deviceAndPrinterInfo"])

            // Offline IOException recommends email fallback
            val offlineRepo = BugReportRepository(
                cacheDir = cacheRoot,
                transport = BugReportTransport { _, _, _, _ -> throw IOException("Network unreachable") },
            )
            val offlineOutcome = offlineRepo.submitReport(
                BugReportSubmissionRequest(
                    categoryLabel = "Umum",
                    message = "Saat mencetak dokumen F4 bagian tanda tangan bawah masih terpotong sedikit.",
                    replyEmail = "",
                    includeDeviceAndPrinterInfo = false,
                    deviceAndPrinterSummary = "",
                    includeCrashLog = false,
                    crashLogText = null,
                    attachments = emptyList(),
                    versionName = "0.6.0",
                    versionCode = 600,
                ),
            )
            assertTrue(offlineOutcome is BugReportSubmitOutcome.Failed && offlineOutcome.recommendEmailFallback)
        } finally {
            cacheRoot.deleteRecursively()
        }
    }

    @Test
    fun crashRecoveryWritesSanitizedReportAndClearsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheRoot = File(context.cacheDir, "crash_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            assertFalse(CrashRecoveryManager.hasPendingCrashReport(cacheRoot))
            val ex = IllegalStateException("Gagal membuka /data/user/0/com.massbim.massprint/cache/secret.pdf")
            CrashRecoveryManager.writeCrashFile(
                cacheDir = cacheRoot,
                appName = "MassPrint",
                threadName = "main",
                throwable = ex,
                versionName = "0.6.0",
                versionCode = 600,
            )
            assertTrue(CrashRecoveryManager.hasPendingCrashReport(cacheRoot))
            val loaded = CrashRecoveryManager.readPendingCrashReport(cacheRoot)
            assertNotNull(loaded)
            assertTrue(loaded!!.summaryText.contains("IllegalStateException"))
            assertFalse(loaded.summaryText.contains("/data/user/0/"))

            CrashRecoveryManager.clearPendingCrashReport(cacheRoot)
            assertFalse(CrashRecoveryManager.hasPendingCrashReport(cacheRoot))
            assertNull(CrashRecoveryManager.readPendingCrashReport(cacheRoot))
        } finally {
            cacheRoot.deleteRecursively()
        }
    }
}
