package com.massbim.massprint.scanner.escl

import androidx.compose.runtime.Immutable
import com.massbim.massprint.core.workspace.PaperSize
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.net.URI
import java.util.Locale

enum class EsclTransportType(val label: String) {
    WIFI_MDNS("Wi-Fi (AirScan / eSCL)"),
    USB_IPP_OVER_USB("Kabel USB (IPP-over-USB)"),
}

enum class EsclInputSource(
    val label: String,
    val wireSource: String,
    val isDuplex: Boolean = false,
) {
    PLATEN("Kaca Datar", "Platen", isDuplex = false),
    ADF_SIMPLEX("ADF 1 Sisi", "Feeder", isDuplex = false),
    ADF_DUPLEX("ADF Bolak-Balik", "Feeder", isDuplex = true),
}

enum class EsclColorMode(
    val label: String,
    val wireValue: String,
) {
    RGB24("Berwarna", "RGB24"),
    GRAYSCALE8("Abu-abu", "Grayscale8"),
    BLACK_AND_WHITE1("Hitam-Putih", "BlackAndWhite1"),
    ;

    companion object {
        fun fromWire(value: String): EsclColorMode? {
            val clean = value.trim()
            return entries.firstOrNull { it.wireValue.equals(clean, ignoreCase = true) }
        }
    }
}

enum class EsclScannerState {
    IDLE,
    PROCESSING,
    STOPPED,
    UNKNOWN,
    ;

    companion object {
        fun fromWire(raw: String?): EsclScannerState {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "idle" -> IDLE
                "processing" -> PROCESSING
                "stopped", "down" -> STOPPED
                else -> UNKNOWN
            }
        }
    }
}

@Immutable
data class EsclScannerStatus(
    val state: EsclScannerState = EsclScannerState.UNKNOWN,
    val adfState: String? = null,
    val rawStateLabel: String = "Unknown",
) {
    val isAdfLoaded: Boolean
        get() = adfState.equals("ScannerAdfLoaded", ignoreCase = true)
}

@Immutable
data class EsclCapabilities(
    val makeAndModel: String = "Scanner eSCL",
    val serialNumber: String? = null,
    val maxWidth300: Int = 2550,
    val maxHeight300: Int = 3508,
    val adfMaxWidth300: Int? = null,
    val adfMaxHeight300: Int? = null,
    val supportsPlaten: Boolean = true,
    val supportsAdf: Boolean = false,
    val supportsAdfDuplex: Boolean = false,
    val supportedResolutionsDpi: List<Int> = listOf(150, 200, 300),
    val supportedColorModes: List<EsclColorMode> = listOf(
        EsclColorMode.RGB24,
        EsclColorMode.GRAYSCALE8,
        EsclColorMode.BLACK_AND_WHITE1,
    ),
    val supportedDocumentFormats: List<String> = listOf("image/jpeg"),
) {
    fun availableInputSources(): List<EsclInputSource> = buildList {
        if (supportsPlaten) add(EsclInputSource.PLATEN)
        if (supportsAdf) add(EsclInputSource.ADF_SIMPLEX)
        if (supportsAdf && supportsAdfDuplex) add(EsclInputSource.ADF_DUPLEX)
    }.ifEmpty { listOf(EsclInputSource.PLATEN) }

    fun preferredDocumentFormat(): String {
        val normalized = supportedDocumentFormats.map { it.lowercase(Locale.ROOT) }
        return when {
            "image/jpeg" in normalized -> "image/jpeg"
            "image/png" in normalized -> "image/png"
            "application/pdf" in normalized -> "application/pdf"
            else -> supportedDocumentFormats.firstOrNull() ?: "image/jpeg"
        }
    }
}

@Immutable
data class DiscoveredEsclScanner(
    val id: String,
    val displayName: String,
    val transport: EsclTransportType,
    val wifiHost: String? = null,
    val wifiPort: Int = 80,
    val useTls: Boolean = false,
    val resourceRoot: String = "eSCL",
    val usbDeviceName: String? = null,
    val vendorId: Int? = null,
    val productId: Int? = null,
    val usbInterfaceNumber: Int? = null,
    val needsPermission: Boolean = false,
    val capabilitiesSummary: String = "",
    val capabilities: EsclCapabilities? = null,
) {
    fun endpointPath(suffix: String): String {
        val root = EsclXmlCodec.normalizeResourceRoot(resourceRoot)
        val cleanSuffix = suffix.trimStart('/')
        return "/$root/$cleanSuffix"
    }
}

@Immutable
data class EsclScanSettings(
    val inputSource: EsclInputSource = EsclInputSource.PLATEN,
    val colorMode: EsclColorMode = EsclColorMode.RGB24,
    val resolutionDpi: Int = 300,
    val paperSize: PaperSize = PaperSize.A4,
    val documentFormat: String = "image/jpeg",
)

data class EsclHttpResponse(
    val statusCode: Int,
    val statusReason: String = "",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray = ByteArray(0),
) {
    val contentType: String
        get() = headers["content-type"]?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()

    val location: String?
        get() = headers["location"]?.trim()?.takeIf { it.isNotEmpty() }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EsclHttpResponse) return false
        return statusCode == other.statusCode &&
            statusReason == other.statusReason &&
            headers == other.headers &&
            body.contentEquals(other.body)
    }

    override fun hashCode(): Int {
        var result = statusCode
        result = 31 * result + statusReason.hashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + body.contentHashCode()
        return result
    }
}

@Immutable
data class EsclScanProgress(
    val message: String,
    val pagesCollected: Int = 0,
    val isIndeterminate: Boolean = true,
)

object EsclXmlCodec {

    fun normalizeResourceRoot(raw: String?): String {
        val trimmed = raw.orEmpty().trim().trim('/')
        return if (trimmed.isBlank()) "eSCL" else trimmed
    }

    fun normalizeJobLocationPath(
        locationHeader: String,
        defaultRoot: String = "eSCL",
    ): String {
        val raw = locationHeader.trim()
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            val parsedPath = runCatching { URI(raw).rawPath }.getOrNull()
            if (!parsedPath.isNullOrBlank()) {
                return if (parsedPath.startsWith("/")) parsedPath.trimEnd('/') else "/${parsedPath.trimEnd('/')}"
            }
        }
        val clean = raw.trimEnd('/')
        return when {
            clean.startsWith("/") -> clean
            clean.isNotBlank() -> "/${normalizeResourceRoot(defaultRoot)}/$clean"
            else -> "/${normalizeResourceRoot(defaultRoot)}/ScanJobs/1"
        }
    }

    fun computeScanRegion300(
        paperSize: PaperSize,
        maxWidth300: Int,
        maxHeight300: Int,
    ): Pair<Int, Int> {
        val (idealW, idealH) = when (paperSize) {
            PaperSize.F4 -> 2539 to 3898
            PaperSize.A6 -> 1240 to 1748
            PaperSize.A4,
            PaperSize.THERMAL_58,
            PaperSize.THERMAL_80,
            -> 2480 to 3508
        }
        val safeMaxW = maxWidth300.coerceAtLeast(300)
        val safeMaxH = maxHeight300.coerceAtLeast(300)
        return idealW.coerceIn(300, safeMaxW) to idealH.coerceIn(300, safeMaxH)
    }

    fun buildScanSettingsXml(
        settings: EsclScanSettings,
        capabilities: EsclCapabilities? = null,
    ): String {
        val isFeeder = settings.inputSource != EsclInputSource.PLATEN
        val maxW = if (isFeeder && capabilities?.adfMaxWidth300 != null) {
            capabilities.adfMaxWidth300
        } else {
            capabilities?.maxWidth300 ?: 2550
        }
        val maxH = if (isFeeder && capabilities?.adfMaxHeight300 != null) {
            capabilities.adfMaxHeight300
        } else {
            capabilities?.maxHeight300 ?: if (settings.paperSize == PaperSize.F4) 3898 else 3508
        }
        val (width300, height300) = computeScanRegion300(settings.paperSize, maxW, maxH)
        val safeDpi = capabilities?.supportedResolutionsDpi
            ?.takeIf { it.isNotEmpty() }
            ?.let { supported ->
                if (settings.resolutionDpi in supported) settings.resolutionDpi
                else supported.minByOrNull { kotlin.math.abs(it - settings.resolutionDpi) } ?: settings.resolutionDpi
            }
            ?: settings.resolutionDpi.coerceIn(75, 1200)

        val safeColor = capabilities?.supportedColorModes
            ?.takeIf { it.isNotEmpty() }
            ?.let { modes -> if (settings.colorMode in modes) settings.colorMode else modes.first() }
            ?: settings.colorMode

        val safeFormat = settings.documentFormat.ifBlank {
            capabilities?.preferredDocumentFormat() ?: "image/jpeg"
        }

        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<scan:ScanSettings xmlns:scan=\"http://schemas.hp.com/imaging/escl/2011/05/03\" ")
            append("xmlns:pwg=\"http://www.pwg.org/schemas/2010/12/sm\">\n")
            append("  <pwg:Version>2.6</pwg:Version>\n")
            append("  <scan:Intent>Document</scan:Intent>\n")
            append("  <pwg:ScanRegions>\n")
            append("    <pwg:ScanRegion>\n")
            append("      <pwg:ContentRegionUnits>escl:ThreeHundredthsOfInches</pwg:ContentRegionUnits>\n")
            append("      <pwg:XOffset>0</pwg:XOffset>\n")
            append("      <pwg:YOffset>0</pwg:YOffset>\n")
            append("      <pwg:Width>$width300</pwg:Width>\n")
            append("      <pwg:Height>$height300</pwg:Height>\n")
            append("    </pwg:ScanRegion>\n")
            append("  </pwg:ScanRegions>\n")
            append("  <pwg:InputSource>${settings.inputSource.wireSource}</pwg:InputSource>\n")
            if (isFeeder) {
                append("  <scan:Duplex>${settings.inputSource.isDuplex}</scan:Duplex>\n")
            }
            append("  <scan:ColorMode>${safeColor.wireValue}</scan:ColorMode>\n")
            append("  <scan:DocumentFormat>${escapeXml(safeFormat)}</scan:DocumentFormat>\n")
            append("  <scan:XResolution>$safeDpi</scan:XResolution>\n")
            append("  <scan:YResolution>$safeDpi</scan:YResolution>\n")
            append("</scan:ScanSettings>\n")
        }
    }

    fun parseScannerCapabilities(xml: String): EsclCapabilities {
        if (xml.isBlank()) return EsclCapabilities()
        var makeAndModel = ""
        var serialNumber: String? = null
        var platenFound = false
        var adfFound = false
        var adfDuplexFound = false
        var platenMaxW: Int? = null
        var platenMaxH: Int? = null
        var adfMaxW: Int? = null
        var adfMaxH: Int? = null
        val resolutions = linkedSetOf<Int>()
        val colorModes = linkedSetOf<EsclColorMode>()
        val formats = linkedSetOf<String>()

        val sectionStack = ArrayDeque<String>()

        try {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.orEmpty()
                        sectionStack.addLast(tag)
                        when {
                            tag.equals("Platen", ignoreCase = true) -> platenFound = true
                            tag.equals("Adf", ignoreCase = true) -> adfFound = true
                            tag.equals("AdfDuplexInputCaps", ignoreCase = true) -> {
                                adfFound = true
                                adfDuplexFound = true
                            }
                            tag.equals("MakeAndModel", ignoreCase = true) -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty()) makeAndModel = text
                                sectionStack.removeLastOrNull()
                            }
                            tag.equals("SerialNumber", ignoreCase = true) -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty()) serialNumber = text
                                sectionStack.removeLastOrNull()
                            }
                            tag.equals("MaxWidth", ignoreCase = true) -> {
                                val v = safeNextText(parser).trim().toIntOrNull()
                                if (v != null && v > 0) {
                                    if (sectionStack.any { it.contains("Adf", ignoreCase = true) }) {
                                        adfMaxW = maxOf(adfMaxW ?: 0, v)
                                    } else {
                                        platenMaxW = maxOf(platenMaxW ?: 0, v)
                                    }
                                }
                                sectionStack.removeLastOrNull()
                            }
                            tag.equals("MaxHeight", ignoreCase = true) -> {
                                val v = safeNextText(parser).trim().toIntOrNull()
                                if (v != null && v > 0) {
                                    if (sectionStack.any { it.contains("Adf", ignoreCase = true) }) {
                                        adfMaxH = maxOf(adfMaxH ?: 0, v)
                                    } else {
                                        platenMaxH = maxOf(platenMaxH ?: 0, v)
                                    }
                                }
                                sectionStack.removeLastOrNull()
                            }
                            tag.equals("XResolution", ignoreCase = true) -> {
                                val dpi = safeNextText(parser).trim().toIntOrNull()
                                if (dpi != null && dpi in 75..1200) {
                                    resolutions.add(dpi)
                                }
                                sectionStack.removeLastOrNull()
                            }
                            tag.equals("ColorMode", ignoreCase = true) -> {
                                EsclColorMode.fromWire(safeNextText(parser))?.let { colorModes.add(it) }
                                sectionStack.removeLastOrNull()
                            }
                            tag.equals("DocumentFormat", ignoreCase = true) ||
                                tag.equals("DocumentFormatExt", ignoreCase = true) -> {
                                val fmt = safeNextText(parser).trim().lowercase(Locale.ROOT)
                                if (fmt == "image/jpeg" || fmt == "image/png" || fmt == "application/pdf") {
                                    formats.add(fmt)
                                }
                                sectionStack.removeLastOrNull()
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        sectionStack.removeLastOrNull()
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Throwable) {
        }

        val sortedDpi = resolutions.sorted().ifEmpty { listOf(150, 200, 300) }
        val resolvedColors = colorModes.toList().ifEmpty {
            listOf(EsclColorMode.RGB24, EsclColorMode.GRAYSCALE8, EsclColorMode.BLACK_AND_WHITE1)
        }
        val resolvedFormats = formats.toList().ifEmpty { listOf("image/jpeg") }

        return EsclCapabilities(
            makeAndModel = makeAndModel.ifBlank { "Scanner eSCL" },
            serialNumber = serialNumber,
            maxWidth300 = platenMaxW ?: adfMaxW ?: 2550,
            maxHeight300 = platenMaxH ?: adfMaxH ?: 3508,
            adfMaxWidth300 = adfMaxW,
            adfMaxHeight300 = adfMaxH,
            supportsPlaten = platenFound || !adfFound,
            supportsAdf = adfFound,
            supportsAdfDuplex = adfDuplexFound,
            supportedResolutionsDpi = sortedDpi,
            supportedColorModes = resolvedColors,
            supportedDocumentFormats = resolvedFormats,
        )
    }

    fun parseScannerStatus(xml: String): EsclScannerStatus {
        if (xml.isBlank()) return EsclScannerStatus()
        var stateRaw: String? = null
        var adfStateRaw: String? = null

        try {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    val tag = parser.name.orEmpty()
                    if (tag.equals("State", ignoreCase = true) && stateRaw == null) {
                        stateRaw = safeNextText(parser).trim()
                    } else if (tag.equals("AdfState", ignoreCase = true)) {
                        adfStateRaw = safeNextText(parser).trim()
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Throwable) {
        }

        val state = EsclScannerState.fromWire(stateRaw)
        return EsclScannerStatus(
            state = state,
            adfState = adfStateRaw,
            rawStateLabel = stateRaw ?: "Unknown",
        )
    }

    fun hasCompleteHttpResponse(buffer: ByteArray, validLength: Int): Boolean {
        val headerEnd = indexOfHeaderTerminator(buffer, validLength)
        if (headerEnd < 0) return false
        val bodyStart = headerEnd + 4
        val headerText = String(buffer, 0, headerEnd, Charsets.ISO_8859_1)
        val headers = parseHeadersMap(headerText)

        val contentLength = headers["content-length"]?.toIntOrNull()
        if (contentLength != null) {
            return validLength >= bodyStart + contentLength
        }

        val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        if (isChunked) {
            return isChunkedBodyComplete(buffer, bodyStart, validLength)
        }

        // e.g. 201 Created / 204 / 404 / 503 with zero body or Content-Length omitted
        val statusCode = headerText.lineSequence().firstOrNull()
            ?.split(' ')
            ?.getOrNull(1)
            ?.toIntOrNull()
        return statusCode == 201 || statusCode == 204 || statusCode == 404 || statusCode == 410 || statusCode == 503
    }

    fun parseHttpResponse(rawBytes: ByteArray): EsclHttpResponse {
        if (rawBytes.isEmpty()) {
            return EsclHttpResponse(statusCode = 0, statusReason = "Respons kosong")
        }
        val headerEnd = indexOfHeaderTerminator(rawBytes, rawBytes.size)
        if (headerEnd < 0) {
            return EsclHttpResponse(
                statusCode = 0,
                statusReason = "Header HTTP tidak lengkap",
                body = rawBytes,
            )
        }
        val headerText = String(rawBytes, 0, headerEnd, Charsets.ISO_8859_1)
        val lines = headerText.split("\r\n")
        val statusLine = lines.firstOrNull().orEmpty()
        val statusParts = statusLine.split(' ', limit = 3)
        val statusCode = statusParts.getOrNull(1)?.toIntOrNull() ?: 0
        val reason = statusParts.getOrNull(2).orEmpty()
        val headers = parseHeadersMap(headerText)

        val bodyStart = headerEnd + 4
        val rawBody = if (bodyStart < rawBytes.size) {
            rawBytes.copyOfRange(bodyStart, rawBytes.size)
        } else {
            ByteArray(0)
        }

        val finalBody = when {
            headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> {
                decodeChunkedBody(rawBody)
            }
            headers["content-length"]?.toIntOrNull() != null -> {
                val len = headers["content-length"]!!.toInt().coerceIn(0, rawBody.size)
                rawBody.copyOf(len)
            }
            else -> rawBody
        }

        return EsclHttpResponse(
            statusCode = statusCode,
            statusReason = reason,
            headers = headers,
            body = finalBody,
        )
    }

    private fun parseHeadersMap(headerText: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        headerText.split("\r\n").drop(1).forEach { line ->
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                val value = line.substring(colon + 1).trim()
                map[key] = value
            }
        }
        return map
    }

    private fun indexOfHeaderTerminator(buf: ByteArray, length: Int): Int {
        for (i in 0 until length - 3) {
            if (buf[i] == '\r'.code.toByte() &&
                buf[i + 1] == '\n'.code.toByte() &&
                buf[i + 2] == '\r'.code.toByte() &&
                buf[i + 3] == '\n'.code.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun isChunkedBodyComplete(buf: ByteArray, bodyStart: Int, validLength: Int): Boolean {
        var pos = bodyStart
        while (pos < validLength) {
            val lineEnd = findCrLf(buf, pos, validLength) ?: return false
            val sizeLine = String(buf, pos, lineEnd - pos, Charsets.US_ASCII).substringBefore(';').trim()
            val chunkSize = sizeLine.toIntOrNull(16) ?: return false
            pos = lineEnd + 2
            if (chunkSize == 0) {
                return validLength >= pos + 2
            }
            if (pos + chunkSize + 2 > validLength) return false
            pos += chunkSize + 2
        }
        return false
    }

    private fun decodeChunkedBody(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var pos = 0
        while (pos < raw.size) {
            val lineEnd = findCrLf(raw, pos, raw.size) ?: break
            val sizeHex = String(raw, pos, lineEnd - pos, Charsets.US_ASCII).substringBefore(';').trim()
            val chunkSize = sizeHex.toIntOrNull(16) ?: break
            pos = lineEnd + 2
            if (chunkSize <= 0) break
            val avail = minOf(chunkSize, raw.size - pos)
            if (avail > 0) {
                out.write(raw, pos, avail)
            }
            pos += chunkSize + 2
        }
        return out.toByteArray()
    }

    private fun findCrLf(buf: ByteArray, from: Int, limit: Int): Int? {
        for (i in from until limit - 1) {
            if (buf[i] == '\r'.code.toByte() && buf[i + 1] == '\n'.code.toByte()) {
                return i
            }
        }
        return null
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun escapeXml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
