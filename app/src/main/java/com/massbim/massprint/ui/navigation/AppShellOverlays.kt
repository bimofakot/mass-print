package com.massbim.massprint.ui.navigation

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.workspace.MassPrintUiState
import com.massbim.massprint.core.workspace.MassPrintViewModel
import com.massbim.massprint.core.workspace.PreviewUiState
import com.massbim.massprint.core.workspace.PreviewViewModel
import com.massbim.massprint.studio.StudioUiState
import com.massbim.massprint.studio.StudioViewModel
import com.massbim.massprint.ui.changelog.ChangelogGreetingDialog
import com.massbim.massprint.ui.preview.PdfPasswordDialog
import com.massbim.massprint.ui.printer.HardwarePrinterPickerSheet
import com.massbim.massprint.ui.settings.SettingsModalSheet
import com.massbim.massprint.ui.updater.AppUpdateModalSheet
import com.massbim.massprint.updater.AppUpdatePhase
import com.massbim.massprint.updater.AppUpdateUiState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MassPrintAppOverlays(
    context: Context,
    uiState: MassPrintUiState,
    appUpdateState: AppUpdateUiState,
    previewState: PreviewUiState,
    studioState: StudioUiState,
    viewModel: MassPrintViewModel,
    previewViewModel: PreviewViewModel,
    studioViewModel: StudioViewModel,
    showSettingsSheet: Boolean,
    showUpdateSheet: Boolean,
    showPrinterPickerSheet: Boolean,
    onDismissSettingsSheet: () -> Unit,
    onOpenUpdateSheetFromSettings: () -> Unit,
    onDismissUpdateSheet: () -> Unit,
    onDismissPrinterPickerSheet: () -> Unit,
    onNavigateSecondary: (String) -> Unit,
    onPrepareBugReport: (Boolean) -> Unit,
) {
    if (uiState.isConvertingDocument || studioState.isGeneratingPdf) {
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    if (studioState.isGeneratingPdf) "Menyusun PDF Studio" else "Memproses Dokumen",
                )
            },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(36.dp))
                    Text(
                        text = if (studioState.isGeneratingPdf) {
                            studioState.generatingMessage.ifBlank { "Menyiapkan PDF siap cetak..." }
                        } else {
                            uiState.conversionMessage.ifBlank { "Menyiapkan berkas..." }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {},
        )
    }

    uiState.pdfPasswordPrompt?.let { prompt ->
        PdfPasswordDialog(
            prompt = prompt,
            isBusy = uiState.isConvertingDocument,
            onSubmitPassword = viewModel::submitPdfPassword,
            onDismiss = { viewModel.dismissPdfPasswordPrompt(previewState.activeDocument.workspaceJobId) },
        )
    }

    val activeError = uiState.activeErrorMessage ?: studioState.errorMessage
    activeError?.let { errorMsg ->
        AlertDialog(
            onDismissRequest = {
                viewModel.dismissErrorDialog()
                studioViewModel.dismissError()
            },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Berkas Belum Dapat Diproses") },
            text = {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissErrorDialog()
                        studioViewModel.dismissError()
                    },
                ) {
                    Text("Mengerti")
                }
            },
        )
    }

    if (showSettingsSheet) {
        SettingsModalSheet(
            preferences = uiState.preferences,
            cacheSizeLabel = uiState.cacheSizeLabel,
            cachedDriverCount = uiState.driverSyncState.cachedCount,
            hasPendingCrashReport = uiState.pendingCrashReport != null,
            onSelectDefaultPaper = viewModel::setDefaultPaperSize,
            onSelectDefaultColor = viewModel::setDefaultColorMode,
            onSelectDefaultQuality = viewModel::setDefaultQuality,
            onToggleAutoSmartGuardF4 = viewModel::setAutoSmartGuardF4,
            onToggleAutoKeepScreenOn = viewModel::setAutoKeepScreenOn,
            onToggleAutoDownloadDriverCdn = viewModel::setAutoDownloadDriverCdn,
            onTogglePreferSystemWifiPicker = viewModel::setPreferSystemWifiPicker,
            onSelectThemeMode = viewModel::setThemeMode,
            onToggleDynamicColor = viewModel::setDynamicColor,
            onToggleElderlyMode = viewModel::setElderlyMode,
            onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdatesOnStart,
            onClearCache = {
                viewModel.clearWorkspaceCacheManual(
                    onCleared = { previewViewModel.fallbackToDemoIfWorkspaceCleared() },
                )
            },
            onOpenChangelog = {
                viewModel.acknowledgeChangelogGreeting()
                onNavigateSecondary(AppRoutes.CHANGELOG)
            },
            onOpenUpdatesInfo = {
                viewModel.markUpdateChecked()
                if (appUpdateState.phase == AppUpdatePhase.IDLE) {
                    viewModel.checkForAppUpdates(silentIfOffline = false)
                }
                onOpenUpdateSheetFromSettings()
            },
            onOpenHelpDiagnostics = {
                onNavigateSecondary(AppRoutes.HELP_DIAGNOSTICS)
            },
            onOpenBugReport = {
                onPrepareBugReport(uiState.pendingCrashReport != null)
                onNavigateSecondary(AppRoutes.BUG_REPORT)
            },
            onDismiss = onDismissSettingsSheet,
        )
    }

    if (showUpdateSheet) {
        AppUpdateModalSheet(
            updateState = appUpdateState,
            onCheckUpdates = { viewModel.checkForAppUpdates(silentIfOffline = false) },
            onStartDownloadAndInstall = viewModel::startAppUpdateDownload,
            onCancelDownload = viewModel::cancelAppUpdateDownload,
            onOpenInstallPermissionSettings = {
                runCatching {
                    context.startActivity(viewModel.buildManageInstallPermissionIntent())
                }.onFailure {
                    viewModel.showStatusBanner("Buka Pengaturan perangkat untuk mengizinkan pemasangan aplikasi.")
                }
            },
            onRetryInstall = viewModel::retryAppUpdateInstall,
            onOpenFallbackInstaller = {
                val fallback = viewModel.buildFallbackFileProviderIntent()
                if (fallback != null) {
                    runCatching { context.startActivity(fallback) }.onFailure {
                        viewModel.showStatusBanner("Pemasang paket sistem tidak tersedia di perangkat ini.")
                    }
                } else {
                    viewModel.showStatusBanner("Berkas APK unduhan belum siap untuk dipasang.")
                }
            },
            onResumeCheckPermission = viewModel::onResumeCheckInstallPermission,
            onConsumePendingConfirmIntent = viewModel::consumePendingConfirmIntent,
            onOpenChangelog = {
                viewModel.acknowledgeChangelogGreeting()
                onNavigateSecondary(AppRoutes.CHANGELOG)
            },
            onDismiss = onDismissUpdateSheet,
        )
    }

    if (showPrinterPickerSheet) {
        HardwarePrinterPickerSheet(
            discoveryState = uiState.hardwareDiscovery,
            driverSyncState = uiState.driverSyncState,
            selectedHardwarePrinter = uiState.selectedHardwarePrinter,
            onRefreshUsb = viewModel::refreshUsbPrinters,
            onRequestUsbPermission = viewModel::requestUsbPermission,
            onLoadBondedBluetooth = viewModel::loadBondedBluetoothPrinters,
            onScanBluetooth = viewModel::scanBluetoothPrinters,
            onScanWifi = viewModel::scanWifiPrinters,
            onAddManualWifi = { host, port, name ->
                viewModel.addManualWifiPrinter(host, port, name)
                viewModel.uiState.value.selectedHardwarePrinter?.let { selected ->
                    if (!selected.isUnsupportedGdi) {
                        previewViewModel.syncHardwarePrinterPaper(selected)
                    }
                }
            },
            onSelectHardwarePrinter = { hwPrinter ->
                viewModel.selectHardwarePrinter(hwPrinter)
                if (!hwPrinter.isUnsupportedGdi) {
                    previewViewModel.syncHardwarePrinterPaper(hwPrinter)
                }
            },
            onDisconnectPrinter = viewModel::disconnectHardwarePrinter,
            onDismiss = onDismissPrinterPickerSheet,
        )
    }

    if (uiState.showCrashRecoveryDialog && uiState.pendingCrashReport != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissCrashRecoveryDialog(clearCrashFile = false) },
            icon = {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Mass Print Sebelumnya Tertutup Mendadak") },
            text = {
                Text(
                    text = "Aplikasi menemukan catatan error dari sesi sebelumnya. Anda dapat melaporkannya sekarang agar kendala tersebut segera diperbaiki.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissCrashRecoveryDialog(clearCrashFile = true) },
                ) {
                    Text("Abaikan")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissCrashRecoveryDialog(clearCrashFile = false)
                        onPrepareBugReport(true)
                        onNavigateSecondary(AppRoutes.BUG_REPORT)
                    },
                ) {
                    Text("Laporkan Crash")
                }
            },
        )
    } else if (uiState.shouldShowChangelogGreeting &&
        uiState.preferences.autoCheckUpdatesOnStart &&
        !showUpdateSheet &&
        !showSettingsSheet &&
        !showPrinterPickerSheet
    ) {
        ChangelogGreetingDialog(
            onOpenFullChangelog = {
                viewModel.acknowledgeChangelogGreeting()
                onNavigateSecondary(AppRoutes.CHANGELOG)
            },
            onDismiss = viewModel::acknowledgeChangelogGreeting,
        )
    }
}
