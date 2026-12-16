package com.massprint.massbim.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.massprint.massbim.converter.BandedStripRenderer
import com.massprint.massbim.converter.ImageProcessor
import com.massprint.massbim.converter.ImportOutcome
import com.massprint.massbim.converter.PdfInspectResult
import com.massprint.massbim.converter.PdfStripSource
import com.massprint.massbim.core.workspace.DocumentSourceType
import com.massprint.massbim.core.workspace.DocumentWorkspace
import com.massprint.massbim.core.workspace.PageRenderKind
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintDocument
import com.massprint.massbim.core.workspace.PrintPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

interface StudioPdfSession : AutoCloseable {
    fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas
    fun finishPage()
    fun writeTo(outputStream: OutputStream)
}

private class AndroidStudioPdfSession : StudioPdfSession {
    private val pdf = PdfDocument()
    private var currentPage: PdfDocument.Page? = null

    override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas {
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

data class FrameTransformState(
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f,
    val zoom: Float = 1f,
    val rotationQuarterTurns: Int = 0,
) {
    val rotationDegrees: Float get() = ((rotationQuarterTurns % 4 + 4) % 4) * 90f
}

sealed interface StudioSourceInput {
    data class DeviceUri(val uri: Uri, val label: String) : StudioSourceInput
    data class SampleBuiltin(val label: String) : StudioSourceInput
}

data class ResiPagePreview(
    val sourceFilePath: String,
    val sourcePageIndex: Int,
    val isPdf: Boolean,
    val displayName: String,
    val widthPx: Int,
    val heightPx: Int,
    val trimBounds: TrimBounds,
)

object StudioPdfGenerator {

    suspend fun generateKtpA4Pdf(
        context: Context,
        workspace: DocumentWorkspace,
        frontSource: StudioSourceInput,
        frontTransform: FrameTransformState,
        backSource: StudioSourceInput?,
        backTransform: FrameTransformState,
        arrangement: KtpArrangement,
        includeCropMarks: Boolean,
        pdfSessionFactory: () -> StudioPdfSession = { AndroidStudioPdfSession() },
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val jobId = workspace.newJobId()
        runCatching {
            val layout = StudioLayoutCalculator.calculateKtpA4Layout(
                arrangement = arrangement,
                includeBackSide = backSource != null,
                includeCropMarks = includeCropMarks,
            )

            // ~300 DPI for 85.6 x 53.98 mm -> 1011 x 638 px
            val cardBitmapW = 1011
            val cardBitmapH = 638

            val frontBitmap = loadSourceBitmapForFraming(
                context = context,
                workspace = workspace,
                jobId = jobId,
                input = frontSource,
                isFrontKtpSample = true,
                slotTag = "front",
            ) ?: throw IllegalStateException("Gagal memuat gambar sisi depan kartu.")

            val croppedFront = try {
                renderFramedBitmap(frontBitmap, cardBitmapW, cardBitmapH, frontTransform)
            } finally {
                if (!frontBitmap.isRecycled) frontBitmap.recycle()
            }

            val croppedBack = if (backSource != null) {
                val backBitmap = loadSourceBitmapForFraming(
                    context = context,
                    workspace = workspace,
                    jobId = jobId,
                    input = backSource,
                    isFrontKtpSample = false,
                    slotTag = "back",
                ) ?: throw IllegalStateException("Gagal memuat gambar sisi belakang kartu.")
                try {
                    renderFramedBitmap(backBitmap, cardBitmapW, cardBitmapH, backTransform)
                } finally {
                    if (!backBitmap.isRecycled) backBitmap.recycle()
                }
            } else {
                null
            }

            val outPdf = workspace.createWorkingFile(jobId, "ktp_bolak_balik.pdf")
            val pdf = pdfSessionFactory()
            try {
                val canvas = pdf.startPage(layout.pageWidthPt, layout.pageHeightPt, 1)
                canvas.drawColor(Color.WHITE)

                val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.rgb(203, 213, 225)
                    strokeWidth = 0.6f
                }
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(100, 116, 139)
                    textSize = 8f
                }

                val frontDst = layout.frontRect.toRectF()
                canvas.drawBitmap(croppedFront, null, frontDst, bitmapPaint)
                canvas.drawRect(frontDst, borderPaint)
                canvas.drawText("Sisi Depan (85,6 × 53,98 mm)", frontDst.left, frontDst.top - 5f, labelPaint)

                if (croppedBack != null) {
                    val backDst = layout.backRect.toRectF()
                    canvas.drawBitmap(croppedBack, null, backDst, bitmapPaint)
                    canvas.drawRect(backDst, borderPaint)
                    canvas.drawText("Sisi Belakang (85,6 × 53,98 mm)", backDst.left, backDst.top - 5f, labelPaint)
                }

                if (layout.cropMarks.isNotEmpty()) {
                    val cropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        color = Color.rgb(71, 85, 105)
                        strokeWidth = 0.75f
                    }
                    layout.cropMarks.forEach { line ->
                        canvas.drawLine(line.startX, line.startY, line.endX, line.endY, cropPaint)
                    }
                }

                pdf.finishPage()
                FileOutputStream(outPdf).use { pdf.writeTo(it) }
            } finally {
                pdf.close()
                if (!croppedFront.isRecycled) croppedFront.recycle()
                if (croppedBack != null && !croppedBack.isRecycled) croppedBack.recycle()
            }

            finalizeStudioPdfDocument(
                workspace = workspace,
                jobId = jobId,
                pdfFile = outPdf,
                title = if (backSource != null) "Cetak KTP Bolak-Balik (A4)" else "Cetak Kartu Depan (A4)",
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = PaperSize.A4,
                sourceLabel = "Studio KTP • 85,6 × 53,98 mm",
                expectedPageCount = 1,
                expectedWidthPt = layout.pageWidthPt,
                expectedHeightPt = layout.pageHeightPt,
            )
        }.getOrElse { err ->
            workspace.cleanupOldJobs(keepJobId = null)
            ImportOutcome.Error(err.localizedMessage ?: "Gagal membuat PDF KTP/Kartu.")
        }
    }

    suspend fun generatePasFotoPdf(
        context: Context,
        workspace: DocumentWorkspace,
        photoSource: StudioSourceInput,
        transform: FrameTransformState,
        size: PasFotoSize,
        count: Int,
        includeCropMarks: Boolean = true,
        pdfSessionFactory: () -> StudioPdfSession = { AndroidStudioPdfSession() },
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val jobId = workspace.newJobId()
        runCatching {
            val layout = StudioLayoutCalculator.calculatePasFotoGridLayout(
                size = size,
                count = count,
                includeCropMarks = includeCropMarks,
            )

            // 300 DPI cell target
            val targetPxW = ((size.widthMm / 25.4f) * 300f).roundToInt().coerceIn(240, 900)
            val targetPxH = ((size.heightMm / 25.4f) * 300f).roundToInt().coerceIn(320, 1200)

            val rawBitmap = loadSourceBitmapForFraming(
                context = context,
                workspace = workspace,
                jobId = jobId,
                input = photoSource,
                isFrontKtpSample = false,
                isPasFotoSample = true,
                slotTag = "pasfoto",
            ) ?: throw IllegalStateException("Gagal memuat foto sumber.")

            val croppedCellBitmap = try {
                renderFramedBitmap(rawBitmap, targetPxW, targetPxH, transform)
            } finally {
                if (!rawBitmap.isRecycled) rawBitmap.recycle()
            }

            val outPdf = workspace.createWorkingFile(jobId, "pas_foto_${size.name.lowercase(Locale.ROOT)}.pdf")
            val pdf = pdfSessionFactory()
            try {
                val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.rgb(203, 213, 225)
                    strokeWidth = 0.5f
                }
                val cropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.rgb(100, 116, 139)
                    strokeWidth = 0.65f
                }
                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(71, 85, 105)
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }

                for (pageIndex in 0 until layout.totalPages) {
                    val canvas = pdf.startPage(layout.pageWidthPt, layout.pageHeightPt, pageIndex + 1)
                    canvas.drawColor(Color.WHITE)

                    canvas.drawText(
                        "Pas Foto ${size.label} • ${layout.count} lembar (A4)",
                        StudioLayoutCalculator.mmToPt(10f),
                        StudioLayoutCalculator.mmToPt(14f),
                        headerPaint,
                    )

                    val pageCells = layout.cells.filter { it.pageIndex == pageIndex }
                    pageCells.forEach { cell ->
                        val dst = cell.rect.toRectF()
                        canvas.drawBitmap(croppedCellBitmap, null, dst, bitmapPaint)
                        canvas.drawRect(dst, borderPaint)
                        cell.cropMarks.forEach { line ->
                            canvas.drawLine(line.startX, line.startY, line.endX, line.endY, cropPaint)
                        }
                    }
                    pdf.finishPage()
                }

                FileOutputStream(outPdf).use { pdf.writeTo(it) }
            } finally {
                pdf.close()
                if (!croppedCellBitmap.isRecycled) croppedCellBitmap.recycle()
            }

            finalizeStudioPdfDocument(
                workspace = workspace,
                jobId = jobId,
                pdfFile = outPdf,
                title = "Pas Foto ${size.label} (${layout.count}×)",
                sourceType = DocumentSourceType.PHOTO,
                nativePaperSize = PaperSize.A4,
                sourceLabel = "Studio Pas Foto • ${size.label}",
                expectedPageCount = layout.totalPages,
                expectedWidthPt = layout.pageWidthPt,
                expectedHeightPt = layout.pageHeightPt,
            )
        }.getOrElse { err ->
            workspace.cleanupOldJobs(keepJobId = null)
            ImportOutcome.Error(err.localizedMessage ?: "Gagal membuat PDF Pas Foto.")
        }
    }

    suspend fun inspectResiSource(
        context: Context,
        workspace: DocumentWorkspace,
        uri: Uri,
        autoTrimEnabled: Boolean,
    ): List<ResiPagePreview> = withContext(Dispatchers.IO) {
        val jobId = workspace.newJobId()
        val copied = workspace.copyUriToActiveJob(uri, jobId = jobId, indexHint = 0)
        val ext = copied.extension.lowercase(Locale.ROOT)
        val mime = copied.mimeType?.lowercase(Locale.ROOT).orEmpty()
        val isPdf = ext == "pdf" || mime == "application/pdf"

        if (isPdf) {
            val inspect = PdfStripSource.inspectPdf(copied.file)
            if (inspect !is PdfInspectResult.Success) {
                throw IllegalStateException("PDF resi tidak dapat dibaca atau terkunci kata sandi.")
            }
            inspect.pages.take(24).map { meta ->
                val rendered = PdfStripSource.openForStripRendering(copied.file, meta.pageIndex)?.use { src ->
                    BandedStripRenderer.renderPreviewBitmap(src, maxWidthPx = 880)
                } ?: throw IllegalStateException("Gagal merender halaman resi PDF.")
                try {
                    val trim = if (autoTrimEnabled) {
                        detectBitmapTrimBounds(rendered)
                    } else {
                        TrimBounds(0, 0, rendered.width, rendered.height, wasTrimmed = false)
                    }
                    ResiPagePreview(
                        sourceFilePath = copied.file.absolutePath,
                        sourcePageIndex = meta.pageIndex,
                        isPdf = true,
                        displayName = "${copied.displayName} (Hal ${meta.pageIndex + 1})",
                        widthPx = rendered.width,
                        heightPx = rendered.height,
                        trimBounds = trim,
                    )
                } finally {
                    if (!rendered.isRecycled) rendered.recycle()
                }
            }
        } else {
            val decoded = ImageProcessor.decodeSampledAndOriented(copied.file, maxDimensionPx = 1280)
                ?: throw IllegalStateException("Gambar resi tidak dapat dibaca.")
            try {
                val trim = if (autoTrimEnabled) {
                    detectBitmapTrimBounds(decoded.bitmap)
                } else {
                    TrimBounds(0, 0, decoded.bitmap.width, decoded.bitmap.height, wasTrimmed = false)
                }
                listOf(
                    ResiPagePreview(
                        sourceFilePath = copied.file.absolutePath,
                        sourcePageIndex = 0,
                        isPdf = false,
                        displayName = copied.displayName,
                        widthPx = decoded.bitmap.width,
                        heightPx = decoded.bitmap.height,
                        trimBounds = trim,
                    ),
                )
            } finally {
                if (!decoded.bitmap.isRecycled) decoded.bitmap.recycle()
            }
        }
    }

    suspend fun createSampleResiPreview(
        workspace: DocumentWorkspace,
        autoTrimEnabled: Boolean,
    ): ResiPagePreview = withContext(Dispatchers.IO) {
        val jobId = workspace.newJobId()
        val sampleFile = workspace.createWorkingFile(jobId, "contoh_resi_marketplace.png")
        val bmp = createSampleResiBitmap()
        try {
            FileOutputStream(sampleFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val trim = if (autoTrimEnabled) {
                detectBitmapTrimBounds(bmp)
            } else {
                TrimBounds(0, 0, bmp.width, bmp.height, wasTrimmed = false)
            }
            ResiPagePreview(
                sourceFilePath = sampleFile.absolutePath,
                sourcePageIndex = 0,
                isPdf = false,
                displayName = "Contoh Resi Marketplace",
                widthPx = bmp.width,
                heightPx = bmp.height,
                trimBounds = trim,
            )
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    suspend fun recomputeTrimBounds(
        previews: List<ResiPagePreview>,
        autoTrimEnabled: Boolean,
    ): List<ResiPagePreview> = withContext(Dispatchers.IO) {
        previews.map { item ->
            val file = File(item.sourceFilePath)
            if (!file.exists()) return@map item
            val bmp = loadResiBitmap(item, maxDimPx = 960) ?: return@map item
            try {
                val trim = if (autoTrimEnabled) {
                    detectBitmapTrimBounds(bmp)
                } else {
                    TrimBounds(0, 0, bmp.width, bmp.height, wasTrimmed = false)
                }
                item.copy(widthPx = bmp.width, heightPx = bmp.height, trimBounds = trim)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    suspend fun generateResiPdf(
        workspace: DocumentWorkspace,
        items: List<ResiPagePreview>,
        targetLayout: ResiTargetLayout,
        autoTrimEnabled: Boolean,
        pdfSessionFactory: () -> StudioPdfSession = { AndroidStudioPdfSession() },
    ): ImportOutcome = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext ImportOutcome.Error("Pilih berkas PDF atau gambar resi terlebih dahulu.")
        }
        val jobId = workspace.newJobId()
        runCatching {
            val ratios = items.map { item ->
                val bounds = item.trimBounds
                if (autoTrimEnabled && bounds.height > 0) {
                    bounds.width.toFloat() / bounds.height.toFloat()
                } else {
                    item.widthPx.toFloat() / item.heightPx.coerceAtLeast(1).toFloat()
                }
            }
            val spec = StudioLayoutCalculator.calculateResiLayout(
                targetLayout = targetLayout,
                itemAspectRatios = ratios,
            )

            val outPdf = workspace.createWorkingFile(jobId, "label_resi_marketplace.pdf")
            val pdf = pdfSessionFactory()
            try {
                val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.rgb(148, 163, 184)
                    strokeWidth = 0.8f
                    pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
                }

                for (pageIndex in 0 until spec.totalPages) {
                    val canvas = pdf.startPage(spec.pageWidthPt, spec.pageHeightPt, pageIndex + 1)
                    canvas.drawColor(Color.WHITE)

                    spec.slots.forEachIndexed { itemIdx, slot ->
                        if (slot.pageIndex != pageIndex) return@forEachIndexed
                        val sourceItem = items.getOrNull(itemIdx) ?: return@forEachIndexed
                        val fullBitmap = loadResiBitmap(sourceItem, maxDimPx = 1280) ?: return@forEachIndexed
                        try {
                            val trim = if (autoTrimEnabled) {
                                detectBitmapTrimBounds(fullBitmap)
                            } else {
                                TrimBounds(0, 0, fullBitmap.width, fullBitmap.height, false)
                            }
                            val srcRect = Rect(trim.left, trim.top, trim.right, trim.bottom)
                            canvas.drawBitmap(fullBitmap, srcRect, slot.contentRect.toRectF(), bitmapPaint)
                        } finally {
                            if (!fullBitmap.isRecycled) fullBitmap.recycle()
                        }
                    }

                    spec.cutGuideLines.forEach { line ->
                        canvas.drawLine(line.startX, line.startY, line.endX, line.endY, cutPaint)
                    }

                    pdf.finishPage()
                }

                FileOutputStream(outPdf).use { pdf.writeTo(it) }
            } finally {
                pdf.close()
            }

            finalizeStudioPdfDocument(
                workspace = workspace,
                jobId = jobId,
                pdfFile = outPdf,
                title = if (targetLayout == ResiTargetLayout.A6_SINGLE) {
                    "Label Resi A6 (${items.size} resi)"
                } else {
                    "Label Resi 4-in-1 A4 (${items.size} resi)"
                },
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = targetLayout.paperSize,
                sourceLabel = "Studio Resi • ${targetLayout.label}",
                expectedPageCount = spec.totalPages,
                expectedWidthPt = spec.pageWidthPt,
                expectedHeightPt = spec.pageHeightPt,
            )
        }.getOrElse { err ->
            workspace.cleanupOldJobs(keepJobId = null)
            ImportOutcome.Error(err.localizedMessage ?: "Gagal memproses PDF resi marketplace.")
        }
    }

    suspend fun generateNozzleCheckPdf(
        workspace: DocumentWorkspace,
        mode: NozzleTestMode,
        includeAlignmentGrid: Boolean,
        printerName: String,
        pdfSessionFactory: () -> StudioPdfSession = { AndroidStudioPdfSession() },
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val jobId = workspace.newJobId()
        runCatching {
            val spec = StudioLayoutCalculator.calculateNozzleTestLayout(
                mode = mode,
                includeAlignmentGrid = includeAlignmentGrid,
            )
            val outPdf = workspace.createWorkingFile(jobId, "cek_nozzle_cmyk.pdf")
            val pdf = pdfSessionFactory()
            try {
                val canvas = pdf.startPage(spec.pageWidthPt, spec.pageHeightPt, 1)
                canvas.drawColor(Color.WHITE)

                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(15, 23, 42)
                    textSize = 15f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(71, 85, 105)
                    textSize = 9.5f
                }
                val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(37, 99, 235)
                }

                canvas.drawRect(36f, 34f, spec.pageWidthPt - 36f, 38f, accentBarPaint)
                canvas.drawText("MASS PRINT • LEMBAR CEK NOZZLE & PERAWATAN PRINT HEAD", 36f, 58f, titlePaint)
                val timestamp = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date())
                canvas.drawText(
                    "Profil: $printerName • Mode: ${mode.label} • Dicetak: $timestamp",
                    36f,
                    74f,
                    subPaint,
                )
                canvas.drawText(
                    "Periksa apakah seluruh garis tangga rapat tanpa putus. Garis putus menandakan nozzle perlu dibersihkan.",
                    36f,
                    88f,
                    subPaint,
                )

                val sectionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.rgb(203, 213, 225)
                    strokeWidth = 0.7f
                }
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(15, 23, 42)
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(71, 85, 105)
                    textSize = 7.5f
                }

                spec.channelSections.forEach { section ->
                    val r = section.staircaseRect
                    canvas.drawText("${section.channel.label} (${section.channel.code})", r.left, r.top + 11f, labelPaint)
                    canvas.drawRect(r.left, r.top + 16f, r.right, r.bottom, sectionBorderPaint)

                    // Precision stepped staircase nozzle check grid (24 columns × 4 stepped rows)
                    val nozzlePaint = Paint().apply {
                        color = section.channel.argbColor
                        strokeWidth = 1.35f
                        isAntiAlias = false
                    }
                    val padX = 8f
                    val padY = 22f
                    val innerW = r.width - padX * 2f
                    val innerH = (r.height - padY - 6f).coerceAtLeast(24f)
                    val totalSteps = 24
                    val stepW = innerW / totalSteps.toFloat()
                    val rowBandH = innerH / 4f

                    for (i in 0 until totalSteps) {
                        val rowOffset = i % 4
                        val x1 = r.left + padX + i * stepW
                        val x2 = x1 + stepW * 0.82f
                        val y = r.top + padY + rowOffset * rowBandH + rowBandH * 0.45f
                        canvas.drawLine(x1, y, x2, y, nozzlePaint)
                        // Vertical micro connector every 4 steps
                        if (i % 4 == 0) {
                            canvas.drawLine(x1, r.top + padY, x1, r.bottom - 6f, nozzlePaint.apply { alpha = 90 })
                            nozzlePaint.alpha = 255
                        }
                    }

                    // Solid density swatches (25%, 50%, 75%, 100%)
                    section.solidSwatches.forEach { (density, swRect) ->
                        val swPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = section.channel.argbColor
                            alpha = (density * 255).roundToInt().coerceIn(40, 255)
                        }
                        canvas.drawRect(swRect.toRectF(), swPaint)
                        canvas.drawRect(swRect.toRectF(), sectionBorderPaint)
                        canvas.drawText(
                            "${(density * 100).roundToInt()}%",
                            swRect.left + 2f,
                            swRect.top - 3f,
                            pctPaint,
                        )
                    }
                }

                // Alignment check box
                spec.alignmentBoxRect?.let { box ->
                    canvas.drawText("Kalibrasi Kesejajaran Garis & Fokus Kepala Cetak", box.left, box.top + 11f, labelPaint)
                    val gridTop = box.top + 16f
                    canvas.drawRect(box.left, gridTop, box.right, box.bottom, sectionBorderPaint)

                    val gridPaint = Paint().apply {
                        color = Color.rgb(30, 41, 59)
                        strokeWidth = 0.8f
                    }
                    val cols = 12
                    val colW = box.width / cols.toFloat()
                    for (c in 1 until cols) {
                        val x = box.left + c * colW
                        canvas.drawLine(x, gridTop + 4f, x, box.bottom - 4f, gridPaint)
                    }
                    val rows = 4
                    val rowH = (box.bottom - gridTop) / rows.toFloat()
                    for (rIdx in 1 until rows) {
                        val y = gridTop + rIdx * rowH
                        canvas.drawLine(box.left + 4f, y, box.right - 4f, y, gridPaint)
                    }
                    // Diagonal crosshair test
                    canvas.drawLine(box.left + 6f, gridTop + 6f, box.right - 6f, box.bottom - 6f, gridPaint)
                    canvas.drawLine(box.right - 6f, gridTop + 6f, box.left + 6f, box.bottom - 6f, gridPaint)
                }

                // Multi-size sharpness test text
                val tRect = spec.textSampleRect
                canvas.drawText("Uji Ketajaman Teks & Font Mikro", tRect.left, tRect.top + 11f, labelPaint)
                var cursorY = tRect.top + 28f
                val sizes = listOf(
                    6f to "6 pt — Uji ketajaman teks mikro: 0123456789 ABCDEFGHIJKLMNOPQRSTUVWXYZ Mass Print F4/A4",
                    8f to "8 pt — Dokumen administrasi rapi tanpa bayangan ganda atau garis kabur.",
                    10f to "10 pt — Kertas A4 (210 × 297 mm) & F4 Folio (215 × 330 mm) terbaca jelas.",
                    12f to "12 pt — Perawatan rutin menjaga nozzle printer tetap lancar dan awet.",
                    15f to "15 pt — SIAP CETAK • MASS PRINT STUDIO",
                )
                sizes.forEach { (ptSize, sampleText) ->
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.BLACK
                        textSize = ptSize
                    }
                    if (cursorY < tRect.bottom - 8f) {
                        canvas.drawText(sampleText, tRect.left, cursorY, textPaint)
                        cursorY += ptSize + 10f
                    }
                }

                pdf.finishPage()
                FileOutputStream(outPdf).use { pdf.writeTo(it) }
            } finally {
                pdf.close()
            }

            finalizeStudioPdfDocument(
                workspace = workspace,
                jobId = jobId,
                pdfFile = outPdf,
                title = "Cek Nozzle & Tes Cetak (${mode.label})",
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = PaperSize.A4,
                sourceLabel = "Studio Perawatan • CMYK Test",
                expectedPageCount = 1,
                expectedWidthPt = spec.pageWidthPt,
                expectedHeightPt = spec.pageHeightPt,
            )
        }.getOrElse { err ->
            workspace.cleanupOldJobs(keepJobId = null)
            ImportOutcome.Error(err.localizedMessage ?: "Gagal membuat halaman cek nozzle.")
        }
    }

    private fun finalizeStudioPdfDocument(
        workspace: DocumentWorkspace,
        jobId: String,
        pdfFile: File,
        title: String,
        sourceType: DocumentSourceType,
        nativePaperSize: PaperSize,
        sourceLabel: String,
        expectedPageCount: Int,
        expectedWidthPt: Int,
        expectedHeightPt: Int,
    ): ImportOutcome {
        if (!pdfFile.exists()) {
            return ImportOutcome.Error("Berkas PDF studio gagal disimpan ke ruang kerja.")
        }
        val inspect = runCatching { PdfStripSource.inspectPdf(pdfFile) }.getOrNull()
        val pages = if (inspect is PdfInspectResult.Success && inspect.pages.isNotEmpty()) {
            inspect.pages.mapIndexed { idx, meta ->
                PrintPage(
                    pageNumber = idx + 1,
                    heading = title,
                    subtitle = "Halaman ${meta.pageIndex + 1} dari ${inspect.pageCount}",
                    bodyLines = emptyList(),
                    isPhoto = false,
                    hasF4TallLayout = false,
                    renderKind = PageRenderKind.PDF_FILE,
                    sourceFilePath = pdfFile.absolutePath,
                    sourcePageIndex = meta.pageIndex,
                    intrinsicWidthPx = meta.widthPt,
                    intrinsicHeightPx = meta.heightPt,
                )
            }
        } else {
            val safePages = expectedPageCount.coerceAtLeast(1)
            (0 until safePages).map { idx ->
                PrintPage(
                    pageNumber = idx + 1,
                    heading = title,
                    subtitle = "Halaman ${idx + 1} dari $safePages",
                    bodyLines = emptyList(),
                    isPhoto = false,
                    hasF4TallLayout = false,
                    renderKind = PageRenderKind.PDF_FILE,
                    sourceFilePath = pdfFile.absolutePath,
                    sourcePageIndex = idx,
                    intrinsicWidthPx = expectedWidthPt,
                    intrinsicHeightPx = expectedHeightPt,
                )
            }
        }
        return ImportOutcome.Success(
            document = PrintDocument(
                id = "studio_${UUID.randomUUID().toString().take(8)}",
                title = title,
                sourceType = sourceType,
                nativePaperSize = nativePaperSize,
                pages = pages,
                isDemo = false,
                sourceLabel = sourceLabel,
                workspaceJobId = jobId,
            ),
        )
    }

    private suspend fun loadSourceBitmapForFraming(
        context: Context,
        workspace: DocumentWorkspace,
        jobId: String,
        input: StudioSourceInput,
        isFrontKtpSample: Boolean,
        isPasFotoSample: Boolean = false,
        slotTag: String,
    ): Bitmap? {
        return when (input) {
            is StudioSourceInput.DeviceUri -> {
                val copied = workspace.copyUriToActiveJob(input.uri, jobId = jobId, indexHint = if (slotTag == "back") 1 else 0)
                ImageProcessor.decodeSampledAndOriented(copied.file, maxDimensionPx = 1600)?.bitmap
            }
            is StudioSourceInput.SampleBuiltin -> {
                when {
                    isPasFotoSample -> createSamplePasFotoBitmap()
                    else -> createSampleKtpBitmap(isFront = isFrontKtpSample)
                }
            }
        }
    }

    private fun loadResiBitmap(item: ResiPagePreview, maxDimPx: Int): Bitmap? {
        val file = File(item.sourceFilePath)
        if (!file.exists()) return null
        return if (item.isPdf) {
            PdfStripSource.openForStripRendering(file, item.sourcePageIndex)?.use { src ->
                BandedStripRenderer.renderPreviewBitmap(src, maxWidthPx = maxDimPx)
            }
        } else {
            ImageProcessor.decodeSampledAndOriented(file, maxDimensionPx = maxDimPx)?.bitmap
        }
    }

    private fun detectBitmapTrimBounds(bitmap: Bitmap): TrimBounds {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return StudioLayoutCalculator.autoTrimWhitespaceBounds(
            pixels = pixels,
            width = w,
            height = h,
            whiteThreshold = 244,
            paddingPx = max(6, minOf(w, h) / 60),
        )
    }

    fun renderFramedBitmap(
        source: Bitmap,
        targetWidthPx: Int,
        targetHeightPx: Int,
        transform: FrameTransformState,
    ): Bitmap {
        val out = Bitmap.createBitmap(targetWidthPx, targetHeightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val quarterTurns = ((transform.rotationQuarterTurns % 4) + 4) % 4
        val swapsAxes = quarterTurns == 1 || quarterTurns == 3
        val effW = if (swapsAxes) source.height.toFloat() else source.width.toFloat()
        val effH = if (swapsAxes) source.width.toFloat() else source.height.toFloat()

        val baseScale = max(
            targetWidthPx.toFloat() / effW.coerceAtLeast(1f),
            targetHeightPx.toFloat() / effH.coerceAtLeast(1f),
        )
        val totalScale = baseScale * transform.zoom.coerceIn(0.6f, 4.0f)

        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            if (quarterTurns != 0) {
                postRotate(quarterTurns * 90f)
            }
            postScale(totalScale, totalScale)
            postTranslate(
                targetWidthPx / 2f + transform.offsetXFraction * targetWidthPx,
                targetHeightPx / 2f + transform.offsetYFraction * targetHeightPx,
            )
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    fun createSampleKtpBitmap(isFront: Boolean): Bitmap {
        val w = 856
        val h = 540
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(if (isFront) Color.rgb(219, 234, 254) else Color.rgb(241, 245, 249))

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 58, 138)
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 20f
        }
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(37, 99, 235)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRect(14f, 14f, w - 14f, h - 14f, boxPaint)

        if (isFront) {
            canvas.drawText("KARTU IDENTITAS CONTOH (DEPAN)", 40f, 66f, headerPaint)
            canvas.drawText("Nomor Kartu  : 3273-0000-0000-0001", 40f, 135f, textPaint)
            canvas.drawText("Nama Pemilik : BUDI SANTOSO", 40f, 180f, textPaint)
            canvas.drawText("Alamat       : Jl. Merdeka No. 18, Bandung", 40f, 225f, textPaint)
            canvas.drawText("Ukuran Cetak : 85,6 × 53,98 mm (ISO ID-1)", 40f, 270f, textPaint)
            val photoBox = Paint().apply { color = Color.rgb(191, 219, 254) }
            canvas.drawRect(w - 200f, 120f, w - 50f, 340f, photoBox)
            canvas.drawRect(w - 200f, 120f, w - 50f, 340f, boxPaint)
        } else {
            canvas.drawText("KARTU IDENTITAS CONTOH (BELAKANG)", 40f, 66f, headerPaint)
            canvas.drawText("Catatan Validasi & Barcode Arsip", 40f, 140f, textPaint)
            val barPaint = Paint().apply { color = Color.rgb(15, 23, 42) }
            for (i in 0 until 26) {
                val barW = if (i % 3 == 0) 10f else 5f
                canvas.drawRect(44f + i * 24f, 210f, 44f + i * 24f + barW, 330f, barPaint)
            }
            canvas.drawText("Berlaku Seumur Hidup • Mass Print Studio", 40f, 420f, textPaint)
        }
        return bmp
    }

    fun createSamplePasFotoBitmap(): Bitmap {
        val w = 600
        val h = 800
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(220, 38, 38)) // Classic red Indonesian ID photo background
        val shoulderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 23, 42) }
        val collarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val skinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 208, 179) }
        val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 41, 59) }

        canvas.drawOval(RectF(110f, 520f, 490f, 920f), shoulderPaint)
        canvas.drawRect(255f, 450f, 345f, 560f, skinPaint)
        canvas.drawOval(RectF(195f, 170f, 405f, 460f), skinPaint)
        canvas.drawArc(RectF(190f, 150f, 410f, 320f), 180f, 180f, true, hairPaint)
        canvas.drawRect(245f, 535f, 355f, 580f, collarPaint)
        return bmp
    }

    fun createSampleResiBitmap(): Bitmap {
        val w = 900
        val h = 1280
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Intentionally large white margins around label so auto-trim demonstration is clear
        canvas.drawColor(Color.WHITE)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 22f
        }
        val bar = Paint().apply { color = Color.BLACK }

        val left = 180f
        val top = 220f
        val right = 720f
        val bottom = 980f
        canvas.drawRect(left, top, right, bottom, border)
        canvas.drawText("RESI PENGIRIMAN KILAT", left + 26f, top + 58f, title)
        canvas.drawLine(left, top + 82f, right, top + 82f, border)
        canvas.drawText("Kode Resi: MP-ID-88421093", left + 26f, top + 132f, title)
        for (i in 0 until 24) {
            val bw = if (i % 2 == 0) 9f else 4f
            canvas.drawRect(left + 32f + i * 19f, top + 165f, left + 32f + i * 19f + bw, top + 260f, bar)
        }
        canvas.drawLine(left, top + 290f, right, top + 290f, border)
        canvas.drawText("Penerima: Toko Alat Tulis Sejahtera", left + 26f, top + 340f, body)
        canvas.drawText("Alamat: Jl. Asia Afrika No. 45, Bandung", left + 26f, top + 378f, body)
        canvas.drawText("Pengirim: Studio Cetak Harmoni", left + 26f, top + 436f, body)
        canvas.drawText("Berat: 1.2 Kg • COD: Rp 0 (Lunas)", left + 26f, top + 494f, body)
        canvas.drawText("Catatan: Jangan dilipat / kena air.", left + 26f, top + 556f, body)
        return bmp
    }

    private fun StudioRect.toRectF(): RectF = RectF(left, top, right, bottom)
}
