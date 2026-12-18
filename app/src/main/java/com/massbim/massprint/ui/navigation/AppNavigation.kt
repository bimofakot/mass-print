package com.massbim.massprint.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.ui.graphics.vector.ImageVector

enum class AppTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val enabledInCurrentPhase: Boolean,
) {
    HOME(
        route = "home",
        label = "Beranda",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        enabledInCurrentPhase = true,
    ),
    TOOLS(
        route = "tools",
        label = "Alat Cetak",
        selectedIcon = Icons.Filled.Build,
        unselectedIcon = Icons.Outlined.Build,
        enabledInCurrentPhase = true,
    ),
    HISTORY(
        route = "history",
        label = "Riwayat",
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        enabledInCurrentPhase = true,
    ),
    // Activated in v0.8.0: pure Kotlin CameraX document scanner
    SCAN(
        route = "scan",
        label = "Scan",
        selectedIcon = Icons.Filled.DocumentScanner,
        unselectedIcon = Icons.Outlined.DocumentScanner,
        enabledInCurrentPhase = true,
    );

    companion object {
        val activeTabs: List<AppTab> = entries.filter { it.enabledInCurrentPhase }
    }
}

object AppRoutes {
    const val HOME = "home"
    const val TOOLS = "tools"
    const val HISTORY = "history"
    const val SCAN = "scan"
    const val PREVIEW = "preview"
    const val BATCH_QUEUE = "batch_queue"
    const val STUDIO_KTP = "studio_ktp"
    const val STUDIO_PAS_FOTO = "studio_pas_foto"
    const val STUDIO_RESI = "studio_resi"
    const val STUDIO_NOZZLE = "studio_nozzle"
    const val CHANGELOG = "changelog"
    const val HELP_DIAGNOSTICS = "help_diagnostics"
    const val BUG_REPORT = "bug_report"

    fun isSecondaryRoute(route: String): Boolean {
        return route == PREVIEW ||
            route == BATCH_QUEUE ||
            route == STUDIO_KTP ||
            route == STUDIO_PAS_FOTO ||
            route == STUDIO_RESI ||
            route == STUDIO_NOZZLE ||
            route == CHANGELOG ||
            route == HELP_DIAGNOSTICS ||
            route == BUG_REPORT
    }
}
