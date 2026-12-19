package com.massbim.massprint.ui.scan

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Scanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.scanner.NormalizedPoint
import com.massbim.massprint.scanner.PendingScanEdit
import com.massbim.massprint.scanner.ScanFilterMode
import com.massbim.massprint.scanner.ScanInputTab
import com.massbim.massprint.scanner.ScanViewModel
import com.massbim.massprint.scanner.ScanWorkflowStage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScanTabScreen(
    scanViewModel: ScanViewModel,
    onOpenScannedInPreview: (PrintDocument) -> Unit,
    onAddScannedToBatch: (PrintDocument) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uiState by scanViewModel.uiState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(JustInTimePermissionHelper.hasCameraPermission(context))
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            onShowMessage("Izin kamera ditolak. Anda tetap bisa memilih foto dokumen dari Galeri.")
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scanViewModel.onGalleryUriSelected(uri)
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) {
            scanViewModel.saveScannedPdfToUri(uri) { msg ->
                onShowMessage(msg)
            }
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            onShowMessage(msg)
            scanViewModel.dismissStatus()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (uiState.stage) {
            ScanWorkflowStage.CAPTURE -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            ScanInputTab.entries.forEachIndexed { index, tab ->
                                SegmentedButton(
                                    selected = uiState.inputTab == tab,
                                    onClick = { scanViewModel.selectInputTab(tab) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ScanInputTab.entries.size,
                                    ),
                                    icon = {
                                        SegmentedButtonDefaults.Icon(active = uiState.inputTab == tab) {
                                            Icon(
                                                imageVector = if (tab == ScanInputTab.CAMERA) {
                                                    Icons.Filled.CameraAlt
                                                } else {
                                                    Icons.Filled.Scanner
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("scan_mode_${tab.name.lowercase()}"),
                                ) {
                                    Text(tab.label, maxLines = 1)
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        if (uiState.inputTab == ScanInputTab.HARDWARE_ESCL) {
                            HardwareScannerStage(
                                uiState = uiState,
                                onScanWifi = scanViewModel::scanHardwareWifiScanners,
                                onRefreshUsb = scanViewModel::refreshHardwareUsbScanners,
                                onRequestUsbPermission = scanViewModel::requestHardwareUsbPermission,
                                onAddManualWifi = scanViewModel::addManualEsclWifiScanner,
                                onSelectScanner = scanViewModel::selectHardwareScanner,
                                onRefreshCapabilities = scanViewModel::refreshSelectedScannerCapabilities,
                                onSelectInputSource = scanViewModel::updateHardwareInputSource,
                                onSelectColorMode = scanViewModel::updateHardwareColorMode,
                                onSelectResolution = scanViewModel::updateHardwareResolution,
                                onSelectPaperSize = scanViewModel::setTargetPaperSize,
                                onStartScan = scanViewModel::startHardwareScan,
                                onCancelScan = scanViewModel::cancelHardwareScan,
                                onOpenReview = scanViewModel::openReviewPages,
                                onShowMessage = onShowMessage,
                            )
                        } else if (!hasCameraPermission) {
                            CameraPermissionPromptView(
                                scannedPageCount = uiState.scannedPages.size,
                                onRequestPermission = {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                onPickFromGallery = {
                                    galleryPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                onOpenReview = scanViewModel::openReviewPages,
                            )
                        } else {
                            CameraScannerViewfinderStage(
                                torchEnabled = uiState.torchEnabled,
                                liveDetectedQuad = uiState.liveDetectedQuad,
                                scannedPageCount = uiState.scannedPages.size,
                                scanViewModel = scanViewModel,
                                onToggleTorch = scanViewModel::toggleTorch,
                                onOpenGallery = {
                                    galleryPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                onOpenReview = scanViewModel::openReviewPages,
                                onCaptureError = { msg -> onShowMessage(msg) },
                            )
                        }
                    }
                }
            }

            ScanWorkflowStage.CROP_EDIT -> {
                BackHandler {
                    scanViewModel.cancelCropAndReturn()
                }
                val edit = uiState.pendingEdit
                if (edit != null) {
                    ScanCropAndFilterStage(
                        edit = edit,
                        onCornerMoved = scanViewModel::updatePendingCorner,
                        onCornerDragFinished = scanViewModel::commitCornerGesture,
                        onSelectFilter = scanViewModel::setPendingFilterMode,
                        onRotate90 = scanViewModel::rotatePending90,
                        onResetAuto = scanViewModel::resetPendingQuadToAuto,
                        onExpandFull = scanViewModel::expandPendingQuadToFull,
                        onCancel = scanViewModel::cancelCropAndReturn,
                        onConfirm = scanViewModel::confirmPendingPage,
                    )
                }
            }

            ScanWorkflowStage.REVIEW_PAGES -> {
                BackHandler(enabled = uiState.scannedPages.isNotEmpty()) {
                    scanViewModel.startAddingAnotherPage()
                }
                ScanReviewPagesStage(
                    uiState = uiState,
                    onAddFromCamera = { scanViewModel.selectInputTab(ScanInputTab.CAMERA) },
                    onAddFromHardware = scanViewModel::startAddingFromHardwareScanner,
                    onAddFromGallery = {
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onEditPage = scanViewModel::editExistingPage,
                    onMovePage = scanViewModel::movePage,
                    onRemovePage = scanViewModel::removePage,
                    onSelectPaper = scanViewModel::setTargetPaperSize,
                    onClearSession = scanViewModel::clearSession,
                    onSavePdf = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        savePdfLauncher.launch("Scan_MassPrint_$stamp.pdf")
                    },
                    onPreviewAndPrint = {
                        scanViewModel.exportToPdfDocument { doc ->
                            onOpenScannedInPreview(doc)
                        }
                    },
                    onSendToBatch = {
                        scanViewModel.exportToPdfDocument { doc ->
                            onAddScannedToBatch(doc)
                        }
                    },
                )
            }
        }

        if (uiState.isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    tonalElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(36.dp))
                        Text(
                            text = uiState.busyMessage.ifBlank { "Memproses hasil scan..." },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }

    uiState.errorMessage?.let { err ->
        AlertDialog(
            onDismissRequest = scanViewModel::dismissError,
            title = { Text("Kendala Pemindai Dokumen") },
            text = { Text(err) },
            confirmButton = {
                Button(onClick = scanViewModel::dismissError) {
                    Text("Mengerti")
                }
            },
        )
    }
}

@Composable
private fun CameraPermissionPromptView(
    scannedPageCount: Int,
    onRequestPermission: () -> Unit,
    onPickFromGallery: () -> Unit,
    onOpenReview: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 480.dp),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Filled.DocumentScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(16.dp)
                            .size(36.dp),
                    )
                }

                Text(
                    text = "Scan Dokumen Langsung dari Kamera",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = "Mass Print memproses tepi kertas, meratakan perspektif, dan menjernihkan tulisan 100% langsung di HP Anda—tanpa unggah ke server dan bebas layanan tambahan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("scan_request_permission_button"),
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Izinkan Akses Kamera")
                }

                OutlinedButton(
                    onClick = onPickFromGallery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("scan_pick_gallery_button"),
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Atau Pindai Foto dari Galeri")
                }

                if (scannedPageCount > 0) {
                    FilledTonalButton(
                        onClick = onOpenReview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight),
                    ) {
                        Text("Lihat $scannedPageCount Halaman Tersimpan")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanCropAndFilterStage(
    edit: PendingScanEdit,
    onCornerMoved: (Int, NormalizedPoint) -> Unit,
    onCornerDragFinished: () -> Unit,
    onSelectFilter: (ScanFilterMode) -> Unit,
    onRotate90: () -> Unit,
    onResetAuto: () -> Unit,
    onExpandFull: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    var showProcessedPreview by remember(edit.rawFilePath) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Batal")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !showProcessedPreview,
                        onClick = { showProcessedPreview = false },
                        label = { Text("4 Titik Sudut") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = showProcessedPreview,
                        onClick = { showProcessedPreview = true },
                        label = { Text("Hasil Jernih") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (showProcessedPreview && edit.filteredPreviewBitmap != null && !edit.filteredPreviewBitmap.isRecycled) {
                val bmp = edit.filteredPreviewBitmap
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0B1120)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = imgBmp,
                        contentDescription = "Pratinjau dokumen yang sudah diratakan dan dijernihkan",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                    )
                }
            } else {
                QuadCropEditor(
                    bitmap = edit.rawPreviewBitmap,
                    quad = edit.quad,
                    onCornerMoved = onCornerMoved,
                    onCornerDragFinished = onCornerDragFinished,
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ScanFilterMode.entries) { mode ->
                        FilterChip(
                            selected = edit.filterMode == mode,
                            onClick = {
                                onSelectFilter(mode)
                                showProcessedPreview = true
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.AutoFixHigh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(mode.label) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("scan_filter_chip_${mode.name.lowercase()}"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = {
                            onRotate90()
                            showProcessedPreview = true
                        },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("Putar 90°") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("scan_rotate_button"),
                    )
                    if (!showProcessedPreview) {
                        AssistChip(
                            onClick = onResetAuto,
                            label = { Text("Otomatis") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        AssistChip(
                            onClick = onExpandFull,
                            leadingIcon = {
                                Icon(Icons.Filled.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            label = { Text("Penuh") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("scan_confirm_page_button"),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Simpan Halaman")
                    }
                }
            }
        }
    }
}
