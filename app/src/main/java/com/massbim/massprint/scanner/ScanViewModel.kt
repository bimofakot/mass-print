package com.massbim.massprint.scanner

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.massbim.massprint.converter.ImageProcessor
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.core.workspace.AppServices
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.scanner.escl.DiscoveredEsclScanner
import com.massbim.massprint.scanner.escl.EsclColorMode
import com.massbim.massprint.scanner.escl.EsclDiscoveryState
import com.massbim.massprint.scanner.escl.EsclInputSource
import com.massbim.massprint.scanner.escl.EsclScanProgress
import com.massbim.massprint.scanner.escl.EsclScanSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

enum class ScanWorkflowStage {
    CAPTURE,
    CROP_EDIT,
    REVIEW_PAGES,
}

enum class ScanInputTab(val label: String) {
    CAMERA("Kamera HP"),
    HARDWARE_ESCL("Scanner eSCL"),
}

data class PendingScanEdit(
    val rawFilePath: String,
    val autoDetectedQuad: DetectedQuad,
    val quad: DetectedQuad,
    val rotationQuarterTurns: Int = 0,
    val filterMode: ScanFilterMode = ScanFilterMode.BRIGHT_COLOR,
    val rawWidthPx: Int = 1,
    val rawHeightPx: Int = 1,
    val rawPreviewBitmap: Bitmap? = null,
    val filteredPreviewBitmap: Bitmap? = null,
    val editingPageId: String? = null,
)

data class ScanUiState(
    val stage: ScanWorkflowStage = ScanWorkflowStage.CAPTURE,
    val inputTab: ScanInputTab = ScanInputTab.CAMERA,
    val torchEnabled: Boolean = false,
    val liveDetectedQuad: DetectedQuad? = null,
    val pendingEdit: PendingScanEdit? = null,
    val scannedPages: List<ScannedPageItem> = emptyList(),
    val targetPaperSize: PaperSize = PaperSize.A4,
    val hardwareDiscovery: EsclDiscoveryState = EsclDiscoveryState(),
    val hardwareSettings: EsclScanSettings = EsclScanSettings(),
    val isHardwareScanning: Boolean = false,
    val hardwareProgress: EsclScanProgress? = null,
    val isBusy: Boolean = false,
    val busyMessage: String = "",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

class ScanViewModel(application: Application) : AndroidViewModel(application) {
    private val workspace = AppServices.workspace(application)
    private val esclManager = AppServices.esclScannerManager(application)
    private var scanSessionJobId: String = workspace.newJobId()

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private val isAnalyzingFrame = AtomicBoolean(false)
    private var lastAnalysisMillis: Long = 0L
    private var previewRenderJob: Job? = null
    private var hardwareScanJob: Job? = null

    init {
        workspace.protectJob(scanSessionJobId)
        viewModelScope.launch {
            esclManager.discoveryState.collect { discovery ->
                _uiState.update { state ->
                    val syncedSettings = reconcileSettingsWithCapabilities(
                        current = state.hardwareSettings.copy(paperSize = state.targetPaperSize),
                        scanner = discovery.selectedScanner,
                    )
                    state.copy(
                        hardwareDiscovery = discovery,
                        hardwareSettings = syncedSettings,
                    )
                }
            }
        }
    }

    fun createCaptureTempFile(): File {
        workspace.protectJob(scanSessionJobId)
        return workspace.createWorkingFile(
            jobId = scanSessionJobId,
            fileName = "raw_scan_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.jpg",
        )
    }

    fun toggleTorch() {
        _uiState.update { it.copy(torchEnabled = !it.torchEnabled) }
    }

    fun setTorch(enabled: Boolean) {
        _uiState.update { it.copy(torchEnabled = enabled) }
    }

    fun onLiveFrameLuma(
        luma: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ) {
        if (_uiState.value.stage != ScanWorkflowStage.CAPTURE) return
        val now = System.currentTimeMillis()
        if (now - lastAnalysisMillis < 180L) return
        if (!isAnalyzingFrame.compareAndSet(false, true)) return
        lastAnalysisMillis = now

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val detectedRaw = ScanDocumentAlgorithms.detectPaperQuadFromLuma(luma, width, height)
                val rotated = if (detectedRaw.autoDetected) {
                    detectedRaw.rotatedClockwiseDegrees(rotationDegrees)
                } else {
                    null
                }
                _uiState.update { state ->
                    if (state.stage == ScanWorkflowStage.CAPTURE) {
                        state.copy(liveDetectedQuad = rotated)
                    } else {
                        state
                    }
                }
            } finally {
                isAnalyzingFrame.set(false)
            }
        }
    }

    fun onCameraPhotoCaptured(rawFile: File) {
        openRawFileForEditing(rawFile = rawFile, initialQuad = _uiState.value.liveDetectedQuad)
    }

    fun onGalleryUriSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Memuat foto dokumen untuk dipindai...",
                    errorMessage = null,
                )
            }
            val outcome = runCatching {
                workspace.protectJob(scanSessionJobId)
                val copied = workspace.copyUriToActiveJob(uri, jobId = scanSessionJobId)
                copied.file
            }
            outcome.onSuccess { file ->
                openRawFileForEditing(rawFile = file, initialQuad = null)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        errorMessage = err.message ?: "Gagal membuka foto dari galeri.",
                    )
                }
            }
        }
    }

    private data class LoadedScanSource(
        val file: File,
        val previewBitmap: Bitmap,
        val autoQuad: DetectedQuad,
    )

    private fun openRawFileForEditing(
        rawFile: File,
        initialQuad: DetectedQuad?,
        presetFilter: ScanFilterMode = ScanFilterMode.BRIGHT_COLOR,
        presetRotation: Int = 0,
        editingPageId: String? = null,
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Mendeteksi tepi kertas dokumen...",
                    errorMessage = null,
                )
            }

            val loaded = withContext(Dispatchers.Default) {
                val decoded = ImageProcessor.decodeSampledAndOriented(rawFile, maxDimensionPx = 1080)
                    ?: return@withContext null

                val autoQuad = initialQuad?.takeIf { it.autoDetected } ?: run {
                    val luma = ScanDocumentAlgorithms.extractDownscaledLuma(decoded.bitmap, targetMaxDim = 160)
                    ScanDocumentAlgorithms.detectPaperQuadFromLuma(luma.luma, luma.width, luma.height)
                }

                if (rawFile.name.startsWith("oriented_")) {
                    LoadedScanSource(
                        file = rawFile,
                        previewBitmap = decoded.bitmap,
                        autoQuad = autoQuad,
                    )
                } else {
                    val orientedFile = workspace.createWorkingFile(
                        jobId = scanSessionJobId,
                        fileName = "oriented_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.jpg",
                    )
                    val fullDecoded = ImageProcessor.decodeSampledAndOriented(rawFile, maxDimensionPx = 1920)
                    if (fullDecoded != null) {
                        FileOutputStream(orientedFile).use { out ->
                            fullDecoded.bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                        if (fullDecoded.bitmap !== decoded.bitmap && !fullDecoded.bitmap.isRecycled) {
                            fullDecoded.bitmap.recycle()
                        }
                        if (rawFile.exists() && rawFile.name.startsWith("raw_scan_")) {
                            rawFile.delete()
                        }
                        LoadedScanSource(
                            file = orientedFile,
                            previewBitmap = decoded.bitmap,
                            autoQuad = autoQuad,
                        )
                    } else {
                        LoadedScanSource(
                            file = rawFile,
                            previewBitmap = decoded.bitmap,
                            autoQuad = autoQuad,
                        )
                    }
                }
            }

            if (loaded == null) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        errorMessage = "Foto tidak valid atau rusak. Silakan ambil ulang.",
                    )
                }
                return@launch
            }

            val file = loaded.file
            val previewBmp = loaded.previewBitmap
            val autoQuad = loaded.autoQuad
            val activeQuad = initialQuad ?: autoQuad

            val edit = PendingScanEdit(
                rawFilePath = file.absolutePath,
                autoDetectedQuad = autoQuad,
                quad = activeQuad,
                rotationQuarterTurns = presetRotation,
                filterMode = presetFilter,
                rawWidthPx = previewBmp.width,
                rawHeightPx = previewBmp.height,
                rawPreviewBitmap = previewBmp,
                filteredPreviewBitmap = null,
                editingPageId = editingPageId,
            )

            _uiState.update {
                it.copy(
                    stage = ScanWorkflowStage.CROP_EDIT,
                    torchEnabled = false,
                    pendingEdit = edit,
                    isBusy = false,
                    busyMessage = "",
                )
            }
            refreshFilteredPreview()
        }
    }

    fun updatePendingCorner(index: Int, point: NormalizedPoint) {
        val edit = _uiState.value.pendingEdit ?: return
        _uiState.update {
            it.copy(pendingEdit = edit.copy(quad = edit.quad.withUpdatedCorner(index, point)))
        }
    }

    fun commitCornerGesture() {
        refreshFilteredPreview()
    }

    fun resetPendingQuadToAuto() {
        val edit = _uiState.value.pendingEdit ?: return
        _uiState.update {
            it.copy(pendingEdit = edit.copy(quad = edit.autoDetectedQuad))
        }
        refreshFilteredPreview()
    }

    fun expandPendingQuadToFull() {
        val edit = _uiState.value.pendingEdit ?: return
        _uiState.update {
            it.copy(pendingEdit = edit.copy(quad = DetectedQuad.fullFrame()))
        }
        refreshFilteredPreview()
    }

    fun rotatePending90() {
        val edit = _uiState.value.pendingEdit ?: return
        _uiState.update {
            it.copy(
                pendingEdit = edit.copy(
                    rotationQuarterTurns = (edit.rotationQuarterTurns + 1) % 4,
                ),
            )
        }
        refreshFilteredPreview()
    }

    fun setPendingFilterMode(mode: ScanFilterMode) {
        val edit = _uiState.value.pendingEdit ?: return
        if (edit.filterMode == mode && edit.filteredPreviewBitmap != null) return
        _uiState.update {
            it.copy(pendingEdit = edit.copy(filterMode = mode))
        }
        refreshFilteredPreview()
    }

    private fun refreshFilteredPreview() {
        val edit = _uiState.value.pendingEdit ?: return
        val rawBmp = edit.rawPreviewBitmap ?: return
        if (rawBmp.isRecycled) return

        previewRenderJob?.cancel()
        previewRenderJob = viewModelScope.launch(Dispatchers.Default) {
            val processed = runCatching {
                ScanDocumentAlgorithms.processScannedPageBitmap(
                    source = rawBmp,
                    quad = edit.quad,
                    rotationQuarterTurns = edit.rotationQuarterTurns,
                    filterMode = edit.filterMode,
                    maxOutputDimension = 720,
                )
            }.getOrNull() ?: return@launch

            _uiState.update { state ->
                val current = state.pendingEdit
                if (current != null && current.rawFilePath == edit.rawFilePath) {
                    state.copy(pendingEdit = current.copy(filteredPreviewBitmap = processed))
                } else {
                    if (!processed.isRecycled) processed.recycle()
                    state
                }
            }
        }
    }

    fun cancelCropAndReturn() {
        val edit = _uiState.value.pendingEdit
        if (edit?.editingPageId == null && edit != null && _uiState.value.scannedPages.none { it.rawFilePath == edit.rawFilePath }) {
            try { File(edit.rawFilePath).delete() } catch (_: Throwable) {}
        }
        _uiState.update { state ->
            state.copy(
                stage = if (state.scannedPages.isEmpty()) ScanWorkflowStage.CAPTURE else ScanWorkflowStage.REVIEW_PAGES,
                pendingEdit = null,
            )
        }
    }

    fun confirmPendingPage() {
        val edit = _uiState.value.pendingEdit ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Meratakan perspektif & menjernihkan halaman...",
                    errorMessage = null,
                )
            }

            val savedItem = withContext(Dispatchers.Default) {
                val rawFile = File(edit.rawFilePath)
                val fullSource = ImageProcessor.decodeSampledAndOriented(rawFile, maxDimensionPx = 1920)
                    ?: return@withContext null

                val finalBitmap = try {
                    ScanDocumentAlgorithms.processScannedPageBitmap(
                        source = fullSource.bitmap,
                        quad = edit.quad,
                        rotationQuarterTurns = edit.rotationQuarterTurns,
                        filterMode = edit.filterMode,
                        maxOutputDimension = 1800,
                    )
                } finally {
                    if (!fullSource.bitmap.isRecycled) fullSource.bitmap.recycle()
                }

                try {
                    val outFile = workspace.createWorkingFile(
                        jobId = scanSessionJobId,
                        fileName = "page_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.jpg",
                    )
                    FileOutputStream(outFile).use { out ->
                        finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    ScannedPageItem(
                        id = edit.editingPageId ?: UUID.randomUUID().toString(),
                        rawFilePath = edit.rawFilePath,
                        processedFilePath = outFile.absolutePath,
                        quad = edit.quad,
                        rotationQuarterTurns = edit.rotationQuarterTurns,
                        filterMode = edit.filterMode,
                        widthPx = finalBitmap.width,
                        heightPx = finalBitmap.height,
                    )
                } finally {
                    if (!finalBitmap.isRecycled) finalBitmap.recycle()
                }
            }

            if (savedItem == null) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        errorMessage = "Gagal menyimpan hasil pemindaian halaman.",
                    )
                }
                return@launch
            }

            _uiState.update { state ->
                val updatedPages = if (edit.editingPageId != null) {
                    state.scannedPages.map { old ->
                        if (old.id == edit.editingPageId) {
                            try { File(old.processedFilePath).delete() } catch (_: Throwable) {}
                            savedItem
                        } else {
                            old
                        }
                    }
                } else {
                    state.scannedPages + savedItem
                }
                state.copy(
                    stage = ScanWorkflowStage.REVIEW_PAGES,
                    pendingEdit = null,
                    scannedPages = updatedPages,
                    isBusy = false,
                    busyMessage = "",
                    statusMessage = "Halaman tersimpan (${savedItem.filterMode.label}). Total ${updatedPages.size} halaman.",
                )
            }
        }
    }

    fun openReviewPages() {
        if (_uiState.value.scannedPages.isNotEmpty()) {
            _uiState.update { it.copy(stage = ScanWorkflowStage.REVIEW_PAGES) }
        }
    }

    fun startAddingAnotherPage() {
        _uiState.update { it.copy(stage = ScanWorkflowStage.CAPTURE) }
    }

    fun editExistingPage(pageId: String) {
        val page = _uiState.value.scannedPages.firstOrNull { it.id == pageId } ?: return
        openRawFileForEditing(
            rawFile = File(page.rawFilePath),
            initialQuad = page.quad,
            presetFilter = page.filterMode,
            presetRotation = page.rotationQuarterTurns,
            editingPageId = page.id,
        )
    }

    fun movePage(pageId: String, delta: Int) {
        _uiState.update { state ->
            val current = state.scannedPages.toMutableList()
            val idx = current.indexOfFirst { it.id == pageId }
            if (idx < 0) return@update state
            val target = (idx + delta).coerceIn(0, current.lastIndex)
            if (idx == target) return@update state
            val item = current.removeAt(idx)
            current.add(target, item)
            state.copy(scannedPages = current)
        }
    }

    fun removePage(pageId: String) {
        val removed = _uiState.value.scannedPages.firstOrNull { it.id == pageId } ?: return
        try { File(removed.processedFilePath).delete() } catch (_: Throwable) {}
        val remaining = _uiState.value.scannedPages.filterNot { it.id == pageId }
        if (remaining.none { it.rawFilePath == removed.rawFilePath }) {
            try { File(removed.rawFilePath).delete() } catch (_: Throwable) {}
        }
        _uiState.update { state ->
            state.copy(
                scannedPages = remaining,
                stage = if (remaining.isEmpty()) ScanWorkflowStage.CAPTURE else state.stage,
            )
        }
    }

    fun setTargetPaperSize(paperSize: PaperSize) {
        _uiState.update {
            it.copy(
                targetPaperSize = paperSize,
                hardwareSettings = it.hardwareSettings.copy(paperSize = paperSize),
            )
        }
    }

    fun selectInputTab(tab: ScanInputTab) {
        _uiState.update {
            it.copy(
                stage = ScanWorkflowStage.CAPTURE,
                inputTab = tab,
                torchEnabled = if (tab != ScanInputTab.CAMERA) false else it.torchEnabled,
            )
        }
        if (tab == ScanInputTab.HARDWARE_ESCL) {
            refreshHardwareUsbScanners()
        }
    }

    fun startAddingFromHardwareScanner() {
        selectInputTab(ScanInputTab.HARDWARE_ESCL)
    }

    fun refreshHardwareUsbScanners() {
        esclManager.refreshUsbScanners()
        val selected = esclManager.discoveryState.value.selectedScanner
        if (selected != null && !selected.needsPermission && selected.capabilities == null) {
            viewModelScope.launch {
                esclManager.loadCapabilities(selected)
            }
        }
    }

    fun requestHardwareUsbPermission(scanner: DiscoveredEsclScanner) {
        if (!esclManager.requestUsbPermission(scanner)) {
            _uiState.update { it.copy(errorMessage = "Perangkat USB scanner tidak lagi terhubung.") }
        }
    }

    fun scanHardwareWifiScanners(preferSystemPicker: Boolean = true) {
        viewModelScope.launch {
            val found = esclManager.scanWifiScanners(preferSystemPicker = preferSystemPicker)
            val target = esclManager.discoveryState.value.selectedScanner ?: found.firstOrNull()
            if (target != null && target.capabilities == null) {
                esclManager.loadCapabilities(target)
            }
        }
    }

    fun addManualEsclWifiScanner(host: String, port: Int, name: String?) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Masukkan alamat IP scanner Wi-Fi yang valid.") }
            return
        }
        val added = esclManager.addManualWifiScanner(cleanHost, port, name)
        viewModelScope.launch {
            esclManager.loadCapabilities(added)
        }
    }

    fun selectHardwareScanner(scannerId: String) {
        esclManager.selectScanner(scannerId)
        val scanner = esclManager.discoveryState.value.scanners.firstOrNull { it.id == scannerId }
        if (scanner != null && !scanner.needsPermission && scanner.capabilities == null) {
            viewModelScope.launch {
                esclManager.loadCapabilities(scanner)
            }
        }
    }

    fun refreshSelectedScannerCapabilities() {
        val scanner = esclManager.discoveryState.value.selectedScanner ?: return
        if (scanner.needsPermission) {
            requestHardwareUsbPermission(scanner)
            return
        }
        viewModelScope.launch {
            val result = esclManager.loadCapabilities(scanner)
            result.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: "Gagal membaca kemampuan scanner eSCL.")
                }
            }
        }
    }

    fun updateHardwareInputSource(source: EsclInputSource) {
        _uiState.update {
            it.copy(hardwareSettings = it.hardwareSettings.copy(inputSource = source))
        }
    }

    fun updateHardwareColorMode(mode: EsclColorMode) {
        _uiState.update {
            it.copy(hardwareSettings = it.hardwareSettings.copy(colorMode = mode))
        }
    }

    fun updateHardwareResolution(dpi: Int) {
        _uiState.update {
            it.copy(hardwareSettings = it.hardwareSettings.copy(resolutionDpi = dpi))
        }
    }

    fun startHardwareScan() {
        val state = _uiState.value
        if (state.isHardwareScanning || state.isBusy) return
        val scanner = state.hardwareDiscovery.selectedScanner
        if (scanner == null) {
            _uiState.update {
                it.copy(errorMessage = "Pilih atau cari scanner Wi-Fi / USB eSCL terlebih dahulu.")
            }
            return
        }
        if (scanner.needsPermission) {
            requestHardwareUsbPermission(scanner)
            return
        }

        hardwareScanJob?.cancel()
        hardwareScanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isHardwareScanning = true,
                    hardwareProgress = EsclScanProgress("Menghubungi ${scanner.displayName}..."),
                    errorMessage = null,
                )
            }
            val result = esclManager.executeScanJob(
                scanner = scanner,
                settings = state.hardwareSettings.copy(paperSize = state.targetPaperSize),
                workspace = workspace,
                jobId = scanSessionJobId,
                onProgress = { progress ->
                    _uiState.update { cur -> cur.copy(hardwareProgress = progress) }
                },
            )
            result.onSuccess { newPages ->
                _uiState.update { cur ->
                    val merged = cur.scannedPages + newPages
                    cur.copy(
                        isHardwareScanning = false,
                        hardwareProgress = null,
                        scannedPages = merged,
                        stage = ScanWorkflowStage.REVIEW_PAGES,
                        statusMessage = "Berhasil memindai ${newPages.size} halaman dari ${scanner.displayName}.",
                    )
                }
            }.onFailure { err ->
                _uiState.update { cur ->
                    cur.copy(
                        isHardwareScanning = false,
                        hardwareProgress = null,
                        errorMessage = err.message ?: "Gagal memindai dokumen dari scanner hardware.",
                    )
                }
            }
        }
    }

    fun cancelHardwareScan() {
        hardwareScanJob?.cancel()
        hardwareScanJob = null
        _uiState.update {
            it.copy(
                isHardwareScanning = false,
                hardwareProgress = null,
                statusMessage = "Pemindaian scanner hardware dibatalkan.",
            )
        }
    }

    private fun reconcileSettingsWithCapabilities(
        current: EsclScanSettings,
        scanner: DiscoveredEsclScanner?,
    ): EsclScanSettings {
        val caps = scanner?.capabilities ?: return current
        val validSources = caps.availableInputSources()
        val safeSource = if (current.inputSource in validSources) current.inputSource else validSources.first()
        val validColors = caps.supportedColorModes
        val safeColor = if (current.colorMode in validColors) current.colorMode else validColors.first()
        val validDpis = caps.supportedResolutionsDpi
        val safeDpi = if (current.resolutionDpi in validDpis) {
            current.resolutionDpi
        } else {
            validDpis.minByOrNull { kotlin.math.abs(it - current.resolutionDpi) } ?: 300
        }
        return current.copy(
            inputSource = safeSource,
            colorMode = safeColor,
            resolutionDpi = safeDpi,
            documentFormat = caps.preferredDocumentFormat(),
        )
    }

    fun clearSession() {
        hardwareScanJob?.cancel()
        hardwareScanJob = null
        val oldJobId = scanSessionJobId
        workspace.unprotectJob(oldJobId)
        scanSessionJobId = workspace.newJobId()
        workspace.protectJob(scanSessionJobId)
        _uiState.update {
            ScanUiState(
                inputTab = it.inputTab,
                targetPaperSize = it.targetPaperSize,
                hardwareDiscovery = it.hardwareDiscovery,
                hardwareSettings = it.hardwareSettings,
            )
        }
        viewModelScope.launch {
            workspace.cleanupOldJobs(keepJobId = scanSessionJobId)
        }
    }

    fun exportToPdfDocument(
        onSuccess: (PrintDocument) -> Unit,
    ) {
        val state = _uiState.value
        if (state.scannedPages.isEmpty() || state.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Menyusun PDF ${state.scannedPages.size} halaman...",
                    errorMessage = null,
                )
            }
            val outcome = ScanPdfExporter.exportPagesToWorkspacePdf(
                context = getApplication(),
                workspace = workspace,
                pages = state.scannedPages,
                targetPaperSize = state.targetPaperSize,
            )
            when (outcome) {
                is ImportOutcome.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            statusMessage = outcome.warningNote,
                        )
                    }
                    onSuccess(outcome.document)
                }
                is ImportOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            errorMessage = outcome.message,
                        )
                    }
                }
                is ImportOutcome.PasswordRequired -> {
                    _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                }
            }
        }
    }

    fun saveScannedPdfToUri(
        destinationUri: Uri,
        onSaved: (String) -> Unit,
    ) {
        val state = _uiState.value
        if (state.scannedPages.isEmpty() || state.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Menyimpan PDF ke penyimpanan perangkat...",
                    errorMessage = null,
                )
            }
            val outcome = ScanPdfExporter.exportPagesToWorkspacePdf(
                context = getApplication(),
                workspace = workspace,
                pages = state.scannedPages,
                targetPaperSize = state.targetPaperSize,
            )
            when (outcome) {
                is ImportOutcome.Success -> {
                    val srcPath = outcome.document.pages.firstOrNull()?.sourceFilePath
                    val copiedOk = withContext(Dispatchers.IO) {
                        runCatching {
                            val resolver = getApplication<Application>().contentResolver
                            val srcFile = File(srcPath ?: return@runCatching false)
                            resolver.openOutputStream(destinationUri)?.use { out ->
                                FileInputStream(srcFile).use { input ->
                                    input.copyTo(out)
                                }
                                out.flush()
                            } ?: return@runCatching false
                            true
                        }.getOrDefault(false)
                    }
                    outcome.document.workspaceJobId?.let { jobId ->
                        workspace.unprotectJob(jobId)
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            statusMessage = if (copiedOk) {
                                "PDF hasil scan berhasil disimpan."
                            } else {
                                null
                            },
                            errorMessage = if (copiedOk) {
                                null
                            } else {
                                "Gagal menulis PDF ke lokasi yang dipilih."
                            },
                        )
                    }
                    if (copiedOk) {
                        onSaved("PDF ${state.scannedPages.size} halaman berhasil disimpan.")
                    }
                }
                is ImportOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            errorMessage = outcome.message,
                        )
                    }
                }
                is ImportOutcome.PasswordRequired -> {
                    _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
