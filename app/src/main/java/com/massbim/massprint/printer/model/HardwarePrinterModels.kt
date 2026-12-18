package com.massbim.massprint.printer.model

import androidx.compose.runtime.Immutable
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrinterProfile

enum class PrinterTransport(val label: String) {
    SIMULATION("Simulasi"),
    USB_OTG("USB OTG"),
    BLUETOOTH_SPP("Bluetooth Classic"),
    BLUETOOTH_BLE("Bluetooth LE"),
    WIFI_IPP("Wi-Fi Lokal"),
}

enum class PrinterProtocolFamily(val label: String) {
    SIMULATION("Simulasi"),
    IPP_DIRECT("IPP (PWG Raster / PDF)"),
    EPSON_ESCP2("Epson ESC/P2"),
    EPSON_ESCPR("Epson ESC/P-R"),
    CANON_IVEC("Canon IVEC / BJL"),
    HP_PCL("HP PCL"),
    BROTHER_RASTER("Brother Raster"),
    SAMSUNG_SPL("Samsung / Xerox SPL"),
    ESCPOS_THERMAL("Thermal ESC/POS"),
    TSPL_LABEL("Label TSPL"),
    UNSUPPORTED_GDI("GDI Tertutup (Tidak Didukung)"),
}

@Immutable
data class Ieee1284DeviceId(
    val raw: String,
    val mfg: String = "",
    val mdl: String = "",
    val cmd: List<String> = emptyList(),
    val cls: String = "",
    val des: String = "",
    val vid: Int? = null,
    val pid: Int? = null,
) {
    companion object {
        fun parseFromUsbControlBuffer(buffer: ByteArray, bytesRead: Int): Ieee1284DeviceId? {
            if (bytesRead <= 2 || bytesRead > buffer.size) return null
            val declaredLength = ((buffer[0].toInt() and 0xFF) shl 8) or (buffer[1].toInt() and 0xFF)
            val payloadLength = if (declaredLength in 3..bytesRead) {
                declaredLength - 2
            } else {
                bytesRead - 2
            }
            if (payloadLength <= 0) return null
            val rawString = String(buffer, 2, payloadLength, Charsets.US_ASCII)
                .trim('\u0000', ' ', '\r', '\n')
            return parseRaw(rawString)
        }

        fun parseRaw(rawString: String): Ieee1284DeviceId {
            val map = linkedMapOf<String, String>()
            rawString.split(';').forEach { segment ->
                val idx = segment.indexOf(':')
                if (idx > 0) {
                    val key = segment.substring(0, idx).trim().uppercase()
                    val value = segment.substring(idx + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        map[key] = value
                    }
                }
            }
            val mfg = map["MFG"] ?: map["MANUFACTURER"] ?: ""
            val mdl = map["MDL"] ?: map["MODEL"] ?: ""
            val cmdRaw = map["CMD"] ?: map["COMMAND SET"] ?: ""
            val cmdList = cmdRaw.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val cls = map["CLS"] ?: ""
            val des = map["DES"] ?: ""
            val vid = map["VID"]?.let(::parseHexOrDecInt)
            val pid = map["PID"]?.let(::parseHexOrDecInt)

            return Ieee1284DeviceId(
                raw = rawString,
                mfg = mfg,
                mdl = mdl,
                cmd = cmdList,
                cls = cls,
                des = des,
                vid = vid,
                pid = pid,
            )
        }

        private fun parseHexOrDecInt(raw: String): Int? {
            val cleaned = raw.trim().removePrefix("0x").removePrefix("0X")
            return cleaned.toIntOrNull(16) ?: raw.trim().toIntOrNull()
        }
    }
}

@Immutable
data class DiscoveredPrinter(
    val id: String,
    val displayName: String,
    val transport: PrinterTransport,
    val protocolFamily: PrinterProtocolFamily,
    val vendorId: Int? = null,
    val productId: Int? = null,
    val manufacturer: String? = null,
    val modelName: String? = null,
    val commandSets: List<String> = emptyList(),
    val usbDeviceName: String? = null,
    val usbInterfaceNumber: Int? = null,
    val usbInterfaceProtocol: Int? = null,
    val bluetoothAddress: String? = null,
    val bluetoothName: String? = null,
    val wifiHost: String? = null,
    val wifiPort: Int? = null,
    val ippResourcePath: String? = null,
    val useTls: Boolean = false,
    val capabilitiesSummary: String,
    val supportedPapers: List<PaperSize>,
    val defaultPaper: PaperSize,
    val thermalDotsWidth: Int = 384,
    val isUnsupportedGdi: Boolean = false,
    val gdiWarningMessage: String? = null,
    val needsPermission: Boolean = false,
    val isSimulation: Boolean = false,
    val simulationProfile: PrinterProfile? = null,
    val driverProfileId: String? = null,
    val driverDefaultDpi: Int? = null,
    val driverSourceLabel: String? = null,
) {
    val isThermal: Boolean
        get() = protocolFamily == PrinterProtocolFamily.ESCPOS_THERMAL ||
            protocolFamily == PrinterProtocolFamily.TSPL_LABEL ||
            simulationProfile == PrinterProfile.THERMAL_58_SIM

    val vidPidLabel: String?
        get() = if (vendorId != null && productId != null) {
            "VID ${vendorId.toString(16).uppercase().padStart(4, '0')} • " +
                "PID ${productId.toString(16).uppercase().padStart(4, '0')}"
        } else {
            null
        }

    companion object {
        fun fromSimulation(profile: PrinterProfile): DiscoveredPrinter = DiscoveredPrinter(
            id = "sim:${profile.id}",
            displayName = profile.displayName,
            transport = PrinterTransport.SIMULATION,
            protocolFamily = PrinterProtocolFamily.SIMULATION,
            capabilitiesSummary = profile.capabilitiesSummary,
            supportedPapers = profile.supportedPapers,
            defaultPaper = profile.defaultPaper,
            thermalDotsWidth = if (profile == PrinterProfile.THERMAL_58_SIM) 384 else 0,
            isSimulation = true,
            simulationProfile = profile,
        )
    }
}

enum class PrinterHardwareStatus(val label: String) {
    READY("Siap Mencetak"),
    PAPER_OUT("Kertas Habis"),
    COVER_OPEN("Penutup Terbuka / Error"),
    BUSY("Printer Sedang Sibuk"),
    ERROR("Gangguan Printer"),
    OFFLINE("Tidak Terhubung"),
}

@Immutable
data class PrinterStatusReport(
    val status: PrinterHardwareStatus,
    val message: String,
    val rawBytesHex: String = "",
)

sealed class HardwarePrintOutcome {
    data class Success(
        val bytesSent: Long,
        val peakStripMb: Float,
        val protocolUsed: PrinterProtocolFamily,
        val message: String,
    ) : HardwarePrintOutcome()

    data class HardwareFault(
        val status: PrinterHardwareStatus,
        val message: String,
    ) : HardwarePrintOutcome()

    data object Cancelled : HardwarePrintOutcome()
}
