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

    fun shouldRunColdStartCleanup(): Boolean {
        if (initialStartupCleanupRan) return false
        synchronized(this) {
            if (initialStartupCleanupRan) return false
            initialStartupCleanupRan = true
            return true
        }
    }
}
