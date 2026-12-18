package com.massbim.massprint.converter

import android.content.Context
import android.net.Uri
import com.massbim.massprint.core.workspace.CopiedWorkspaceFile
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.DocumentWorkspace
import com.massbim.massprint.core.workspace.PageRenderKind
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.core.workspace.PrintPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID

sealed interface ImportOutcome {
    data class Success(
        val document: PrintDocument,
        val warningNote: String? = null,
    ) : ImportOutcome

    data class PasswordRequired(
        val jobId: String,
        val file: File,
        val displayName: String,
        val sourceType: DocumentSourceType,
        val canUnlockInApp: Boolean,
        val isWrongPassword: Boolean,
        val alreadyParsedPages: List<PrintPage>,
        val remainingFiles: List<CopiedWorkspaceFile>,
    ) : ImportOutcome

    data class Error(val message: String) : ImportOutcome
}

data class BatchImportResult(
    val documents: List<PrintDocument>,
    val failedMessages: List<String> = emptyList(),
)

object DocumentConverterPipeline {

    suspend fun importUrisIndividually(
        context: Context,
        workspace: DocumentWorkspace,
        uris: List<Uri>,
        sourceHint: DocumentSourceType,
    ): BatchImportResult {
        if (uris.isEmpty()) {
            return BatchImportResult(emptyList(), listOf("Tidak ada berkas yang dipilih."))
        }
        val docs = mutableListOf<PrintDocument>()
        val errors = mutableListOf<String>()
        uris.forEachIndexed { index, uri ->
            val jobId = workspace.newJobId()
            val copied = try {
                workspace.copyUriToActiveJob(uri, jobId = jobId, indexHint = index)
            } catch (e: Exception) {
                workspace.unprotectJob(jobId)
                errors.add(e.localizedMessage ?: "Berkas #${index + 1} gagal disalin.")
                return@forEachIndexed
            }
            workspace.protectJob(jobId)
            when (
                val outcome = convertCopiedFilesToDocument(
                    context = context,
                    workspace = workspace,
                    jobId = jobId,
                    files = listOf(copied),
                    sourceHint = sourceHint,
                    seedPages = emptyList(),
                )
            ) {
                is ImportOutcome.Success -> docs.add(outcome.document)
                is ImportOutcome.PasswordRequired -> {
                    workspace.unprotectJob(jobId)
                    errors.add("${outcome.displayName}: PDF terkunci sandi — buka satuan di Pratinjau lebih dulu.")
                }
                is ImportOutcome.Error -> {
                    workspace.unprotectJob(jobId)
                    errors.add("${copied.displayName}: ${outcome.message}")
                }
            }
        }
        return BatchImportResult(documents = docs, failedMessages = errors)
    }

    suspend fun importUrisToDocument(
        context: Context,
        workspace: DocumentWorkspace,
        uris: List<Uri>,
        sourceHint: DocumentSourceType,
    ): ImportOutcome {
        if (uris.isEmpty()) {
            return ImportOutcome.Error("Tidak ada berkas yang dipilih.")
        }

        val jobId = workspace.newJobId()
        val copiedFiles = mutableListOf<CopiedWorkspaceFile>()
        try {
            uris.forEachIndexed { index, uri ->
                val copied = workspace.copyUriToActiveJob(uri, jobId = jobId, indexHint = index)
                copiedFiles.add(copied)
            }
        } catch (e: Exception) {
            workspace.cleanupOldJobs(keepJobId = null)
            return ImportOutcome.Error(
                e.localizedMessage ?: "Gagal menyalin berkas dari aplikasi pengirim. Coba pilih ulang berkas.",
            )
        }

        return convertCopiedFilesToDocument(
            context = context,
            workspace = workspace,
            jobId = jobId,
            files = copiedFiles,
            sourceHint = sourceHint,
            seedPages = emptyList(),
        )
    }

    suspend fun continueAfterPdfPassword(
        context: Context,
        workspace: DocumentWorkspace,
        jobId: String,
        pdfFile: File,
        displayName: String,
        password: String,
        sourceType: DocumentSourceType,
        alreadyParsedPages: List<PrintPage>,
        remainingFiles: List<CopiedWorkspaceFile>,
    ): ImportOutcome {
        val inspect = withContext(Dispatchers.IO) {
            PdfStripSource.inspectPdf(pdfFile, password)
        }
        return when (inspect) {
            is PdfInspectResult.InvalidPassword -> ImportOutcome.PasswordRequired(
                jobId = jobId,
                file = pdfFile,
                displayName = displayName,
                sourceType = sourceType,
                canUnlockInApp = PdfStripSource.isPasswordUnlockSupported(),
                isWrongPassword = true,
                alreadyParsedPages = alreadyParsedPages,
                remainingFiles = remainingFiles,
            )
            is PdfInspectResult.PasswordRequired -> ImportOutcome.PasswordRequired(
                jobId = jobId,
                file = pdfFile,
                displayName = displayName,
                sourceType = sourceType,
                canUnlockInApp = inspect.canUnlockInApp,
                isWrongPassword = false,
                alreadyParsedPages = alreadyParsedPages,
                remainingFiles = remainingFiles,
            )
            is PdfInspectResult.Error -> ImportOutcome.Error(inspect.message)
            is PdfInspectResult.Success -> {
                val unlockedPages = buildPdfPrintPages(
                    file = pdfFile,
                    displayName = displayName,
                    password = password,
                    inspect = inspect,
                    startPageNumber = alreadyParsedPages.size + 1,
                )
                val mergedSeed = alreadyParsedPages + unlockedPages
                if (remainingFiles.isEmpty()) {
                    finalizeDocument(
                        workspace = workspace,
                        jobId = jobId,
                        title = if (mergedSeed.size == unlockedPages.size) displayName else "Gabungan ${mergedSeed.size} Halaman",
                        sourceType = sourceType,
                        pages = mergedSeed,
                    )
                } else {
                    convertCopiedFilesToDocument(
                        context = context,
                        workspace = workspace,
                        jobId = jobId,
                        files = remainingFiles,
                        sourceHint = sourceType,
                        seedPages = mergedSeed,
                    )
                }
            }
        }
    }

    suspend fun convertWebUrlToDocument(
        context: Context,
        workspace: DocumentWorkspace,
        rawUrl: String,
        cleanReaderMode: Boolean,
    ): ImportOutcome {
        val jobId = workspace.newJobId()
        val normalizedUrl = WebPageConverter.normalizeUrl(rawUrl)
        val outPdf = workspace.createWorkingFile(jobId, "halaman_web.pdf")

        return when (
            val webResult = WebPageConverter.convertUrlToPdf(
                context = context,
                rawUrl = normalizedUrl,
                outputPdfFile = outPdf,
                cleanReaderMode = cleanReaderMode,
                paperSize = PaperSize.A4,
            )
        ) {
            is WebConvertResult.Error -> ImportOutcome.Error(webResult.message)
            is WebConvertResult.Success -> {
                val inspect = withContext(Dispatchers.IO) {
                    PdfStripSource.inspectPdf(webResult.pdfFile)
                }
                when (inspect) {
                    is PdfInspectResult.Success -> {
                        val host = normalizedUrl
                            .removePrefix("https://")
                            .removePrefix("http://")
                            .substringBefore("/")
                            .ifBlank { "Halaman Web" }
                        val pages = buildPdfPrintPages(
                            file = webResult.pdfFile,
                            displayName = "Web: $host",
                            password = null,
                            inspect = inspect,
                            startPageNumber = 1,
                        )
                        workspace.cleanupOldJobs(keepJobId = jobId)
                        ImportOutcome.Success(
                            document = PrintDocument(
                                id = "web_${UUID.randomUUID().toString().take(8)}",
                                title = "Web: $host",
                                sourceType = DocumentSourceType.WEB,
                                nativePaperSize = inspect.nativePaperSize,
                                pages = pages,
                                isDemo = false,
                                sourceLabel = if (webResult.cleanReaderApplied) {
                                    "Mode Baca Bersih • $normalizedUrl"
                                } else {
                                    "Halaman Penuh • $normalizedUrl"
                                },
                                workspaceJobId = jobId,
                            ),
                            warningNote = webResult.warningNote,
                        )
                    }
                    is PdfInspectResult.Error -> ImportOutcome.Error(inspect.message)
                    else -> ImportOutcome.Error("Gagal membaca hasil konversi halaman web.")
                }
            }
        }
    }

    private suspend fun convertCopiedFilesToDocument(
        context: Context,
        workspace: DocumentWorkspace,
        jobId: String,
        files: List<CopiedWorkspaceFile>,
        sourceHint: DocumentSourceType,
        seedPages: List<PrintPage>,
    ): ImportOutcome {
        val collectedPages = seedPages.toMutableList()
        var firstTitle: String? = null
        var resolvedSourceType = sourceHint

        files.forEachIndexed { idx, item ->
            if (firstTitle == null) firstTitle = item.displayName
            val kind = detectFileKind(item)
            when (kind) {
                DetectedKind.PDF -> {
                    resolvedSourceType = DocumentSourceType.DOCUMENT
                    val inspect = withContext(Dispatchers.IO) {
                        PdfStripSource.inspectPdf(item.file)
                    }
                    when (inspect) {
                        is PdfInspectResult.PasswordRequired -> {
                            return ImportOutcome.PasswordRequired(
                                jobId = jobId,
                                file = item.file,
                                displayName = item.displayName,
                                sourceType = resolvedSourceType,
                                canUnlockInApp = inspect.canUnlockInApp,
                                isWrongPassword = false,
                                alreadyParsedPages = collectedPages.toList(),
                                remainingFiles = files.drop(idx + 1),
                            )
                        }
                        is PdfInspectResult.InvalidPassword -> {
                            return ImportOutcome.PasswordRequired(
                                jobId = jobId,
                                file = item.file,
                                displayName = item.displayName,
                                sourceType = resolvedSourceType,
                                canUnlockInApp = PdfStripSource.isPasswordUnlockSupported(),
                                isWrongPassword = true,
                                alreadyParsedPages = collectedPages.toList(),
                                remainingFiles = files.drop(idx + 1),
                            )
                        }
                        is PdfInspectResult.Error -> return ImportOutcome.Error(inspect.message)
                        is PdfInspectResult.Success -> {
                            collectedPages.addAll(
                                buildPdfPrintPages(
                                    file = item.file,
                                    displayName = item.displayName,
                                    password = null,
                                    inspect = inspect,
                                    startPageNumber = collectedPages.size + 1,
                                ),
                            )
                        }
                    }
                }

                DetectedKind.IMAGE -> {
                    val imgMeta = withContext(Dispatchers.IO) {
                        ImageProcessor.inspectImage(item.file)
                    } ?: return ImportOutcome.Error("Gambar '${item.displayName}' tidak dapat didekode.")

                    val pageNum = collectedPages.size + 1
                    collectedPages.add(
                        PrintPage(
                            pageNumber = pageNum,
                            heading = item.displayName,
                            subtitle = "Resolusi asli ${imgMeta.orientedWidthPx} × ${imgMeta.orientedHeightPx} px",
                            bodyLines = listOf(
                                "Foto siap cetak dengan koreksi rotasi Exif otomatis.",
                            ),
                            isPhoto = true,
                            hasF4TallLayout = imgMeta.isF4Aspect,
                            renderKind = PageRenderKind.IMAGE_FILE,
                            sourceFilePath = item.file.absolutePath,
                            intrinsicWidthPx = imgMeta.orientedWidthPx,
                            intrinsicHeightPx = imgMeta.orientedHeightPx,
                        ),
                    )
                }

                DetectedKind.OFFICE_MODERN -> {
                    resolvedSourceType = DocumentSourceType.DOCUMENT
                    val convertedPdf = workspace.createWorkingFile(jobId, "office_${idx}.pdf")
                    when (
                        val officeRes = OfficePureParser.convertOfficeFileToPdf(
                            context = context,
                            officeFile = item.file,
                            displayName = item.displayName,
                            outputPdfFile = convertedPdf,
                        )
                    ) {
                        is OfficeToPdfResult.Error -> return ImportOutcome.Error(officeRes.message)
                        is OfficeToPdfResult.Success -> {
                            val inspect = withContext(Dispatchers.IO) {
                                PdfStripSource.inspectPdf(officeRes.pdfFile)
                            }
                            when (inspect) {
                                is PdfInspectResult.Success -> {
                                    collectedPages.addAll(
                                        buildPdfPrintPages(
                                            file = officeRes.pdfFile,
                                            displayName = item.displayName,
                                            password = null,
                                            inspect = inspect,
                                            startPageNumber = collectedPages.size + 1,
                                            forcePaperSize = officeRes.detectedPaperSize,
                                        ),
                                    )
                                }
                                is PdfInspectResult.Error -> return ImportOutcome.Error(inspect.message)
                                else -> return ImportOutcome.Error("Gagal membuka PDF hasil konversi Office.")
                            }
                        }
                    }
                }

                DetectedKind.LEGACY_OFFICE -> {
                    return ImportOutcome.Error(
                        "Berkas '${item.displayName}' memakai format biner lama (.doc / .xls). " +
                            "Simpan ulang berkas ke format modern .docx, .xlsx, atau PDF terlebih dahulu.",
                    )
                }

                DetectedKind.UNSUPPORTED -> {
                    return ImportOutcome.Error(
                        "Format berkas '${item.displayName}' belum didukung. Gunakan PDF, Gambar, .docx, atau .xlsx.",
                    )
                }
            }
        }

        if (collectedPages.isEmpty()) {
            return ImportOutcome.Error("Tidak ada halaman yang berhasil dimuat.")
        }

        val docTitle = if (files.size > 1 && seedPages.isEmpty()) {
            val photoOnly = collectedPages.all { it.isPhoto }
            if (photoOnly) "Gabungan ${files.size} Foto" else "Gabungan ${files.size} Berkas"
        } else {
            firstTitle ?: "Dokumen Siap Cetak"
        }

        return finalizeDocument(
            workspace = workspace,
            jobId = jobId,
            title = docTitle,
            sourceType = if (collectedPages.all { it.isPhoto }) DocumentSourceType.PHOTO else resolvedSourceType,
            pages = collectedPages,
        )
    }

    private suspend fun finalizeDocument(
        workspace: DocumentWorkspace,
        jobId: String,
        title: String,
        sourceType: DocumentSourceType,
        pages: List<PrintPage>,
    ): ImportOutcome.Success {
        workspace.cleanupOldJobs(keepJobId = jobId)
        val hasF4 = pages.any { it.hasF4TallLayout }
        val nativePaper = when {
            hasF4 -> PaperSize.F4
            sourceType == DocumentSourceType.PHOTO -> PaperSize.A6
            else -> PaperSize.A4
        }
        return ImportOutcome.Success(
            document = PrintDocument(
                id = "job_${UUID.randomUUID().toString().take(8)}",
                title = title,
                sourceType = sourceType,
                nativePaperSize = nativePaper,
                pages = pages,
                isDemo = false,
                sourceLabel = if (pages.size > 1) {
                    "Berkas Perangkat • ${pages.size} halaman"
                } else {
                    "Berkas Perangkat"
                },
                workspaceJobId = jobId,
            ),
        )
    }

    private fun buildPdfPrintPages(
        file: File,
        displayName: String,
        password: String?,
        inspect: PdfInspectResult.Success,
        startPageNumber: Int,
        forcePaperSize: PaperSize? = null,
    ): List<PrintPage> {
        return inspect.pages.mapIndexed { idx, meta ->
            val isF4 = meta.isF4Aspect || forcePaperSize == PaperSize.F4
            PrintPage(
                pageNumber = startPageNumber + idx,
                heading = displayName,
                subtitle = "Halaman ${meta.pageIndex + 1} dari ${inspect.pageCount}",
                bodyLines = emptyList(),
                isPhoto = false,
                hasF4TallLayout = isF4,
                renderKind = PageRenderKind.PDF_FILE,
                sourceFilePath = file.absolutePath,
                sourcePageIndex = meta.pageIndex,
                pdfPassword = password,
                intrinsicWidthPx = meta.widthPt,
                intrinsicHeightPx = meta.heightPt,
            )
        }
    }

    private enum class DetectedKind {
        PDF,
        IMAGE,
        OFFICE_MODERN,
        LEGACY_OFFICE,
        UNSUPPORTED,
    }

    private fun detectFileKind(copied: CopiedWorkspaceFile): DetectedKind {
        val header = ByteArray(8)
        val readCount = runCatching {
            FileInputStream(copied.file).use { it.read(header) }
        }.getOrDefault(0)

        if (readCount >= 4) {
            // %PDF
            if (header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x44.toByte() && header[3] == 0x46.toByte()
            ) {
                return DetectedKind.PDF
            }
            // ZIP 50 4B 03 04 -> .docx or .xlsx
            if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
            ) {
                return DetectedKind.OFFICE_MODERN
            }
            // OLE2 legacy .doc / .xls
            if (readCount >= 8 &&
                header[0] == 0xD0.toByte() && header[1] == 0xCF.toByte() &&
                header[2] == 0x11.toByte() && header[3] == 0xE0.toByte()
            ) {
                return DetectedKind.LEGACY_OFFICE
            }
        }

        val ext = copied.extension.lowercase(Locale.ROOT)
        val mime = copied.mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            ext == "pdf" || mime == "application/pdf" -> DetectedKind.PDF
            ext in setOf("docx", "xlsx") ||
                mime.contains("wordprocessingml") ||
                mime.contains("spreadsheetml") -> DetectedKind.OFFICE_MODERN
            ext in setOf("doc", "xls") || mime == "application/msword" || mime == "application/vnd.ms-excel" ->
                DetectedKind.LEGACY_OFFICE
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif") ->
                DetectedKind.IMAGE
            else -> DetectedKind.UNSUPPORTED
        }
    }
}
