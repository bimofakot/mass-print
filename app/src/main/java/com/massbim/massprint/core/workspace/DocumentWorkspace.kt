package com.massbim.massprint.core.workspace

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class CopiedWorkspaceFile(
    val jobId: String,
    val file: File,
    val displayName: String,
    val mimeType: String?,
    val extension: String,
)

class DocumentWorkspace(private val context: Context) {

    private val appContext: Context = context.applicationContext
    private val protectedJobIds: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    val activeJobRootDir: File
        get() = File(appContext.cacheDir, ACTIVE_JOB_FOLDER).apply {
            if (!exists()) mkdirs()
        }

    fun newJobId(): String = "job_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

    fun protectJob(jobId: String?) {
        if (!jobId.isNullOrBlank()) {
            protectedJobIds.add(jobId)
        }
    }

    fun unprotectJob(jobId: String?) {
        if (!jobId.isNullOrBlank()) {
            protectedJobIds.remove(jobId)
        }
    }

    fun clearProtectedJobs() {
        protectedJobIds.clear()
    }

    fun jobDir(jobId: String): File {
        val dir = File(activeJobRootDir, sanitizeName(jobId))
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createWorkingFile(jobId: String, fileName: String): File {
        val safeName = sanitizeName(fileName)
        return File(jobDir(jobId), safeName)
    }

    /**
     * Immediately copies a content:// or file:// stream to cacheDir/active_job/
     * before temporary URI permissions from WhatsApp or File Manager expire.
     */
    suspend fun copyUriToActiveJob(
        uri: Uri,
        jobId: String = newJobId(),
        indexHint: Int = 0,
    ): CopiedWorkspaceFile = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val rawMime = runCatching { resolver.getType(uri) }.getOrNull()
        val queriedName = resolveDisplayName(uri)
        val rawName = queriedName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "berkas_${indexHint + 1}"
        val inferredExt = resolveExtension(rawName, rawMime)
        val baseName = rawName.substringBeforeLast('.').ifBlank { "berkas_${indexHint + 1}" }
        val finalName = if (inferredExt.isNotEmpty()) {
            "${sanitizeName(baseName)}_${indexHint}.$inferredExt"
        } else {
            "${sanitizeName(baseName)}_${indexHint}"
        }
        val targetFile = createWorkingFile(jobId, finalName)

        val stream = resolver.openInputStream(uri)
            ?: throw IllegalStateException("Tidak dapat membuka aliran berkas dari aplikasi pengirim.")

        stream.use { input ->
            FileOutputStream(targetFile).use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }

        CopiedWorkspaceFile(
            jobId = jobId,
            file = targetFile,
            displayName = queriedName ?: finalName,
            mimeType = rawMime,
            extension = inferredExt.lowercase(Locale.ROOT),
        )
    }

    /**
     * Cleans stale temporary files inside cacheDir/active_job/.
     * Preserves [keepJobId] and any batch-protected job IDs.
     */
    suspend fun cleanupOldJobs(keepJobId: String? = null) = withContext(Dispatchers.IO) {
        val root = activeJobRootDir
        val children = root.listFiles() ?: return@withContext
        val keptIds = synchronized(protectedJobIds) { protectedJobIds.toSet() } + setOfNotNull(keepJobId)
        children.forEach { entry ->
            if (entry.name in keptIds) {
                // Clean transient spool files inside active job if any
                cleanTransientFilesInside(entry)
            } else {
                entry.deleteRecursively()
            }
        }
    }

    /**
     * Cleans all temporary files inside cacheDir/active_job/.
     * Called on app startup, job completion/cancellation (stale artifacts), or manual cleanup.
     */
    suspend fun cleanupAll() = withContext(Dispatchers.IO) {
        clearProtectedJobs()
        val root = activeJobRootDir
        root.listFiles()?.forEach { it.deleteRecursively() }
    }

    /**
     * Cleans finished/cancelled print job temporary strip caches and any stale sibling jobs.
     */
    suspend fun cleanupAfterJobFinished(activePreviewJobId: String?) {
        cleanupOldJobs(keepJobId = activePreviewJobId)
    }

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        computeDirectoryBytes(activeJobRootDir)
    }

    private fun cleanTransientFilesInside(dir: File) {
        dir.listFiles()?.forEach { child ->
            if (child.name.startsWith("strip_tmp_") || child.name.startsWith("spool_")) {
                child.deleteRecursively()
            }
        }
    }

    private fun computeDirectoryBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { computeDirectoryBytes(it) } ?: 0L
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            return uri.lastPathSegment?.takeIf { it.isNotBlank() }
        }
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun resolveExtension(fileName: String, mimeType: String?): String {
        val fromName = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromName.isNotEmpty() && fromName.length <= 6 && fromName.all { it.isLetterOrDigit() }) {
            return fromName
        }
        if (!mimeType.isNullOrBlank()) {
            when (mimeType.lowercase(Locale.ROOT)) {
                "application/pdf" -> return "pdf"
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> return "docx"
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> return "xlsx"
                "application/msword" -> return "doc"
                "application/vnd.ms-excel" -> return "xls"
            }
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.let { return it }
        }
        return ""
    }

    private fun sanitizeName(name: String): String {
        return name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "dokumen" }
    }

    companion object {
        const val ACTIVE_JOB_FOLDER = "active_job"
        private const val COPY_BUFFER_BYTES = 16 * 1024

        fun formatCacheSize(bytes: Long): String {
            return when {
                bytes <= 0L -> "0 KB"
                bytes < 1024L -> "$bytes B"
                bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
                else -> String.format(Locale.forLanguageTag("id-ID"), "%.1f MB", bytes / (1024.0 * 1024.0))
            }
        }
    }
}
