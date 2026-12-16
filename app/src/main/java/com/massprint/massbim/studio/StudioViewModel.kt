package com.massprint.massbim.studio

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.massprint.massbim.converter.ImportOutcome
import com.massprint.massbim.core.workspace.AppServices
import com.massprint.massbim.core.workspace.PrintDocument
import com.massprint.massbim.core.workspace.PrinterProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KtpEditorState(
    val frontSource: StudioSourceInput? = null,
    val backSource: StudioSourceInput? = null,
    val frontTransform: FrameTransformState = FrameTransformState(),
    val backTransform: FrameTransformState = FrameTransformState(),
    val editingBackSide: Boolean = false,
    val arrangement: KtpArrangement = KtpArrangement.STACKED_VERTICAL,
    val includeCropMarks: Boolean = true,
)

data class PasFotoEditorState(
    val photoSource: StudioSourceInput? = null,
    val transform: FrameTransformState = FrameTransformState(),
    val size: PasFotoSize = PasFotoSize.SIZE_3X4,
    val count: Int = 4,
    val includeCropMarks: Boolean = true,
)

data class ResiEditorState(
    val items: List<ResiPagePreview> = emptyList(),
    val targetLayout: ResiTargetLayout = ResiTargetLayout.A6_SINGLE,
    val autoTrimEnabled: Boolean = true,
    val isImporting: Boolean = false,
)

data class NozzleEditorState(
    val mode: NozzleTestMode = NozzleTestMode.ALL_CMYK,
    val includeAlignmentGrid: Boolean = true,
)

data class StudioUiState(
    val ktp: KtpEditorState = KtpEditorState(),
    val pasFoto: PasFotoEditorState = PasFotoEditorState(),
    val resi: ResiEditorState = ResiEditorState(),
    val nozzle: NozzleEditorState = NozzleEditorState(),
    val isGeneratingPdf: Boolean = false,
    val generatingMessage: String = "",
    val errorMessage: String? = null,
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val workspace = AppServices.workspace(application)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    // --- KTP / Kartu Bolak-Balik ---

    fun setKtpSide(editingBack: Boolean) {
        _uiState.update { it.copy(ktp = it.ktp.copy(editingBackSide = editingBack)) }
    }

    fun setKtpSource(isBack: Boolean, source: StudioSourceInput) {
        _uiState.update { state ->
            val updated = if (isBack) {
                state.ktp.copy(
                    backSource = source,
                    backTransform = FrameTransformState(),
                    editingBackSide = true,
                )
            } else {
                state.ktp.copy(
                    frontSource = source,
                    frontTransform = FrameTransformState(),
                    editingBackSide = false,
                )
            }
            state.copy(ktp = updated)
        }
    }

    fun updateKtpTransform(isBack: Boolean, transform: (FrameTransformState) -> FrameTransformState) {
        _uiState.update { state ->
            val updated = if (isBack) {
                state.ktp.copy(backTransform = transform(state.ktp.backTransform))
            } else {
                state.ktp.copy(frontTransform = transform(state.ktp.frontTransform))
            }
            state.copy(ktp = updated)
        }
    }

    fun setKtpArrangement(arrangement: KtpArrangement) {
        _uiState.update { it.copy(ktp = it.ktp.copy(arrangement = arrangement)) }
    }

    fun setKtpCropMarks(enabled: Boolean) {
        _uiState.update { it.copy(ktp = it.ktp.copy(includeCropMarks = enabled)) }
    }

    fun generateKtpPdf(onReady: (PrintDocument) -> Unit) {
        val ktp = _uiState.value.ktp
        val front = ktp.frontSource ?: run {
            _uiState.update { it.copy(errorMessage = "Pilih foto sisi depan kartu terlebih dahulu.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingPdf = true,
                    generatingMessage = "Menata kartu 85,6 × 53,98 mm ke PDF A4...",
                    errorMessage = null,
                )
            }
            val outcome = StudioPdfGenerator.generateKtpA4Pdf(
                context = getApplication(),
                workspace = workspace,
                frontSource = front,
                frontTransform = ktp.frontTransform,
                backSource = ktp.backSource,
                backTransform = ktp.backTransform,
                arrangement = ktp.arrangement,
                includeCropMarks = ktp.includeCropMarks,
            )
            handlePdfOutcome(outcome, onReady)
        }
    }

    // --- Pas Foto Otomatis ---

    fun setPasFotoSource(source: StudioSourceInput) {
        _uiState.update {
            it.copy(
                pasFoto = it.pasFoto.copy(
                    photoSource = source,
                    transform = FrameTransformState(),
                ),
            )
        }
    }

    fun updatePasFotoTransform(transform: (FrameTransformState) -> FrameTransformState) {
        _uiState.update {
            it.copy(pasFoto = it.pasFoto.copy(transform = transform(it.pasFoto.transform)))
        }
    }

    fun setPasFotoSize(size: PasFotoSize) {
        _uiState.update { it.copy(pasFoto = it.pasFoto.copy(size = size)) }
    }

    fun setPasFotoCount(count: Int) {
        _uiState.update { it.copy(pasFoto = it.pasFoto.copy(count = count.coerceIn(1, 12))) }
    }

    fun setPasFotoCropMarks(enabled: Boolean) {
        _uiState.update { it.copy(pasFoto = it.pasFoto.copy(includeCropMarks = enabled)) }
    }

    fun generatePasFotoPdf(onReady: (PrintDocument) -> Unit) {
        val pf = _uiState.value.pasFoto
        val source = pf.photoSource ?: run {
            _uiState.update { it.copy(errorMessage = "Pilih foto untuk pas foto terlebih dahulu.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingPdf = true,
                    generatingMessage = "Menyusun ${pf.count} pas foto ${pf.size.label} ke PDF A4...",
                    errorMessage = null,
                )
            }
            val outcome = StudioPdfGenerator.generatePasFotoPdf(
                context = getApplication(),
                workspace = workspace,
                photoSource = source,
                transform = pf.transform,
                size = pf.size,
                count = pf.count,
                includeCropMarks = pf.includeCropMarks,
            )
            handlePdfOutcome(outcome, onReady)
        }
    }

    // --- Potong & Cetak Label Resi Marketplace ---

    fun importResiUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    resi = it.resi.copy(isImporting = true),
                    errorMessage = null,
                )
            }
            val autoTrim = _uiState.value.resi.autoTrimEnabled
            val result = runCatching {
                StudioPdfGenerator.inspectResiSource(
                    context = getApplication(),
                    workspace = workspace,
                    uri = uri,
                    autoTrimEnabled = autoTrim,
                )
            }
            result.onSuccess { newItems ->
                _uiState.update { state ->
                    state.copy(
                        resi = state.resi.copy(
                            items = state.resi.items + newItems,
                            isImporting = false,
                        ),
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        resi = state.resi.copy(isImporting = false),
                        errorMessage = err.localizedMessage ?: "Gagal memuat berkas resi.",
                    )
                }
            }
        }
    }

    fun addSampleResi() {
        viewModelScope.launch {
            _uiState.update { it.copy(resi = it.resi.copy(isImporting = true), errorMessage = null) }
            val autoTrim = _uiState.value.resi.autoTrimEnabled
            runCatching {
                StudioPdfGenerator.createSampleResiPreview(workspace, autoTrimEnabled = autoTrim)
            }.onSuccess { sample ->
                _uiState.update { state ->
                    state.copy(
                        resi = state.resi.copy(
                            items = state.resi.items + sample,
                            isImporting = false,
                        ),
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        resi = state.resi.copy(isImporting = false),
                        errorMessage = err.localizedMessage ?: "Gagal membuat contoh resi.",
                    )
                }
            }
        }
    }

    fun removeResiItem(index: Int) {
        _uiState.update { state ->
            val updated = state.resi.items.filterIndexed { idx, _ -> idx != index }
            state.copy(resi = state.resi.copy(items = updated))
        }
    }

    fun clearResiItems() {
        _uiState.update { it.copy(resi = it.resi.copy(items = emptyList())) }
    }

    fun setResiTargetLayout(target: ResiTargetLayout) {
        _uiState.update { it.copy(resi = it.resi.copy(targetLayout = target)) }
    }

    fun setResiAutoTrim(enabled: Boolean) {
        _uiState.update { it.copy(resi = it.resi.copy(autoTrimEnabled = enabled)) }
        val currentItems = _uiState.value.resi.items
        if (currentItems.isNotEmpty()) {
            viewModelScope.launch {
                val updated = StudioPdfGenerator.recomputeTrimBounds(currentItems, enabled)
                _uiState.update { it.copy(resi = it.resi.copy(items = updated)) }
            }
        }
    }

    fun generateResiPdf(onReady: (PrintDocument) -> Unit) {
        val resi = _uiState.value.resi
        if (resi.items.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Impor PDF atau gambar resi terlebih dahulu.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingPdf = true,
                    generatingMessage = "Memotong tepi putih & menata resi (${resi.targetLayout.label})...",
                    errorMessage = null,
                )
            }
            val outcome = StudioPdfGenerator.generateResiPdf(
                workspace = workspace,
                items = resi.items,
                targetLayout = resi.targetLayout,
                autoTrimEnabled = resi.autoTrimEnabled,
            )
            handlePdfOutcome(outcome, onReady)
        }
    }

    // --- Cek Nozzle & Tes Cetak ---

    fun setNozzleMode(mode: NozzleTestMode) {
        _uiState.update { it.copy(nozzle = it.nozzle.copy(mode = mode)) }
    }

    fun setNozzleAlignmentGrid(enabled: Boolean) {
        _uiState.update { it.copy(nozzle = it.nozzle.copy(includeAlignmentGrid = enabled)) }
    }

    fun generateNozzlePdf(
        printer: PrinterProfile,
        onReady: (PrintDocument) -> Unit,
    ) {
        val nozzle = _uiState.value.nozzle
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingPdf = true,
                    generatingMessage = "Membuat pola garis CMYK & uji teks presisi...",
                    errorMessage = null,
                )
            }
            val outcome = StudioPdfGenerator.generateNozzleCheckPdf(
                workspace = workspace,
                mode = nozzle.mode,
                includeAlignmentGrid = nozzle.includeAlignmentGrid,
                printerName = printer.displayName,
            )
            handlePdfOutcome(outcome, onReady)
        }
    }

    private fun handlePdfOutcome(
        outcome: ImportOutcome,
        onReady: (PrintDocument) -> Unit,
    ) {
        when (outcome) {
            is ImportOutcome.Success -> {
                _uiState.update { it.copy(isGeneratingPdf = false, generatingMessage = "") }
                onReady(outcome.document)
            }
            is ImportOutcome.Error -> {
                _uiState.update {
                    it.copy(
                        isGeneratingPdf = false,
                        generatingMessage = "",
                        errorMessage = outcome.message,
                    )
                }
            }
            is ImportOutcome.PasswordRequired -> {
                _uiState.update {
                    it.copy(
                        isGeneratingPdf = false,
                        generatingMessage = "",
                        errorMessage = "PDF terkunci kata sandi.",
                    )
                }
            }
        }
    }
}
