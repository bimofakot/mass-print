package com.massprint.massbim.core.workspace

import androidx.compose.runtime.Immutable

enum class PaperSize(
    val displayName: String,
    val dimensionsLabel: String,
    val widthMm: Float,
    val heightMm: Float,
    val isRoll: Boolean = false,
) {
    A4("A4", "210 × 297 mm", 210f, 297f),
    F4("F4 (Folio)", "215 × 330 mm", 215f, 330f),
    A6("A6", "105 × 148 mm", 105f, 148f),
    THERMAL_58("Thermal 58mm", "58 × 210 mm", 58f, 210f, isRoll = true),
    THERMAL_80("Thermal 80mm", "80 × 240 mm", 80f, 240f, isRoll = true);

    fun aspectRatio(orientation: PrintOrientation): Float {
        return if (isRoll || orientation == PrintOrientation.PORTRAIT) {
            widthMm / heightMm
        } else {
            heightMm / widthMm
        }
    }
}

enum class PrintColorMode(val label: String) {
    COLOR("Berwarna"),
    MONOCHROME("Hitam-Putih"),
}

enum class PrintQuality(val label: String, val subtitle: String) {
    INK_SAVER("Hemat Tinta", "Cepat & irit tinta untuk draf harian"),
    STANDARD("Standar Rapi", "Teks tajam untuk surat, tugas, dan invoice"),
    SHARP_PHOTO("Foto Tajam", "Detail halus untuk foto dan materi visual"),
}

enum class PageCombineMode(val label: String, val pagesPerSheet: Int) {
    NORMAL("Normal", 1),
    TWO_IN_ONE("2-in-1", 2),
    FOUR_IN_ONE("4-in-1", 4),
}

enum class PrintOrientation(val label: String) {
    PORTRAIT("Potret"),
    LANDSCAPE("Lanskap"),
}

enum class DocumentSourceType(val label: String) {
    DOCUMENT("Dokumen"),
    PHOTO("Foto"),
    WEB("Halaman Web"),
}

enum class PageRenderKind {
    DEMO_VECTOR,
    PDF_FILE,
    IMAGE_FILE,
}

@Immutable
data class PrintPage(
    val pageNumber: Int,
    val heading: String,
    val subtitle: String,
    val bodyLines: List<String>,
    val isPhoto: Boolean = false,
    val photoPaletteIndex: Int = 0,
    val hasF4TallLayout: Boolean = false,
    val localUriString: String? = null,
    val renderKind: PageRenderKind = PageRenderKind.DEMO_VECTOR,
    val sourceFilePath: String? = null,
    val sourcePageIndex: Int = 0,
    val pdfPassword: String? = null,
    val intrinsicWidthPx: Int = 0,
    val intrinsicHeightPx: Int = 0,
)

@Immutable
data class PrintDocument(
    val id: String,
    val title: String,
    val sourceType: DocumentSourceType,
    val nativePaperSize: PaperSize,
    val pages: List<PrintPage>,
    val isDemo: Boolean = true,
    val sourceLabel: String = "Dokumen Simulasi",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val workspaceJobId: String? = null,
) {
    val pageCount: Int get() = pages.size
    val isF4Aspect: Boolean get() = nativePaperSize == PaperSize.F4 || pages.any { it.hasF4TallLayout }
}

@Immutable
data class VisualFilterConfig(
    val blackAndWhite: Boolean = false,
    val whitenBackground: Boolean = false,
    val contrast: Float = 1.0f,
)

@Immutable
data class PrintConfig(
    val paperSize: PaperSize = PaperSize.A4,
    val colorMode: PrintColorMode = PrintColorMode.COLOR,
    val copies: Int = 1,
    val pageRangeText: String = "Semua",
    val quality: PrintQuality = PrintQuality.STANDARD,
    val reverseOrder: Boolean = false,
    val combineMode: PageCombineMode = PageCombineMode.NORMAL,
    val orientation: PrintOrientation = PrintOrientation.PORTRAIT,
    val manualDuplex: Boolean = false,
    val filter: VisualFilterConfig = VisualFilterConfig(),
) {
    fun isSmartGuardF4Active(document: PrintDocument): Boolean {
        return document.isF4Aspect && paperSize == PaperSize.A4
    }

    fun resolveSelectedPageNumbers(totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = pageRangeText.trim()
        val baseList = if (trimmed.isEmpty() || trimmed.equals("Semua", ignoreCase = true)) {
            (1..totalPages).toList()
        } else {
            val result = linkedSetOf<Int>()
            trimmed.split(",").forEach { part ->
                val token = part.trim()
                if (token.contains("-")) {
                    val bounds = token.split("-")
                    val start = bounds.getOrNull(0)?.trim()?.toIntOrNull()
                    val end = bounds.getOrNull(1)?.trim()?.toIntOrNull()
                    if (start != null && end != null) {
                        val low = minOf(start, end).coerceIn(1, totalPages)
                        val high = maxOf(start, end).coerceIn(1, totalPages)
                        for (p in low..high) result.add(p)
                    }
                } else {
                    val single = token.toIntOrNull()
                    if (single != null && single in 1..totalPages) {
                        result.add(single)
                    }
                }
            }
            if (result.isEmpty()) (1..totalPages).toList() else result.toList()
        }
        return if (reverseOrder) baseList.reversed() else baseList
    }
}

enum class PrinterProfile(
    val id: String,
    val displayName: String,
    val capabilitiesSummary: String,
    val supportedPapers: List<PaperSize>,
    val defaultPaper: PaperSize,
) {
    EPSON_L350_SIM(
        id = "epson_l350_sim",
        displayName = "Epson L350 (Simulasi)",
        capabilitiesSummary = "Inkjet Warna • A4, F4, A6",
        supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
        defaultPaper = PaperSize.A4,
    ),
    THERMAL_58_SIM(
        id = "thermal_58_sim",
        displayName = "Thermal 58mm (Simulasi)",
        capabilitiesSummary = "Struk Bluetooth • 58 mm / 80 mm",
        supportedPapers = listOf(PaperSize.THERMAL_58, PaperSize.THERMAL_80),
        defaultPaper = PaperSize.THERMAL_58,
    );

    companion object {
        fun fromId(id: String?): PrinterProfile =
            entries.firstOrNull { it.id == id } ?: EPSON_L350_SIM
    }
}

enum class PrintStage {
    IDLE,
    PREPARING,
    SENDING,
    WAITING_PAPER_FLIP,
    COMPLETED,
    CANCELLED,
    ERROR,
}

@Immutable
data class PrintJobSession(
    val stage: PrintStage = PrintStage.IDLE,
    val progress: Float = 0f,
    val statusMessage: String = "",
    val detailMessage: String = "",
    val duplexPass: Int = 0, // 0 = normal, 1 = odd pass, 2 = even pass
    val oddPages: List<Int> = emptyList(),
    val evenPages: List<Int> = emptyList(),
    val isTestPageOneOnly: Boolean = false,
) {
    val isActive: Boolean get() = stage != PrintStage.IDLE
}

@Immutable
data class PrintConfigSnapshot(
    val paperSize: PaperSize = PaperSize.A4,
    val colorMode: PrintColorMode = PrintColorMode.COLOR,
    val copies: Int = 1,
    val pageRangeText: String = "Semua",
    val quality: PrintQuality = PrintQuality.STANDARD,
    val reverseOrder: Boolean = false,
    val combineMode: PageCombineMode = PageCombineMode.NORMAL,
    val orientation: PrintOrientation = PrintOrientation.PORTRAIT,
    val manualDuplex: Boolean = false,
    val blackAndWhite: Boolean = false,
    val whitenBackground: Boolean = false,
    val contrast: Float = 1.0f,
) {
    fun toPrintConfig(): PrintConfig = PrintConfig(
        paperSize = paperSize,
        colorMode = colorMode,
        copies = copies,
        pageRangeText = pageRangeText,
        quality = quality,
        reverseOrder = reverseOrder,
        combineMode = combineMode,
        orientation = orientation,
        manualDuplex = manualDuplex,
        filter = VisualFilterConfig(
            blackAndWhite = blackAndWhite,
            whitenBackground = whitenBackground,
            contrast = contrast,
        ),
    )

    companion object {
        fun fromPrintConfig(config: PrintConfig): PrintConfigSnapshot = PrintConfigSnapshot(
            paperSize = config.paperSize,
            colorMode = config.colorMode,
            copies = config.copies,
            pageRangeText = config.pageRangeText,
            quality = config.quality,
            reverseOrder = config.reverseOrder,
            combineMode = config.combineMode,
            orientation = config.orientation,
            manualDuplex = config.manualDuplex,
            blackAndWhite = config.filter.blackAndWhite,
            whitenBackground = config.filter.whitenBackground,
            contrast = config.filter.contrast,
        )
    }
}

@Immutable
data class PrintHistoryEntry(
    val id: String,
    val documentTitle: String,
    val printerName: String,
    val paperSizeLabel: String,
    val copies: Int,
    val totalPagesPrinted: Int,
    val sourceType: DocumentSourceType,
    val timestampMillis: Long,
    val wasDuplex: Boolean = false,
    val demoDocumentId: String? = null,
    val archivedPdfPath: String? = null,
    val savedConfig: PrintConfigSnapshot = PrintConfigSnapshot(),
)
