package com.massbim.massprint.ui.scan

import android.content.Context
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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.scanner.DetectedQuad
import com.massbim.massprint.scanner.ScanDocumentAlgorithms
import com.massbim.massprint.scanner.ScanViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Composable
internal fun CameraScannerViewfinderStage(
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

private suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider {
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
