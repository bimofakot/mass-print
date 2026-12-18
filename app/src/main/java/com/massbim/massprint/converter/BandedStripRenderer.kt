package com.massbim.massprint.converter

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.VisualFilterConfig
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Source of page graphics capable of rendering a horizontal band into a strip Bitmap.
 */
interface StripPageSource : AutoCloseable {
    val pageWidthPt: Int
    val pageHeightPt: Int

    fun renderIntoStripBitmap(
        stripBitmap: Bitmap,
        stripTopPx: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
    )
}

/**
 * Bitmap-backed strip source so high-resolution photos can also be processed in 256px bands
 * without allocating full-page filtered copies in memory.
 */
class BitmapStripSource(
    private val bitmap: Bitmap,
    override val pageWidthPt: Int = bitmap.width,
    override val pageHeightPt: Int = bitmap.height,
) : StripPageSource {

    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    override fun renderIntoStripBitmap(
        stripBitmap: Bitmap,
        stripTopPx: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val canvas = Canvas(stripBitmap)
        val scale = min(
            targetWidthPx.toFloat() / bitmap.width.toFloat(),
            targetHeightPx.toFloat() / bitmap.height.toFloat(),
        )
        val drawnW = bitmap.width * scale
        val drawnH = bitmap.height * scale
        val offsetX = (targetWidthPx - drawnW) / 2f
        val offsetY = (targetHeightPx - drawnH) / 2f - stripTopPx.toFloat()
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(offsetX, offsetY)
        }
        canvas.drawBitmap(bitmap, matrix, drawPaint)
    }

    override fun close() {
        // Caller owns bitmap lifecycle
    }
}

data class StripFrame(
    val stripIndex: Int,
    val totalStrips: Int,
    val stripTopPx: Int,
    val stripHeightPx: Int,
    val bitmap: Bitmap,
)

data class StripRenderStats(
    val totalStrips: Int,
    val peakStripBytes: Long,
    val targetWidthPx: Int,
    val targetHeightPx: Int,
) {
    val peakStripMegabytes: Float get() = peakStripBytes / (1024f * 1024f)
}

/**
 * Renders any page in 256 px horizontal strips and calls bitmap.recycle() at the end
 * of every cycle so peak RAM stays well below 15 MB even for large multi-page documents.
 */
object BandedStripRenderer {

    const val STRIP_HEIGHT_PX = 256
    const val MAX_MEMORY_BUDGET_BYTES = 15L * 1024L * 1024L

    fun renderPageInStrips(
        source: StripPageSource,
        targetWidthPx: Int,
        targetHeightPx: Int,
        colorMode: PrintColorMode,
        filter: VisualFilterConfig,
        onStripRendered: (StripFrame) -> Unit,
    ): StripRenderStats {
        val safeWidth = clampWidthToStripBudget(targetWidthPx.coerceAtLeast(1))
        val scaleFactor = safeWidth.toFloat() / targetWidthPx.coerceAtLeast(1).toFloat()
        val safeHeight = (targetHeightPx * scaleFactor).roundToInt().coerceAtLeast(1)

        val totalStrips = ((safeHeight + STRIP_HEIGHT_PX - 1) / STRIP_HEIGHT_PX).coerceAtLeast(1)
        var peakBytes = 0L
        var stripIndex = 0
        var top = 0

        val effectiveMono = colorMode == PrintColorMode.MONOCHROME || filter.blackAndWhite

        while (top < safeHeight) {
            val bandHeight = minOf(STRIP_HEIGHT_PX, safeHeight - top)
            val stripBitmap = Bitmap.createBitmap(safeWidth, bandHeight, Bitmap.Config.ARGB_8888)
            try {
                stripBitmap.eraseColor(android.graphics.Color.WHITE)
                source.renderIntoStripBitmap(
                    stripBitmap = stripBitmap,
                    stripTopPx = top,
                    targetWidthPx = safeWidth,
                    targetHeightPx = safeHeight,
                )
                ImageProcessor.applyVisualFiltersInPlace(
                    bitmap = stripBitmap,
                    monochrome = effectiveMono,
                    whitenBackground = filter.whitenBackground,
                    contrast = filter.contrast,
                )
                val stripBytes = stripBitmap.allocationByteCount.toLong()
                if (stripBytes > peakBytes) {
                    peakBytes = stripBytes
                }
                onStripRendered(
                    StripFrame(
                        stripIndex = stripIndex,
                        totalStrips = totalStrips,
                        stripTopPx = top,
                        stripHeightPx = bandHeight,
                        bitmap = stripBitmap,
                    ),
                )
            } finally {
                if (!stripBitmap.isRecycled) {
                    stripBitmap.recycle()
                }
            }
            top += bandHeight
            stripIndex++
        }

        return StripRenderStats(
            totalStrips = totalStrips,
            peakStripBytes = peakBytes,
            targetWidthPx = safeWidth,
            targetHeightPx = safeHeight,
        )
    }

    suspend fun renderPageInStripsSuspend(
        source: StripPageSource,
        targetWidthPx: Int,
        targetHeightPx: Int,
        colorMode: PrintColorMode,
        filter: VisualFilterConfig,
        onStripRendered: suspend (StripFrame) -> Unit,
    ): StripRenderStats {
        val safeWidth = clampWidthToStripBudget(targetWidthPx.coerceAtLeast(1))
        val scaleFactor = safeWidth.toFloat() / targetWidthPx.coerceAtLeast(1).toFloat()
        val safeHeight = (targetHeightPx * scaleFactor).roundToInt().coerceAtLeast(1)

        val totalStrips = ((safeHeight + STRIP_HEIGHT_PX - 1) / STRIP_HEIGHT_PX).coerceAtLeast(1)
        var peakBytes = 0L
        var stripIndex = 0
        var top = 0

        val effectiveMono = colorMode == PrintColorMode.MONOCHROME || filter.blackAndWhite

        while (top < safeHeight) {
            kotlinx.coroutines.currentCoroutineContext().let { ctx ->
                if (!ctx[kotlinx.coroutines.Job]?.isActive!!) {
                    throw kotlinx.coroutines.CancellationException("Strip rendering dibatalkan")
                }
            }
            val bandHeight = minOf(STRIP_HEIGHT_PX, safeHeight - top)
            val stripBitmap = Bitmap.createBitmap(safeWidth, bandHeight, Bitmap.Config.ARGB_8888)
            try {
                stripBitmap.eraseColor(android.graphics.Color.WHITE)
                source.renderIntoStripBitmap(
                    stripBitmap = stripBitmap,
                    stripTopPx = top,
                    targetWidthPx = safeWidth,
                    targetHeightPx = safeHeight,
                )
                ImageProcessor.applyVisualFiltersInPlace(
                    bitmap = stripBitmap,
                    monochrome = effectiveMono,
                    whitenBackground = filter.whitenBackground,
                    contrast = filter.contrast,
                )
                val stripBytes = stripBitmap.allocationByteCount.toLong()
                if (stripBytes > peakBytes) {
                    peakBytes = stripBytes
                }
                onStripRendered(
                    StripFrame(
                        stripIndex = stripIndex,
                        totalStrips = totalStrips,
                        stripTopPx = top,
                        stripHeightPx = bandHeight,
                        bitmap = stripBitmap,
                    ),
                )
            } finally {
                if (!stripBitmap.isRecycled) {
                    stripBitmap.recycle()
                }
            }
            top += bandHeight
            stripIndex++
        }

        return StripRenderStats(
            totalStrips = totalStrips,
            peakStripBytes = peakBytes,
            targetWidthPx = safeWidth,
            targetHeightPx = safeHeight,
        )
    }

    /**
     * Renders a screen-sized preview Bitmap by assembling 256px horizontal strips,
     * recycling every temporary strip bitmap immediately.
     */
    fun renderPreviewBitmap(
        source: StripPageSource,
        maxWidthPx: Int = 960,
        colorMode: PrintColorMode = PrintColorMode.COLOR,
        filter: VisualFilterConfig = VisualFilterConfig(),
    ): Bitmap {
        val srcW = source.pageWidthPt.coerceAtLeast(1)
        val srcH = source.pageHeightPt.coerceAtLeast(1)
        val targetWidth = minOf(maxWidthPx.coerceAtLeast(240), 1080)
        val targetHeight = ((srcH.toFloat() / srcW.toFloat()) * targetWidth).roundToInt().coerceIn(120, 2200)

        val previewBitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        previewBitmap.eraseColor(android.graphics.Color.WHITE)
        val previewCanvas = Canvas(previewBitmap)
        val copyPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        renderPageInStrips(
            source = source,
            targetWidthPx = targetWidth,
            targetHeightPx = targetHeight,
            colorMode = colorMode,
            filter = filter,
        ) { frame ->
            val dst = RectF(
                0f,
                frame.stripTopPx.toFloat(),
                frame.bitmap.width.toFloat(),
                (frame.stripTopPx + frame.stripHeightPx).toFloat(),
            )
            previewCanvas.drawBitmap(frame.bitmap, null, dst, copyPaint)
        }

        return previewBitmap
    }

    private fun clampWidthToStripBudget(requestedWidth: Int): Int {
        // Reserve ~3x headroom inside 15 MB for pixel processing array + strip bitmap
        val maxPixelsPerStrip = (MAX_MEMORY_BUDGET_BYTES / 3L) / 4L
        val maxSafeWidth = (maxPixelsPerStrip / STRIP_HEIGHT_PX).toInt().coerceAtLeast(320)
        return minOf(requestedWidth, maxSafeWidth)
    }
}
