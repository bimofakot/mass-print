package com.massbim.massprint.converter

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.RenderParams
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import com.massbim.massprint.core.workspace.PaperSize
import java.io.File
import kotlin.math.max
import kotlin.math.min

data class PdfPageMeta(
    val pageIndex: Int,
    val widthPt: Int,
    val heightPt: Int,
    val isF4Aspect: Boolean,
)

sealed interface PdfInspectResult {
    data class Success(
        val pageCount: Int,
        val pages: List<PdfPageMeta>,
        val nativePaperSize: PaperSize,
    ) : PdfInspectResult

    data class PasswordRequired(val canUnlockInApp: Boolean) : PdfInspectResult
    data object InvalidPassword : PdfInspectResult
    data class Error(val message: String) : PdfInspectResult
}

/**
 * Wraps PdfRenderer (and PdfRendererPreV for API 31-34 with SDK Extension >= 13)
 * to support password-protected PDFs and 256px banded strip rendering.
 */
class PdfStripSource private constructor(
    private val pfd: ParcelFileDescriptor,
    private val standardRenderer: PdfRenderer?,
    private val preVRenderer: PdfRendererPreV?,
    val pageIndex: Int,
    override val pageWidthPt: Int,
    override val pageHeightPt: Int,
) : StripPageSource {

    override fun renderIntoStripBitmap(
        stripBitmap: Bitmap,
        stripTopPx: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ) {
        if (standardRenderer != null) {
            standardRenderer.openPage(pageIndex).use { page ->
                val matrix = buildPageMatrix(page.width, page.height, targetWidthPx, targetHeightPx, stripTopPx)
                page.render(stripBitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            }
        } else if (preVRenderer != null && isPreVPdfExtensionAvailable()) {
            renderPreVPage(preVRenderer, pageIndex, stripBitmap, targetWidthPx, targetHeightPx, stripTopPx)
        }
    }

    override fun close() {
        try { standardRenderer?.close() } catch (_: Throwable) {}
        try {
            if (preVRenderer != null && isPreVPdfExtensionAvailable()) {
                closePreVRenderer(preVRenderer)
            }
        } catch (_: Throwable) {}
        try { pfd.close() } catch (_: Throwable) {}
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun renderPreVPage(
        renderer: PdfRendererPreV,
        index: Int,
        stripBitmap: Bitmap,
        targetWidthPx: Int,
        targetHeightPx: Int,
        stripTopPx: Int,
    ) {
        renderer.openPage(index).use { page ->
            val matrix = buildPageMatrix(page.width, page.height, targetWidthPx, targetHeightPx, stripTopPx)
            val params = RenderParams.Builder(RenderParams.RENDER_MODE_FOR_PRINT).build()
            page.render(stripBitmap, null, matrix, params)
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun closePreVRenderer(renderer: PdfRendererPreV) {
        renderer.close()
    }

    private fun buildPageMatrix(
        srcWidthPt: Int,
        srcHeightPt: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
        stripTopPx: Int,
    ): Matrix {
        val sx = targetWidthPx.toFloat() / srcWidthPt.coerceAtLeast(1).toFloat()
        val sy = targetHeightPx.toFloat() / srcHeightPt.coerceAtLeast(1).toFloat()
        return Matrix().apply {
            setScale(sx, sy)
            postTranslate(0f, -stripTopPx.toFloat())
        }
    }

    companion object {
        private const val F4_MIN_ASPECT_RATIO = 1.47f

        fun isPasswordUnlockSupported(): Boolean {
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> true
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13
                }
                else -> false
            }
        }

        private fun isPreVPdfExtensionAvailable(): Boolean {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13
        }

        fun inspectPdf(file: File, password: String? = null): PdfInspectResult {
            if (!file.exists() || file.length() <= 0L) {
                return PdfInspectResult.Error("Berkas PDF kosong atau tidak ditemukan.")
            }

            var pfd: ParcelFileDescriptor? = null
            return try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                when {
                    password != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> {
                        openStandardWithPassword(pfd, password)
                    }
                    password != null && isPreVPdfExtensionAvailable() -> {
                        openPreVWithPassword(pfd, password)
                    }
                    else -> {
                        PdfRenderer(pfd).use { renderer ->
                            collectMetadata(renderer)
                        }
                    }
                }
            } catch (_: SecurityException) {
                if (password != null) {
                    PdfInspectResult.InvalidPassword
                } else {
                    PdfInspectResult.PasswordRequired(canUnlockInApp = isPasswordUnlockSupported())
                }
            } catch (e: Exception) {
                PdfInspectResult.Error(
                    e.localizedMessage ?: "Berkas PDF rusak atau tidak dapat dibaca.",
                )
            } finally {
                try { pfd?.close() } catch (_: Throwable) {}
            }
        }

        fun openForStripRendering(
            file: File,
            pageIndex: Int,
            password: String? = null,
        ): PdfStripSource? {
            if (!file.exists()) return null
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return try {
                when {
                    password != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> {
                        createStandardSourceWithPassword(pfd, pageIndex, password)
                    }
                    password != null && isPreVPdfExtensionAvailable() -> {
                        createPreVSourceWithPassword(pfd, pageIndex, password)
                    }
                    else -> {
                        val renderer = PdfRenderer(pfd)
                        val safeIdx = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                        var w = 595
                        var h = 842
                        renderer.openPage(safeIdx).use { page ->
                            w = page.width
                            h = page.height
                        }
                        PdfStripSource(
                            pfd = pfd,
                            standardRenderer = renderer,
                            preVRenderer = null,
                            pageIndex = safeIdx,
                            pageWidthPt = w,
                            pageHeightPt = h,
                        )
                    }
                }
            } catch (t: Throwable) {
                try { pfd.close() } catch (_: Throwable) {}
                null
            }
        }

        @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
        private fun openStandardWithPassword(
            pfd: ParcelFileDescriptor,
            password: String,
        ): PdfInspectResult {
            val params = LoadParams.Builder().setPassword(password).build()
            PdfRenderer(pfd, params).use { renderer ->
                return collectMetadata(renderer)
            }
        }

        @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
        private fun openPreVWithPassword(
            pfd: ParcelFileDescriptor,
            password: String,
        ): PdfInspectResult {
            val params = LoadParams.Builder().setPassword(password).build()
            PdfRendererPreV(pfd, params).use { renderer ->
                val count = renderer.pageCount
                val metas = buildList {
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val isF4 = detectF4FromPoints(page.width, page.height)
                            add(PdfPageMeta(i, page.width, page.height, isF4))
                        }
                    }
                }
                val paper = if (metas.any { it.isF4Aspect }) PaperSize.F4 else PaperSize.A4
                return PdfInspectResult.Success(count, metas, paper)
            }
        }

        @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
        private fun createStandardSourceWithPassword(
            pfd: ParcelFileDescriptor,
            pageIndex: Int,
            password: String,
        ): PdfStripSource {
            val params = LoadParams.Builder().setPassword(password).build()
            val renderer = PdfRenderer(pfd, params)
            val safeIdx = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
            var w = 595
            var h = 842
            renderer.openPage(safeIdx).use { page ->
                w = page.width
                h = page.height
            }
            return PdfStripSource(
                pfd = pfd,
                standardRenderer = renderer,
                preVRenderer = null,
                pageIndex = safeIdx,
                pageWidthPt = w,
                pageHeightPt = h,
            )
        }

        @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
        private fun createPreVSourceWithPassword(
            pfd: ParcelFileDescriptor,
            pageIndex: Int,
            password: String,
        ): PdfStripSource {
            val params = LoadParams.Builder().setPassword(password).build()
            val renderer = PdfRendererPreV(pfd, params)
            val safeIdx = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
            var w = 595
            var h = 842
            renderer.openPage(safeIdx).use { page ->
                w = page.width
                h = page.height
            }
            return PdfStripSource(
                pfd = pfd,
                standardRenderer = null,
                preVRenderer = renderer,
                pageIndex = safeIdx,
                pageWidthPt = w,
                pageHeightPt = h,
            )
        }

        private fun collectMetadata(renderer: PdfRenderer): PdfInspectResult {
            val count = renderer.pageCount
            if (count <= 0) {
                return PdfInspectResult.Error("Dokumen PDF tidak memiliki halaman.")
            }
            val metas = buildList {
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val isF4 = detectF4FromPoints(page.width, page.height)
                        add(PdfPageMeta(i, page.width, page.height, isF4))
                    }
                }
            }
            val nativePaper = if (metas.any { it.isF4Aspect }) PaperSize.F4 else PaperSize.A4
            return PdfInspectResult.Success(count, metas, nativePaper)
        }

        fun detectF4FromPoints(widthPt: Int, heightPt: Int): Boolean {
            if (widthPt <= 0 || heightPt <= 0) return false
            val longPt = max(widthPt, heightPt).toFloat()
            val shortPt = min(widthPt, heightPt).toFloat()
            val aspect = longPt / shortPt
            val longMm = longPt * 25.4f / 72f
            return aspect >= F4_MIN_ASPECT_RATIO || longMm >= 312f
        }
    }
}
