package com.massbim.massprint.printer.protocol

import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.printer.model.Ieee1284DeviceId
import com.massbim.massprint.printer.model.PrinterProtocolFamily

data class DetectedProtocolInfo(
    val protocolFamily: PrinterProtocolFamily,
    val displayName: String,
    val capabilitiesSummary: String,
    val supportedPapers: List<PaperSize>,
    val defaultPaper: PaperSize,
    val thermalDotsWidth: Int = 384,
    val isUnsupportedGdi: Boolean = false,
    val gdiWarningMessage: String? = null,
)

/**
 * Pure Kotlin printer protocol & closed-GDI detector using USB VID/PID,
 * IEEE-1284 MFG/MDL/CMD strings, USB interface protocol (0x04 = IPP-over-USB),
 * or Bluetooth/Wi-Fi metadata.
 */
object ProtocolDetector {

    const val USB_PROTOCOL_IPP = 0x04
    const val VENDOR_EPSON = 0x04B8 // 1208
    const val VENDOR_CANON = 0x04A9 // 1193
    const val VENDOR_HP = 0x03F0 // 1008
    const val VENDOR_BROTHER = 0x04F9 // 1273
    const val VENDOR_SAMSUNG = 0x04E8 // 1256
    const val VENDOR_XEROX = 0x0924

    private val CLOSED_GDI_MODEL_TOKENS = listOf(
        "LBP2900", "LBP3000", "LBP3010", "LBP3050", "LBP3300", "LBP3310",
        "LBP6000", "LBP6018", "LBP6020", "LBP6030", "LBP6200", "LBP6300",
        "LASER SHOT", "MF3010", "CAPT", "HOSTBASED", "ZJS", "XQX",
    )

    private val EPSON_ESCPR_MODEL_TOKENS = listOf(
        "L3210", "L3250", "L3251", "L3256", "L4150", "L4160", "L4260",
        "L5190", "L5290", "L6170", "L6270", "L6460", "L8050", "L18050", "ET-",
    )

    private val TSPL_NAME_TOKENS = listOf(
        "TSPL", "TSC", "XP-365", "XP-420", "XP-460", "XP-470", "XP-490",
        "GAINSCHA", "ZEBRA", "LABEL", "RESI", "GP-1324", "GP-1124", "HONEYWELL",
    )

    private val THERMAL_80MM_TOKENS = listOf(
        "80MM", "576", "POS-80", "POS80", "XP-80", "XP80", "TM-T82", "TM-T88", "RP80",
    )

    fun detectUsbPrinter(
        vendorId: Int,
        productId: Int,
        interfaceProtocol: Int,
        ieee1284: Ieee1284DeviceId?,
        fallbackProductName: String?,
        fallbackManufacturer: String?,
    ): DetectedProtocolInfo {
        val mfg = ieee1284?.mfg?.takeIf { it.isNotBlank() } ?: fallbackManufacturer.orEmpty()
        val mdl = ieee1284?.mdl?.takeIf { it.isNotBlank() } ?: fallbackProductName.orEmpty()
        val cmdUpper = ieee1284?.cmd.orEmpty().map { it.uppercase() }
        val combinedUpper = "$mfg $mdl ${cmdUpper.joinToString(" ")}".uppercase()

        val displayName = buildString {
            if (mfg.isNotBlank()) append(mfg.trim())
            if (mdl.isNotBlank()) {
                if (isNotEmpty() && !mdl.trim().startsWith(mfg.trim(), ignoreCase = true)) {
                    append(' ')
                }
                append(mdl.trim())
            }
            if (isEmpty()) append("Printer USB (${vendorId.toString(16)}:${productId.toString(16)})")
        }

        // 1. Friendly detection for closed-GDI host-based printers (e.g. Canon CAPT LBP2900)
        if (isClosedGdiPrinter(combinedUpper, cmdUpper)) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.UNSUPPORTED_GDI,
                displayName = displayName,
                capabilitiesSummary = "Protokol GDI tertutup • Perlu komputer host",
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4),
                defaultPaper = PaperSize.A4,
                isUnsupportedGdi = true,
                gdiWarningMessage = "Printer $displayName menggunakan protokol GDI/CAPT tertutup yang hanya bisa dijalankan lewat driver PC Windows/Mac. Mass Print tidak dapat mengirim perintah raster langsung ke printer jenis ini.",
            )
        }

        // 2. IPP-over-USB (interfaceProtocol == 0x04)
        if (interfaceProtocol == USB_PROTOCOL_IPP) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.IPP_DIRECT,
                displayName = displayName,
                capabilitiesSummary = "IPP-over-USB • PWG Raster / PDF Langsung",
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                defaultPaper = PaperSize.A4,
            )
        }

        // 3. Epson ESC/P2 & ESC/P-R
        if (vendorId == VENDOR_EPSON || combinedUpper.contains("EPSON") ||
            cmdUpper.any { it.contains("ESCP") }
        ) {
            val isEscPr = cmdUpper.any { it.contains("ESCPR") || it.contains("ESC/P-R") } ||
                EPSON_ESCPR_MODEL_TOKENS.any { combinedUpper.contains(it) }
            val family = if (isEscPr) PrinterProtocolFamily.EPSON_ESCPR else PrinterProtocolFamily.EPSON_ESCP2
            val summary = if (isEscPr) {
                "USB OTG • Epson ESC/P-R (24-bit RGB)"
            } else {
                "USB OTG • Epson ESC/P2 (PackBits 360/720 DPI)"
            }
            return DetectedProtocolInfo(
                protocolFamily = family,
                displayName = displayName,
                capabilitiesSummary = summary,
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                defaultPaper = PaperSize.A4,
            )
        }

        // 4. Canon IVEC / BJL
        if (vendorId == VENDOR_CANON || combinedUpper.contains("CANON") ||
            cmdUpper.any { it.contains("IVEC") || it.contains("BJL") }
        ) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.CANON_IVEC,
                displayName = displayName,
                capabilitiesSummary = "USB OTG • Canon IVEC / BJL Raster",
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                defaultPaper = PaperSize.A4,
            )
        }

        // 5. HP PCL
        if (vendorId == VENDOR_HP || combinedUpper.contains("HEWLETT") || combinedUpper.contains("HP ") ||
            cmdUpper.any { it.contains("PCL") }
        ) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.HP_PCL,
                displayName = displayName,
                capabilitiesSummary = "USB OTG • HP PCL 3 GUI / PCL 5-6",
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                defaultPaper = PaperSize.A4,
            )
        }

        // 6. Brother Raster
        if (vendorId == VENDOR_BROTHER || combinedUpper.contains("BROTHER") ||
            cmdUpper.any { it.contains("PT-P") || it.contains("HBP") || it.contains("BR") }
        ) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.BROTHER_RASTER,
                displayName = displayName,
                capabilitiesSummary = "USB OTG • Brother Raster",
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                defaultPaper = PaperSize.A4,
            )
        }

        // 7. Samsung / Xerox SPL
        if (vendorId == VENDOR_SAMSUNG || vendorId == VENDOR_XEROX ||
            combinedUpper.contains("SAMSUNG") || combinedUpper.contains("XEROX") ||
            cmdUpper.any { it.contains("SPL") || it.contains("QPDL") }
        ) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.SAMSUNG_SPL,
                displayName = displayName,
                capabilitiesSummary = "USB OTG • Samsung / Xerox SPL",
                supportedPapers = listOf(PaperSize.A4, PaperSize.F4),
                defaultPaper = PaperSize.A4,
            )
        }

        // 8. USB Thermal ESC/POS or TSPL
        if (TSPL_NAME_TOKENS.any { combinedUpper.contains(it) }) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.TSPL_LABEL,
                displayName = displayName,
                capabilitiesSummary = "USB OTG • Label Resi TSPL",
                supportedPapers = listOf(PaperSize.A6, PaperSize.THERMAL_80, PaperSize.THERMAL_58),
                defaultPaper = PaperSize.A6,
                thermalDotsWidth = 576,
            )
        }
        if (cmdUpper.any { it.contains("ESCPOS") || it.contains("ESC/POS") } ||
            combinedUpper.contains("THERMAL") || combinedUpper.contains("POS-")
        ) {
            val is80 = THERMAL_80MM_TOKENS.any { combinedUpper.contains(it) }
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.ESCPOS_THERMAL,
                displayName = displayName,
                capabilitiesSummary = if (is80) "USB OTG • Thermal 80mm (576 dot)" else "USB OTG • Thermal 58mm (384 dot)",
                supportedPapers = listOf(PaperSize.THERMAL_58, PaperSize.THERMAL_80),
                defaultPaper = if (is80) PaperSize.THERMAL_80 else PaperSize.THERMAL_58,
                thermalDotsWidth = if (is80) 576 else 384,
            )
        }

        // Generic fallback: HP PCL / ESC-P2 compatible
        return DetectedProtocolInfo(
            protocolFamily = PrinterProtocolFamily.HP_PCL,
            displayName = displayName,
            capabilitiesSummary = "USB OTG • PCL Generik Class 7",
            supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
            defaultPaper = PaperSize.A4,
        )
    }

    fun detectBluetoothPrinter(deviceName: String?): DetectedProtocolInfo {
        val cleanName = deviceName?.trim().orEmpty().ifEmpty { "Printer Thermal Bluetooth" }
        val upper = cleanName.uppercase()
        if (TSPL_NAME_TOKENS.any { upper.contains(it) }) {
            return DetectedProtocolInfo(
                protocolFamily = PrinterProtocolFamily.TSPL_LABEL,
                displayName = cleanName,
                capabilitiesSummary = "Bluetooth • Label Resi TSPL (Dithering 1-bit)",
                supportedPapers = listOf(PaperSize.A6, PaperSize.THERMAL_80, PaperSize.THERMAL_58),
                defaultPaper = PaperSize.A6,
                thermalDotsWidth = 576,
            )
        }
        val is80 = THERMAL_80MM_TOKENS.any { upper.contains(it) }
        return DetectedProtocolInfo(
            protocolFamily = PrinterProtocolFamily.ESCPOS_THERMAL,
            displayName = cleanName,
            capabilitiesSummary = if (is80) {
                "Bluetooth • Thermal 80mm (576 dot • Dithering)"
            } else {
                "Bluetooth • Thermal 58mm (384 dot • Dithering)"
            },
            supportedPapers = listOf(PaperSize.THERMAL_58, PaperSize.THERMAL_80),
            defaultPaper = if (is80) PaperSize.THERMAL_80 else PaperSize.THERMAL_58,
            thermalDotsWidth = if (is80) 576 else 384,
        )
    }

    private fun isClosedGdiPrinter(combinedUpper: String, cmdUpper: List<String>): Boolean {
        val hasStandardPdl = cmdUpper.any {
            it.contains("PCL") || it.contains("ESCP") || it.contains("IVEC") ||
                it.contains("IPP") || it.contains("PDF") || it.contains("URF") || it.contains("PWG")
        }
        if (hasStandardPdl) return false
        return CLOSED_GDI_MODEL_TOKENS.any { combinedUpper.contains(it) }
    }
}
