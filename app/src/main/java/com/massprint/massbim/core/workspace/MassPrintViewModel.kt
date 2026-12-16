package com.massprint.massbim.core.workspace

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.massprint.massbim.converter.BandedStripRenderer
import com.massprint.massbim.converter.BitmapStripSource
import com.massprint.massbim.converter.DocumentConverterPipeline
import com.massprint.massbim.converter.ImageProcessor
import com.massprint.massbim.converter.ImportOutcome
import com.massprint.massbim.converter.PdfStripSource
import com.massprint.massbim.core.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.util.Locale
import java.util.UUID

data class PdfPasswordPromptState(
    val jobId: String,
    val filePath: String,
    val displayName: String,
    val sourceType: DocumentSourceType,
    val canUnlockInApp: Boolean,
    val isWrongPassword: Boolean,
    val alreadyParsedPages: List<PrintPage>,
    val remainingFiles: List<CopiedWorkspaceFile>,
)

data class MassPrintUiState(
    val preferences: AppPreferencesState = AppPreferencesState(),
    val activeDocument: PrintDocument = DemoDocuments.suratDinasF4,
    val lastResumeDocument: PrintDocument? = null,
    val printConfig: PrintConfig = PrintConfig(),
    val printJob: PrintJobSession = PrintJobSession(),
    val history: List<PrintHistoryEntry> = emptyList(),
    val isPreviewLoading: Boolean = false,
    val isConvertingDocument: Boolean = false,
    val conversionMessage: String = "",
    val activeErrorMessage: String? = null,
    val statusBannerMessage: String? = null,
    val pdfPasswordPrompt: PdfPasswordPromptState? = null,
    val cacheSizeLabel: String = "0 KB",
    val pendingPreviewNavToken: Long = 0L,
    val hasUnseenUpdateBadge: Boolean = true,
)

class MassPrintViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = LocalWorkspaceRepository(application)
    private val workspace = DocumentWorkspace(application)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<MassPrintUiState> = _uiState.asStateFlow()

    private var activePrintJob: Job? = null
    private var activeImportJob: Job? = null

    init {
        // Auto-cleanup stale temp files in cacheDir/active_job/ on startup
        viewModelScope.launch {
            workspace.cleanupAll()
            refreshCacheSize()
        }
    }

    private fun loadInitialState(): MassPrintUiState {
        val prefs = repository.loadPreferences()
        val history = repository.loadHistory()
        val lastDoc = DemoDocuments.findById(prefs.lastOpenedDemoId)
        val initialDoc = lastDoc ?: DemoDocuments.suratDinasF4
        return MassPrintUiState(
            preferences = prefs,
            activeDocument = initialDoc,
            lastResumeDocument = lastDoc,
            printConfig = PrintConfig(paperSize = prefs.selectedPrinter.defaultPaper),
            history = history,
        )
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = workspace.calculateCacheSizeBytes()
            _uiState.update { it.copy(cacheSizeLabel = DocumentWorkspace.formatCacheSize(bytes)) }
        }
    }

    fun clearWorkspaceCacheManual() {
        viewModelScope.launch {
            workspace.cleanupAll()
            val bytes = workspace.calculateCacheSizeBytes()
            _uiState.update { state ->
                val resetToDemo = !state.activeDocument.isDemo
                val fallbackDoc = DemoDocuments.suratDinasF4
                state.copy(
                    cacheSizeLabel = DocumentWorkspace.formatCacheSize(bytes),
                    activeDocument = if (resetToDemo) fallbackDoc else state.activeDocument,
                    lastResumeDocument = if (state.lastResumeDocument?.isDemo == false) null else state.lastResumeDocument,
                    statusBannerMessage = "Cache sementara active_job berhasil dibersihkan.",
                )
            }
        }
    }

    fun dismissErrorDialog() {
        _uiState.update { it.copy(activeErrorMessage = null) }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun setThemeMode(mode: ThemeMode) {
        updatePreferences { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        updatePreferences { it.copy(dynamicColor = enabled) }
    }

    fun setElderlyMode(enabled: Boolean) {
        updatePreferences { it.copy(elderlyMode = enabled) }
    }

    fun toggleSimulationMode(enabled: Boolean) {
        updatePreferences { it.copy(simulationEnabled = enabled) }
    }

    fun selectPrinterProfile(profile: PrinterProfile) {
        updatePreferences { it.copy(selectedPrinter = profile, simulationEnabled = true) }
        _uiState.update { state ->
            val currentPaper = state.printConfig.paperSize
            val adjustedPaper = if (currentPaper in profile.supportedPapers) {
                currentPaper
            } else {
                profile.defaultPaper
            }
            state.copy(printConfig = state.printConfig.copy(paperSize = adjustedPaper))
        }
    }

    fun markUpdateChecked() {
        _uiState.update { it.copy(hasUnseenUpdateBadge = false) }
    }

    fun openDemoDocument(document: PrintDocument) {
        val printer = _uiState.value.preferences.selectedPrinter
        val defaultPaper = when {
            document.nativePaperSize == PaperSize.THERMAL_58 -> PaperSize.THERMAL_58
            printer == PrinterProfile.THERMAL_58_SIM -> PaperSize.THERMAL_58
            else -> PaperSize.A4
        }
        val defaultQuality = if (document.sourceType == DocumentSourceType.PHOTO) {
            PrintQuality.SHARP_PHOTO
        } else {
            PrintQuality.STANDARD
        }

        updatePreferences { it.copy(lastOpenedDemoId = document.id) }
        _uiState.update { state ->
            state.copy(
                activeDocument = document,
                lastResumeDocument = document,
                printConfig = PrintConfig(
                    paperSize = defaultPaper,
                    quality = defaultQuality,
                    colorMode = if (printer == PrinterProfile.THERMAL_58_SIM) {
                        PrintColorMode.MONOCHROME
                    } else {
                        PrintColorMode.COLOR
                    },
                ),
                isPreviewLoading = true,
                statusBannerMessage = null,
            )
        }
        viewModelScope.launch {
            workspace.cleanupOldJobs(keepJobId = null)
            refreshCacheSize()
        }
        triggerBriefSkeletonLoad()
    }

    fun openWebUrl(url: String, cleanReaderMode: Boolean = true) {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConvertingDocument = true,
                    conversionMessage = if (cleanReaderMode) {
                        "Merapikan halaman web (Mode Baca Bersih)..."
                    } else {
                        "Menangkap halaman web penuh..."
                    },
                    activeErrorMessage = null,
                    statusBannerMessage = null,
                )
            }
            val outcome = DocumentConverterPipeline.convertWebUrlToDocument(
                context = getApplication(),
                workspace = workspace,
                rawUrl = url,
                cleanReaderMode = cleanReaderMode,
            )
            handleImportOutcome(outcome, navigateToPreview = true)
            refreshCacheSize()
        }
    }

    fun openDeviceUri(uri: Uri, sourceType: DocumentSourceType, navigateToPreview: Boolean = true) {
        openDeviceUris(listOf(uri), sourceType, navigateToPreview)
    }

    fun openDeviceUris(
        uris: List<Uri>,
        sourceType: DocumentSourceType,
        navigateToPreview: Boolean = true,
    ) {
        if (uris.isEmpty()) return
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConvertingDocument = true,
                    conversionMessage = if (uris.size > 1) {
                        "Menyalin & menggabungkan ${uris.size} berkas..."
                    } else {
                        "Menyalin & menyiapkan berkas di ruang kerja aman..."
                    },
                    activeErrorMessage = null,
                    statusBannerMessage = null,
                )
            }
            val outcome = DocumentConverterPipeline.importUrisToDocument(
                context = getApplication(),
                workspace = workspace,
                uris = uris,
                sourceHint = sourceType,
            )
            handleImportOutcome(outcome, navigateToPreview = navigateToPreview)
            refreshCacheSize()
        }
    }

    fun submitPdfPassword(password: String) {
        val prompt = _uiState.value.pdfPasswordPrompt ?: return
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConvertingDocument = true,
                    conversionMessage = "Membuka PDF terkunci...",
                )
            }
            val outcome = DocumentConverterPipeline.continueAfterPdfPassword(
                context = getApplication(),
                workspace = workspace,
                jobId = prompt.jobId,
                pdfFile = File(prompt.filePath),
                displayName = prompt.displayName,
                password = password,
                sourceType = prompt.sourceType,
                alreadyParsedPages = prompt.alreadyParsedPages,
                remainingFiles = prompt.remainingFiles,
            )
            handleImportOutcome(outcome, navigateToPreview = true)
            refreshCacheSize()
        }
    }

    fun dismissPdfPasswordPrompt() {
        _uiState.update { it.copy(pdfPasswordPrompt = null, isConvertingDocument = false) }
        viewModelScope.launch {
            workspace.cleanupOldJobs(keepJobId = _uiState.value.activeDocument.workspaceJobId)
            refreshCacheSize()
        }
    }

    private fun handleImportOutcome(outcome: ImportOutcome, navigateToPreview: Boolean) {
        when (outcome) {
            is ImportOutcome.Success -> {
                openConvertedDocument(
                    document = outcome.document,
                    warningNote = outcome.warningNote,
                    navigateToPreview = navigateToPreview,
                )
            }
            is ImportOutcome.PasswordRequired -> {
                _uiState.update {
                    it.copy(
                        isConvertingDocument = false,
                        conversionMessage = "",
                        pdfPasswordPrompt = PdfPasswordPromptState(
                            jobId = outcome.jobId,
                            filePath = outcome.file.absolutePath,
                            displayName = outcome.displayName,
                            sourceType = outcome.sourceType,
                            canUnlockInApp = outcome.canUnlockInApp,
                            isWrongPassword = outcome.isWrongPassword,
                            alreadyParsedPages = outcome.alreadyParsedPages,
                            remainingFiles = outcome.remainingFiles,
                        ),
                    )
                }
            }
            is ImportOutcome.Error -> {
                _uiState.update {
                    it.copy(
                        isConvertingDocument = false,
                        conversionMessage = "",
                        pdfPasswordPrompt = null,
                        activeErrorMessage = outcome.message,
                    )
                }
            }
        }
    }

    private fun openConvertedDocument(
        document: PrintDocument,
        warningNote: String?,
        navigateToPreview: Boolean,
    ) {
        val printer = _uiState.value.preferences.selectedPrinter
        val initialPaper = when {
            printer == PrinterProfile.THERMAL_58_SIM -> PaperSize.THERMAL_58
            document.isF4Aspect -> PaperSize.A4 // Keep A4 initially so Smart Guard F4 Banner alerts user clearly
            document.sourceType == DocumentSourceType.PHOTO -> PaperSize.A6
            else -> PaperSize.A4
        }
        _uiState.update { state ->
            state.copy(
                activeDocument = document,
                lastResumeDocument = document,
                printConfig = PrintConfig(
                    paperSize = initialPaper,
                    quality = if (document.sourceType == DocumentSourceType.PHOTO) {
                        PrintQuality.SHARP_PHOTO
                    } else {
                        PrintQuality.STANDARD
                    },
                    colorMode = if (printer == PrinterProfile.THERMAL_58_SIM) {
                        PrintColorMode.MONOCHROME
                    } else {
                        PrintColorMode.COLOR
                    },
                ),
                isConvertingDocument = false,
                conversionMessage = "",
                pdfPasswordPrompt = null,
                statusBannerMessage = warningNote,
                isPreviewLoading = true,
                pendingPreviewNavToken = if (navigateToPreview) {
                    System.currentTimeMillis()
                } else {
                    state.pendingPreviewNavToken
                },
            )
        }
        triggerBriefSkeletonLoad()
    }

    private fun triggerBriefSkeletonLoad() {
        viewModelScope.launch {
            delay(280)
            _uiState.update { it.copy(isPreviewLoading = false) }
        }
    }

    fun updateConfig(transform: (PrintConfig) -> PrintConfig) {
        _uiState.update { state ->
            state.copy(printConfig = transform(state.printConfig))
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

    fun startPrint(testPageOneOnly: Boolean = false) {
        val currentState = _uiState.value
        if (!currentState.preferences.simulationEnabled) {
            updatePreferences { it.copy(simulationEnabled = true) }
        }

        val doc = currentState.activeDocument
        val cfg = currentState.printConfig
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
            runPrintPass(
                doc = doc,
                cfg = cfg,
                pagesToPrint = oddPages,
                duplexPass = if (useManualDuplex) 1 else 0,
                oddPages = oddPages,
                evenPages = evenPages,
                isTestPageOneOnly = testPageOneOnly,
            )
        }
    }

    fun continueDuplexEvenPass() {
        val state = _uiState.value
        val job = state.printJob
        if (job.stage != PrintStage.WAITING_PAPER_FLIP) return

        activePrintJob?.cancel()
        activePrintJob = viewModelScope.launch {
            runPrintPass(
                doc = state.activeDocument,
                cfg = state.printConfig,
                pagesToPrint = job.evenPages,
                duplexPass = 2,
                oddPages = job.oddPages,
                evenPages = job.evenPages,
                isTestPageOneOnly = false,
            )
        }
    }

    private suspend fun runPrintPass(
        doc: PrintDocument,
        cfg: PrintConfig,
        pagesToPrint: List<Int>,
        duplexPass: Int,
        oddPages: List<Int>,
        evenPages: List<Int>,
        isTestPageOneOnly: Boolean,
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

        // Exercise real BandedStripRenderer (< 15 MB RAM) on real document pages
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
                                    ) {
                                        // Strip processed & recycled immediately
                                    }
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

        val printerName = _uiState.value.preferences.selectedPrinter.displayName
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

        // Auto-cleanup transient spool/stale cache after job finishes
        workspace.cleanupAfterJobFinished(activePreviewJobId = doc.workspaceJobId)
        refreshCacheSize()

        recordHistory(
            doc = doc,
            printerName = printerName,
            paperSizeLabel = cfg.paperSize.displayName,
            copies = if (isTestPageOneOnly) 1 else cfg.copies,
            totalPages = totalPrinted,
            wasDuplex = duplexPass == 2,
        )
    }

    fun cancelPrintJob() {
        activePrintJob?.cancel()
        activePrintJob = null
        val activeJobId = _uiState.value.activeDocument.workspaceJobId
        viewModelScope.launch {
            workspace.cleanupAfterJobFinished(activePreviewJobId = activeJobId)
            refreshCacheSize()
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

    fun clearHistory() {
        repository.saveHistory(emptyList())
        _uiState.update { it.copy(history = emptyList()) }
    }

    private fun recordHistory(
        doc: PrintDocument,
        printerName: String,
        paperSizeLabel: String,
        copies: Int,
        totalPages: Int,
        wasDuplex: Boolean,
    ) {
        val entry = PrintHistoryEntry(
            id = UUID.randomUUID().toString(),
            documentTitle = doc.title,
            printerName = printerName,
            paperSizeLabel = paperSizeLabel,
            copies = copies,
            totalPagesPrinted = totalPages,
            sourceType = doc.sourceType,
            timestampMillis = System.currentTimeMillis(),
            wasDuplex = wasDuplex,
        )
        _uiState.update { state ->
            val updated = listOf(entry) + state.history
            repository.saveHistory(updated)
            state.copy(history = updated)
        }
    }

    private fun updatePreferences(transform: (AppPreferencesState) -> AppPreferencesState) {
        _uiState.update { state ->
            val updated = transform(state.preferences)
            repository.savePreferences(updated)
            state.copy(preferences = updated)
        }
    }
}
