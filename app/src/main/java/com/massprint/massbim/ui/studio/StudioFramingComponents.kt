package com.massprint.massbim.ui.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.massprint.massbim.core.ui.theme.JetBrainsMonoFontFamily
import com.massprint.massbim.core.ui.theme.LocalAccessibilityConfig
import com.massprint.massbim.core.ui.theme.TruePaperBorder
import com.massprint.massbim.core.ui.theme.TruePaperWhite
import com.massprint.massbim.studio.FrameTransformState
import com.massprint.massbim.studio.NozzleTestLayoutSpec
import com.massprint.massbim.studio.PasFotoGridLayoutSpec
import com.massprint.massbim.studio.StudioPdfGenerator
import com.massprint.massbim.studio.StudioSourceInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun rememberStudioPreviewBitmap(
    source: StudioSourceInput?,
    isFrontKtpSample: Boolean = true,
    isPasFotoSample: Boolean = false,
): Bitmap? {
    val context = LocalContext.current
    var bitmap by remember(source) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(source, isFrontKtpSample, isPasFotoSample) {
        val loaded = withContext(Dispatchers.IO) {
            when (source) {
                null -> null
                is StudioSourceInput.SampleBuiltin -> {
                    if (isPasFotoSample) {
                        StudioPdfGenerator.createSamplePasFotoBitmap()
                    } else {
                        StudioPdfGenerator.createSampleKtpBitmap(isFront = isFrontKtpSample)
                    }
                }
                is StudioSourceInput.DeviceUri -> {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(source.uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                        val maxSide = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                        var sample = 1
                        while (maxSide / sample > 1200) sample *= 2
                        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                        context.contentResolver.openInputStream(source.uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, decodeOpts)
                        }
                    }.getOrNull()
                }
            }
        }
        val prev = bitmap
        bitmap = loaded
        if (prev != null && prev !== loaded && !prev.isRecycled) {
            prev.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }
    return bitmap
}

@Composable
fun InteractivePhotoFrameBox(
    previewBitmap: Bitmap?,
    targetAspectRatio: Float,
    transform: FrameTransformState,
    emptyHint: String,
    frameBadgeLabel: String,
    onTransformChange: ((FrameTransformState) -> FrameTransformState) -> Unit,
    onPickImageClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    val animatedAspect by animateFloatAsState(
        targetValue = targetAspectRatio.coerceIn(0.45f, 2.0f),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "studio_frame_aspect",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = TruePaperWhite,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
                modifier = Modifier
                    .fillMaxWidth(if (animatedAspect >= 1f) 0.94f else 0.56f)
                    .aspectRatio(animatedAspect)
                    .onSizeChanged { boxSize = it }
                    .pointerInput(previewBitmap != null) {
                        if (previewBitmap == null) return@pointerInput
                        detectTransformGestures { _, pan, zoom, _ ->
                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                            onTransformChange { cur ->
                                val nextZoom = (cur.zoom * zoom).coerceIn(0.8f, 3.5f)
                                val nextX = (cur.offsetXFraction + pan.x / w).coerceIn(-0.6f, 0.6f)
                                val nextY = (cur.offsetYFraction + pan.y / h).coerceIn(-0.6f, 0.6f)
                                cur.copy(
                                    zoom = nextZoom,
                                    offsetXFraction = nextX,
                                    offsetYFraction = nextY,
                                )
                            }
                        }
                    },
            ) {
                if (previewBitmap != null && !previewBitmap.isRecycled) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = frameBadgeLabel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = transform.zoom
                                    scaleY = transform.zoom
                                    rotationZ = transform.rotationDegrees
                                    translationX = transform.offsetXFraction * boxSize.width
                                    translationY = transform.offsetYFraction * boxSize.height
                                },
                        )
                        // Rule-of-thirds / alignment guide overlay
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val lineColor = Color.White.copy(alpha = 0.45f)
                            drawLine(
                                color = lineColor,
                                start = Offset(size.width / 3f, 0f),
                                end = Offset(size.width / 3f, size.height),
                                strokeWidth = 1f,
                            )
                            drawLine(
                                color = lineColor,
                                start = Offset(size.width * 2f / 3f, 0f),
                                end = Offset(size.width * 2f / 3f, size.height),
                                strokeWidth = 1f,
                            )
                            drawLine(
                                color = lineColor,
                                start = Offset(0f, size.height / 2f),
                                end = Offset(size.width, size.height / 2f),
                                strokeWidth = 1f,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddPhotoAlternate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = emptyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onPickImageClick,
                            modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                        ) {
                            Text("Pilih Foto")
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(2.dp),
            ) {
                Text(
                    text = frameBadgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        // Accessible framing toolbar (Zoom -, Zoom +, Rotate 90°, Reset)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onTransformChange { it.copy(zoom = (it.zoom - 0.15f).coerceIn(0.8f, 3.5f)) }
                        },
                        enabled = previewBitmap != null,
                        modifier = Modifier.testTag("frame_zoom_out_button"),
                    ) {
                        Icon(Icons.Outlined.ZoomOut, contentDescription = "Perkecil")
                    }
                    Text(
                        text = "${(transform.zoom * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    IconButton(
                        onClick = {
                            onTransformChange { it.copy(zoom = (it.zoom + 0.15f).coerceIn(0.8f, 3.5f)) }
                        },
                        enabled = previewBitmap != null,
                        modifier = Modifier.testTag("frame_zoom_in_button"),
                    ) {
                        Icon(Icons.Outlined.ZoomIn, contentDescription = "Perbesar")
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onTransformChange { it.copy(rotationQuarterTurns = (it.rotationQuarterTurns + 1) % 4) }
                },
                enabled = previewBitmap != null,
                modifier = Modifier
                    .heightIn(min = accessibility.minButtonHeight)
                    .testTag("frame_rotate_90_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.RotateRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Putar 90°")
            }

            IconButton(
                onClick = { onTransformChange { FrameTransformState() } },
                enabled = previewBitmap != null,
                modifier = Modifier.testTag("frame_reset_button"),
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Reset Posisi")
            }
        }
    }
}

@Composable
fun PasFotoGridMiniPreview(
    spec: PasFotoGridLayoutSpec,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val border = MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(170.dp)
                .aspectRatio(spec.pageWidthPt.toFloat() / spec.pageHeightPt.toFloat())
                .background(TruePaperWhite, RoundedCornerShape(4.dp))
                .border(1.dp, TruePaperBorder, RoundedCornerShape(4.dp))
                .padding(4.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / spec.pageWidthPt.toFloat()
                val sy = size.height / spec.pageHeightPt.toFloat()
                spec.cells.filter { it.pageIndex == 0 }.forEach { cell ->
                    val r = cell.rect
                    val left = r.left * sx
                    val top = r.top * sy
                    val w = r.width * sx
                    val h = r.height * sy
                    drawRect(
                        color = primaryContainer,
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                    )
                    drawRect(
                        color = primary,
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        style = Stroke(width = 1.5f),
                    )
                }
                // Subtle page outline
                drawRect(
                    color = border.copy(alpha = 0.4f),
                    style = Stroke(width = 1f),
                )
            }
        }
    }
}

@Composable
fun NozzleLivePreviewCanvas(
    spec: NozzleTestLayoutSpec,
    modifier: Modifier = Modifier,
) {
    val borderColor = TruePaperBorder
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(250.dp)
                .aspectRatio(spec.pageWidthPt.toFloat() / spec.pageHeightPt.toFloat())
                .background(TruePaperWhite, RoundedCornerShape(4.dp))
                .border(1.dp, borderColor, RoundedCornerShape(4.dp))
                .padding(8.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / spec.pageWidthPt.toFloat()
                val sy = size.height / spec.pageHeightPt.toFloat()

                // Header accent bar
                drawRect(
                    color = Color(0xFF2563EB),
                    topLeft = Offset(36f * sx, 30f * sy),
                    size = Size((spec.pageWidthPt - 72f) * sx, 6f * sy),
                )

                spec.channelSections.forEach { section ->
                    val cColor = Color(section.channel.argbColor)
                    val r = section.staircaseRect
                    val boxTop = (r.top + 16f) * sy
                    val boxH = (r.height - 16f).coerceAtLeast(10f) * sy
                    drawRect(
                        color = borderColor,
                        topLeft = Offset(r.left * sx, boxTop),
                        size = Size(r.width * sx, boxH),
                        style = Stroke(width = 1f),
                    )
                    val steps = 16
                    val stepW = (r.width * sx) / steps.toFloat()
                    for (i in 0 until steps) {
                        val band = i % 4
                        val y = boxTop + (band + 0.5f) * (boxH / 4f)
                        drawLine(
                            color = cColor,
                            start = Offset(r.left * sx + i * stepW + 1f, y),
                            end = Offset(r.left * sx + (i + 0.85f) * stepW, y),
                            strokeWidth = 2f,
                        )
                    }

                    section.solidSwatches.forEach { (alpha, sw) ->
                        drawRect(
                            color = cColor.copy(alpha = alpha),
                            topLeft = Offset(sw.left * sx, sw.top * sy),
                            size = Size(sw.width * sx, sw.height * sy),
                        )
                    }
                }

                spec.alignmentBoxRect?.let { box ->
                    val top = (box.top + 16f) * sy
                    val h = (box.bottom - box.top - 16f).coerceAtLeast(10f) * sy
                    drawRect(
                        color = Color(0xFF334155),
                        topLeft = Offset(box.left * sx, top),
                        size = Size(box.width * sx, h),
                        style = Stroke(width = 1.2f),
                    )
                    drawLine(
                        color = Color(0xFF64748B),
                        start = Offset(box.left * sx, top),
                        end = Offset(box.right * sx, top + h),
                        strokeWidth = 1f,
                    )
                    drawLine(
                        color = Color(0xFF64748B),
                        start = Offset(box.right * sx, top),
                        end = Offset(box.left * sx, top + h),
                        strokeWidth = 1f,
                    )
                }

                // Sample text lines representation
                val tRect = spec.textSampleRect
                for (i in 0 until 4) {
                    val y = (tRect.top + 22f + i * 16f) * sy
                    if (y < size.height - 6f) {
                        drawLine(
                            color = Color(0xFF0F172A),
                            start = Offset(tRect.left * sx, y),
                            end = Offset((tRect.left + tRect.width * (0.85f - i * 0.1f)) * sx, y),
                            strokeWidth = (1.2f + i * 0.6f),
                        )
                    }
                }
            }
        }
    }
}
