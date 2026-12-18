package com.massbim.massprint.ui.scan

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Scanner
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import com.massbim.massprint.scanner.ScanUiState
import com.massbim.massprint.scanner.escl.DiscoveredEsclScanner
import com.massbim.massprint.scanner.escl.EsclColorMode
import com.massbim.massprint.scanner.escl.EsclInputSource
import com.massbim.massprint.scanner.escl.EsclTransportType

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HardwareScannerStage(
    uiState: ScanUiState,
    onScanWifi: (preferSystemPicker: Boolean) -> Unit,
    onRefreshUsb: () -> Unit,
    onRequestUsbPermission: (DiscoveredEsclScanner) -> Unit,
    onAddManualWifi: (host: String, port: Int, name: String?) -> Unit,
    onSelectScanner: (String) -> Unit,
    onRefreshCapabilities: () -> Unit,
    onSelectInputSource: (EsclInputSource) -> Unit,
    onSelectColorMode: (EsclColorMode) -> Unit,
    onSelectResolution: (Int) -> Unit,
    onSelectPaperSize: (PaperSize) -> Unit,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onOpenReview: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accessibility = LocalAccessibilityConfig.current
    var showManualIpDialog by remember { mutableStateOf(false) }

    val wifiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants.values.all { it }
        if (granted) {
            onScanWifi(false)
        } else {
            onShowMessage("Izin jaringan lokal diperlukan untuk mencari scanner Wi-Fi otomatis. Anda tetap bisa memakai Input IP Manual.")
        }
    }

    val discovery = uiState.hardwareDiscovery
    val selectedScanner = discovery.selectedScanner
    val caps = selectedScanner?.capabilities
    val availableSources = caps?.availableInputSources()
        ?: listOf(EsclInputSource.PLATEN, EsclInputSource.ADF_SIMPLEX)
    val availableColors = caps?.supportedColorModes ?: EsclColorMode.entries
    val availableDpis = (caps?.supportedResolutionsDpi?.filter { it in 100..600 }
        ?.takeIf { it.isNotEmpty() } ?: listOf(150, 200, 300)).take(5)
    val paperOptions = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .testTag("escl_hardware_scroll"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Discovery Hero Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Scanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Scanner Hardware (eSCL / AirScan)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Pindai langsung dari scanner kaca datar atau ADF lintas merek via Wi-Fi maupun kabel USB OTG.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= 35) {
                                        onScanWifi(true)
                                    } else if (JustInTimePermissionHelper.hasWifiDirectDiscoveryPermissions(context)) {
                                        onScanWifi(false)
                                    } else {
                                        val reqs = JustInTimePermissionHelper.requiredWifiDirectDiscoveryPermissions()
                                        if (reqs.isEmpty()) {
                                            onScanWifi(false)
                                        } else {
                                            wifiPermissionLauncher.launch(reqs)
                                        }
                                    }
                                },
                                enabled = !discovery.isScanningWifi && !uiState.isHardwareScanning,
                                modifier = Modifier
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("escl_scan_wifi_button"),
                            ) {
                                Icon(Icons.Filled.WifiFind, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(if (discovery.isScanningWifi) "Mencari Wi-Fi..." else "Cari Scanner Wi-Fi")
                            }

                            OutlinedButton(
                                onClick = onRefreshUsb,
                                enabled = !uiState.isHardwareScanning,
                                modifier = Modifier
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("escl_refresh_usb_button"),
                            ) {
                                Icon(Icons.Filled.Usb, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Cek USB OTG")
                            }

                            OutlinedButton(
                                onClick = { showManualIpDialog = true },
                                enabled = !uiState.isHardwareScanning,
                                modifier = Modifier
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("escl_manual_ip_button"),
                            ) {
                                Icon(Icons.Filled.AddLink, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Input IP")
                            }
                        }

                        if (!discovery.statusMessage.isNullOrBlank()) {
                            Text(
                                text = discovery.statusMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // 2. Discovered Scanners List
            item {
                if (discovery.scanners.isEmpty()) {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Belum ada scanner terhubung",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Pastikan printer/scanner mendukung AirScan (eSCL) di Wi-Fi yang sama, atau colokkan kabel USB OTG dengan antarmuka IPP-over-USB.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Perangkat Scanner Tersedia (${discovery.scanners.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        discovery.scanners.forEach { scanner ->
                            val isSelected = scanner.id == selectedScanner?.id
                            ScannerDeviceCard(
                                scanner = scanner,
                                isSelected = isSelected,
                                onSelect = { onSelectScanner(scanner.id) },
                                onRequestUsbPermission = { onRequestUsbPermission(scanner) },
                            )
                        }
                    }
                }
            }

            // 3. Scanner Settings & Capabilities Card
            if (selectedScanner != null && !selectedScanner.needsPermission) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Pengaturan Pemindaian",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = if (caps != null) {
                                            "Kemampuan dari ${caps.makeAndModel}"
                                        } else if (discovery.isLoadingCapabilities) {
                                            "Membaca kemampuan scanner..."
                                        } else {
                                            "Standar eSCL (ketuk segarkan untuk membaca fitur perangkat)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = onRefreshCapabilities,
                                    enabled = !discovery.isLoadingCapabilities && !uiState.isHardwareScanning,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Muat ulang kemampuan scanner",
                                    )
                                }
                            }

                            Text(
                                text = "Sumber Dokumen",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                availableSources.forEach { src ->
                                    FilterChip(
                                        selected = uiState.hardwareSettings.inputSource == src,
                                        onClick = { onSelectInputSource(src) },
                                        enabled = !uiState.isHardwareScanning,
                                        label = { Text(src.label) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("escl_source_${src.name.lowercase()}"),
                                    )
                                }
                            }

                            Text(
                                text = "Mode Warna & Resolusi",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                availableColors.forEach { mode ->
                                    FilterChip(
                                        selected = uiState.hardwareSettings.colorMode == mode,
                                        onClick = { onSelectColorMode(mode) },
                                        enabled = !uiState.isHardwareScanning,
                                        label = { Text(mode.label) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                                availableDpis.forEach { dpi ->
                                    FilterChip(
                                        selected = uiState.hardwareSettings.resolutionDpi == dpi,
                                        onClick = { onSelectResolution(dpi) },
                                        enabled = !uiState.isHardwareScanning,
                                        label = {
                                            Text(
                                                text = "$dpi DPI",
                                                fontFamily = JetBrainsMonoFontFamily,
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }

                            Text(
                                text = "Ukuran Kertas Target",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                paperOptions.forEach { paper ->
                                    FilterChip(
                                        selected = uiState.targetPaperSize == paper,
                                        onClick = { onSelectPaperSize(paper) },
                                        enabled = !uiState.isHardwareScanning,
                                        label = { Text(paper.displayName) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Live Progress or Start Scan CTA
            item {
                if (uiState.isHardwareScanning) {
                    val progress = uiState.hardwareProgress
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LoadingIndicator(modifier = Modifier.size(32.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = progress?.message ?: "Memindai dokumen...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${progress?.pagesCollected ?: 0} halaman diterima",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                            OutlinedButton(
                                onClick = onCancelScan,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("escl_cancel_scan_button"),
                            ) {
                                Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Batalkan Pemindaian")
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStartScan,
                            enabled = selectedScanner != null && !selectedScanner.needsPermission,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("escl_start_scan_button"),
                        ) {
                            Icon(Icons.Filled.DocumentScanner, contentDescription = null)
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(
                                if (uiState.hardwareSettings.inputSource == EsclInputSource.PLATEN) {
                                    "Pindai Kaca Datar Sekarang"
                                } else {
                                    "Pindai Multi-Halaman (${uiState.hardwareSettings.inputSource.label})"
                                },
                            )
                        }

                        if (uiState.scannedPages.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = onOpenReview,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("escl_open_review_button"),
                            ) {
                                Text("Lihat & Cetak ${uiState.scannedPages.size} Halaman Hasil Scan →")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManualIpDialog) {
        ManualEsclIpDialog(
            onDismiss = { showManualIpDialog = false },
            onConfirm = { host, port, name ->
                showManualIpDialog = false
                onAddManualWifi(host, port, name)
            },
        )
    }
}

@Composable
private fun ScannerDeviceCard(
    scanner: DiscoveredEsclScanner,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onRequestUsbPermission: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Card(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("escl_scanner_card_${scanner.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (scanner.transport == EsclTransportType.USB_IPP_OVER_USB) {
                    Icons.Filled.Usb
                } else {
                    Icons.Filled.WifiFind
                },
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = scanner.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = scanner.capabilitiesSummary.ifBlank { scanner.transport.label },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (scanner.needsPermission) {
                FilledTonalButton(
                    onClick = onRequestUsbPermission,
                    modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                ) {
                    Text("Izinkan")
                }
            } else if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Scanner dipilih",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ManualEsclIpDialog(
    onDismiss: () -> Unit,
    onConfirm: (host: String, port: Int, name: String?) -> Unit,
) {
    var hostInput by remember { mutableStateOf("") }
    var portInput by remember { mutableStateOf("80") }
    var nameInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Scanner Wi-Fi eSCL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Masukkan alamat IP printer/scanner pada jaringan Wi-Fi yang sama (port standar AirScan biasanya 80 atau 8080).",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = { Text("Alamat IP (mis. 192.168.1.50)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("escl_manual_ip_input"),
                )
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { portInput = it.filter(Char::isDigit) },
                    label = { Text("Port HTTP eSCL (default 80)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Nama Scanner (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val port = portInput.toIntOrNull()?.coerceIn(1, 65535) ?: 80
                    onConfirm(hostInput.trim(), port, nameInput.trim().ifBlank { null })
                },
                enabled = hostInput.isNotBlank(),
                modifier = Modifier.testTag("escl_manual_ip_confirm"),
            ) {
                Text("Hubungkan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}
