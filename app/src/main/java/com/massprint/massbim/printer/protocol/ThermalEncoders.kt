package com.massprint.massbim.printer.protocol

import android.graphics.Bitmap
import com.massprint.massbim.core.workspace.PaperSize
import java.io.ByteArrayOutputStream

/**
 * Pure Kotlin ESC/POS raster encoder (GS v 0) with seamless Floyd-Steinberg 1-bit dithering
 * for 58mm (384 dot) and 80mm (576 dot) Bluetooth/USB thermal receipt printers.
 */
class EscPosThermalEncoder(
    private val targetDotsWidth: Int = FloydSteinbergDithering.DOTS_58MM,
) : PageStreamEncoder {

    private var carryErrorRow = FloatArray(targetDotsWidth.coerceAtLeast(8))

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        // ESC @ (Reset thermal printer)
        emit(byteArrayOf(0x1B, 0x40))
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        carryErrorRow = FloatArray(targetDotsWidth.coerceAtLeast(8))
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        val pixels = StripPixelExtractor.extractArgbPixels(bitmap)
        val safeDots = targetDotsWidth.coerceAtLeast(8)
        val widthBytes = (safeDots + 7) / 8
        val dithered = FloydSteinbergDithering.ditherTo1BitPacked(
            pixels = pixels,
            width = bitmap.width,
            height = bitmap.height,
            targetDotsWidth = safeDots,
            carryErrorRow = carryErrorRow,
            invertPolarity = false,
        )

        // GS v 0 m xL xH yL yH d1...dk
        val out = ByteArrayOutputStream(8 + dithered.size)
        out.write(0x1D) // GS
        out.write(0x76) // 'v'
        out.write(0x30) // '0'
        out.write(0x00) // Normal density mode
        out.write(widthBytes and 0xFF)
        out.write((widthBytes ushr 8) and 0xFF)
        out.write(bitmap.height and 0xFF)
        out.write((bitmap.height ushr 8) and 0xFF)
        out.write(dithered)
        emit(out.toByteArray())
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        // ESC d 3 (Feed 3 lines after each page/receipt)
        emit(byteArrayOf(0x1B, 0x64, 0x03))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        // Feed & partial cut (GS V 66 00 — safely ignored by printers without auto-cutter)
        emit(byteArrayOf(0x1B, 0x64, 0x02, 0x1D, 0x56, 0x42, 0x00))
    }
}

/**
 * Pure Kotlin TSPL label encoder (SIZE, GAP, CLS, BITMAP, PRINT) with 1-bit Floyd-Steinberg
 * dithering for thermal marketplace shipping label printers.
 */
class TsplLabelEncoder(
    private val targetDotsWidth: Int = FloydSteinbergDithering.DOTS_80MM,
) : PageStreamEncoder {

    private var carryErrorRow = FloatArray(targetDotsWidth.coerceAtLeast(8))

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) = Unit

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        carryErrorRow = FloatArray(targetDotsWidth.coerceAtLeast(8))
        val widthMm = when (meta.paperSize) {
            PaperSize.THERMAL_58 -> 58
            PaperSize.THERMAL_80 -> 80
            PaperSize.A6 -> 100
            else -> 100
        }
        val heightMm = when (meta.paperSize) {
            PaperSize.A6 -> 150
            else -> 150
        }
        val header = buildString {
            append("SIZE $widthMm mm, $heightMm mm\r\n")
            append("GAP 2 mm, 0 mm\r\n")
            append("DIRECTION 1\r\n")
            append("CLS\r\n")
        }.toByteArray(Charsets.US_ASCII)
        emit(header)
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        val pixels = StripPixelExtractor.extractArgbPixels(bitmap)
        val safeDots = targetDotsWidth.coerceAtLeast(8)
        val widthBytes = (safeDots + 7) / 8
        // TSPL BITMAP uses 0 = black dot, 1 = white
        val dithered = FloydSteinbergDithering.ditherTo1BitPacked(
            pixels = pixels,
            width = bitmap.width,
            height = bitmap.height,
            targetDotsWidth = safeDots,
            carryErrorRow = carryErrorRow,
            invertPolarity = true,
        )

        val cmd = "BITMAP 0,$stripTopPx,$widthBytes,${bitmap.height},0,".toByteArray(Charsets.US_ASCII)
        emit(cmd + dithered + "\r\n".toByteArray(Charsets.US_ASCII))
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        emit("PRINT 1,1\r\n".toByteArray(Charsets.US_ASCII))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) = Unit
}
