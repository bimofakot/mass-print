package com.massbim.massprint.printer.driver

import android.content.Context
import android.os.Build
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.model.PrinterProtocolFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

fun interface DriverHttpFetcher {
    @Throws(IOException::class)
    fun downloadBytes(url: String, maxBytes: Int): ByteArray
}

object GitHubCdnDriverFetcher : DriverHttpFetcher {
    private const val CONNECT_TIMEOUT_MS = 4500
    private const val READ_TIMEOUT_MS = 6000

    override fun downloadBytes(url: String, maxBytes: Int): ByteArray {
        val parsedUrl = URL(url)
        require(parsedUrl.protocol.equals("https", ignoreCase = true)) {
            "Hanya koneksi HTTPS aman yang diizinkan untuk mengunduh driver."
        }
        val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "MassPrint-Android/${com.massbim.massprint.core.workspace.AppVersionInfo.CURRENT_VERSION_NAME}")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("Server CDN mengembalikan HTTP $code")
            }
            val declaredLen = conn.contentLengthLong
            if (declaredLen > maxBytes) {
                throw IOException("Ukuran berkas driver melebihi batas aman (${maxBytes / 1024} KB).")
            }
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) {
                        throw IOException("Ukuran berkas driver melebihi batas maksimal ${maxBytes / 1024} KB.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * On-demand driver profile repository:
 * 1. Checks offline cache in filesDir/drivers/ first
 * 2. On miss, fetches drivers/drivers-index.json from GitHub CDN
 * 3. Matches printer by VID:PID -> MFG+MDL -> CMD
 * 4. Downloads profile (< 200 KB), verifies SHA-256, saves atomically
 * 5. Falls back seamlessly to built-in generic profiles when offline or unmatched
 */
class DriverProfileRepository(
    filesDir: File,
    private val httpFetcher: DriverHttpFetcher = GitHubCdnDriverFetcher,
    private val cdnBaseUrl: String = GITHUB_CDN_BASE_URL,
) {
    constructor(context: Context) : this(
        filesDir = context.applicationContext.filesDir,
    )

    private val driversDir = File(filesDir, DRIVERS_FOLDER_NAME).apply { mkdirs() }
    private val cachedIndexFile = File(driversDir, INDEX_CACHE_FILE_NAME)
    private val ioLock = Any()

    private val _syncState = MutableStateFlow(
        DriverSyncState(cachedCount = countCachedProfiles()),
    )
    val syncState: StateFlow<DriverSyncState> = _syncState.asStateFlow()

    fun getDriversDirectory(): File = driversDir

    fun countCachedProfiles(): Int {
        val files = driversDir.listFiles() ?: return 0
        return files.count {
            it.isFile && it.name.endsWith(".json") && it.name != INDEX_CACHE_FILE_NAME
        }
    }

    fun listCachedProfiles(): List<DriverProfile> {
        val files = driversDir.listFiles() ?: return emptyList()
        return files.asSequence()
            .filter { it.isFile && it.name.endsWith(".json") && it.name != INDEX_CACHE_FILE_NAME }
            .mapNotNull { file ->
                runCatching {
                    val bytes = file.readBytes()
                    parseDriverProfileJson(bytes, DriverProfileSource.LOCAL_CACHE, sha256Hex(bytes))
                }.getOrNull()
            }
            .sortedBy { it.brand + it.model }
            .toList()
    }

    suspend fun resolveProfileForPrinter(
        printer: DiscoveredPrinter,
        forceRefresh: Boolean = false,
        allowNetwork: Boolean = true,
    ): DriverResolveOutcome = withContext(Dispatchers.IO) {
        if (printer.isSimulation || printer.isUnsupportedGdi) {
            val generic = builtInGenericProfile(printer.protocolFamily)
            _syncState.value = DriverSyncState(
                phase = DriverSyncPhase.READY,
                statusMessage = "Profil bawaan aktif untuk ${printer.displayName}.",
                activeProfile = generic,
                cachedCount = countCachedProfiles(),
            )
            return@withContext DriverResolveOutcome.BuiltInGenericFallback(
                profile = generic,
                message = "Menggunakan profil bawaan.",
            )
        }

        // Step 1: Check offline cache first
        _syncState.value = DriverSyncState(
            phase = DriverSyncPhase.CHECKING_CACHE,
            statusMessage = "Memeriksa cache driver offline untuk ${printer.displayName}...",
            cachedCount = countCachedProfiles(),
        )

        if (!forceRefresh) {
            findInOfflineCache(printer)?.let { cachedMatch ->
                _syncState.value = DriverSyncState(
                    phase = DriverSyncPhase.READY,
                    statusMessage = "Profil offline siap: ${cachedMatch.profile.brand} ${cachedMatch.profile.model}",
                    activeProfile = cachedMatch.profile,
                    cachedCount = countCachedProfiles(),
                )
                return@withContext cachedMatch
            }
        }

        if (!allowNetwork) {
            val fallback = builtInGenericProfile(printer.protocolFamily)
            _syncState.value = DriverSyncState(
                phase = DriverSyncPhase.OFFLINE_FALLBACK,
                statusMessage = "Unduh CDN dinonaktifkan • Memakai profil generik ${fallback.brand}.",
                activeProfile = fallback,
                cachedCount = countCachedProfiles(),
            )
            return@withContext DriverResolveOutcome.BuiltInGenericFallback(
                profile = fallback,
                message = "Unduh driver otomatis nonaktif; memakai profil generik (${printer.protocolFamily.label}).",
            )
        }

        // Step 2: Fetch drivers/drivers-index.json from GitHub CDN
        _syncState.value = DriverSyncState(
            phase = DriverSyncPhase.FETCHING_INDEX,
            statusMessage = "Mengambil indeks driver dari GitHub CDN...",
            cachedCount = countCachedProfiles(),
        )

        val indexResult = fetchAndCacheIndexFromCdn()
        if (indexResult.isFailure) {
            val fallback = builtInGenericProfile(printer.protocolFamily)
            val reason = indexResult.exceptionOrNull()?.message ?: "Tidak ada koneksi internet."
            _syncState.value = DriverSyncState(
                phase = DriverSyncPhase.OFFLINE_FALLBACK,
                statusMessage = "Mode offline: memakai profil generik ${fallback.brand} (${reason.take(60)}).",
                activeProfile = fallback,
                cachedCount = countCachedProfiles(),
            )
            return@withContext DriverResolveOutcome.BuiltInGenericFallback(
                profile = fallback,
                message = "Offline: memakai profil generik bawaan (${printer.protocolFamily.label}).",
            )
        }

        val indexEntries = indexResult.getOrThrow()
        val matched = matchEntry(printer, indexEntries)
        if (matched == null) {
            val fallback = builtInGenericProfile(printer.protocolFamily)
            _syncState.value = DriverSyncState(
                phase = DriverSyncPhase.OFFLINE_FALLBACK,
                statusMessage = "Model belum terdaftar di CDN • Memakai profil generik ${fallback.brand}.",
                activeProfile = fallback,
                cachedCount = countCachedProfiles(),
            )
            return@withContext DriverResolveOutcome.BuiltInGenericFallback(
                profile = fallback,
                message = "Belum ada profil khusus; memakai profil generik ${printer.protocolFamily.label}.",
            )
        }

        val (entry, criteria) = matched

        // If matching file already cached with verified SHA-256, reuse unless forceRefresh
        if (!forceRefresh) {
            loadVerifiedCachedProfile(entry)?.let { cached ->
                _syncState.value = DriverSyncState(
                    phase = DriverSyncPhase.READY,
                    statusMessage = "Profil cache terverifikasi: ${cached.brand} ${cached.model}",
                    activeProfile = cached,
                    cachedCount = countCachedProfiles(),
                )
                return@withContext DriverResolveOutcome.FromOfflineCache(
                    profile = cached,
                    matchCriteria = criteria,
                    message = "${criteria.label} • Dari cache offline",
                )
            }
        }

        // Step 3: Download profile (< 200 KB), verify SHA-256, save atomically
        _syncState.value = DriverSyncState(
            phase = DriverSyncPhase.DOWNLOADING_AND_VERIFYING,
            statusMessage = "Mengunduh profil ${entry.brand} ${entry.model} (< 200 KB) & cek SHA-256...",
            cachedCount = countCachedProfiles(),
        )

        return@withContext downloadVerifyAndCacheProfile(entry, criteria, printer.protocolFamily)
    }

    fun applyProfileToPrinter(
        printer: DiscoveredPrinter,
        profile: DriverProfile,
    ): DiscoveredPrinter {
        val mergedPapers = profile.supportedPapers.ifEmpty { printer.supportedPapers }
        val preferredDefault = if (printer.defaultPaper in mergedPapers) {
            printer.defaultPaper
        } else {
            mergedPapers.first()
        }
        return printer.copy(
            protocolFamily = if (printer.isUnsupportedGdi) printer.protocolFamily else profile.protocolFamily,
            supportedPapers = mergedPapers,
            defaultPaper = preferredDefault,
            driverProfileId = profile.id,
            driverDefaultDpi = profile.defaultDpi,
            driverSourceLabel = profile.source.label,
        )
    }

    private fun findInOfflineCache(printer: DiscoveredPrinter): DriverResolveOutcome.FromOfflineCache? {
        val cachedEntries = readCachedIndexEntries()
        if (cachedEntries.isNotEmpty()) {
            val matched = matchEntry(printer, cachedEntries)
            if (matched != null) {
                val (entry, criteria) = matched
                val cachedProfile = loadVerifiedCachedProfile(entry)
                if (cachedProfile != null) {
                    return DriverResolveOutcome.FromOfflineCache(
                        profile = cachedProfile,
                        matchCriteria = criteria,
                        message = "${criteria.label} • Tersedia offline",
                    )
                }
            }
        }

        // Also inspect individual cached profile files directly by VID:PID if index wasn't present
        val directProfiles = listCachedProfiles()
        if (printer.vendorId != null && printer.productId != null) {
            directProfiles.firstOrNull {
                it.vendorId == printer.vendorId && it.productId == printer.productId
            }?.let { prof ->
                return DriverResolveOutcome.FromOfflineCache(
                    profile = prof,
                    matchCriteria = DriverMatchCriteria.VID_PID,
                    message = "Cocok VID:PID • Tersedia offline",
                )
            }
        }
        return null
    }

    private fun readCachedIndexEntries(): List<DriverIndexEntry> {
        synchronized(ioLock) {
            if (!cachedIndexFile.exists()) return emptyList()
            return runCatching {
                parseIndexJson(cachedIndexFile.readBytes())
            }.getOrDefault(emptyList())
        }
    }

    private fun loadVerifiedCachedProfile(entry: DriverIndexEntry): DriverProfile? {
        val safeId = sanitizeId(entry.id) ?: return null
        val file = File(driversDir, "$safeId.json")
        if (!file.exists() || file.length() <= 0L || file.length() > MAX_PROFILE_BYTES) {
            return null
        }
        return runCatching {
            val bytes = file.readBytes()
            val actualHash = sha256Hex(bytes)
            if (entry.sha256.isNotBlank() && !actualHash.equals(entry.sha256, ignoreCase = true)) {
                return null
            }
            parseDriverProfileJson(bytes, DriverProfileSource.LOCAL_CACHE, actualHash)
        }.getOrNull()
    }

    private fun fetchAndCacheIndexFromCdn(): Result<List<DriverIndexEntry>> {
        return runCatching {
            val indexUrl = "${cdnBaseUrl.trimEnd('/')}/$INDEX_RELATIVE_PATH"
            val bytes = httpFetcher.downloadBytes(indexUrl, MAX_INDEX_BYTES)
            val parsed = parseIndexJson(bytes)
            if (parsed.isEmpty()) {
                throw IOException("Indeks driver kosong.")
            }
            writeFileAtomically(cachedIndexFile, bytes)
            parsed
        }
    }

    private fun downloadVerifyAndCacheProfile(
        entry: DriverIndexEntry,
        criteria: DriverMatchCriteria,
        fallbackFamily: PrinterProtocolFamily,
    ): DriverResolveOutcome {
        val safeId = sanitizeId(entry.id)
        if (safeId == null) {
            val generic = builtInGenericProfile(fallbackFamily)
            return DriverResolveOutcome.BuiltInGenericFallback(
                profile = generic,
                message = "ID profil tidak valid; memakai profil generik.",
            )
        }
        if (entry.sha256.length != 64 || !HEX_64_REGEX.matches(entry.sha256)) {
            val generic = builtInGenericProfile(fallbackFamily)
            _syncState.value = DriverSyncState(
                phase = DriverSyncPhase.OFFLINE_FALLBACK,
                statusMessage = "Checksum SHA-256 di indeks tidak valid; memakai profil generik aman.",
                activeProfile = generic,
                cachedCount = countCachedProfiles(),
            )
            return DriverResolveOutcome.BuiltInGenericFallback(
                profile = generic,
                message = "Checksum SHA-256 tidak tersedia; memakai profil generik aman.",
            )
        }

        return try {
            val cleanPath = entry.profilePath.trimStart('/')
            require(!cleanPath.contains("..")) { "Jalur profil tidak sah." }
            val profileUrl = "${cdnBaseUrl.trimEnd('/')}/$cleanPath"
            val bytes = httpFetcher.downloadBytes(profileUrl, MAX_PROFILE_BYTES)
            val actualSha = sha256Hex(bytes)
            if (!actualSha.equals(entry.sha256, ignoreCase = true)) {
                throw SecurityException("Verifikasi SHA-256 gagal untuk ${entry.id} (expected ${entry.sha256.take(8)}..., actual ${actualSha.take(8)}...).")
            }

            val parsed = parseDriverProfileJson(bytes, DriverProfileSource.GITHUB_CDN, actualSha)
            val targetFile = File(driversDir, "$safeId.json")
            writeFileAtomically(targetFile, bytes)

            val savedCount = countCachedProfiles()
            _syncState.value = DriverSyncState(
                phase = DriverSyncPhase.READY,
                statusMessage = "Driver ${parsed.brand} ${parsed.model} terpasang offline (SHA-256 terverifikasi).",
                activeProfile = parsed,
                cachedCount = savedCount,
            )
            DriverResolveOutcome.DownloadedFromCdn(
                profile = parsed,
                matchCriteria = criteria,
                message = "${criteria.label} • Terverifikasi SHA-256 & disimpan offline",
            )
        } catch (t: Throwable) {
            val generic = builtInGenericProfile(fallbackFamily)
            val isIntegrityFault = t is SecurityException
            _syncState.value = DriverSyncState(
                phase = if (isIntegrityFault) DriverSyncPhase.ERROR else DriverSyncPhase.OFFLINE_FALLBACK,
                statusMessage = if (isIntegrityFault) {
                    "Verifikasi SHA-256 gagal! Berkas ditolak demi keamanan."
                } else {
                    "Unduhan gagal (${t.message?.take(48) ?: "offline"}) • Memakai profil generik."
                },
                activeProfile = generic,
                cachedCount = countCachedProfiles(),
            )
            DriverResolveOutcome.BuiltInGenericFallback(
                profile = generic,
                message = t.message ?: "Memakai profil generik bawaan.",
            )
        }
    }

    private fun writeFileAtomically(targetFile: File, bytes: ByteArray) {
        synchronized(ioLock) {
            val parent = targetFile.parentFile ?: driversDir
            if (!parent.exists()) parent.mkdirs()
            val tempFile = File(parent, "${targetFile.name}.tmp")
            FileOutputStream(tempFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            try {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Throwable) {
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            }
        }
    }

    companion object {
        const val GITHUB_CDN_BASE_URL = "https://raw.githubusercontent.com/bimofakot/mass-print/main"
        const val INDEX_RELATIVE_PATH = "drivers/drivers-index.json"
        const val DRIVERS_FOLDER_NAME = "drivers"
        const val INDEX_CACHE_FILE_NAME = "drivers-index-cache.json"
        const val MAX_PROFILE_BYTES = 200 * 1024 // < 200 KB hard limit
        const val MAX_INDEX_BYTES = 512 * 1024

        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{2,64}$")
        private val HEX_64_REGEX = Regex("^[a-fA-F0-9]{64}$")

        fun sanitizeId(id: String): String? {
            val trimmed = id.trim()
            return if (SAFE_ID_REGEX.matches(trimmed)) trimmed else null
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val hex = (b.toInt() and 0xFF).toString(16)
                if (hex.length == 1) sb.append('0')
                sb.append(hex)
            }
            return sb.toString()
        }

        /**
         * Matches printer strictly in order:
         * 1) VID:PID
         * 2) MFG + MDL (including modelAliases)
         * 3) CMD (command set tokens)
         */
        fun matchEntry(
            printer: DiscoveredPrinter,
            entries: List<DriverIndexEntry>,
        ): Pair<DriverIndexEntry, DriverMatchCriteria>? {
            if (entries.isEmpty()) return null

            // 1. Exact VID:PID
            val vid = printer.vendorId
            val pid = printer.productId
            if (vid != null && pid != null && vid > 0 && pid > 0) {
                entries.firstOrNull { it.vendorId == vid && it.productId == pid }
                    ?.let { return it to DriverMatchCriteria.VID_PID }
            }

            // 2. MFG + MDL
            val mfgUpper = printer.manufacturer.orEmpty().trim().uppercase()
            val mdlUpper = (printer.modelName ?: printer.displayName).trim().uppercase()
            if (mdlUpper.isNotBlank()) {
                entries.firstOrNull { entry ->
                    val brandUpper = entry.brand.trim().uppercase()
                    val brandOk = mfgUpper.isBlank() ||
                        brandUpper.contains(mfgUpper) ||
                        mfgUpper.contains(brandUpper)
                    val modelTokens = (listOf(entry.model) + entry.modelAliases)
                        .map { it.trim().uppercase() }
                        .filter { it.length >= 3 }
                    val modelOk = modelTokens.any { token ->
                        mdlUpper.contains(token) || printer.displayName.uppercase().contains(token)
                    }
                    brandOk && modelOk
                }?.let { return it to DriverMatchCriteria.MFG_MDL }
            }

            // 3. CMD tokens
            val cmdSetUpper = printer.commandSets.map { it.trim().uppercase() }.filter { it.isNotEmpty() }
            if (cmdSetUpper.isNotEmpty()) {
                entries.firstOrNull { entry ->
                    entry.cmdTokens.any { token ->
                        val tokUp = token.trim().uppercase()
                        cmdSetUpper.any { cmd -> cmd.contains(tokUp) }
                    }
                }?.let { return it to DriverMatchCriteria.CMD_TOKEN }
            }

            // 4. Generic VID-only match if available (e.g., HP VID 0x03F0 with productId=null)
            if (vid != null && vid > 0) {
                entries.firstOrNull { it.vendorId == vid && it.productId == null }
                    ?.let { return it to DriverMatchCriteria.MFG_MDL }
            }

            return null
        }

        fun parseIndexJson(bytes: ByteArray): List<DriverIndexEntry> {
            val root = JSONObject(String(bytes, Charsets.UTF_8))
            val arr = root.optJSONArray("drivers") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (sanitizeId(id) == null) continue
                    val familyName = obj.optString("protocolFamily", "HP_PCL")
                    val family = runCatching { PrinterProtocolFamily.valueOf(familyName) }
                        .getOrDefault(PrinterProtocolFamily.HP_PCL)
                    val aliases = jsonStringList(obj.optJSONArray("modelAliases"))
                    val cmdTokens = jsonStringList(obj.optJSONArray("cmdTokens"))
                    val vid = if (obj.has("vendorId") && !obj.isNull("vendorId")) obj.optInt("vendorId") else null
                    val pid = if (obj.has("productId") && !obj.isNull("productId")) obj.optInt("productId") else null
                    add(
                        DriverIndexEntry(
                            id = id,
                            brand = obj.optString("brand", ""),
                            model = obj.optString("model", ""),
                            modelAliases = aliases,
                            vendorId = vid,
                            productId = pid,
                            cmdTokens = cmdTokens,
                            protocolFamily = family,
                            profilePath = obj.optString("profilePath", "drivers/profiles/$id.json"),
                            sha256 = obj.optString("sha256", "").trim(),
                            sizeBytes = obj.optInt("sizeBytes", 0),
                        ),
                    )
                }
            }
        }

        fun parseDriverProfileJson(
            bytes: ByteArray,
            source: DriverProfileSource,
            sha256Hex: String = "",
        ): DriverProfile {
            val obj = JSONObject(String(bytes, Charsets.UTF_8))
            val familyName = obj.optString("protocolFamily", "HP_PCL")
            val family = runCatching { PrinterProtocolFamily.valueOf(familyName) }
                .getOrDefault(PrinterProtocolFamily.HP_PCL)
            val dpis = buildList {
                val arr = obj.optJSONArray("dpiOptions")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val dpi = arr.optInt(i, 0)
                        if (dpi > 0) add(dpi)
                    }
                }
            }.ifEmpty { listOf(360) }
            val papers = jsonStringList(obj.optJSONArray("supportedPapers"))
                .mapNotNull { name -> runCatching { PaperSize.valueOf(name) }.getOrNull() }
                .ifEmpty { listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6) }
            val raster = obj.optJSONObject("raster")
            return DriverProfile(
                id = obj.optString("id", "generic_${family.name.lowercase()}"),
                brand = obj.optString("brand", "Generik"),
                model = obj.optString("model", family.label),
                vendorId = if (obj.has("vendorId") && !obj.isNull("vendorId")) obj.optInt("vendorId") else null,
                productId = if (obj.has("productId") && !obj.isNull("productId")) obj.optInt("productId") else null,
                protocolFamily = family,
                colorCapable = obj.optBoolean("colorCapable", true),
                dpiOptions = dpis,
                defaultDpi = obj.optInt("defaultDpi", dpis.first()),
                marginMm = obj.optInt("marginMm", 3),
                supportedPapers = papers,
                stripHeightPx = raster?.optInt("stripHeightPx", 256) ?: 256,
                source = source,
                sha256Hex = sha256Hex,
            )
        }

        fun builtInGenericProfile(family: PrinterProtocolFamily): DriverProfile {
            return when (family) {
                PrinterProtocolFamily.EPSON_ESCP2 -> DriverProfile(
                    id = "builtin_escp2",
                    brand = "Epson ESC/P2",
                    model = "Inkjet Generik (360/720 DPI)",
                    protocolFamily = PrinterProtocolFamily.EPSON_ESCP2,
                    colorCapable = true,
                    dpiOptions = listOf(360, 720),
                    defaultDpi = 360,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                )
                PrinterProtocolFamily.EPSON_ESCPR -> DriverProfile(
                    id = "builtin_escpr",
                    brand = "Epson ESC/P-R",
                    model = "EcoTank Generik (RGB)",
                    protocolFamily = PrinterProtocolFamily.EPSON_ESCPR,
                    colorCapable = true,
                    dpiOptions = listOf(360, 720),
                    defaultDpi = 360,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                )
                PrinterProtocolFamily.CANON_IVEC -> DriverProfile(
                    id = "builtin_canon_ivec",
                    brand = "Canon IVEC",
                    model = "PIXMA Generik (Deflate)",
                    protocolFamily = PrinterProtocolFamily.CANON_IVEC,
                    colorCapable = true,
                    dpiOptions = listOf(360, 600),
                    defaultDpi = 360,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                )
                PrinterProtocolFamily.HP_PCL -> DriverProfile(
                    id = "builtin_hp_pcl",
                    brand = "HP PCL",
                    model = "PCL 3/5-6 Generik",
                    protocolFamily = PrinterProtocolFamily.HP_PCL,
                    colorCapable = true,
                    dpiOptions = listOf(300, 600),
                    defaultDpi = 300,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                )
                PrinterProtocolFamily.BROTHER_RASTER -> DriverProfile(
                    id = "builtin_brother",
                    brand = "Brother",
                    model = "Raster Generik",
                    protocolFamily = PrinterProtocolFamily.BROTHER_RASTER,
                    colorCapable = true,
                    dpiOptions = listOf(300, 600),
                    defaultDpi = 300,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                )
                PrinterProtocolFamily.SAMSUNG_SPL -> DriverProfile(
                    id = "builtin_spl",
                    brand = "Samsung / Xerox",
                    model = "SPL QPDL Generik",
                    protocolFamily = PrinterProtocolFamily.SAMSUNG_SPL,
                    colorCapable = false,
                    dpiOptions = listOf(300, 600),
                    defaultDpi = 600,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4),
                )
                PrinterProtocolFamily.ESCPOS_THERMAL -> DriverProfile(
                    id = "builtin_escpos",
                    brand = "Thermal ESC/POS",
                    model = "Struk 58mm / 80mm Generik",
                    protocolFamily = PrinterProtocolFamily.ESCPOS_THERMAL,
                    colorCapable = false,
                    dpiOptions = listOf(203),
                    defaultDpi = 203,
                    marginMm = 2,
                    supportedPapers = listOf(PaperSize.THERMAL_58, PaperSize.THERMAL_80),
                )
                PrinterProtocolFamily.TSPL_LABEL -> DriverProfile(
                    id = "builtin_tspl",
                    brand = "Label TSPL",
                    model = "Label Resi Generik",
                    protocolFamily = PrinterProtocolFamily.TSPL_LABEL,
                    colorCapable = false,
                    dpiOptions = listOf(203),
                    defaultDpi = 203,
                    marginMm = 2,
                    supportedPapers = listOf(PaperSize.A6, PaperSize.THERMAL_80, PaperSize.THERMAL_58),
                )
                PrinterProtocolFamily.IPP_DIRECT, PrinterProtocolFamily.SIMULATION, PrinterProtocolFamily.UNSUPPORTED_GDI -> DriverProfile(
                    id = "builtin_ipp",
                    brand = "IPP / Universal",
                    model = family.label,
                    protocolFamily = family,
                    colorCapable = true,
                    dpiOptions = listOf(300, 600),
                    defaultDpi = 300,
                    supportedPapers = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
                )
            }
        }

        fun buildDiagnosticsReport(
            usbPrinters: List<DiscoveredPrinter>,
            bluetoothPrinters: List<DiscoveredPrinter>,
            wifiPrinters: List<DiscoveredPrinter>,
            appVersion: String = com.massbim.massprint.core.workspace.AppVersionInfo.CURRENT_VERSION_NAME,
        ): String {
            return buildString {
                appendLine("=== Diagnostik Printer Mass Print v$appVersion ===")
                appendLine("Perangkat HP : ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Versi Android: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine()
                appendLine("USB OTG Class 7 terdeteksi (${usbPrinters.size}):")
                if (usbPrinters.isEmpty()) {
                    appendLine("  (tidak ada perangkat USB printer terdeteksi)")
                } else {
                    usbPrinters.forEach { p ->
                        val vidHex = p.vendorId?.let { "0x${it.toString(16).uppercase().padStart(4, '0')}" } ?: "-"
                        val pidHex = p.productId?.let { "0x${it.toString(16).uppercase().padStart(4, '0')}" } ?: "-"
                        appendLine("  - ${p.displayName} | VID=$vidHex (${p.vendorId}), PID=$pidHex (${p.productId}), proto=${p.usbInterfaceProtocol}, CMD=${p.commandSets.joinToString(",")}")
                    }
                }
                appendLine("Bluetooth terdeteksi (${bluetoothPrinters.size}):")
                bluetoothPrinters.forEach { p ->
                    appendLine("  - ${p.displayName} (${p.protocolFamily.label})")
                }
                appendLine("Wi-Fi IPP terdeteksi (${wifiPrinters.size}):")
                wifiPrinters.forEach { p ->
                    appendLine("  - ${p.displayName} (${p.wifiHost}:${p.wifiPort ?: 631})")
                }
            }.trimEnd()
        }

        fun buildPrinterReportIssueUrl(
            printerModelHint: String,
            usbIdsHint: String,
            diagnosticsNotes: String,
        ): String {
            val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
            return "https://github.com/bimofakot/mass-print/issues/new" +
                "?template=printer-report.yml" +
                "&printer_model=${enc(printerModelHint)}" +
                "&usb_ids=${enc(usbIdsHint)}" +
                "&device_info=${enc(deviceInfo)}" +
                "&notes=${enc(diagnosticsNotes.take(1500))}"
        }

        private fun jsonStringList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }
    }
}
