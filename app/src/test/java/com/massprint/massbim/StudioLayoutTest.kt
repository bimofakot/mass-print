package com.massprint.massbim

import com.massprint.massbim.studio.KtpArrangement
import com.massprint.massbim.studio.NozzleChannel
import com.massprint.massbim.studio.NozzleTestMode
import com.massprint.massbim.studio.PasFotoSize
import com.massprint.massbim.studio.ResiTargetLayout
import com.massprint.massbim.studio.StudioLayoutCalculator
import com.massprint.massbim.studio.StudioRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioLayoutTest {

    @Test
    fun ktpLayoutMatchesExactPhysicalDimensions85_6By53_98MmOnA4() {
        val expectedW = 85.6f * (72f / 25.4f)
        val expectedH = 53.98f * (72f / 25.4f)

        val stacked = StudioLayoutCalculator.calculateKtpA4Layout(
            arrangement = KtpArrangement.STACKED_VERTICAL,
            includeBackSide = true,
            includeCropMarks = true,
        )

        assertEquals(595, stacked.pageWidthPt)
        assertEquals(842, stacked.pageHeightPt)
        assertEquals(expectedW, stacked.cardWidthPt, 0.05f)
        assertEquals(expectedH, stacked.cardHeightPt, 0.05f)
        assertEquals(expectedW, stacked.frontRect.width, 0.05f)
        assertEquals(expectedH, stacked.frontRect.height, 0.05f)
        assertEquals(expectedW, stacked.backRect.width, 0.05f)
        assertEquals(expectedH, stacked.backRect.height, 0.05f)
        assertTrue(stacked.frontRect.bottom < stacked.backRect.top)
        assertInsidePage(stacked.frontRect, stacked.pageWidthPt, stacked.pageHeightPt)
        assertInsidePage(stacked.backRect, stacked.pageWidthPt, stacked.pageHeightPt)
        // 8 marks per card * 2 cards = 16 crop mark lines
        assertEquals(16, stacked.cropMarks.size)

        val sideBySide = StudioLayoutCalculator.calculateKtpA4Layout(
            arrangement = KtpArrangement.SIDE_BY_SIDE,
            includeBackSide = true,
            includeCropMarks = false,
        )
        assertTrue(sideBySide.frontRect.right < sideBySide.backRect.left)
        assertInsidePage(sideBySide.frontRect, sideBySide.pageWidthPt, sideBySide.pageHeightPt)
        assertInsidePage(sideBySide.backRect, sideBySide.pageWidthPt, sideBySide.pageHeightPt)
        assertEquals(0, sideBySide.cropMarks.size)

        val singleSide = StudioLayoutCalculator.calculateKtpA4Layout(
            arrangement = KtpArrangement.STACKED_VERTICAL,
            includeBackSide = false,
            includeCropMarks = true,
        )
        assertEquals(8, singleSide.cropMarks.size)
    }

    @Test
    fun pasFotoGridLayoutBuildsNonOverlappingCellsForAllSizesAndCounts() {
        for (size in PasFotoSize.entries) {
            val expectedW = size.widthMm * (72f / 25.4f)
            val expectedH = size.heightMm * (72f / 25.4f)
            for (count in 1..12) {
                val spec = StudioLayoutCalculator.calculatePasFotoGridLayout(
                    size = size,
                    count = count,
                    includeCropMarks = true,
                )
                assertEquals(595, spec.pageWidthPt)
                assertEquals(842, spec.pageHeightPt)
                assertEquals(count, spec.cells.size)
                assertEquals(expectedW, spec.cellWidthPt, 0.05f)
                assertEquals(expectedH, spec.cellHeightPt, 0.05f)
                assertEquals(1, spec.totalPages) // Up to 12 photos of 2x3, 3x4, or 4x6 fit on 1 A4 page

                spec.cells.forEach { cell ->
                    assertEquals(0, cell.pageIndex)
                    assertEquals(expectedW, cell.rect.width, 0.05f)
                    assertEquals(expectedH, cell.rect.height, 0.05f)
                    assertInsidePage(cell.rect, spec.pageWidthPt, spec.pageHeightPt)
                    assertEquals(8, cell.cropMarks.size)
                }

                // Verify no two cells overlap
                for (i in spec.cells.indices) {
                    for (j in i + 1 until spec.cells.size) {
                        assertFalse(
                            "Overlap at size=${size.name}, count=$count, i=$i, j=$j",
                            rectsOverlap(spec.cells[i].rect, spec.cells[j].rect),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun autoTrimWhitespaceBoundsTightlyCropsWhiteMargins() {
        val width = 100
        val height = 120
        val white = 0xFFFFFFFF.toInt()
        val darkInk = 0xFF151515.toInt()
        val pixels = IntArray(width * height) { white }

        // Draw dark marketplace barcode box at x: 20..79, y: 30..89
        for (y in 30 until 90) {
            for (x in 20 until 80) {
                pixels[y * width + x] = darkInk
            }
        }

        val bounds = StudioLayoutCalculator.autoTrimWhitespaceBounds(
            pixels = pixels,
            width = width,
            height = height,
            whiteThreshold = 244,
            paddingPx = 4,
        )

        assertTrue(bounds.wasTrimmed)
        assertEquals(16, bounds.left)
        assertEquals(26, bounds.top)
        assertEquals(84, bounds.right)
        assertEquals(94, bounds.bottom)
        assertEquals(68, bounds.width)
        assertEquals(68, bounds.height)
    }

    @Test
    fun autoTrimWhitespaceBoundsHandlesAllWhiteCanvasSafely() {
        val width = 40
        val height = 60
        val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }

        val bounds = StudioLayoutCalculator.autoTrimWhitespaceBounds(
            pixels = pixels,
            width = width,
            height = height,
        )

        assertFalse(bounds.wasTrimmed)
        assertEquals(0, bounds.left)
        assertEquals(0, bounds.top)
        assertEquals(width, bounds.right)
        assertEquals(height, bounds.bottom)
    }

    @Test
    fun resiLayoutSupportsA6SingleAnd4In1A4MultiPagePagination() {
        val ratios = listOf(0.71f, 0.75f, 0.68f, 0.72f, 0.80f)

        val a6Spec = StudioLayoutCalculator.calculateResiLayout(
            targetLayout = ResiTargetLayout.A6_SINGLE,
            itemAspectRatios = ratios,
        )
        assertEquals(298, a6Spec.pageWidthPt)
        assertEquals(420, a6Spec.pageHeightPt)
        assertEquals(5, a6Spec.totalPages)
        assertEquals(5, a6Spec.slots.size)
        assertTrue(a6Spec.cutGuideLines.isEmpty())
        a6Spec.slots.forEachIndexed { idx, slot ->
            assertEquals(idx, slot.pageIndex)
            assertInsidePage(slot.contentRect, a6Spec.pageWidthPt, a6Spec.pageHeightPt)
        }

        val a4Spec = StudioLayoutCalculator.calculateResiLayout(
            targetLayout = ResiTargetLayout.A4_FOUR_IN_ONE,
            itemAspectRatios = ratios,
        )
        assertEquals(595, a4Spec.pageWidthPt)
        assertEquals(842, a4Spec.pageHeightPt)
        assertEquals(2, a4Spec.totalPages)
        assertEquals(5, a4Spec.slots.size)
        assertEquals(2, a4Spec.cutGuideLines.size)
        assertEquals(0, a4Spec.slots[0].pageIndex)
        assertEquals(0, a4Spec.slots[3].pageIndex)
        assertEquals(1, a4Spec.slots[4].pageIndex)

        val page0Slots = a4Spec.slots.filter { it.pageIndex == 0 }
        for (i in page0Slots.indices) {
            assertInsidePage(page0Slots[i].contentRect, a4Spec.pageWidthPt, a4Spec.pageHeightPt)
            for (j in i + 1 until page0Slots.size) {
                assertFalse(rectsOverlap(page0Slots[i].cellRect, page0Slots[j].cellRect))
            }
        }
    }

    @Test
    fun nozzleTestLayoutGeneratesAllCmykOrBlackOnlySectionsWithinA4Bounds() {
        val fullSpec = StudioLayoutCalculator.calculateNozzleTestLayout(
            mode = NozzleTestMode.ALL_CMYK,
            includeAlignmentGrid = true,
        )
        assertEquals(595, fullSpec.pageWidthPt)
        assertEquals(842, fullSpec.pageHeightPt)
        assertEquals(
            listOf(NozzleChannel.CYAN, NozzleChannel.MAGENTA, NozzleChannel.YELLOW, NozzleChannel.BLACK),
            fullSpec.channelSections.map { it.channel },
        )
        assertNotNull(fullSpec.alignmentBoxRect)
        fullSpec.channelSections.forEach { sec ->
            assertInsidePage(sec.staircaseRect, fullSpec.pageWidthPt, fullSpec.pageHeightPt)
            assertEquals(4, sec.solidSwatches.size)
            sec.solidSwatches.forEach { (_, swatchRect) ->
                assertInsidePage(swatchRect, fullSpec.pageWidthPt, fullSpec.pageHeightPt)
            }
        }
        assertInsidePage(fullSpec.alignmentBoxRect!!, fullSpec.pageWidthPt, fullSpec.pageHeightPt)
        assertInsidePage(fullSpec.textSampleRect, fullSpec.pageWidthPt, fullSpec.pageHeightPt)

        val blackOnly = StudioLayoutCalculator.calculateNozzleTestLayout(
            mode = NozzleTestMode.BLACK_ONLY,
            includeAlignmentGrid = false,
        )
        assertEquals(listOf(NozzleChannel.BLACK), blackOnly.channelSections.map { it.channel })
        assertNull(blackOnly.alignmentBoxRect)
    }

    private fun assertInsidePage(rect: StudioRect, pageW: Int, pageH: Int) {
        assertTrue("left ${rect.left} < 0", rect.left >= 0f)
        assertTrue("top ${rect.top} < 0", rect.top >= 0f)
        assertTrue("right ${rect.right} > $pageW", rect.right <= pageW.toFloat() + 0.01f)
        assertTrue("bottom ${rect.bottom} > $pageH", rect.bottom <= pageH.toFloat() + 0.01f)
        assertTrue(rect.width > 0f)
        assertTrue(rect.height > 0f)
    }

    private fun rectsOverlap(a: StudioRect, b: StudioRect): Boolean {
        val sepX = a.right <= b.left + 0.01f || b.right <= a.left + 0.01f
        val sepY = a.bottom <= b.top + 0.01f || b.bottom <= a.top + 0.01f
        return !(sepX || sepY)
    }
}
