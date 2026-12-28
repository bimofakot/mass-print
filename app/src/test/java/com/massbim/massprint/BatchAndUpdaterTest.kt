package com.massbim.massprint

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import com.massbim.massprint.batch.BatchExecutionOutcome
import com.massbim.massprint.batch.BatchItemExecutor
import com.massbim.massprint.batch.BatchItemStatus
import com.massbim.massprint.batch.BatchPrintQueueManager
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.core.workspace.DemoDocuments
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.HistoryRepository
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.PrinterProtocolFamily
import com.massbim.massprint.printer.model.PrinterTransport
import com.massbim.massprint.updater.ApkInstallerDelegate
import com.massbim.massprint.updater.AppUpdatePhase
import com.massbim.massprint.updater.GitHubAppUpdater
import com.massbim.massprint.updater.InstallStatusReceiver
import com.massbim.massprint.updater.UpdaterNetworkTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatchAndUpdaterTest {

    @Test
    fun batchQueueExecutesMixedDocsSequentiallyAndRecordsHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = File(context.cacheDir, "batch_seq_test_${System.nanoTime()}").apply { mkdirs() }
        val workspace = DocumentWorkspace(context)
        val historyRepo = HistoryRepository(filesDir = tempRoot, legacyPrefs = null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        try {
            val executedIds = mutableListOf<String>()
            val executor = BatchItemExecutor { item, _, onProgress ->
                executedIds.add(item.document.id)
                onProgress(0.4f, "Merender strip")
                delay(15)
                onProgress(0.9f, "Mengirim ke printer")
                BatchExecutionOutcome.Success(
                    printerName = "Printer Inkjet USB",
                    totalPagesPrinted = item.document.pageCount * item.config.copies,
                    detailMessage = "Selesai",
                )
            }

            val manager = BatchPrintQueueManager(
                workspace = workspace,
                historyRepository = historyRepo,
                executor = executor,
                scope = scope,
            )

            val resiDoc = PrintDocument(
                id = "resi_doc_1",
                title = "Resi Marketplace J&T",
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = PaperSize.A6,
                pages = DemoDocuments.foto4x6.pages,
            )

            val added = manager.enqueueDocuments(
                documents = listOf(
                    DemoDocuments.invoiceA4,
                    DemoDocuments.foto4x6,
                    resiDoc,
                ),
            )
            assertEquals(3, added.size)
            assertEquals(PaperSize.A6, manager.uiState.value.items[1].config.paperSize)
            assertEquals(PaperSize.A6, manager.uiState.value.items[2].config.paperSize)

            // Reorder item 2 up and adjust copies on item 0
            manager.moveItem(added[1].id, -1)
            assertEquals(added[1].id, manager.uiState.value.items[0].id)
            manager.moveItem(added[1].id, 1) // restore original order
            manager.updateItemConfig(added[0].id) { it.copy(copies = 2, colorMode = PrintColorMode.MONOCHROME) }

            manager.startBatch(
                hardwarePrinter = sampleHardwarePrinter(),
            )

            withTimeout(5_000) {
                manager.uiState.first { !it.isRunning && it.completedCount == 3 }
            }

            assertEquals(
                listOf(DemoDocuments.invoiceA4.id, DemoDocuments.foto4x6.id, resiDoc.id),
                executedIds,
            )
            assertEquals(3, historyRepo.historyFlow.value.size)
            assertEquals(1f, manager.uiState.value.overallProgress, 0.01f)
            assertTrue(manager.uiState.value.items.all { it.status == BatchItemStatus.COMPLETED })
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun batchQueueSupportsPerItemActiveCancellationAndContinuesNextItem() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = File(context.cacheDir, "batch_cancel_item_${System.nanoTime()}").apply { mkdirs() }
        val workspace = DocumentWorkspace(context)
        val historyRepo = HistoryRepository(filesDir = tempRoot, legacyPrefs = null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        try {
            val firstStarted = CompletableDeferred<Unit>()
            val holdFirstItem = CompletableDeferred<Unit>()

            val executor = BatchItemExecutor { item, _, onProgress ->
                if (item.document.id == DemoDocuments.invoiceA4.id) {
                    onProgress(0.3f, "Mencetak dokumen 1")
                    firstStarted.complete(Unit)
                    try {
                        holdFirstItem.await()
                    } catch (c: CancellationException) {
                        throw c
                    }
                }
                onProgress(0.8f, "Mencetak dokumen 2")
                BatchExecutionOutcome.Success(
                    printerName = "Printer Inkjet USB",
                    totalPagesPrinted = item.document.pageCount,
                    detailMessage = "Selesai item 2",
                )
            }

            val manager = BatchPrintQueueManager(
                workspace = workspace,
                historyRepository = historyRepo,
                executor = executor,
                scope = scope,
            )

            val items = manager.enqueueDocuments(listOf(DemoDocuments.invoiceA4, DemoDocuments.foto4x6))
            manager.startBatch(hardwarePrinter = sampleHardwarePrinter())

            withTimeout(5_000) { firstStarted.await() }
            // Cancel only the active PRINTING item -> item 2 must still complete
            manager.cancelItem(items[0].id)

            withTimeout(5_000) {
                manager.uiState.first { !it.isRunning && it.items[1].status == BatchItemStatus.COMPLETED }
            }

            assertEquals(BatchItemStatus.CANCELLED, manager.uiState.value.items[0].status)
            assertEquals(BatchItemStatus.COMPLETED, manager.uiState.value.items[1].status)
            assertEquals(1, historyRepo.historyFlow.value.size)

            // Retry cancelled item moves it back to QUEUED
            manager.retryItem(items[0].id)
            assertEquals(BatchItemStatus.QUEUED, manager.uiState.value.items[0].status)
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun batchQueueCancelAllAndWorkspaceProtectJobPreventPrematureDeletion() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = File(context.cacheDir, "batch_cancel_all_${System.nanoTime()}").apply { mkdirs() }
        val workspace = DocumentWorkspace(context)
        val historyRepo = HistoryRepository(filesDir = tempRoot, legacyPrefs = null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        try {
            val batchJobId = workspace.newJobId()
            val protectedFile = workspace.createWorkingFile(batchJobId, "batch_doc.pdf").apply {
                writeText("PDF content")
            }
            val otherJobId = workspace.newJobId()
            val unprotectedFile = workspace.createWorkingFile(otherJobId, "stale_doc.pdf").apply {
                writeText("Stale content")
            }

            val doc1 = DemoDocuments.invoiceA4.copy(id = "protected_1", workspaceJobId = batchJobId)
            val doc2 = DemoDocuments.suratDinasF4.copy(id = "protected_2", workspaceJobId = batchJobId)

            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val executor = BatchItemExecutor { _, _, _ ->
                started.complete(Unit)
                gate.await()
                BatchExecutionOutcome.Success("Sim", 1, "OK")
            }

            val manager = BatchPrintQueueManager(
                workspace = workspace,
                historyRepository = historyRepo,
                executor = executor,
                scope = scope,
            )
            val items = manager.enqueueDocuments(listOf(doc1, doc2))

            // Cleanup targeting unrelated active job must keep protectedFile intact
            workspace.cleanupOldJobs(keepJobId = "another_active_preview")
            assertTrue(protectedFile.exists())
            assertFalse(unprotectedFile.exists())

            manager.startBatch(hardwarePrinter = sampleHardwarePrinter())
            withTimeout(5_000) { started.await() }
            manager.cancelAll()

            withTimeout(5_000) {
                manager.uiState.first { !it.isRunning && it.queuedCount == 0 }
            }
            assertTrue(manager.uiState.value.items.all { it.status == BatchItemStatus.CANCELLED })

            // Removing items unprotects jobId so cleanupOldJobs can reclaim space
            manager.removeItem(items[0].id)
            manager.removeItem(items[1].id)
            workspace.cleanupOldJobs(keepJobId = "another_active_preview")
            assertFalse(protectedFile.exists())
        } finally {
            scope.cancel()
            workspace.clearProtectedJobs()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun batchQueueRejectsStartWhenNoHardwarePrinterConnected() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = File(context.cacheDir, "batch_no_printer_${System.nanoTime()}").apply { mkdirs() }
        val workspace = DocumentWorkspace(context)
        val historyRepo = HistoryRepository(filesDir = tempRoot, legacyPrefs = null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        try {
            val manager = BatchPrintQueueManager(
                workspace = workspace,
                historyRepository = historyRepo,
                executor = BatchItemExecutor { _, _, _ ->
                    BatchExecutionOutcome.Success("Should not run", 1, "Nope")
                },
                scope = scope,
            )
            manager.enqueueDocuments(listOf(DemoDocuments.invoiceA4))
            manager.startBatch(hardwarePrinter = null)

            assertFalse(manager.uiState.value.isRunning)
            assertTrue(manager.uiState.value.lastBannerMessage.orEmpty().contains("Hubungkan printer"))
            assertEquals(BatchItemStatus.QUEUED, manager.uiState.value.items.first().status)
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    private fun sampleHardwarePrinter(): DiscoveredPrinter = DiscoveredPrinter(
        id = "usb:1208:2201:test",
        displayName = "Printer Inkjet USB",
        transport = PrinterTransport.USB_OTG,
        protocolFamily = PrinterProtocolFamily.EPSON_ESCP2,
        capabilitiesSummary = "USB OTG Test",
        supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
        defaultPaper = PaperSize.A4,
    )

    @Test
    fun parseVersionJsonAcceptsHttpsAndRejectsInsecureOrMalformedPayloads() {
        val validJson = """
            {
              "versionCode": 900,
              "versionName": "0.9.0",
              "changelogId": "Koneksi Printer Universal",
              "apkUrl": "https://github.com/bimofakot/mass-print/releases/latest/download/MassPrint-v0.9.0.apk",
              "sha256": "${"a".repeat(64)}"
            }
        """.trimIndent()
        val parsed = GitHubAppUpdater.parseVersionJson(validJson)
        assertNotNull(parsed)
        assertEquals(900, parsed?.versionCode)
        assertEquals("0.9.0", parsed?.versionName)

        val httpUrlJson = validJson.replace("https://", "http://")
        assertNull(GitHubAppUpdater.parseVersionJson(httpUrlJson))
        assertNull(GitHubAppUpdater.parseVersionJson("{invalid"))
    }

    @Test
    fun updaterChecksDownloadsVerifiesSha256HandlesPermissionAndCleansCache() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        GitHubAppUpdater.cleanupUpdateCacheDir(context.cacheDir)

        try {
            val payloadBytes = "fake-signed-massprint-apk-payload-0.8.0".toByteArray()
            val expectedSha = MessageDigest.getInstance("SHA-256")
                .digest(payloadBytes)
                .joinToString("") { "%02x".format(it) }

            var allowInstallPermission = false
            var sessionInstallCalled = false
            var activeShaToServe = "0".repeat(64) // First test SHA mismatch rejection

            val fakeTransport = object : UpdaterNetworkTransport {
                override suspend fun fetchMetadataJson(url: String): String {
                    return """
                        {
                          "versionCode": ${AppVersionInfo.resolveVersionCode(context) + 100},
                          "versionName": "0.8.0",
                          "changelogId": "Rilis uji SHA-256",
                          "apkUrl": "https://github.com/bimofakot/mass-print/releases/download/v0.8.0/MassPrint-v0.8.0.apk",
                          "sha256": "$activeShaToServe"
                        }
                    """.trimIndent()
                }

                override suspend fun downloadApkFile(
                    url: String,
                    destinationFile: File,
                    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
                ) {
                    destinationFile.parentFile?.mkdirs()
                    onProgress(payloadBytes.size / 2L, payloadBytes.size.toLong())
                    destinationFile.writeBytes(payloadBytes)
                    onProgress(payloadBytes.size.toLong(), payloadBytes.size.toLong())
                }
            }

            val fakeInstaller = object : ApkInstallerDelegate {
                override fun canRequestPackageInstalls(context: Context): Boolean = allowInstallPermission
                override fun startSessionInstall(context: Context, apkFile: File) {
                    sessionInstallCalled = true
                }

                override fun buildFallbackInstallIntent(context: Context, apkFile: File): Intent {
                    val uri = GitHubAppUpdater.buildApkFileProviderUri(context, apkFile)
                    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                }
            }

            val updater = GitHubAppUpdater(
                context = context,
                transport = fakeTransport,
                installerDelegate = fakeInstaller,
                scope = scope,
            )

            // 1. Check updates detects higher versionCode
            updater.checkForUpdates(silentIfOffline = false)
            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.UPDATE_AVAILABLE }
            }
            assertTrue(updater.uiState.value.hasUpdateAvailable)

            // 2. SHA-256 mismatch must reject and delete file from cacheDir/updates/
            updater.startDownloadAndInstall()
            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.ERROR }
            }
            assertFalse(updater.uiState.value.sha256Verified)
            val updatesDir = File(context.cacheDir, GitHubAppUpdater.UPDATES_FOLDER)
            assertEquals(0, updatesDir.listFiles()?.size ?: 0)
            assertFalse(sessionInstallCalled)

            // 3. Valid SHA-256 -> pauses at NEEDS_INSTALL_PERMISSION when permission is false
            activeShaToServe = expectedSha
            updater.checkForUpdates(silentIfOffline = false)
            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.UPDATE_AVAILABLE }
            }
            updater.startDownloadAndInstall()
            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.NEEDS_INSTALL_PERMISSION }
            }
            assertTrue(updater.uiState.value.sha256Verified)
            val apkPath = updater.uiState.value.downloadedApkPath
            assertNotNull(apkPath)
            assertTrue(File(apkPath!!).exists())

            // Verify FileProvider URI resolves inside cacheDir/updates/
            val fallbackIntent = updater.buildFallbackFileProviderIntent()
            assertNotNull(fallbackIntent)
            assertTrue(fallbackIntent?.data.toString().contains(".fileprovider/updates/"))

            // 4. Grant permission & resume -> invokes PackageInstaller.Session delegate
            allowInstallPermission = true
            updater.onResumeCheckInstallPermission()
            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.INSTALLING }
            }
            assertTrue(sessionInstallCalled)

            // 5. Simulate InstallStatusReceiver callbacks
            val receiver = InstallStatusReceiver()

            val pendingIntent = Intent(InstallStatusReceiver.ACTION_INSTALL_STATUS).apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                putExtra(Intent.EXTRA_INTENT, Intent(Intent.ACTION_VIEW))
            }
            receiver.onReceive(context, pendingIntent)

            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.PENDING_USER_ACTION }
            }
            assertNotNull(updater.uiState.value.pendingConfirmIntent)
            updater.consumePendingConfirmIntent()
            assertNull(updater.uiState.value.pendingConfirmIntent)

            val successIntent = Intent(InstallStatusReceiver.ACTION_INSTALL_STATUS).apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
            }
            receiver.onReceive(context, successIntent)

            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.INSTALLED }
            }
            // STATUS_SUCCESS triggers cacheDir/updates/ cleanup
            assertEquals(0, updatesDir.listFiles()?.size ?: 0)
        } finally {
            scope.cancel()
            GitHubAppUpdater.cleanupUpdateCacheDir(context.cacheDir)
        }
    }

    @Test
    fun updaterReportsUpToDateWhenRemoteMatchesCurrentVersion() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val transport = object : UpdaterNetworkTransport {
                override suspend fun fetchMetadataJson(url: String): String {
                    return """
                        {
                          "versionCode": ${AppVersionInfo.resolveVersionCode(context)},
                          "versionName": "${AppVersionInfo.CURRENT_VERSION_NAME}",
                          "changelogId": "Terbaru",
                          "apkUrl": "https://github.com/bimofakot/mass-print/releases/latest/download/MassPrint-v0.7.0.apk",
                          "sha256": "${"b".repeat(64)}"
                        }
                    """.trimIndent()
                }

                override suspend fun downloadApkFile(
                    url: String,
                    destinationFile: File,
                    onProgress: (Long, Long) -> Unit,
                ) = Unit
            }
            val updater = GitHubAppUpdater(
                context = context,
                transport = transport,
                scope = scope,
            )
            updater.checkForUpdates(silentIfOffline = false)
            withTimeout(5_000) {
                updater.uiState.first { it.phase == AppUpdatePhase.UP_TO_DATE }
            }
            assertFalse(updater.uiState.value.hasUpdateAvailable)
        } finally {
            scope.cancel()
        }
    }
}
