package com.massbim.massprint.report

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.massbim.massprint.core.workspace.AppVersionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class BugReportTemplate(
    val id: String,
    val chipLabel: String,
    val starterText: String,
)

data class CompressedBugAttachment(
    val id: String,
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
    val widthPx: Int,
    val heightPx: Int,
)

data class BugReportSubmissionRequest(
    val categoryLabel: String,
    val message: String,
    val replyEmail: String,
    val includeDeviceAndPrinterInfo: Boolean,
    val deviceAndPrinterSummary: String,
    val includeCrashLog: Boolean,
    val crashLogText: String?,
    val attachments: List<CompressedBugAttachment>,
    val versionName: String,
    val versionCode: Int,
)

sealed interface BugReportValidationResult {
    data object Valid : BugReportValidationResult
    data class Invalid(val message: String) : BugReportValidationResult
}

sealed interface BugReportSubmitOutcome {
    data class Sent(val serverMessage: String) : BugReportSubmitOutcome
    data class Failed(
        val message: String,
        val recommendEmailFallback: Boolean,
    ) : BugReportSubmitOutcome
}

fun interface BugReportTransport {
    @Throws(IOException::class)
    fun submitMultipart(
        endpointUrl: String,
        headers: Map<String, String>,
        fields: Map<String, String>,
        attachments: List<CompressedBugAttachment>,
    ): Pair<Int, String>
}

object CloudflareWorkerBugReportTransport : BugReportTransport {
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 12000

    override fun submitMultipart(
        endpointUrl: String,
        headers: Map<String, String>,
        fields: Map<String, String>,
        attachments: List<CompressedBugAttachment>,
    ): Pair<Int, String> {
        val parsed = URL(endpointUrl)
        require(parsed.protocol.equals("https", ignoreCase = true)) {
            "Pengiriman laporan hanya diizinkan melalui HTTPS."
        }
        val boundary = "----MassPrintBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            useCaches = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            DataOutputStream(conn.outputStream).use { out ->
                fields.forEach { (name, value) ->
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n")
                    out.writeBytes("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.writeBytes("\r\n")
                }
                attachments.take(BugReportRepository.MAX_IMAGES).forEachIndexed { idx, att ->
                    if (att.file.exists()) {
                        val safeName = att.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        out.writeBytes("--$boundary\r\n")
                        out.writeBytes(
                            "Content-Disposition: form-data; name=\"image_$idx\"; filename=\"$safeName\"\r\n",
                        )
                        out.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                        att.file.inputStream().use { input ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                out.write(buf, 0, read)
                            }
                        }
                        out.writeBytes("\r\n")
                    }
                }
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to responseText.take(500)
        } finally {
            conn.disconnect()
        }
    }
}

object BugReportTemplates {
    val all: List<BugReportTemplate> = listOf(
        BugReportTemplate(
            id = "usb_not_detected",
            chipLabel = "Printer USB tidak terdeteksi",
            starterText = "Printer USB saya tidak terdeteksi saat kabel OTG dicolokkan ke HP. Merek dan seri printer yang saya pakai adalah ",
        ),
        BugReportTemplate(
            id = "f4_cropped",
            chipLabel = "Hasil cetak terpotong / F4",
            starterText = "Hasil cetakan dokumen terlihat terpotong di bagian tepi/bawah pada kertas ukuran ",
        ),
        BugReportTemplate(
            id = "bluetooth_failed",
            chipLabel = "Bluetooth gagal tersambung",
            starterText = "Printer thermal Bluetooth gagal terhubung atau putus saat mencetak struk. Seri printer thermal saya ",
        ),
        BugReportTemplate(
            id = "app_crash",
            chipLabel = "Aplikasi tertutup mendadak",
            starterText = "Aplikasi Mass Print tiba-tiba tertutup sendiri saat saya sedang melakukan langkah ",
        ),
        BugReportTemplate(
            id = "feature_request",
            chipLabel = "Saran fitur baru",
            starterText = "Saya ingin mengusulkan fitur atau dukungan printer tambahan di Mass Print agar lebih mudah saat ",
        ),
    )
}

class BugReportRepository(
    private val cacheDir: File,
    private val transport: BugReportTransport = CloudflareWorkerBugReportTransport,
    private val endpointUrl: String = AppVersionInfo.REPORT_ENDPOINT,
) {
    constructor(context: Context) : this(
        cacheDir = context.applicationContext.cacheDir,
    )

    private val uploadTempDir: File = File(cacheDir, UPLOAD_FOLDER).apply { mkdirs() }

    suspend fun compressUriAttachment(
        context: Context,
        uri: Uri,
        displayNameHint: String = "lampiran.jpg",
    ): CompressedBugAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            if (!uploadTempDir.exists()) uploadTempDir.mkdirs()

            // 1. Read bounds first
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            // 2. Determine power-of-two subsampling targeting MAX_DIMENSION_PX
            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > MAX_DIMENSION_PX * 2 ||
                (bounds.outHeight / sampleSize) > MAX_DIMENSION_PX * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@runCatching null

            // 3. Apply EXIF orientation if present
            val exifRotationDeg = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val exif = ExifInterface(input)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            }.getOrDefault(0f)

            val workingBitmap = scaleAndOrientBitmap(decoded, exifRotationDeg)
            if (workingBitmap !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }

            try {
                val compressedBytes = compressToMaxBytes(workingBitmap, MAX_IMAGE_BYTES)
                val outFile = File(uploadTempDir, "bug_${UUID.randomUUID().toString().take(8)}.jpg")
                FileOutputStream(outFile).use { fos ->
                    fos.write(compressedBytes)
                    fos.flush()
                }
                CompressedBugAttachment(
                    id = outFile.name,
                    file = outFile,
                    displayName = displayNameHint.ifBlank { outFile.name }.let {
                        if (it.endsWith(".jpg", true) || it.endsWith(".jpeg", true)) it else "$it.jpg"
                    },
                    sizeBytes = outFile.length(),
                    widthPx = workingBitmap.width,
                    heightPx = workingBitmap.height,
                )
            } finally {
                if (!workingBitmap.isRecycled) workingBitmap.recycle()
            }
        }.getOrNull()
    }

    fun compressBitmapForTesting(
        bitmap: Bitmap,
        name: String = "test_img.jpg",
    ): CompressedBugAttachment {
        if (!uploadTempDir.exists()) uploadTempDir.mkdirs()
        val working = scaleAndOrientBitmap(bitmap, 0f)
        return try {
            val bytes = compressToMaxBytes(working, MAX_IMAGE_BYTES)
            val outFile = File(uploadTempDir, "bug_${UUID.randomUUID().toString().take(8)}.jpg")
            outFile.writeBytes(bytes)
            CompressedBugAttachment(
                id = outFile.name,
                file = outFile,
                displayName = name,
                sizeBytes = outFile.length(),
                widthPx = working.width,
                heightPx = working.height,
            )
        } finally {
            if (working !== bitmap && !working.isRecycled) working.recycle()
        }
    }

    fun cleanupAttachments(attachments: List<CompressedBugAttachment>) {
        attachments.forEach { att ->
            try { if (att.file.exists()) att.file.delete() } catch (_: Throwable) {}
        }
    }

    fun clearAllUploadTemp() {
        try {
            if (uploadTempDir.exists()) {
                uploadTempDir.listFiles()?.forEach { it.delete() }
            }
        } catch (_: Throwable) {}
    }

    suspend fun submitReport(request: BugReportSubmissionRequest): BugReportSubmitOutcome =
        withContext(Dispatchers.IO) {
            val validation = validateReportInput(
                message = request.message,
                replyEmail = request.replyEmail,
                attachmentCount = request.attachments.size,
            )
            if (validation is BugReportValidationResult.Invalid) {
                return@withContext BugReportSubmitOutcome.Failed(
                    message = validation.message,
                    recommendEmailFallback = false,
                )
            }

            val headers = buildRequestHeaders(
                versionName = request.versionName,
                versionCode = request.versionCode,
            )
            val fields = linkedMapOf(
                "category" to request.categoryLabel.ifBlank { "Umum" }.take(80),
                "message" to request.message.trim().take(4000),
                "replyEmail" to request.replyEmail.trim().take(160),
                "includeDiagnostics" to request.includeDeviceAndPrinterInfo.toString(),
                "deviceAndPrinterInfo" to if (request.includeDeviceAndPrinterInfo) {
                    request.deviceAndPrinterSummary.take(3000)
                } else {
                    ""
                },
                "crashLog" to if (request.includeCrashLog) {
                    request.crashLogText.orEmpty().take(8000)
                } else {
                    ""
                },
            )

            return@withContext try {
                val (code, body) = transport.submitMultipart(
                    endpointUrl = endpointUrl,
                    headers = headers,
                    fields = fields,
                    attachments = request.attachments.take(MAX_IMAGES),
                )
                when (code) {
                    in 200..299 -> BugReportSubmitOutcome.Sent(
                        serverMessage = "Laporan berhasil dikirim ke tim Mass Print. Terima kasih atas masukan Anda!",
                    )
                    429 -> BugReportSubmitOutcome.Failed(
                        message = "Terlalu banyak pengiriman beruntun. Mohon tunggu sebentar sebelum mengirim ulang.",
                        recommendEmailFallback = true,
                    )
                    else -> BugReportSubmitOutcome.Failed(
                        message = "Server pelaporan merespons HTTP $code${if (body.isNotBlank()) " ($body)" else ""}. Anda dapat mengirim lewat aplikasi email.",
                        recommendEmailFallback = true,
                    )
                }
            } catch (e: IOException) {
                BugReportSubmitOutcome.Failed(
                    message = "Koneksi ke report.massbim.my.id sedang tidak tersedia (${e.message ?: "offline"}). Gunakan kirim via email agar laporan tetap tersampaikan.",
                    recommendEmailFallback = true,
                )
            } catch (e: SecurityException) {
                BugReportSubmitOutcome.Failed(
                    message = "Gagal terhubung aman ke server: ${e.message}",
                    recommendEmailFallback = true,
                )
            }
        }

    companion object {
        const val MIN_WORDS = 10
        const val COOLDOWN_MILLIS = 60_000L
        const val MAX_IMAGES = 3
        const val MAX_DIMENSION_PX = 1080
        const val MAX_IMAGE_BYTES = 500 * 1024
        private const val UPLOAD_FOLDER = "bug_report_uploads"

        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        fun countWords(text: String): Int {
            return text.trim()
                .split(Regex("\\s+"))
                .count { it.isNotBlank() }
        }

        fun calculateRemainingCooldownSec(
            lastSentAtMillis: Long,
            nowMillis: Long = System.currentTimeMillis(),
        ): Int {
            if (lastSentAtMillis <= 0L) return 0
            val elapsed = nowMillis - lastSentAtMillis
            if (elapsed < 0L || elapsed >= COOLDOWN_MILLIS) return 0
            val remainingMs = COOLDOWN_MILLIS - elapsed
            return ((remainingMs + 999L) / 1000L).toInt()
        }

        fun validateReportInput(
            message: String,
            replyEmail: String,
            attachmentCount: Int,
        ): BugReportValidationResult {
            val words = countWords(message)
            if (words < MIN_WORDS) {
                return BugReportValidationResult.Invalid(
                    "Mohon jelaskan kendala minimal $MIN_WORDS kata agar tim dapat menindaklanjuti dengan tepat ($words/$MIN_WORDS kata).",
                )
            }
            val cleanEmail = replyEmail.trim()
            if (cleanEmail.isNotEmpty() && !EMAIL_REGEX.matches(cleanEmail)) {
                return BugReportValidationResult.Invalid(
                    "Format email balasan kurang tepat. Kosongkan saja atau masukkan alamat email yang valid.",
                )
            }
            if (attachmentCount > MAX_IMAGES) {
                return BugReportValidationResult.Invalid(
                    "Maksimal hanya $MAX_IMAGES foto lampiran yang dapat dikirim.",
                )
            }
            return BugReportValidationResult.Valid
        }

        fun buildRequestHeaders(
            versionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
            versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        ): Map<String, String> = mapOf(
            "X-MassPrint-Client" to AppVersionInfo.CLIENT_HEADER_VALUE,
            "X-MassPrint-App-Version" to versionName,
            "X-MassPrint-Version-Code" to versionCode.toString(),
        )

        fun buildFallbackEmailIntent(
            context: Context,
            request: BugReportSubmissionRequest,
        ): Intent {
            val subject = "[Mass Print v${request.versionName}] Laporan: ${request.categoryLabel.ifBlank { "Masalah" }}"
            val body = buildString {
                appendLine(request.message.trim())
                if (request.replyEmail.isNotBlank()) {
                    appendLine()
                    appendLine("Email Balasan: ${request.replyEmail.trim()}")
                }
                if (request.includeDeviceAndPrinterInfo && request.deviceAndPrinterSummary.isNotBlank()) {
                    appendLine()
                    appendLine(request.deviceAndPrinterSummary)
                }
                if (request.includeCrashLog && !request.crashLogText.isNullOrBlank()) {
                    appendLine()
                    appendLine("=== Log Crash Terakhir ===")
                    appendLine(request.crashLogText.take(2500))
                }
            }

            val attachmentUris = ArrayList<Uri>()
            val authority = "${context.packageName}.fileprovider"
            request.attachments.take(MAX_IMAGES).forEach { att ->
                if (att.file.exists()) {
                    runCatching {
                        FileProvider.getUriForFile(context, authority, att.file)
                    }.getOrNull()?.let { attachmentUris.add(it) }
                }
            }

            return if (attachmentUris.isNotEmpty()) {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "message/rfc822"
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(AppVersionInfo.SUPPORT_EMAIL))
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, attachmentUris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(AppVersionInfo.SUPPORT_EMAIL))
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
            }
        }

        private fun scaleAndOrientBitmap(source: Bitmap, rotationDeg: Float): Bitmap {
            val matrix = Matrix()
            val maxEdge = max(source.width, source.height)
            val scale = if (maxEdge > MAX_DIMENSION_PX) {
                MAX_DIMENSION_PX.toFloat() / maxEdge.toFloat()
            } else {
                1f
            }
            if (scale < 1f) {
                matrix.postScale(scale, scale)
            }
            if (rotationDeg != 0f) {
                matrix.postRotate(rotationDeg)
            }
            return if (scale < 1f || rotationDeg != 0f) {
                Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            } else {
                source
            }
        }

        private fun compressToMaxBytes(bitmap: Bitmap, maxBytes: Int): ByteArray {
            var working = bitmap
            var quality = 88
            val baos = ByteArrayOutputStream()
            while (true) {
                baos.reset()
                working.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                if (baos.size() <= maxBytes) {
                    if (working !== bitmap && !working.isRecycled) working.recycle()
                    return baos.toByteArray()
                }
                if (quality > 45) {
                    quality -= 12
                } else if (max(working.width, working.height) > 640) {
                    val newW = (working.width * 0.78f).roundToInt().coerceAtLeast(320)
                    val newH = (working.height * 0.78f).roundToInt().coerceAtLeast(320)
                    val scaled = Bitmap.createScaledBitmap(working, newW, newH, true)
                    if (working !== bitmap && !working.isRecycled) working.recycle()
                    working = scaled
                    quality = 75
                } else {
                    if (working !== bitmap && !working.isRecycled) working.recycle()
                    return baos.toByteArray()
                }
            }
        }
    }
}
