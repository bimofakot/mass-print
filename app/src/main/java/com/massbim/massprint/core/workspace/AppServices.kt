package com.massbim.massprint.core.workspace

import android.content.Context

object AppServices {
    @Volatile
    private var workspaceInstance: DocumentWorkspace? = null

    @Volatile
    private var historyRepoInstance: HistoryRepository? = null

    @Volatile
    private var settingsRepoInstance: SettingsRepository? = null

    @Volatile
    private var prefsRepoInstance: LocalWorkspaceRepository? = null

    @Volatile
    private var hardwareManagerInstance: com.massbim.massprint.printer.transport.HardwareSessionManager? = null

    @Volatile
    private var driverRepoInstance: com.massbim.massprint.printer.driver.DriverProfileRepository? = null

    @Volatile
    private var bugReportRepoInstance: com.massbim.massprint.report.BugReportRepository? = null

    @Volatile
    private var batchQueueManagerInstance: com.massbim.massprint.batch.BatchPrintQueueManager? = null

    @Volatile
    private var appUpdaterInstance: com.massbim.massprint.updater.GitHubAppUpdater? = null

    @Volatile
    private var esclScannerManagerInstance: com.massbim.massprint.scanner.escl.EsclScannerManager? = null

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

    fun settingsRepository(context: Context): SettingsRepository {
        return settingsRepoInstance ?: synchronized(this) {
            settingsRepoInstance ?: SettingsRepository(context.applicationContext).also {
                settingsRepoInstance = it
            }
        }
    }

    fun preferencesRepository(context: Context): LocalWorkspaceRepository {
        return prefsRepoInstance ?: synchronized(this) {
            prefsRepoInstance ?: LocalWorkspaceRepository(settingsRepository(context.applicationContext)).also {
                prefsRepoInstance = it
            }
        }
    }

    fun driverRepository(context: Context): com.massbim.massprint.printer.driver.DriverProfileRepository {
        return driverRepoInstance ?: synchronized(this) {
            driverRepoInstance ?: com.massbim.massprint.printer.driver.DriverProfileRepository(
                context.applicationContext,
            ).also {
                driverRepoInstance = it
            }
        }
    }

    fun bugReportRepository(context: Context): com.massbim.massprint.report.BugReportRepository {
        return bugReportRepoInstance ?: synchronized(this) {
            bugReportRepoInstance ?: com.massbim.massprint.report.BugReportRepository(
                context.applicationContext,
            ).also {
                bugReportRepoInstance = it
            }
        }
    }

    fun hardwareSessionManager(context: Context): com.massbim.massprint.printer.transport.HardwareSessionManager {
        return hardwareManagerInstance ?: synchronized(this) {
            hardwareManagerInstance ?: com.massbim.massprint.printer.transport.HardwareSessionManager(
                context.applicationContext,
                driverRepository(context.applicationContext),
            ).also {
                hardwareManagerInstance = it
            }
        }
    }

    fun batchQueueManager(context: Context): com.massbim.massprint.batch.BatchPrintQueueManager {
        val appCtx = context.applicationContext
        return batchQueueManagerInstance ?: synchronized(this) {
            batchQueueManagerInstance ?: com.massbim.massprint.batch.BatchPrintQueueManager(
                context = appCtx,
                workspace = workspace(appCtx),
                historyRepository = historyRepository(appCtx),
                hardwareSessionManager = hardwareSessionManager(appCtx),
            ).also {
                batchQueueManagerInstance = it
            }
        }
    }

    fun appUpdater(context: Context): com.massbim.massprint.updater.GitHubAppUpdater {
        val appCtx = context.applicationContext
        return appUpdaterInstance ?: synchronized(this) {
            appUpdaterInstance ?: com.massbim.massprint.updater.GitHubAppUpdater(
                context = appCtx,
            ).also {
                appUpdaterInstance = it
            }
        }
    }

    fun esclScannerManager(context: Context): com.massbim.massprint.scanner.escl.EsclScannerManager {
        val appCtx = context.applicationContext
        return esclScannerManagerInstance ?: synchronized(this) {
            esclScannerManagerInstance ?: com.massbim.massprint.scanner.escl.EsclScannerManager(
                context = appCtx,
            ).also {
                esclScannerManagerInstance = it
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
