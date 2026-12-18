package com.massbim.massprint

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.massbim.massprint.converter.BandedStripRenderer
import com.massbim.massprint.converter.BitmapStripSource
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.converter.OfficeParseResult
import com.massbim.massprint.converter.OfficePureParser
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PreviewViewModel
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintQuality
import com.massbim.massprint.core.workspace.PrintStage
import com.massbim.massprint.core.workspace.VisualFilterConfig
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.PrinterProtocolFamily
import com.massbim.massprint.printer.model.PrinterTransport
import com.massbim.massprint.studio.KtpArrangement
import com.massbim.massprint.studio.NozzleTestMode
import com.massbim.massprint.studio.PasFotoSize
import com.massbim.massprint.studio.ResiTargetLayout
import com.massbim.massprint.studio.StudioPdfGenerator
import com.massbim.massprint.studio.StudioPdfSession
import com.massbim.massprint.studio.StudioSourceInput
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MassPrintRobolectricTest {

    @Test
    fun readAppNameFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Mass Print", appName)
    }

    @Test
    fun documentWorkspaceCleansStaleActiveJobFiles() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspace = DocumentWorkspace(context)
        val oldJob = workspace.createWorkingFile("old_job_1", "temp.pdf")
        oldJob.writeText("stale")
        val keepJob = workspace.createWorkingFile("active_job_2", "keep.pdf")
        keepJob.writeText("keep")

        assertTrue(workspace.calculateCacheSizeBytes() > 0L)
        workspace.cleanupOldJobs(keepJobId = "active_job_2")
        assertFalse(oldJob.exists())
        assertTrue(keepJob.exists())

        workspace.cleanupAll()
        assertFalse(keepJob.exists())
        assertEquals(0L, workspace.calculateCacheSizeBytes())
    }

    @Test
    fun officePureParserParsesDocxWithInlineBase64ImageAndF4PageSize() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "sample_f4.docx")
        try {
            val tinyPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            val docXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <w:body>
                    <w:p>
                      <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                      <w:r><w:t>Surat F4 Resmi</w:t></w:r>
                    </w:p>
                    <w:p>
                      <w:r><w:drawing><a:blip r:embed="rId1"/></w:drawing></w:r>
                    </w:p>
                    <w:sectPr>
                      <w:pgSz w:w="12190" w:h="18710"/>
                    </w:sectPr>
                  </w:body>
                </w:document>
            """.trimIndent()
            val relsXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/logo.png"/>
                </Relationships>
            """.trimIndent()

            ZipOutputStream(ByteArrayOutputStream().also { }).close()
            file.outputStream().use { fos ->
                ZipOutputStream(fos).use { zos ->
                    zos.putNextEntry(ZipEntry("word/document.xml"))
                    zos.write(docXml.toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
                    zos.write(relsXml.toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("word/media/logo.png"))
                    zos.write(tinyPng)
                    zos.closeEntry()
                }
            }

            val parsed = OfficePureParser.parseOfficeFile(file, "sample_f4.docx")
            assertTrue(parsed is OfficeParseResult.Success)
            val success = parsed as OfficeParseResult.Success
            assertEquals(PaperSize.F4, success.detectedPaperSize)
            assertTrue(success.htmlContent.contains("Surat F4 Resmi"))
            assertTrue(success.htmlContent.contains("data:image/png;base64,"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun officePureParserParsesMultiSheetXlsxSequentially() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "laporan.xlsx")
        try {
            val sharedStrings = """
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <si><t>Barang</t></si>
                  <si><t>Kertas F4</t></si>
                  <si><t>Ringkasan</t></si>
                </sst>
            """.trimIndent()
            val workbook = """
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="Stok" sheetId="1" r:id="rId1"/>
                    <sheet name="Rekap" sheetId="2" r:id="rId2"/>
                  </sheets>
                </workbook>
            """.trimIndent()
            val rels = """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
                </Relationships>
            """.trimIndent()
            val sheet1 = """
                <worksheet><sheetData>
                  <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1"><v>10</v></c></row>
                  <row r="2"><c r="A2" t="s"><v>1</v></c><c r="B2"><v>5</v></c></row>
                </sheetData></worksheet>
            """.trimIndent()
            val sheet2 = """
                <worksheet><sheetData>
                  <row r="1"><c r="A1" t="s"><v>2</v></c></row>
                </sheetData></worksheet>
            """.trimIndent()

            file.outputStream().use { fos ->
                ZipOutputStream(fos).use { zos ->
                    zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
                    zos.write(sharedStrings.toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("xl/workbook.xml"))
                    zos.write(workbook.toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
                    zos.write(rels.toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                    zos.write(sheet1.toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("xl/worksheets/sheet2.xml"))
                    zos.write(sheet2.toByteArray())
                    zos.closeEntry()
                }
            }

            val parsed = OfficePureParser.parseOfficeFile(file, "laporan.xlsx")
            assertTrue(parsed is OfficeParseResult.Success)
            val success = parsed as OfficeParseResult.Success
            assertTrue(success.htmlContent.contains("Stok"))
            assertTrue(success.htmlContent.contains("Kertas F4"))
            assertTrue(success.htmlContent.contains("Rekap"))
            assertTrue(success.htmlContent.contains("Ringkasan"))
            assertTrue(success.htmlContent.contains("table-layout: fixed"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun bandedStripRendererRecycles256PxStripsAndStaysUnder15Mb() {
        val srcBitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        Canvas(srcBitmap).drawColor(Color.LTGRAY)
        try {
            val source = BitmapStripSource(srcBitmap)
            var stripCallbacks = 0
            val stats = BandedStripRenderer.renderPageInStrips(
                source = source,
                targetWidthPx = 1200,
                targetHeightPx = 1800,
                colorMode = PrintColorMode.COLOR,
                filter = VisualFilterConfig(whitenBackground = true),
            ) { frame ->
                stripCallbacks++
                assertTrue(frame.stripHeightPx <= BandedStripRenderer.STRIP_HEIGHT_PX)
                assertFalse(frame.bitmap.isRecycled)
            }
            assertEquals(stats.totalStrips, stripCallbacks)
            assertTrue(stats.peakStripBytes < BandedStripRenderer.MAX_MEMORY_BUDGET_BYTES)
        } finally {
            srcBitmap.recycle()
        }
    }

    @Test
    fun studioPdfGeneratorCreatesWorkingPdfsInActiveJobDirectory() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspace = DocumentWorkspace(context)
        val testSessionFactory = {
            object : StudioPdfSession {
                private var pageBmp: Bitmap? = null
                private var pageCount = 0
                override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas {
                    pageBmp?.recycle()
                    val bmp = Bitmap.createBitmap(widthPt, heightPt, Bitmap.Config.ARGB_8888)
                    pageBmp = bmp
                    pageCount++
                    return Canvas(bmp)
                }

                override fun finishPage() {
                    pageBmp?.recycle()
                    pageBmp = null
                }

                override fun writeTo(outputStream: OutputStream) {
                    outputStream.write("%PDF-1.4\n%pages=$pageCount\n%%EOF".toByteArray())
                }

                override fun close() {
                    pageBmp?.recycle()
                    pageBmp = null
                }
            }
        }
        try {
            val ktpOutcome = StudioPdfGenerator.generateKtpA4Pdf(
                context = context,
                workspace = workspace,
                frontSource = StudioSourceInput.SampleBuiltin("Contoh Depan"),
                frontTransform = com.massbim.massprint.studio.FrameTransformState(),
                backSource = StudioSourceInput.SampleBuiltin("Contoh Belakang"),
                backTransform = com.massbim.massprint.studio.FrameTransformState(),
                arrangement = KtpArrangement.STACKED_VERTICAL,
                includeCropMarks = true,
                pdfSessionFactory = testSessionFactory,
            )
            assertTrue(
                "Expected Success, got ${(ktpOutcome as? ImportOutcome.Error)?.message ?: ktpOutcome}",
                ktpOutcome is ImportOutcome.Success,
            )
            val ktpDoc = (ktpOutcome as ImportOutcome.Success).document
            assertEquals(PaperSize.A4, ktpDoc.nativePaperSize)
            assertTrue(File(ktpDoc.pages.first().sourceFilePath!!).exists())

            val pasFotoOutcome = StudioPdfGenerator.generatePasFotoPdf(
                context = context,
                workspace = workspace,
                photoSource = StudioSourceInput.SampleBuiltin("Contoh Foto"),
                transform = com.massbim.massprint.studio.FrameTransformState(),
                size = PasFotoSize.SIZE_3X4,
                count = 6,
                includeCropMarks = true,
                pdfSessionFactory = testSessionFactory,
            )
            assertTrue(pasFotoOutcome is ImportOutcome.Success)

            val sampleResi = StudioPdfGenerator.createSampleResiPreview(workspace, autoTrimEnabled = true)
            assertTrue(sampleResi.trimBounds.wasTrimmed)
            val resiOutcome = StudioPdfGenerator.generateResiPdf(
                workspace = workspace,
                items = listOf(sampleResi),
                targetLayout = ResiTargetLayout.A6_SINGLE,
                autoTrimEnabled = true,
                pdfSessionFactory = testSessionFactory,
            )
            assertTrue(resiOutcome is ImportOutcome.Success)
            assertEquals(PaperSize.A6, (resiOutcome as ImportOutcome.Success).document.nativePaperSize)

            val nozzleOutcome = StudioPdfGenerator.generateNozzleCheckPdf(
                workspace = workspace,
                mode = NozzleTestMode.ALL_CMYK,
                includeAlignmentGrid = true,
                printerName = "Epson L350",
                pdfSessionFactory = testSessionFactory,
            )
            assertTrue(nozzleOutcome is ImportOutcome.Success)
        } finally {
            workspace.cleanupAll()
        }
    }

    @Test
    fun previewViewModelRestoresConfigPageAndZoomAcrossSavedStateHandle() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val handle = SavedStateHandle()
        val vm1 = PreviewViewModel(app, handle)

        vm1.updateConfig {
            it.copy(
                paperSize = PaperSize.F4,
                copies = 4,
                quality = PrintQuality.INK_SAVER,
                manualDuplex = true,
            )
        }
        vm1.setCurrentPageIndex(1)
        vm1.setZoomScale(2.15f)
        vm1.setShowAdvancedSheet(true)

        // Recreate ViewModel with same SavedStateHandle (simulating rotation / config change)
        val vm2 = PreviewViewModel(app, handle)
        val restored = vm2.uiState.value
        assertEquals(PaperSize.F4, restored.printConfig.paperSize)
        assertEquals(4, restored.printConfig.copies)
        assertEquals(PrintQuality.INK_SAVER, restored.printConfig.quality)
        assertTrue(restored.printConfig.manualDuplex)
        assertEquals(1, restored.currentPageIndex)
        assertEquals(2.15f, restored.zoomScale, 0.01f)
        assertTrue(restored.showAdvancedSheet)

        // Test hardware printer paper & thermal monochrome sync helper
        val thermalPrinter = DiscoveredPrinter(
            id = "bt_spp:00:11:22:33:44:55",
            displayName = "Thermal 58mm Test",
            transport = PrinterTransport.BLUETOOTH_SPP,
            protocolFamily = PrinterProtocolFamily.ESCPOS_THERMAL,
            capabilitiesSummary = "Bluetooth SPP 58mm",
            supportedPapers = listOf(PaperSize.THERMAL_58),
            defaultPaper = PaperSize.THERMAL_58,
            thermalDotsWidth = 384,
        )
        vm2.syncHardwarePrinterPaper(thermalPrinter)
        assertEquals(PaperSize.THERMAL_58, vm2.uiState.value.printConfig.paperSize)
        assertEquals(PrintColorMode.MONOCHROME, vm2.uiState.value.printConfig.colorMode)
    }

    @Test
    fun previewAllowsFreePaperTestingOfflineAndFailsCleanlyWithoutPrinter() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PreviewViewModel(app, SavedStateHandle())

        for (paper in PaperSize.entries) {
            vm.updateConfig { it.copy(paperSize = paper) }
            assertEquals(paper, vm.uiState.value.printConfig.paperSize)
        }

        vm.startPrint(testPageOneOnly = false, hardwarePrinter = null)
        assertEquals(PrintStage.ERROR, vm.uiState.value.printJob.stage)
    }
}
