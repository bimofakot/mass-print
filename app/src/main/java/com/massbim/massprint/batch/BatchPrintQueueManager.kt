package com.massbim.massprint.batch

import android.content.Context
import androidx.compose.runtime.Immutable
import com.massbim.massprint.converter.BandedStripRenderer
import com.massbim.massprint.converter.BitmapStripSource
import com.massbim.massprint.converter.ImageProcessor
import com.massbim.massprint.converter.PdfStripSource
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.HistoryRepository
import com.massbim.massprint.core.workspace.PageRenderKind
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintConfig
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.core.workspace.PrintQuality
import com.massbim.massprint.core.workspace.PrinterProfile
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.HardwarePrintOutcome
import com.massbim.massprint.printer.transport.HardwareSessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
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

enum class BatchItemStatus(val label: String) {
    QUEUED("Menunggu"),
    PRINTING("Mencetak"),
    COMPLETED("Selesai"),
    CANCELLED("Dibatalkan"),
    FAILED("Gagal"),
}

@Immutable
data class BatchPrintItem(
    val id: String = UUID.randomUUID().toString(),
    val document: PrintDocument,
    val config: PrintConfig = PrintConfig(),
    val status: BatchItemStatus = BatchItemStatus.QUEUED,
    val progress: Float = 0f,
    val statusMessage: String = "Menunggu antrean",
    val errorMessage: String? = null,
    val addedAtMillis: Long = System.currentTimeMillis(),
)

@Immutable
data class BatchQueueUiState(
    val items: List<BatchPrintItem> = emptyList(),
    val isRunning: Boolean = false,
    val currentItemId: String? = null,
    val activePrinterName: String = "",
    val lastBannerMessage: String? = null,
) {
    val totalCount: Int get() = items.size
    val queuedCount: Int get() = items.count { it.status == BatchItemStatus.QUEUED }
    val printingCount: Int get() = items.count { it.status == BatchItemStatus.PRINTING }
    val completedCount: Int get() = items.count { it.status == BatchItemStatus.COMPLETED }
    val hasActiveWork: Boolean get() = isRunning || queuedCount > 0 || printingCount > 0
    val hasFinishedItems: Boolean
        get() = items.any {
            it.status == BatchItemStatus.COMPLETED ||
                it.status == BatchItemStatus.CANCELLED ||
                it.status == BatchItemStatus.FAILED
        }

    val overallProgress: Float
        get() {
            if (items.isEmpty()) return 0f
            val sum = items.sumOf { item ->
                when (item.status) {
                    BatchItemStatus.COMPLETED, BatchItemStatus.CANCELLED, BatchItemStatus.FAILED -> 1.0
                    BatchItemStatus.PRINTING -> item.progress.toDouble().coerceIn(0.0, 1.0)
                    BatchItemStatus.QUEUED -> 0.0
                }
            }
            return (sum / items.size.toDouble()).toFloat().coerceIn(0f, 1f)
        }
}

sealed interface BatchExecutionOutcome {
    data class Success(
        val printerName: String,
        val totalPagesPrinted: Int,
        val detailMessage: String,
    ) : BatchExecutionOutcome

    data object Cancelled : BatchExecutionOutcome
    data class Failed(val message: String) : BatchExecutionOutcome
}

fun interface BatchItemExecutor {
    suspend fun printItem(
        item: BatchPrintItem,
        printerProfile: PrinterProfile,
        hardwarePrinter: DiscoveredPrinter?,
        onProgress: (progress: Float, message: String) -> Unit,
    ): BatchExecutionOutcome
}

class DefaultBatchItemExecutor(
    private val hardwareSessionManager: HardwareSessionManager,
) : BatchItemExecutor {

    override suspend fun printItem(
        item: BatchPrintItem,
        printerProfile: PrinterProfile,
        hardwarePrinter: DiscoveredPrinter?,
        onProgress: (progress: Float, message: String) -> Unit,
    ): BatchExecutionOutcome {
        val doc = item.document
        val cfg = item.config
        val selectedPages = cfg.resolveSelectedPageNumbers(doc.pageCount)
        if (selectedPages.isEmpty()) {
            return BatchExecutionOutcome.Failed("Tidak ada halaman valid pada ${doc.title}.")
        }

        if (hardwarePrinter != null && !hardwarePrinter.isSimulation) {
            return when (
                val outcome = hardwareSessionManager.executeHardwarePrint(
                    printer = hardwarePrinter,
                    document = doc,
                    config = cfg,
                    pagesToPrint = selectedPages,
                    manageForegroundService = true,
                ) { stageTitle, detail, progress ->
                    onProgress(progress.coerceIn(0.05f, 0.96f), "$stageTitle $detail".trim())
                }
            ) {
                is HardwarePrintOutcome.Success -> {
                    BatchExecutionOutcome.Success(
                        printerName = hardwarePrinter.displayName,
                        totalPagesPrinted = selectedPages.size * cfg.copies,
                        detailMessage = outcome.message,
                    )
                }
                is HardwarePrintOutcome.Cancelled -> BatchExecutionOutcome.Cancelled
                is HardwarePrintOutcome.HardwareFault -> BatchExecutionOutcome.Failed(outcome.message)
            }
        }

        // Simulation path: render 256 px strips using BandedStripRenderer to keep < 15 MB RAM
        return try {
            onProgress(0.12f, "Merender pita 256 px (${cfg.paperSize.displayName})...")
            val peakMb = withContext(Dispatchers.Default) {
                var peakBytes = 0L
                val targetWidthPx = when (cfg.quality) {
                    PrintQuality.INK_SAVER -> 820
                    PrintQuality.STANDARD -> 1240
                    PrintQuality.SHARP_PHOTO -> 1654
                }
                val total = selectedPages.size.coerceAtLeast(1)
                selectedPages.forEachIndexed { idx, pageNum ->
                    if (!isActive) throw CancellationException()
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
                                        val targetH = (targetWidthPx * ratio).toInt().coerceAtLeast(256)
                                        val stats = BandedStripRenderer.renderPageInStrips(
                                            source = src,
                                            targetWidthPx = targetWidthPx,
                                            targetHeightPx = targetH,
                                            colorMode = cfg.colorMode,
                                            filter = cfg.filter,
                                        ) {}
                                        if (stats.peakStripBytes > peakBytes) peakBytes = stats.peakStripBytes
                                    }
                                }
                                PageRenderKind.IMAGE_FILE -> {
                                    val decoded = ImageProcessor.decodeSampledAndOriented(file, maxDimensionPx = targetWidthPx)
                                    if (decoded != null) {
                                        try {
                                            BitmapStripSource(decoded.bitmap).use { src ->
                                                val ratio = decoded.bitmap.height.toFloat() / decoded.bitmap.width.coerceAtLeast(1).toFloat()
                                                val targetH = (targetWidthPx * ratio).toInt().coerceAtLeast(256)
                                                val stats = BandedStripRenderer.renderPageInStrips(
                                                    source = src,
                                                    targetWidthPx = targetWidthPx,
                                                    targetHeightPx = targetH,
                                                    colorMode = cfg.colorMode,
                                                    filter = cfg.filter,
                                                ) {}
                                                if (stats.peakStripBytes > peakBytes) peakBytes = stats.peakStripBytes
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
                    val p = 0.15f + (0.45f * (idx + 1).toFloat() / total.toFloat())
                    onProgress(p, "Menyiapkan halaman $pageNum/${doc.pageCount}...")
                }
                if (peakBytes > 0L) peakBytes / (1024f * 1024f) else 1.1f
            }

            val peakText = String.format(Locale.forLanguageTag("id-ID"), "%.1f MB", peakMb)
            onProgress(0.75f, "Mengirim ke ${printerProfile.displayName} (Strip $peakText)...")
            delay(320)
            onProgress(0.95f, "Menyelesaikan cetakan...")
            delay(220)

            BatchExecutionOutcome.Success(
                printerName = printerProfile.displayName,
                totalPagesPrinted = selectedPages.size * cfg.copies,
                detailMessage = "Selesai disimulasikan • Puncak strip $peakText",
            )
        } catch (_: CancellationException) {
            BatchExecutionOutcome.Cancelled
        } catch (t: Throwable) {
            BatchExecutionOutcome.Failed(t.message ?: "Gagal mencetak ${doc.title}.")
        }
    }
}

/**
 * Sequential batch print queue manager supporting mixed PDF, Photo, Office, and Resi documents
 * with live per-item progress, independent per-item cancellation, and full queue cancellation.
 */
class BatchPrintQueueManager(
    private val workspace: DocumentWorkspace,
    private val historyRepository: HistoryRepository,
    private val executor: BatchItemExecutor,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    constructor(
        context: Context,
        workspace: DocumentWorkspace,
        historyRepository: HistoryRepository,
        hardwareSessionManager: HardwareSessionManager,
    ) : this(
        workspace = workspace,
        historyRepository = historyRepository,
        executor = DefaultBatchItemExecutor(hardwareSessionManager),
    )

    private val _uiState = MutableStateFlow(BatchQueueUiState())
    val uiState: StateFlow<BatchQueueUiState> = _uiState.asStateFlow()

    private var batchJob: Job? = null
    private var currentItemJob: Job? = null

    @Volatile
    private var cancelledByUserItemId: String? = null

    @Volatile
    private var cancelAllRequested: Boolean = false

    fun enqueueDocuments(
        documents: List<PrintDocument>,
        defaultPaperSize: PaperSize = PaperSize.A4,
        defaultColorMode: PrintColorMode = PrintColorMode.COLOR,
        defaultQuality: PrintQuality = PrintQuality.STANDARD,
        overrideConfig: PrintConfig? = null,
    ): List<BatchPrintItem> {
        if (documents.isEmpty()) return emptyList()
        val newItems = documents.map { doc ->
            workspace.protectJob(doc.workspaceJobId)
            val cfg = overrideConfig ?: defaultConfigForDocument(
                document = doc,
                defaultPaperSize = defaultPaperSize,
                defaultColorMode = defaultColorMode,
                defaultQuality = defaultQuality,
            )
            BatchPrintItem(
                document = doc,
                config = cfg,
                status = BatchItemStatus.QUEUED,
                progress = 0f,
                statusMessage = "Menunggu antrean • ${cfg.paperSize.displayName} • ${cfg.copies}×",
            )
        }
        _uiState.update { state ->
            state.copy(
                items = state.items + newItems,
                lastBannerMessage = if (newItems.size == 1) {
                    "\"${newItems.first().document.title}\" ditambahkan ke Antrean Cetak Massal."
                } else {
                    "${newItems.size} berkas ditambahkan ke Antrean Cetak Massal."
                },
            )
        }
        return newItems
    }

    fun updateItemConfig(
        itemId: String,
        transform: (PrintConfig) -> PrintConfig,
    ) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == itemId && item.status == BatchItemStatus.QUEUED) {
                        val updatedCfg = transform(item.config)
                        item.copy(
                            config = updatedCfg,
                            statusMessage = "Menunggu antrean • ${updatedCfg.paperSize.displayName} • ${updatedCfg.copies}×",
                        )
                    } else {
                        item
                    }
                },
            )
        }
    }

    fun moveItem(itemId: String, delta: Int) {
        _uiState.update { state ->
            val current = state.items.toMutableList()
            val index = current.indexOfFirst { it.id == itemId }
            if (index < 0) return@update state
            val target = (index + delta).coerceIn(0, current.lastIndex)
            if (index == target) return@update state
            val item = current[index]
            val targetItem = current[target]
            if (item.status == BatchItemStatus.PRINTING || targetItem.status == BatchItemStatus.PRINTING) {
                return@update state
            }
            current.removeAt(index)
            current.add(target, item)
            state.copy(items = current)
        }
    }

    fun retryItem(itemId: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == itemId &&
                        (item.status == BatchItemStatus.CANCELLED || item.status == BatchItemStatus.FAILED)
                    ) {
                        workspace.protectJob(item.document.workspaceJobId)
                        item.copy(
                            status = BatchItemStatus.QUEUED,
                            progress = 0f,
                            errorMessage = null,
                            statusMessage = "Menunggu antrean • ${item.config.paperSize.displayName} • ${item.config.copies}×",
                        )
                    } else {
                        item
                    }
                },
            )
        }
    }

    fun cancelItem(itemId: String) {
        val target = _uiState.value.items.firstOrNull { it.id == itemId } ?: return
        when (target.status) {
            BatchItemStatus.QUEUED -> {
                _uiState.update { state ->
                    state.copy(
                        items = state.items.map { item ->
                            if (item.id == itemId) {
                                item.copy(
                                    status = BatchItemStatus.CANCELLED,
                                    progress = 0f,
                                    statusMessage = "Dibatalkan dari antrean",
                                )
                            } else {
                                item
                            }
                        },
                        lastBannerMessage = "\"${target.document.title}\" dibatalkan dari antrean.",
                    )
                }
            }
            BatchItemStatus.PRINTING -> {
                cancelledByUserItemId = itemId
                currentItemJob?.cancel()
            }
            else -> Unit
        }
    }

    fun removeItem(itemId: String) {
        val target = _uiState.value.items.firstOrNull { it.id == itemId } ?: return
        if (target.status == BatchItemStatus.PRINTING) {
            cancelItem(itemId)
            return
        }
        val remaining = _uiState.value.items.filterNot { it.id == itemId }
        val jobId = target.document.workspaceJobId
        if (jobId != null && remaining.none { it.document.workspaceJobId == jobId }) {
            workspace.unprotectJob(jobId)
        }
        _uiState.update { it.copy(items = remaining) }
    }

    fun clearFinishedItems() {
        val current = _uiState.value.items
        val kept = current.filter {
            it.status == BatchItemStatus.QUEUED || it.status == BatchItemStatus.PRINTING
        }
        current.filterNot { it in kept }.forEach { removed ->
            val jobId = removed.document.workspaceJobId
            if (jobId != null && kept.none { it.document.workspaceJobId == jobId }) {
                workspace.unprotectJob(jobId)
            }
        }
        _uiState.update { it.copy(items = kept) }
    }

    fun clearAllNonPrinting() {
        if (_uiState.value.isRunning) {
            cancelAll()
        }
        val kept = _uiState.value.items.filter { it.status == BatchItemStatus.PRINTING }
        _uiState.value.items.filterNot { it in kept }.forEach { item ->
            workspace.unprotectJob(item.document.workspaceJobId)
        }
        _uiState.update { it.copy(items = kept) }
    }

    fun startBatch(
        printerProfile: PrinterProfile,
        hardwarePrinter: DiscoveredPrinter?,
        onCacheUpdated: () -> Unit = {},
    ) {
        if (_uiState.value.isRunning) return
        if (_uiState.value.queuedCount == 0) {
            _uiState.update {
                it.copy(lastBannerMessage = "Tambahkan atau ulangi berkas yang berstatus Menunggu terlebih dahulu.")
            }
            return
        }

        val printerLabel = hardwarePrinter?.takeIf { !it.isSimulation }?.displayName
            ?: printerProfile.displayName

        cancelAllRequested = false
        cancelledByUserItemId = null

        batchJob = scope.launch {
            _uiState.update {
                it.copy(
                    isRunning = true,
                    activePrinterName = printerLabel,
                    lastBannerMessage = null,
                )
            }

            try {
                while (!cancelAllRequested && isActive) {
                    val nextItem = _uiState.value.items.firstOrNull { it.status == BatchItemStatus.QUEUED }
                        ?: break

                    _uiState.update { state ->
                        state.copy(
                            currentItemId = nextItem.id,
                            items = state.items.map { item ->
                                if (item.id == nextItem.id) {
                                    item.copy(
                                        status = BatchItemStatus.PRINTING,
                                        progress = 0.05f,
                                        statusMessage = "Menyiapkan cetak ke $printerLabel...",
                                        errorMessage = null,
                                    )
                                } else {
                                    item
                                }
                            },
                        )
                    }

                    val outcome = runSingleItem(nextItem, printerProfile, hardwarePrinter)
                    val wasCancelledIndividually = cancelledByUserItemId == nextItem.id
                    cancelledByUserItemId = null

                    when (outcome) {
                        is BatchExecutionOutcome.Success -> {
                            withContext(Dispatchers.IO) {
                                historyRepository.recordCompletedPrint(
                                    document = nextItem.document,
                                    printerName = outcome.printerName,
                                    config = nextItem.config,
                                    copies = nextItem.config.copies,
                                    totalPagesPrinted = outcome.totalPagesPrinted,
                                    wasDuplex = false,
                                )
                            }
                            _uiState.update { state ->
                                state.copy(
                                    items = state.items.map { item ->
                                        if (item.id == nextItem.id) {
                                            item.copy(
                                                status = BatchItemStatus.COMPLETED,
                                                progress = 1f,
                                                statusMessage = outcome.detailMessage,
                                            )
                                        } else {
                                            item
                                        }
                                    },
                                )
                            }
                        }

                        is BatchExecutionOutcome.Cancelled -> {
                            _uiState.update { state ->
                                state.copy(
                                    items = state.items.map { item ->
                                        if (item.id == nextItem.id) {
                                            item.copy(
                                                status = BatchItemStatus.CANCELLED,
                                                progress = 0f,
                                                statusMessage = if (wasCancelledIndividually) {
                                                    "Dibatalkan pengguna — lanjut ke antrean berikutnya"
                                                } else {
                                                    "Dibatalkan"
                                                },
                                            )
                                        } else {
                                            item
                                        }
                                    },
                                )
                            }
                            if (cancelAllRequested) break
                        }

                        is BatchExecutionOutcome.Failed -> {
                            _uiState.update { state ->
                                state.copy(
                                    items = state.items.map { item ->
                                        if (item.id == nextItem.id) {
                                            item.copy(
                                                status = BatchItemStatus.FAILED,
                                                progress = 0f,
                                                statusMessage = "Gagal dicetak",
                                                errorMessage = outcome.message,
                                            )
                                        } else {
                                            item
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            } finally {
                val finalItems = _uiState.value.items
                val doneCount = finalItems.count { it.status == BatchItemStatus.COMPLETED }
                val banner = when {
                    cancelAllRequested -> "Antrean cetak massal dibatalkan."
                    doneCount > 0 -> "Cetak massal selesai: $doneCount dari ${finalItems.size} berkas tercetak."
                    else -> null
                }
                _uiState.update { state ->
                    state.copy(
                        isRunning = false,
                        currentItemId = null,
                        lastBannerMessage = banner,
                    )
                }
                cancelAllRequested = false
                onCacheUpdated()
            }
        }
    }

    fun cancelAll() {
        cancelAllRequested = true
        currentItemJob?.cancel()
        batchJob?.cancel()
        _uiState.update { state ->
            state.copy(
                isRunning = false,
                currentItemId = null,
                items = state.items.map { item ->
                    if (item.status == BatchItemStatus.QUEUED || item.status == BatchItemStatus.PRINTING) {
                        item.copy(
                            status = BatchItemStatus.CANCELLED,
                            progress = 0f,
                            statusMessage = "Dibatalkan bersama antrean",
                        )
                    } else {
                        item
                    }
                },
                lastBannerMessage = "Seluruh antrean cetak massal dibatalkan.",
            )
        }
    }

    fun dismissBannerMessage() {
        _uiState.update { it.copy(lastBannerMessage = null) }
    }

    private suspend fun runSingleItem(
        item: BatchPrintItem,
        printerProfile: PrinterProfile,
        hardwarePrinter: DiscoveredPrinter?,
    ): BatchExecutionOutcome = coroutineScope {
        var result: BatchExecutionOutcome = BatchExecutionOutcome.Cancelled
        val job = launch {
            result = try {
                executor.printItem(
                    item = item,
                    printerProfile = printerProfile,
                    hardwarePrinter = hardwarePrinter,
                ) { progress, message ->
                    _uiState.update { state ->
                        state.copy(
                            items = state.items.map { current ->
                                if (current.id == item.id && current.status == BatchItemStatus.PRINTING) {
                                    current.copy(
                                        progress = progress.coerceIn(0f, 1f),
                                        statusMessage = message,
                                    )
                                } else {
                                    current
                                }
                            },
                        )
                    }
                }
            } catch (_: CancellationException) {
                BatchExecutionOutcome.Cancelled
            } catch (t: Throwable) {
                BatchExecutionOutcome.Failed(t.message ?: "Gagal memproses item cetak.")
            }
        }
        currentItemJob = job
        job.join()
        currentItemJob = null
        result
    }

    private fun defaultConfigForDocument(
        document: PrintDocument,
        defaultPaperSize: PaperSize,
        defaultColorMode: PrintColorMode,
        defaultQuality: PrintQuality,
    ): PrintConfig {
        val paper = when {
            document.nativePaperSize == PaperSize.A6 -> PaperSize.A6
            document.nativePaperSize == PaperSize.THERMAL_58 -> PaperSize.THERMAL_58
            document.nativePaperSize == PaperSize.THERMAL_80 -> PaperSize.THERMAL_80
            document.isF4Aspect -> PaperSize.F4
            else -> defaultPaperSize
        }
        val quality = if (document.sourceType == DocumentSourceType.PHOTO) {
            PrintQuality.SHARP_PHOTO
        } else {
            defaultQuality
        }
        return PrintConfig(
            paperSize = paper,
            colorMode = defaultColorMode,
            quality = quality,
        )
    }
}
