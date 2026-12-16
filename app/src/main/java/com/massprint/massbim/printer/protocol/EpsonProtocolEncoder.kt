package com.massprint.massbim.printer.protocol

import android.graphics.Bitmap
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintQuality
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin Epson ESC/P2 encoder for L350 / L120 / L310 series:
 * - 0x00*3 + ESC 0x01 @EJL 1284.4
 * - ESC @
 * - ESC ( R "REMOTE1"
 * - ESC ( G
 * - 5-byte exact ESC ( U (page, vertical, horizontal units + 1440 base)
 * - ESC i with PackBits RLE (CMYK / K planes)
 * - 0x0C Form Feed
 */
class EpsonEscp2Encoder : PageStreamEncoder {

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        emit(buildJobInitSequence())
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        val dpi = when (meta.quality) {
            PrintQuality.INK_SAVER, PrintQuality.STANDARD -> 360
            PrintQuality.SHARP_PHOTO -> 720
        }
        emit(buildPageHeaderSequence(meta.paperSize, dpi, meta.widthPx, meta.heightPx))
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
        val out = ByteArrayOutputStream(w * h / 2 + 64)

        // Position vertical print head at stripTopPx using ESC ( V
        out.write(buildSetVerticalPositionCommand(stripTopPx))

        if (meta.colorMode == PrintColorMode.MONOCHROME) {
            val kPlane = extractCmykPlane1Bit(pixels, w, h, planeColor = 0)
            val packed = PackBitsEncoder.encode(kPlane)
            out.write(buildEscICommand(colorCode = 0x00, bytesPerRow = (w + 7) / 8, rows = h, compressed = packed))
        } else {
            // Emit Black(0x00), Cyan(0x02), Magenta(0x01), Yellow(0x04) planes in ESC/P2 order
            val planes = intArrayOf(0x00, 0x02, 0x01, 0x04)
            val bytesPerRow = (w + 7) / 8
            for (colorCode in planes) {
                val planeData = extractCmykPlane1Bit(pixels, w, h, planeColor = colorCode)
                val packed = PackBitsEncoder.encode(planeData)
                out.write(buildEscICommand(colorCode = colorCode, bytesPerRow = bytesPerRow, rows = h, compressed = packed))
                // Return horizontal head to 0 between color passes
                out.write(byteArrayOf(0x0D))
            }
        }
        emit(out.toByteArray())
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        // 0x0C Form Feed
        emit(byteArrayOf(0x0C))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        // Exit packet mode cleanly + reset
        emit(byteArrayOf(0x1B, 0x40))
    }

    companion object {
        fun buildJobInitSequence(): ByteArray {
            val baos = ByteArrayOutputStream(128)
            // 3 null wake-up bytes + ESC 0x01 @EJL 1284.4
            baos.write(byteArrayOf(0x00, 0x00, 0x00, 0x1B, 0x01))
            baos.write("@EJL 1284.4\n@EJL     \n".toByteArray(Charsets.US_ASCII))
            // ESC @ (Reset)
            baos.write(byteArrayOf(0x1B, 0x40))
            // ESC ( R "REMOTE1" (enter & exit remote setup cleanly)
            baos.write(buildRemote1Command())
            // ESC ( G (Enter Graphics Mode)
            baos.write(byteArrayOf(0x1B, 0x28, 0x47, 0x01, 0x00, 0x01))
            return baos.toByteArray()
        }

        fun buildRemote1Command(): ByteArray {
            val baos = ByteArrayOutputStream(48)
            // ESC ( R 0x08 0x00 0x00 "REMOTE1"
            baos.write(byteArrayOf(0x1B, 0x28, 0x52, 0x08, 0x00, 0x00))
            baos.write("REMOTE1".toByteArray(Charsets.US_ASCII))
            // SN (Select Nozzle / Paper Setup) + LD (Load Defaults) + Exit Remote (ESC 00 00 00)
            baos.write("LD".toByteArray(Charsets.US_ASCII))
            baos.write(byteArrayOf(0x00, 0x00))
            baos.write(byteArrayOf(0x1B, 0x00, 0x00, 0x00))
            return baos.toByteArray()
        }

        /**
         * Exact 5-byte payload ESC ( U command:
         * 1B 28 55 05 00 <pageUnit> <vUnit> <hUnit> <baseLow> <baseHigh>
         */
        fun buildEscU5ByteCommand(dpi: Int): ByteArray {
            val unitDivisor = if (dpi >= 720) 2 else 4 // 1440 / 4 = 360 DPI, 1440 / 2 = 720 DPI
            val base = 1440
            return byteArrayOf(
                0x1B, 0x28, 0x55,
                0x05, 0x00,
                unitDivisor.toByte(),
                unitDivisor.toByte(),
                unitDivisor.toByte(),
                (base and 0xFF).toByte(),
                ((base ushr 8) and 0xFF).toByte(),
            )
        }

        fun buildPageHeaderSequence(
            paperSize: PaperSize,
            dpi: Int,
            widthPx: Int,
            heightPx: Int,
        ): ByteArray {
            val baos = ByteArrayOutputStream(64)
            baos.write(buildEscU5ByteCommand(dpi))

            // ESC ( C (4-byte page length at current pageUnit)
            val pageLenUnits = ((paperSize.heightMm / 25.4f) * dpi).toInt().coerceAtLeast(heightPx)
            baos.write(byteArrayOf(0x1B, 0x28, 0x43, 0x04, 0x00))
            baos.write(int32LE(pageLenUnits))

            // ESC ( c (8-byte top & bottom margins)
            val topMarginUnits = ((3f / 25.4f) * dpi).toInt()
            val bottomMarginUnits = pageLenUnits - topMarginUnits
            baos.write(byteArrayOf(0x1B, 0x28, 0x63, 0x08, 0x00))
            baos.write(int32LE(topMarginUnits))
            baos.write(int32LE(bottomMarginUnits))

            return baos.toByteArray()
        }

        fun buildSetVerticalPositionCommand(yUnits: Int): ByteArray {
            return byteArrayOf(0x1B, 0x28, 0x56, 0x04, 0x00) + int32LE(yUnits)
        }

        fun buildEscICommand(
            colorCode: Int,
            bytesPerRow: Int,
            rows: Int,
            compressed: ByteArray,
        ): ByteArray {
            val baos = ByteArrayOutputStream(10 + compressed.size)
            baos.write(0x1B) // ESC
            baos.write(0x69) // 'i'
            baos.write(colorCode and 0xFF)
            baos.write(0x01) // compression = PackBits RLE
            baos.write(0x01) // 1 bit per pixel
            baos.write(bytesPerRow and 0xFF)
            baos.write((bytesPerRow ushr 8) and 0xFF)
            baos.write(rows and 0xFF)
            baos.write((rows ushr 8) and 0xFF)
            baos.write(compressed)
            return baos.toByteArray()
        }

        private fun extractCmykPlane1Bit(
            pixels: IntArray,
            width: Int,
            height: Int,
            planeColor: Int,
        ): ByteArray {
            val bytesPerRow = (width + 7) / 8
            val out = ByteArray(bytesPerRow * height)
            for (y in 0 until height) {
                val rowOff = y * width
                val dstOff = y * bytesPerRow
                for (x in 0 until width) {
                    val c = pixels[rowOff + x]
                    val r = (c ushr 16) and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = c and 0xFF

                    val cmykC = 255 - r
                    val cmykM = 255 - g
                    val cmykY = 255 - b
                    val k = minOf(cmykC, minOf(cmykM, cmykY))

                    // Ordered Bayer 2x2 threshold for clean tone separation without full-page RAM
                    val bayerThreshold = (((x and 1) shl 1) or (y and 1)) * 42 + 64
                    val dotOn = when (planeColor) {
                        0x00 -> k > bayerThreshold // Black
                        0x02 -> (cmykC - k) > bayerThreshold // Cyan
                        0x01 -> (cmykM - k) > bayerThreshold // Magenta
                        0x04 -> (cmykY - k) > bayerThreshold // Yellow
                        else -> false
                    }
                    if (dotOn) {
                        val idx = dstOff + (x ushr 3)
                        out[idx] = (out[idx].toInt() or (0x80 ushr (x and 7))).toByte()
                    }
                }
            }
            return out
        }

        private fun int32LE(value: Int): ByteArray {
            return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
        }
    }
}

/**
 * Pure Kotlin Epson ESC/P-R encoder for modern EcoTank models (L3210/L3250/L4150/etc.):
 * Uses structured ESC/P-R packets: startjob (stjb), startpage (stpg), dsnd (24-bit RGB band),
 * endpage (edpg), endjob (edjb).
 */
class EpsonEscprEncoder : PageStreamEncoder {

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        val baos = ByteArrayOutputStream(64)
        // Enter ESC/P-R packet mode via EJL + ESC @
        baos.write(byteArrayOf(0x1B, 0x01))
        baos.write("@EJL 1284.4\n@EJL     \n".toByteArray(Charsets.US_ASCII))
        baos.write(buildEscprPacket("stjb", byteArrayOf(0x00, 0x00, 0x00, copies.coerceIn(1, 99).toByte())))
        emit(baos.toByteArray())
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        val mediaId = when (meta.paperSize) {
            PaperSize.A4 -> 0x01
            PaperSize.F4 -> 0x0A
            PaperSize.A6 -> 0x03
            else -> 0x01
        }
        val payload = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(meta.widthPx)
            putInt(meta.heightPx)
            putShort(meta.dpi.toShort())
            put(mediaId.toByte())
            put(if (meta.colorMode == PrintColorMode.MONOCHROME) 0x00 else 0x01)
            putInt(meta.pageNumber)
        }.array()
        emit(buildEscprPacket("stpg", payload))
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        // ESC/P-R dsnd packet: [topY(4B BE)][height(2B BE)][width(2B BE)][compression=0][24-bit RGB]
        val rgb24 = StripPixelExtractor.extractRgb24Bytes(bitmap)
        val header = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(stripTopPx)
            putShort(bitmap.height.toShort())
            putShort(bitmap.width.toShort())
            put(0x00) // raw 24-bit RGB
        }.array()
        emit(buildEscprPacket("dsnd", header + rgb24))
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        emit(buildEscprPacket("edpg", byteArrayOf(0x00)))
    }

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) {
        emit(buildEscprPacket("edjb", byteArrayOf(0x00)))
    }

    companion object {
        fun buildEscprPacket(command4Chars: String, payload: ByteArray): ByteArray {
            val cmd = command4Chars.padEnd(4, ' ').take(4).toByteArray(Charsets.US_ASCII)
            val baos = ByteArrayOutputStream(12 + payload.size)
            // ESC 'q' + 4-byte command + 4-byte BE length + payload
            baos.write(0x1B)
            baos.write('q'.code)
            baos.write(cmd)
            baos.write((payload.size ushr 24) and 0xFF)
            baos.write((payload.size ushr 16) and 0xFF)
            baos.write((payload.size ushr 8) and 0xFF)
            baos.write(payload.size and 0xFF)
            baos.write(payload)
            return baos.toByteArray()
        }
    }
}
