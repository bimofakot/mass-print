package com.massprint.massbim.printer.transport

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.PowerManager
import com.massprint.massbim.converter.BandedStripRenderer
import com.massprint.massbim.converter.BitmapStripSource
import com.massprint.massbim.converter.ImageProcessor
import com.massprint.massbim.converter.PdfStripSource
import com.massprint.massbim.converter.StripPageSource
import com.massprint.massbim.core.workspace.PageRenderKind
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintConfig
import com.massprint.massbim.core.workspace.PrintDocument
import com.massprint.massbim.core.workspace.PrintPage
import com.massprint.massbim.core.workspace.PrintQuality
import com.massprint.massbim.printer.driver.DriverProfileRepository
import com.massprint.massbim.printer.driver.DriverSyncState
import com.massprint.massbim.printer.model.DiscoveredPrinter
import com.massprint.massbim.printer.model.HardwarePrintOutcome
import com.massprint.massbim.printer.model.PrinterHardwareStatus
import com.massprint.massbim.printer.model.PrinterProtocolFamily
import com.massprint.massbim.printer.model.PrinterTransport
import com.massprint.massbim.printer.permission.JustInTimePermissionHelper
import com.massprint.massbim.printer.protocol.BrotherRasterEncoder
import com.massprint.massbim.printer.protocol.CanonIvecEncoder
import com.massprint.massbim.printer.protocol.EpsonEscp2Encoder
import com.massprint.massbim.printer.protocol.EpsonEscprEncoder
import com.massprint.massbim.printer.protocol.EscPosThermalEncoder
import com.massprint.massbim.printer.protocol.FloydSteinbergDithering
import com.massprint.massbim.printer.protocol.HpPclEncoder
import com.massprint.massbim.printer.protocol.IppProtocolEncoder
import com.massprint.massbim.printer.protocol.PageStreamEncoder
import com.massprint.massbim.printer.protocol.PrintPageMetadata
import com.massprint.massbim.printer.protocol.SamsungSplEncoder
import com.massprint.massbim.printer.protocol.TsplLabelEncoder
import com.massprint.massbim.printer.service.MassPrintForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

data class HardwareDiscoveryState(
    val usbPrinters: List<DiscoveredPrinter> = emptyList(),
    val bluetoothPrinters: List<DiscoveredPrinter> = emptyList(),
    val wifiPrinters: List<DiscoveredPrinter> = emptyList(),
    val isScanningBluetooth: Boolean = false,
    val isScanningWifi: Boolean = false,
    val lastMessage: String? = null,
)

/**
 * Coordinates USB OTG Class 7, Bluetooth Dual Stack (SPP + BLE GATT), and Wi-Fi IPP (NsdManager),
 * routing 256 px BandedStripRenderer strips through the 5 pure Kotlin protocols while managing
 * on-demand driver profiles, foreground service lifecycle, PARTIAL_WAKE_LOCK, and status polling.
 */
class HardwareSessionManager(
    context: Context,
    val driverRepository: DriverProfileRepository = DriverProfileRepository(context.applicationContext),
) {

    private val appContext = context.applicationContext
    val usbTransport = UsbPrinterTransport(appContext)
    val bluetoothTransport = BluetoothPrinterTransport(appContext)
    val wifiTransport = WifiIppTransport(appContext)

    val driverSyncState: StateFlow<DriverSyncState> = driverRepository.syncState

    private val _discoveryState = MutableStateFlow(HardwareDiscoveryState())
    val discoveryState: StateFlow<HardwareDiscoveryState> = _discoveryState.asStateFlow()

    private val _selectedHardwarePrinter = MutableStateFlow<DiscoveredPrinter?>(null)
    val selectedHardwarePrinter: StateFlow<DiscoveredPrinter?> = _selectedHardwarePrinter.asStateFlow()

    private var receiversRegistered = false

    private val usbInternalPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == JustInTimePermissionHelper.ACTION_USB_PERMISSION) {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                refreshUsbPrinters()
                val deviceName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)?.productName
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)?.productName
                }
                val msg = if (granted) {
                    "Izin USB diberikan untuk ${deviceName ?: "printer"}."
                } else {
                    "Izin USB ditolak. Ketuk printer USB lagi untuk memberi izin."
                }
                _discoveryState.update { it.copy(lastMessage = msg) }
            }
        }
    }

    private val usbSystemAttachReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val found = refreshUsbPrinters()
                    if (found.isNotEmpty()) {
                        _discoveryState.update {
                            it.copy(lastMessage = "Printer USB terdeteksi: ${found.first().displayName}")
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val remaining = refreshUsbPrinters()
                    val current = _selectedHardwarePrinter.value
                    if (current?.transport == PrinterTransport.USB_OTG &&
                        remaining.none { it.id == current.id }
                    ) {
                        _selectedHardwarePrinter.value = null
                    }
                    _discoveryState.update { it.copy(lastMessage = "Kabel USB printer dilepas.") }
                }
            }
        }
    }

    fun registerReceiversIfNeeded() {
        if (receiversRegistered) return
        receiversRegistered = true
        runCatching {
            JustInTimePermissionHelper.registerInternalReceiver(
                appContext,
                usbInternalPermissionReceiver,
                IntentFilter(JustInTimePermissionHelper.ACTION_USB_PERMISSION),
            )
            JustInTimePermissionHelper.registerSystemReceiver(
                appContext,
                usbSystemAttachReceiver,
                IntentFilter().apply {
                    addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                    addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
                },
            )
        }
    }

    fun refreshUsbPrinters(): List<DiscoveredPrinter> {
        val list = usbTransport.scanConnectedPrinters()
        _discoveryState.update { it.copy(usbPrinters = list) }
        val active = _selectedHardwarePrinter.value
        if (active?.transport == PrinterTransport.USB_OTG) {
            list.firstOrNull { it.id == active.id }?.let { updated ->
                _selectedHardwarePrinter.value = updated
            }
        }
        return list
    }

    fun requestUsbPermission(printer: DiscoveredPrinter) {
        val dev = usbTransport.findUsbDevice(printer) ?: return
        usbTransport.requestPermission(dev)
    }

    fun loadBondedBluetoothPrinters(): List<DiscoveredPrinter> {
        val bonded = bluetoothTransport.getBondedPrinters()
        _discoveryState.update { it.copy(bluetoothPrinters = bonded) }
        return bonded
    }

    suspend fun scanBluetoothPrinters(): List<DiscoveredPrinter> {
        _discoveryState.update { it.copy(isScanningBluetooth = true, lastMessage = null) }
        return try {
            val found = bluetoothTransport.discoverNearbyPrinters()
            _discoveryState.update {
                it.copy(
                    bluetoothPrinters = found,
                    isScanningBluetooth = false,
                    lastMessage = if (found.isEmpty()) {
                        "Tidak ada printer Bluetooth ditemukan. Pastikan printer menyala & terpasang (paired)."
                    } else {
                        "${found.size} printer Bluetooth siap dipilih."
                    },
                )
            }
            found
        } catch (t: Throwable) {
            _discoveryState.update {
                it.copy(
                    isScanningBluetooth = false,
                    lastMessage = t.message ?: "Gagal memindai Bluetooth.",
                )
            }
            emptyList()
        }
    }

    suspend fun scanWifiPrinters(preferSystemPicker: Boolean = true): List<DiscoveredPrinter> {
        _discoveryState.update { it.copy(isScanningWifi = true, lastMessage = null) }
        return try {
            val found = wifiTransport.discoverWifiPrinters(preferSystemPicker = preferSystemPicker)
            _discoveryState.update {
                it.copy(
                    wifiPrinters = found,
                    isScanningWifi = false,
                    lastMessage = if (found.isEmpty()) {
                        "Belum ada printer Wi-Fi mDNS terdeteksi. Anda juga dapat memasukkan IP printer secara manual."
                    } else {
                        "${found.size} printer Wi-Fi IPP ditemukan."
                    },
                )
            }
            found
        } catch (t: Throwable) {
            _discoveryState.update {
                it.copy(
                    isScanningWifi = false,
                    lastMessage = t.message ?: "Gagal memindai printer Wi-Fi.",
                )
            }
            emptyList()
        }
    }

    fun addManualWifiPrinter(host: String, port: Int = 631, name: String? = null): DiscoveredPrinter {
        val printer = wifiTransport.createManualWifiPrinter(host, port, name)
        _discoveryState.update { state ->
            val updated = (listOf(printer) + state.wifiPrinters.filterNot { it.id == printer.id })
            state.copy(wifiPrinters = updated, lastMessage = "Printer Wi-Fi ${printer.wifiHost} ditambahkan.")
        }
        selectHardwarePrinter(printer)
        return printer
    }

    fun selectHardwarePrinter(printer: DiscoveredPrinter?) {
        _selectedHardwarePrinter.value = printer
    }

    suspend fun resolveAndSelectHardwarePrinter(
        printer: DiscoveredPrinter,
        forceRefresh: Boolean = false,
        allowNetwork: Boolean = true,
    ): DiscoveredPrinter {
        _selectedHardwarePrinter.value = printer
        if (printer.needsPermission || printer.isUnsupportedGdi || printer.isSimulation) {
            return printer
        }
        val outcome = driverRepository.resolveProfileForPrinter(
            printer = printer,
            forceRefresh = forceRefresh,
            allowNetwork = allowNetwork,
        )
        val enriched = driverRepository.applyProfileToPrinter(printer, outcome.profile)
        _selectedHardwarePrinter.value = enriched
        _discoveryState.update { state ->
            state.copy(
                usbPrinters = state.usbPrinters.map { if (it.id == enriched.id) enriched else it },
                bluetoothPrinters = state.bluetoothPrinters.map { if (it.id == enriched.id) enriched else it },
                wifiPrinters = state.wifiPrinters.map { if (it.id == enriched.id) enriched else it },
                lastMessage = outcome.message,
            )
        }
        return enriched
    }

    fun clearStatusMessage() {
        _discoveryState.update { it.copy(lastMessage = null) }
    }

    suspend fun executeHardwarePrint(
        printer: DiscoveredPrinter,
        document: PrintDocument,
        config: PrintConfig,
        pagesToPrint: List<Int>,
        manageForegroundService: Boolean = true,
        onStageProgress: (stageTitle: String, detail: String, progress: Float) -> Unit,
    ): HardwarePrintOutcome = withContext(Dispatchers.IO) {
        if (printer.isUnsupportedGdi) {
            return@withContext HardwarePrintOutcome.HardwareFault(
                status = PrinterHardwareStatus.ERROR,
                message = printer.gdiWarningMessage
                    ?: "Printer GDI tertutup tidak didukung secara langsung di Android.",
            )
        }

        var localWakeLock: PowerManager.WakeLock? = null
        try {
            localWakeLock = acquirePartialWakeLock()
            val effectivePrinter = if (printer.driverProfileId == null && !printer.isSimulation) {
                onStageProgress("Menyiapkan Halaman...", "Memeriksa profil driver printer...", 0.05f)
                val resolved = driverRepository.resolveProfileForPrinter(printer)
                driverRepository.applyProfileToPrinter(printer, resolved.profile)
            } else {
                printer
            }

            if (manageForegroundService) {
                MassPrintForegroundService.startOrUpdate(
                    context = appContext,
                    title = "Mencetak ke ${effectivePrinter.displayName}",
                    detail = "Menyiapkan Halaman...",
                    progressPercent = 10,
                    ongoing = true,
                )
            }

            onStageProgress(
                "Menyiapkan Halaman...",
                "Membuka koneksi ${effectivePrinter.transport.label}...",
                0.08f,
            )

            val encoder = createEncoderForPrinter(effectivePrinter, document.title)
            val totalPages = pagesToPrint.size.coerceAtLeast(1)
            val copies = config.copies.coerceIn(1, 99)

            var totalBytesSent = 0L
            var peakStripBytes = 0L

            when (effectivePrinter.transport) {
                PrinterTransport.USB_OTG -> {
                    usbTransport.openSession(effectivePrinter).use { session ->
                        val initialStatus = session.pollPrinterStatus()
                        if (initialStatus.status == PrinterHardwareStatus.PAPER_OUT ||
                            initialStatus.status == PrinterHardwareStatus.COVER_OPEN
                        ) {
                            return@withContext HardwarePrintOutcome.HardwareFault(
                                status = initialStatus.status,
                                message = initialStatus.message,
                            )
                        }

                        if (effectivePrinter.protocolFamily == PrinterProtocolFamily.IPP_DIRECT) {
                            val ippBuffer = ByteArrayOutputStream(64 * 1024)
                            peakStripBytes = streamDocumentToEncoder(
                                encoder = encoder,
                                printer = effectivePrinter,
                                document = document,
                                config = config,
                                pagesToPrint = pagesToPrint,
                                copies = copies,
                                manageForegroundService = manageForegroundService,
                                onStageProgress = onStageProgress,
                                emit = { bytes -> ippBuffer.write(bytes) },
                            )
                            onStageProgress("Mengirim ke Printer...", "Mengirim paket IPP-over-USB...", 0.72f)
                            val httpPacket = IppProtocolEncoder.wrapAsHttp11Post(ippBuffer.toByteArray())
                            totalBytesSent = session.writeChunked(httpPacket)
                        } else {
                            val emitChunk: suspend (ByteArray) -> Unit = { bytes ->
                                totalBytesSent += session.writeChunked(bytes)
                            }
                            peakStripBytes = streamDocumentToEncoder(
                                encoder = encoder,
                                printer = effectivePrinter,
                                document = document,
                                config = config,
                                pagesToPrint = pagesToPrint,
                                copies = copies,
                                manageForegroundService = manageForegroundService,
                                onStageProgress = onStageProgress,
                                emit = emitChunk,
                            )
                        }

                        val postStatus = session.pollPrinterStatus()
                        if (postStatus.status == PrinterHardwareStatus.PAPER_OUT ||
                            postStatus.status == PrinterHardwareStatus.COVER_OPEN
                        ) {
                            return@withContext HardwarePrintOutcome.HardwareFault(
                                status = postStatus.status,
                                message = postStatus.message,
                            )
                        }
                    }
                }

                PrinterTransport.BLUETOOTH_SPP, PrinterTransport.BLUETOOTH_BLE -> {
                    bluetoothTransport.openSession(effectivePrinter).use { session ->
                        val emitPaced: suspend (ByteArray) -> Unit = { bytes ->
                            totalBytesSent += session.writePaced(bytes)
                        }
                        peakStripBytes = streamDocumentToEncoder(
                            encoder = encoder,
                            printer = effectivePrinter,
                            document = document,
                            config = config,
                            pagesToPrint = pagesToPrint,
                            copies = copies,
                            manageForegroundService = manageForegroundService,
                            onStageProgress = onStageProgress,
                            emit = emitPaced,
                        )
                    }
                }

                PrinterTransport.WIFI_IPP -> {
                    val ippPayloadBuffer = ByteArrayOutputStream(64 * 1024)
                    peakStripBytes = streamDocumentToEncoder(
                        encoder = encoder,
                        printer = effectivePrinter,
                        document = document,
                        config = config,
                        pagesToPrint = pagesToPrint,
                        copies = copies,
                        manageForegroundService = manageForegroundService,
                        onStageProgress = onStageProgress,
                        emit = { bytes -> ippPayloadBuffer.write(bytes) },
                    )
                    val payloadBytes = ippPayloadBuffer.toByteArray()
                    onStageProgress(
                        "Mengirim ke Printer...",
                        "Mengirim ${payloadBytes.size / 1024} KB lewat Wi-Fi IPP (${effectivePrinter.wifiHost})...",
                        0.78f,
                    )
                    val ippReply = wifiTransport.sendIppHttpRequest(effectivePrinter, payloadBytes)
                    totalBytesSent = payloadBytes.size.toLong()
                    if (ippReply.status != PrinterHardwareStatus.READY) {
                        return@withContext HardwarePrintOutcome.HardwareFault(
                            status = ippReply.status,
                            message = ippReply.message,
                        )
                    }
                }

                PrinterTransport.SIMULATION -> {
                    return@withContext HardwarePrintOutcome.HardwareFault(
                        status = PrinterHardwareStatus.ERROR,
                        message = "Printer simulasi tidak menggunakan transport fisik.",
                    )
                }
            }

            val peakMb = if (peakStripBytes > 0L) peakStripBytes / (1024f * 1024f) else 1.2f
            val peakText = String.format(Locale.forLanguageTag("id-ID"), "%.1f MB", peakMb)
            onStageProgress(
                "Selesai Tercetak!",
                "$totalPages halaman × $copies salinan terkirim ke ${effectivePrinter.displayName} (Strip $peakText).",
                1.0f,
            )

            HardwarePrintOutcome.Success(
                bytesSent = totalBytesSent,
                peakStripMb = peakMb,
                protocolUsed = effectivePrinter.protocolFamily,
                message = "Terkirim ${totalBytesSent / 1024} KB lewat ${effectivePrinter.protocolFamily.label} (Puncak strip: $peakText).",
            )
        } catch (_: CancellationException) {
            HardwarePrintOutcome.Cancelled
        } catch (t: Throwable) {
            HardwarePrintOutcome.HardwareFault(
                status = PrinterHardwareStatus.ERROR,
                message = t.message ?: "Terjadi kesalahan saat mengirim data ke printer.",
            )
        } finally {
            if (manageForegroundService) {
                MassPrintForegroundService.stop(appContext)
            }
            releaseWakeLockSafely(localWakeLock)
        }
    }

    private suspend fun streamDocumentToEncoder(
        encoder: PageStreamEncoder,
        printer: DiscoveredPrinter,
        document: PrintDocument,
        config: PrintConfig,
        pagesToPrint: List<Int>,
        copies: Int,
        manageForegroundService: Boolean,
        onStageProgress: (stageTitle: String, detail: String, progress: Float) -> Unit,
        emit: suspend (ByteArray) -> Unit,
    ): Long {
        var peakStripBytes = 0L
        val dpi = when {
            printer.isThermal -> 203
            config.quality == PrintQuality.SHARP_PHOTO -> 720
            else -> printer.driverDefaultDpi ?: 360
        }
        val targetWidthPx = when {
            printer.isThermal -> printer.thermalDotsWidth.coerceAtLeast(384)
            config.quality == PrintQuality.INK_SAVER -> 820
            config.quality == PrintQuality.STANDARD -> 1240
            else -> 1654
        }

        encoder.beginJob(document.title, copies, emit)
        val total = pagesToPrint.size.coerceAtLeast(1)

        pagesToPrint.forEachIndexed { idx, pageNum ->
            val page = document.pages.getOrNull(pageNum - 1) ?: return@forEachIndexed
            val baseProgress = 0.15f + (0.65f * idx.toFloat() / total.toFloat())
            val stageLabel = if (idx == 0) "Menyiapkan Halaman..." else "Mengirim ke Printer..."
            onStageProgress(
                stageLabel,
                "Halaman $pageNum/${document.pageCount} → ${printer.protocolFamily.label}",
                baseProgress,
            )
            if (manageForegroundService) {
                MassPrintForegroundService.startOrUpdate(
                    context = appContext,
                    title = "Mencetak ke ${printer.displayName}",
                    detail = "Halaman $pageNum dari ${document.pageCount}",
                    progressPercent = (baseProgress * 100).roundToInt(),
                    ongoing = true,
                )
            }

            val stripBytes = encodeSinglePage(
                page = page,
                pageNum = pageNum,
                targetWidthPx = targetWidthPx,
                dpi = dpi,
                config = config,
                encoder = encoder,
                emit = emit,
            )
            if (stripBytes > peakStripBytes) {
                peakStripBytes = stripBytes
            }
        }

        onStageProgress("Mengirim ke Printer...", "Menyelesaikan akhir tugas cetak...", 0.90f)
        encoder.endJob(emit)
        return peakStripBytes
    }

    private suspend fun encodeSinglePage(
        page: PrintPage,
        pageNum: Int,
        targetWidthPx: Int,
        dpi: Int,
        config: PrintConfig,
        encoder: PageStreamEncoder,
        emit: suspend (ByteArray) -> Unit,
    ): Long {
        val file = page.sourceFilePath?.let(::File)?.takeIf { it.exists() }
        var source: StripPageSource? = null
        var ownedBitmap: Bitmap? = null

        try {
            source = when {
                page.renderKind == PageRenderKind.PDF_FILE && file != null -> {
                    PdfStripSource.openForStripRendering(
                        file = file,
                        pageIndex = page.sourcePageIndex,
                        password = page.pdfPassword,
                    )
                }
                page.renderKind == PageRenderKind.IMAGE_FILE && file != null -> {
                    val decoded = ImageProcessor.decodeSampledAndOriented(file, maxDimensionPx = targetWidthPx)
                    ownedBitmap = decoded?.bitmap
                    decoded?.let { BitmapStripSource(it.bitmap) }
                }
                else -> {
                    DemoVectorStripSource(page, config)
                }
            } ?: DemoVectorStripSource(page, config)

            val ratio = source.pageHeightPt.toFloat() / source.pageWidthPt.coerceAtLeast(1).toFloat()
            val targetHeightPx = (targetWidthPx * ratio).roundToInt().coerceAtLeast(256)
            val meta = PrintPageMetadata(
                pageNumber = pageNum,
                widthPx = targetWidthPx,
                heightPx = targetHeightPx,
                dpi = dpi,
                paperSize = config.paperSize,
                colorMode = config.colorMode,
                quality = config.quality,
            )

            encoder.beginPage(meta, emit)
            val stats = BandedStripRenderer.renderPageInStripsSuspend(
                source = source,
                targetWidthPx = targetWidthPx,
                targetHeightPx = targetHeightPx,
                colorMode = config.colorMode,
                filter = config.filter,
            ) { frame ->
                encoder.encodeStrip(
                    bitmap = frame.bitmap,
                    stripTopPx = frame.stripTopPx,
                    meta = meta,
                    emit = emit,
                )
            }
            encoder.endPage(meta, emit)
            return stats.peakStripBytes
        } finally {
            runCatching { source?.close() }
            ownedBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun createEncoderForPrinter(printer: DiscoveredPrinter, documentTitle: String): PageStreamEncoder {
        return when (printer.protocolFamily) {
            PrinterProtocolFamily.IPP_DIRECT -> IppProtocolEncoder(
                printerUri = if (printer.wifiHost != null) {
                    "ipp://${printer.wifiHost}:${printer.wifiPort ?: 631}${printer.ippResourcePath ?: "/ipp/print"}"
                } else {
                    "ipp://localhost/ipp/print"
                },
            )
            PrinterProtocolFamily.EPSON_ESCP2 -> EpsonEscp2Encoder()
            PrinterProtocolFamily.EPSON_ESCPR -> EpsonEscprEncoder()
            PrinterProtocolFamily.CANON_IVEC -> CanonIvecEncoder()
            PrinterProtocolFamily.HP_PCL -> HpPclEncoder()
            PrinterProtocolFamily.BROTHER_RASTER -> BrotherRasterEncoder()
            PrinterProtocolFamily.SAMSUNG_SPL -> SamsungSplEncoder()
            PrinterProtocolFamily.ESCPOS_THERMAL -> EscPosThermalEncoder(
                targetDotsWidth = printer.thermalDotsWidth.takeIf { it > 0 }
                    ?: FloydSteinbergDithering.DOTS_58MM,
            )
            PrinterProtocolFamily.TSPL_LABEL -> TsplLabelEncoder(
                targetDotsWidth = printer.thermalDotsWidth.takeIf { it > 0 }
                    ?: FloydSteinbergDithering.DOTS_80MM,
            )
            PrinterProtocolFamily.SIMULATION, PrinterProtocolFamily.UNSUPPORTED_GDI -> HpPclEncoder()
        }
    }

    private fun acquirePartialWakeLock(): PowerManager.WakeLock? {
        return runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MassPrint:JobWakeLock").apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L)
            }
        }.getOrNull()
    }

    private fun releaseWakeLockSafely(wakeLock: PowerManager.WakeLock?) {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
            // Ignore
        }
    }

    private class DemoVectorStripSource(
        private val page: PrintPage,
        private val config: PrintConfig,
    ) : StripPageSource {
        override val pageWidthPt: Int = config.paperSize.widthMm.roundToInt().coerceAtLeast(58) * 4
        override val pageHeightPt: Int = config.paperSize.heightMm.roundToInt().coerceAtLeast(100) * 4

        override fun renderIntoStripBitmap(
            stripBitmap: Bitmap,
            stripTopPx: Int,
            targetWidthPx: Int,
            targetHeightPx: Int,
        ) {
            val canvas = Canvas(stripBitmap)
            canvas.save()
            canvas.translate(0f, -stripTopPx.toFloat())
            val scale = targetWidthPx.toFloat() / 600f
            canvas.scale(scale, scale)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 18f
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 17f
            }

            var y = 64f
            if (page.heading.isNotBlank()) {
                canvas.drawText(page.heading, 42f, y, titlePaint)
                y += 34f
            }
            if (page.subtitle.isNotBlank()) {
                canvas.drawText(page.subtitle, 42f, y, subPaint)
                y += 32f
            }
            page.bodyLines.forEach { line ->
                canvas.drawText(line, 42f, y, bodyPaint)
                y += 26f
            }
            canvas.restore()
        }

        override fun close() = Unit
    }
}
