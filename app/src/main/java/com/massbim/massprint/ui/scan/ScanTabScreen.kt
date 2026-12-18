package com.massbim.massprint.ui.scan

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.scanner.DetectedQuad
import com.massbim.massprint.scanner.PendingScanEdit
import com.massbim.massprint.scanner.ScanDocumentAlgorithms
import com.massbim.massprint.scanner.ScanFilterMode
import com.massbim.massprint.scanner.ScanInputTab
import com.massbim.massprint.scanner.ScanUiState
import com.massbim.massprint.scanner.ScanViewModel
import com.massbim.massprint.scanner.ScanWorkflowStage
import com.massbim.massprint.scanner.ScannedPageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
private fun CameraScannerViewfinderStage(
    torchEnabled: Boolean,
    liveDetectedQuad: DetectedQuad?,
    scannedPageCount: Int,
    scanViewModel: ScanViewModel,
    onToggleTorch: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenReview: () -> Unit,
    onCaptureError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accessibility = LocalAccessibilityConfig.current

    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var tapFocusOffset by remember { mutableStateOf<Offset?>(null) }

    val coordinateTransformer = remember { MutableCoordinateTransformer() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val previewUseCase = remember {
        Preview.Builder().build().apply {
            setSurfaceProvider { request -> surfaceRequest = request }
        }
    }
    val imageCaptureUseCase = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val imageAnalysisUseCase = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
    }

    LaunchedEffect(lifecycleOwner) {
        runCatching {
            val provider = awaitCameraProvider(context)
            imageAnalysisUseCase.setAnalyzer(analysisExecutor) { proxy ->
                proxy.use { img ->
                    if (img.planes.isNotEmpty()) {
                        val yPlane = img.planes[0]
                        val downscaled = ScanDocumentAlgorithms.downscaleYPlaneBuffer(
                            yBuffer = yPlane.buffer,
                            srcWidth = img.width,
                            srcHeight = img.height,
                            rowStride = yPlane.rowStride,
                            pixelStride = yPlane.pixelStride,
                            targetMaxDim = 160,
                        )
                        scanViewModel.onLiveFrameLuma(
                            luma = downscaled.luma,
                            width = downscaled.width,
                            height = downscaled.height,
                            rotationDegrees = img.imageInfo.rotationDegrees,
                        )
                    }
                }
            }

            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            if (provider.hasCamera(selector)) {
                provider.unbindAll()
                val cam = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    previewUseCase,
                    imageCaptureUseCase,
                    imageAnalysisUseCase,
                )
                boundCamera = cam
                hasFlashUnit = cam.cameraInfo.hasFlashUnit()
            } else {
                onCaptureError("Kamera belakang tidak tersedia di perangkat ini. Gunakan tombol Galeri.")
            }
        }.onFailure { err ->
            onCaptureError(err.message ?: "Gagal membuka kamera perangkat.")
        }
    }

    LaunchedEffect(boundCamera, torchEnabled, hasFlashUnit) {
        if (hasFlashUnit) {
            try { boundCamera?.cameraControl?.enableTorch(torchEnabled) } catch (_: Throwable) {}
        }
    }

    LaunchedEffect(tapFocusOffset) {
        if (tapFocusOffset != null) {
            delay(950)
            tapFocusOffset = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { imageAnalysisUseCase.clearAnalyzer() } catch (_: Throwable) {}
            try { analysisExecutor.shutdown() } catch (_: Throwable) {}
            try { boundCamera?.cameraControl?.enableTorch(false) } catch (_: Throwable) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val activeRequest = surfaceRequest
            if (activeRequest != null) {
                CameraXViewfinder(
                    surfaceRequest = activeRequest,
                    coordinateTransformer = coordinateTransformer,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(activeRequest, boundCamera) {
                            detectTapGestures { offset ->
                                tapFocusOffset = offset
                                val control = boundCamera?.cameraControl ?: return@detectTapGestures
                                try {
                                    val surfaceCoords = with(coordinateTransformer) { offset.transform() }
                                    val point = SurfaceOrientedMeteringPointFactory(
                                        activeRequest.resolution.width.toFloat(),
                                        activeRequest.resolution.height.toFloat(),
                                    ).createPoint(surfaceCoords.x, surfaceCoords.y)
                                    control.startFocusAndMetering(
                                        FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).build(),
                                    )
                                } catch (_: Throwable) {}
                            }
                        },
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Menyiapkan pratinjau kamera...",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            // Live edge-detection quad + tap-to-focus ring overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val quad = liveDetectedQuad
                if (quad != null) {
                    val pts = quad.corners().map { pt ->
                        Offset(pt.x * size.width, pt.y * size.height)
                    }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(
                        path = path,
                        color = CrispTeal.copy(alpha = 0.14f),
                    )
                    drawPath(
                        path = path,
                        color = CrispTeal,
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }

                tapFocusOffset?.let { focus ->
                    drawCircle(
                        color = Color.White,
                        radius = 28.dp.toPx(),
                        center = focus,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }

            // Top overlay instruction & flash chip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                ) {
                    Text(
                        text = if (liveDetectedQuad != null) {
                            "Dokumen terdeteksi • Ketuk fokus atau jepret"
                        } else {
                            "Arahkan ke dokumen • Ketuk layar untuk fokus"
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                if (hasFlashUnit) {
                    Surface(
                        onClick = onToggleTorch,
                        shape = CircleShape,
                        color = if (torchEnabled) CrispTeal else Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("scan_torch_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = if (torchEnabled) "Matikan lampu kilat" else "Nyalakan lampu kilat",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }

        // Bottom camera control bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onOpenGallery,
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("scan_gallery_shortcut_button"),
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Galeri")
                }

                // Shutter button (72dp ergonomic capture target)
                Surface(
                    onClick = {
                        val outFile = scanViewModel.createCaptureTempFile()
                        val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                        imageCaptureUseCase.takePicture(
                            opts,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                    scanViewModel.onCameraPhotoCaptured(outFile)
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    if (outFile.exists()) outFile.delete()
                                    onCaptureError(exception.message ?: "Gagal mengambil foto dokumen.")
                                }
                            },
                        )
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(4.dp, MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .size(72.dp)
                        .semantics(mergeDescendants = true) {}
                        .testTag("scan_shutter_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = "Jepret foto dokumen",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                if (scannedPageCount > 0) {
                    FilledTonalButton(
                        onClick = onOpenReview,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("scan_review_count_button"),
                    ) {
                        Text("$scannedPageCount Hal →")
                    }
                } else {
                    Spacer(Modifier.size(width = 88.dp, height = 48.dp))
                }
            }
        }
    }
}

private suspend fun awaitCameraProvider(context: android.content.Context): ProcessCameraProvider {
    return suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { if (cont.isActive) cont.resume(it) }
                    .onFailure { if (cont.isActive) cont.resumeWithException(it) }
            },
            ContextCompat.getMainExecutor(context),
        )
    }
}

@Composable
private fun ScanCropAndFilterStage(
    edit: PendingScanEdit,
    onCornerMoved: (Int, com.massbim.massprint.scanner.NormalizedPoint) -> Unit,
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
        // Top preview / edit mode switch bar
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

        // Main crop editor or live filtered result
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

        // Filter chips + rotate + geometry shortcuts + confirm CTA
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

@Composable
private fun ScanReviewPagesStage(
    uiState: ScanUiState,
    onAddFromCamera: () -> Unit,
    onAddFromHardware: () -> Unit,
    onAddFromGallery: () -> Unit,
    onEditPage: (String) -> Unit,
    onMovePage: (String, Int) -> Unit,
    onRemovePage: (String) -> Unit,
    onSelectPaper: (PaperSize) -> Unit,
    onClearSession: () -> Unit,
    onSavePdf: () -> Unit,
    onPreviewAndPrint: () -> Unit,
    onSendToBatch: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    val paperOptions = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6)

    Column(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("scan_review_grid"),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hasil Scan (${uiState.scannedPages.size} Halaman)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Gabungkan hasil Kamera & Scanner Hardware jadi PDF siap cetak.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = onClearSession,
                                modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                            ) {
                                Text("Ulangi")
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            paperOptions.forEach { size ->
                                FilterChip(
                                    selected = uiState.targetPaperSize == size,
                                    onClick = { onSelectPaper(size) },
                                    label = { Text("Kertas ${size.displayName}") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onAddFromCamera,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("scan_add_more_button"),
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Kamera", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onAddFromHardware,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("scan_add_hardware_button"),
                            ) {
                                Icon(Icons.Filled.Scanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Scanner", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onAddFromGallery,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight),
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Galeri", maxLines = 1)
                            }
                        }
                    }
                }
            }

            itemsIndexed(uiState.scannedPages, key = { _, p -> p.id }) { index, page ->
                ScannedPageThumbnailCard(
                    index = index,
                    totalCount = uiState.scannedPages.size,
                    page = page,
                    onEdit = { onEditPage(page.id) },
                    onMovePrev = { onMovePage(page.id, -1) },
                    onMoveNext = { onMovePage(page.id, 1) },
                    onDelete = { onRemovePage(page.id) },
                )
            }
        }

        // Bottom PDF export actions
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onPreviewAndPrint,
                    enabled = uiState.scannedPages.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("scan_export_preview_button"),
                ) {
                    Icon(Icons.Filled.Print, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Buat PDF & Pratinjau Cetak")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onSavePdf,
                        enabled = uiState.scannedPages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("scan_export_save_button"),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Simpan PDF")
                    }
                    FilledTonalButton(
                        onClick = onSendToBatch,
                        enabled = uiState.scannedPages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("scan_export_batch_button"),
                    ) {
                        Icon(Icons.Filled.Queue, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("+ Massal")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannedPageThumbnailCard(
    index: Int,
    totalCount: Int,
    page: ScannedPageItem,
    onEdit: () -> Unit,
    onMovePrev: () -> Unit,
    onMoveNext: () -> Unit,
    onDelete: () -> Unit,
) {
    val thumb by produceState<Bitmap?>(initialValue = null, page.processedFilePath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(page.processedFilePath)
                if (!file.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while ((bounds.outWidth / sample) > 480 || (bounds.outHeight / sample) > 640) {
                    sample *= 2
                }
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
                )
            }.getOrNull()
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .background(Color.White, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumb
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = remember(bmp) { bmp.asImageBitmap() },
                        contentDescription = "Halaman scan ke-${index + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "#${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = page.filterMode.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row {
                    IconButton(
                        onClick = onMovePrev,
                        enabled = index > 0,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Geser halaman ke kiri",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onMoveNext,
                        enabled = index < totalCount - 1,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Geser halaman ke kanan",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Ubah potong atau filter halaman",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Hapus halaman",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
