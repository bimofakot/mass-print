package com.massbim.massprint.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.massbim.massprint.core.workspace.AppVersionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

@Immutable
data class RemoteReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val changelogId: String,
    val apkUrl: String,
    val sha256: String,
)

enum class AppUpdatePhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    NEEDS_INSTALL_PERMISSION,
    INSTALLING,
    PENDING_USER_ACTION,
    INSTALLED,
    ERROR,
}

@Immutable
data class AppUpdateUiState(
    val phase: AppUpdatePhase = AppUpdatePhase.IDLE,
    val currentVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
    val currentVersionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
    val remoteRelease: RemoteReleaseInfo? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val downloadedApkPath: String? = null,
    val sha256Verified: Boolean = false,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val pendingConfirmIntent: Intent? = null,
) {
    val hasUpdateAvailable: Boolean
        get() = remoteRelease != null && remoteRelease.versionCode > currentVersionCode
}

interface UpdaterNetworkTransport {
    suspend fun fetchMetadataJson(url: String): String
    suspend fun downloadApkFile(
        url: String,
        destinationFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    )
}

interface ApkInstallerDelegate {
    fun canRequestPackageInstalls(context: Context): Boolean
    fun startSessionInstall(context: Context, apkFile: File)
    fun buildFallbackInstallIntent(context: Context, apkFile: File): Intent
}

class HttpUrlConnectionUpdaterTransport : UpdaterNetworkTransport {

    override suspend fun fetchMetadataJson(url: String): String = withContext(Dispatchers.IO) {
        val conn = openFollowingRedirects(url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Server mengembalikan status HTTP $code saat memeriksa versi.")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun downloadApkFile(
        url: String,
        destinationFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val parent = destinationFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val partFile = File(destinationFile.parentFile, "${destinationFile.name}.part")
        if (partFile.exists()) partFile.delete()

        val conn = openFollowingRedirects(url, readTimeoutMs = 60_000)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Gagal mengunduh APK (HTTP $code).")
            }
            val totalBytes = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(IO_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, totalBytes)
                    }
                    output.flush()
                }
            }
            if (destinationFile.exists()) destinationFile.delete()
            if (!partFile.renameTo(destinationFile)) {
                partFile.copyTo(destinationFile, overwrite = true)
                partFile.delete()
            }
        } catch (t: Throwable) {
            if (partFile.exists()) partFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(
        rawUrl: String,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 20_000,
    ): HttpURLConnection {
        var currentUrl = rawUrl
        repeat(MAX_REDIRECTS) {
            if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                throw SecurityException("Hanya tautan HTTPS resmi yang diizinkan untuk pembaruan.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MassPrint-Android/${AppVersionInfo.CURRENT_VERSION_NAME}")
                setRequestProperty("Accept", "application/json, application/vnd.android.package-archive, */*")
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Tautan pengalihan rilis GitHub tidak lengkap.")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Terlalu banyak pengalihan jaringan saat mengunduh pembaruan.")
    }

    private companion object {
        const val MAX_REDIRECTS = 6
        const val IO_BUFFER_BYTES = 16 * 1024
    }
}

class DefaultApkInstallerDelegate : ApkInstallerDelegate {

    override fun canRequestPackageInstalls(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    override fun startSessionInstall(context: Context, apkFile: File) {
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL,
        ).apply {
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }

        val sessionId = packageInstaller.createSession(params)
        var session: PackageInstaller.Session? = null
        try {
            session = packageInstaller.openSession(sessionId)
            FileInputStream(apkFile).use { input ->
                session.openWrite("MassPrint.apk", 0, apkFile.length()).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    session.fsync(out)
                }
            }

            val statusIntent = Intent(context, InstallStatusReceiver::class.java).apply {
                action = InstallStatusReceiver.ACTION_INSTALL_STATUS
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                statusIntent,
                flags,
            )
            session.commit(pendingIntent.intentSender)
        } catch (t: Throwable) {
            try { session?.abandon() } catch (_: Throwable) {}
            throw t
        } finally {
            try { session?.close() } catch (_: Throwable) {}
        }
    }

    override fun buildFallbackInstallIntent(context: Context, apkFile: File): Intent {
        val uri = GitHubAppUpdater.buildApkFileProviderUri(context, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

/**
 * In-app updater for GitHub Releases: checks version.json, downloads APK to cacheDir/updates/
 * via HttpURLConnection (avoiding Android 16 DownloadManager quotas), verifies SHA-256, checks
 * REQUEST_INSTALL_PACKAGES, and installs via PackageInstaller.Session + FileProvider fallback.
 */
class GitHubAppUpdater(
    context: Context,
    private val transport: UpdaterNetworkTransport = HttpUrlConnectionUpdaterTransport(),
    private val installerDelegate: ApkInstallerDelegate = DefaultApkInstallerDelegate(),
    private val metadataUrl: String = AppVersionInfo.UPDATE_METADATA_URL,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val appContext = context.applicationContext

    private val _uiState = MutableStateFlow(
        AppUpdateUiState(
            currentVersionCode = AppVersionInfo.resolveVersionCode(appContext),
            currentVersionName = AppVersionInfo.resolveVersionName(appContext),
        ),
    )
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var activeDownloadJob: Job? = null

    init {
        UpdaterInstallBus.events
            .onEach { event ->
                when (event) {
                    is PackageInstallEvent.PendingUserAction -> {
                        _uiState.update {
                            it.copy(
                                phase = AppUpdatePhase.PENDING_USER_ACTION,
                                statusMessage = "Ketuk Pasang pada dialog konfirmasi Android.",
                                pendingConfirmIntent = event.confirmIntent,
                            )
                        }
                    }
                    is PackageInstallEvent.Success -> {
                        _uiState.update {
                            it.copy(
                                phase = AppUpdatePhase.INSTALLED,
                                statusMessage = "Pembaruan berhasil dipasang!",
                                pendingConfirmIntent = null,
                            )
                        }
                    }
                    is PackageInstallEvent.Failure -> {
                        _uiState.update {
                            it.copy(
                                phase = AppUpdatePhase.ERROR,
                                errorMessage = event.message,
                                pendingConfirmIntent = null,
                            )
                        }
                    }
                }
            }
            .launchIn(scope)
    }

    fun checkForUpdates(silentIfOffline: Boolean = false) {
        if (_uiState.value.phase == AppUpdatePhase.CHECKING ||
            _uiState.value.phase == AppUpdatePhase.DOWNLOADING
        ) {
            return
        }
        scope.launch {
            val currentCode = AppVersionInfo.resolveVersionCode(appContext)
            val currentName = AppVersionInfo.resolveVersionName(appContext)
            if (!silentIfOffline) {
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.CHECKING,
                        currentVersionCode = currentCode,
                        currentVersionName = currentName,
                        statusMessage = "Memeriksa rilis terbaru di GitHub...",
                        errorMessage = null,
                    )
                }
            }

            val result = runCatching {
                val raw = transport.fetchMetadataJson(metadataUrl)
                parseVersionJson(raw)
                    ?: throw IllegalStateException("Format version.json dari GitHub Releases tidak valid.")
            }

            result.onSuccess { remote ->
                if (remote.versionCode > currentCode) {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.UPDATE_AVAILABLE,
                            currentVersionCode = currentCode,
                            currentVersionName = currentName,
                            remoteRelease = remote,
                            statusMessage = "Tersedia Mass Print v${remote.versionName} (Kode ${remote.versionCode}).",
                            errorMessage = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.UP_TO_DATE,
                            currentVersionCode = currentCode,
                            currentVersionName = currentName,
                            remoteRelease = remote,
                            statusMessage = "Aplikasi Anda sudah menggunakan versi terbaru (v$currentName).",
                            errorMessage = null,
                        )
                    }
                }
            }.onFailure { err ->
                if (!silentIfOffline) {
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.ERROR,
                            currentVersionCode = currentCode,
                            currentVersionName = currentName,
                            errorMessage = err.message ?: "Tidak dapat terhubung ke GitHub Releases. Periksa koneksi internet Anda.",
                        )
                    }
                }
            }
        }
    }

    fun startDownloadAndInstall() {
        val release = _uiState.value.remoteRelease ?: return
        if (_uiState.value.phase == AppUpdatePhase.DOWNLOADING ||
            _uiState.value.phase == AppUpdatePhase.VERIFYING
        ) {
            return
        }

        activeDownloadJob?.cancel()
        activeDownloadJob = scope.launch {
            cleanupUpdateCacheDir(appContext.cacheDir)
            val updatesDir = File(appContext.cacheDir, UPDATES_FOLDER).apply {
                if (!exists()) mkdirs()
            }
            val safeVersion = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val targetApk = File(updatesDir, "MassPrint-v$safeVersion.apk")

            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.DOWNLOADING,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    downloadedApkPath = null,
                    sha256Verified = false,
                    statusMessage = "Mengunduh MassPrint-v${release.versionName}.apk...",
                    errorMessage = null,
                )
            }

            try {
                transport.downloadApkFile(release.apkUrl, targetApk) { downloaded, total ->
                    val fraction = if (total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    _uiState.update {
                        it.copy(
                            downloadProgress = fraction,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                        )
                    }
                }

                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.VERIFYING,
                        downloadProgress = 1f,
                        statusMessage = "Memverifikasi keaslian berkas (SHA-256)...",
                    )
                }

                val verified = withContext(Dispatchers.IO) {
                    verifyApkSha256(targetApk, release.sha256)
                }
                if (!verified) {
                    targetApk.delete()
                    _uiState.update {
                        it.copy(
                            phase = AppUpdatePhase.ERROR,
                            sha256Verified = false,
                            downloadedApkPath = null,
                            errorMessage = "Verifikasi SHA-256 gagal. Berkas unduhan dihapus demi keamanan.",
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        downloadedApkPath = targetApk.absolutePath,
                        sha256Verified = true,
                    )
                }

                proceedToInstall(targetApk)
            } catch (_: CancellationException) {
                if (targetApk.exists()) targetApk.delete()
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.UPDATE_AVAILABLE,
                        downloadProgress = 0f,
                        downloadedBytes = 0L,
                        statusMessage = "Unduhan dibatalkan.",
                        errorMessage = null,
                    )
                }
            } catch (t: Throwable) {
                if (targetApk.exists()) targetApk.delete()
                _uiState.update {
                    it.copy(
                        phase = AppUpdatePhase.ERROR,
                        downloadProgress = 0f,
                        errorMessage = t.message ?: "Gagal mengunduh berkas pembaruan.",
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
    }

    fun retryInstallIfPermitted() {
        val path = _uiState.value.downloadedApkPath ?: return
        val file = File(path)
        if (!file.exists()) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.UPDATE_AVAILABLE,
                    downloadedApkPath = null,
                    errorMessage = "Berkas APK sementara sudah dibersihkan. Silakan unduh ulang.",
                )
            }
            return
        }
        proceedToInstall(file)
    }

    fun onResumeCheckInstallPermission() {
        if (_uiState.value.phase == AppUpdatePhase.NEEDS_INSTALL_PERMISSION &&
            installerDelegate.canRequestPackageInstalls(appContext)
        ) {
            retryInstallIfPermitted()
        }
    }

    fun buildManageInstallPermissionIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildFallbackFileProviderIntent(): Intent? {
        val path = _uiState.value.downloadedApkPath ?: return null
        val file = File(path)
        if (!file.exists()) return null
        return installerDelegate.buildFallbackInstallIntent(appContext, file)
    }

    fun consumePendingConfirmIntent() {
        _uiState.update { it.copy(pendingConfirmIntent = null) }
    }

    fun cleanupCache() {
        cleanupUpdateCacheDir(appContext.cacheDir)
    }

    private fun proceedToInstall(apkFile: File) {
        if (!installerDelegate.canRequestPackageInstalls(appContext)) {
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.NEEDS_INSTALL_PERMISSION,
                    statusMessage = "Izinkan Mass Print memasang pembaruan APK di Pengaturan Android.",
                    errorMessage = null,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                phase = AppUpdatePhase.INSTALLING,
                statusMessage = "Menyiapkan pemasangan lewat PackageInstaller...",
                errorMessage = null,
            )
        }

        runCatching {
            installerDelegate.startSessionInstall(appContext, apkFile)
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    phase = AppUpdatePhase.ERROR,
                    errorMessage = err.message ?: "Gagal memulai pemasangan APK.",
                )
            }
        }
    }

    companion object {
        const val UPDATES_FOLDER = "updates"

        fun parseVersionJson(rawJson: String): RemoteReleaseInfo? {
            return runCatching {
                val obj = JSONObject(rawJson)
                val code = obj.optInt("versionCode", -1)
                val name = obj.optString("versionName", "").trim()
                val changelog = obj.optString("changelogId", "").trim()
                val apkUrl = obj.optString("apkUrl", "").trim()
                val sha256 = obj.optString("sha256", "").trim().lowercase(Locale.ROOT)
                if (code <= 0 || name.isEmpty() || !apkUrl.startsWith("https://")) {
                    return null
                }
                RemoteReleaseInfo(
                    versionCode = code,
                    versionName = name,
                    changelogId = changelog,
                    apkUrl = apkUrl,
                    sha256 = sha256,
                )
            }.getOrNull()
        }

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun verifyApkSha256(file: File, expectedSha256: String): Boolean {
            if (!file.exists() || file.length() <= 0L) return false
            val normalized = expectedSha256.trim().lowercase(Locale.ROOT)
            if (normalized.length != 64 || !normalized.all { it in '0'..'9' || it in 'a'..'f' }) {
                return false
            }
            val actual = computeSha256(file)
            return actual.equals(normalized, ignoreCase = true)
        }

        fun buildApkFileProviderUri(context: Context, apkFile: File): Uri {
            return FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
        }

        fun cleanupUpdateCacheDir(cacheDir: File) {
            try {
                val updatesDir = File(cacheDir, UPDATES_FOLDER)
                if (updatesDir.exists()) {
                    updatesDir.listFiles()?.forEach { it.deleteRecursively() }
                }
            } catch (_: Throwable) {}
        }

        fun formatByteSize(bytes: Long): String {
            if (bytes <= 0L) return "0 KB"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
            val mb = kb / 1024.0
            return String.format(Locale.forLanguageTag("id-ID"), "%.1f MB", mb)
        }
    }
}
