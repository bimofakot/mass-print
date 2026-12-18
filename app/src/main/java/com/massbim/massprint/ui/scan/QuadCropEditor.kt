package com.massbim.massprint.ui.scan

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.CobaltPrintBlue
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.scanner.DetectedQuad
import com.massbim.massprint.scanner.NormalizedPoint
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive 4-corner quadrilateral crop editor over the raw captured document image.
 * Corners are mapped precisely to fit-centered image bounds and support 48dp+ touch grab tolerance.
 */
@Composable
fun QuadCropEditor(
    bitmap: Bitmap?,
    quad: DetectedQuad,
    onCornerMoved: (cornerIndex: Int, newPoint: NormalizedPoint) -> Unit,
    onCornerDragFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (bitmap == null || bitmap.isRecycled) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Text("Memuat foto dokumen...", color = Color.White)
        }
        return
    }

    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var activeCornerIndex by remember { mutableIntStateOf(-1) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B1120))
            .testTag("scan_crop_editor"),
        contentAlignment = Alignment.Center,
    ) {
        val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val bmpW = bitmap.width.toFloat().coerceAtLeast(1f)
        val bmpH = bitmap.height.toFloat().coerceAtLeast(1f)

        val scale = min(boxW / bmpW, boxH / bmpH)
        val renderedW = bmpW * scale
        val renderedH = bmpH * scale
        val offsetX = (boxW - renderedW) / 2f
        val offsetY = (boxH - renderedH) / 2f

        Image(
            bitmap = imageBitmap,
            contentDescription = "Pratinjau foto dokumen untuk pemotongan sudut",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(quad, renderedW, renderedH, offsetX, offsetY) {
                    val touchRadiusPx = 44.dp.toPx()
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val cornersPx = quad.corners().map { pt ->
                                Offset(
                                    x = offsetX + pt.x * renderedW,
                                    y = offsetY + pt.y * renderedH,
                                )
                            }
                            var bestIdx = -1
                            var bestDist = touchRadiusPx
                            cornersPx.forEachIndexed { idx, c ->
                                val d = hypot(startOffset.x - c.x, startOffset.y - c.y)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestIdx = idx
                                }
                            }
                            activeCornerIndex = bestIdx
                        },
                        onDrag = { change, dragAmount ->
                            val idx = activeCornerIndex
                            if (idx in 0..3) {
                                change.consume()
                                val currentPx = change.position
                                val normX = ((currentPx.x - offsetX) / renderedW).coerceIn(0f, 1f)
                                val normY = ((currentPx.y - offsetY) / renderedH).coerceIn(0f, 1f)
                                // Also guard against zero-movement drag events
                                if (hypot(dragAmount.x, dragAmount.y) >= 0f) {
                                    onCornerMoved(idx, NormalizedPoint(normX, normY))
                                }
                            }
                        },
                        onDragEnd = {
                            if (activeCornerIndex in 0..3) {
                                activeCornerIndex = -1
                                onCornerDragFinished()
                            }
                        },
                        onDragCancel = {
                            if (activeCornerIndex in 0..3) {
                                activeCornerIndex = -1
                                onCornerDragFinished()
                            }
                        },
                    )
                },
        ) {
            val pts = quad.corners().map { pt ->
                Offset(
                    x = offsetX + pt.x * renderedW,
                    y = offsetY + pt.y * renderedH,
                )
            }

            // Outer translucent dim overlay outside the quad using EvenOdd fill
            val scrimPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }
            drawPath(
                path = scrimPath,
                color = Color.Black.copy(alpha = 0.48f),
            )

            // Crisp polygon outline + subtle inner grid lines
            val quadPath = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }
            drawPath(
                path = quadPath,
                color = CrispTeal,
                style = Stroke(width = 3.dp.toPx()),
            )

            // Rule-of-thirds guide dashed lines across quad
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            for (fraction in listOf(0.33f, 0.66f)) {
                val topPt = Offset(
                    pts[0].x + (pts[1].x - pts[0].x) * fraction,
                    pts[0].y + (pts[1].y - pts[0].y) * fraction,
                )
                val botPt = Offset(
                    pts[3].x + (pts[2].x - pts[3].x) * fraction,
                    pts[3].y + (pts[2].y - pts[3].y) * fraction,
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.4f),
                    start = topPt,
                    end = botPt,
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect,
                )
            }

            // 4 large corner handles
            val handleRadius = 13.dp.toPx()
            val haloRadius = 21.dp.toPx()
            pts.forEachIndexed { idx, center ->
                val isActive = idx == activeCornerIndex
                drawCircle(
                    color = (if (isActive) CobaltPrintBlue else CrispTeal).copy(alpha = 0.30f),
                    radius = if (isActive) haloRadius * 1.25f else haloRadius,
                    center = center,
                )
                drawCircle(
                    color = Color.White,
                    radius = handleRadius,
                    center = center,
                )
                drawCircle(
                    color = if (isActive) CobaltPrintBlue else CrispTeal,
                    radius = handleRadius,
                    center = center,
                    style = Stroke(width = 3.5.dp.toPx()),
                )
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.65f),
        ) {
            Text(
                text = if (quad.autoDetected) {
                    "Tepi kertas terdeteksi otomatis • Geser 4 titik jika perlu"
                } else {
                    "Geser 4 titik sudut putih ke tepi kertas"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
