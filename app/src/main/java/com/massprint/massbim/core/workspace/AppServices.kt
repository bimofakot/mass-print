package com.massprint.massbim.core.workspace

import android.content.Context

object AppServices {
    @Volatile
    private var workspaceInstance: DocumentWorkspace? = null

    @Volatile
    private var historyRepoInstance: HistoryRepository? = null

    @Volatile
    private var prefsRepoInstance: LocalWorkspaceRepository? = null

    @Volatile
    private var hardwareManagerInstance: com.massprint.massbim.printer.transport.HardwareSessionManager? = null

    @Volatile
    private var driverRepoInstance: com.massprint.massbim.printer.driver.DriverProfileRepository? = null

    @Volatile
    private var initialStartupCleanupRan = false

    fun workspace(context: Context): DocumentWorkspace {
        return workspaceInstance ?: synchronized(this) {
            workspaceInstance ?: DocumentWorkspace(context.applicationContext).also {
                workspaceInstance = it
            }
        }
    }

    fun historyRepository(context: Context): HistoryRepository {
        return historyRepoInstance ?: synchronized(this) {
            historyRepoInstance ?: HistoryRepository(context.applicationContext).also {
                historyRepoInstance = it
            }
        }
    }

    fun preferencesRepository(context: Context): LocalWorkspaceRepository {
        return prefsRepoInstance ?: synchronized(this) {
            prefsRepoInstance ?: LocalWorkspaceRepository(context.applicationContext).also {
                prefsRepoInstance = it
            }
        }
    }

    fun driverRepository(context: Context): com.massprint.massbim.printer.driver.DriverProfileRepository {
        return driverRepoInstance ?: synchronized(this) {
            driverRepoInstance ?: com.massprint.massbim.printer.driver.DriverProfileRepository(
                context.applicationContext,
            ).also {
                driverRepoInstance = it
            }
        }
    }

    fun hardwareSessionManager(context: Context): com.massprint.massbim.printer.transport.HardwareSessionManager {
        return hardwareManagerInstance ?: synchronized(this) {
            hardwareManagerInstance ?: com.massprint.massbim.printer.transport.HardwareSessionManager(
                context.applicationContext,
                driverRepository(context.applicationContext),
            ).also {
                hardwareManagerInstance = it
            }
        }
    }

    fun shouldRunColdStartCleanup(): Boolean {
        if (initialStartupCleanupRan) return false
        synchronized(this) {
            if (initialStartupCleanupRan) return false
            initialStartupCleanupRan = true
            return true
        }
    }
}
