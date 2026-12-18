package com.massbim.massprint.printer.protocol

import android.graphics.Bitmap
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintQuality
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

data class PrintPageMetadata(
    val pageNumber: Int,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    val paperSize: PaperSize,
    val colorMode: PrintColorMode,
    val quality: PrintQuality,
)

/**
 * Streaming protocol encoder connected directly to 256 px BandedStripRenderer frames.
 * Every strip is encoded and emitted immediately so RAM stays < 15 MB.
 */
interface PageStreamEncoder {
    suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit)
    suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit)
    suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    )
    suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit)
    suspend fun endJob(emit: suspend (ByteArray) -> Unit)
}

object PackBitsEncoder {
    /**
     * Standard TIFF / Epson ESC/P2 / HP PCL PackBits RLE encoder.
     */
    fun encode(input: ByteArray): ByteArray {
        if (input.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream(input.size + 16)
        var i = 0
        val n = input.size
        while (i < n) {
            // Check for run of identical bytes (min length 2, max 128)
            var runLen = 1
            while (i + runLen < n && runLen < 128 && input[i + runLen] == input[i]) {
                runLen++
            }
            if (runLen >= 2) {
                out.write((257 - runLen) and 0xFF) // -(runLen - 1)
                out.write(input[i].toInt() and 0xFF)
                i += runLen
            } else {
                // Literal run up to 128 bytes; stop if next 2 bytes form a replicate run
                val litStart = i
                var litLen = 0
                while (i < n && litLen < 128) {
                    if (i + 2 < n && input[i] == input[i + 1] && input[i] == input[i + 2]) {
                        break
                    }
                    i++
                    litLen++
                }
                if (litLen > 0) {
                    out.write((litLen - 1) and 0xFF)
                    out.write(input, litStart, litLen)
                }
            }
        }
        return out.toByteArray()
    }
}

object DeflateEncoder {
    fun compress(input: ByteArray, level: Int = Deflater.DEFAULT_COMPRESSION): ByteArray {
        if (input.isEmpty()) return ByteArray(0)
        val deflater = Deflater(level)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size / 2 + 32)
            val buffer = ByteArray(4096)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                if (count > 0) {
                    out.write(buffer, 0, count)
                } else {
                    break
                }
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }
}

object StripPixelExtractor {
    fun extractRgb24Bytes(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h * 3)
        var dst = 0
        for (c in pixels) {
            out[dst++] = ((c ushr 16) and 0xFF).toByte()
            out[dst++] = ((c ushr 8) and 0xFF).toByte()
            out[dst++] = (c and 0xFF).toByte()
        }
        return out
    }

    fun extractArgbPixels(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return pixels
    }

    /**
     * Converts ARGB strip pixels into packed 1-bit monochrome raster rows (1 = black ink dot).
     */
    fun extract1BitThresholdRows(pixels: IntArray, width: Int, height: Int, threshold: Int = 148): ByteArray {
        val bytesPerRow = (width + 7) / 8
        val out = ByteArray(bytesPerRow * height)
        for (y in 0 until height) {
            val rowOff = y * width
            val dstRow = y * bytesPerRow
            for (x in 0 until width) {
                val c = pixels[rowOff + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = (77 * r + 150 * g + 29 * b) shr 8
                if (lum < threshold) {
                    val byteIdx = dstRow + (x ushr 3)
                    val bitMask = 0x80 ushr (x and 7)
                    out[byteIdx] = (out[byteIdx].toInt() or bitMask).toByte()
                }
            }
        }
        return out
    }
}
