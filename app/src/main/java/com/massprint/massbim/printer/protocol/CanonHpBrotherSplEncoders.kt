package com.massprint.massbim.printer.protocol

import android.graphics.Bitmap
import com.massprint.massbim.core.workspace.PrintColorMode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin Canon IVEC / BJL-USB encoder (PIXMA iP2770 / MP287 / G2010):
 * Wraps job/page lifecycle with BJLSTART..BJLEND + XML IVEC commands and Deflate-compressed
 * 24-bit RGB / 8-bit grayscale raster bands.
 */
class CanonIvecEncoder : PageStreamEncoder {

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        val bjl = "BJLSTART\nControlMode=IVEC\nAutoPowerOn=ON\nBJLEND\n".toByteArray(Charsets.US_ASCII)
        val xmlStart = """
            <?xml version="1.0" encoding="utf-8"?>
            <cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/">
              <ivec:contents>
                <ivec:operation>StartJob</ivec:operation>
                <ivec:param_set servicetype="print">
                  <ivec:jobID>1</ivec:jobID>
                  <ivec:copies>${copies.coerceIn(1, 99)}</ivec:copies>
                </ivec:param_set>
              </ivec:contents>
            </cmd>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        emit(bjl + xmlStart + byteArrayOf(0x0A))
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        val colorStr = if (meta.colorMode == PrintColorMode.MONOCHROME) "Gray" else "RGB"
        val xmlPage = """
            <cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/">
              <ivec:contents>
                <ivec:operation>StartPage</ivec:operation>
                <ivec:param_set servicetype="print">
                  <ivec:pageNumber>${meta.pageNumber}</ivec:pageNumber>
                  <ivec:width>${meta.widthPx}</ivec:width>
                  <ivec:height>${meta.heightPx}</ivec:height>
                  <ivec:dpi>${meta.dpi}</ivec:dpi>
                  <ivec:colorSpace>$colorStr</ivec:colorSpace>
                </ivec:param_set>
              </ivec:contents>
            </cmd>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        emit(xmlPage + byteArrayOf(0x0A))
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        val rawRgb = StripPixelExtractor.extractRgb24Bytes(bitmap)
        val deflated = DeflateEncoder.compress(rawRgb)
        // Canon ESC ( F raster band block: [ESC ( F][len4B LE][topY 4B][rows 2B][deflated RGB]
        val payloadLen = 6 + deflated.size
        val out = ByteArrayOutputStream(9 + payloadLen)
        out.write(byteArrayOf(0x1B, 0x28, 0x46))
        out.write(int32LE(payloadLen))
        out.write(int32LE(stripTopPx))
        out.write(bitmap.height and 0xFF)
        out.write((bitmap.height ushr 8) and 0xFF)
        out.write(deflated)
        emit(out.toByteArray())
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        val xmlEndPage = """
            <cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/">
              <ivec:contents><ivec:operation>EndPage</ivec:operation></ivec:contents>
            </cmd>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        emit(xmlEndPage + byteArrayOf(0x0C))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        val xmlEndJob = """
            <cmd xmlns:ivec="http://www.canon.com/ns/cmd/2008/07/common/">
              <ivec:contents><ivec:operation>EndJob</ivec:operation></ivec:contents>
            </cmd>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        emit(xmlEndJob + byteArrayOf(0x0A))
    }

    private fun int32LE(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
}

/**
 * Pure Kotlin HP PCL 3 GUI / PCL 5-6 raster encoder.
 */
class HpPclEncoder : PageStreamEncoder {

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        val pjl = "\u001B%-12345X@PJL JOB NAME=\"${jobName.take(40)}\"\r\n" +
            "@PJL SET COPIES=${copies.coerceIn(1, 99)}\r\n" +
            "@PJL ENTER LANGUAGE=PCL\r\n" +
            "\u001BE"
        emit(pjl.toByteArray(Charsets.US_ASCII))
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        val setup = "\u001B*t${meta.dpi}R" + // Resolution
            "\u001B*r${meta.widthPx}S" + // Source raster width
            "\u001B*r1A" + // Start raster graphics at left margin
            "\u001B*b2M" // Compression mode 2 = TIFF PackBits
        emit(setup.toByteArray(Charsets.US_ASCII))
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = StripPixelExtractor.extractArgbPixels(bitmap)
        val monoPacked = StripPixelExtractor.extract1BitThresholdRows(pixels, w, h)
        val bytesPerRow = (w + 7) / 8
        val out = ByteArrayOutputStream(monoPacked.size + h * 8)

        for (y in 0 until h) {
            val rowSlice = monoPacked.copyOfRange(y * bytesPerRow, (y + 1) * bytesPerRow)
            val compressed = PackBitsEncoder.encode(rowSlice)
            out.write("\u001B*b${compressed.size}W".toByteArray(Charsets.US_ASCII))
            out.write(compressed)
        }
        emit(out.toByteArray())
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        emit("\u001B*rC\u000C".toByteArray(Charsets.US_ASCII))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        emit("\u001BE\u001B%-12345X@PJL EOJ\r\n\u001B%-12345X".toByteArray(Charsets.US_ASCII))
    }
}

/**
 * Pure Kotlin Brother Raster encoder (ESC i a 0x01 / PackBits compression 'M' 0x02 / 'g' line).
 */
class BrotherRasterEncoder : PageStreamEncoder {

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        val init = byteArrayOf(0x1B, 0x40) + // ESC @
            byteArrayOf(0x1B, 0x69, 0x61, 0x01) + // ESC i a 0x01 (Switch to raster mode)
            byteArrayOf(0x4D, 0x02) // Compression = TIFF PackBits
        emit(init)
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        // ESC i z media header (10 bytes)
        val header = byteArrayOf(
            0x1B, 0x69, 0x7A,
            0x86.toByte(), 0x00,
            (meta.paperSize.widthMm.toInt() and 0xFF).toByte(),
            0x00,
            (meta.heightPx and 0xFF).toByte(),
            ((meta.heightPx ushr 8) and 0xFF).toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
        )
        emit(header)
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = StripPixelExtractor.extractArgbPixels(bitmap)
        val monoPacked = StripPixelExtractor.extract1BitThresholdRows(pixels, w, h)
        val bytesPerRow = (w + 7) / 8
        val out = ByteArrayOutputStream(monoPacked.size + h * 4)

        for (y in 0 until h) {
            val rowSlice = monoPacked.copyOfRange(y * bytesPerRow, (y + 1) * bytesPerRow)
            val compressed = PackBitsEncoder.encode(rowSlice)
            out.write('g'.code)
            out.write(compressed.size and 0xFF)
            out.write((compressed.size ushr 8) and 0xFF)
            out.write(compressed)
        }
        emit(out.toByteArray())
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        // Print & feed command 0x1A
        emit(byteArrayOf(0x1A))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        emit(byteArrayOf(0x1B, 0x40))
    }
}

/**
 * Pure Kotlin Samsung / Xerox SPL (QPDL) banded raster encoder.
 */
class SamsungSplEncoder : PageStreamEncoder {

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        val pjl = "\u001B%-12345X@PJL DEFAULT SERVICEDATE=20261216\r\n" +
            "@PJL SET COPIES=${copies.coerceIn(1, 99)}\r\n" +
            "@PJL ENTER LANGUAGE = QPDL\r\n"
        emit(pjl.toByteArray(Charsets.US_ASCII))
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        // QPDL Begin Page signature 0x00 + version + resolution + width + height
        val buf = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(0x00)
            put((meta.dpi / 100).toByte())
            putShort(1) // copies
            put(0x00) // A4 paper code
            putShort(meta.widthPx.toShort())
            putShort(meta.heightPx.toShort())
            put(0x01) // mono/plane
            putInt(0)
            putInt(0)
        }
        emit(buf.array())
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = StripPixelExtractor.extractArgbPixels(bitmap)
        val monoPacked = StripPixelExtractor.extract1BitThresholdRows(pixels, w, h)
        val compressed = DeflateEncoder.compress(monoPacked)

        // QPDL Band Record: 0x0C + bandIndex + widthBytes + bandHeight + compression(0x13=zlib) + size(4B LE) + data
        val header = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(0x0C)
            put((stripTopPx / 256).toByte())
            putShort(((w + 7) / 8).toShort())
            putShort(h.toShort())
            put(0x13) // zlib/deflate band compression
            putInt(compressed.size)
            putShort(0)
        }.array()
        emit(header + compressed)
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        // End of Page record 0x01
        emit(byteArrayOf(0x01, 0x00, 0x00))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        emit("\u001B%-12345X".toByteArray(Charsets.US_ASCII))
    }
}
