package com.massprint.massbim

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.massprint.massbim.core.workspace.DemoDocuments
import com.massprint.massbim.core.workspace.DocumentSourceType
import com.massprint.massbim.core.workspace.HistoryRepository
import com.massprint.massbim.core.workspace.PageCombineMode
import com.massprint.massbim.core.workspace.PageRenderKind
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintConfig
import com.massprint.massbim.core.workspace.PrintConfigSnapshot
import com.massprint.massbim.core.workspace.PrintDocument
import com.massprint.massbim.core.workspace.PrintHistoryEntry
import com.massprint.massbim.core.workspace.PrintOrientation
import com.massprint.massbim.core.workspace.PrintPage
import com.massprint.massbim.core.workspace.PrintQuality
import com.massprint.massbim.core.workspace.VisualFilterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoryRepositoryTest {

    @Test
    fun atomicHistoryPersistenceSurvivesReloadWithFullConfigSnapshot() {
        val tempRoot = Files.createTempDirectory("history_repo_test").toFile()
        try {
            val repo1 = HistoryRepository(filesDir = tempRoot)
            val sourcePdf = File(tempRoot, "source_ktp.pdf").apply {
                writeBytes("%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF".toByteArray())
            }
            val doc = PrintDocument(
                id = "studio_ktp_1",
                title = "KTP A4 Presisi",
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = PaperSize.A4,
                pages = listOf(
                    PrintPage(
                        pageNumber = 1,
                        heading = "KTP A4",
                        subtitle = "85.6 x 53.98 mm",
                        bodyLines = emptyList(),
                        renderKind = PageRenderKind.PDF_FILE,
                        sourceFilePath = sourcePdf.absolutePath,
                        sourcePageIndex = 0,
                    ),
                ),
                isDemo = false,
                sourceLabel = "Studio Alat Cetak",
            )
            val config = PrintConfig(
                paperSize = PaperSize.F4,
                colorMode = PrintColorMode.MONOCHROME,
                copies = 3,
                pageRangeText = "1",
                quality = PrintQuality.SHARP_PHOTO,
                reverseOrder = true,
                combineMode = PageCombineMode.TWO_IN_ONE,
                orientation = PrintOrientation.LANDSCAPE,
                manualDuplex = true,
                filter = VisualFilterConfig(
                    blackAndWhite = true,
                    whitenBackground = true,
                    contrast = 1.25f,
                ),
            )

            val saved = repo1.recordCompletedPrint(
                document = doc,
                printerName = "Epson L350 (Simulasi)",
                config = config,
                copies = 3,
                totalPagesPrinted = 3,
                wasDuplex = true,
                timestampMillis = 1765850000000L,
            )

            // Verify atomic write left no .tmp file and produced valid history.json
            val historyFile = repo1.getHistoryFile()
            assertTrue(historyFile.exists())
            assertFalse(File(tempRoot, "${HistoryRepository.HISTORY_FILE_NAME}.tmp").exists())
            assertNotNull(saved.archivedPdfPath)
            assertTrue(File(saved.archivedPdfPath!!).exists())

            // Reload with fresh repository instance
            val repo2 = HistoryRepository(filesDir = tempRoot)
            val loaded = repo2.loadHistory()
            assertEquals(1, loaded.size)
            val entry = loaded.first()
            assertEquals("KTP A4 Presisi", entry.documentTitle)
            assertEquals(3, entry.copies)
            assertTrue(entry.wasDuplex)
            assertTrue(repo2.canReprint(entry))

            val restoredCfg = entry.savedConfig.toPrintConfig()
            assertEquals(PaperSize.F4, restoredCfg.paperSize)
            assertEquals(PrintColorMode.MONOCHROME, restoredCfg.colorMode)
            assertEquals(PrintQuality.SHARP_PHOTO, restoredCfg.quality)
            assertEquals(PageCombineMode.TWO_IN_ONE, restoredCfg.combineMode)
            assertEquals(PrintOrientation.LANDSCAPE, restoredCfg.orientation)
            assertTrue(restoredCfg.reverseOrder)
            assertTrue(restoredCfg.manualDuplex)
            assertTrue(restoredCfg.filter.whitenBackground)
            assertEquals(1.25f, restoredCfg.filter.contrast, 0.01f)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun deleteEntryAndClearHistoryCleanArchivedFiles() {
        val tempRoot = Files.createTempDirectory("history_repo_cleanup").toFile()
        try {
            val repo = HistoryRepository(filesDir = tempRoot)
            val dummyPdf = File(tempRoot, "resi.pdf").apply {
                writeBytes("%PDF-1.4\n%%EOF".toByteArray())
            }
            val doc = PrintDocument(
                id = "doc_resi",
                title = "Resi Marketplace",
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = PaperSize.A6,
                pages = listOf(
                    PrintPage(
                        pageNumber = 1,
                        heading = "Resi 1",
                        subtitle = "A6",
                        bodyLines = emptyList(),
                        renderKind = PageRenderKind.PDF_FILE,
                        sourceFilePath = dummyPdf.absolutePath,
                    ),
                ),
                isDemo = false,
            )

            val e1 = repo.recordCompletedPrint(doc, "Epson L350", PrintConfig(paperSize = PaperSize.A6), 1, 1, false)
            val e2 = repo.recordCompletedPrint(DemoDocuments.suratDinasF4, "Epson L350", PrintConfig(paperSize = PaperSize.F4), 1, 2, false)
            assertEquals(2, repo.loadHistory().size)
            assertTrue(repo.canReprint(e1))
            assertTrue(repo.canReprint(e2))

            // Remove first entry and confirm archive file deleted
            repo.removeEntry(e1.id)
            assertFalse(File(e1.archivedPdfPath!!).exists())
            assertEquals(1, repo.loadHistory().size)

            // Clear all history
            repo.clearHistory()
            assertTrue(repo.loadHistory().isEmpty())
            assertTrue(repo.historyFlow.value.isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun corruptHistoryJsonRecoverGracefullyAndLegacyPrefsMigrate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempRoot = Files.createTempDirectory("history_repo_migrate").toFile()
        try {
            // 1. Corrupt history.json should not crash
            File(tempRoot, HistoryRepository.HISTORY_FILE_NAME).writeText("{corrupt json!!!")
            val corruptRepo = HistoryRepository(filesDir = tempRoot)
            assertTrue(corruptRepo.loadHistory().isEmpty())

            // 2. Legacy SharedPreferences migration
            val tempMigrateRoot = Files.createTempDirectory("history_repo_legacy").toFile()
            try {
                val prefs = context.getSharedPreferences("test_legacy_history", Context.MODE_PRIVATE)
                val legacyJson = """
                    [
                      {
                        "id": "legacy_1",
                        "documentTitle": "Surat Dinas Lama",
                        "printerName": "Epson L350",
                        "paperSizeLabel": "F4",
                        "copies": 2,
                        "totalPagesPrinted": 4,
                        "sourceType": "DOCUMENT",
                        "timestampMillis": 1700000000000,
                        "wasDuplex": false
                      }
                    ]
                """.trimIndent()
                prefs.edit().putString("history_json", legacyJson).commit()

                val migratedRepo = HistoryRepository(filesDir = tempMigrateRoot, legacyPrefs = prefs)
                val entries = migratedRepo.loadHistory()
                assertEquals(1, entries.size)
                assertEquals("Surat Dinas Lama", entries.first().documentTitle)
                assertEquals(2, entries.first().copies)
                assertTrue(migratedRepo.getHistoryFile().exists())
                assertFalse(prefs.contains("history_json"))
            } finally {
                tempMigrateRoot.deleteRecursively()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun repositoryCapsMaximumStoredEntries() {
        val tempRoot = Files.createTempDirectory("history_repo_cap").toFile()
        try {
            val repo = HistoryRepository(filesDir = tempRoot)
            for (i in 1..(HistoryRepository.MAX_HISTORY_ITEMS + 5)) {
                repo.addEntry(
                    PrintHistoryEntry(
                        id = "entry_$i",
                        documentTitle = "Dokumen #$i",
                        printerName = "Epson L350",
                        paperSizeLabel = "A4",
                        copies = 1,
                        totalPagesPrinted = 1,
                        sourceType = DocumentSourceType.DOCUMENT,
                        timestampMillis = 1000L + i,
                        savedConfig = PrintConfigSnapshot(),
                    ),
                )
            }
            val all = repo.loadHistory()
            assertEquals(HistoryRepository.MAX_HISTORY_ITEMS, all.size)
            assertEquals("entry_${HistoryRepository.MAX_HISTORY_ITEMS + 5}", all.first().id)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
