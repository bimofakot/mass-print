package com.massbim.massprint.converter

import android.content.Context
import android.util.Base64
import android.util.Xml
import com.massbim.massprint.core.workspace.PaperSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

sealed interface OfficeParseResult {
    data class Success(
        val htmlContent: String,
        val detectedPaperSize: PaperSize,
        val summaryLabel: String,
    ) : OfficeParseResult

    data class UnsupportedLegacyFormat(val message: String) : OfficeParseResult
    data class Error(val message: String) : OfficeParseResult
}

sealed interface OfficeToPdfResult {
    data class Success(
        val pdfFile: File,
        val detectedPaperSize: PaperSize,
        val summaryLabel: String,
    ) : OfficeToPdfResult

    data class Error(val message: String) : OfficeToPdfResult
}

/**
 * Pure Kotlin .docx & .xlsx parser using ZipInputStream + XmlPullParser (zero Apache POI).
 * Enforces ZIP magic bytes (50 4B 03 04) and anti-ZIP-bomb limits.
 */
object OfficePureParser {

    const val MAX_XML_ENTRY_BYTES = 10L * 1024L * 1024L // 10 MB per XML
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 30L * 1024L * 1024L
    const val MAX_MEDIA_TOTAL_BYTES = 8L * 1024L * 1024L
    const val MAX_ZIP_ENTRIES = 500
    const val MAX_EXCEL_ROWS = 2_500
    const val MAX_EXCEL_CELLS = 30_000

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(),
        0xCF.toByte(),
        0x11,
        0xE0.toByte(),
        0xA1.toByte(),
        0xB1.toByte(),
        0x1A,
        0xE1.toByte(),
    )

    suspend fun convertOfficeFileToPdf(
        context: Context,
        officeFile: File,
        displayName: String,
        outputPdfFile: File,
    ): OfficeToPdfResult {
        val parsed = withContext(Dispatchers.IO) {
            parseOfficeFile(officeFile, displayName)
        }
        return when (parsed) {
            is OfficeParseResult.UnsupportedLegacyFormat -> OfficeToPdfResult.Error(parsed.message)
            is OfficeParseResult.Error -> OfficeToPdfResult.Error(parsed.message)
            is OfficeParseResult.Success -> {
                when (
                    val webResult = WebPageConverter.convertHtmlToPdf(
                        context = context,
                        title = displayName,
                        htmlContent = parsed.htmlContent,
                        outputPdfFile = outputPdfFile,
                        paperSize = parsed.detectedPaperSize,
                    )
                ) {
                    is WebConvertResult.Success -> OfficeToPdfResult.Success(
                        pdfFile = webResult.pdfFile,
                        detectedPaperSize = parsed.detectedPaperSize,
                        summaryLabel = parsed.summaryLabel,
                    )
                    is WebConvertResult.Error -> OfficeToPdfResult.Error(webResult.message)
                }
            }
        }
    }

    fun parseOfficeFile(file: File, displayName: String): OfficeParseResult {
        if (!file.exists() || file.length() < 4L) {
            return OfficeParseResult.Error("Berkas dokumen kosong atau tidak dapat dibaca.")
        }

        val header = ByteArray(8)
        val headerRead = FileInputStream(file).use { it.read(header) }
        if (headerRead >= 8 && header.copyOfRange(0, 8).contentEquals(OLE2_MAGIC)) {
            return OfficeParseResult.UnsupportedLegacyFormat(
                "Berkas format lama (.doc / .xls biner) belum didukung langsung. " +
                    "Silakan buka di Microsoft Word/Excel, WPS, atau Google Docs lalu pilih 'Simpan Sebagai' format .docx, .xlsx, atau PDF.",
            )
        }
        if (headerRead < 4 || !header.copyOfRange(0, 4).contentEquals(ZIP_MAGIC)) {
            return OfficeParseResult.UnsupportedLegacyFormat(
                "Format berkas tidak dikenali sebagai .docx/.xlsx modern (magic bytes ZIP tidak cocok). " +
                    "Pastikan berkas disimpan ulang sebagai .docx, .xlsx, atau PDF.",
            )
        }

        return runCatching {
            val entries = extractSafeZipEntries(file)
            val isDocx = entries.containsKey("word/document.xml")
            val isXlsx = entries.keys.any { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") } ||
                entries.containsKey("xl/workbook.xml")

            when {
                isDocx -> parseDocxEntries(entries, displayName)
                isXlsx -> parseXlsxEntries(entries, displayName)
                else -> OfficeParseResult.Error(
                    "Struktur ZIP berkas tidak berisi dokumen Word (.docx) atau Excel (.xlsx) yang valid.",
                )
            }
        }.getOrElse { err ->
            OfficeParseResult.Error(
                err.localizedMessage ?: "Gagal mengurai dokumen Office karena melebihi batas aman atau rusak.",
            )
        }
    }

    private fun extractSafeZipEntries(file: File): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        var totalMediaBytes = 0L
        var entryCount = 0

        ZipInputStream(FileInputStream(file).buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw SecurityException("Berkas melebihi batas aman jumlah entri ZIP ($MAX_ZIP_ENTRIES).")
                }
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val name = entry.name.replace('\\', '/')
                val isXml = name.endsWith(".xml", ignoreCase = true) || name.endsWith(".rels", ignoreCase = true)
                val isMedia = name.startsWith("word/media/", ignoreCase = true)

                if (!isXml && !isMedia) {
                    zis.closeEntry()
                    continue
                }

                val limit = if (isMedia) {
                    minOf(4L * 1024L * 1024L, MAX_MEDIA_TOTAL_BYTES - totalMediaBytes)
                } else {
                    MAX_XML_ENTRY_BYTES
                }
                if (limit <= 0L) {
                    zis.closeEntry()
                    continue
                }

                val bytes = readBounded(zis, limit)
                totalBytes += bytes.size
                if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw SecurityException("Ukuran dekompresi dokumen melebihi batas aman anti-ZIP-bomb.")
                }
                if (isMedia) {
                    totalMediaBytes += bytes.size
                }
                result[name] = bytes
                zis.closeEntry()
            }
        }
        return result
    }

    private fun readBounded(input: InputStream, maxBytes: Long): ByteArray {
        val bounded = BoundedZipEntryInputStream(input, maxBytes)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = bounded.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private class BoundedZipEntryInputStream(
        input: InputStream,
        private val maxBytes: Long,
    ) : FilterInputStream(input) {
        private var bytesRead = 0L

        override fun read(): Int {
            val b = super.read()
            if (b != -1) {
                bytesRead++
                if (bytesRead > maxBytes) {
                    throw SecurityException("Ukuran entri XML melebihi batas aman ${maxBytes / (1024 * 1024)} MB.")
                }
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) {
                bytesRead += count
                if (bytesRead > maxBytes) {
                    throw SecurityException("Ukuran entri XML melebihi batas aman ${maxBytes / (1024 * 1024)} MB.")
                }
            }
            return count
        }
    }

    // =========================================================================
    // WORD (.docx) PARSER
    // =========================================================================

    private fun parseDocxEntries(
        entries: Map<String, ByteArray>,
        displayName: String,
    ): OfficeParseResult {
        val docXml = entries["word/document.xml"]
            ?: return OfficeParseResult.Error("Isi dokumen word/document.xml tidak ditemukan.")

        val relsMap = entries["word/_rels/document.xml.rels"]?.let(::parseRelationships) ?: emptyMap()
        val mediaBase64Map = buildMap<String, String> {
            relsMap.forEach { (rId, target) ->
                val normalizedPath = if (target.startsWith("/")) {
                    target.removePrefix("/")
                } else if (target.startsWith("word/")) {
                    target
                } else {
                    "word/$target"
                }
                val bytes = entries[normalizedPath]
                if (bytes != null && bytes.isNotEmpty()) {
                    val mime = guessImageMime(normalizedPath)
                    val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    put(rId, "data:$mime;base64,$encoded")
                }
            }
        }

        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(docXml.inputStream(), "UTF-8")
        }

        val bodyHtml = StringBuilder()
        var detectedPaper = PaperSize.A4
        var inTable = false
        var inRow = false
        var inCell = false
        var inParagraph = false
        var inRun = false
        var isBold = false
        var isItalic = false
        var paragraphStyle = ""
        val paragraphHtml = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "pgSz" -> {
                        val wTwips = attrByLocalName(parser, "w")?.toIntOrNull()
                        val hTwips = attrByLocalName(parser, "h")?.toIntOrNull()
                        if (wTwips != null && hTwips != null && wTwips > 0 && hTwips > 0) {
                            val longMm = maxOf(wTwips, hTwips) * 25.4f / 1440f
                            val shortMm = minOf(wTwips, hTwips) * 25.4f / 1440f
                            if ((longMm / shortMm.coerceAtLeast(1f)) >= 1.47f || longMm >= 312f) {
                                detectedPaper = PaperSize.F4
                            }
                        }
                    }
                    "tbl" -> {
                        inTable = true
                        bodyHtml.append("<table>")
                    }
                    "tr" -> if (inTable) {
                        inRow = true
                        bodyHtml.append("<tr>")
                    }
                    "tc" -> if (inRow) {
                        inCell = true
                        bodyHtml.append("<td>")
                    }
                    "p" -> {
                        inParagraph = true
                        paragraphStyle = ""
                        paragraphHtml.setLength(0)
                    }
                    "pStyle" -> if (inParagraph) {
                        paragraphStyle = attrByLocalName(parser, "val").orEmpty()
                    }
                    "r" -> if (inParagraph) {
                        inRun = true
                        isBold = false
                        isItalic = false
                    }
                    "b" -> if (inRun) {
                        val v = attrByLocalName(parser, "val")
                        isBold = v != "0" && v != "false"
                    }
                    "i" -> if (inRun) {
                        val v = attrByLocalName(parser, "val")
                        isItalic = v != "0" && v != "false"
                    }
                    "br" -> if (inParagraph) {
                        paragraphHtml.append("<br/>")
                    }
                    "tab" -> if (inParagraph) {
                        paragraphHtml.append("&nbsp;&nbsp;&nbsp;&nbsp;")
                    }
                    "t" -> if (inParagraph) {
                        val text = runCatching { parser.nextText() }.getOrDefault("")
                        if (text.isNotEmpty()) {
                            val escaped = escapeHtml(text)
                            when {
                                isBold && isItalic -> paragraphHtml.append("<b><i>$escaped</i></b>")
                                isBold -> paragraphHtml.append("<b>$escaped</b>")
                                isItalic -> paragraphHtml.append("<i>$escaped</i>")
                                else -> paragraphHtml.append(escaped)
                            }
                        }
                    }
                    "blip" -> if (inParagraph) {
                        val embedId = attrByLocalName(parser, "embed") ?: attrByLocalName(parser, "link")
                        val dataUri = embedId?.let { mediaBase64Map[it] }
                        if (dataUri != null) {
                            paragraphHtml.append("<div class=\"img-wrap\"><img src=\"$dataUri\" alt=\"Gambar Dokumen\"/></div>")
                        }
                    }
                    "imagedata" -> if (inParagraph) {
                        val relId = attrByLocalName(parser, "id")
                        val dataUri = relId?.let { mediaBase64Map[it] }
                        if (dataUri != null) {
                            paragraphHtml.append("<div class=\"img-wrap\"><img src=\"$dataUri\" alt=\"Gambar Dokumen\"/></div>")
                        }
                    }
                }

                XmlPullParser.END_TAG -> when (tag) {
                    "r" -> inRun = false
                    "p" -> {
                        if (inParagraph) {
                            val content = paragraphHtml.toString().ifBlank { "&nbsp;" }
                            val tagHtml = when {
                                paragraphStyle.contains("Heading1", true) || paragraphStyle.equals("Title", true) -> "h1"
                                paragraphStyle.contains("Heading2", true) || paragraphStyle.equals("Subtitle", true) -> "h2"
                                paragraphStyle.contains("Heading3", true) -> "h3"
                                else -> "p"
                            }
                            bodyHtml.append("<$tagHtml>$content</$tagHtml>")
                            inParagraph = false
                        }
                    }
                    "tc" -> if (inCell) {
                        bodyHtml.append("</td>")
                        inCell = false
                    }
                    "tr" -> if (inRow) {
                        bodyHtml.append("</tr>")
                        inRow = false
                    }
                    "tbl" -> if (inTable) {
                        bodyHtml.append("</table>")
                        inTable = false
                    }
                }
            }
            event = parser.next()
        }

        val fullHtml = buildCleanHtmlDocument(
            title = displayName,
            extraCss = """
                h1 { font-size: 18px; margin: 12px 0 8px; color: #0f172a; }
                h2 { font-size: 15px; margin: 10px 0 6px; color: #1e293b; }
                h3 { font-size: 13px; margin: 8px 0 4px; color: #334155; }
                p { margin: 4px 0 7px; font-size: 12.5px; line-height: 1.5; }
                table { width: 100%; border-collapse: collapse; margin: 10px 0; table-layout: fixed; }
                td { border: 1px solid #cbd5e1; padding: 6px; font-size: 11.5px; vertical-align: top; word-wrap: break-word; }
                .img-wrap { margin: 8px 0; text-align: center; }
                img { max-width: 100%; height: auto; border-radius: 4px; }
            """.trimIndent(),
            bodyHtml = bodyHtml.toString(),
        )

        return OfficeParseResult.Success(
            htmlContent = fullHtml,
            detectedPaperSize = detectedPaper,
            summaryLabel = "Word (.docx) • ${mediaBase64Map.size} gambar tersemat",
        )
    }

    // =========================================================================
    // EXCEL (.xlsx) PARSER — All Sheets Sequentially + Fit All Columns to 1 Page Width
    // =========================================================================

    private fun parseXlsxEntries(
        entries: Map<String, ByteArray>,
        displayName: String,
    ): OfficeParseResult {
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings) ?: emptyList()
        val sheetTargets = resolveXlsxSheets(entries)
        if (sheetTargets.isEmpty()) {
            return OfficeParseResult.Error("Tidak ada lembar kerja (worksheet) ditemukan pada berkas Excel.")
        }

        val bodyHtml = StringBuilder()
        var totalRowsAcrossSheets = 0
        var totalCellsAcrossSheets = 0
        var maxColumnCount = 1
        var truncatedBySafetyLimit = false

        sheetTargets.forEachIndexed { sheetIdx, (sheetTitle, sheetPath) ->
            val sheetBytes = entries[sheetPath] ?: return@forEachIndexed
            if (totalRowsAcrossSheets >= MAX_EXCEL_ROWS || totalCellsAcrossSheets >= MAX_EXCEL_CELLS) {
                truncatedBySafetyLimit = true
                return@forEachIndexed
            }

            val parsedRows = parseWorksheetRows(
                sheetXml = sheetBytes,
                sharedStrings = sharedStrings,
                remainingRowsBudget = MAX_EXCEL_ROWS - totalRowsAcrossSheets,
                remainingCellsBudget = MAX_EXCEL_CELLS - totalCellsAcrossSheets,
            )
            totalRowsAcrossSheets += parsedRows.rows.size
            totalCellsAcrossSheets += parsedRows.totalCells
            if (parsedRows.maxColumns > maxColumnCount) {
                maxColumnCount = parsedRows.maxColumns
            }
            if (parsedRows.truncated) {
                truncatedBySafetyLimit = true
            }

            if (sheetIdx > 0) {
                bodyHtml.append("<hr class=\"sheet-sep\"/>")
            }
            bodyHtml.append("<h2>${escapeHtml(sheetTitle)}</h2>")

            if (parsedRows.rows.isEmpty()) {
                bodyHtml.append("<p class=\"empty-note\">(Lembar kerja kosong)</p>")
            } else {
                val colCount = parsedRows.maxColumns.coerceAtLeast(1)
                val dynamicFontPx = when {
                    colCount >= 12 -> 8.5f
                    colCount >= 8 -> 9.5f
                    colCount >= 5 -> 10.5f
                    else -> 11.5f
                }
                bodyHtml.append("<table style=\"font-size:${dynamicFontPx}px;\">")
                parsedRows.rows.forEachIndexed { rIdx, rowCells ->
                    bodyHtml.append("<tr>")
                    for (c in 0 until colCount) {
                        val valText = escapeHtml(rowCells.getOrElse(c) { "" })
                        val cellTag = if (rIdx == 0) "th" else "td"
                        bodyHtml.append("<$cellTag>$valText</$cellTag>")
                    }
                    bodyHtml.append("</tr>")
                }
                bodyHtml.append("</table>")
            }
        }

        if (truncatedBySafetyLimit) {
            bodyHtml.append(
                "<p class=\"empty-note\">Catatan Keamanan: Sebagian baris di atas batas aman ($MAX_EXCEL_ROWS baris) dipotong untuk menjaga kestabilan memori ponsel.</p>",
            )
        }

        val fullHtml = buildCleanHtmlDocument(
            title = displayName,
            extraCss = """
                @page { size: auto; margin: 10mm; }
                h2 { font-size: 14px; margin: 10px 0 6px; color: #0f172a; }
                table {
                    width: 100%;
                    max-width: 100%;
                    table-layout: fixed;
                    border-collapse: collapse;
                    margin-bottom: 12px;
                }
                th, td {
                    border: 1px solid #cbd5e1;
                    padding: 4px 5px;
                    text-align: left;
                    vertical-align: top;
                    word-wrap: break-word;
                    overflow-wrap: anywhere;
                }
                th {
                    background: #e2e8f0;
                    color: #0f172a;
                    font-weight: 700;
                }
                tr:nth-child(even) td { background: #f8fafc; }
                .sheet-sep { border: 0; border-top: 2px dashed #94a3b8; margin: 16px 0; }
                .empty-note { color: #64748b; font-size: 11px; font-style: italic; }
            """.trimIndent(),
            bodyHtml = bodyHtml.toString(),
        )

        return OfficeParseResult.Success(
            htmlContent = fullHtml,
            detectedPaperSize = PaperSize.A4,
            summaryLabel = "Excel (.xlsx) • ${sheetTargets.size} sheet • Fit 1 Page Width",
        )
    }

    private fun resolveXlsxSheets(entries: Map<String, ByteArray>): List<Pair<String, String>> {
        val workbookBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        val rels = relsBytes?.let(::parseRelationships).orEmpty()

        val fromWorkbook = mutableListOf<Pair<String, String>>()
        if (workbookBytes != null) {
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(workbookBytes.inputStream(), "UTF-8")
            }
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "sheet") {
                    val sheetName = attrByLocalName(parser, "name") ?: "Sheet"
                    val rId = attrByLocalName(parser, "id")
                    val target = rId?.let { rels[it] }
                    val resolvedPath = target?.let { raw ->
                        when {
                            raw.startsWith("/") -> raw.removePrefix("/")
                            raw.startsWith("xl/") -> raw
                            else -> "xl/$raw"
                        }
                    }
                    if (resolvedPath != null && entries.containsKey(resolvedPath)) {
                        fromWorkbook.add(sheetName to resolvedPath)
                    }
                }
                ev = parser.next()
            }
        }
        if (fromWorkbook.isNotEmpty()) return fromWorkbook

        return entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
            .mapIndexed { index, path -> "Sheet ${index + 1}" to path }
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(xmlBytes.inputStream(), "UTF-8")
        }
        var inSi = false
        val current = StringBuilder()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> when (tag) {
                    "si" -> {
                        inSi = true
                        current.setLength(0)
                    }
                    "t" -> if (inSi) {
                        current.append(runCatching { parser.nextText() }.getOrDefault(""))
                    }
                }
                XmlPullParser.END_TAG -> if (tag == "si" && inSi) {
                    list.add(current.toString())
                    inSi = false
                }
            }
            ev = parser.next()
        }
        return list
    }

    private data class ParsedSheetRows(
        val rows: List<List<String>>,
        val maxColumns: Int,
        val totalCells: Int,
        val truncated: Boolean,
    )

    private fun parseWorksheetRows(
        sheetXml: ByteArray,
        sharedStrings: List<String>,
        remainingRowsBudget: Int,
        remainingCellsBudget: Int,
    ): ParsedSheetRows {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(sheetXml.inputStream(), "UTF-8")
        }
        val rows = mutableListOf<List<String>>()
        var maxCols = 0
        var totalCells = 0
        var truncated = false

        var currentRow = mutableListOf<String>()
        var inRow = false
        var currentColIdx = 0
        var currentCellType = ""
        var currentCellValue = ""
        var inCell = false

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        if (rows.size >= remainingRowsBudget) {
                            truncated = true
                            break
                        }
                        inRow = true
                        currentRow = mutableListOf()
                    }
                    "c" -> if (inRow) {
                        if (totalCells >= remainingCellsBudget) {
                            truncated = true
                            break
                        }
                        inCell = true
                        currentCellType = attrByLocalName(parser, "t").orEmpty()
                        currentCellValue = ""
                        val ref = attrByLocalName(parser, "r")
                        currentColIdx = if (!ref.isNullOrBlank()) columnRefToIndex(ref) else currentRow.size
                    }
                    "v", "t" -> if (inCell) {
                        val txt = runCatching { parser.nextText() }.getOrDefault("")
                        if (txt.isNotEmpty()) {
                            currentCellValue = txt
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "c" -> if (inCell && inRow) {
                        val resolved = when (currentCellType) {
                            "s" -> currentCellValue.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            "b" -> if (currentCellValue == "1") "TRUE" else "FALSE"
                            else -> currentCellValue
                        }
                        val safeCol = currentColIdx.coerceIn(0, 64)
                        while (currentRow.size <= safeCol) {
                            currentRow.add("")
                        }
                        currentRow[safeCol] = resolved
                        totalCells++
                        inCell = false
                    }
                    "row" -> if (inRow) {
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow)
                            if (currentRow.size > maxCols) maxCols = currentRow.size
                        }
                        inRow = false
                    }
                }
            }
            ev = parser.next()
        }

        return ParsedSheetRows(
            rows = rows,
            maxColumns = maxCols,
            totalCells = totalCells,
            truncated = truncated,
        )
    }

    private fun columnRefToIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (!ch.isLetter()) break
            col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun parseRelationships(xmlBytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(xmlBytes.inputStream(), "UTF-8")
        }
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "Relationship") {
                val id = attrByLocalName(parser, "Id")
                val target = attrByLocalName(parser, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                    map[id] = target
                }
            }
            ev = parser.next()
        }
        return map
    }

    private fun attrByLocalName(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)
            if (attrName == localName || attrName.substringAfter(':') == localName) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun guessImageMime(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
    }

    private fun escapeHtml(text: String): String {
        return buildString(text.length + 12) {
            for (ch in text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
    }

    private fun buildCleanHtmlDocument(
        title: String,
        extraCss: String,
        bodyHtml: String,
    ): String {
        return """
            <!DOCTYPE html>
            <html lang="id">
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
              <title>${escapeHtml(title)}</title>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  padding: 18px 20px;
                  background: #ffffff;
                  color: #111827;
                  font-family: sans-serif;
                }
                .doc-header {
                  border-bottom: 1.5px solid #e2e8f0;
                  padding-bottom: 6px;
                  margin-bottom: 12px;
                  font-size: 11px;
                  color: #64748b;
                }
                $extraCss
              </style>
            </head>
            <body>
              <div class="doc-header">${escapeHtml(title)}</div>
              $bodyHtml
            </body>
            </html>
        """.trimIndent()
    }
}
