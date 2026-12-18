package com.massbim.massprint.scanner.escl

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.usb.UsbManager
import androidx.compose.runtime.Immutable
import com.massbim.massprint.converter.ImageProcessor
import com.massbim.massprint.converter.PdfInspectResult
import com.massbim.massprint.converter.PdfStripSource
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.scanner.DetectedQuad
import com.massbim.massprint.scanner.ScanFilterMode
import com.massbim.massprint.scanner.ScannedPageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext

@Immutable
data class EsclDiscoveryState(
    val scanners: List<DiscoveredEsclScanner> = emptyList(),
    val selectedScannerId: String? = null,
    val isScanningWifi: Boolean = false,
    val isLoadingCapabilities: Boolean = false,
    val statusMessage: String? = null,
) {
    val selectedScanner: DiscoveredEsclScanner?
        get() = scanners.firstOrNull { it.id == selectedScannerId } ?: scanners.firstOrNull()
}

/**
 * Coordinates hardware scanner discovery (Wi-Fi _uscan._tcp + IPP-over-USB Class 7/1/4),
 * capability negotiation (/eSCL/ScannerCapabilities), and multi-page scan job streaming
 * into DocumentWorkspace for unified Scan-lalu-Cetak export.
 */
class EsclScannerManager(
    context: Context,
    private val transport: EsclHardwareTransport = EsclHardwareTransport(context),
    private val httpClient: EsclHttpClient = transport,
) {
    private val appContext: Context = context.applicationContext

    private val _discoveryState = MutableStateFlow(EsclDiscoveryState())
    val discoveryState: StateFlow<EsclDiscoveryState> = _discoveryState.asStateFlow()

    @Volatile
    private var usbReceiverRegistered = false

    private val usbEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                JustInTimePermissionHelper.ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    refreshUsbScanners()
                    _discoveryState.update {
                        it.copy(
                            statusMessage = if (granted) {
                                "Izin USB scanner diberikan. Memuat kemampuan scanner..."
                            } else {
                                "Izin USB scanner ditolak."
                            },
                        )
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED,
                -> {
                    refreshUsbScanners()
                }
            }
        }
    }

    fun ensureUsbMonitoringRegistered() {
        if (usbReceiverRegistered) return
        synchronized(this) {
            if (usbReceiverRegistered) return
            usbReceiverRegistered = true
            try {
                JustInTimePermissionHelper.registerInternalReceiver(
                    appContext,
                    usbEventsReceiver,
                    IntentFilter(JustInTimePermissionHelper.ACTION_USB_PERMISSION),
                )
                JustInTimePermissionHelper.registerSystemReceiver(
                    appContext,
                    usbEventsReceiver,
                    IntentFilter().apply {
                        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                        addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
                    },
                )
            } catch (_: Throwable) {
                // Safe fallback in test environments
            }
        }
    }

    fun isUsbHostSupported(): Boolean = transport.isUsbHostSupported()

    fun refreshUsbScanners(): List<DiscoveredEsclScanner> {
        ensureUsbMonitoringRegistered()
        val usbFound = transport.discoverUsbScanners()
        _discoveryState.update { state ->
            val preservedWifi = state.scanners.filter { it.transport == EsclTransportType.WIFI_MDNS }
            val mergedUsb = usbFound.map { fresh ->
                val old = state.scanners.firstOrNull { it.id == fresh.id }
                if (old?.capabilities != null && !fresh.needsPermission) {
                    fresh.copy(capabilities = old.capabilities)
                } else {
                    fresh
                }
            }
            val combined = mergedUsb + preservedWifi
            val nextSelected = state.selectedScannerId
                ?.takeIf { id -> combined.any { it.id == id } }
                ?: combined.firstOrNull()?.id
            state.copy(
                scanners = combined,
                selectedScannerId = nextSelected,
            )
        }
        return usbFound
    }

    fun requestUsbPermission(scanner: DiscoveredEsclScanner): Boolean {
        ensureUsbMonitoringRegistered()
        return transport.requestUsbPermission(scanner)
    }

    suspend fun scanWifiScanners(preferSystemPicker: Boolean = true): List<DiscoveredEsclScanner> {
        _discoveryState.update {
            it.copy(
                isScanningWifi = true,
                statusMessage = "Mencari scanner eSCL / AirScan di jaringan Wi-Fi...",
            )
        }
        val found = try {
            transport.discoverWifiScanners(preferSystemPicker = preferSystemPicker)
        } finally {
            _discoveryState.update { it.copy(isScanningWifi = false) }
        }

        _discoveryState.update { state ->
            val usbOnly = state.scanners.filter { it.transport == EsclTransportType.USB_IPP_OVER_USB }
            val existingWifiById = state.scanners
                .filter { it.transport == EsclTransportType.WIFI_MDNS }
                .associateBy { it.id }
            val mergedWifi = linkedMapOf<String, DiscoveredEsclScanner>()
            existingWifiById.values.forEach { mergedWifi[it.id] = it }
            found.forEach { fresh ->
                val old = mergedWifi[fresh.id]
                mergedWifi[fresh.id] = if (old?.capabilities != null) {
                    fresh.copy(capabilities = old.capabilities)
                } else {
                    fresh
                }
            }
            val combined = usbOnly + mergedWifi.values
            val nextSelected = state.selectedScannerId
                ?.takeIf { id -> combined.any { it.id == id } }
                ?: found.firstOrNull()?.id
                ?: combined.firstOrNull()?.id
            state.copy(
                scanners = combined,
                selectedScannerId = nextSelected,
                statusMessage = if (found.isNotEmpty()) {
                    "Ditemukan ${found.size} scanner Wi-Fi eSCL."
                } else {
                    "Belum ada scanner Wi-Fi ditemukan otomatis. Anda bisa memasukkan IP scanner manual."
                },
            )
        }
        return found
    }

    fun addManualWifiScanner(
        host: String,
        port: Int = 80,
        name: String? = null,
        resourceRoot: String = "eSCL",
    ): DiscoveredEsclScanner {
        val scanner = transport.createManualWifiScanner(host, port, name, resourceRoot)
        _discoveryState.update { state ->
            val filtered = state.scanners.filterNot { it.id == scanner.id }
            state.copy(
                scanners = filtered + scanner,
                selectedScannerId = scanner.id,
                statusMessage = "Scanner Wi-Fi ${scanner.displayName} ditambahkan.",
            )
        }
        return scanner
    }

    fun selectScanner(scannerId: String) {
        _discoveryState.update { state ->
            state.copy(selectedScannerId = scannerId)
        }
    }

    fun clearStatusMessage() {
        _discoveryState.update { it.copy(statusMessage = null) }
    }

    suspend fun loadCapabilities(scanner: DiscoveredEsclScanner): Result<EsclCapabilities> {
        _discoveryState.update { it.copy(isLoadingCapabilities = true) }
        return try {
            val response = httpClient.execute(
                scanner = scanner,
                method = "GET",
                path = scanner.endpointPath("ScannerCapabilities"),
                timeoutMs = 10_000,
            )
            if (response.statusCode !in 200..299 || response.body.isEmpty()) {
                return Result.failure(
                    IllegalStateException(
                        "Gagal membaca kemampuan scanner (HTTP ${response.statusCode}). Pastikan perangkat mendukung eSCL/AirScan.",
                    ),
                )
            }
            val xml = String(response.body, Charsets.UTF_8)
            val caps = EsclXmlCodec.parseScannerCapabilities(xml)
            _discoveryState.update { state ->
                val updated = state.scanners.map { item ->
                    if (item.id == scanner.id) {
                        item.copy(
                            displayName = caps.makeAndModel.takeIf { it.isNotBlank() && it != "Scanner eSCL" }
                                ?: item.displayName,
                            capabilities = caps,
                        )
                    } else {
                        item
                    }
                }
                state.copy(scanners = updated)
            }
            Result.success(caps)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            _discoveryState.update { it.copy(isLoadingCapabilities = false) }
        }
    }

    suspend fun queryScannerStatus(scanner: DiscoveredEsclScanner): Result<EsclScannerStatus> {
        return try {
            val response = httpClient.execute(
                scanner = scanner,
                method = "GET",
                path = scanner.endpointPath("ScannerStatus"),
                timeoutMs = 8_000,
            )
            if (response.statusCode !in 200..299) {
                Result.failure(IllegalStateException("HTTP ${response.statusCode}"))
            } else {
                val xml = String(response.body, Charsets.UTF_8)
                Result.success(EsclXmlCodec.parseScannerStatus(xml))
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    suspend fun executeScanJob(
        scanner: DiscoveredEsclScanner,
        settings: EsclScanSettings,
        workspace: DocumentWorkspace,
        jobId: String,
        onProgress: (EsclScanProgress) -> Unit,
    ): Result<List<ScannedPageItem>> {
        workspace.protectJob(jobId)
        val caps = scanner.capabilities ?: loadCapabilities(scanner).getOrNull()
        val effectiveFormat = settings.documentFormat.ifBlank {
            caps?.preferredDocumentFormat() ?: "image/jpeg"
        }
        val effectiveSettings = settings.copy(documentFormat = effectiveFormat)
        val requestXml = EsclXmlCodec.buildScanSettingsXml(effectiveSettings, caps)

        onProgress(EsclScanProgress("Mengirim perintah pindai ke ${scanner.displayName}...", pagesCollected = 0))

        val createResp = try {
            httpClient.execute(
                scanner = scanner,
                method = "POST",
                path = scanner.endpointPath("ScanJobs"),
                contentType = "text/xml; charset=utf-8",
                bodyBytes = requestXml.toByteArray(Charsets.UTF_8),
                timeoutMs = 15_000,
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return Result.failure(t)
        }

        if (createResp.statusCode == 503) {
            return Result.failure(IllegalStateException("Scanner sedang sibuk memproses pekerjaan lain. Coba beberapa saat lagi."))
        }
        if (createResp.statusCode == 409) {
            if (effectiveSettings.inputSource != EsclInputSource.PLATEN) {
                val status = queryScannerStatus(scanner).getOrNull()
                if (status != null && !status.isAdfLoaded) {
                    return Result.failure(
                        IllegalStateException("Tidak ada kertas pada pengumpan otomatis (ADF). Letakkan dokumen di ADF lalu ulangi."),
                    )
                }
            }
            return Result.failure(
                IllegalStateException("Pengaturan scan ditolak scanner (409 Conflict). Coba sesuaikan sumber kertas atau ukuran kertas."),
            )
        }
        if (createResp.statusCode !in 200..299) {
            return Result.failure(
                IllegalStateException("Scanner gagal memulai pemindaian (HTTP ${createResp.statusCode} ${createResp.statusReason})."),
            )
        }

        val locHeader = createResp.location
            ?: return Result.failure(IllegalStateException("Scanner tidak mengembalikan lokasi job (Location header kosong)."))
        val jobLocation = EsclXmlCodec.normalizeJobLocationPath(locHeader, scanner.resourceRoot)

        val collectedPages = mutableListOf<ScannedPageItem>()
        var busyRetries = 0
        val isFeeder = effectiveSettings.inputSource != EsclInputSource.PLATEN

        try {
            while (true) {
                coroutineContext.ensureActive()
                onProgress(
                    EsclScanProgress(
                        message = if (isFeeder) {
                            "Memindai ADF... (${collectedPages.size} halaman diterima)"
                        } else {
                            "Memindai kaca datar... mohon tunggu"
                        },
                        pagesCollected = collectedPages.size,
                    ),
                )

                val docResp = httpClient.execute(
                    scanner = scanner,
                    method = "GET",
                    path = "$jobLocation/NextDocument",
                    timeoutMs = 45_000,
                )

                when {
                    docResp.statusCode == 503 -> {
                        busyRetries++
                        if (busyRetries > MAX_BUSY_RETRIES) {
                            if (collectedPages.isNotEmpty()) break
                            return Result.failure(IllegalStateException("Scanner terlalu lama bersiap (503). Periksa penutup atau kertas."))
                        }
                        delay(850L)
                    }

                    docResp.statusCode == 404 || docResp.statusCode == 410 -> {
                        break
                    }

                    docResp.statusCode in 200..299 && docResp.body.isNotEmpty() -> {
                        busyRetries = 0
                        val saved = persistScannerDocumentToPages(
                            bytes = docResp.body,
                            contentType = docResp.contentType,
                            colorMode = effectiveSettings.colorMode,
                            workspace = workspace,
                            jobId = jobId,
                        )
                        if (saved.isEmpty()) {
                            return Result.failure(IllegalStateException("Data gambar/PDF dari scanner tidak dapat didekode."))
                        }
                        collectedPages.addAll(saved)
                        onProgress(
                            EsclScanProgress(
                                message = "Menerima halaman ke-${collectedPages.size}...",
                                pagesCollected = collectedPages.size,
                                isIndeterminate = false,
                            ),
                        )
                        if (!isFeeder) {
                            break
                        }
                    }

                    else -> {
                        if (collectedPages.isNotEmpty()) break
                        return Result.failure(
                            IllegalStateException("Gagal mengambil hasil scan dari scanner (HTTP ${docResp.statusCode})."),
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                try {
                    httpClient.execute(
                        scanner = scanner,
                        method = "DELETE",
                        path = jobLocation,
                        timeoutMs = 4_000,
                    )
                } catch (_: Throwable) {
                }
            }
            throw ce
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        if (collectedPages.isEmpty()) {
            val hint = if (isFeeder) {
                "Tidak ada lembar yang berhasil dipindai dari ADF. Pastikan kertas masuk ke pengumpan."
            } else {
                "Scanner selesai tanpa mengirimkan gambar halaman."
            }
            return Result.failure(IllegalStateException(hint))
        }

        return Result.success(collectedPages)
    }

    private suspend fun persistScannerDocumentToPages(
        bytes: ByteArray,
        contentType: String,
        colorMode: EsclColorMode,
        workspace: DocumentWorkspace,
        jobId: String,
    ): List<ScannedPageItem> = withContext(Dispatchers.IO) {
        val isPdf = contentType.contains("pdf") ||
            (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())

        val filterHint = when (colorMode) {
            EsclColorMode.RGB24 -> ScanFilterMode.ORIGINAL
            EsclColorMode.GRAYSCALE8 -> ScanFilterMode.GRAYSCALE
            EsclColorMode.BLACK_AND_WHITE1 -> ScanFilterMode.BW_THRESHOLD
        }

        if (isPdf) {
            return@withContext rasterizePdfBytesToPages(
                pdfBytes = bytes,
                filterHint = filterHint,
                workspace = workspace,
                jobId = jobId,
            )
        }

        val ext = if (contentType.contains("png")) "png" else "jpg"
        val rawFile = workspace.createWorkingFile(
            jobId = jobId,
            fileName = "hw_raw_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.$ext",
        )
        FileOutputStream(rawFile).use { out ->
            out.write(bytes)
            out.flush()
        }

        val decoded = ImageProcessor.decodeSampledAndOriented(rawFile, maxDimensionPx = 2200)
            ?: return@withContext emptyList()
        val bmp = decoded.bitmap
        return@withContext try {
            val processedFile = workspace.createWorkingFile(
                jobId = jobId,
                fileName = "hw_page_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.jpg",
            )
            FileOutputStream(processedFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                out.flush()
            }
            listOf(
                ScannedPageItem(
                    rawFilePath = rawFile.absolutePath,
                    processedFilePath = processedFile.absolutePath,
                    quad = DetectedQuad.fullFrame(),
                    rotationQuarterTurns = 0,
                    filterMode = filterHint,
                    widthPx = bmp.width,
                    heightPx = bmp.height,
                ),
            )
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun rasterizePdfBytesToPages(
        pdfBytes: ByteArray,
        filterHint: ScanFilterMode,
        workspace: DocumentWorkspace,
        jobId: String,
    ): List<ScannedPageItem> {
        val tempPdf = workspace.createWorkingFile(
            jobId = jobId,
            fileName = "hw_pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.pdf",
        )
        FileOutputStream(tempPdf).use { out ->
            out.write(pdfBytes)
            out.flush()
        }

        val inspection = PdfStripSource.inspectPdf(tempPdf)
        val pageCount = when (inspection) {
            is PdfInspectResult.Success -> inspection.pageCount
            else -> return emptyList()
        }

        val pages = mutableListOf<ScannedPageItem>()
        for (pageIdx in 0 until pageCount) {
            val stripSource = PdfStripSource.openForStripRendering(tempPdf, pageIdx) ?: continue
            stripSource.use { src ->
                val aspect = src.pageHeightPt.coerceAtLeast(1).toFloat() / src.pageWidthPt.coerceAtLeast(1).toFloat()
                val outW = 1480
                val outH = (outW * aspect).toInt().coerceIn(400, 2400)
                val pageBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                try {
                    pageBmp.eraseColor(Color.WHITE)
                    src.renderIntoStripBitmap(
                        stripBitmap = pageBmp,
                        stripTopPx = 0,
                        targetWidthPx = outW,
                        targetHeightPx = outH,
                    )
                    val jpgFile = workspace.createWorkingFile(
                        jobId = jobId,
                        fileName = "hw_pdf_p${pageIdx + 1}_${UUID.randomUUID().toString().take(4)}.jpg",
                    )
                    FileOutputStream(jpgFile).use { out ->
                        pageBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        out.flush()
                    }
                    pages.add(
                        ScannedPageItem(
                            rawFilePath = jpgFile.absolutePath,
                            processedFilePath = jpgFile.absolutePath,
                            quad = DetectedQuad.fullFrame(),
                            rotationQuarterTurns = 0,
                            filterMode = filterHint,
                            widthPx = outW,
                            heightPx = outH,
                        ),
                    )
                } finally {
                    if (!pageBmp.isRecycled) pageBmp.recycle()
                }
            }
        }
        try { tempPdf.delete() } catch (_: Throwable) {}
        return pages
    }

    companion object {
        private const val MAX_BUSY_RETRIES = 18
    }
}
