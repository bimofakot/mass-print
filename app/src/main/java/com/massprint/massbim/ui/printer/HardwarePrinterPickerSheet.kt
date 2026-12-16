package com.massprint.massbim.ui.printer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massprint.massbim.core.ui.theme.LocalAccessibilityConfig
import com.massprint.massbim.core.ui.theme.WarmPaperAmber
import com.massprint.massbim.core.workspace.PrinterProfile
import com.massprint.massbim.printer.driver.DriverProfileRepository
import com.massprint.massbim.printer.driver.DriverSyncState
import com.massprint.massbim.printer.model.DiscoveredPrinter
import com.massprint.massbim.printer.permission.JustInTimePermissionHelper
import com.massprint.massbim.printer.transport.HardwareDiscoveryState
import com.massprint.massbim.printer.transport.UsbPrinterTransport

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HardwarePrinterPickerSheet(
    discoveryState: HardwareDiscoveryState,
    driverSyncState: DriverSyncState,
    selectedHardwarePrinter: DiscoveredPrinter?,
    simulationEnabled: Boolean,
    selectedSimulationProfile: PrinterProfile,
    onRefreshUsb: () -> Unit,
    onRequestUsbPermission: (DiscoveredPrinter) -> Unit,
    onLoadBondedBluetooth: () -> Unit,
    onScanBluetooth: () -> Unit,
    onScanWifi: (preferSystemPicker: Boolean) -> Unit,
    onAddManualWifi: (host: String, port: Int, name: String?) -> Unit,
    onSelectHardwarePrinter: (DiscoveredPrinter) -> Unit,
    onSelectSimulationPrinter: (PrinterProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val accessibility = LocalAccessibilityConfig.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var showManualWifiDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val allGranted = grants.values.all { it }
        if (allGranted || JustInTimePermissionHelper.hasBluetoothPermissions(context)) {
            permissionNotice = null
            onScanBluetooth()
        } else {
            permissionNotice = "Izin Bluetooth diperlukan hanya saat mencari printer thermal terdekat."
        }
    }

    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.all { it } || JustInTimePermissionHelper.hasWifiDirectDiscoveryPermissions(context)) {
            permissionNotice = null
            onScanWifi(false)
        } else {
            permissionNotice = "Izin jaringan lokal ditolak. Gunakan tombol Pilih Sistem atau masukkan IP printer manual."
        }
    }

    LaunchedEffect(Unit) {
        onRefreshUsb()
        if (JustInTimePermissionHelper.hasBluetoothPermissions(context)) {
            onLoadBondedBluetooth()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Pilih Printer",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Izin perangkat hanya diminta saat Anda mengetuk USB, Bluetooth, atau Wi-Fi di bawah ini.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Driver On-Demand Cache & CDN Verification Progress Card
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (driverSyncState.isBusy) {
                        LoadingIndicator(modifier = Modifier.size(26.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (driverSyncState.isBusy) {
                                "Menyiapkan Profil Driver Printer"
                            } else {
                                "Driver Offline & CDN (${driverSyncState.cachedCount} tersimpan)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = driverSyncState.statusMessage.ifBlank {
                                "Otomatis mencocokkan VID:PID, model, dan memeriksa keaslian SHA-256 saat printer dipilih."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !discoveryState.lastMessage.isNullOrBlank() || permissionNotice != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = permissionNotice ?: discoveryState.lastMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            // 1. USB OTG Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Usb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Kabel USB OTG (Class 7)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = onRefreshUsb,
                    modifier = Modifier.testTag("scan_usb_button"),
                ) {
                    Text("Segarkan USB")
                }
            }

            if (!JustInTimePermissionHelper.hasUsbHostSupport(context)) {
                Text(
                    text = "Perangkat ini tidak mendukung mode USB Host (OTG).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (discoveryState.usbPrinters.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (UsbPrinterTransport.isSamsungDevice()) {
                            "Belum ada printer USB terhubung. Colokkan kabel OTG printer (jeda stabilisasi 150 ms aktif untuk Samsung)."
                        } else {
                            "Belum ada printer USB OTG terdeteksi. Hubungkan printer lewat adaptor OTG lalu ketuk Segarkan USB."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                discoveryState.usbPrinters.forEach { printer ->
                    HardwarePrinterItemCard(
                        printer = printer,
                        selected = !simulationEnabled && selectedHardwarePrinter?.id == printer.id,
                        onClick = {
                            if (printer.needsPermission) {
                                onRequestUsbPermission(printer)
                            } else {
                                onSelectHardwarePrinter(printer)
                                if (!printer.isUnsupportedGdi) onDismiss()
                            }
                        },
                    )
                }
            }

            HorizontalDivider()

            // 2. Bluetooth Dual Stack (Classic SPP & BLE)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Bluetooth Struk & Label",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                FilledTonalButton(
                    onClick = {
                        if (JustInTimePermissionHelper.hasBluetoothPermissions(context)) {
                            permissionNotice = null
                            onScanBluetooth()
                        } else {
                            bluetoothPermissionLauncher.launch(
                                JustInTimePermissionHelper.requiredBluetoothPermissions(),
                            )
                        }
                    },
                    enabled = !discoveryState.isScanningBluetooth,
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                        .testTag("scan_bluetooth_button"),
                ) {
                    if (discoveryState.isScanningBluetooth) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Memindai...")
                    } else {
                        Text("Pindai Bluetooth")
                    }
                }
            }

            if (discoveryState.bluetoothPrinters.isEmpty()) {
                Text(
                    text = "Mendukung Bluetooth Classic SPP & BLE GATT dengan dithering 1-bit untuk struk 58mm/80mm & label TSPL.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                discoveryState.bluetoothPrinters.forEach { printer ->
                    HardwarePrinterItemCard(
                        printer = printer,
                        selected = !simulationEnabled && selectedHardwarePrinter?.id == printer.id,
                        onClick = {
                            onSelectHardwarePrinter(printer)
                            onDismiss()
                        },
                    )
                }
            }

            HorizontalDivider()

            // 3. Wi-Fi Lokal (NsdManager System Picker prioritized + Manual IP)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "Wi-Fi Lokal (IPP)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = { showManualWifiDialog = true },
                        modifier = Modifier.testTag("manual_wifi_ip_button"),
                    ) {
                        Text("IP Manual")
                    }
                    FilledTonalButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 35) {
                                // Prioritizes DiscoveryRequest.FLAG_SHOW_PICKER (zero runtime permission)
                                onScanWifi(true)
                            } else if (JustInTimePermissionHelper.hasWifiDirectDiscoveryPermissions(context)) {
                                onScanWifi(false)
                            } else {
                                wifiPermissionLauncher.launch(
                                    JustInTimePermissionHelper.requiredWifiDirectDiscoveryPermissions(
                                        targetSdkVersion = context.applicationInfo.targetSdkVersion,
                                    ),
                                )
                            }
                        },
                        enabled = !discoveryState.isScanningWifi,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                            .testTag("scan_wifi_button"),
                    ) {
                        if (discoveryState.isScanningWifi) {
                            LoadingIndicator(modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Mencari...")
                        } else {
                            Text("Cari Wi-Fi")
                        }
                    }
                }
            }

            discoveryState.wifiPrinters.forEach { printer ->
                HardwarePrinterItemCard(
                    printer = printer,
                    selected = !simulationEnabled && selectedHardwarePrinter?.id == printer.id,
                    onClick = {
                        onSelectHardwarePrinter(printer)
                        onDismiss()
                    },
                )
            }

            HorizontalDivider()

            // 4. Mode Simulasi fallback
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Science, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Text(
                    text = "Printer Simulasi (Uji Coba Tanpa Perangkat)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrinterProfile.entries.forEach { simProfile ->
                    val isSelected = simulationEnabled && selectedSimulationProfile == simProfile
                    OutlinedButton(
                        onClick = {
                            onSelectSimulationPrinter(simProfile)
                            onDismiss()
                        },
                        border = if (isSelected) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            ButtonDefaults.outlinedButtonBorder(true)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("select_sim_${simProfile.id}"),
                    ) {
                        Text(
                            text = if (simProfile == PrinterProfile.EPSON_L350_SIM) "Epson L350 (Sim)" else "Thermal 58 (Sim)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = { showReportDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                    .testTag("report_unknown_printer_button"),
            ) {
                Icon(Icons.Filled.BugReport, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Laporkan Printer Belum Terbaca")
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight),
            ) {
                Text("Tutup")
            }
        }
    }

    if (showManualWifiDialog) {
        ManualWifiIpDialog(
            onDismiss = { showManualWifiDialog = false },
            onConfirm = { host, port, name ->
                showManualWifiDialog = false
                onAddManualWifi(host, port, name)
                onDismiss()
            },
        )
    }

    if (showReportDialog) {
        val diagnosticsText = remember(discoveryState) {
            DriverProfileRepository.buildDiagnosticsReport(
                usbPrinters = discoveryState.usbPrinters,
                bluetoothPrinters = discoveryState.bluetoothPrinters,
                wifiPrinters = discoveryState.wifiPrinters,
            )
        }
        val firstUsb = discoveryState.usbPrinters.firstOrNull()
        PrinterReportDiagnosticsDialog(
            diagnosticsText = diagnosticsText,
            onCopyDiagnostics = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("MassPrint Diagnostik", diagnosticsText))
                permissionNotice = "Diagnostik printer disalin ke papan klip."
                showReportDialog = false
            },
            onOpenGitHubReport = {
                val url = DriverProfileRepository.buildPrinterReportIssueUrl(
                    printerModelHint = firstUsb?.displayName.orEmpty(),
                    usbIdsHint = firstUsb?.vidPidLabel.orEmpty(),
                    diagnosticsNotes = diagnosticsText,
                )
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }.onFailure {
                    permissionNotice = "Tidak dapat membuka browser. Gunakan Salin Diagnostik lalu kirim ke bimo@massbim.my.id."
                }
                showReportDialog = false
            },
            onDismiss = { showReportDialog = false },
        )
    }
}

@Composable
private fun HardwarePrinterItemCard(
    printer: DiscoveredPrinter,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = when {
        printer.isUnsupportedGdi -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hardware_printer_${printer.id}"),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = printer.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = printer.capabilitiesSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    printer.vidPidLabel?.let { vidPid ->
                        Text(
                            text = "$vidPid • ${printer.protocolFamily.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    printer.driverSourceLabel?.let { sourceLabel ->
                        Text(
                            text = "Profil: $sourceLabel (${printer.driverDefaultDpi ?: 360} DPI)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                if (printer.isUnsupportedGdi) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = "Tidak didukung",
                        tint = WarmPaperAmber,
                    )
                } else if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Dipilih",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                } else if (printer.needsPermission) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Text(
                            text = "Izinkan USB",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (printer.isUnsupportedGdi && !printer.gdiWarningMessage.isNullOrBlank()) {
                Text(
                    text = printer.gdiWarningMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun ManualWifiIpDialog(
    onDismiss: () -> Unit,
    onConfirm: (host: String, port: Int, name: String?) -> Unit,
) {
    val hostState = rememberTextFieldState(initialText = "192.168.1.50")
    val portState = rememberTextFieldState(initialText = "631")
    val nameState = rememberTextFieldState(initialText = "")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Printer Wi-Fi (IPP)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    state = hostState,
                    label = { Text("Alamat IP Printer") },
                    placeholder = { Text("192.168.1.50") },
                    modifier = Modifier.fillMaxWidth().testTag("manual_wifi_host_input"),
                )
                OutlinedTextField(
                    state = portState,
                    label = { Text("Port IPP (bawaan 631)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    state = nameState,
                    label = { Text("Nama Printer (opsional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val host = hostState.text.toString().trim()
                    if (host.isNotEmpty()) {
                        val port = portState.text.toString().trim().toIntOrNull() ?: 631
                        val name = nameState.text.toString().trim().takeIf { it.isNotEmpty() }
                        onConfirm(host, port, name)
                    }
                },
                modifier = Modifier.testTag("manual_wifi_confirm_button"),
            ) {
                Text("Simpan & Pilih")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}

@Composable
private fun PrinterReportDiagnosticsDialog(
    diagnosticsText: String,
    onCopyDiagnostics: () -> Unit,
    onOpenGitHubReport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.BugReport, contentDescription = null) },
        title = { Text("Laporkan Printer Belum Terbaca") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Kirim data VID/PID dan nama printer Anda agar profil driver dapat ditambahkan ke katalog Mass Print.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = diagnosticsText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(10.dp),
                    )
                }
                OutlinedButton(
                    onClick = onCopyDiagnostics,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                        .testTag("copy_printer_diagnostics_button"),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Salin Diagnostik")
                }
                Button(
                    onClick = onOpenGitHubReport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                        .testTag("open_github_printer_report_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Buka Formulir GitHub")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        },
    )
}
