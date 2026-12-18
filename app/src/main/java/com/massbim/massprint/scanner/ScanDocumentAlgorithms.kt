package com.massbim.massprint.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.runtime.Immutable
import com.massbim.massprint.converter.ImageProcessor
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Immutable
data class NormalizedPoint(
    val x: Float,
    val y: Float,
) {
    fun clamped(): NormalizedPoint = NormalizedPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f),
    )

    fun rotateClockwise90(): NormalizedPoint = NormalizedPoint(
        x = (1f - y).coerceIn(0f, 1f),
        y = x.coerceIn(0f, 1f),
    )

    fun rotateDegrees(degrees: Int): NormalizedPoint {
        val turns = ((degrees / 90) % 4 + 4) % 4
        var current = this
        repeat(turns) {
            current = current.rotateClockwise90()
        }
        return current
    }
}

/**
 * 4-corner normalized paper boundary in clockwise order: TL -> TR -> BR -> BL.
 */
@Immutable
data class DetectedQuad(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint,
    val autoDetected: Boolean = true,
) {
    fun corners(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun withUpdatedCorner(index: Int, point: NormalizedPoint): DetectedQuad {
        val p = point.clamped()
        return when (index) {
            0 -> copy(topLeft = p, autoDetected = false)
            1 -> copy(topRight = p, autoDetected = false)
            2 -> copy(bottomRight = p, autoDetected = false)
            3 -> copy(bottomLeft = p, autoDetected = false)
            else -> this
        }
    }

    fun rotatedClockwiseDegrees(degrees: Int): DetectedQuad {
        val turns = ((degrees / 90) % 4 + 4) % 4
        if (turns == 0) return this
        val rotatedPts = corners().map { it.rotateDegrees(turns * 90) }
        return orderPointsClockwise(rotatedPts, autoDetected)
    }

    companion object {
        fun fullFrame(): DetectedQuad = DetectedQuad(
            topLeft = NormalizedPoint(0.02f, 0.02f),
            topRight = NormalizedPoint(0.98f, 0.02f),
            bottomRight = NormalizedPoint(0.98f, 0.98f),
            bottomLeft = NormalizedPoint(0.02f, 0.98f),
            autoDetected = false,
        )

        fun defaultCentered(): DetectedQuad = DetectedQuad(
            topLeft = NormalizedPoint(0.10f, 0.12f),
            topRight = NormalizedPoint(0.90f, 0.12f),
            bottomRight = NormalizedPoint(0.90f, 0.88f),
            bottomLeft = NormalizedPoint(0.10f, 0.88f),
            autoDetected = false,
        )

        fun orderPointsClockwise(
            points: List<NormalizedPoint>,
            autoDetected: Boolean = true,
        ): DetectedQuad {
            require(points.size >= 4) { "Quad requires 4 corner points" }
            val pts = points.take(4).map { it.clamped() }
            val tl = pts.minBy { it.x + it.y }
            val br = pts.maxBy { it.x + it.y }
            val tr = pts.maxBy { it.x - it.y }
            val bl = pts.minBy { it.x - it.y }
            return DetectedQuad(
                topLeft = tl,
                topRight = tr,
                bottomRight = br,
                bottomLeft = bl,
                autoDetected = autoDetected,
            )
        }
    }
}

enum class ScanFilterMode(val label: String) {
    ORIGINAL("Asli"),
    BRIGHT_COLOR("Warna Cerah"),
    GRAYSCALE("Abu-abu"),
    BW_THRESHOLD("Hitam-Putih Tajam"),
}

data class DownscaledLumaFrame(
    val luma: ByteArray,
    val width: Int,
    val height: Int,
)

/**
 * Pure Kotlin lightweight document scanning pipeline:
 * 1. Downscaled Y-plane Sobel + Convex Hull + Douglas-Peucker paper boundary estimation.
 * 2. Perspective flattening via android.graphics.Matrix.setPolyToPoly(..., 4).
 * 3. O(N) Bradley & Roth Integral Image Adaptive Thresholding + Color/Grayscale/Whiten filters.
 */
object ScanDocumentAlgorithms {

    fun downscaleYPlaneBuffer(
        yBuffer: ByteBuffer,
        srcWidth: Int,
        srcHeight: Int,
        rowStride: Int,
        pixelStride: Int,
        targetMaxDim: Int = 160,
    ): DownscaledLumaFrame {
        val maxSrc = max(srcWidth, srcHeight).coerceAtLeast(1)
        val step = max(1, maxSrc / targetMaxDim)
        val dstW = (srcWidth / step).coerceAtLeast(8)
        val dstH = (srcHeight / step).coerceAtLeast(8)
        val out = ByteArray(dstW * dstH)
        val capacity = yBuffer.limit()

        for (dy in 0 until dstH) {
            val sy = min(srcHeight - 1, dy * step)
            val srcRowBase = sy * rowStride
            val dstRowBase = dy * dstW
            for (dx in 0 until dstW) {
                val sx = min(srcWidth - 1, dx * step)
                val offset = srcRowBase + sx * pixelStride
                out[dstRowBase + dx] = if (offset in 0 until capacity) {
                    yBuffer.get(offset)
                } else {
                    0
                }
            }
        }
        return DownscaledLumaFrame(luma = out, width = dstW, height = dstH)
    }

    fun extractDownscaledLuma(
        bitmap: Bitmap,
        targetMaxDim: Int = 160,
    ): DownscaledLumaFrame {
        val srcW = bitmap.width.coerceAtLeast(1)
        val srcH = bitmap.height.coerceAtLeast(1)
        val scale = if (max(srcW, srcH) > targetMaxDim) {
            targetMaxDim.toFloat() / max(srcW, srcH).toFloat()
        } else {
            1f
        }
        val dstW = (srcW * scale).roundToInt().coerceAtLeast(8)
        val dstH = (srcH * scale).roundToInt().coerceAtLeast(8)
        val scaled = if (dstW != srcW || dstH != srcH) {
            Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
        } else {
            bitmap
        }
        val pixels = IntArray(dstW * dstH)
        scaled.getPixels(pixels, 0, dstW, 0, 0, dstW, dstH)
        if (scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }
        val luma = ByteArray(dstW * dstH)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
            luma[i] = lum.toByte()
        }
        return DownscaledLumaFrame(luma = luma, width = dstW, height = dstH)
    }

    /**
     * Detects likely paper sheet corners on a downscaled Y-plane buffer using
     * 3x3 Sobel edge magnitudes -> perimeter sweep -> Andrew's Convex Hull ->
     * Ramer-Douglas-Peucker simplification down to 4 corners.
     */
    fun detectPaperQuadFromLuma(
        luma: ByteArray,
        width: Int,
        height: Int,
    ): DetectedQuad {
        if (width < 12 || height < 12 || luma.size < width * height) {
            return DetectedQuad.defaultCentered()
        }

        val grad = IntArray(width * height)
        var sumGrad = 0L
        var countInterior = 0

        for (y in 1 until height - 1) {
            val row = y * width
            val rowUp = (y - 1) * width
            val rowDown = (y + 1) * width
            for (x in 1 until width - 1) {
                val p00 = luma[rowUp + x - 1].toInt() and 0xFF
                val p01 = luma[rowUp + x].toInt() and 0xFF
                val p02 = luma[rowUp + x + 1].toInt() and 0xFF
                val p10 = luma[row + x - 1].toInt() and 0xFF
                val p12 = luma[row + x + 1].toInt() and 0xFF
                val p20 = luma[rowDown + x - 1].toInt() and 0xFF
                val p21 = luma[rowDown + x].toInt() and 0xFF
                val p22 = luma[rowDown + x + 1].toInt() and 0xFF

                val gx = -p00 + p02 - (2 * p10) + (2 * p12) - p20 + p22
                val gy = -p00 - (2 * p01) - p02 + p20 + (2 * p21) + p22
                val mag = abs(gx) + abs(gy)
                grad[row + x] = mag
                sumGrad += mag
                countInterior++
            }
        }

        val meanGrad = if (countInterior > 0) sumGrad.toFloat() / countInterior else 0f
        val threshold = max(meanGrad * 2.2f, 70f).toInt()

        // Sweep inward from 4 sides to capture outer document boundary while ignoring inner text noise
        val boundaryPoints = LinkedHashSet<Pair<Int, Int>>()
        val margin = 2

        for (y in margin until height - margin) {
            val row = y * width
            // Left -> right
            for (x in margin until width / 2) {
                if (grad[row + x] >= threshold) {
                    boundaryPoints.add(x to y)
                    break
                }
            }
            // Right -> left
            for (x in width - margin - 1 downTo width / 2) {
                if (grad[row + x] >= threshold) {
                    boundaryPoints.add(x to y)
                    break
                }
            }
        }
        for (x in margin until width - margin) {
            // Top -> bottom
            for (y in margin until height / 2) {
                if (grad[y * width + x] >= threshold) {
                    boundaryPoints.add(x to y)
                    break
                }
            }
            // Bottom -> top
            for (y in height - margin - 1 downTo height / 2) {
                if (grad[y * width + x] >= threshold) {
                    boundaryPoints.add(x to y)
                    break
                }
            }
        }

        if (boundaryPoints.size < 8) {
            return DetectedQuad.defaultCentered()
        }

        val pts = boundaryPoints.map { (px, py) ->
            NormalizedPoint(px.toFloat() / width.toFloat(), py.toFloat() / height.toFloat())
        }
        val hull = computeConvexHull(pts)
        if (hull.size < 4) {
            return DetectedQuad.defaultCentered()
        }

        val simplified = simplifyClosedPolygonToQuad(hull) ?: return DetectedQuad.defaultCentered()
        val quad = DetectedQuad.orderPointsClockwise(simplified, autoDetected = true)

        val area = computeQuadArea(quad)
        if (area < 0.12f || area > 0.97f || !isConvexQuad(quad)) {
            return DetectedQuad.defaultCentered()
        }
        return quad
    }

    /**
     * Simplifies a convex hull down to 4 vertices using Ramer-Douglas-Peucker
     * starting from the two furthest hull points.
     */
    fun simplifyClosedPolygonToQuad(hull: List<NormalizedPoint>): List<NormalizedPoint>? {
        if (hull.size < 4) return null
        if (hull.size == 4) return hull

        // Split closed ring at maximum diameter vertices into two open chains
        var idxA = 0
        var idxB = 1
        var maxDist = -1f
        for (i in hull.indices) {
            for (j in i + 1 until hull.size) {
                val d = hypot(hull[i].x - hull[j].x, hull[i].y - hull[j].y)
                if (d > maxDist) {
                    maxDist = d
                    idxA = i
                    idxB = j
                }
            }
        }
        if (maxDist <= 0.15f) return null

        val chain1 = mutableListOf<NormalizedPoint>()
        var idx = idxA
        while (true) {
            chain1.add(hull[idx])
            if (idx == idxB) break
            idx = (idx + 1) % hull.size
        }

        val chain2 = mutableListOf<NormalizedPoint>()
        idx = idxB
        while (true) {
            chain2.add(hull[idx])
            if (idx == idxA) break
            idx = (idx + 1) % hull.size
        }

        // Sweep Douglas-Peucker epsilon to land near 4 vertices total
        val epsilons = floatArrayOf(0.01f, 0.02f, 0.035f, 0.05f, 0.075f, 0.10f)
        for (eps in epsilons) {
            val s1 = douglasPeucker(chain1, eps)
            val s2 = douglasPeucker(chain2, eps)
            val combined = (s1.dropLast(1) + s2.dropLast(1))
            if (combined.size == 4) {
                return combined
            }
            if (combined.size in 5..7) {
                return selectFourExtremeCorners(combined)
            }
        }
        return selectFourExtremeCorners(hull)
    }

    /**
     * Ramer-Douglas-Peucker polyline simplification.
     */
    fun douglasPeucker(
        points: List<NormalizedPoint>,
        epsilon: Float,
    ): List<NormalizedPoint> {
        if (points.size <= 2) return points
        val start = points.first()
        val end = points.last()

        var maxDist = 0f
        var index = 0
        for (i in 1 until points.size - 1) {
            val d = perpendicularDistance(points[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }

        return if (maxDist > epsilon) {
            val left = douglasPeucker(points.subList(0, index + 1), epsilon)
            val right = douglasPeucker(points.subList(index, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    /**
     * Flattens perspective of the selected 4-corner quadrilateral using Android Matrix.setPolyToPoly(..., 4).
     */
    fun flattenPerspective(
        source: Bitmap,
        quad: DetectedQuad,
        maxOutputDimension: Int = 1800,
    ): Bitmap {
        val w = source.width.coerceAtLeast(1).toFloat()
        val h = source.height.coerceAtLeast(1).toFloat()

        val tlX = quad.topLeft.x * w
        val tlY = quad.topLeft.y * h
        val trX = quad.topRight.x * w
        val trY = quad.topRight.y * h
        val brX = quad.bottomRight.x * w
        val brY = quad.bottomRight.y * h
        val blX = quad.bottomLeft.x * w
        val blY = quad.bottomLeft.y * h

        val widthTop = hypot(trX - tlX, trY - tlY)
        val widthBottom = hypot(brX - blX, brY - blY)
        val heightLeft = hypot(blX - tlX, blY - tlY)
        val heightRight = hypot(brX - trX, brY - trY)

        var targetW = max(widthTop, widthBottom).roundToInt().coerceAtLeast(64)
        var targetH = max(heightLeft, heightRight).roundToInt().coerceAtLeast(64)

        val maxSide = max(targetW, targetH)
        if (maxSide > maxOutputDimension) {
            val scale = maxOutputDimension.toFloat() / maxSide.toFloat()
            targetW = (targetW * scale).roundToInt().coerceAtLeast(64)
            targetH = (targetH * scale).roundToInt().coerceAtLeast(64)
        }

        val srcPts = floatArrayOf(
            tlX, tlY,
            trX, trY,
            brX, brY,
            blX, blY,
        )
        val dstPts = floatArrayOf(
            0f, 0f,
            targetW.toFloat(), 0f,
            targetW.toFloat(), targetH.toFloat(),
            0f, targetH.toFloat(),
        )

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

        val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (ok) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            // Fallback center crop if degenerate quad points are passed
            val dstRect = android.graphics.Rect(0, 0, targetW, targetH)
            canvas.drawBitmap(source, null, dstRect, paint)
        }
        return output
    }

    fun rotateBitmap90(
        bitmap: Bitmap,
        quarterTurns: Int,
    ): Bitmap {
        val turns = ((quarterTurns % 4) + 4) % 4
        if (turns == 0) return bitmap
        val matrix = Matrix().apply { postRotate(turns * 90f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * Full scan post-processing pipeline: perspective warp -> 90deg rotation -> enhancement filter.
     */
    fun processScannedPageBitmap(
        source: Bitmap,
        quad: DetectedQuad,
        rotationQuarterTurns: Int,
        filterMode: ScanFilterMode,
        maxOutputDimension: Int = 1800,
    ): Bitmap {
        val warped = flattenPerspective(
            source = source,
            quad = quad,
            maxOutputDimension = maxOutputDimension,
        )
        val rotated = rotateBitmap90(warped, rotationQuarterTurns)
        if (rotated !== warped && !warped.isRecycled) {
            warped.recycle()
        }
        val mutable = if (rotated.isMutable && rotated.config == Bitmap.Config.ARGB_8888) {
            rotated
        } else {
            val copy = rotated.copy(Bitmap.Config.ARGB_8888, true)
            if (copy !== rotated && !rotated.isRecycled) {
                rotated.recycle()
            }
            copy
        }

        when (filterMode) {
            ScanFilterMode.ORIGINAL -> Unit
            ScanFilterMode.BRIGHT_COLOR -> {
                ImageProcessor.applyVisualFiltersInPlace(
                    bitmap = mutable,
                    monochrome = false,
                    whitenBackground = true,
                    contrast = 1.08f,
                )
            }
            ScanFilterMode.GRAYSCALE -> {
                ImageProcessor.applyVisualFiltersInPlace(
                    bitmap = mutable,
                    monochrome = true,
                    whitenBackground = true,
                    contrast = 1.16f,
                )
            }
            ScanFilterMode.BW_THRESHOLD -> {
                applyBradleyRothThresholdInPlace(mutable)
            }
        }
        return mutable
    }

    fun applyBradleyRothThresholdInPlace(
        bitmap: Bitmap,
        windowFraction: Float = 0.125f,
        tPercent: Float = 0.15f,
    ) {
        if (bitmap.isRecycled || !bitmap.isMutable) return
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        applyBradleyRothThresholdPixels(
            pixels = pixels,
            width = w,
            height = h,
            windowFraction = windowFraction,
            tPercent = tPercent,
        )
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    /**
     * True O(N) Bradley & Roth Adaptive Thresholding using a 64-bit LongArray summed-area
     * integral image and pure integer arithmetic in the thresholding pass.
     */
    fun applyBradleyRothThresholdPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        windowFraction: Float = 0.125f,
        tPercent: Float = 0.15f,
    ) {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return

        val n = width * height
        val lumArray = IntArray(n)
        val integral = LongArray(n)

        for (y in 0 until height) {
            var rowSum = 0L
            val rowOffset = y * width
            val prevRowOffset = (y - 1) * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                val c = pixels[idx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
                lumArray[idx] = lum
                rowSum += lum
                integral[idx] = if (y == 0) rowSum else integral[prevRowOffset + x] + rowSum
            }
        }

        val s = ((max(width, height) * windowFraction) / 2f).roundToInt().coerceIn(4, 64)
        val thresholdFactor = ((1f - tPercent).coerceIn(0.4f, 0.99f) * 100f).roundToInt().toLong()

        for (y in 0 until height) {
            val y1 = max(0, y - s)
            val y2 = min(height - 1, y + s)
            val rowOffset = y * width
            val rowY2 = y2 * width
            val rowY1Minus = (y1 - 1) * width
            val rowH = (y2 - y1 + 1).toLong()

            for (x in 0 until width) {
                val x1 = max(0, x - s)
                val x2 = min(width - 1, x + s)
                val count = (x2 - x1 + 1).toLong() * rowH

                var sum = integral[rowY2 + x2]
                if (x1 > 0) sum -= integral[rowY2 + x1 - 1]
                if (y1 > 0) sum -= integral[rowY1Minus + x2]
                if (x1 > 0 && y1 > 0) sum += integral[rowY1Minus + x1 - 1]

                val idx = rowOffset + x
                val isDark = (lumArray[idx].toLong() * count * 100L) < (sum * thresholdFactor)
                pixels[idx] = if (isDark) Color.BLACK else Color.WHITE
            }
        }
    }

    private fun computeConvexHull(points: List<NormalizedPoint>): List<NormalizedPoint> {
        if (points.size <= 3) return points
        val sorted = points.sortedWith(compareBy<NormalizedPoint> { it.x }.thenBy { it.y })
        val lower = mutableListOf<NormalizedPoint>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0f) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }
        val upper = mutableListOf<NormalizedPoint>()
        for (i in sorted.indices.reversed()) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0f) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        return lower + upper
    }

    private fun selectFourExtremeCorners(points: List<NormalizedPoint>): List<NormalizedPoint> {
        val tl = points.minBy { it.x + it.y }
        val br = points.maxBy { it.x + it.y }
        val tr = points.maxBy { it.x - it.y }
        val bl = points.minBy { it.x - it.y }
        return listOf(tl, tr, br, bl)
    }

    private fun cross(o: NormalizedPoint, a: NormalizedPoint, b: NormalizedPoint): Float {
        return (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
    }

    private fun perpendicularDistance(
        p: NormalizedPoint,
        a: NormalizedPoint,
        b: NormalizedPoint,
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }

    private fun computeQuadArea(q: DetectedQuad): Float {
        val pts = q.corners()
        var sum = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            sum += pts[i].x * pts[j].y - pts[j].x * pts[i].y
        }
        return abs(sum) * 0.5f
    }

    private fun isConvexQuad(q: DetectedQuad): Boolean {
        val pts = q.corners()
        var sign = 0
        for (i in 0 until 4) {
            val c = cross(pts[i], pts[(i + 1) % 4], pts[(i + 2) % 4])
            if (abs(c) < 1e-5f) return false
            val currentSign = if (c > 0f) 1 else -1
            if (sign == 0) {
                sign = currentSign
            } else if (sign != currentSign) {
                return false
            }
        }
        return true
    }
}
