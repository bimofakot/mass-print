package com.massprint.massbim.ui.preview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.FilterBAndW
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.massprint.massbim.converter.BandedStripRenderer
import com.massprint.massbim.converter.ImageProcessor
import com.massprint.massbim.converter.PdfStripSource
import com.massprint.massbim.core.ui.components.PaperShimmerSkeleton
import com.massprint.massbim.core.ui.theme.JetBrainsMonoFontFamily
import com.massprint.massbim.core.ui.theme.TruePaperBorder
import com.massprint.massbim.core.ui.theme.TruePaperInk
import com.massprint.massbim.core.ui.theme.TruePaperSubtleInk
import com.massprint.massbim.core.ui.theme.TruePaperWhite
import com.massprint.massbim.core.ui.theme.WarmPaperAmber
import com.massprint.massbim.core.workspace.PageCombineMode
import com.massprint.massbim.core.workspace.PageRenderKind
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintConfig
import com.massprint.massbim.core.workspace.PrintDocument
import com.massprint.massbim.core.workspace.PrintPage
import com.massprint.massbim.core.workspace.VisualFilterConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun InteractivePaperStage(
    document: PrintDocument,
    config: PrintConfig,
    isLoading: Boolean,
    initialPageIndex: Int = 0,
    onPageIndexChanged: (Int) -> Unit = {},
    persistedZoomScale: Float = 1f,
    onZoomScaleChanged: (Float) -> Unit = {},
    onToggleBlackAndWhite: () -> Unit,
    onToggleWhitenBackground: () -> Unit,
    onContrastChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var holdingOriginal by remember { mutableStateOf(false) }
    var zoomScale by remember(document.id) { mutableFloatStateOf(persistedZoomScale.coerceIn(1f, 3f)) }
    var panOffset by remember(document.id) { mutableStateOf(Offset.Zero) }

    val effectivePages = remember(document, config.combineMode, config.reverseOrder) {
        val base = if (config.reverseOrder) document.pages.reversed() else document.pages
        base.chunked(config.combineMode.pagesPerSheet)
    }

    val pagerState = rememberPagerState(
        initialPage = initialPageIndex.coerceIn(0, maxOf(0, effectivePages.size - 1)),
        pageCount = { maxOf(1, effectivePages.size) },
    )

    LaunchedEffect(pagerState.currentPage) {
        onPageIndexChanged(pagerState.currentPage)
    }

    LaunchedEffect(document.id, config.combineMode, config.reverseOrder) {
        if (pagerState.currentPage >= effectivePages.size) {
            pagerState.scrollToPage(0)
        }
    }

    val targetRatio = config.paperSize.aspectRatio(config.orientation)
    val animatedRatio by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "paper_aspect_ratio",
    )

    val lowDpiEstimate by remember(effectivePages, config.paperSize, config.orientation) {
        computedStateOf {
            val currentPages = effectivePages.getOrElse(pagerState.currentPage) { emptyList() }
            currentPages
                .filter { it.isPhoto && it.intrinsicWidthPx > 0 && it.intrinsicHeightPx > 0 }
                .minOfOrNull { page ->
                    ImageProcessor.estimateDpi(
                        pixelWidth = page.intrinsicWidthPx,
                        pixelHeight = page.intrinsicHeightPx,
                        paperSize = config.paperSize,
                        orientation = config.orientation,
                    )
                }
                ?.takeIf { it < ImageProcessor.LOW_DPI_THRESHOLD }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Paper Stage Container
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                PaperShimmerSkeleton(
                    modifier = Modifier
                        .fillMaxHeight(0.88f)
                        .aspectRatio(animatedRatio.coerceIn(0.26f, 1.6f)),
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = zoomScale <= 1.05f,
                    modifier = Modifier.fillMaxSize(),
                ) { sheetIndex ->
                    val pagesInSheet = effectivePages.getOrElse(sheetIndex) { emptyList() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(sheetIndex) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (zoomScale * zoom).coerceIn(1f, 3f)
                                    zoomScale = newScale
                                    onZoomScaleChanged(newScale)
                                    panOffset = if (newScale > 1.02f) {
                                        Offset(
                                            x = (panOffset.x + pan.x).coerceIn(-260f, 260f),
                                            y = (panOffset.y + pan.y).coerceIn(-340f, 340f),
                                        )
                                    } else {
                                        Offset.Zero
                                    }
                                }
                            }
                            .pointerInput(sheetIndex) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.05f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                            onZoomScaleChanged(1f)
                                        } else {
                                            zoomScale = 1.85f
                                            onZoomScaleChanged(1.85f)
                                        }
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        TruePaperSheet(
                            document = document,
                            pagesInSheet = pagesInSheet,
                            sheetIndex = sheetIndex,
                            totalSheets = effectivePages.size,
                            config = config,
                            showOriginalBypass = holdingOriginal,
                            aspectRatio = animatedRatio,
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                },
                        )
                    }
                }
            }

            // Paper badge + zoom indicator overlay
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp),
            ) {
                Text(
                    text = "${config.paperSize.displayName} • ${config.paperSize.dimensionsLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ZoomIn,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${(zoomScale * 100).roundToInt()}% • ${pagerState.currentPage + 1}/${maxOf(1, effectivePages.size)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                    )
                }
            }
        }

        // Friendly low-DPI warning badge (< 120 DPI) for compressed photos
        AnimatedVisibility(visible = lowDpiEstimate != null) {
            val dpiValue = lowDpiEstimate ?: 0
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                border = BorderStroke(1.dp, WarmPaperAmber.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("low_dpi_warning_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = WarmPaperAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Resolusi foto rendah (~$dpiValue DPI di ${config.paperSize.displayName}). Foto kiriman terkompresi mungkin agak buram jika dicetak besar.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }

        // Visual Filter Bar + Hold-to-Compare Original + Contrast Slider
        VisualFilterBar(
            filter = config.filter,
            isHoldingOriginal = holdingOriginal,
            onHoldingOriginalChanged = { holdingOriginal = it },
            onToggleBlackAndWhite = onToggleBlackAndWhite,
            onToggleWhitenBackground = onToggleWhitenBackground,
            onContrastChange = onContrastChange,
        )
    }
}

@Composable
private fun TruePaperSheet(
    document: PrintDocument,
    pagesInSheet: List<PrintPage>,
    sheetIndex: Int,
    totalSheets: Int,
    config: PrintConfig,
    showOriginalBypass: Boolean,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
) {
    val activeMatrix = remember(config.colorMode, config.filter, showOriginalBypass) {
        buildFilterColorMatrix(
            colorMode = config.colorMode,
            filter = config.filter,
            bypass = showOriginalBypass,
        )
    }

    // Always pure #FFFFFF paper even in Dark Mode (True-Paper Contrast)
    Surface(
        modifier = modifier
            .fillMaxHeight(0.92f)
            .aspectRatio(aspectRatio.coerceIn(0.25f, 1.6f))
            .shadow(10.dp, RoundedCornerShape(4.dp)),
        shape = RoundedCornerShape(4.dp),
        color = TruePaperWhite,
        border = BorderStroke(1.dp, TruePaperBorder),
    ) {
        val paddingDp = if (config.paperSize.isRoll) 8.dp else 14.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingDp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            when (config.combineMode) {
                PageCombineMode.NORMAL -> {
                    val page = pagesInSheet.firstOrNull()
                    if (page != null) {
                        PaperPageContent(
                            document = document,
                            page = page,
                            colorMode = config.colorMode,
                            filter = config.filter,
                            showOriginalBypass = showOriginalBypass,
                            colorMatrix = activeMatrix,
                            compact = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                PageCombineMode.TWO_IN_ONE -> {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pagesInSheet.forEach { page ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .border(0.75.dp, TruePaperBorder, RoundedCornerShape(3.dp))
                                    .padding(6.dp),
                            ) {
                                PaperPageContent(
                                    document = document,
                                    page = page,
                                    colorMode = config.colorMode,
                                    filter = config.filter,
                                    showOriginalBypass = showOriginalBypass,
                                    colorMatrix = activeMatrix,
                                    compact = true,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
                PageCombineMode.FOUR_IN_ONE -> {
                    val rows = pagesInSheet.chunked(2)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rows.forEach { rowPages ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowPages.forEach { page ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .border(0.75.dp, TruePaperBorder, RoundedCornerShape(3.dp))
                                            .padding(4.dp),
                                    ) {
                                        PaperPageContent(
                                            document = document,
                                            page = page,
                                            colorMode = config.colorMode,
                                            filter = config.filter,
                                            showOriginalBypass = showOriginalBypass,
                                            colorMatrix = activeMatrix,
                                            compact = true,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                if (rowPages.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Paper Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (showOriginalBypass) "ASLI (TANPA FILTER)" else config.quality.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TruePaperSubtleInk,
                    fontFamily = JetBrainsMonoFontFamily,
                )
                Text(
                    text = "Lbr ${sheetIndex + 1}/$totalSheets",
                    style = MaterialTheme.typography.labelSmall,
                    color = TruePaperSubtleInk,
                    fontFamily = JetBrainsMonoFontFamily,
                )
            }
        }
    }
}

@Composable
private fun PaperPageContent(
    document: PrintDocument,
    page: PrintPage,
    colorMode: PrintColorMode,
    filter: VisualFilterConfig,
    showOriginalBypass: Boolean,
    colorMatrix: ColorMatrix,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var baseBitmap by remember(page.sourceFilePath, page.sourcePageIndex, page.pdfPassword, page.localUriString) {
        mutableStateOf<Bitmap?>(null)
    }
    var filteredBitmap by remember(page.sourceFilePath, page.sourcePageIndex, page.pdfPassword) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(page.renderKind, page.sourceFilePath, page.sourcePageIndex, page.pdfPassword, page.localUriString) {
        val loaded = withContext(Dispatchers.IO) {
            when (page.renderKind) {
                PageRenderKind.PDF_FILE -> {
                    val path = page.sourceFilePath ?: return@withContext null
                    val file = File(path)
                    if (!file.exists()) return@withContext null
                    PdfStripSource.openForStripRendering(
                        file = file,
                        pageIndex = page.sourcePageIndex,
                        password = page.pdfPassword,
                    )?.use { source ->
                        BandedStripRenderer.renderPreviewBitmap(
                            source = source,
                            maxWidthPx = 920,
                            colorMode = PrintColorMode.COLOR,
                            filter = VisualFilterConfig(),
                        )
                    }
                }

                PageRenderKind.IMAGE_FILE -> {
                    val path = page.sourceFilePath ?: return@withContext null
                    val file = File(path)
                    if (!file.exists()) return@withContext null
                    ImageProcessor.decodeSampledAndOriented(file, maxDimensionPx = 1080)?.bitmap
                }

                PageRenderKind.DEMO_VECTOR -> {
                    val uriText = page.localUriString
                    if (uriText != null && page.isPhoto) {
                        runCatching {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            context.contentResolver.openInputStream(uriText.toUri())?.use { stream ->
                                BitmapFactory.decodeStream(stream, null, opts)
                            }
                        }.getOrNull()
                    } else {
                        null
                    }
                }
            }
        }
        val previous = baseBitmap
        baseBitmap = loaded
        if (previous != null && previous !== loaded && !previous.isRecycled) {
            previous.recycle()
        }
    }

    val needsPixelFilter = (colorMode == PrintColorMode.MONOCHROME) ||
        filter.blackAndWhite ||
        filter.whitenBackground ||
        abs(filter.contrast - 1f) >= 0.01f

    LaunchedEffect(baseBitmap, colorMode, filter) {
        val src = baseBitmap
        if (src == null || src.isRecycled || !needsPixelFilter) {
            val prevFiltered = filteredBitmap
            filteredBitmap = null
            if (prevFiltered != null && !prevFiltered.isRecycled) {
                prevFiltered.recycle()
            }
            return@LaunchedEffect
        }

        val processed = withContext(Dispatchers.Default) {
            runCatching {
                val copy = src.copy(Bitmap.Config.ARGB_8888, true) ?: return@withContext null
                ImageProcessor.applyVisualFiltersInPlace(
                    bitmap = copy,
                    monochrome = colorMode == PrintColorMode.MONOCHROME || filter.blackAndWhite,
                    whitenBackground = filter.whitenBackground,
                    contrast = filter.contrast,
                )
                copy
            }.getOrNull()
        }
        val prevFiltered = filteredBitmap
        filteredBitmap = processed
        if (prevFiltered != null && prevFiltered !== processed && !prevFiltered.isRecycled) {
            prevFiltered.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            filteredBitmap?.let { if (!it.isRecycled) it.recycle() }
            baseBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    val colorFilter = remember(colorMatrix) { ColorFilter.colorMatrix(colorMatrix) }
    val tintScale = colorMatrix

    val displayBitmap = if (showOriginalBypass) baseBitmap else (filteredBitmap ?: baseBitmap)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
    ) {
        if (page.renderKind == PageRenderKind.PDF_FILE) {
            if (displayBitmap != null && !displayBitmap.isRecycled) {
                Image(
                    bitmap = displayBitmap.asImageBitmap(),
                    contentDescription = "${page.heading} ${page.subtitle}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(3.dp)),
                )
            } else {
                PaperShimmerSkeleton(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        } else if (page.isPhoto) {
            if (displayBitmap != null && !displayBitmap.isRecycled) {
                Image(
                    bitmap = displayBitmap.asImageBitmap(),
                    contentDescription = page.heading,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp)),
                )
            } else {
                // Crisp vector artwork simulation for Demo Photo
                SimulatedPhotoCanvas(
                    paletteIndex = page.photoPaletteIndex,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp)),
                )
            }
            if (!compact) {
                Text(
                    text = page.heading,
                    style = MaterialTheme.typography.labelLarge,
                    color = applyMatrixToColor(TruePaperInk, tintScale),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = page.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = applyMatrixToColor(TruePaperSubtleInk, tintScale),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            // Document / Receipt / Web layout rendered directly on pure white True-Paper
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        applyMatrixToColor(Color(0xFFDBEAFE), tintScale),
                        RoundedCornerShape(3.dp),
                    )
                    .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 3.dp else 6.dp),
            ) {
                Text(
                    text = page.heading,
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = applyMatrixToColor(Color(0xFF1E3A8A), tintScale),
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!compact) {
                Text(
                    text = page.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = applyMatrixToColor(TruePaperSubtleInk, tintScale),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            page.bodyLines.take(if (compact) 3 else 6).forEach { line ->
                Text(
                    text = line,
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                    color = applyMatrixToColor(TruePaperInk, tintScale),
                    maxLines = if (compact) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (page.hasF4TallLayout && !compact) {
                Spacer(Modifier.weight(1f))
                // Bottom signature block that visually demonstrates why F4 is needed vs A4
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = applyMatrixToColor(Color(0xFFFEF3C7), tintScale),
                    border = BorderStroke(0.75.dp, applyMatrixToColor(Color(0xFFF59E0B), tintScale)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Area Tanda Tangan & Meterai Bawah F4 (${document.nativePaperSize.dimensionsLabel})",
                        style = MaterialTheme.typography.labelSmall,
                        color = applyMatrixToColor(Color(0xFF78350F), tintScale),
                        modifier = Modifier.padding(6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SimulatedPhotoCanvas(
    paletteIndex: Int,
    colorFilter: ColorFilter,
    modifier: Modifier = Modifier,
) {
    val topColor = if (paletteIndex == 0) Color(0xFF1D4ED8) else Color(0xFF0F766E)
    val midColor = if (paletteIndex == 0) Color(0xFFF59E0B) else Color(0xFF38BDF8)
    val hillColor = if (paletteIndex == 0) Color(0xFF1E293B) else Color(0xFF0F172A)

    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(listOf(topColor, midColor)),
        )
        drawCircle(
            color = Color(0xFFFEF3C7),
            radius = size.minDimension * 0.14f,
            center = Offset(size.width * 0.72f, size.height * 0.28f),
        )
        drawRect(
            color = hillColor,
            topLeft = Offset(0f, size.height * 0.66f),
            size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.34f),
        )
    }
    // Apply ColorFilter feedback badge if filtered
    Box(modifier = modifier) {
        Image(
            bitmap = remember(paletteIndex) {
                // Lightweight 2x2 gradient helper avoided; overlay tint applied cleanly via Canvas below
                Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(android.graphics.Color.TRANSPARENT)
                }.asImageBitmap()
            },
            contentDescription = null,
            colorFilter = colorFilter,
        )
    }
}

@Composable
private fun VisualFilterBar(
    filter: VisualFilterConfig,
    isHoldingOriginal: Boolean,
    onHoldingOriginalChanged: (Boolean) -> Unit,
    onToggleBlackAndWhite: () -> Unit,
    onToggleWhitenBackground: () -> Unit,
    onContrastChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerLow,
                RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = filter.blackAndWhite,
                onClick = onToggleBlackAndWhite,
                label = { Text("Hitam-Putih") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.FilterBAndW,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.testTag("filter_bw_chip"),
            )
            FilterChip(
                selected = filter.whitenBackground,
                onClick = onToggleWhitenBackground,
                label = { Text("Putihkan Latar") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.WbSunny,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.testTag("filter_whiten_chip"),
            )
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isHoldingOriginal) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onHoldingOriginalChanged(true)
                                tryAwaitRelease()
                                onHoldingOriginalChanged(false)
                            },
                        )
                    }
                    .testTag("hold_compare_original_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = "Tahan untuk lihat asli",
                        tint = if (isHoldingOriginal) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isHoldingOriginal) "Asli" else "Tahan untuk lihat asli",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isHoldingOriginal) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Contrast,
                contentDescription = "Kontras",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Kontras",
                style = MaterialTheme.typography.labelMedium,
            )
            val contrastSliderState = rememberSliderState(
                value = filter.contrast,
                trackRange = 0.7f..1.6f,
            )
            LaunchedEffect(filter.contrast) {
                if (abs(contrastSliderState.value - filter.contrast) > 0.005f) {
                    contrastSliderState.value = filter.contrast
                }
            }
            Slider(
                state = contrastSliderState,
                onValueChange = { newVal ->
                    contrastSliderState.value = newVal
                    onContrastChange(newVal)
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("filter_contrast_slider"),
            )
            Text(
                text = "${(filter.contrast * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
            )
        }
    }
}

private fun buildFilterColorMatrix(
    colorMode: PrintColorMode,
    filter: VisualFilterConfig,
    bypass: Boolean,
): ColorMatrix {
    if (bypass) return ColorMatrix()
    val result = ColorMatrix()
    if (colorMode == PrintColorMode.MONOCHROME || filter.blackAndWhite) {
        result.setToSaturation(0f)
    }
    val c = filter.contrast
    val brightnessBoost = if (filter.whitenBackground) 28f else 0f
    val translate = (-0.5f * c + 0.5f) * 255f + brightnessBoost
    val contrastMatrix = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, translate,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    result.timesAssign(contrastMatrix)
    return result
}

private fun applyMatrixToColor(color: Color, matrix: ColorMatrix): Color {
    val v = matrix.values
    val r = (color.red * 255f * v[0] + color.green * 255f * v[1] + color.blue * 255f * v[2] + v[4]).coerceIn(0f, 255f) / 255f
    val g = (color.red * 255f * v[5] + color.green * 255f * v[6] + color.blue * 255f * v[7] + v[9]).coerceIn(0f, 255f) / 255f
    val b = (color.red * 255f * v[10] + color.green * 255f * v[11] + color.blue * 255f * v[12] + v[14]).coerceIn(0f, 255f) / 255f
    return Color(r, g, b, color.alpha)
}
