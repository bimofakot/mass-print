package com.massbim.massprint.core.workspace

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massbim.core.common.crash.CrashRecoveryReport
import com.massbim.massprint.batch.BatchQueueUiState
import com.massbim.massprint.converter.DocumentConverterPipeline
import com.massbim.massprint.converter.ImportOutcome
import com.massbim.massprint.core.ui.theme.ThemeMode
import com.massbim.massprint.printer.driver.DriverSyncState
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.transport.HardwareDiscoveryState
import com.massbim.massprint.updater.AppUpdateUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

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

data class PendingPreviewDispatch(
    val token: Long,
    val document: PrintDocument,
    val overrideConfig: PrintConfig? = null,
)

data class MassPrintUiState(
    val preferences: AppSettingsState = AppSettingsState(),
    val lastResumeDocument: PrintDocument? = null,
    val history: List<PrintHistoryEntry> = emptyList(),
    val isConvertingDocument: Boolean = false,
    val conversionMessage: String = "",
    val activeErrorMessage: String? = null,
    val statusBannerMessage: String? = null,
    val pdfPasswordPrompt: PdfPasswordPromptState? = null,
    val cacheSizeLabel: String = "0 KB",
    val pendingPreviewDispatch: PendingPreviewDispatch? = null,
    val pendingBatchNavigationToken: Long = 0L,
    val hasUnseenUpdateBadge: Boolean = true,
    val hardwareDiscovery: HardwareDiscoveryState = HardwareDiscoveryState(),
    val selectedHardwarePrinter: DiscoveredPrinter? = null,
    val driverSyncState: DriverSyncState = DriverSyncState(),
    val pendingCrashReport: CrashRecoveryReport? = null,
    val showCrashRecoveryDialog: Boolean = false,
    val shouldShowChangelogGreeting: Boolean = false,
)

class MassPrintViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsRepository = AppServices.settingsRepository(application)
    private val historyRepository = AppServices.historyRepository(application)
    private val workspace = AppServices.workspace(application)
    private val hardwareManager = AppServices.hardwareSessionManager(application)
    private val batchQueueManager = AppServices.batchQueueManager(application)
    private val appUpdater = AppServices.appUpdater(application)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<MassPrintUiState> = _uiState.asStateFlow()

    val batchQueueState: StateFlow<BatchQueueUiState> = batchQueueManager.uiState
    val appUpdateState: StateFlow<AppUpdateUiState> = appUpdater.uiState

    private var activeImportJob: Job? = null

    init {
        settingsRepository.settingsFlow
            .onEach { settings ->
                val currentCode = AppVersionInfo.resolveVersionCode(getApplication())
                val unseenChangelog = ChangelogCatalog.shouldShowVersionGreeting(
                    currentVersionCode = currentCode,
                    lastSeenVersionCode = settings.lastSeenChangelogVersionCode,
                )
                val remoteUpdate = appUpdater.uiState.value.hasUpdateAvailable
                _uiState.update { state ->
                    state.copy(
                        preferences = settings,
                        hasUnseenUpdateBadge = unseenChangelog || remoteUpdate,
                    )
                }
            }
            .launchIn(viewModelScope)

        historyRepository.historyFlow
            .onEach { entries ->
                _uiState.update { it.copy(history = entries) }
            }
            .launchIn(viewModelScope)

        batchQueueManager.uiState
            .onEach { batchState ->
                val banner = batchState.lastBannerMessage
                if (!banner.isNullOrBlank()) {
                    _uiState.update { it.copy(statusBannerMessage = banner) }
                    batchQueueManager.dismissBannerMessage()
                }
            }
            .launchIn(viewModelScope)

        appUpdater.uiState
            .onEach { updateState ->
                val currentCode = AppVersionInfo.resolveVersionCode(getApplication())
                val unseenChangelog = ChangelogCatalog.shouldShowVersionGreeting(
                    currentVersionCode = currentCode,
                    lastSeenVersionCode = _uiState.value.preferences.lastSeenChangelogVersionCode,
                )
                _uiState.update { state ->
                    state.copy(hasUnseenUpdateBadge = unseenChangelog || updateState.hasUpdateAvailable)
                }
            }
            .launchIn(viewModelScope)

        hardwareManager.registerReceiversIfNeeded()
        hardwareManager.discoveryState
            .onEach { discovery ->
                _uiState.update { it.copy(hardwareDiscovery = discovery) }
            }
            .launchIn(viewModelScope)

        hardwareManager.selectedHardwarePrinter
            .onEach { hwPrinter ->
                _uiState.update { it.copy(selectedHardwarePrinter = hwPrinter) }
            }
            .launchIn(viewModelScope)

        hardwareManager.driverSyncState
            .onEach { syncState ->
                _uiState.update { it.copy(driverSyncState = syncState) }
            }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            // Only wipe stale cache once per cold process launch so screen rotations keep active_job files intact
            if (AppServices.shouldRunColdStartCleanup()) {
                workspace.cleanupAll()
                appUpdater.cleanupCache()
                if (_uiState.value.preferences.autoCheckUpdatesOnStart) {
                    appUpdater.checkForUpdates(silentIfOffline = true)
                }
            }
            hardwareManager.refreshUsbPrinters()
            refreshCacheSize()
        }
    }

    private fun loadInitialState(): MassPrintUiState {
        val appCtx = getApplication<Application>()
        val prefs = settingsRepository.loadSettings()
        val history = historyRepository.historyFlow.value
        val lastDoc = DemoDocuments.findById(prefs.lastOpenedDemoId)
        val currentVersionCode = AppVersionInfo.resolveVersionCode(appCtx)
        val pendingCrash = CrashRecoveryManager.readPendingCrashReport(appCtx.cacheDir)
        val showGreeting = ChangelogCatalog.shouldShowVersionGreeting(
            currentVersionCode = currentVersionCode,
            lastSeenVersionCode = prefs.lastSeenChangelogVersionCode,
        )
        return MassPrintUiState(
            preferences = prefs,
            lastResumeDocument = lastDoc,
            history = history,
            hasUnseenUpdateBadge = showGreeting,
            pendingCrashReport = pendingCrash,
            showCrashRecoveryDialog = pendingCrash != null,
            shouldShowChangelogGreeting = showGreeting,
        )
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = workspace.calculateCacheSizeBytes()
            _uiState.update { it.copy(cacheSizeLabel = DocumentWorkspace.formatCacheSize(bytes)) }
        }
    }

    fun clearWorkspaceCacheManual(onCleared: () -> Unit = {}) {
        viewModelScope.launch {
            batchQueueManager.clearAllNonPrinting()
            workspace.cleanupAll()
            appUpdater.cleanupCache()
            val bytes = workspace.calculateCacheSizeBytes()
            _uiState.update { state ->
                state.copy(
                    cacheSizeLabel = DocumentWorkspace.formatCacheSize(bytes),
                    lastResumeDocument = if (state.lastResumeDocument?.isDemo == false) null else state.lastResumeDocument,
                    statusBannerMessage = "Cache sementara active_job & updates berhasil dibersihkan.",
                )
            }
            onCleared()
        }
    }

    fun dismissErrorDialog() {
        _uiState.update { it.copy(activeErrorMessage = null) }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun showStatusBanner(message: String) {
        _uiState.update { it.copy(statusBannerMessage = message) }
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

    fun setDefaultPaperSize(paperSize: PaperSize) {
        updatePreferences { it.copy(defaultPaperSize = paperSize) }
    }

    fun setDefaultColorMode(colorMode: PrintColorMode) {
        updatePreferences { it.copy(defaultColorMode = colorMode) }
    }

    fun setDefaultQuality(quality: PrintQuality) {
        updatePreferences { it.copy(defaultQuality = quality) }
    }

    fun setAutoSmartGuardF4(enabled: Boolean) {
        updatePreferences { it.copy(autoSmartGuardF4 = enabled) }
    }

    fun setAutoKeepScreenOn(enabled: Boolean) {
        updatePreferences { it.copy(autoKeepScreenOn = enabled) }
    }

    fun setAutoDownloadDriverCdn(enabled: Boolean) {
        updatePreferences { it.copy(autoDownloadDriverCdn = enabled) }
    }

    fun setPreferSystemWifiPicker(enabled: Boolean) {
        updatePreferences { it.copy(preferSystemWifiPicker = enabled) }
    }

    fun setAutoCheckUpdatesOnStart(enabled: Boolean) {
        updatePreferences { it.copy(autoCheckUpdatesOnStart = enabled) }
    }

    fun acknowledgeChangelogGreeting() {
        val currentVersionCode = AppVersionInfo.resolveVersionCode(getApplication())
        updatePreferences { it.copy(lastSeenChangelogVersionCode = currentVersionCode) }
        _uiState.update { it.copy(shouldShowChangelogGreeting = false, hasUnseenUpdateBadge = false) }
    }

    fun dismissCrashRecoveryDialog(clearCrashFile: Boolean) {
        if (clearCrashFile) {
            CrashRecoveryManager.clearPendingCrashReport(getApplication<Application>().cacheDir)
            _uiState.update { it.copy(pendingCrashReport = null, showCrashRecoveryDialog = false) }
        } else {
            _uiState.update { it.copy(showCrashRecoveryDialog = false) }
        }
    }

    fun recordBugReportSent(
        replyEmail: String,
        sentAtMillis: Long,
        clearCrashFile: Boolean,
    ) {
        updatePreferences {
            it.copy(
                lastBugReportSentAtMillis = sentAtMillis,
                defaultReplyEmail = replyEmail.trim(),
            )
        }
        if (clearCrashFile) {
            CrashRecoveryManager.clearPendingCrashReport(getApplication<Application>().cacheDir)
            _uiState.update { it.copy(pendingCrashReport = null, showCrashRecoveryDialog = false) }
        }
    }

    fun toggleSimulationMode(enabled: Boolean) {
        if (enabled) {
            hardwareManager.selectHardwarePrinter(null)
        }
        updatePreferences { it.copy(simulationEnabled = enabled) }
    }

    fun selectPrinterProfile(profile: PrinterProfile) {
        hardwareManager.selectHardwarePrinter(null)
        updatePreferences { it.copy(selectedPrinter = profile, simulationEnabled = true) }
    }

    fun refreshUsbPrinters() {
        hardwareManager.refreshUsbPrinters()
    }

    fun requestUsbPermission(printer: DiscoveredPrinter) {
        hardwareManager.requestUsbPermission(printer)
    }

    fun loadBondedBluetoothPrinters() {
        hardwareManager.loadBondedBluetoothPrinters()
    }

    fun scanBluetoothPrinters() {
        viewModelScope.launch {
            hardwareManager.scanBluetoothPrinters()
        }
    }

    fun scanWifiPrinters(preferSystemPicker: Boolean = _uiState.value.preferences.preferSystemWifiPicker) {
        viewModelScope.launch {
            hardwareManager.scanWifiPrinters(preferSystemPicker = preferSystemPicker)
        }
    }

    fun addManualWifiPrinter(host: String, port: Int = 631, name: String? = null) {
        val printer = hardwareManager.addManualWifiPrinter(host, port, name)
        updatePreferences { it.copy(simulationEnabled = false) }
        val allowCdn = _uiState.value.preferences.autoDownloadDriverCdn
        viewModelScope.launch {
            hardwareManager.resolveAndSelectHardwarePrinter(printer, allowNetwork = allowCdn)
        }
    }

    fun selectHardwarePrinter(printer: DiscoveredPrinter, forceDriverRefresh: Boolean = false) {
        hardwareManager.selectHardwarePrinter(printer)
        if (!printer.isUnsupportedGdi) {
            updatePreferences { it.copy(simulationEnabled = false) }
            if (!printer.needsPermission) {
                val allowCdn = _uiState.value.preferences.autoDownloadDriverCdn
                viewModelScope.launch {
                    hardwareManager.resolveAndSelectHardwarePrinter(
                        printer = printer,
                        forceRefresh = forceDriverRefresh,
                        allowNetwork = allowCdn,
                    )
                }
            }
        }
    }

    fun clearHardwareStatusMessage() {
        hardwareManager.clearStatusMessage()
    }

    fun markUpdateChecked() {
        val remoteAvailable = appUpdater.uiState.value.hasUpdateAvailable
        _uiState.update { it.copy(hasUnseenUpdateBadge = remoteAvailable) }
    }

    fun checkForAppUpdates(silentIfOffline: Boolean = false) {
        appUpdater.checkForUpdates(silentIfOffline = silentIfOffline)
    }

    fun startAppUpdateDownload() {
        appUpdater.startDownloadAndInstall()
    }

    fun cancelAppUpdateDownload() {
        appUpdater.cancelDownload()
    }

    fun retryAppUpdateInstall() {
        appUpdater.retryInstallIfPermitted()
    }

    fun onResumeCheckInstallPermission() {
        appUpdater.onResumeCheckInstallPermission()
    }

    fun consumePendingConfirmIntent() {
        appUpdater.consumePendingConfirmIntent()
    }

    fun buildManageInstallPermissionIntent(): Intent = appUpdater.buildManageInstallPermissionIntent()

    fun buildFallbackFileProviderIntent(): Intent? = appUpdater.buildFallbackFileProviderIntent()

    fun enqueueDeviceUrisToBatch(
        uris: List<Uri>,
        sourceType: DocumentSourceType,
        openBatchScreen: Boolean = true,
    ) {
        if (uris.isEmpty()) return
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConvertingDocument = true,
                    conversionMessage = "Menyiapkan ${uris.size} berkas untuk antrean cetak massal...",
                    activeErrorMessage = null,
                    statusBannerMessage = null,
                )
            }
            val result = DocumentConverterPipeline.importUrisIndividually(
                context = getApplication(),
                workspace = workspace,
                uris = uris,
                sourceHint = sourceType,
            )
            val prefs = _uiState.value.preferences
            if (result.documents.isNotEmpty()) {
                batchQueueManager.enqueueDocuments(
                    documents = result.documents,
                    defaultPaperSize = prefs.defaultPaperSize,
                    defaultColorMode = prefs.defaultColorMode,
                    defaultQuality = prefs.defaultQuality,
                )
            }
            _uiState.update { state ->
                state.copy(
                    isConvertingDocument = false,
                    conversionMessage = "",
                    pendingBatchNavigationToken = if (openBatchScreen && result.documents.isNotEmpty()) {
                        System.currentTimeMillis()
                    } else {
                        state.pendingBatchNavigationToken
                    },
                    activeErrorMessage = if (result.documents.isEmpty() && result.failedMessages.isNotEmpty()) {
                        result.failedMessages.joinToString("\n")
                    } else {
                        null
                    },
                    statusBannerMessage = if (result.documents.isNotEmpty() && result.failedMessages.isNotEmpty()) {
                        "${result.documents.size} berkas masuk antrean; ${result.failedMessages.size} berkas dilewati."
                    } else {
                        state.statusBannerMessage
                    },
                )
            }
            refreshCacheSize()
        }
    }

    fun enqueueDocumentToBatch(
        document: PrintDocument,
        overrideConfig: PrintConfig? = null,
    ) {
        val prefs = _uiState.value.preferences
        batchQueueManager.enqueueDocuments(
            documents = listOf(document),
            defaultPaperSize = prefs.defaultPaperSize,
            defaultColorMode = prefs.defaultColorMode,
            defaultQuality = prefs.defaultQuality,
            overrideConfig = overrideConfig,
        )
    }

    fun startBatchPrint() {
        val activeHw = _uiState.value.selectedHardwarePrinter
            ?.takeIf { !_uiState.value.preferences.simulationEnabled }
        if (activeHw != null && activeHw.needsPermission) {
            requestUsbPermission(activeHw)
            showStatusBanner("Berikan izin USB pada dialog sistem, lalu tekan Cetak Semua kembali.")
            return
        }
        batchQueueManager.startBatch(
            printerProfile = _uiState.value.preferences.selectedPrinter,
            hardwarePrinter = activeHw,
            onCacheUpdated = ::refreshCacheSize,
        )
    }

    fun cancelBatchAll() {
        batchQueueManager.cancelAll()
        refreshCacheSize()
    }

    fun cancelBatchItem(itemId: String) {
        batchQueueManager.cancelItem(itemId)
    }

    fun retryBatchItem(itemId: String) {
        batchQueueManager.retryItem(itemId)
    }

    fun removeBatchItem(itemId: String) {
        batchQueueManager.removeItem(itemId)
        refreshCacheSize()
    }

    fun moveBatchItem(itemId: String, delta: Int) {
        batchQueueManager.moveItem(itemId, delta)
    }

    fun updateBatchItemConfig(itemId: String, transform: (PrintConfig) -> PrintConfig) {
        batchQueueManager.updateItemConfig(itemId, transform)
    }

    fun clearBatchFinished() {
        batchQueueManager.clearFinishedItems()
        refreshCacheSize()
    }

    fun markBatchNavigationConsumed() {
        _uiState.update { it.copy(pendingBatchNavigationToken = 0L) }
    }

    fun openDemoDocument(document: PrintDocument) {
        updatePreferences { it.copy(lastOpenedDemoId = document.id) }
        _uiState.update { state ->
            state.copy(
                lastResumeDocument = document,
                statusBannerMessage = null,
                pendingPreviewDispatch = PendingPreviewDispatch(
                    token = System.currentTimeMillis(),
                    document = document,
                ),
            )
        }
        viewModelScope.launch {
            workspace.cleanupOldJobs(keepJobId = null)
            refreshCacheSize()
        }
    }

    fun openStudioGeneratedDocument(document: PrintDocument) {
        val defaultConfig = PrintConfig(
            paperSize = document.nativePaperSize,
            colorMode = if (_uiState.value.preferences.selectedPrinter == PrinterProfile.THERMAL_58_SIM) {
                PrintColorMode.MONOCHROME
            } else {
                PrintColorMode.COLOR
            },
            quality = if (document.sourceType == DocumentSourceType.PHOTO) {
                PrintQuality.SHARP_PHOTO
            } else {
                PrintQuality.STANDARD
            },
        )
        _uiState.update { state ->
            state.copy(
                lastResumeDocument = document,
                pendingPreviewDispatch = PendingPreviewDispatch(
                    token = System.currentTimeMillis(),
                    document = document,
                    overrideConfig = defaultConfig,
                ),
            )
        }
        viewModelScope.launch {
            workspace.cleanupOldJobs(keepJobId = document.workspaceJobId)
            refreshCacheSize()
        }
    }

    fun markPreviewDispatchConsumed() {
        _uiState.update { it.copy(pendingPreviewDispatch = null) }
    }

    fun onResumeDocumentUpdated(document: PrintDocument) {
        _uiState.update { it.copy(lastResumeDocument = document) }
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
            handleImportOutcome(outcome)
            refreshCacheSize()
        }
    }

    fun openDeviceUri(uri: Uri, sourceType: DocumentSourceType) {
        openDeviceUris(listOf(uri), sourceType)
    }

    fun openDeviceUris(
        uris: List<Uri>,
        sourceType: DocumentSourceType,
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
            handleImportOutcome(outcome)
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
            handleImportOutcome(outcome)
            refreshCacheSize()
        }
    }

    fun dismissPdfPasswordPrompt(activeJobId: String?) {
        _uiState.update { it.copy(pdfPasswordPrompt = null, isConvertingDocument = false) }
        viewModelScope.launch {
            workspace.cleanupOldJobs(keepJobId = activeJobId)
            refreshCacheSize()
        }
    }

    fun canReprintEntry(entry: PrintHistoryEntry): Boolean = historyRepository.canReprint(entry)

    fun deleteHistoryEntry(entryId: String) {
        viewModelScope.launch {
            historyRepository.removeEntry(entryId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
        }
    }

    private fun handleImportOutcome(outcome: ImportOutcome) {
        when (outcome) {
            is ImportOutcome.Success -> {
                _uiState.update { state ->
                    state.copy(
                        lastResumeDocument = outcome.document,
                        isConvertingDocument = false,
                        conversionMessage = "",
                        pdfPasswordPrompt = null,
                        statusBannerMessage = outcome.warningNote,
                        pendingPreviewDispatch = PendingPreviewDispatch(
                            token = System.currentTimeMillis(),
                            document = outcome.document,
                        ),
                    )
                }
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

    private fun updatePreferences(transform: (AppSettingsState) -> AppSettingsState) {
        val updated = settingsRepository.updateSettings(transform)
        _uiState.update { state ->
            state.copy(preferences = updated)
        }
    }
}
