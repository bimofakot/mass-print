package com.massbim.massprint.studio

import com.massbim.massprint.core.workspace.PaperSize
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class StudioRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class CropMarkLine(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
)

enum class KtpArrangement(val label: String) {
    STACKED_VERTICAL("Atas & Bawah"),
    SIDE_BY_SIDE("Kiri & Kanan"),
}

data class KtpA4LayoutSpec(
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val frontRect: StudioRect,
    val backRect: StudioRect,
    val cardWidthPt: Float,
    val cardHeightPt: Float,
    val cropMarks: List<CropMarkLine>,
)

enum class PasFotoSize(
    val label: String,
    val widthMm: Float,
    val heightMm: Float,
) {
    SIZE_2X3("2×3 cm", 20f, 30f),
    SIZE_3X4("3×4 cm", 30f, 40f),
    SIZE_4X6("4×6 cm", 40f, 60f);

    val aspectRatio: Float get() = widthMm / heightMm
}

data class PasFotoCell(
    val index: Int,
    val pageIndex: Int,
    val rect: StudioRect,
    val cropMarks: List<CropMarkLine>,
)

data class PasFotoGridLayoutSpec(
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val size: PasFotoSize,
    val count: Int,
    val columns: Int,
    val rows: Int,
    val totalPages: Int,
    val cellWidthPt: Float,
    val cellHeightPt: Float,
    val cells: List<PasFotoCell>,
)

enum class ResiTargetLayout(
    val label: String,
    val subtitle: String,
    val paperSize: PaperSize,
) {
    A6_SINGLE("A6 (105 × 148 mm)", "1 resi per lembar A6 / printer label", PaperSize.A6),
    A4_FOUR_IN_ONE("4-in-1 A4", "4 resi rapi dalam 1 lembar A4 (2×2)", PaperSize.A4),
}

data class TrimBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val wasTrimmed: Boolean,
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

data class ResiSlotSpec(
    val pageIndex: Int,
    val contentRect: StudioRect,
    val cellRect: StudioRect,
)

data class ResiLayoutSpec(
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val targetLayout: ResiTargetLayout,
    val totalPages: Int,
    val slots: List<ResiSlotSpec>,
    val cutGuideLines: List<CropMarkLine>,
)

enum class NozzleChannel(
    val label: String,
    val code: String,
    val argbColor: Int,
) {
    CYAN("Cyan", "C", 0xFF00AEEF.toInt()),
    MAGENTA("Magenta", "M", 0xFFEC008C.toInt()),
    YELLOW("Yellow", "Y", 0xFFFFD400.toInt()),
    BLACK("Black", "K", 0xFF111827.toInt()),
}

enum class NozzleTestMode(val label: String) {
    ALL_CMYK("Lengkap CMYK"),
    BLACK_ONLY("Hitam Saja"),
}

data class NozzleChannelSection(
    val channel: NozzleChannel,
    val staircaseRect: StudioRect,
    val solidSwatches: List<Pair<Float, StudioRect>>,
)

data class NozzleTestLayoutSpec(
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val mode: NozzleTestMode,
    val includeAlignmentGrid: Boolean,
    val channelSections: List<NozzleChannelSection>,
    val alignmentBoxRect: StudioRect?,
    val textSampleRect: StudioRect,
)

object StudioLayoutCalculator {
    const val MM_TO_PT = 72f / 25.4f
    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842
    const val A6_WIDTH_PT = 298
    const val A6_HEIGHT_PT = 420

    const val KTP_WIDTH_MM = 85.6f
    const val KTP_HEIGHT_MM = 53.98f

    fun mmToPt(mm: Float): Float = mm * MM_TO_PT

    fun calculateKtpA4Layout(
        arrangement: KtpArrangement = KtpArrangement.STACKED_VERTICAL,
        includeBackSide: Boolean = true,
        includeCropMarks: Boolean = true,
    ): KtpA4LayoutSpec {
        val cardW = mmToPt(KTP_WIDTH_MM)
        val cardH = mmToPt(KTP_HEIGHT_MM)
        val pageW = A4_WIDTH_PT.toFloat()
        val pageH = A4_HEIGHT_PT.toFloat()

        val (frontRect, backRect) = when (arrangement) {
            KtpArrangement.STACKED_VERTICAL -> {
                val gapPt = mmToPt(18f)
                val x = (pageW - cardW) / 2f
                if (includeBackSide) {
                    val totalH = cardH * 2f + gapPt
                    val topY = (pageH - totalH) / 2f
                    StudioRect(x, topY, x + cardW, topY + cardH) to
                        StudioRect(x, topY + cardH + gapPt, x + cardW, topY + cardH * 2f + gapPt)
                } else {
                    val topY = (pageH - cardH) / 2f
                    val rect = StudioRect(x, topY, x + cardW, topY + cardH)
                    rect to rect
                }
            }

            KtpArrangement.SIDE_BY_SIDE -> {
                val gapPt = mmToPt(12f)
                if (includeBackSide) {
                    val totalW = cardW * 2f + gapPt
                    val leftX = (pageW - totalW) / 2f
                    val topY = (pageH - cardH) / 2f
                    StudioRect(leftX, topY, leftX + cardW, topY + cardH) to
                        StudioRect(leftX + cardW + gapPt, topY, leftX + totalW, topY + cardH)
                } else {
                    val leftX = (pageW - cardW) / 2f
                    val topY = (pageH - cardH) / 2f
                    val rect = StudioRect(leftX, topY, leftX + cardW, topY + cardH)
                    rect to rect
                }
            }
        }

        val marks = if (includeCropMarks) {
            buildList {
                addAll(createCornerCropMarks(frontRect))
                if (includeBackSide) {
                    addAll(createCornerCropMarks(backRect))
                }
            }
        } else {
            emptyList()
        }

        return KtpA4LayoutSpec(
            pageWidthPt = A4_WIDTH_PT,
            pageHeightPt = A4_HEIGHT_PT,
            frontRect = frontRect,
            backRect = backRect,
            cardWidthPt = cardW,
            cardHeightPt = cardH,
            cropMarks = marks,
        )
    }

    fun calculatePasFotoGridLayout(
        size: PasFotoSize,
        count: Int,
        includeCropMarks: Boolean = true,
    ): PasFotoGridLayoutSpec {
        val safeCount = count.coerceIn(1, 12)
        val pageW = A4_WIDTH_PT.toFloat()
        val pageH = A4_HEIGHT_PT.toFloat()
        val marginPt = mmToPt(10f)
        val gapPt = mmToPt(4.5f)
        val headerReservePt = mmToPt(12f)

        val cellW = mmToPt(size.widthMm)
        val cellH = mmToPt(size.heightMm)

        val usableW = pageW - marginPt * 2f
        val usableH = pageH - marginPt * 2f - headerReservePt

        val maxCols = ((usableW + gapPt) / (cellW + gapPt)).toInt().coerceAtLeast(1)
        val maxRows = ((usableH + gapPt) / (cellH + gapPt)).toInt().coerceAtLeast(1)
        val perPageCapacity = (maxCols * maxRows).coerceAtLeast(1)

        val actualCols = min(safeCount, maxCols)
        val rowsFirstPage = ceil(min(safeCount, perPageCapacity).toFloat() / maxCols.toFloat()).toInt().coerceAtLeast(1)
        val totalPages = ceil(safeCount.toFloat() / perPageCapacity.toFloat()).toInt().coerceAtLeast(1)

        val cells = buildList {
            for (idx in 0 until safeCount) {
                val pageIdx = idx / perPageCapacity
                val indexInPage = idx % perPageCapacity
                val countOnThisPage = min(perPageCapacity, safeCount - pageIdx * perPageCapacity)
                val colsOnThisPage = min(countOnThisPage, maxCols)
                val gridW = colsOnThisPage * cellW + (colsOnThisPage - 1) * gapPt
                val startX = (pageW - gridW) / 2f
                val startY = marginPt + headerReservePt

                val col = indexInPage % maxCols
                val row = indexInPage / maxCols
                val left = startX + col * (cellW + gapPt)
                val top = startY + row * (cellH + gapPt)
                val rect = StudioRect(left, top, left + cellW, top + cellH)
                val marks = if (includeCropMarks) createCornerCropMarks(rect, tickLengthPt = 6f, gapPt = 1.5f) else emptyList()
                add(
                    PasFotoCell(
                        index = idx,
                        pageIndex = pageIdx,
                        rect = rect,
                        cropMarks = marks,
                    ),
                )
            }
        }

        return PasFotoGridLayoutSpec(
            pageWidthPt = A4_WIDTH_PT,
            pageHeightPt = A4_HEIGHT_PT,
            size = size,
            count = safeCount,
            columns = actualCols,
            rows = rowsFirstPage,
            totalPages = totalPages,
            cellWidthPt = cellW,
            cellHeightPt = cellH,
            cells = cells,
        )
    }

    /**
     * Pure Kotlin whitespace auto-trimmer. Scans ARGB pixel array to detect tight
     * bounding box around non-white ink/content, adding safe pixel padding.
     */
    fun autoTrimWhitespaceBounds(
        pixels: IntArray,
        width: Int,
        height: Int,
        whiteThreshold: Int = 244,
        paddingPx: Int = 8,
    ): TrimBounds {
        if (pixels.isEmpty() || width <= 0 || height <= 0 || pixels.size < width * height) {
            return TrimBounds(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1), wasTrimmed = false)
        }

        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val c = pixels[rowOffset + x]
                val a = (c ushr 24) and 0xFF
                if (a < 16) continue
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (r < whiteThreshold || g < whiteThreshold || b < whiteThreshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return TrimBounds(0, 0, width, height, wasTrimmed = false)
        }

        val left = (minX - paddingPx).coerceAtLeast(0)
        val top = (minY - paddingPx).coerceAtLeast(0)
        val right = (maxX + 1 + paddingPx).coerceAtMost(width)
        val bottom = (maxY + 1 + paddingPx).coerceAtMost(height)
        val trimmed = left > 0 || top > 0 || right < width || bottom < height

        return TrimBounds(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            wasTrimmed = trimmed,
        )
    }

    fun calculateResiLayout(
        targetLayout: ResiTargetLayout,
        itemAspectRatios: List<Float>,
    ): ResiLayoutSpec {
        val safeRatios = if (itemAspectRatios.isEmpty()) listOf(105f / 148f) else itemAspectRatios
        return when (targetLayout) {
            ResiTargetLayout.A6_SINGLE -> {
                val pageW = A6_WIDTH_PT
                val pageH = A6_HEIGHT_PT
                val margin = 10f
                val cellRect = StudioRect(margin, margin, pageW - margin, pageH - margin)
                val slots = safeRatios.mapIndexed { idx, ratio ->
                    ResiSlotSpec(
                        pageIndex = idx,
                        contentRect = fitAspectInside(cellRect, ratio),
                        cellRect = cellRect,
                    )
                }
                ResiLayoutSpec(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    targetLayout = targetLayout,
                    totalPages = safeRatios.size,
                    slots = slots,
                    cutGuideLines = emptyList(),
                )
            }

            ResiTargetLayout.A4_FOUR_IN_ONE -> {
                val pageW = A4_WIDTH_PT
                val pageH = A4_HEIGHT_PT
                val outerMargin = 14f
                val innerPad = 10f
                val halfW = pageW / 2f
                val halfH = pageH / 2f

                val totalPages = ceil(safeRatios.size / 4f).toInt().coerceAtLeast(1)
                val slots = safeRatios.mapIndexed { idx, ratio ->
                    val pageIdx = idx / 4
                    val quad = idx % 4
                    val col = quad % 2
                    val row = quad / 2
                    val qLeft = if (col == 0) outerMargin else halfW + innerPad
                    val qRight = if (col == 0) halfW - innerPad else pageW - outerMargin
                    val qTop = if (row == 0) outerMargin else halfH + innerPad
                    val qBottom = if (row == 0) halfH - innerPad else pageH - outerMargin
                    val cellRect = StudioRect(qLeft, qTop, qRight, qBottom)
                    ResiSlotSpec(
                        pageIndex = pageIdx,
                        contentRect = fitAspectInside(cellRect, ratio),
                        cellRect = cellRect,
                    )
                }

                val cutLines = listOf(
                    CropMarkLine(halfW, outerMargin / 2f, halfW, pageH - outerMargin / 2f),
                    CropMarkLine(outerMargin / 2f, halfH, pageW - outerMargin / 2f, halfH),
                )

                ResiLayoutSpec(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    targetLayout = targetLayout,
                    totalPages = totalPages,
                    slots = slots,
                    cutGuideLines = cutLines,
                )
            }
        }
    }

    fun calculateNozzleTestLayout(
        mode: NozzleTestMode = NozzleTestMode.ALL_CMYK,
        includeAlignmentGrid: Boolean = true,
    ): NozzleTestLayoutSpec {
        val pageW = A4_WIDTH_PT
        val pageH = A4_HEIGHT_PT
        val margin = 36f
        val usableW = pageW - margin * 2f

        val channels = when (mode) {
            NozzleTestMode.ALL_CMYK -> NozzleChannel.entries
            NozzleTestMode.BLACK_ONLY -> listOf(NozzleChannel.BLACK)
        }

        val headerBottom = 108f
        val channelHeight = 76f
        val channelGap = 14f

        val sections = channels.mapIndexed { idx, channel ->
            val top = headerBottom + idx * (channelHeight + channelGap)
            val staircaseW = usableW * 0.60f
            val staircaseRect = StudioRect(margin, top, margin + staircaseW, top + channelHeight)

            val swatchStartX = margin + staircaseW + 14f
            val swatchAreaW = usableW - staircaseW - 14f
            val levels = listOf(0.25f, 0.50f, 0.75f, 1.0f)
            val swatchW = (swatchAreaW - (levels.size - 1) * 6f) / levels.size
            val swatches = levels.mapIndexed { sIdx, density ->
                val sLeft = swatchStartX + sIdx * (swatchW + 6f)
                density to StudioRect(sLeft, top + 16f, sLeft + swatchW, top + channelHeight - 6f)
            }
            NozzleChannelSection(
                channel = channel,
                staircaseRect = staircaseRect,
                solidSwatches = swatches,
            )
        }

        val afterChannelsY = headerBottom + channels.size * (channelHeight + channelGap) + 8f
        val alignmentRect = if (includeAlignmentGrid) {
            StudioRect(margin, afterChannelsY, margin + usableW, afterChannelsY + 110f)
        } else {
            null
        }

        val textTop = (alignmentRect?.bottom ?: afterChannelsY) + 18f
        val textRect = StudioRect(margin, textTop, margin + usableW, (pageH - margin).coerceAtLeast(textTop + 80f))

        return NozzleTestLayoutSpec(
            pageWidthPt = pageW,
            pageHeightPt = pageH,
            mode = mode,
            includeAlignmentGrid = includeAlignmentGrid,
            channelSections = sections,
            alignmentBoxRect = alignmentRect,
            textSampleRect = textRect,
        )
    }

    fun fitAspectInside(container: StudioRect, aspectRatio: Float): StudioRect {
        val safeRatio = aspectRatio.coerceIn(0.15f, 6.0f)
        val cW = container.width
        val cH = container.height
        if (cW <= 0f || cH <= 0f) return container

        val containerRatio = cW / cH
        val targetW: Float
        val targetH: Float
        if (safeRatio > containerRatio) {
            targetW = cW
            targetH = cW / safeRatio
        } else {
            targetH = cH
            targetW = cH * safeRatio
        }
        val left = container.left + (cW - targetW) / 2f
        val top = container.top + (cH - targetH) / 2f
        return StudioRect(left, top, left + targetW, top + targetH)
    }

    private fun createCornerCropMarks(
        rect: StudioRect,
        tickLengthPt: Float = 10f,
        gapPt: Float = 2f,
    ): List<CropMarkLine> {
        return listOf(
            // Top-Left
            CropMarkLine(rect.left - gapPt - tickLengthPt, rect.top, rect.left - gapPt, rect.top),
            CropMarkLine(rect.left, rect.top - gapPt - tickLengthPt, rect.left, rect.top - gapPt),
            // Top-Right
            CropMarkLine(rect.right + gapPt, rect.top, rect.right + gapPt + tickLengthPt, rect.top),
            CropMarkLine(rect.right, rect.top - gapPt - tickLengthPt, rect.right, rect.top - gapPt),
            // Bottom-Left
            CropMarkLine(rect.left - gapPt - tickLengthPt, rect.bottom, rect.left - gapPt, rect.bottom),
            CropMarkLine(rect.left, rect.bottom + gapPt, rect.left, rect.bottom + gapPt + tickLengthPt),
            // Bottom-Right
            CropMarkLine(rect.right + gapPt, rect.bottom, rect.right + gapPt + tickLengthPt, rect.bottom),
            CropMarkLine(rect.right, rect.bottom + gapPt, rect.right, rect.bottom + gapPt + tickLengthPt),
        )
    }
}
