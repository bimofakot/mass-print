package com.massbim.massprint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintQuality
import com.massbim.massprint.printer.model.Ieee1284DeviceId
import com.massbim.massprint.printer.model.PrinterHardwareStatus
import com.massbim.massprint.printer.model.PrinterProtocolFamily
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.printer.protocol.BrotherRasterEncoder
import com.massbim.massprint.printer.protocol.CanonIvecEncoder
import com.massbim.massprint.printer.protocol.EpsonEscp2Encoder
import com.massbim.massprint.printer.protocol.EpsonEscprEncoder
import com.massbim.massprint.printer.protocol.EscPosThermalEncoder
import com.massbim.massprint.printer.protocol.FloydSteinbergDithering
import com.massbim.massprint.printer.protocol.HpPclEncoder
import com.massbim.massprint.printer.protocol.IppProtocolEncoder
import com.massbim.massprint.printer.protocol.PackBitsEncoder
import com.massbim.massprint.printer.protocol.PrintPageMetadata
import com.massbim.massprint.printer.protocol.ProtocolDetector
import com.massbim.massprint.printer.protocol.SamsungSplEncoder
import com.massbim.massprint.printer.protocol.TsplLabelEncoder
import com.massbim.massprint.printer.transport.UsbPrinterTransport
import com.massbim.massprint.printer.transport.WifiIppTransport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HardwareProtocolTest {

    @Test
    fun ieee1284ParserExtractsMfgMdlCmdAndVidPidFromControlBuffer() {
        val idStr = "MFG:EPSON;CMD:ESCPL2,BDC,D4,D4PX;MDL:L350 Series;CLS:PRINTER;VID:04B8;PID:0899;"
        val strBytes = idStr.toByteArray(Charsets.US_ASCII)
        val totalLen = strBytes.size + 2
        val buffer = ByteArray(totalLen + 8)
        buffer[0] = ((totalLen ushr 8) and 0xFF).toByte()
        buffer[1] = (totalLen and 0xFF).toByte()
        System.arraycopy(strBytes, 0, buffer, 2, strBytes.size)

        val parsed = Ieee1284DeviceId.parseFromUsbControlBuffer(buffer, totalLen)
        assertNotNull(parsed)
        assertEquals("EPSON", parsed!!.mfg)
        assertEquals("L350 Series", parsed.mdl)
        assertEquals(listOf("ESCPL2", "BDC", "D4", "D4PX"), parsed.cmd)
        assertEquals(0x04B8, parsed.vid)
        assertEquals(0x0899, parsed.pid)
    }

    @Test
    fun protocolDetectorIdentifiesAllFamiliesAndFlagsClosedGdi() {
        // 1. Epson L350 -> ESC/P2
        val l350 = ProtocolDetector.detectUsbPrinter(
            vendorId = 0x04B8,
            productId = 0x0899,
            interfaceProtocol = 0x02,
            ieee1284 = Ieee1284DeviceId.parseRaw("MFG:EPSON;MDL:L350 Series;CMD:ESCPL2;"),
            fallbackProductName = null,
            fallbackManufacturer = null,
        )
        assertEquals(PrinterProtocolFamily.EPSON_ESCP2, l350.protocolFamily)
        assertFalse(l350.isUnsupportedGdi)

        // 2. Epson L3250 -> ESC/P-R
        val l3250 = ProtocolDetector.detectUsbPrinter(
            vendorId = 0x04B8,
            productId = 0x1180,
            interfaceProtocol = 0x02,
            ieee1284 = Ieee1284DeviceId.parseRaw("MFG:EPSON;MDL:L3250 Series;CMD:ESCPR1;"),
            fallbackProductName = null,
            fallbackManufacturer = null,
        )
        assertEquals(PrinterProtocolFamily.EPSON_ESCPR, l3250.protocolFamily)

        // 3. IPP-over-USB (interfaceProtocol == 0x04)
        val ippUsb = ProtocolDetector.detectUsbPrinter(
            vendorId = 0x03F0,
            productId = 0x1234,
            interfaceProtocol = 0x04,
            ieee1284 = null,
            fallbackProductName = "HP OfficeJet",
            fallbackManufacturer = "HP",
        )
        assertEquals(PrinterProtocolFamily.IPP_DIRECT, ippUsb.protocolFamily)

        // 4. Canon PIXMA iP2770 -> Canon IVEC
        val canonPixma = ProtocolDetector.detectUsbPrinter(
            vendorId = 0x04A9,
            productId = 0x10D2,
            interfaceProtocol = 0x02,
            ieee1284 = Ieee1284DeviceId.parseRaw("MFG:Canon;MDL:iP2700 series;CMD:BJL,BJRaster3,BSCCe,IVEC;"),
            fallbackProductName = null,
            fallbackManufacturer = null,
        )
        assertEquals(PrinterProtocolFamily.CANON_IVEC, canonPixma.protocolFamily)

        // 5. Canon CAPT LBP2900 -> Friendly UNSUPPORTED_GDI
        val canonCapt = ProtocolDetector.detectUsbPrinter(
            vendorId = 0x04A9,
            productId = 0x2676,
            interfaceProtocol = 0x02,
            ieee1284 = Ieee1284DeviceId.parseRaw("MFG:Canon;MDL:LBP2900;CMD:CAPT;"),
            fallbackProductName = null,
            fallbackManufacturer = null,
        )
        assertEquals(PrinterProtocolFamily.UNSUPPORTED_GDI, canonCapt.protocolFamily)
        assertTrue(canonCapt.isUnsupportedGdi)
        assertNotNull(canonCapt.gdiWarningMessage)

        // 6. Bluetooth 58mm & TSPL Label
        val bt58 = ProtocolDetector.detectBluetoothPrinter("RPP02N-58mm")
        assertEquals(PrinterProtocolFamily.ESCPOS_THERMAL, bt58.protocolFamily)
        assertEquals(384, bt58.thermalDotsWidth)

        val bt80 = ProtocolDetector.detectBluetoothPrinter("POS-80 Thermal")
        assertEquals(PrinterProtocolFamily.ESCPOS_THERMAL, bt80.protocolFamily)
        assertEquals(576, bt80.thermalDotsWidth)

        val tspl = ProtocolDetector.detectBluetoothPrinter("XPrinter XP-365B Label")
        assertEquals(PrinterProtocolFamily.TSPL_LABEL, tspl.protocolFamily)
    }

    @Test
    fun packBitsEncoderCompressesRunsAndLiteralsCorrectly() {
        val raw = byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x12, 0x34, 0x56)
        val encoded = PackBitsEncoder.encode(raw)
        // Run of 4 zeroes = (257 - 4) = 253 (-3) + 0x00; Literal of 3 bytes = 2 + 12,34,56
        assertArrayEquals(
            byteArrayOf(253.toByte(), 0x00, 0x02, 0x12, 0x34, 0x56),
            encoded,
        )
    }

    @Test
    fun epsonEscp2ProducesExact5ByteEscUAndRemote1AndFormFeed() = runTest {
        val escU360 = EpsonEscp2Encoder.buildEscU5ByteCommand(360)
        // 1B 28 55 05 00 04 04 04 A0 05
        assertEquals(10, escU360.size)
        assertEquals(0x1B.toByte(), escU360[0])
        assertEquals(0x28.toByte(), escU360[1])
        assertEquals(0x55.toByte(), escU360[2])
        assertEquals(0x05.toByte(), escU360[3])
        assertEquals(0x00.toByte(), escU360[4])
        assertEquals(4.toByte(), escU360[5])
        assertEquals(0xA0.toByte(), escU360[8])
        assertEquals(0x05.toByte(), escU360[9])

        val stream = ByteArrayOutputStream()
        val encoder = EpsonEscp2Encoder()
        val meta = samplePageMeta(width = 64, height = 32)
        val bmp = createSampleStripBitmap(64, 32)
        try {
            encoder.beginJob("TestL350", 1) { stream.write(it) }
            encoder.beginPage(meta) { stream.write(it) }
            encoder.encodeStrip(bmp, 0, meta) { stream.write(it) }
            encoder.endPage(meta) { stream.write(it) }
            encoder.endJob { stream.write(it) }
        } finally {
            bmp.recycle()
        }
        val bytes = stream.toByteArray()
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("@EJL 1284.4"))
        assertTrue(text.contains("REMOTE1"))
        assertTrue(bytes.contains(0x0C.toByte())) // Form Feed
    }

    @Test
    fun allOtherFourProtocolPathsProduceValidFramedOutput() = runTest {
        val meta = samplePageMeta(width = 64, height = 16)
        val bmp = createSampleStripBitmap(64, 16)
        try {
            // 1. IPP PWG Raster
            val ippOut = ByteArrayOutputStream()
            val ipp = IppProtocolEncoder()
            ipp.beginJob("UjiIPP", 1) { ippOut.write(it) }
            ipp.beginPage(meta) { ippOut.write(it) }
            ipp.encodeStrip(bmp, 0, meta) { ippOut.write(it) }
            val ippBytes = ippOut.toByteArray()
            assertTrue(String(ippBytes, Charsets.ISO_8859_1).contains("RaS2"))
            assertTrue(String(ippBytes, Charsets.ISO_8859_1).contains("image/pwg-raster"))

            // 2. Epson ESC/P-R
            val escprOut = ByteArrayOutputStream()
            val escpr = EpsonEscprEncoder()
            escpr.beginJob("UjiESCPR", 1) { escprOut.write(it) }
            escpr.beginPage(meta) { escprOut.write(it) }
            escpr.encodeStrip(bmp, 0, meta) { escprOut.write(it) }
            escpr.endPage(meta) { escprOut.write(it) }
            escpr.endJob { escprOut.write(it) }
            val escprText = String(escprOut.toByteArray(), Charsets.ISO_8859_1)
            assertTrue(escprText.contains("stjb"))
            assertTrue(escprText.contains("dsnd"))
            assertTrue(escprText.contains("edjb"))

            // 3. Canon IVEC
            val canonOut = ByteArrayOutputStream()
            val canon = CanonIvecEncoder()
            canon.beginJob("UjiCanon", 1) { canonOut.write(it) }
            canon.beginPage(meta) { canonOut.write(it) }
            canon.encodeStrip(bmp, 0, meta) { canonOut.write(it) }
            canon.endPage(meta) { canonOut.write(it) }
            canon.endJob { canonOut.write(it) }
            val canonText = String(canonOut.toByteArray(), Charsets.ISO_8859_1)
            assertTrue(canonText.contains("BJLSTART"))
            assertTrue(canonText.contains("StartPage"))

            // 4. HP PCL, Brother, Samsung SPL
            val hpOut = ByteArrayOutputStream()
            HpPclEncoder().apply {
                beginJob("UjiHP", 1) { hpOut.write(it) }
                beginPage(meta) { hpOut.write(it) }
                encodeStrip(bmp, 0, meta) { hpOut.write(it) }
                endPage(meta) { hpOut.write(it) }
                endJob { hpOut.write(it) }
            }
            assertTrue(String(hpOut.toByteArray(), Charsets.ISO_8859_1).contains("ENTER LANGUAGE=PCL"))

            val brOut = ByteArrayOutputStream()
            BrotherRasterEncoder().apply {
                beginJob("UjiBrother", 1) { brOut.write(it) }
                beginPage(meta) { brOut.write(it) }
                encodeStrip(bmp, 0, meta) { brOut.write(it) }
                endPage(meta) { brOut.write(it) }
            }
            assertTrue(brOut.size() > 20)

            val splOut = ByteArrayOutputStream()
            SamsungSplEncoder().apply {
                beginJob("UjiSPL", 1) { splOut.write(it) }
                beginPage(meta) { splOut.write(it) }
                encodeStrip(bmp, 0, meta) { splOut.write(it) }
                endPage(meta) { splOut.write(it) }
                endJob { splOut.write(it) }
            }
            assertTrue(String(splOut.toByteArray(), Charsets.ISO_8859_1).contains("ENTER LANGUAGE = QPDL"))

            // 5. ESC/POS 58mm & TSPL Label with Floyd-Steinberg dithering
            val escposOut = ByteArrayOutputStream()
            EscPosThermalEncoder(FloydSteinbergDithering.DOTS_58MM).apply {
                beginJob("Struk", 1) { escposOut.write(it) }
                beginPage(meta) { escposOut.write(it) }
                encodeStrip(bmp, 0, meta) { escposOut.write(it) }
                endPage(meta) { escposOut.write(it) }
                endJob { escposOut.write(it) }
            }
            // Expected GS v 0 payload size for 384x16 = 48 * 16 = 768 bytes + framing
            assertTrue(escposOut.size() > 768)

            val tsplOut = ByteArrayOutputStream()
            TsplLabelEncoder(FloydSteinbergDithering.DOTS_80MM).apply {
                beginJob("Resi", 1) { tsplOut.write(it) }
                beginPage(meta.copy(paperSize = PaperSize.A6)) { tsplOut.write(it) }
                encodeStrip(bmp, 0, meta) { tsplOut.write(it) }
                endPage(meta) { tsplOut.write(it) }
            }
            val tsplText = String(tsplOut.toByteArray(), Charsets.ISO_8859_1)
            assertTrue(tsplText.contains("SIZE 100 mm, 150 mm"))
            assertTrue(tsplText.contains("BITMAP 0,0,72,16,0,"))
            assertTrue(tsplText.contains("PRINT 1,1"))
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun floydSteinbergDitheringOutputsExactByteWidthFor384And576Dots() {
        val pixels = IntArray(100 * 10) { i ->
            if ((i % 2) == 0) Color.BLACK else Color.WHITE
        }
        val packed58 = FloydSteinbergDithering.ditherTo1BitPacked(
            pixels = pixels,
            width = 100,
            height = 10,
            targetDotsWidth = FloydSteinbergDithering.DOTS_58MM,
        )
        assertEquals(48 * 10, packed58.size)

        val packed80 = FloydSteinbergDithering.ditherTo1BitPacked(
            pixels = pixels,
            width = 100,
            height = 10,
            targetDotsWidth = FloydSteinbergDithering.DOTS_80MM,
        )
        assertEquals(72 * 10, packed80.size)
    }

    @Test
    fun usbAndWifiStatusParsersDetectPaperOutAndCoverOpen() {
        // IEEE-1284 Port Status bit 5 (0x20) = Paper Empty
        val paperOut = UsbPrinterTransport.parseUsbStatus(portStatusByte = 0x38, bulkInBytes = null)
        assertEquals(PrinterHardwareStatus.PAPER_OUT, paperOut.status)

        // IEEE-1284 Port Status bit 3 (0x08) = 0 -> Error / Cover Open
        val coverOpen = UsbPrinterTransport.parseUsbStatus(portStatusByte = 0x10, bulkInBytes = null)
        assertEquals(PrinterHardwareStatus.COVER_OPEN, coverOpen.status)

        // Normal online status (Select=1, NotError=1, PaperEmpty=0 -> 0x18)
        val ready = UsbPrinterTransport.parseUsbStatus(portStatusByte = 0x18, bulkInBytes = null)
        assertEquals(PrinterHardwareStatus.READY, ready.status)

        // Wi-Fi IPP media-needed body
        val ippPaperOut = WifiIppTransport.parseIppHttpResponse(
            ("HTTP/1.1 200 OK\r\nContent-Type: application/ipp\r\n\r\n" +
                "\u0002\u0000\u0000\u0000\u0000\u0000\u0000\u0001media-needed").toByteArray(Charsets.ISO_8859_1),
        )
        assertEquals(PrinterHardwareStatus.PAPER_OUT, ippPaperOut.status)
    }

    @Test
    fun justInTimePermissionHelperMatchesApi24To37Matrix() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val btLegacy = JustInTimePermissionHelper.requiredBluetoothPermissions(sdkInt = Build.VERSION_CODES.Q)
        assertEquals(listOf(android.Manifest.permission.ACCESS_FINE_LOCATION), btLegacy.toList())

        val bt31 = JustInTimePermissionHelper.requiredBluetoothPermissions(sdkInt = Build.VERSION_CODES.S)
        assertEquals(
            listOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            ),
            bt31.toList(),
        )

        val wifi33 = JustInTimePermissionHelper.requiredWifiDirectDiscoveryPermissions(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            targetSdkVersion = 36,
        )
        assertEquals(listOf(android.Manifest.permission.NEARBY_WIFI_DEVICES), wifi33.toList())

        val wifi37 = JustInTimePermissionHelper.requiredWifiDirectDiscoveryPermissions(
            sdkInt = 37,
            targetSdkVersion = 37,
        )
        assertEquals(listOf("android.permission.ACCESS_LOCAL_NETWORK"), wifi37.toList())

        val notif33 = JustInTimePermissionHelper.requiredNotificationPermissions(sdkInt = Build.VERSION_CODES.TIRAMISU)
        assertEquals(listOf(android.Manifest.permission.POST_NOTIFICATIONS), notif33.toList())

        // Explicit USB PendingIntent constructs cleanly on Robolectric
        val usbPending = JustInTimePermissionHelper.createUsbPermissionPendingIntent(context)
        assertNotNull(usbPending)
    }

    private fun samplePageMeta(width: Int, height: Int): PrintPageMetadata = PrintPageMetadata(
        pageNumber = 1,
        widthPx = width,
        heightPx = height,
        dpi = 360,
        paperSize = PaperSize.A4,
        colorMode = PrintColorMode.COLOR,
        quality = PrintQuality.STANDARD,
    )

    private fun createSampleStripBitmap(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.drawRect(4f, 4f, (width - 4).toFloat(), (height - 4).toFloat(), android.graphics.Paint().apply {
            color = Color.BLUE
        })
        return bmp
    }
}
