package com.massprint.massbim.printer.driver

import androidx.compose.runtime.Immutable
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.printer.model.PrinterProtocolFamily

enum class DriverProfileSource(val label: String) {
    LOCAL_CACHE("Cache Offline"),
    GITHUB_CDN("Unduhan CDN Terverifikasi"),
    BUILT_IN_GENERIC("Profil Generik Bawaan"),
}

@Immutable
data class DriverIndexEntry(
    val id: String,
    val brand: String,
    val model: String,
    val modelAliases: List<String> = emptyList(),
    val vendorId: Int? = null,
    val productId: Int? = null,
    val cmdTokens: List<String> = emptyList(),
    val protocolFamily: PrinterProtocolFamily,
    val profilePath: String,
    val sha256: String,
    val sizeBytes: Int = 0,
)

@Immutable
data class DriverProfile(
    val id: String,
    val brand: String,
    val model: String,
    val vendorId: Int? = null,
    val productId: Int? = null,
    val protocolFamily: PrinterProtocolFamily,
    val colorCapable: Boolean = true,
    val dpiOptions: List<Int> = listOf(360),
    val defaultDpi: Int = 360,
    val marginMm: Int = 3,
    val supportedPapers: List<PaperSize> = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6),
    val stripHeightPx: Int = 256,
    val source: DriverProfileSource = DriverProfileSource.BUILT_IN_GENERIC,
    val sha256Hex: String = "",
)

enum class DriverMatchCriteria(val label: String) {
    VID_PID("Cocok VID:PID"),
    MFG_MDL("Cocok Merek + Model"),
    CMD_TOKEN("Cocok Bahasa Perintah (CMD)"),
    PROTOCOL_FALLBACK("Profil Generik Protokol"),
}

sealed class DriverResolveOutcome {
    abstract val profile: DriverProfile
    abstract val matchCriteria: DriverMatchCriteria
    abstract val message: String

    data class FromOfflineCache(
        override val profile: DriverProfile,
        override val matchCriteria: DriverMatchCriteria,
        override val message: String,
    ) : DriverResolveOutcome()

    data class DownloadedFromCdn(
        override val profile: DriverProfile,
        override val matchCriteria: DriverMatchCriteria,
        override val message: String,
    ) : DriverResolveOutcome()

    data class BuiltInGenericFallback(
        override val profile: DriverProfile,
        override val matchCriteria: DriverMatchCriteria = DriverMatchCriteria.PROTOCOL_FALLBACK,
        override val message: String,
    ) : DriverResolveOutcome()
}

enum class DriverSyncPhase {
    IDLE,
    CHECKING_CACHE,
    FETCHING_INDEX,
    DOWNLOADING_AND_VERIFYING,
    READY,
    OFFLINE_FALLBACK,
    ERROR,
}

@Immutable
data class DriverSyncState(
    val phase: DriverSyncPhase = DriverSyncPhase.IDLE,
    val statusMessage: String = "",
    val activeProfile: DriverProfile? = null,
    val cachedCount: Int = 0,
) {
    val isBusy: Boolean
        get() = phase == DriverSyncPhase.CHECKING_CACHE ||
            phase == DriverSyncPhase.FETCHING_INDEX ||
            phase == DriverSyncPhase.DOWNLOADING_AND_VERIFYING
}
