package com.massbim.massprint.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import androidx.compose.runtime.Immutable
import com.massbim.massprint.converter.ImageProcessor
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.PageRenderKind
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.core.workspace.PrintPage
import com.massbim.massprint.studio.StudioPdfSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

@Immutable
data class ScannedPageItem(
    val id: String = UUID.randomUUID().toString(),
    val rawFilePath: String,
    val processedFilePath: String,
    val quad: DetectedQuad,
    val rotationQuarterTurns: Int,
    val filterMode: ScanFilterMode,
    val widthPx: Int,
    val heightPx: Int,
)

private class AndroidScanPdfSession : StudioPdfSession {
    private val pdf = PdfDocument()
    private var currentPage: PdfDocument.Page? = null

    override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): android.graphics.Canvas {
        val pageInfo = PdfDocument.PageInfo.Builder(widthPt, heightPt, pageNumber).create()
        val page = pdf.startPage(pageInfo)
        currentPage = page
        return page.canvas
    }

    override fun finishPage() {
        currentPage?.let { pdf.finishPage(it) }
        currentPage = null
    }

    override fun writeTo(outputStream: OutputStream) {
        pdf.writeTo(outputStream)
    }

    override fun close() {
        currentPage = null
        pdf.close()
    }
}

/**
 * Generates multi-page local PDF documents from scanned pages directly inside DocumentWorkspace.
 */
object ScanPdfExporter {

    suspend fun exportPagesToWorkspacePdf(
        context: Context,
        workspace: DocumentWorkspace,
        pages: List<ScannedPageItem>,
        targetPaperSize: PaperSize = PaperSize.A4,
        documentTitle: String? = null,
        pdfSessionFactory: () -> StudioPdfSession = { AndroidScanPdfSession() },
    ): ImportOutcome = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) {
            return@withContext ImportOutcome.Error("Belum ada halaman hasil scan untuk digabungkan ke PDF.")
        }

        val jobId = workspace.newJobId()
        workspace.protectJob(jobId)

        runCatching {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.forLanguageTag("id-ID")).format(Date())
            val title = documentTitle?.takeIf { it.isNotBlank() } ?: "Scan Dokumen ($timestamp)"
            val pdfFile = workspace.createWorkingFile(jobId, "Scan_MassPrint_${timestamp}.pdf")

            val (pageW, pageH) = resolvePaperPoints(targetPaperSize)
            val marginPt = 18f
            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            val builtPages = mutableListOf<PrintPage>()

            pdfSessionFactory().use { session ->
                pages.forEachIndexed { index, scanItem ->
                    val imgFile = File(scanItem.processedFilePath)
                    val decoded = ImageProcessor.decodeSampledAndOriented(imgFile, maxDimensionPx = 1800)
                        ?: throw IllegalStateException("Berkas halaman scan ke-${index + 1} tidak ditemukan.")

                    val bmp = decoded.bitmap
                    try {
                        val isLandscapePage = bmp.width > bmp.height && !targetPaperSize.isRoll
                        val ptW = if (isLandscapePage) pageH else pageW
                        val ptH = if (isLandscapePage) pageW else pageH
                        val availW = (ptW - marginPt * 2f).coerceAtLeast(100f)
                        val availH = (ptH - marginPt * 2f).coerceAtLeast(100f)

                        val canvas = session.startPage(ptW, ptH, index + 1)
                        canvas.drawColor(Color.WHITE)

                        val scale = min(
                            availW / bmp.width.coerceAtLeast(1).toFloat(),
                            availH / bmp.height.coerceAtLeast(1).toFloat(),
                        )
                        val drawW = (bmp.width * scale).roundToInt().coerceAtLeast(1)
                        val drawH = (bmp.height * scale).roundToInt().coerceAtLeast(1)
                        val left = ((ptW - drawW) / 2f).roundToInt()
                        val top = ((ptH - drawH) / 2f).roundToInt()
                        val dstRect = Rect(left, top, left + drawW, top + drawH)

                        canvas.drawBitmap(bmp, null, dstRect, drawPaint)
                        session.finishPage()

                        builtPages.add(
                            PrintPage(
                                pageNumber = index + 1,
                                heading = "Halaman Scan ${index + 1}",
                                subtitle = "${targetPaperSize.displayName} • ${scanItem.filterMode.label}",
                                bodyLines = listOf(
                                    "Hasil Scan ${scanItem.filterMode.label}",
                                    "${bmp.width} × ${bmp.height} px • Siap Cetak",
                                ),
                                hasF4TallLayout = targetPaperSize == PaperSize.F4,
                                renderKind = PageRenderKind.PDF_FILE,
                                sourceFilePath = pdfFile.absolutePath,
                                sourcePageIndex = index,
                                intrinsicWidthPx = bmp.width,
                                intrinsicHeightPx = bmp.height,
                            ),
                        )
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }

                FileOutputStream(pdfFile).use { out ->
                    session.writeTo(out)
                }
            }

            if (!pdfFile.exists() || pdfFile.length() <= 0L) {
                throw IllegalStateException("PDF hasil scan gagal disimpan ke ruang kerja lokal.")
            }

            val doc = PrintDocument(
                id = "scan_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
                title = title,
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = targetPaperSize,
                pages = builtPages,
                isDemo = false,
                sourceLabel = "Scan Kamera",
                workspaceJobId = jobId,
            )

            ImportOutcome.Success(
                document = doc,
                warningNote = "${pages.size} halaman scan berhasil digabungkan menjadi PDF siap cetak.",
            )
        }.getOrElse { err ->
            workspace.unprotectJob(jobId)
            ImportOutcome.Error(err.message ?: "Gagal menyusun PDF hasil scan.")
        }
    }

    fun resolvePaperPoints(paperSize: PaperSize): Pair<Int, Int> {
        return when (paperSize) {
            PaperSize.F4 -> 609 to 935
            PaperSize.A6 -> 298 to 420
            PaperSize.THERMAL_58 -> 164 to 420
            PaperSize.THERMAL_80 -> 227 to 480
            PaperSize.A4 -> 595 to 842
        }
    }
}
