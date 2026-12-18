package com.massbim.massprint.core.workspace

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

class LocalWorkspaceRepository(private val settingsRepository: SettingsRepository) {
    constructor(context: Context) : this(AppServices.settingsRepository(context))

    val preferencesFlow: StateFlow<AppSettingsState>
        get() = settingsRepository.settingsFlow

    fun loadPreferences(): AppSettingsState = settingsRepository.loadSettings()

    fun savePreferences(state: AppSettingsState) {
        settingsRepository.saveSettings(state)
    }

    fun updatePreferences(transform: (AppSettingsState) -> AppSettingsState): AppSettingsState {
        return settingsRepository.updateSettings(transform)
    }
}
