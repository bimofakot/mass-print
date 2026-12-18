package com.massbim.massprint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.usb.UsbConstants
import androidx.test.core.app.ApplicationProvider
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.scanner.ScanPdfExporter
import com.massbim.massprint.scanner.escl.DiscoveredEsclScanner
import com.massbim.massprint.scanner.escl.EsclCapabilities
import com.massbim.massprint.scanner.escl.EsclColorMode
import com.massbim.massprint.scanner.escl.EsclHardwareTransport
import com.massbim.massprint.scanner.escl.EsclHttpClient
import com.massbim.massprint.scanner.escl.EsclHttpResponse
import com.massbim.massprint.scanner.escl.EsclInputSource
import com.massbim.massprint.scanner.escl.EsclScanSettings
import com.massbim.massprint.scanner.escl.EsclScannerManager
import com.massbim.massprint.scanner.escl.EsclScannerState
import com.massbim.massprint.scanner.escl.EsclTransportType
import com.massbim.massprint.scanner.escl.EsclXmlCodec
import com.massbim.massprint.studio.StudioPdfSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EsclScannerTest {

    @Test
    fun parseScannerCapabilitiesAndStatusExtractVendorFeatures() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scan:ScannerCapabilities xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03"
                                      xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
              <pwg:Version>2.6</pwg:Version>
              <pwg:MakeAndModel>Epson EcoTank L6490 AirScan</pwg:MakeAndModel>
              <pwg:SerialNumber>X89K001234</pwg:SerialNumber>
              <scan:Platen>
                <scan:PlatenInputCaps>
                  <scan:MaxWidth>2550</scan:MaxWidth>
                  <scan:MaxHeight>3508</scan:MaxHeight>
                  <scan:SettingProfiles>
                    <scan:SettingProfile>
                      <scan:ColorModes>
                        <scan:ColorMode>RGB24</scan:ColorMode>
                        <scan:ColorMode>Grayscale8</scan:ColorMode>
                        <scan:ColorMode>BlackAndWhite1</scan:ColorMode>
                      </scan:ColorModes>
                      <scan:DocumentFormats>
                        <pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>
                        <pwg:DocumentFormat>application/pdf</pwg:DocumentFormat>
                      </scan:DocumentFormats>
                      <scan:SupportedResolutions>
                        <scan:DiscreteResolutions>
                          <scan:DiscreteResolution><scan:XResolution>150</scan:XResolution><scan:YResolution>150</scan:YResolution></scan:DiscreteResolution>
                          <scan:DiscreteResolution><scan:XResolution>300</scan:XResolution><scan:YResolution>300</scan:YResolution></scan:DiscreteResolution>
                          <scan:DiscreteResolution><scan:XResolution>600</scan:XResolution><scan:YResolution>600</scan:YResolution></scan:DiscreteResolution>
                        </scan:DiscreteResolutions>
                      </scan:SupportedResolutions>
                    </scan:SettingProfile>
                  </scan:SettingProfiles>
                </scan:PlatenInputCaps>
              </scan:Platen>
              <scan:Adf>
                <scan:AdfSimplexInputCaps>
                  <scan:MaxWidth>2550</scan:MaxWidth>
                  <scan:MaxHeight>4200</scan:MaxHeight>
                </scan:AdfSimplexInputCaps>
                <scan:AdfDuplexInputCaps>
                  <scan:MaxWidth>2550</scan:MaxWidth>
                  <scan:MaxHeight>4200</scan:MaxHeight>
                </scan:AdfDuplexInputCaps>
              </scan:Adf>
            </scan:ScannerCapabilities>
        """.trimIndent()

        val caps = EsclXmlCodec.parseScannerCapabilities(xml)
        assertEquals("Epson EcoTank L6490 AirScan", caps.makeAndModel)
        assertEquals("X89K001234", caps.serialNumber)
        assertTrue(caps.supportsPlaten)
        assertTrue(caps.supportsAdf)
        assertTrue(caps.supportsAdfDuplex)
        assertEquals(2550, caps.maxWidth300)
        assertEquals(3508, caps.maxHeight300)
        assertEquals(4200, caps.adfMaxHeight300)
        assertEquals(listOf(150, 300, 600), caps.supportedResolutionsDpi)
        assertEquals(
            listOf(EsclColorMode.RGB24, EsclColorMode.GRAYSCALE8, EsclColorMode.BLACK_AND_WHITE1),
            caps.supportedColorModes,
        )
        assertEquals("image/jpeg", caps.preferredDocumentFormat())

        val statusXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scan:ScannerStatus xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03"
                                xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
              <pwg:State>Idle</pwg:State>
              <scan:AdfState>ScannerAdfLoaded</scan:AdfState>
            </scan:ScannerStatus>
        """.trimIndent()

        val status = EsclXmlCodec.parseScannerStatus(statusXml)
        assertEquals(EsclScannerState.IDLE, status.state)
        assertTrue(status.isAdfLoaded)
    }

    @Test
    fun buildScanSettingsXmlClampsF4ToPlatenAndEnablesAdfDuplex() {
        val caps = EsclCapabilities(
            makeAndModel = "Canon G4010",
            maxWidth300 = 2550,
            maxHeight300 = 3508,
            adfMaxWidth300 = 2550,
            adfMaxHeight300 = 4200,
            supportsPlaten = true,
            supportsAdf = true,
            supportsAdfDuplex = true,
            supportedResolutionsDpi = listOf(150, 300),
        )

        // F4 (3898) on A4 Platen clamps safely to 3508 to avoid 409 Conflict
        val platenXml = EsclXmlCodec.buildScanSettingsXml(
            EsclScanSettings(
                inputSource = EsclInputSource.PLATEN,
                colorMode = EsclColorMode.RGB24,
                resolutionDpi = 300,
                paperSize = PaperSize.F4,
            ),
            caps,
        )
        assertTrue(platenXml.contains("<pwg:InputSource>Platen</pwg:InputSource>"))
        assertTrue(platenXml.contains("<pwg:Height>3508</pwg:Height>"))
        assertFalse(platenXml.contains("<scan:Duplex>"))

        // F4 on ADF Feeder preserves full 3898 height + Duplex=true
        val adfXml = EsclXmlCodec.buildScanSettingsXml(
            EsclScanSettings(
                inputSource = EsclInputSource.ADF_DUPLEX,
                colorMode = EsclColorMode.GRAYSCALE8,
                resolutionDpi = 300,
                paperSize = PaperSize.F4,
            ),
            caps,
        )
        assertTrue(adfXml.contains("<pwg:InputSource>Feeder</pwg:InputSource>"))
        assertTrue(adfXml.contains("<scan:Duplex>true</scan:Duplex>"))
        assertTrue(adfXml.contains("<pwg:Height>3898</pwg:Height>"))
        assertTrue(adfXml.contains("<scan:ColorMode>Grayscale8</scan:ColorMode>"))
    }

    @Test
    fun httpResponseParserHandlesContentLengthAndChunkedEncoding() {
        assertEquals(
            "/eSCL/ScanJobs/19",
            EsclXmlCodec.normalizeJobLocationPath("http://192.168.1.44:8080/eSCL/ScanJobs/19/"),
        )
        assertEquals(
            "/eSCL/ScanJobs/5",
            EsclXmlCodec.normalizeJobLocationPath("/eSCL/ScanJobs/5"),
        )

        val chunkedPayload = (
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/xml\r\n" +
                "Transfer-Encoding: chunked\r\n\r\n" +
                "5\r\nHello\r\n" +
                "6\r\n World\r\n" +
                "0\r\n\r\n"
            ).toByteArray(Charsets.ISO_8859_1)

        assertTrue(EsclXmlCodec.hasCompleteHttpResponse(chunkedPayload, chunkedPayload.size))
        val parsed = EsclXmlCodec.parseHttpResponse(chunkedPayload)
        assertEquals(200, parsed.statusCode)
        assertEquals("text/xml", parsed.contentType)
        assertEquals("Hello World", String(parsed.body, Charsets.UTF_8))
    }

    @Test
    fun ippOverUsbInterfaceMatcherDetectsClass7SubClass1Protocol4Only() {
        assertTrue(
            EsclHardwareTransport.isIppOverUsbInterface(
                interfaceClass = UsbConstants.USB_CLASS_PRINTER,
                interfaceSubclass = 1,
                interfaceProtocol = 4,
            ),
        )
        // Standard bi-directional USB printer (Protocol 2) is NOT IPP-over-USB eSCL
        assertFalse(
            EsclHardwareTransport.isIppOverUsbInterface(
                interfaceClass = UsbConstants.USB_CLASS_PRINTER,
                interfaceSubclass = 1,
                interfaceProtocol = 2,
            ),
        )
        // Legacy vendor-specific scanner interface (0xFF) is NOT IPP-over-USB
        assertFalse(
            EsclHardwareTransport.isIppOverUsbInterface(
                interfaceClass = 0xFF,
                interfaceSubclass = 0xFF,
                interfaceProtocol = 0xFF,
            ),
        )
    }

    @Test
    fun multiPageAdfScanSavesToWorkspaceAndExportsReadyForScanToPrint() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspace = DocumentWorkspace(context)
        val jobId = workspace.newJobId()
        workspace.protectJob(jobId)

        val pageOneJpeg = renderDummyJpegBytes("HALAMAN 1")
        val pageTwoJpeg = renderDummyJpegBytes("HALAMAN 2")
        var pollCount = 0

        val fakeClient = object : EsclHttpClient {
            override suspend fun execute(
                scanner: DiscoveredEsclScanner,
                method: String,
                path: String,
                contentType: String?,
                bodyBytes: ByteArray?,
                timeoutMs: Int,
            ): EsclHttpResponse {
                return when {
                    method == "GET" && path == "/eSCL/ScannerCapabilities" -> {
                        EsclHttpResponse(
                            statusCode = 200,
                            headers = mapOf("content-type" to "text/xml"),
                            body = """
                                <scan:ScannerCapabilities xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03"
                                                          xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
                                  <pwg:MakeAndModel>Brother MFC-T920DW</pwg:MakeAndModel>
                                  <scan:Adf><scan:AdfSimplexInputCaps><scan:MaxWidth>2550</scan:MaxWidth><scan:MaxHeight>4200</scan:MaxHeight></scan:AdfSimplexInputCaps></scan:Adf>
                                </scan:ScannerCapabilities>
                            """.trimIndent().toByteArray(),
                        )
                    }
                    method == "POST" && path == "/eSCL/ScanJobs" -> {
                        EsclHttpResponse(
                            statusCode = 201,
                            headers = mapOf("location" to "http://192.168.1.50:80/eSCL/ScanJobs/42"),
                        )
                    }
                    method == "GET" && path == "/eSCL/ScanJobs/42/NextDocument" -> {
                        pollCount++
                        when (pollCount) {
                            1 -> EsclHttpResponse(statusCode = 503, statusReason = "Busy")
                            2 -> EsclHttpResponse(statusCode = 200, headers = mapOf("content-type" to "image/jpeg"), body = pageOneJpeg)
                            3 -> EsclHttpResponse(statusCode = 200, headers = mapOf("content-type" to "image/jpeg"), body = pageTwoJpeg)
                            else -> EsclHttpResponse(statusCode = 404, statusReason = "No More Documents")
                        }
                    }
                    else -> EsclHttpResponse(statusCode = 404)
                }
            }
        }

        val manager = EsclScannerManager(context, httpClient = fakeClient)
        val scanner = DiscoveredEsclScanner(
            id = "escl_wifi:192.168.1.50:80",
            displayName = "Brother MFC-T920DW",
            transport = EsclTransportType.WIFI_MDNS,
            wifiHost = "192.168.1.50",
            wifiPort = 80,
        )

        val scanResult = manager.executeScanJob(
            scanner = scanner,
            settings = EsclScanSettings(
                inputSource = EsclInputSource.ADF_SIMPLEX,
                colorMode = EsclColorMode.RGB24,
                resolutionDpi = 300,
                paperSize = PaperSize.F4,
            ),
            workspace = workspace,
            jobId = jobId,
            onProgress = {},
        )

        assertTrue(scanResult.isSuccess)
        val scannedPages = scanResult.getOrThrow()
        assertEquals(2, scannedPages.size)
        assertTrue(File(scannedPages[0].processedFilePath).exists())
        assertTrue(File(scannedPages[1].processedFilePath).exists())

        // Verify direct Scan-lalu-Cetak export to PrintDocument (F4 preserved)
        val pdfOutcome = ScanPdfExporter.exportPagesToWorkspacePdf(
            context = context,
            workspace = workspace,
            pages = scannedPages,
            targetPaperSize = PaperSize.F4,
            pdfSessionFactory = { RecordingFakePdfSession() },
        )
        assertTrue(pdfOutcome is ImportOutcome.Success)
        val printDoc = (pdfOutcome as ImportOutcome.Success).document
        assertEquals(2, printDoc.pages.size)
        assertEquals(PaperSize.F4, printDoc.nativePaperSize)
    }

    @Test
    fun cancellingActiveHardwareScanSendsHttpDeleteToJobLocation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspace = DocumentWorkspace(context)
        val jobId = workspace.newJobId()
        val nextDocReached = CompletableDeferred<Unit>()
        var deletePathCalled: String? = null

        val fakeClient = object : EsclHttpClient {
            override suspend fun execute(
                scanner: DiscoveredEsclScanner,
                method: String,
                path: String,
                contentType: String?,
                bodyBytes: ByteArray?,
                timeoutMs: Int,
            ): EsclHttpResponse {
                return when {
                    method == "POST" && path == "/eSCL/ScanJobs" -> {
                        EsclHttpResponse(statusCode = 201, headers = mapOf("location" to "/eSCL/ScanJobs/99"))
                    }
                    method == "GET" && path == "/eSCL/ScanJobs/99/NextDocument" -> {
                        nextDocReached.complete(Unit)
                        kotlinx.coroutines.delay(10_000)
                        EsclHttpResponse(statusCode = 404)
                    }
                    method == "DELETE" -> {
                        deletePathCalled = path
                        EsclHttpResponse(statusCode = 200)
                    }
                    else -> EsclHttpResponse(statusCode = 200)
                }
            }
        }

        val manager = EsclScannerManager(context, httpClient = fakeClient)
        val scanner = DiscoveredEsclScanner(
            id = "escl_wifi:10.0.0.8:80",
            displayName = "HP Smart Tank 750",
            transport = EsclTransportType.WIFI_MDNS,
            wifiHost = "10.0.0.8",
            wifiPort = 80,
            capabilities = EsclCapabilities(makeAndModel = "HP Smart Tank 750", supportsPlaten = true),
        )

        val scanJob = launch {
            try {
                manager.executeScanJob(
                    scanner = scanner,
                    settings = EsclScanSettings(inputSource = EsclInputSource.PLATEN),
                    workspace = workspace,
                    jobId = jobId,
                    onProgress = {},
                )
            } catch (_: CancellationException) {
            }
        }

        nextDocReached.await()
        scanJob.cancel()
        scanJob.join()

        assertEquals("/eSCL/ScanJobs/99", deletePathCalled)
    }

    private fun renderDummyJpegBytes(label: String): ByteArray {
        val bmp = Bitmap.createBitmap(420, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 36f
        }
        canvas.drawText(label, 48f, 120f, paint)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private class RecordingFakePdfSession : StudioPdfSession {
        private var currentBitmap: Bitmap? = null
        private var count = 0

        override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas {
            val bmp = Bitmap.createBitmap(widthPt, heightPt, Bitmap.Config.ARGB_8888)
            currentBitmap = bmp
            count++
            return Canvas(bmp)
        }

        override fun finishPage() {
            currentBitmap?.recycle()
            currentBitmap = null
        }

        override fun writeTo(outputStream: OutputStream) {
            outputStream.write("%PDF-1.4\n%%pages=$count\n%%EOF\n".toByteArray())
        }

        override fun close() {
            currentBitmap?.recycle()
            currentBitmap = null
        }
    }
}
