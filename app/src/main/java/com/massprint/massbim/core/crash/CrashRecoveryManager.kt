package com.massprint.massbim.core.crash

import android.content.Context
import android.os.Build
import com.massprint.massbim.core.workspace.AppVersionInfo
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashRecoveryReport(
    val summaryText: String,
    val capturedAtMillis: Long,
)

/**
 * Captures uncaught exceptions into cacheDir/last_crash.txt synchronously before handing off
 * to Android's default handler, enabling one-tap bug reporting on next launch.
 */
object CrashRecoveryManager {
    const val CRASH_FILE_NAME = "last_crash.txt"
    private const val MAX_CRASH_BYTES = 16 * 1024
    private const val MAX_STACK_FRAMES = 18

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            installed = true
            val cacheDir = context.applicationContext.cacheDir
            val versionCode = AppVersionInfo.resolveVersionCode(context)
            val versionName = AppVersionInfo.resolveVersionName(context)
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    writeCrashFile(
                        cacheDir = cacheDir,
                        threadName = thread.name,
                        throwable = throwable,
                        versionName = versionName,
                        versionCode = versionCode,
                    )
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun getCrashFile(cacheDir: File): File = File(cacheDir, CRASH_FILE_NAME)

    fun hasPendingCrashReport(cacheDir: File): Boolean {
        val file = getCrashFile(cacheDir)
        return file.exists() && file.length() > 0L
    }

    fun readPendingCrashReport(cacheDir: File): CrashRecoveryReport? {
        val file = getCrashFile(cacheDir)
        if (!file.exists() || file.length() <= 0L) return null
        val text = runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(MAX_CRASH_BYTES)
                val read = input.read(buf)
                if (read <= 0) "" else String(buf, 0, read, Charsets.UTF_8)
            }
        }.getOrNull()?.trim() ?: return null
        if (text.isEmpty()) return null
        return CrashRecoveryReport(
            summaryText = text,
            capturedAtMillis = file.lastModified(),
        )
    }

    fun clearPendingCrashReport(cacheDir: File) {
        runCatching {
            val file = getCrashFile(cacheDir)
            if (file.exists()) file.delete()
        }
    }

    fun writeCrashFile(
        cacheDir: File,
        threadName: String,
        throwable: Throwable,
        versionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
        versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        timestampMillis: Long = System.currentTimeMillis(),
    ) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val formatted = formatCrashPayload(
            threadName = threadName,
            throwable = throwable,
            versionName = versionName,
            versionCode = versionCode,
            timestampMillis = timestampMillis,
        )
        val bytes = formatted.toByteArray(Charsets.UTF_8).let { raw ->
            if (raw.size > MAX_CRASH_BYTES) raw.copyOf(MAX_CRASH_BYTES) else raw
        }
        val target = getCrashFile(cacheDir)
        FileOutputStream(target, false).use { fos ->
            fos.write(bytes)
            fos.flush()
            runCatching { fos.fd.sync() }
        }
    }

    fun formatCrashPayload(
        threadName: String,
        throwable: Throwable,
        versionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
        versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        timestampMillis: Long = System.currentTimeMillis(),
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        val safeMessage = (throwable.message ?: "-")
            .replace(Regex("/data/user/\\d+/[^\\s]+"), "<app-path>")
            .take(300)

        return buildString {
            appendLine("MassPrint Crash Report")
            appendLine("Timestamp: ${formatter.format(Date(timestampMillis))}")
            appendLine("App: $versionName ($versionCode)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable.javaClass.name}: $safeMessage")
            appendLine("Stacktrace:")
            throwable.stackTrace.take(MAX_STACK_FRAMES).forEach { frame ->
                appendLine("  at ${frame.className}.${frame.methodName}(${frame.fileName}:${frame.lineNumber})")
            }
            val cause = throwable.cause
            if (cause != null) {
                val causeMsg = (cause.message ?: "-").take(200)
                appendLine("Caused by: ${cause.javaClass.name}: $causeMsg")
                cause.stackTrace.take(8).forEach { frame ->
                    appendLine("  at ${frame.className}.${frame.methodName}(${frame.fileName}:${frame.lineNumber})")
                }
            }
        }.trimEnd()
    }
}
