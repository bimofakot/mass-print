package com.massprint.massbim.core.workspace

import android.content.Context
import android.content.SharedPreferences
import com.massprint.massbim.core.ui.theme.ThemeMode

data class AppPreferencesState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val elderlyMode: Boolean = false,
    val simulationEnabled: Boolean = false,
    val selectedPrinter: PrinterProfile = PrinterProfile.EPSON_L350_SIM,
    val lastOpenedDemoId: String? = null,
)

class LocalWorkspaceRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPreferences(): AppPreferencesState {
        val themeOrdinal = prefs.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.ordinal)
        val themeMode = ThemeMode.entries.getOrElse(themeOrdinal) { ThemeMode.SYSTEM }
        val dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false)
        val elderlyMode = prefs.getBoolean(KEY_ELDERLY_MODE, false)
        val simulationEnabled = prefs.getBoolean(KEY_SIMULATION_ENABLED, false)
        val printerId = prefs.getString(KEY_SELECTED_PRINTER, PrinterProfile.EPSON_L350_SIM.id)
        val lastDemoId = prefs.getString(KEY_LAST_DEMO_ID, null)

        return AppPreferencesState(
            themeMode = themeMode,
            dynamicColor = dynamicColor,
            elderlyMode = elderlyMode,
            simulationEnabled = simulationEnabled,
            selectedPrinter = PrinterProfile.fromId(printerId),
            lastOpenedDemoId = lastDemoId,
        )
    }

    fun savePreferences(state: AppPreferencesState) {
        prefs.edit()
            .putInt(KEY_THEME_MODE, state.themeMode.ordinal)
            .putBoolean(KEY_DYNAMIC_COLOR, state.dynamicColor)
            .putBoolean(KEY_ELDERLY_MODE, state.elderlyMode)
            .putBoolean(KEY_SIMULATION_ENABLED, state.simulationEnabled)
            .putString(KEY_SELECTED_PRINTER, state.selectedPrinter.id)
            .putString(KEY_LAST_DEMO_ID, state.lastOpenedDemoId)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "mass_print_workspace"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_ELDERLY_MODE = "elderly_mode"
        const val KEY_SIMULATION_ENABLED = "simulation_enabled"
        const val KEY_SELECTED_PRINTER = "selected_printer"
        const val KEY_LAST_DEMO_ID = "last_demo_id"
    }
}
