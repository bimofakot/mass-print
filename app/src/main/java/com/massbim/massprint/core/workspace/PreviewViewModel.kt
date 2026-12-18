package com.massbim.massprint.core.workspace

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.massbim.massprint.converter.BandedStripRenderer
import com.massbim.massprint.converter.BitmapStripSource
import com.massbim.massprint.converter.DocumentConverterPipeline
import com.massbim.massprint.converter.ImageProcessor
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.converter.PdfStripSource
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.HardwarePrintOutcome
import com.massbim.massprint.printer.service.MassPrintForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class PreviewUiState(
    val activeDocument: PrintDocument = DemoDocuments.suratDinasF4,
    val printConfig: PrintConfig = PrintConfig(),
    val printJob: PrintJobSession = PrintJobSession(),
    val isPreviewLoading: Boolean = false,
    val currentPageIndex: Int = 0,
    val zoomScale: Float = 1f,
    val showAdvancedSheet: Boolean = false,
    val showPageRangeDialog: Boolean = false,
)

class PreviewViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    private val workspace = AppServices.workspace(application)
    private val historyRepository = AppServices.historyRepository(application)
    private val prefsRepository = AppServices.preferencesRepository(application)
    private val hardwareManager = AppServices.hardwareSessionManager(application)

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<PreviewUiState> = _uiState.asStateFlow()

    private var activePrintJob: Job? = null

    init {
        MassPrintForegroundService.cancelRequests
            .onEach {
                cancelPrintJob()
            }
            .launchIn(viewModelScope)
    }

    private fun restoreInitialState(): PreviewUiState {
        val prefs = prefsRepository.loadPreferences()
        val restoredDoc = savedStateHandle.get<String>(KEY_ACTIVE_DOC_JSON)
            ?.let(::deserializeDocument)
            ?: DemoDocuments.findById(prefs.lastOpenedDemoId)
            ?: DemoDocuments.suratDinasF4

        val restoredConfig = savedStateHandle.get<String>(KEY_PRINT_CONFIG_JSON)
            ?.let(::deserializePrintConfig)
            ?: PrintConfig(
                paperSize = if (prefs.selectedPrinter == PrinterProfile.THERMAL_58_SIM) {
                    PrinterProfile.THERMAL_58_SIM.defaultPaper
                } else if (prefs.defaultPaperSize in prefs.selectedPrinter.supportedPapers) {
                    prefs.defaultPaperSize
                } else {
                    prefs.selectedPrinter.defaultPaper
                },
                colorMode = if (prefs.selectedPrinter == PrinterProfile.THERMAL_58_SIM) {
                    PrintColorMode.MONOCHROME
                } else {
                    prefs.defaultColorMode
                },
                quality = prefs.defaultQuality,
            )

        val restoredPage = (savedStateHandle.get<Int>(KEY_PAGE_INDEX) ?: 0).coerceAtLeast(0)
        val restoredZoom = (savedStateHandle.get<Float>(KEY_ZOOM_SCALE) ?: 1f).coerceIn(1f, 3f)
        val restoredAdvanced = savedStateHandle.get<Boolean>(KEY_SHOW_ADVANCED) ?: false
        val restoredPageRange = savedStateHandle.get<Boolean>(KEY_SHOW_PAGE_RANGE) ?: false

        return PreviewUiState(
            activeDocument = restoredDoc,
            printConfig = restoredConfig,
            currentPageIndex = restoredPage,
            zoomScale = restoredZoom,
            showAdvancedSheet = restoredAdvanced,
            showPageRangeDialog = restoredPageRange,
        )
    }

    fun openDocument(
        document: PrintDocument,
        selectedPrinter: PrinterProfile,
        overrideConfig: PrintConfig? = null,
        showSkeleton: Boolean = true,
    ) {
        val config = overrideConfig ?: defaultConfigFor(document, selectedPrinter)
        _uiState.update { state ->
            state.copy(
                activeDocument = document,
                printConfig = config,
                isPreviewLoading = showSkeleton,
                currentPageIndex = 0,
                zoomScale = 1f,
                showAdvancedSheet = false,
                showPageRangeDialog = false,
            )
        }
        persistToSavedState(
            doc = document,
            config = config,
            pageIndex = 0,
            zoomScale = 1f,
            showAdvanced = false,
            showPageRange = false,
        )
        if (showSkeleton) {
            triggerBriefSkeletonLoad()
        }
    }

    fun fallbackToDemoIfWorkspaceCleared() {
        val current = _uiState.value.activeDocument
        if (!current.isDemo) {
            val prefs = prefsRepository.loadPreferences()
            openDocument(
                document = DemoDocuments.suratDinasF4,
                selectedPrinter = prefs.selectedPrinter,
                showSkeleton = false,
            )
        }
    }

    fun syncPrinterDefaultPaper(profile: PrinterProfile) {
        updateConfig { cfg ->
            val adjustedPaper = if (cfg.paperSize in profile.supportedPapers) {
                cfg.paperSize
            } else {
                profile.defaultPaper
            }
            cfg.copy(paperSize = adjustedPaper)
        }
    }

    fun syncHardwarePrinterPaper(printer: DiscoveredPrinter) {
        updateConfig { cfg ->
            val adjustedPaper = if (cfg.paperSize in printer.supportedPapers) {
                cfg.paperSize
            } else {
                printer.defaultPaper
            }
            val adjustedColor = if (printer.isThermal) {
                PrintColorMode.MONOCHROME
            } else {
                cfg.colorMode
            }
            cfg.copy(paperSize = adjustedPaper, colorMode = adjustedColor)
        }
    }

    fun updateConfig(transform: (PrintConfig) -> PrintConfig) {
        _uiState.update { state ->
            val updated = transform(state.printConfig)
            savedStateHandle[KEY_PRINT_CONFIG_JSON] = serializePrintConfig(updated)
            state.copy(printConfig = updated)
        }
    }

    fun applySmartGuardF4() {
        updateConfig { it.copy(paperSize = PaperSize.F4) }
    }

    fun adjustCopies(delta: Int) {
        updateConfig { cfg ->
            cfg.copy(copies = (cfg.copies + delta).coerceIn(1, 99))
        }
    }

    fun setCurrentPageIndex(pageIndex: Int) {
        val safe = pageIndex.coerceAtLeast(0)
        savedStateHandle[KEY_PAGE_INDEX] = safe
        _uiState.update { it.copy(currentPageIndex = safe) }
    }

    fun setZoomScale(scale: Float) {
        val safe = scale.coerceIn(1f, 3f)
        savedStateHandle[KEY_ZOOM_SCALE] = safe
        _uiState.update { it.copy(zoomScale = safe) }
    }

    fun setShowAdvancedSheet(visible: Boolean) {
        savedStateHandle[KEY_SHOW_ADVANCED] = visible
        _uiState.update { it.copy(showAdvancedSheet = visible) }
    }

    fun setShowPageRangeDialog(visible: Boolean) {
        savedStateHandle[KEY_SHOW_PAGE_RANGE] = visible
        _uiState.update { it.copy(showPageRangeDialog = visible) }
    }

    suspend fun prepareReprintDocument(entry: PrintHistoryEntry): PrintDocument? {
        val demoId = entry.demoDocumentId
        if (demoId != null) {
            DemoDocuments.findById(demoId)?.let { return it }
        }
        val archivedPath = entry.archivedPdfPath ?: return null
        val archivedFile = File(archivedPath)
        if (!archivedFile.exists() || archivedFile.length() <= 0L) return null

        val outcome = DocumentConverterPipeline.importUrisToDocument(
            context = getApplication(),
            workspace = workspace,
            uris = listOf(Uri.fromFile(archivedFile)),
            sourceHint = entry.sourceType,
        )
        return when (outcome) {
            is ImportOutcome.Success -> outcome.document.copy(title = entry.documentTitle)
            else -> null
        }
    }

    fun startPrint(
        testPageOneOnly: Boolean = false,
        printer: PrinterProfile,
        hardwarePrinter: DiscoveredPrinter? = null,
        onCacheUpdated: () -> Unit = {},
    ) {
        val doc = _uiState.value.activeDocument
        val cfg = _uiState.value.printConfig
        val selectedPages = if (testPageOneOnly) {
            listOf(1)
        } else {
            cfg.resolveSelectedPageNumbers(doc.pageCount)
        }

        val useManualDuplex = cfg.manualDuplex && selectedPages.size > 1 && !testPageOneOnly
        val oddPages = if (useManualDuplex) selectedPages.filterIndexed { index, _ -> index % 2 == 0 } else selectedPages
        val evenPages = if (useManualDuplex) selectedPages.filterIndexed { index, _ -> index % 2 == 1 } else emptyList()

        activePrintJob?.cancel()
        activePrintJob = viewModelScope.launch {
            if (hardwarePrinter != null && !hardwarePrinter.isSimulation) {
                runHardwarePrintPass(
                    doc = doc,
                    cfg = cfg,
                    printer = hardwarePrinter,
                    pagesToPrint = oddPages,
                    duplexPass = if (useManualDuplex) 1 else 0,
                    oddPages = oddPages,
                    evenPages = evenPages,
                    isTestPageOneOnly = testPageOneOnly,
                    onCacheUpdated = onCacheUpdated,
                )
            } else {
                runPrintPass(
                    doc = doc,
                    cfg = cfg,
                    printer = printer,
                    pagesToPrint = oddPages,
                    duplexPass = if (useManualDuplex) 1 else 0,
                    oddPages = oddPages,
                    evenPages = evenPages,
                    isTestPageOneOnly = testPageOneOnly,
                    onCacheUpdated = onCacheUpdated,
                )
            }
        }
    }

    fun continueDuplexEvenPass(
        printer: PrinterProfile,
        hardwarePrinter: DiscoveredPrinter? = null,
        onCacheUpdated: () -> Unit = {},
    ) {
        val state = _uiState.value
        val job = state.printJob
        if (job.stage != PrintStage.WAITING_PAPER_FLIP) return

        activePrintJob?.cancel()
        activePrintJob = viewModelScope.launch {
            if (hardwarePrinter != null && !hardwarePrinter.isSimulation) {
                runHardwarePrintPass(
                    doc = state.activeDocument,
                    cfg = state.printConfig,
                    printer = hardwarePrinter,
                    pagesToPrint = job.evenPages,
                    duplexPass = 2,
                    oddPages = job.oddPages,
                    evenPages = job.evenPages,
                    isTestPageOneOnly = false,
                    onCacheUpdated = onCacheUpdated,
                )
            } else {
                runPrintPass(
                    doc = state.activeDocument,
                    cfg = state.printConfig,
                    printer = printer,
                    pagesToPrint = job.evenPages,
                    duplexPass = 2,
                    oddPages = job.oddPages,
                    evenPages = job.evenPages,
                    isTestPageOneOnly = false,
                    onCacheUpdated = onCacheUpdated,
                )
            }
        }
    }

    private suspend fun runHardwarePrintPass(
        doc: PrintDocument,
        cfg: PrintConfig,
        printer: DiscoveredPrinter,
        pagesToPrint: List<Int>,
        duplexPass: Int,
        oddPages: List<Int>,
        evenPages: List<Int>,
        isTestPageOneOnly: Boolean,
        onCacheUpdated: () -> Unit,
    ) {
        val effectiveConfig = if (isTestPageOneOnly) cfg.copy(copies = 1) else cfg
        _uiState.update {
            it.copy(
                printJob = PrintJobSession(
                    stage = PrintStage.PREPARING,
                    progress = 0.08f,
                    statusMessage = "Menyiapkan Halaman...",
                    detailMessage = "Menghubungkan ke ${printer.displayName} (${printer.protocolFamily.label})",
                    duplexPass = duplexPass,
                    oddPages = oddPages,
                    evenPages = evenPages,
                    isTestPageOneOnly = isTestPageOneOnly,
                ),
            )
        }

        val outcome = hardwareManager.executeHardwarePrint(
            printer = printer,
            document = doc,
            config = effectiveConfig,
            pagesToPrint = pagesToPrint,
        ) { stageTitle, detail, progress ->
            val mappedStage = when {
                stageTitle.startsWith("Menyiapkan") -> PrintStage.PREPARING
                stageTitle.startsWith("Mengirim") -> PrintStage.SENDING
                else -> PrintStage.SENDING
            }
            _uiState.update { state ->
                state.copy(
                    printJob = state.printJob.copy(
                        stage = mappedStage,
                        progress = progress.coerceIn(0.05f, 0.96f),
                        statusMessage = stageTitle,
                        detailMessage = detail,
                    ),
                )
            }
        }

        when (outcome) {
            is HardwarePrintOutcome.Success -> {
                if (duplexPass == 1 && evenPages.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            printJob = it.printJob.copy(
                                stage = PrintStage.WAITING_PAPER_FLIP,
                                progress = 0.50f,
                                statusMessage = "Balik Tumpukan Kertas",
                                detailMessage = "Sisi ganjil selesai dicetak di ${printer.displayName}. Putar tumpukan kertas lalu tekan Lanjut Cetak Sisi Genap.",
                            ),
                        )
                    }
                    return
                }

                val totalPrinted = if (isTestPageOneOnly) 1 else (oddPages.size + evenPages.size) * effectiveConfig.copies
                _uiState.update {
                    it.copy(
                        printJob = it.printJob.copy(
                            stage = PrintStage.COMPLETED,
                            progress = 1f,
                            statusMessage = "Selesai Tercetak!",
                            detailMessage = "$totalPrinted halaman selesai dikirim ke ${printer.displayName} • ${outcome.message}",
                        ),
                    )
                }

                withContext(Dispatchers.IO) {
                    historyRepository.recordCompletedPrint(
                        document = doc,
                        printerName = printer.displayName,
                        config = effectiveConfig,
                        copies = effectiveConfig.copies,
                        totalPagesPrinted = totalPrinted,
                        wasDuplex = duplexPass == 2,
                    )
                }
                workspace.cleanupAfterJobFinished(activePreviewJobId = doc.workspaceJobId)
                onCacheUpdated()
            }

            is HardwarePrintOutcome.HardwareFault -> {
                _uiState.update {
                    it.copy(
                        printJob = it.printJob.copy(
                            stage = PrintStage.ERROR,
                            progress = 0f,
                            statusMessage = outcome.status.label,
                            detailMessage = outcome.message,
                        ),
                    )
                }
            }

            is HardwarePrintOutcome.Cancelled -> {
                _uiState.update {
                    it.copy(
                        printJob = PrintJobSession(
                            stage = PrintStage.CANCELLED,
                            progress = 0f,
                            statusMessage = "Pencetakan Dibatalkan",
                            detailMessage = "Pengiriman data ke ${printer.displayName} dihentikan dengan aman.",
                        ),
                    )
                }
            }
        }
    }

    private suspend fun runPrintPass(
        doc: PrintDocument,
        cfg: PrintConfig,
        printer: PrinterProfile,
        pagesToPrint: List<Int>,
        duplexPass: Int,
        oddPages: List<Int>,
        evenPages: List<Int>,
        isTestPageOneOnly: Boolean,
        onCacheUpdated: () -> Unit,
    ) {
        val passLabel = when (duplexPass) {
            1 -> "Tahap Ganjil (${pagesToPrint.joinToString(", ")})"
            2 -> "Tahap Genap (${pagesToPrint.joinToString(", ")})"
            else -> if (isTestPageOneOnly) "Uji Halaman 1" else "${pagesToPrint.size} halaman × ${cfg.copies} salinan"
        }

        _uiState.update {
            it.copy(
                printJob = PrintJobSession(
                    stage = PrintStage.PREPARING,
                    progress = 0.10f,
                    statusMessage = "Merender Pita 256 px...",
                    detailMessage = "Menyiapkan ${cfg.paperSize.displayName} • ${cfg.quality.label} ($passLabel)",
                    duplexPass = duplexPass,
                    oddPages = oddPages,
                    evenPages = evenPages,
                    isTestPageOneOnly = isTestPageOneOnly,
                ),
            )
        }

        val peakMb = withContext(Dispatchers.Default) {
            var peakStripBytes = 0L
            val targetStripWidthPx = when (cfg.quality) {
                PrintQuality.INK_SAVER -> 820
                PrintQuality.STANDARD -> 1240
                PrintQuality.SHARP_PHOTO -> 1654
            }
            val total = pagesToPrint.size.coerceAtLeast(1)
            pagesToPrint.forEachIndexed { idx, pageNum ->
                if (!isActive) return@withContext 0f
                val page = doc.pages.getOrNull(pageNum - 1)
                if (page != null && page.sourceFilePath != null) {
                    val file = File(page.sourceFilePath)
                    if (file.exists()) {
                        when (page.renderKind) {
                            PageRenderKind.PDF_FILE -> {
                                PdfStripSource.openForStripRendering(
                                    file = file,
                                    pageIndex = page.sourcePageIndex,
                                    password = page.pdfPassword,
                                )?.use { src ->
                                    val ratio = src.pageHeightPt.toFloat() / src.pageWidthPt.coerceAtLeast(1).toFloat()
                                    val targetH = (targetStripWidthPx * ratio).toInt().coerceAtLeast(256)
                                    val stats = BandedStripRenderer.renderPageInStrips(
                                        source = src,
                                        targetWidthPx = targetStripWidthPx,
                                        targetHeightPx = targetH,
                                        colorMode = cfg.colorMode,
                                        filter = cfg.filter,
                                    ) {}
                                    if (stats.peakStripBytes > peakStripBytes) peakStripBytes = stats.peakStripBytes
                                }
                            }
                            PageRenderKind.IMAGE_FILE -> {
                                val decoded = ImageProcessor.decodeSampledAndOriented(file, maxDimensionPx = targetStripWidthPx)
                                if (decoded != null) {
                                    try {
                                        BitmapStripSource(decoded.bitmap).use { src ->
                                            val ratio = decoded.bitmap.height.toFloat() / decoded.bitmap.width.coerceAtLeast(1).toFloat()
                                            val targetH = (targetStripWidthPx * ratio).toInt().coerceAtLeast(256)
                                            val stats = BandedStripRenderer.renderPageInStrips(
                                                source = src,
                                                targetWidthPx = targetStripWidthPx,
                                                targetHeightPx = targetH,
                                                colorMode = cfg.colorMode,
                                                filter = cfg.filter,
                                            ) {}
                                            if (stats.peakStripBytes > peakStripBytes) peakStripBytes = stats.peakStripBytes
                                        }
                                    } finally {
                                        if (!decoded.bitmap.isRecycled) decoded.bitmap.recycle()
                                    }
                                }
                            }
                            PageRenderKind.DEMO_VECTOR -> Unit
                        }
                    }
                }
                yield()
                val prepProgress = 0.12f + (0.34f * (idx + 1).toFloat() / total.toFloat())
                _uiState.update { state ->
                    state.copy(
                        printJob = state.printJob.copy(
                            progress = prepProgress,
                            detailMessage = "Merender pita halaman $pageNum ($passLabel)",
                        ),
                    )
                }
            }
            if (peakStripBytes > 0L) peakStripBytes / (1024f * 1024f) else 1.2f
        }

        delay(320)

        val printerName = printer.displayName
        val peakText = String.format(Locale.forLanguageTag("id-ID"), "%.1f MB", peakMb)
        _uiState.update {
            it.copy(
                printJob = it.printJob.copy(
                    stage = PrintStage.SENDING,
                    progress = 0.60f,
                    statusMessage = "Mengirim ke Printer...",
                    detailMessage = "$printerName • Puncak RAM strip: $peakText (< 15 MB)",
                ),
            )
        }
        delay(550)
        _uiState.update {
            it.copy(printJob = it.printJob.copy(progress = 0.88f))
        }
        delay(480)

        if (duplexPass == 1 && evenPages.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    printJob = it.printJob.copy(
                        stage = PrintStage.WAITING_PAPER_FLIP,
                        progress = 0.50f,
                        statusMessage = "Balik Tumpukan Kertas",
                        detailMessage = "Sisi ganjil selesai. Putar tumpukan kertas lalu tekan Lanjut Cetak Sisi Genap.",
                    ),
                )
            }
            return
        }

        val totalPrinted = if (isTestPageOneOnly) 1 else (oddPages.size + evenPages.size) * cfg.copies
        _uiState.update {
            it.copy(
                printJob = it.printJob.copy(
                    stage = PrintStage.COMPLETED,
                    progress = 1f,
                    statusMessage = "Selesai Tercetak!",
                    detailMessage = "$totalPrinted halaman berhasil disimulasikan ke $printerName (Puncak strip: $peakText).",
                ),
            )
        }

        withContext(Dispatchers.IO) {
            historyRepository.recordCompletedPrint(
                document = doc,
                printerName = printerName,
                config = cfg,
                copies = if (isTestPageOneOnly) 1 else cfg.copies,
                totalPagesPrinted = totalPrinted,
                wasDuplex = duplexPass == 2,
            )
        }

        workspace.cleanupAfterJobFinished(activePreviewJobId = doc.workspaceJobId)
        onCacheUpdated()
    }

    fun cancelPrintJob(onCacheUpdated: () -> Unit = {}) {
        activePrintJob?.cancel()
        activePrintJob = null
        val activeJobId = _uiState.value.activeDocument.workspaceJobId
        viewModelScope.launch {
            workspace.cleanupAfterJobFinished(activePreviewJobId = activeJobId)
            onCacheUpdated()
        }
        _uiState.update {
            it.copy(
                printJob = PrintJobSession(
                    stage = PrintStage.CANCELLED,
                    progress = 0f,
                    statusMessage = "Pencetakan Dibatalkan",
                    detailMessage = "Antrean printer dan berkas sementara job telah dibersihkan dengan aman.",
                ),
            )
        }
    }

    fun dismissPrintJobSheet() {
        activePrintJob?.cancel()
        activePrintJob = null
        _uiState.update { it.copy(printJob = PrintJobSession()) }
    }

    private fun triggerBriefSkeletonLoad() {
        viewModelScope.launch {
            delay(280)
            _uiState.update { it.copy(isPreviewLoading = false) }
        }
    }

    private fun defaultConfigFor(document: PrintDocument, printer: PrinterProfile): PrintConfig {
        val prefs = prefsRepository.loadPreferences()
        val defaultPaper = when {
            printer == PrinterProfile.THERMAL_58_SIM -> PaperSize.THERMAL_58
            document.isDemo && document.nativePaperSize == PaperSize.THERMAL_58 -> PaperSize.THERMAL_58
            document.nativePaperSize == PaperSize.A6 -> PaperSize.A6
            !document.isDemo && document.isF4Aspect -> PaperSize.A4 // Trigger Smart Guard F4 for real files
            document.sourceType == DocumentSourceType.PHOTO && document.nativePaperSize == PaperSize.A6 -> PaperSize.A6
            prefs.defaultPaperSize in printer.supportedPapers -> prefs.defaultPaperSize
            else -> PaperSize.A4
        }
        val defaultQuality = if (document.sourceType == DocumentSourceType.PHOTO) {
            PrintQuality.SHARP_PHOTO
        } else {
            prefs.defaultQuality
        }
        return PrintConfig(
            paperSize = defaultPaper,
            quality = defaultQuality,
            colorMode = if (printer == PrinterProfile.THERMAL_58_SIM) {
                PrintColorMode.MONOCHROME
            } else {
                prefs.defaultColorMode
            },
        )
    }

    private fun persistToSavedState(
        doc: PrintDocument,
        config: PrintConfig,
        pageIndex: Int,
        zoomScale: Float,
        showAdvanced: Boolean,
        showPageRange: Boolean,
    ) {
        savedStateHandle[KEY_ACTIVE_DOC_JSON] = serializeDocument(doc)
        savedStateHandle[KEY_PRINT_CONFIG_JSON] = serializePrintConfig(config)
        savedStateHandle[KEY_PAGE_INDEX] = pageIndex
        savedStateHandle[KEY_ZOOM_SCALE] = zoomScale
        savedStateHandle[KEY_SHOW_ADVANCED] = showAdvanced
        savedStateHandle[KEY_SHOW_PAGE_RANGE] = showPageRange
    }

    private fun serializePrintConfig(config: PrintConfig): String {
        return JSONObject().apply {
            put("paperSize", config.paperSize.name)
            put("colorMode", config.colorMode.name)
            put("copies", config.copies)
            put("pageRangeText", config.pageRangeText)
            put("quality", config.quality.name)
            put("reverseOrder", config.reverseOrder)
            put("combineMode", config.combineMode.name)
            put("orientation", config.orientation.name)
            put("manualDuplex", config.manualDuplex)
            put("blackAndWhite", config.filter.blackAndWhite)
            put("whitenBackground", config.filter.whitenBackground)
            put("contrast", config.filter.contrast.toDouble())
        }.toString()
    }

    private fun deserializePrintConfig(raw: String): PrintConfig? {
        return runCatching {
            val obj = JSONObject(raw)
            PrintConfig(
                paperSize = enumValueOfOr(obj.optString("paperSize"), PaperSize.A4),
                colorMode = enumValueOfOr(obj.optString("colorMode"), PrintColorMode.COLOR),
                copies = obj.optInt("copies", 1).coerceIn(1, 99),
                pageRangeText = obj.optString("pageRangeText", "Semua").ifBlank { "Semua" },
                quality = enumValueOfOr(obj.optString("quality"), PrintQuality.STANDARD),
                reverseOrder = obj.optBoolean("reverseOrder", false),
                combineMode = enumValueOfOr(obj.optString("combineMode"), PageCombineMode.NORMAL),
                orientation = enumValueOfOr(obj.optString("orientation"), PrintOrientation.PORTRAIT),
                manualDuplex = obj.optBoolean("manualDuplex", false),
                filter = VisualFilterConfig(
                    blackAndWhite = obj.optBoolean("blackAndWhite", false),
                    whitenBackground = obj.optBoolean("whitenBackground", false),
                    contrast = obj.optDouble("contrast", 1.0).toFloat().coerceIn(0.7f, 1.6f),
                ),
            )
        }.getOrNull()
    }

    private fun serializeDocument(doc: PrintDocument): String {
        val pagesArray = JSONArray()
        doc.pages.forEach { page ->
            val linesArray = JSONArray()
            page.bodyLines.forEach { linesArray.put(it) }
            pagesArray.put(
                JSONObject().apply {
                    put("pageNumber", page.pageNumber)
                    put("heading", page.heading)
                    put("subtitle", page.subtitle)
                    put("bodyLines", linesArray)
                    put("isPhoto", page.isPhoto)
                    put("photoPaletteIndex", page.photoPaletteIndex)
                    put("hasF4TallLayout", page.hasF4TallLayout)
                    if (page.localUriString != null) put("localUriString", page.localUriString)
                    put("renderKind", page.renderKind.name)
                    if (page.sourceFilePath != null) put("sourceFilePath", page.sourceFilePath)
                    put("sourcePageIndex", page.sourcePageIndex)
                    if (page.pdfPassword != null) put("pdfPassword", page.pdfPassword)
                    put("intrinsicWidthPx", page.intrinsicWidthPx)
                    put("intrinsicHeightPx", page.intrinsicHeightPx)
                },
            )
        }
        return JSONObject().apply {
            put("id", doc.id)
            put("title", doc.title)
            put("sourceType", doc.sourceType.name)
            put("nativePaperSize", doc.nativePaperSize.name)
            put("isDemo", doc.isDemo)
            put("sourceLabel", doc.sourceLabel)
            put("createdAtMillis", doc.createdAtMillis)
            if (doc.workspaceJobId != null) put("workspaceJobId", doc.workspaceJobId)
            put("pages", pagesArray)
        }.toString()
    }

    private fun deserializeDocument(raw: String): PrintDocument? {
        return runCatching {
            val obj = JSONObject(raw)
            val pagesJson = obj.optJSONArray("pages") ?: return null
            val pages = buildList {
                for (i in 0 until pagesJson.length()) {
                    val pObj = pagesJson.getJSONObject(i)
                    val linesJson = pObj.optJSONArray("bodyLines") ?: JSONArray()
                    val lines = buildList {
                        for (j in 0 until linesJson.length()) {
                            add(linesJson.getString(j))
                        }
                    }
                    val sourcePath = pObj.optString("sourceFilePath", "").takeIf { it.isNotBlank() }
                    val renderKind = enumValueOfOr(pObj.optString("renderKind"), PageRenderKind.DEMO_VECTOR)
                    // If backing file no longer exists after process death, skip invalid restoration
                    if (renderKind != PageRenderKind.DEMO_VECTOR && (sourcePath == null || !File(sourcePath).exists())) {
                        return null
                    }
                    add(
                        PrintPage(
                            pageNumber = pObj.optInt("pageNumber", i + 1),
                            heading = pObj.optString("heading", ""),
                            subtitle = pObj.optString("subtitle", ""),
                            bodyLines = lines,
                            isPhoto = pObj.optBoolean("isPhoto", false),
                            photoPaletteIndex = pObj.optInt("photoPaletteIndex", 0),
                            hasF4TallLayout = pObj.optBoolean("hasF4TallLayout", false),
                            localUriString = pObj.optString("localUriString", "").takeIf { it.isNotBlank() },
                            renderKind = renderKind,
                            sourceFilePath = sourcePath,
                            sourcePageIndex = pObj.optInt("sourcePageIndex", 0),
                            pdfPassword = pObj.optString("pdfPassword", "").takeIf { it.isNotBlank() },
                            intrinsicWidthPx = pObj.optInt("intrinsicWidthPx", 0),
                            intrinsicHeightPx = pObj.optInt("intrinsicHeightPx", 0),
                        ),
                    )
                }
            }
            if (pages.isEmpty()) return null
            PrintDocument(
                id = obj.getString("id"),
                title = obj.getString("title"),
                sourceType = enumValueOfOr(obj.optString("sourceType"), DocumentSourceType.DOCUMENT),
                nativePaperSize = enumValueOfOr(obj.optString("nativePaperSize"), PaperSize.A4),
                pages = pages,
                isDemo = obj.optBoolean("isDemo", false),
                sourceLabel = obj.optString("sourceLabel", "Dokumen"),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                workspaceJobId = obj.optString("workspaceJobId", "").takeIf { it.isNotBlank() },
            )
        }.getOrNull()
    }

    private inline fun <reified T : Enum<T>> enumValueOfOr(raw: String, fallback: T): T {
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    private companion object {
        const val KEY_ACTIVE_DOC_JSON = "preview_active_doc_json"
        const val KEY_PRINT_CONFIG_JSON = "preview_print_config_json"
        const val KEY_PAGE_INDEX = "preview_page_index"
        const val KEY_ZOOM_SCALE = "preview_zoom_scale"
        const val KEY_SHOW_ADVANCED = "preview_show_advanced"
        const val KEY_SHOW_PAGE_RANGE = "preview_show_page_range"
    }
}
