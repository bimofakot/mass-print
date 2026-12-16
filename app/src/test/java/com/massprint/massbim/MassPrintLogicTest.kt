package com.massprint.massbim

import com.massprint.massbim.core.workspace.DemoDocuments
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MassPrintLogicTest {

    @Test
    fun smartGuardTriggersOnlyWhenF4DocumentUsesA4Paper() {
        val docF4 = DemoDocuments.suratDinasF4
        val a4Config = PrintConfig(paperSize = PaperSize.A4)
        val f4Config = PrintConfig(paperSize = PaperSize.F4)

        assertTrue(a4Config.isSmartGuardF4Active(docF4))
        assertFalse(f4Config.isSmartGuardF4Active(docF4))
    }

    @Test
    fun resolveSelectedPageNumbersRespectsRangeAndReverseOrder() {
        val normalRange = PrintConfig(pageRangeText = "1-2, 4", reverseOrder = false)
        assertEquals(listOf(1, 2, 4), normalRange.resolveSelectedPageNumbers(5))

        val reversedRange = PrintConfig(pageRangeText = "Semua", reverseOrder = true)
        assertEquals(listOf(3, 2, 1), reversedRange.resolveSelectedPageNumbers(3))
    }
}
