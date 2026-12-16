package com.massprint.massbim.core.workspace

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.massprint.massbim.core.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Immutable
data class AppSettingsState(
    // Group 1: Cetak Bawaan
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultColorMode: PrintColorMode = PrintColorMode.COLOR,
    val defaultQuality: PrintQuality = PrintQuality.STANDARD,
    val autoSmartGuardF4: Boolean = true,
    val autoKeepScreenOn: Boolean = true,

    // Group 2: Printer & Driver Offline
    val simulationEnabled: Boolean = false,
    val selectedPrinter: PrinterProfile = PrinterProfile.EPSON_L350_SIM,
    val autoDownloadDriverCdn: Boolean = true,
    val preferSystemWifiPicker: Boolean = true,
    val lastOpenedDemoId: String? = null,

    // Group 3: Tampilan & Aksesibilitas
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val elderlyMode: Boolean = false,

    // Group 4: Pembaruan & Catatan Versi
    val lastSeenChangelogVersionCode: Int = 0,
    val autoCheckUpdatesOnStart: Boolean = true,

    // Group 5: Bantuan, Diagnostik & Laporan Masalah
    val lastBugReportSentAtMillis: Long = 0L,
    val defaultReplyEmail: String = "",
)

typealias AppPreferencesState = AppSettingsState

/**
 * Atomic JSON-backed settings store at filesDir/settings.json with StateFlow reactivity.
 * Seamlessly migrates legacy SharedPreferences values from pre-v0.6.0 releases on first read.
 */
class SettingsRepository(
    private val filesDir: File,
    private val legacyPrefs: SharedPreferences? = null,
) {
    constructor(context: Context) : this(
        filesDir = context.applicationContext.filesDir,
        legacyPrefs = context.applicationContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val lock = Any()
    private val settingsFile: File = File(filesDir, SETTINGS_FILE_NAME)

    private val _settingsFlow = MutableStateFlow(loadInitialSettings())
    val settingsFlow: StateFlow<AppSettingsState> = _settingsFlow.asStateFlow()

    fun getSettingsFile(): File = settingsFile

    fun loadSettings(): AppSettingsState {
        synchronized(lock) {
            return if (settingsFile.exists()) {
                readSettingsFromDisk().also { _settingsFlow.value = it }
            } else {
                _settingsFlow.value
            }
        }
    }

    fun saveSettings(state: AppSettingsState) {
        synchronized(lock) {
            writeSettingsAtomically(state)
            _settingsFlow.value = state
        }
    }

    fun updateSettings(transform: (AppSettingsState) -> AppSettingsState): AppSettingsState {
        synchronized(lock) {
            val current = if (settingsFile.exists()) readSettingsFromDisk() else _settingsFlow.value
            val updated = transform(current)
            writeSettingsAtomically(updated)
            _settingsFlow.value = updated
            return updated
        }
    }

    private fun loadInitialSettings(): AppSettingsState {
        synchronized(lock) {
            if (settingsFile.exists()) {
                return readSettingsFromDisk()
            }
            val migrated = migrateFromLegacyPrefs()
            writeSettingsAtomically(migrated)
            return migrated
        }
    }

    private fun migrateFromLegacyPrefs(): AppSettingsState {
        val prefs = legacyPrefs ?: return AppSettingsState()
        val themeOrdinal = prefs.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.ordinal)
        val themeMode = ThemeMode.entries.getOrElse(themeOrdinal) { ThemeMode.SYSTEM }
        return AppSettingsState(
            themeMode = themeMode,
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
            elderlyMode = prefs.getBoolean(KEY_ELDERLY_MODE, false),
            simulationEnabled = prefs.getBoolean(KEY_SIMULATION_ENABLED, false),
            selectedPrinter = PrinterProfile.fromId(
                prefs.getString(KEY_SELECTED_PRINTER, PrinterProfile.EPSON_L350_SIM.id),
            ),
            lastOpenedDemoId = prefs.getString(KEY_LAST_DEMO_ID, null),
        )
    }

    private fun readSettingsFromDisk(): AppSettingsState {
        val raw = runCatching { settingsFile.readText(Charsets.UTF_8) }.getOrNull()
            ?: return AppSettingsState()
        return parseSettingsJson(raw)
    }

    private fun writeSettingsAtomically(state: AppSettingsState) {
        if (!filesDir.exists()) filesDir.mkdirs()
        val jsonText = serializeSettings(state)
        val tmpFile = File(filesDir, "$SETTINGS_FILE_NAME.tmp")
        FileOutputStream(tmpFile).use { fos ->
            fos.write(jsonText.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        val moved = runCatching {
            Files.move(
                tmpFile.toPath(),
                settingsFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            true
        }.getOrElse {
            runCatching {
                Files.move(
                    tmpFile.toPath(),
                    settingsFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
                true
            }.getOrElse {
                if (settingsFile.exists()) settingsFile.delete()
                tmpFile.renameTo(settingsFile)
            }
        }
        if (!moved && tmpFile.exists()) {
            tmpFile.delete()
        }
    }

    private fun serializeSettings(state: AppSettingsState): String {
        return JSONObject().apply {
            put("schemaVersion", 1)
            put("defaultPaperSize", state.defaultPaperSize.name)
            put("defaultColorMode", state.defaultColorMode.name)
            put("defaultQuality", state.defaultQuality.name)
            put("autoSmartGuardF4", state.autoSmartGuardF4)
            put("autoKeepScreenOn", state.autoKeepScreenOn)
            put("simulationEnabled", state.simulationEnabled)
            put("selectedPrinterId", state.selectedPrinter.id)
            put("autoDownloadDriverCdn", state.autoDownloadDriverCdn)
            put("preferSystemWifiPicker", state.preferSystemWifiPicker)
            if (state.lastOpenedDemoId != null) put("lastOpenedDemoId", state.lastOpenedDemoId)
            put("themeMode", state.themeMode.name)
            put("dynamicColor", state.dynamicColor)
            put("elderlyMode", state.elderlyMode)
            put("lastSeenChangelogVersionCode", state.lastSeenChangelogVersionCode)
            put("autoCheckUpdatesOnStart", state.autoCheckUpdatesOnStart)
            put("lastBugReportSentAtMillis", state.lastBugReportSentAtMillis)
            put("defaultReplyEmail", state.defaultReplyEmail)
        }.toString(2)
    }

    private fun parseSettingsJson(raw: String): AppSettingsState {
        return runCatching {
            val obj = JSONObject(raw)
            AppSettingsState(
                defaultPaperSize = enumOrDefault(obj.optString("defaultPaperSize"), PaperSize.A4),
                defaultColorMode = enumOrDefault(obj.optString("defaultColorMode"), PrintColorMode.COLOR),
                defaultQuality = enumOrDefault(obj.optString("defaultQuality"), PrintQuality.STANDARD),
                autoSmartGuardF4 = obj.optBoolean("autoSmartGuardF4", true),
                autoKeepScreenOn = obj.optBoolean("autoKeepScreenOn", true),
                simulationEnabled = obj.optBoolean("simulationEnabled", false),
                selectedPrinter = PrinterProfile.fromId(
                    obj.optString("selectedPrinterId", PrinterProfile.EPSON_L350_SIM.id),
                ),
                autoDownloadDriverCdn = obj.optBoolean("autoDownloadDriverCdn", true),
                preferSystemWifiPicker = obj.optBoolean("preferSystemWifiPicker", true),
                lastOpenedDemoId = obj.optString("lastOpenedDemoId", "").takeIf { it.isNotBlank() },
                themeMode = enumOrDefault(obj.optString("themeMode"), ThemeMode.SYSTEM),
                dynamicColor = obj.optBoolean("dynamicColor", false),
                elderlyMode = obj.optBoolean("elderlyMode", false),
                lastSeenChangelogVersionCode = obj.optInt("lastSeenChangelogVersionCode", 0).coerceAtLeast(0),
                autoCheckUpdatesOnStart = obj.optBoolean("autoCheckUpdatesOnStart", true),
                lastBugReportSentAtMillis = obj.optLong("lastBugReportSentAtMillis", 0L).coerceAtLeast(0L),
                defaultReplyEmail = obj.optString("defaultReplyEmail", "").take(160),
            )
        }.getOrDefault(AppSettingsState())
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T {
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    companion object {
        const val SETTINGS_FILE_NAME = "settings.json"
        private const val LEGACY_PREFS_NAME = "mass_print_workspace"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_ELDERLY_MODE = "elderly_mode"
        private const val KEY_SIMULATION_ENABLED = "simulation_enabled"
        private const val KEY_SELECTED_PRINTER = "selected_printer"
        private const val KEY_LAST_DEMO_ID = "last_demo_id"
    }
}
