package com.massbim.massprint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.core.workspace.ChangelogCatalog
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.PageRenderKind
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.scanner.DetectedQuad
import com.massbim.massprint.scanner.NormalizedPoint
import com.massbim.massprint.scanner.ScanDocumentAlgorithms
import com.massbim.massprint.scanner.ScanFilterMode
import com.massbim.massprint.scanner.ScanPdfExporter
import com.massbim.massprint.scanner.ScannedPageItem
import com.massbim.massprint.studio.StudioPdfSession
import com.massbim.massprint.ui.navigation.AppTab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanDocumentTest {

    @Test
    fun scanTabEnabledAndCameraPermissionIsJustInTime() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activeTabs = AppTab.activeTabs
        assertEquals(4, activeTabs.size)
        assertTrue(activeTabs.contains(AppTab.SCAN))
        assertEquals("Scan", AppTab.SCAN.label)
        assertFalse(JustInTimePermissionHelper.hasCameraPermission(context))

        assertEquals(1000, AppVersionInfo.CURRENT_VERSION_CODE)
        assertEquals("0.10.0", AppVersionInfo.CURRENT_VERSION_NAME)
        assertEquals(1000, ChangelogCatalog.latestRelease.versionCode)
        assertEquals("0.10.0", ChangelogCatalog.latestRelease.versionName)
    }

    @Test
    fun detectPaperQuadFindsBrightSheetOnDarkDeskAndFallsBackOnBlankFrame() {
        val w = 120
        val h = 160
        val luma = ByteArray(w * h)

        // Fill dark background (~24) with white trapezoidal sheet inside [20..98, 22..138]
        for (y in 0 until h) {
            for (x in 0 until w) {
                val leftEdge = 22f - (y - 24f) * 0.04f
                val rightEdge = 96f + (y - 24f) * 0.03f
                val isPaper = y in 24..136 && x >= leftEdge && x <= rightEdge
                luma[y * w + x] = if (isPaper) 235.toByte() else 24.toByte()
            }
        }

        val detected = ScanDocumentAlgorithms.detectPaperQuadFromLuma(luma, w, h)
        assertTrue("Sheet boundary should be auto-detected", detected.autoDetected)
        assertTrue("TL x within paper margin", abs(detected.topLeft.x - 22f / w) < 0.08f)
        assertTrue("TR x within paper margin", abs(detected.topRight.x - 96f / w) < 0.08f)
        assertTrue("BR y within paper margin", abs(detected.bottomRight.y - 136f / h) < 0.08f)
        assertTrue("BL y within paper margin", abs(detected.bottomLeft.y - 136f / h) < 0.08f)

        // Uniform blank frame should fall back gracefully
        val blank = ByteArray(w * h) { 128.toByte() }
        val fallback = ScanDocumentAlgorithms.detectPaperQuadFromLuma(blank, w, h)
        assertFalse(fallback.autoDetected)
    }

    @Test
    fun downscaleYPlaneBufferRespectsStrideAndDimensions() {
        val srcW = 320
        val srcH = 240
        val rowStride = 384
        val buf = ByteBuffer.allocateDirect(rowStride * srcH)
        for (y in 0 until srcH) {
            for (x in 0 until srcW) {
                buf.put(y * rowStride + x, if (x > srcW / 2) 220.toByte() else 30.toByte())
            }
        }
        val frame = ScanDocumentAlgorithms.downscaleYPlaneBuffer(
            yBuffer = buf,
            srcWidth = srcW,
            srcHeight = srcH,
            rowStride = rowStride,
            pixelStride = 1,
            targetMaxDim = 160,
        )
        assertEquals(160, frame.width)
        assertEquals(120, frame.height)
        assertTrue((frame.luma[10].toInt() and 0xFF) < 60)
        assertTrue((frame.luma[frame.width - 5].toInt() and 0xFF) > 180)
    }

    @Test
    fun douglasPeuckerReducesCollinearVertices() {
        val pts = listOf(
            NormalizedPoint(0.0f, 0.0f),
            NormalizedPoint(0.5f, 0.004f),
            NormalizedPoint(1.0f, 0.0f),
            NormalizedPoint(1.0f, 1.0f),
        )
        val simplified = ScanDocumentAlgorithms.douglasPeucker(pts, epsilon = 0.02f)
        assertEquals(3, simplified.size)
        assertEquals(NormalizedPoint(0.0f, 0.0f), simplified[0])
        assertEquals(NormalizedPoint(1.0f, 0.0f), simplified[1])
        assertEquals(NormalizedPoint(1.0f, 1.0f), simplified[2])
    }

    @Test
    fun flattenPerspectiveWarpsQuadIntoUprightDocument() {
        val src = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        canvas.drawColor(Color.BLACK)

        // Draw a skewed blue quad inside [0.2..0.8]
        val quad = DetectedQuad(
            topLeft = NormalizedPoint(0.25f, 0.15f),
            topRight = NormalizedPoint(0.75f, 0.20f),
            bottomRight = NormalizedPoint(0.85f, 0.85f),
            bottomLeft = NormalizedPoint(0.15f, 0.80f),
            autoDetected = true,
        )
        val path = Path().apply {
            moveTo(quad.topLeft.x * 200f, quad.topLeft.y * 200f)
            lineTo(quad.topRight.x * 200f, quad.topRight.y * 200f)
            lineTo(quad.bottomRight.x * 200f, quad.bottomRight.y * 200f)
            lineTo(quad.bottomLeft.x * 200f, quad.bottomLeft.y * 200f)
            close()
        }
        canvas.drawPath(path, Paint().apply { color = Color.rgb(40, 120, 240); style = Paint.Style.FILL })

        val warped = ScanDocumentAlgorithms.flattenPerspective(src, quad, maxOutputDimension = 400)
        assertTrue(warped.width in 120..160)
        assertTrue(warped.height in 120..160)

        // Center pixel must come from inside the skewed blue quad, not the black border
        val center = warped.getPixel(warped.width / 2, warped.height / 2)
        assertTrue("Expected blue channel preserved after perspective warp", Color.blue(center) > 150)

        src.recycle()
        warped.recycle()
    }

    @Test
    fun bradleyRothAdaptiveThresholdPreservesTextUnderUnevenShadow() {
        val w = 120
        val h = 80
        val pixels = IntArray(w * h)

        // Left half bright paper (240) with dark ink (40); right half shadowed paper (125) with darker ink (20)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val isShadowSide = x >= w / 2
                val bg = if (isShadowSide) 125 else 240
                val isStroke = (x in 24..28 && y in 20..60) || (x in 86..90 && y in 20..60)
                val v = if (isStroke) (if (isShadowSide) 20 else 40) else bg
                pixels[y * w + x] = Color.rgb(v, v, v)
            }
        }

        ScanDocumentAlgorithms.applyBradleyRothThresholdPixels(pixels, w, h)

        // Both lit-side stroke and shadow-side stroke must threshold to pure black; paper must threshold to pure white
        assertEquals(Color.BLACK, pixels[40 * w + 26])
        assertEquals(Color.BLACK, pixels[40 * w + 88])
        assertEquals(Color.WHITE, pixels[40 * w + 10])
        assertEquals(Color.WHITE, pixels[40 * w + 70])
    }

    @Test
    fun processScannedPageHandlesRotationAndAllFilters() {
        val src = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888)
        Canvas(src).drawColor(Color.WHITE)

        val quad = DetectedQuad.fullFrame()
        val rotatedBw = ScanDocumentAlgorithms.processScannedPageBitmap(
            source = src,
            quad = quad,
            rotationQuarterTurns = 1,
            filterMode = ScanFilterMode.BW_THRESHOLD,
            maxOutputDimension = 400,
        )
        assertTrue(rotatedBw.height > rotatedBw.width)
        rotatedBw.recycle()

        val bright = ScanDocumentAlgorithms.processScannedPageBitmap(
            source = src,
            quad = quad,
            rotationQuarterTurns = 0,
            filterMode = ScanFilterMode.BRIGHT_COLOR,
            maxOutputDimension = 400,
        )
        assertTrue(bright.width > bright.height)
        bright.recycle()
        src.recycle()
    }

    @Test
    fun scanPdfExporterCombinesMultiPageScansIntoProtectedWorkspacePdf() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspace = DocumentWorkspace(context)
        val jobId = workspace.newJobId()
        workspace.protectJob(jobId)

        val pageFiles = (1..2).map { num ->
            val file = workspace.createWorkingFile(jobId, "scan_page_$num.jpg")
            val bmp = Bitmap.createBitmap(240, 340, Bitmap.Config.ARGB_8888)
            Canvas(bmp).apply {
                drawColor(Color.WHITE)
                drawRect(20f, 20f, 220f, 60f, Paint().apply { color = Color.BLUE })
            }
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bmp.recycle()
            ScannedPageItem(
                rawFilePath = file.absolutePath,
                processedFilePath = file.absolutePath,
                quad = DetectedQuad.fullFrame(),
                rotationQuarterTurns = 0,
                filterMode = if (num == 1) ScanFilterMode.BRIGHT_COLOR else ScanFilterMode.BW_THRESHOLD,
                widthPx = 240,
                heightPx = 340,
            )
        }

        val capturedPageBounds = mutableListOf<Pair<Int, Int>>()
        val fakePdfFactory: () -> StudioPdfSession = {
            object : StudioPdfSession {
                override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas {
                    capturedPageBounds.add(widthPt to heightPt)
                    return Canvas(Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888))
                }

                override fun finishPage() = Unit

                override fun writeTo(outputStream: OutputStream) {
                    outputStream.write("%PDF-1.4\n%ScanMassPrintTest\n%%EOF".toByteArray())
                }

                override fun close() = Unit
            }
        }

        val outcome = ScanPdfExporter.exportPagesToWorkspacePdf(
            context = context,
            workspace = workspace,
            pages = pageFiles,
            targetPaperSize = PaperSize.F4,
            pdfSessionFactory = fakePdfFactory,
        )

        assertTrue(outcome is ImportOutcome.Success)
        val success = outcome as ImportOutcome.Success
        val doc = success.document
        assertEquals(2, doc.pages.size)
        assertEquals(PaperSize.F4, doc.nativePaperSize)
        assertTrue(doc.isF4Aspect)
        assertNotNull(doc.workspaceJobId)
        assertTrue(doc.pages.all { it.renderKind == PageRenderKind.PDF_FILE })
        assertEquals(listOf(609 to 935, 609 to 935), capturedPageBounds)

        val pdfFile = File(doc.pages.first().sourceFilePath!!)
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)
    }
}
