package com.massprint.massbim.printer.service

import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintJobId
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import com.massprint.massbim.converter.BandedStripRenderer
import com.massprint.massbim.converter.PdfInspectResult
import com.massprint.massbim.converter.PdfStripSource
import com.massprint.massbim.core.workspace.AppServices
import com.massprint.massbim.core.workspace.DocumentSourceType
import com.massprint.massbim.core.workspace.PageRenderKind
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintConfig
import com.massprint.massbim.core.workspace.PrintDocument
import com.massprint.massbim.core.workspace.PrintPage
import com.massprint.massbim.core.workspace.PrintQuality
import com.massprint.massbim.core.workspace.PrinterProfile
import com.massprint.massbim.printer.driver.DriverProfile
import com.massprint.massbim.printer.model.DiscoveredPrinter
import com.massprint.massbim.printer.model.HardwarePrintOutcome
import com.massprint.massbim.printer.permission.JustInTimePermissionHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Android System PrintService (BIND_PRINT_SERVICE) that exposes active USB/Bluetooth/Wi-Fi/Sim
 * printers to the Android system Print menu (WhatsApp, Chrome, Gallery, Drive).
 *
 * All print execution runs strictly inside MassPrintSystemService's own coroutine scope
 * with manageForegroundService = false so Android 14-17 never throws
 * ForegroundServiceStartNotAllowedException.
 */
class MassPrintSystemService : PrintService() {

    private lateinit var serviceScope: CoroutineScope
    private val activeJobs = ConcurrentHashMap<PrintJobId, Job>()
    private val publishedPrinters = ConcurrentHashMap<PrinterId, DiscoveredPrinter>()

    override fun onCreate() {
        super.onCreate()
        serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    override fun onDestroy() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        publishedPrinters.clear()
        if (::serviceScope.isInitialized) {
            serviceScope.cancel()
        }
        super.onDestroy()
    }

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
        return SystemPrinterDiscoverySession()
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        val jobId = printJob.id
        val job = serviceScope.launch {
            executeSystemPrintJob(printJob)
        }
        activeJobs[jobId] = job
        job.invokeOnCompletion {
            activeJobs.remove(jobId)
        }
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        val jobId = printJob.id
        activeJobs.remove(jobId)?.cancel()
        if (printJob.isQueued || printJob.isStarted || printJob.isBlocked) {
            printJob.cancel()
        }
    }

    private suspend fun executeSystemPrintJob(printJob: PrintJob) {
        val appCtx = applicationContext
        val hardwareManager = AppServices.hardwareSessionManager(appCtx)
        val historyRepository = AppServices.historyRepository(appCtx)
        val prefsRepository = AppServices.preferencesRepository(appCtx)
        val workspace = AppServices.workspace(appCtx)

        val printerId = printJob.info.printerId
        val targetPrinter = resolvePrinterById(printerId)
            ?: hardwareManager.selectedHardwarePrinter.value
            ?: DiscoveredPrinter.fromSimulation(prefsRepository.loadPreferences().selectedPrinter)

        if (targetPrinter.isUnsupportedGdi) {
            printJob.fail(
                targetPrinter.gdiWarningMessage
                    ?: "Printer GDI tertutup tidak mendukung cetak langsung dari Android.",
            )
            return
        }
        if (targetPrinter.needsPermission) {
            printJob.fail("Buka aplikasi Mass Print terlebih dahulu untuk memberi izin USB printer.")
            return
        }

        if (printJob.isQueued) {
            printJob.start()
        }
        printJob.setProgress(0.05f)

        val jobFolderId = "sysprint_${UUID.randomUUID().toString().take(8)}"
        var tempPdfFile: File? = null

        try {
            val pfd = printJob.document.data
            if (pfd == null) {
                printJob.fail("Dokumen sistem kosong atau tidak dapat dibaca.")
                return
            }

            val copiedPdfFile: File = withContext(Dispatchers.IO) {
                val outFile = workspace.createWorkingFile(jobFolderId, "system_print_doc.pdf")
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                outFile
            }
            tempPdfFile = copiedPdfFile

            val inspect = withContext(Dispatchers.IO) { PdfStripSource.inspectPdf(copiedPdfFile) }
            val pdfSuccess = inspect as? PdfInspectResult.Success
            if (pdfSuccess == null) {
                val errMsg = when (inspect) {
                    is PdfInspectResult.Error -> inspect.message
                    is PdfInspectResult.PasswordRequired, PdfInspectResult.InvalidPassword ->
                        "Dokumen PDF terkunci sandi; buka lewat aplikasi Mass Print terlebih dahulu."
                    else -> "Gagal membaca halaman PDF dari sistem."
                }
                printJob.fail(errMsg)
                return
            }

            val docTitle = printJob.info.label?.takeIf { it.isNotBlank() } ?: "Dokumen Sistem"
            val pages = pdfSuccess.pages.mapIndexed { idx, meta ->
                PrintPage(
                    pageNumber = idx + 1,
                    heading = docTitle,
                    subtitle = "Sistem Android (${meta.widthPt}×${meta.heightPt} pt)",
                    bodyLines = emptyList(),
                    hasF4TallLayout = meta.isF4Aspect,
                    renderKind = PageRenderKind.PDF_FILE,
                    sourceFilePath = copiedPdfFile.absolutePath,
                    sourcePageIndex = meta.pageIndex,
                )
            }

            val document = PrintDocument(
                id = jobFolderId,
                title = docTitle,
                sourceType = DocumentSourceType.DOCUMENT,
                nativePaperSize = pdfSuccess.nativePaperSize,
                pages = pages,
                isDemo = false,
                sourceLabel = "Menu Cetak Sistem",
                workspaceJobId = jobFolderId,
            )

            val config = buildConfigFromAttributes(
                attrs = printJob.info.attributes,
                printer = targetPrinter,
                copies = printJob.info.copies,
            )
            val pagesToPrint = resolvePageNumbersFromPrintInfo(
                pageRanges = printJob.info.pages,
                totalPages = document.pageCount,
            )

            if (targetPrinter.isSimulation) {
                // Verify 256px banded strip pipeline cleanly even for simulation target
                withContext(Dispatchers.Default) {
                    pagesToPrint.forEachIndexed { idx, pageNum ->
                        val page = document.pages.getOrNull(pageNum - 1) ?: return@forEachIndexed
                        PdfStripSource.openForStripRendering(
                            file = copiedPdfFile,
                            pageIndex = page.sourcePageIndex,
                        )?.use { src ->
                            val ratio = src.pageHeightPt.toFloat() / src.pageWidthPt.coerceAtLeast(1).toFloat()
                            val targetH = (1240 * ratio).roundToInt().coerceAtLeast(256)
                            BandedStripRenderer.renderPageInStripsSuspend(
                                source = src,
                                targetWidthPx = 1240,
                                targetHeightPx = targetH,
                                colorMode = config.colorMode,
                                filter = config.filter,
                            ) {}
                        }
                        val progress = 0.2f + (0.75f * (idx + 1).toFloat() / pagesToPrint.size.coerceAtLeast(1))
                        withContext(Dispatchers.Main.immediate) {
                            printJob.setProgress(progress.coerceIn(0.05f, 0.95f))
                        }
                    }
                }
                withContext(Dispatchers.IO) {
                    historyRepository.recordCompletedPrint(
                        document = document,
                        printerName = "${targetPrinter.displayName} (Sistem)",
                        config = config,
                        copies = config.copies,
                        totalPagesPrinted = pagesToPrint.size * config.copies,
                        wasDuplex = false,
                    )
                }
                printJob.setProgress(1f)
                printJob.complete()
            } else {
                // Execute hardware print inside MassPrintSystemService's own coroutine scope
                // with manageForegroundService = false to avoid ForegroundServiceStartNotAllowedException.
                val outcome = hardwareManager.executeHardwarePrint(
                    printer = targetPrinter,
                    document = document,
                    config = config,
                    pagesToPrint = pagesToPrint,
                    manageForegroundService = false,
                ) { _, _, progress ->
                    serviceScope.launch {
                        if (printJob.isStarted) {
                            printJob.setProgress(progress.coerceIn(0.05f, 0.98f))
                        }
                    }
                }

                when (outcome) {
                    is HardwarePrintOutcome.Success -> {
                        withContext(Dispatchers.IO) {
                            historyRepository.recordCompletedPrint(
                                document = document,
                                printerName = "${targetPrinter.displayName} (Sistem)",
                                config = config,
                                copies = config.copies,
                                totalPagesPrinted = pagesToPrint.size * config.copies,
                                wasDuplex = false,
                            )
                        }
                        printJob.setProgress(1f)
                        printJob.complete()
                    }
                    is HardwarePrintOutcome.HardwareFault -> {
                        printJob.fail(outcome.message)
                    }
                    is HardwarePrintOutcome.Cancelled -> {
                        printJob.cancel()
                    }
                }
            }
        } catch (_: CancellationException) {
            if (printJob.isStarted || printJob.isQueued) {
                printJob.cancel()
            }
        } catch (t: Throwable) {
            if (printJob.isStarted || printJob.isQueued) {
                printJob.fail(t.message ?: "Terjadi kesalahan saat mencetak lewat layanan sistem.")
            }
        } finally {
            withContext(Dispatchers.IO) {
                runCatching {
                    tempPdfFile?.parentFile?.deleteRecursively()
                }
            }
        }
    }

    private fun resolvePrinterById(printerId: PrinterId?): DiscoveredPrinter? {
        if (printerId == null) return null
        publishedPrinters[printerId]?.let { return it }
        val localId = printerId.localId
        if (localId.startsWith("sim:")) {
            val profileId = localId.removePrefix("sim:")
            return DiscoveredPrinter.fromSimulation(PrinterProfile.fromId(profileId))
        }
        return null
    }

    private fun collectPublishablePrinters(): List<DiscoveredPrinter> {
        val hardwareManager = AppServices.hardwareSessionManager(applicationContext)
        val prefs = AppServices.preferencesRepository(applicationContext).loadPreferences()
        val result = linkedMapOf<String, DiscoveredPrinter>()

        hardwareManager.refreshUsbPrinters().forEach { result[it.id] = it }

        if (JustInTimePermissionHelper.hasBluetoothPermissions(this)) {
            hardwareManager.loadBondedBluetoothPrinters().forEach { result[it.id] = it }
        }

        hardwareManager.discoveryState.value.wifiPrinters.forEach { result[it.id] = it }
        hardwareManager.selectedHardwarePrinter.value?.let { result[it.id] = it }

        if (prefs.simulationEnabled || result.isEmpty()) {
            val sim = DiscoveredPrinter.fromSimulation(prefs.selectedPrinter)
            result[sim.id] = sim
        }

        return result.values.toList()
    }

    private fun buildPrinterInfo(
        printer: DiscoveredPrinter,
        driverProfile: DriverProfile? = null,
    ): PrinterInfo {
        val printerId = generatePrinterId(printer.id)
        publishedPrinters[printerId] = printer

        val status = when {
            printer.isUnsupportedGdi || printer.needsPermission -> PrinterInfo.STATUS_UNAVAILABLE
            else -> PrinterInfo.STATUS_IDLE
        }

        val capabilities = buildPrinterCapabilities(printerId, printer, driverProfile)
        return PrinterInfo.Builder(printerId, printer.displayName, status)
            .setDescription(printer.capabilitiesSummary)
            .setCapabilities(capabilities)
            .build()
    }

    private inner class SystemPrinterDiscoverySession : PrinterDiscoverySession() {
        private var trackingJob: Job? = null

        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
            val printers = collectPublishablePrinters()
            val infos = printers.map { buildPrinterInfo(it, null) }
            if (infos.isNotEmpty()) {
                addPrinters(infos)
            }
        }

        override fun onStopPrinterDiscovery() {
            trackingJob?.cancel()
            trackingJob = null
        }

        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
            val refreshed = printerIds.mapNotNull { id ->
                resolvePrinterById(id)?.let { buildPrinterInfo(it, null) }
            }
            if (refreshed.isNotEmpty()) {
                addPrinters(refreshed)
            }
        }

        override fun onStartPrinterStateTracking(printerId: PrinterId) {
            val printer = resolvePrinterById(printerId) ?: return
            trackingJob?.cancel()
            trackingJob = serviceScope.launch {
                val repo = AppServices.driverRepository(applicationContext)
                val resolved = repo.resolveProfileForPrinter(printer)
                val enriched = repo.applyProfileToPrinter(printer, resolved.profile)
                val updatedInfo = buildPrinterInfo(enriched, resolved.profile)
                addPrinters(listOf(updatedInfo))
            }
        }

        override fun onStopPrinterStateTracking(printerId: PrinterId) {
            trackingJob?.cancel()
            trackingJob = null
        }

        override fun onDestroy() {
            trackingJob?.cancel()
            trackingJob = null
        }
    }

    companion object {
        val MEDIA_SIZE_F4 = PrintAttributes.MediaSize(
            "ISO_F4_FOLIO",
            "F4 (Folio 215×330 mm)",
            8465,
            12992,
        )

        val MEDIA_SIZE_THERMAL_58 = PrintAttributes.MediaSize(
            "THERMAL_58",
            "Thermal 58 mm",
            2283,
            8267,
        )

        val MEDIA_SIZE_THERMAL_80 = PrintAttributes.MediaSize(
            "THERMAL_80",
            "Thermal 80 mm",
            3150,
            9448,
        )

        fun buildMediaSizeForPaper(paperSize: PaperSize): PrintAttributes.MediaSize {
            return when (paperSize) {
                PaperSize.A4 -> PrintAttributes.MediaSize.ISO_A4
                PaperSize.F4 -> MEDIA_SIZE_F4
                PaperSize.A6 -> PrintAttributes.MediaSize.ISO_A6
                PaperSize.THERMAL_58 -> MEDIA_SIZE_THERMAL_58
                PaperSize.THERMAL_80 -> MEDIA_SIZE_THERMAL_80
            }
        }

        fun mapMediaSizeToPaper(mediaSize: PrintAttributes.MediaSize?, defaultPaper: PaperSize): PaperSize {
            if (mediaSize == null) return defaultPaper
            return when (mediaSize.id) {
                MEDIA_SIZE_F4.id -> PaperSize.F4
                PrintAttributes.MediaSize.ISO_A6.id -> PaperSize.A6
                MEDIA_SIZE_THERMAL_58.id -> PaperSize.THERMAL_58
                MEDIA_SIZE_THERMAL_80.id -> PaperSize.THERMAL_80
                PrintAttributes.MediaSize.ISO_A4.id -> PaperSize.A4
                else -> {
                    val widthMm = mediaSize.widthMils * 25.4f / 1000f
                    val heightMm = mediaSize.heightMils * 25.4f / 1000f
                    when {
                        widthMm <= 62f -> PaperSize.THERMAL_58
                        widthMm <= 86f -> PaperSize.THERMAL_80
                        maxOf(widthMm, heightMm) >= 312f -> PaperSize.F4
                        maxOf(widthMm, heightMm) <= 165f -> PaperSize.A6
                        else -> PaperSize.A4
                    }
                }
            }
        }

        fun buildConfigFromAttributes(
            attrs: PrintAttributes?,
            printer: DiscoveredPrinter,
            copies: Int = 1,
        ): PrintConfig {
            val paper = mapMediaSizeToPaper(attrs?.mediaSize, printer.defaultPaper)
            val colorMode = when {
                printer.isThermal -> PrintColorMode.MONOCHROME
                attrs?.colorMode == PrintAttributes.COLOR_MODE_MONOCHROME -> PrintColorMode.MONOCHROME
                else -> PrintColorMode.COLOR
            }
            val dpi = attrs?.resolution?.horizontalDpi ?: printer.driverDefaultDpi ?: 360
            val quality = when {
                dpi >= 600 -> PrintQuality.SHARP_PHOTO
                dpi <= 220 -> PrintQuality.INK_SAVER
                else -> PrintQuality.STANDARD
            }
            return PrintConfig(
                paperSize = paper,
                colorMode = colorMode,
                quality = quality,
                copies = copies.coerceIn(1, 99),
            )
        }

        fun resolvePageNumbersFromPrintInfo(
            pageRanges: Array<PageRange>?,
            totalPages: Int,
        ): List<Int> {
            if (totalPages <= 0) return emptyList()
            if (pageRanges.isNullOrEmpty() || pageRanges.any { it == PageRange.ALL_PAGES }) {
                return (1..totalPages).toList()
            }
            val result = linkedSetOf<Int>()
            pageRanges.forEach { range ->
                val start = (range.start + 1).coerceIn(1, totalPages)
                val end = (range.end + 1).coerceIn(1, totalPages)
                for (p in minOf(start, end)..maxOf(start, end)) {
                    result.add(p)
                }
            }
            return if (result.isEmpty()) (1..totalPages).toList() else result.toList()
        }

        fun buildPrinterCapabilities(
            printerId: PrinterId,
            printer: DiscoveredPrinter,
            driverProfile: DriverProfile? = null,
        ): PrinterCapabilitiesInfo {
            val papers = (driverProfile?.supportedPapers ?: printer.supportedPapers)
                .ifEmpty { listOf(PaperSize.A4, PaperSize.F4) }
            val defaultPaper = if (printer.defaultPaper in papers) printer.defaultPaper else papers.first()

            val dpiOptions = (driverProfile?.dpiOptions ?: if (printer.isThermal) listOf(203) else listOf(360, 720))
                .ifEmpty { listOf(360) }
            val defaultDpi = driverProfile?.defaultDpi ?: printer.driverDefaultDpi ?: dpiOptions.first()

            val marginMils = (((driverProfile?.marginMm ?: 3) / 25.4f) * 1000f).roundToInt()

            val builder = PrinterCapabilitiesInfo.Builder(printerId)
                .setMinMargins(PrintAttributes.Margins(marginMils, marginMils, marginMils, marginMils))

            papers.forEach { paper ->
                builder.addMediaSize(buildMediaSizeForPaper(paper), paper == defaultPaper)
            }
            dpiOptions.forEach { dpi ->
                builder.addResolution(
                    PrintAttributes.Resolution("dpi_$dpi", "$dpi DPI", dpi, dpi),
                    dpi == defaultDpi,
                )
            }

            val colorMask = if (printer.isThermal || driverProfile?.colorCapable == false) {
                PrintAttributes.COLOR_MODE_MONOCHROME
            } else {
                PrintAttributes.COLOR_MODE_COLOR or PrintAttributes.COLOR_MODE_MONOCHROME
            }
            val defaultColor = if (printer.isThermal || driverProfile?.colorCapable == false) {
                PrintAttributes.COLOR_MODE_MONOCHROME
            } else {
                PrintAttributes.COLOR_MODE_COLOR
            }
            builder.setColorModes(colorMask, defaultColor)
            return builder.build()
        }
    }
}
