package com.massbim.massprint.printer.protocol

import android.graphics.Bitmap
import com.massbim.massprint.core.workspace.PrintColorMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Pure Kotlin IPP v2.0 Print-Job (0x0002) encoder supporting:
 * - PWG Raster ("image/pwg-raster", "RaS2" sync + 1796-byte PWG Page Header)
 * - PDF Direct ("application/pdf")
 * Usable over both Wi-Fi IPP sockets and IPP-over-USB (interfaceProtocol == 0x04).
 */
class IppProtocolEncoder(
    private val printerUri: String = "ipp://localhost/ipp/print",
    private val documentFormat: String = MIME_PWG_RASTER,
) : PageStreamEncoder {

    private var wroteSyncWord = false

    override suspend fun beginJob(jobName: String, copies: Int, emit: suspend (ByteArray) -> Unit) {
        wroteSyncWord = false
        val ippHeader = buildPrintJobAttributes(
            printerUri = printerUri,
            jobName = jobName,
            documentFormat = documentFormat,
            copies = copies,
        )
        emit(ippHeader)
    }

    override suspend fun beginPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) {
        if (documentFormat == MIME_PDF) return
        val out = ByteArrayOutputStream(1800)
        if (!wroteSyncWord) {
            out.write(PWG_SYNC_RAS2)
            wroteSyncWord = true
        }
        out.write(buildPwgPageHeader(meta))
        emit(out.toByteArray())
    }

    override suspend fun encodeStrip(
        bitmap: Bitmap,
        stripTopPx: Int,
        meta: PrintPageMetadata,
        emit: suspend (ByteArray) -> Unit,
    ) {
        if (documentFormat == MIME_PDF) return
        val w = bitmap.width
        val h = bitmap.height
        val pixels = StripPixelExtractor.extractArgbPixels(bitmap)
        val isMono = meta.colorMode == PrintColorMode.MONOCHROME
        val encoded = ByteArrayOutputStream(w * h)

        for (y in 0 until h) {
            val rowOff = y * w
            val rawRow = if (isMono) {
                ByteArray(w) { x ->
                    val c = pixels[rowOff + x]
                    val r = (c ushr 16) and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = c and 0xFF
                    ((77 * r + 150 * g + 29 * b) shr 8).toByte()
                }
            } else {
                ByteArray(w * 3).also { buf ->
                    var d = 0
                    for (x in 0 until w) {
                        val c = pixels[rowOff + x]
                        buf[d++] = ((c ushr 16) and 0xFF).toByte()
                        buf[d++] = ((c ushr 8) and 0xFF).toByte()
                        buf[d++] = (c and 0xFF).toByte()
                    }
                }
            }
            // Repeat count 0 (1 line) + PackBits encoded line per PWG Raster spec
            encoded.write(0x00)
            encoded.write(PackBitsEncoder.encode(rawRow))
        }
        emit(encoded.toByteArray())
    }

    override suspend fun endPage(meta: PrintPageMetadata, emit: suspend (ByteArray) -> Unit) = Unit

    override suspend fun endJob(emit: suspend (ByteArray) -> Unit) = Unit

    companion object {
        const val OP_PRINT_JOB: Short = 0x0002
        const val MIME_PWG_RASTER = "image/pwg-raster"
        const val MIME_PDF = "application/pdf"
        val PWG_SYNC_RAS2 = byteArrayOf('R'.code.toByte(), 'a'.code.toByte(), 'S'.code.toByte(), '2'.code.toByte())

        fun buildPrintJobAttributes(
            printerUri: String,
            jobName: String,
            documentFormat: String = MIME_PWG_RASTER,
            copies: Int = 1,
            requestId: Int = 1,
        ): ByteArray {
            val baos = ByteArrayOutputStream(512)
            val dos = DataOutputStream(baos)

            // IPP 2.0 header: major(2), minor(0), opId(0x0002 = Print-Job), requestId
            dos.writeByte(0x02)
            dos.writeByte(0x00)
            dos.writeShort(OP_PRINT_JOB.toInt())
            dos.writeInt(requestId)

            // Operation attributes group (tag = 0x01)
            dos.writeByte(0x01)
            writeAttr(dos, 0x47, "attributes-charset", "utf-8")
            writeAttr(dos, 0x48, "attributes-natural-language", "en")
            writeAttr(dos, 0x45, "printer-uri", printerUri)
            writeAttr(dos, 0x42, "requesting-user-name", "MassPrint")
            writeAttr(dos, 0x42, "job-name", jobName.take(80).ifBlank { "Dokumen Mass Print" })
            writeAttr(dos, 0x49, "document-format", documentFormat)

            if (copies > 1) {
                // Job attributes group (tag = 0x02)
                dos.writeByte(0x02)
                writeIntAttr(dos, 0x21, "copies", copies.coerceIn(1, 99))
            }

            // End of attributes tag (0x03)
            dos.writeByte(0x03)
            dos.flush()
            return baos.toByteArray()
        }

        /**
         * Builds a compliant 1796-byte PWG Raster Page Header (CUPS/PWG-5102.4 big-endian layout).
         */
        fun buildPwgPageHeader(meta: PrintPageMetadata): ByteArray {
            val header = ByteArray(1796)
            // Bytes 0..63: PwgRaster magic string
            val magic = "PwgRaster".toByteArray(Charsets.US_ASCII)
            System.arraycopy(magic, 0, header, 0, magic.size)

            // Bytes 276..283: HWResolution[2] (horizontal, vertical DPI)
            writeIntBE(header, 276, meta.dpi)
            writeIntBE(header, 280, meta.dpi)

            // Bytes 372..375: CupsWidth, Bytes 376..379: CupsHeight
            writeIntBE(header, 372, meta.widthPx)
            writeIntBE(header, 376, meta.heightPx)

            val isMono = meta.colorMode == PrintColorMode.MONOCHROME
            // Bytes 384..387: BitsPerColor = 8
            writeIntBE(header, 384, 8)
            // Bytes 388..391: BitsPerPixel = 8 (SGray) or 24 (SRgb)
            writeIntBE(header, 388, if (isMono) 8 else 24)
            // Bytes 392..395: BytesPerLine
            writeIntBE(header, 392, meta.widthPx * if (isMono) 1 else 3)
            // Bytes 400..403: CupsColorSpace (18 = SGray, 19 = SRGB)
            writeIntBE(header, 400, if (isMono) 18 else 19)
            // Bytes 416..419: NumColors (1 or 3)
            writeIntBE(header, 416, if (isMono) 1 else 3)
            // Bytes 420..423: TotalPageCount = 1
            writeIntBE(header, 420, 1)
            return header
        }

        /**
         * Wraps an IPP binary payload into a standard HTTP/1.1 POST frame for IPP-over-USB
         * (interfaceProtocol == 0x04).
         */
        fun wrapAsHttp11Post(
            ippPayload: ByteArray,
            path: String = "/ipp/print",
            host: String = "localhost",
        ): ByteArray {
            val header = buildString {
                append("POST $path HTTP/1.1\r\n")
                append("Host: $host\r\n")
                append("Content-Type: application/ipp\r\n")
                append("Content-Length: ${ippPayload.size}\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)
            return header + ippPayload
        }

        private fun writeAttr(dos: DataOutputStream, tag: Int, name: String, value: String) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val valBytes = value.toByteArray(Charsets.UTF_8)
            dos.writeByte(tag)
            dos.writeShort(nameBytes.size)
            dos.write(nameBytes)
            dos.writeShort(valBytes.size)
            dos.write(valBytes)
        }

        private fun writeIntAttr(dos: DataOutputStream, tag: Int, name: String, value: Int) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            dos.writeByte(tag)
            dos.writeShort(nameBytes.size)
            dos.write(nameBytes)
            dos.writeShort(4)
            dos.writeInt(value)
        }

        private fun writeIntBE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = ((value ushr 24) and 0xFF).toByte()
            buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
            buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
            buf[offset + 3] = (value and 0xFF).toByte()
        }
    }
}
