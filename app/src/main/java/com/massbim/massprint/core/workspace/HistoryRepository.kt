package com.massbim.massprint.core.workspace

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class HistoryRepository(
    private val filesDir: File,
    private val archiveDir: File = File(filesDir, ARCHIVE_FOLDER),
    private val legacyPrefs: SharedPreferences? = null,
) {
    constructor(context: Context) : this(
        filesDir = context.applicationContext.filesDir,
        archiveDir = File(context.applicationContext.filesDir, ARCHIVE_FOLDER),
        legacyPrefs = context.applicationContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val lock = Any()
    private val historyFile: File = File(filesDir, HISTORY_FILE_NAME)

    private val _historyFlow = MutableStateFlow(loadInitialHistory())
    val historyFlow: StateFlow<List<PrintHistoryEntry>> = _historyFlow.asStateFlow()

    fun getHistoryFile(): File = historyFile

    fun loadHistory(): List<PrintHistoryEntry> {
        synchronized(lock) {
            return readHistoryFromDisk()
        }
    }

    fun addEntry(entry: PrintHistoryEntry): List<PrintHistoryEntry> {
        synchronized(lock) {
            val current = readHistoryFromDisk()
            val updated = (listOf(entry) + current).take(MAX_HISTORY_ITEMS)
            val dropped = (listOf(entry) + current).drop(MAX_HISTORY_ITEMS)
            dropped.forEach { cleanupArchivedFile(it.archivedPdfPath) }
            writeHistoryAtomically(updated)
            _historyFlow.value = updated
            return updated
        }
    }

    fun recordCompletedPrint(
        document: PrintDocument,
        printerName: String,
        config: PrintConfig,
        copies: Int,
        totalPagesPrinted: Int,
        wasDuplex: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
    ): PrintHistoryEntry {
        val entryId = UUID.randomUUID().toString()
        val archivedPath = if (!document.isDemo) {
            archivePrimarySourceFile(document, entryId)
        } else {
            null
        }
        val entry = PrintHistoryEntry(
            id = entryId,
            documentTitle = document.title,
            printerName = printerName,
            paperSizeLabel = config.paperSize.displayName,
            copies = copies,
            totalPagesPrinted = totalPagesPrinted,
            sourceType = document.sourceType,
            timestampMillis = timestampMillis,
            wasDuplex = wasDuplex,
            demoDocumentId = if (document.isDemo) document.id else null,
            archivedPdfPath = archivedPath,
            savedConfig = PrintConfigSnapshot.fromPrintConfig(config.copy(copies = copies)),
        )
        addEntry(entry)
        return entry
    }

    fun removeEntry(entryId: String): List<PrintHistoryEntry> {
        synchronized(lock) {
            val current = readHistoryFromDisk()
            val target = current.firstOrNull { it.id == entryId }
            if (target != null) {
                cleanupArchivedFile(target.archivedPdfPath)
            }
            val updated = current.filterNot { it.id == entryId }
            writeHistoryAtomically(updated)
            _historyFlow.value = updated
            return updated
        }
    }

    fun clearHistory() {
        synchronized(lock) {
            val current = readHistoryFromDisk()
            current.forEach { cleanupArchivedFile(it.archivedPdfPath) }
            if (archiveDir.exists()) {
                archiveDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            writeHistoryAtomically(emptyList())
            _historyFlow.value = emptyList()
        }
    }

    fun canReprint(entry: PrintHistoryEntry): Boolean {
        if (entry.demoDocumentId != null && DemoDocuments.findById(entry.demoDocumentId) != null) {
            return true
        }
        val path = entry.archivedPdfPath ?: return false
        val file = File(path)
        return file.exists() && file.length() > 0L
    }

    private fun archivePrimarySourceFile(document: PrintDocument, entryId: String): String? {
        val firstFilePage = document.pages.firstOrNull { !it.sourceFilePath.isNullOrBlank() } ?: return null
        val srcFile = File(firstFilePage.sourceFilePath ?: return null)
        if (!srcFile.exists() || srcFile.length() <= 0L) return null
        // Avoid duplicating overly large files (> 12 MB) into persistent internal filesDir
        if (srcFile.length() > MAX_ARCHIVE_FILE_BYTES) return null

        // Only archive single-file sources cleanly (all pages share same sourceFilePath)
        val allSameFile = document.pages.all { it.sourceFilePath == firstFilePage.sourceFilePath }
        if (!allSameFile) return null

        return runCatching {
            if (!archiveDir.exists()) archiveDir.mkdirs()
            val ext = srcFile.extension.ifBlank {
                if (firstFilePage.renderKind == PageRenderKind.PDF_FILE) "pdf" else "jpg"
            }
            val dstFile = File(archiveDir, "reprint_${entryId.take(12)}.$ext")
            srcFile.inputStream().use { input ->
                FileOutputStream(dstFile).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                    output.flush()
                }
            }
            dstFile.absolutePath
        }.getOrNull()
    }

    private fun cleanupArchivedFile(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists()) file.delete()
        } catch (_: Throwable) {}
    }

    private fun loadInitialHistory(): List<PrintHistoryEntry> {
        synchronized(lock) {
            if (!historyFile.exists()) {
                val legacyRaw = legacyPrefs?.getString(LEGACY_KEY_HISTORY_JSON, null)
                if (!legacyRaw.isNullOrBlank()) {
                    val migrated = parseJsonArrayString(legacyRaw)
                    if (migrated.isNotEmpty()) {
                        writeHistoryAtomically(migrated)
                        legacyPrefs.edit().remove(LEGACY_KEY_HISTORY_JSON).apply()
                        return migrated
                    }
                }
                return emptyList()
            }
            return readHistoryFromDisk()
        }
    }

    private fun readHistoryFromDisk(): List<PrintHistoryEntry> {
        if (!historyFile.exists()) return emptyList()
        val raw = runCatching { historyFile.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return parseJsonArrayString(raw)
    }

    private fun writeHistoryAtomically(entries: List<PrintHistoryEntry>) {
        if (!filesDir.exists()) filesDir.mkdirs()
        val jsonText = serializeHistory(entries.take(MAX_HISTORY_ITEMS))
        val tmpFile = File(filesDir, "$HISTORY_FILE_NAME.tmp")
        FileOutputStream(tmpFile).use { fos ->
            fos.write(jsonText.toByteArray(Charsets.UTF_8))
            fos.flush()
            try { fos.fd.sync() } catch (_: Throwable) {}
        }
        val moved = runCatching {
            Files.move(
                tmpFile.toPath(),
                historyFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            true
        }.getOrElse {
            runCatching {
                Files.move(
                    tmpFile.toPath(),
                    historyFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
                true
            }.getOrElse {
                if (historyFile.exists()) historyFile.delete()
                tmpFile.renameTo(historyFile)
            }
        }
        if (!moved && tmpFile.exists()) {
            tmpFile.delete()
        }
    }

    private fun serializeHistory(entries: List<PrintHistoryEntry>): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        val array = JSONArray()
        entries.forEach { entry ->
            val cfgObj = JSONObject().apply {
                put("paperSize", entry.savedConfig.paperSize.name)
                put("colorMode", entry.savedConfig.colorMode.name)
                put("copies", entry.savedConfig.copies)
                put("pageRangeText", entry.savedConfig.pageRangeText)
                put("quality", entry.savedConfig.quality.name)
                put("reverseOrder", entry.savedConfig.reverseOrder)
                put("combineMode", entry.savedConfig.combineMode.name)
                put("orientation", entry.savedConfig.orientation.name)
                put("manualDuplex", entry.savedConfig.manualDuplex)
                put("blackAndWhite", entry.savedConfig.blackAndWhite)
                put("whitenBackground", entry.savedConfig.whitenBackground)
                put("contrast", entry.savedConfig.contrast.toDouble())
            }
            val obj = JSONObject().apply {
                put("id", entry.id)
                put("documentTitle", entry.documentTitle)
                put("printerName", entry.printerName)
                put("paperSizeLabel", entry.paperSizeLabel)
                put("copies", entry.copies)
                put("totalPagesPrinted", entry.totalPagesPrinted)
                put("sourceType", entry.sourceType.name)
                put("timestampMillis", entry.timestampMillis)
                put("wasDuplex", entry.wasDuplex)
                if (entry.demoDocumentId != null) put("demoDocumentId", entry.demoDocumentId)
                if (entry.archivedPdfPath != null) put("archivedPdfPath", entry.archivedPdfPath)
                put("savedConfig", cfgObj)
            }
            array.put(obj)
        }
        root.put("entries", array)
        return root.toString(2)
    }

    private fun parseJsonArrayString(raw: String): List<PrintHistoryEntry> {
        return runCatching {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()
            val array = if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optJSONArray("entries") ?: JSONArray()
            } else {
                JSONArray(trimmed)
            }
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").ifBlank { continue }
                    val title = obj.optString("documentTitle", "").ifBlank { continue }
                    val sourceName = obj.optString("sourceType", DocumentSourceType.DOCUMENT.name)
                    val sourceType = runCatching { DocumentSourceType.valueOf(sourceName) }
                        .getOrDefault(DocumentSourceType.DOCUMENT)
                    val cfgObj = obj.optJSONObject("savedConfig")
                    val savedConfig = parseSavedConfig(cfgObj, obj.optInt("copies", 1))
                    add(
                        PrintHistoryEntry(
                            id = id,
                            documentTitle = title,
                            printerName = obj.optString("printerName", "Printer USB / Jaringan"),
                            paperSizeLabel = obj.optString("paperSizeLabel", PaperSize.A4.displayName),
                            copies = obj.optInt("copies", 1).coerceIn(1, 99),
                            totalPagesPrinted = obj.optInt("totalPagesPrinted", 1).coerceAtLeast(1),
                            sourceType = sourceType,
                            timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis()),
                            wasDuplex = obj.optBoolean("wasDuplex", false),
                            demoDocumentId = obj.optString("demoDocumentId", "").takeIf { it.isNotBlank() },
                            archivedPdfPath = obj.optString("archivedPdfPath", "").takeIf { it.isNotBlank() },
                            savedConfig = savedConfig,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseSavedConfig(cfgObj: JSONObject?, fallbackCopies: Int): PrintConfigSnapshot {
        if (cfgObj == null) return PrintConfigSnapshot(copies = fallbackCopies.coerceIn(1, 99))
        return PrintConfigSnapshot(
            paperSize = enumOrDefault(cfgObj.optString("paperSize"), PaperSize.A4),
            colorMode = enumOrDefault(cfgObj.optString("colorMode"), PrintColorMode.COLOR),
            copies = cfgObj.optInt("copies", fallbackCopies).coerceIn(1, 99),
            pageRangeText = cfgObj.optString("pageRangeText", "Semua").ifBlank { "Semua" },
            quality = enumOrDefault(cfgObj.optString("quality"), PrintQuality.STANDARD),
            reverseOrder = cfgObj.optBoolean("reverseOrder", false),
            combineMode = enumOrDefault(cfgObj.optString("combineMode"), PageCombineMode.NORMAL),
            orientation = enumOrDefault(cfgObj.optString("orientation"), PrintOrientation.PORTRAIT),
            manualDuplex = cfgObj.optBoolean("manualDuplex", false),
            blackAndWhite = cfgObj.optBoolean("blackAndWhite", false),
            whitenBackground = cfgObj.optBoolean("whitenBackground", false),
            contrast = cfgObj.optDouble("contrast", 1.0).toFloat().coerceIn(0.7f, 1.6f),
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T {
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    companion object {
        const val HISTORY_FILE_NAME = "history.json"
        private const val ARCHIVE_FOLDER = "history_docs"
        private const val LEGACY_PREFS_NAME = "mass_print_workspace"
        private const val LEGACY_KEY_HISTORY_JSON = "history_json"
        const val MAX_HISTORY_ITEMS = 30
        private const val MAX_ARCHIVE_FILE_BYTES = 12L * 1024L * 1024L
    }
}
