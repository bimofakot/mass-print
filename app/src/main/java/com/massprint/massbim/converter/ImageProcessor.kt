package com.massprint.massbim.converter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintOrientation
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ImageMetadata(
    val orientedWidthPx: Int,
    val orientedHeightPx: Int,
    val exifOrientation: Int,
    val isF4Aspect: Boolean,
)

data class DecodedImageResult(
    val bitmap: Bitmap,
    val metadata: ImageMetadata,
)

object ImageProcessor {

    const val LOW_DPI_THRESHOLD = 120
    private const val F4_MIN_ASPECT_RATIO = 1.47f

    fun inspectImage(file: File): ImageMetadata? {
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val rawW = opts.outWidth
        val rawH = opts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        val exifOrientation = readExifOrientation(file)
        val swapsAxes = isSwappedOrientation(exifOrientation)
        val orientedW = if (swapsAxes) rawH else rawW
        val orientedH = if (swapsAxes) rawW else rawH
        val longSide = max(orientedW, orientedH).toFloat()
        val shortSide = min(orientedW, orientedH).toFloat().coerceAtLeast(1f)
        val isF4Aspect = (longSide / shortSide) >= F4_MIN_ASPECT_RATIO

        return ImageMetadata(
            orientedWidthPx = orientedW,
            orientedHeightPx = orientedH,
            exifOrientation = exifOrientation,
            isF4Aspect = isF4Aspect,
        )
    }

    fun decodeSampledAndOriented(
        file: File,
        maxDimensionPx: Int = 1440,
    ): DecodedImageResult? {
        if (!file.exists()) return null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        val exifOrientation = readExifOrientation(file)
        val sampleSize = calculateInSampleSize(rawW, rawH, maxDimensionPx)

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val orientedBitmap = applyExifMatrix(rawBitmap, exifOrientation)

        val swapsAxes = isSwappedOrientation(exifOrientation)
        val orientedW = if (swapsAxes) rawH else rawW
        val orientedH = if (swapsAxes) rawW else rawH
        val longSide = max(orientedW, orientedH).toFloat()
        val shortSide = min(orientedW, orientedH).toFloat().coerceAtLeast(1f)

        return DecodedImageResult(
            bitmap = orientedBitmap,
            metadata = ImageMetadata(
                orientedWidthPx = orientedW,
                orientedHeightPx = orientedH,
                exifOrientation = exifOrientation,
                isF4Aspect = (longSide / shortSide) >= F4_MIN_ASPECT_RATIO,
            ),
        )
    }

    /**
     * Estimates effective print DPI against the chosen target paper size.
     * Used to detect low-resolution WhatsApp-compressed photos (< 120 DPI).
     */
    fun estimateDpi(
        pixelWidth: Int,
        pixelHeight: Int,
        paperSize: PaperSize,
        orientation: PrintOrientation,
    ): Int {
        if (pixelWidth <= 0 || pixelHeight <= 0) return 0
        val targetWmm = if (!paperSize.isRoll && orientation == PrintOrientation.LANDSCAPE) {
            paperSize.heightMm
        } else {
            paperSize.widthMm
        }
        val targetHmm = if (!paperSize.isRoll && orientation == PrintOrientation.LANDSCAPE) {
            paperSize.widthMm
        } else {
            paperSize.heightMm
        }
        val paperLongIn = max(targetWmm, targetHmm) / 25.4f
        val paperShortIn = min(targetWmm, targetHmm) / 25.4f
        val imgLongPx = max(pixelWidth, pixelHeight).toFloat()
        val imgShortPx = min(pixelWidth, pixelHeight).toFloat()

        val dpiLong = imgLongPx / paperLongIn
        val dpiShort = imgShortPx / paperShortIn
        return min(dpiLong, dpiShort).roundToInt().coerceAtLeast(1)
    }

    fun applyVisualFiltersInPlace(
        bitmap: Bitmap,
        monochrome: Boolean,
        whitenBackground: Boolean,
        contrast: Float,
    ) {
        if (bitmap.isRecycled || !bitmap.isMutable) return
        if (!monochrome && !whitenBackground && abs(contrast - 1f) < 0.01f) return

        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        applyWhitenAndContrastPixels(
            pixels = pixels,
            width = width,
            height = height,
            monochrome = monochrome,
            whitenBackground = whitenBackground,
            contrast = contrast,
        )
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    /**
     * Pure Kotlin "Putihkan Latar Dokumen" (local luminance estimation + local contrast)
     * plus contrast & optional monochrome conversion. Safe for JVM unit testing.
     */
    fun applyWhitenAndContrastPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        monochrome: Boolean,
        whitenBackground: Boolean,
        contrast: Float,
    ) {
        if (pixels.isEmpty() || width <= 0 || height <= 0) return
        val clampedContrast = contrast.coerceIn(0.5f, 2.0f)

        val blockSize = 16
        val gridW = (width + blockSize - 1) / blockSize
        val gridH = (height + blockSize - 1) / blockSize
        val localBg = if (whitenBackground) {
            estimateLocalBackgroundGrid(pixels, width, height, blockSize, gridW, gridH)
        } else {
            null
        }

        for (y in 0 until height) {
            val rowOffset = y * width
            val gy = (y / blockSize).coerceIn(0, gridH - 1)
            for (x in 0 until width) {
                val idx = rowOffset + x
                val color = pixels[idx]
                val a = (color ushr 24) and 0xFF
                var r = (color ushr 16) and 0xFF
                var g = (color ushr 8) and 0xFF
                var b = color and 0xFF

                if (whitenBackground && localBg != null) {
                    val gx = (x / blockSize).coerceIn(0, gridW - 1)
                    val bgLum = localBg[gy * gridW + gx].coerceAtLeast(132)
                    val lum = (77 * r + 150 * g + 29 * b) shr 8
                    val maxCh = max(r, max(g, b))
                    val minCh = min(r, min(g, b))
                    val chroma = maxCh - minCh

                    val ratioToBg = lum.toFloat() / bgLum.toFloat()
                    when {
                        // Light paper / shadow near local background -> pure paper white
                        ratioToBg >= 0.80f && chroma < 56 -> {
                            r = 255
                            g = 255
                            b = 255
                        }
                        // Mid-gray paper crease -> lift cleanly toward white
                        ratioToBg >= 0.66f && chroma < 48 -> {
                            val t = ((ratioToBg - 0.66f) / 0.14f).coerceIn(0f, 1f)
                            r = (r + (255 - r) * t).roundToInt().coerceIn(0, 255)
                            g = (g + (255 - g) * t).roundToInt().coerceIn(0, 255)
                            b = (b + (255 - b) * t).roundToInt().coerceIn(0, 255)
                        }
                        // Dark ink/text -> deepen slightly with local contrast
                        else -> {
                            val inkFactor = 1.24f
                            r = ((r - 110) * inkFactor + 96).roundToInt().coerceIn(0, 255)
                            g = ((g - 110) * inkFactor + 96).roundToInt().coerceIn(0, 255)
                            b = ((b - 110) * inkFactor + 96).roundToInt().coerceIn(0, 255)
                        }
                    }
                }

                if (abs(clampedContrast - 1f) >= 0.01f) {
                    r = ((r - 128) * clampedContrast + 128f).roundToInt().coerceIn(0, 255)
                    g = ((g - 128) * clampedContrast + 128f).roundToInt().coerceIn(0, 255)
                    b = ((b - 128) * clampedContrast + 128f).roundToInt().coerceIn(0, 255)
                }

                if (monochrome) {
                    val gray = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
                    r = gray
                    g = gray
                    b = gray
                }

                pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun estimateLocalBackgroundGrid(
        pixels: IntArray,
        width: Int,
        height: Int,
        blockSize: Int,
        gridW: Int,
        gridH: Int,
    ): IntArray {
        val rawGrid = IntArray(gridW * gridH) { 160 }
        for (gy in 0 until gridH) {
            val yStart = gy * blockSize
            val yEnd = min(height, yStart + blockSize)
            for (gx in 0 until gridW) {
                val xStart = gx * blockSize
                val xEnd = min(width, xStart + blockSize)
                var maxLum = 0
                var y = yStart
                while (y < yEnd) {
                    val row = y * width
                    var x = xStart
                    while (x < xEnd) {
                        val c = pixels[row + x]
                        val r = (c ushr 16) and 0xFF
                        val g = (c ushr 8) and 0xFF
                        val b = c and 0xFF
                        val lum = (77 * r + 150 * g + 29 * b) shr 8
                        if (lum > maxLum) maxLum = lum
                        x += 2
                    }
                    y += 2
                }
                rawGrid[gy * gridW + gx] = maxLum.coerceIn(135, 255)
            }
        }

        // Smooth 3x3 across coarse blocks to avoid harsh tile seams
        val smoothed = IntArray(gridW * gridH)
        for (gy in 0 until gridH) {
            for (gx in 0 until gridW) {
                var sum = 0
                var count = 0
                for (dy in -1..1) {
                    val ny = gy + dy
                    if (ny !in 0 until gridH) continue
                    for (dx in -1..1) {
                        val nx = gx + dx
                        if (nx !in 0 until gridW) continue
                        sum += rawGrid[ny * gridW + nx]
                        count++
                    }
                }
                smoothed[gy * gridW + gx] = (sum / count.coerceAtLeast(1)).coerceIn(135, 255)
            }
        }
        return smoothed
    }

    private fun readExifOrientation(file: File): Int {
        return runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun isSwappedOrientation(orientation: Int): Boolean {
        return orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
    }

    private fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = max(rawWidth, rawHeight)
        while ((maxSide / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifMatrix(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        return transformed
    }
}
