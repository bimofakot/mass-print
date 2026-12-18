package com.massbim.massprint

import com.massbim.massprint.converter.ImageProcessor
import com.massbim.massprint.converter.OfficeParseResult
import com.massbim.massprint.converter.OfficePureParser
import com.massbim.massprint.converter.PdfStripSource
import com.massbim.massprint.converter.WebPageConverter
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MassPrintV2UnitTest {

    @Test
    fun estimateDpiFlagsCompressedWhatsAppPhotoUnder120DpiOnA4() {
        // Typical WhatsApp compressed photo: 800 x 600 px on A4 -> < 120 DPI
        val dpiOnA4 = ImageProcessor.estimateDpi(
            pixelWidth = 800,
            pixelHeight = 600,
            paperSize = PaperSize.A4,
            orientation = PrintOrientation.PORTRAIT,
        )
        assertTrue("Expected < 120 DPI on A4, got $dpiOnA4", dpiOnA4 < ImageProcessor.LOW_DPI_THRESHOLD)

        // High-res 3000 x 4000 camera photo on A4 -> well above 120 DPI
        val highDpi = ImageProcessor.estimateDpi(
            pixelWidth = 3000,
            pixelHeight = 4000,
            paperSize = PaperSize.A4,
            orientation = PrintOrientation.PORTRAIT,
        )
        assertTrue("Expected >= 300 DPI on A4, got $highDpi", highDpi >= 300)
    }

    @Test
    fun whitenDocumentFilterBrightensGrayPaperWhileKeepingDarkInkSharp() {
        val w = 32
        val h = 32
        val grayPaper = (0xFF shl 24) or (186 shl 16) or (186 shl 8) or 186
        val darkInk = (0xFF shl 24) or (25 shl 16) or (25 shl 8) or 25
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 10..20 && y in 12..18) darkInk else grayPaper
        }

        ImageProcessor.applyWhitenAndContrastPixels(
            pixels = pixels,
            width = w,
            height = h,
            monochrome = false,
            whitenBackground = true,
            contrast = 1.0f,
        )

        val whitenedBg = pixels[0]
        val bgR = (whitenedBg ushr 16) and 0xFF
        val bgG = (whitenedBg ushr 8) and 0xFF
        val bgB = whitenedBg and 0xFF
        assertEquals(255, bgR)
        assertEquals(255, bgG)
        assertEquals(255, bgB)

        val inkSample = pixels[15 * w + 15]
        val inkR = (inkSample ushr 16) and 0xFF
        assertTrue("Expected dark ink pixel to stay dark (< 60), got $inkR", inkR < 60)
    }

    @Test
    fun pdfDetectF4DistinguishesF4FromA4() {
        // A4: 595 x 842 pt
        assertFalse(PdfStripSource.detectF4FromPoints(595, 842))
        // F4: 215 x 330 mm -> ~609 x 935 pt
        assertTrue(PdfStripSource.detectF4FromPoints(609, 935))
    }

    @Test
    fun officeParserRejectsLegacyOle2BinaryFormatWithFriendlyMessage() {
        val tempFile = Files.createTempFile("legacy_doc", ".doc").toFile()
        try {
            // OLE2 Compound File magic bytes D0 CF 11 E0 A1 B1 1A E1
            tempFile.writeBytes(
                byteArrayOf(
                    0xD0.toByte(),
                    0xCF.toByte(),
                    0x11,
                    0xE0.toByte(),
                    0xA1.toByte(),
                    0xB1.toByte(),
                    0x1A,
                    0xE1.toByte(),
                    0x00,
                    0x00,
                ),
            )
            val result = OfficePureParser.parseOfficeFile(tempFile, "surat_lama.doc")
            assertTrue(result is OfficeParseResult.UnsupportedLegacyFormat)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun webPageConverterExtractsCleanPlainTextFallback() {
        val html = """
            <html>
              <head><title>Judul</title><style>body{color:red;}</style></head>
              <body>
                <script>alert('iklan');</script>
                <h1>Laporan Bulanan</h1>
                <p>Baris pertama &amp; kedua.</p>
              </body>
            </html>
        """.trimIndent()
        val text = WebPageConverter.extractPlainTextFromHtml(html)
        assertTrue(text.contains("Laporan Bulanan"))
        assertTrue(text.contains("Baris pertama & kedua."))
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("color:red"))
    }

    @Test
    fun formatCacheSizeOutputsReadableIndonesianUnits() {
        assertEquals("0 KB", DocumentWorkspace.formatCacheSize(0L))
        assertEquals("512 B", DocumentWorkspace.formatCacheSize(512L))
        assertEquals("24 KB", DocumentWorkspace.formatCacheSize(24 * 1024L))
        assertTrue(DocumentWorkspace.formatCacheSize(2L * 1024L * 1024L).contains("MB"))
    }

    @Test
    fun officeParserParsesValidZipArchiveMagicBytes() {
        val tempZip = Files.createTempFile("bad_zip", ".docx").toFile()
        try {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("dummy.txt"))
                zos.write("hello".toByteArray())
                zos.closeEntry()
            }
            tempZip.writeBytes(out.toByteArray())
            val result = OfficePureParser.parseOfficeFile(tempZip, "dummy.docx")
            assertTrue(result is OfficeParseResult.Error)
        } finally {
            tempZip.delete()
        }
    }
}
