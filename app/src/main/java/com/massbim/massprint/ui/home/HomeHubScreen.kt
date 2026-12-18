package com.massbim.massprint.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PrintDisabled
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.components.WarmEmptyResumeIllustration
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.DemoDocuments
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.MassPrintUiState
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.printer.model.DiscoveredPrinter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeHubScreen(
    uiState: MassPrintUiState,
    scrollState: androidx.compose.foundation.ScrollState,
    onOpenPrinterPicker: () -> Unit,
    onDisconnectHardwarePrinter: () -> Unit,
    onOpenConnectionGuide: () -> Unit,
    onOpenDemoDocument: (PrintDocument) -> Unit,
    onOpenDeviceUri: (Uri, DocumentSourceType) -> Unit,
    onOpenWebUrl: (String, Boolean) -> Unit,
    onResumeLastDocument: () -> Unit,
    batchQueueCount: Int = 0,
    onOpenBatchQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    val haptic = LocalHapticFeedback.current

    var showDocumentPickerSheet by remember { mutableStateOf(false) }
    var showPhotoPickerSheet by remember { mutableStateOf(false) }
    var showWebUrlDialog by remember { mutableStateOf(false) }

    // Zero-permission Photo Picker & Storage Access Framework launchers
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onOpenDeviceUri(uri, DocumentSourceType.PHOTO)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onOpenDeviceUri(uri, DocumentSourceType.DOCUMENT)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UniversalPrinterConnectionCard(
                selectedHardwarePrinter = uiState.selectedHardwarePrinter,
                usbFoundCount = uiState.hardwareDiscovery.usbPrinters.size,
                bluetoothFoundCount = uiState.hardwareDiscovery.bluetoothPrinters.size,
                wifiFoundCount = uiState.hardwareDiscovery.wifiPrinters.size,
                onOpenHardwarePicker = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenPrinterPicker()
                },
                onDisconnectPrinter = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDisconnectHardwarePrinter()
                },
                onOpenConnectionGuide = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenConnectionGuide()
                },
            )

            Text(
                text = "Mulai Cetak Cepat",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ThumbActionCard(
                    title = "Cetak Dokumen",
                    subtitle = "PDF, Word (.docx), Excel (.xlsx), atau Surat F4/A4",
                    badgeText = "PDF • DOCX • XLSX",
                    icon = Icons.Filled.Description,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_print_document_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showDocumentPickerSheet = true
                    },
                )

                ThumbActionCard(
                    title = "Cetak Foto",
                    subtitle = "Pilih foto galeri atau foto demo 4×6 tajam",
                    badgeText = "Photo Picker",
                    icon = Icons.Filled.PhotoLibrary,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_print_photo_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showPhotoPickerSheet = true
                    },
                )

                ThumbActionCard(
                    title = "Cetak Halaman Web",
                    subtitle = "Tempel tautan artikel atau tiket untuk dirapikan",
                    badgeText = "Tanpa Iklan",
                    icon = Icons.Filled.Language,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_print_web_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showWebUrlDialog = true
                    },
                )

                ThumbActionCard(
                    title = "Cetak Massal (Antrean)",
                    subtitle = "Gabung beberapa PDF, foto, dan resi lalu cetak berurutan",
                    badgeText = if (batchQueueCount > 0) "$batchQueueCount antre" else "Multi-File",
                    icon = Icons.Filled.Queue,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_batch_print_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenBatchQueue()
                    },
                )
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = "Lanjutkan Terakhir",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            ResumeLastSection(
                document = uiState.lastResumeDocument,
                onResume = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onResumeLastDocument()
                },
            )

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDocumentPickerSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showDocumentPickerSheet = false },
            sheetState = sheetState,
        ) {
            DocumentSourceSheetContent(
                onPickDeviceFile = {
                    showDocumentPickerSheet = false
                    documentPickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/msword",
                            "application/vnd.ms-excel",
                        ),
                    )
                },
                onPickDemo = { demo ->
                    showDocumentPickerSheet = false
                    onOpenDemoDocument(demo)
                },
                onClose = { showDocumentPickerSheet = false },
            )
        }
    }

    if (showPhotoPickerSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showPhotoPickerSheet = false },
            sheetState = sheetState,
        ) {
            PhotoSourceSheetContent(
                onPickFromGallery = {
                    showPhotoPickerSheet = false
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onPickDemoPhoto = {
                    showPhotoPickerSheet = false
                    onOpenDemoDocument(DemoDocuments.foto4x6)
                },
                onClose = { showPhotoPickerSheet = false },
            )
        }
    }

    if (showWebUrlDialog) {
        WebUrlInputDialog(
            onDismiss = { showWebUrlDialog = false },
            onConfirmUrl = { url, cleanReaderMode ->
                showWebUrlDialog = false
                onOpenWebUrl(url, cleanReaderMode)
            },
        )
    }
}

@Composable
private fun UniversalPrinterConnectionCard(
    selectedHardwarePrinter: DiscoveredPrinter?,
    usbFoundCount: Int,
    bluetoothFoundCount: Int,
    wifiFoundCount: Int,
    onOpenHardwarePicker: () -> Unit,
    onDisconnectPrinter: () -> Unit,
    onOpenConnectionGuide: () -> Unit,
) {
    val isConnected = selectedHardwarePrinter != null
    val accessibility = LocalAccessibilityConfig.current
    val containerColor = if (isConnected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val accentColor = if (isConnected) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val contentColor = if (isConnected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("universal_printer_connection_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentColor.copy(alpha = 0.16f),
                    ) {
                        Icon(
                            imageVector = if (isConnected) {
                                Icons.Filled.Print
                            } else {
                                Icons.Outlined.PrintDisabled
                            },
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedHardwarePrinter?.displayName ?: "Siap Mencetak — Hubungkan Printer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                        )
                        Text(
                            text = selectedHardwarePrinter?.let { printer ->
                                val driverNote = printer.driverSourceLabel?.let { " • $it" }.orEmpty()
                                "${printer.capabilitiesSummary}$driverNote"
                            } ?: "Pratinjau kertas & filter tetap aktif kapan saja. Sambungkan USB OTG, Bluetooth, atau Wi-Fi saat siap mencetak.",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            if (selectedHardwarePrinter == null) {
                // 3 Quick Connection Status Chips (USB OTG, Bluetooth, Wi-Fi)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ConnectionStatusChip(
                        icon = Icons.Filled.Usb,
                        label = if (usbFoundCount > 0) "USB OTG ($usbFoundCount Terdeteksi)" else "USB OTG",
                        highlighted = usbFoundCount > 0,
                        testTag = "home_chip_usb_status",
                        onClick = onOpenHardwarePicker,
                    )
                    ConnectionStatusChip(
                        icon = Icons.Filled.Bluetooth,
                        label = if (bluetoothFoundCount > 0) "Bluetooth ($bluetoothFoundCount)" else "Bluetooth",
                        highlighted = bluetoothFoundCount > 0,
                        testTag = "home_chip_bluetooth_status",
                        onClick = onOpenHardwarePicker,
                    )
                    ConnectionStatusChip(
                        icon = Icons.Filled.Wifi,
                        label = if (wifiFoundCount > 0) "Wi-Fi ($wifiFoundCount)" else "Wi-Fi IPP",
                        highlighted = wifiFoundCount > 0,
                        testTag = "home_chip_wifi_status",
                        onClick = onOpenHardwarePicker,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onOpenHardwarePicker,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                            .testTag("open_hardware_printer_picker_button"),
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(
                            text = "Cari & Hubungkan Printer",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenConnectionGuide,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                            .testTag("home_connection_guide_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Panduan")
                    }
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    ) {
                        Text(
                            text = "${selectedHardwarePrinter.transport.label} • ${selectedHardwarePrinter.protocolFamily.label}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    if (selectedHardwarePrinter.needsPermission) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = "Perlu Izin USB",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onOpenHardwarePicker,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                            .testTag("open_hardware_printer_picker_button"),
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Ganti Printer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onDisconnectPrinter,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                            .testTag("disconnect_printer_button"),
                    ) {
                        Icon(Icons.Filled.LinkOff, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Putuskan")
                    }
                }

                TextButton(
                    onClick = onOpenConnectionGuide,
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                        .testTag("home_connection_guide_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Panduan Sambung Printer")
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ThumbActionCard(
    title: String,
    subtitle: String,
    badgeText: String,
    icon: ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    minHeight: androidx.compose.ui.unit.Dp,
    testTag: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = contentColor.copy(alpha = 0.12f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(12.dp)
                        .size(28.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = contentColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.85f),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun ResumeLastSection(
    document: PrintDocument?,
    onResume: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    if (document == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WarmEmptyResumeIllustration(
                    modifier = Modifier.size(84.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Meja Kerja Masih Bersih",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Dokumen atau foto terakhir yang Anda buka akan tampil di sini agar mudah dilanjutkan kapan saja.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_resume_card"),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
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
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Icon(
                            imageVector = when (document.sourceType) {
                                DocumentSourceType.DOCUMENT -> Icons.Filled.Description
                                DocumentSourceType.PHOTO -> Icons.Filled.PhotoLibrary
                                DocumentSourceType.WEB -> Icons.Filled.Language
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = document.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${document.sourceLabel} • ${document.pageCount} halaman",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("home_resume_button"),
                ) {
                    Text("Lanjut ke Pratinjau")
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentSourceSheetContent(
    onPickDeviceFile: () -> Unit,
    onPickDemo: (PrintDocument) -> Unit,
    onClose: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Pilih Sumber Dokumen",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Button(
            onClick = onPickDeviceFile,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = accessibility.minButtonHeight)
                .testTag("pick_device_document_button"),
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Pilih Berkas Asli dari Perangkat")
        }

        Text(
            text = "Atau Uji Cepat dengan Dokumen Demo:",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        listOf(
            DemoDocuments.suratDinasF4,
            DemoDocuments.invoiceA4,
            DemoDocuments.strukThermal58,
        ).forEach { demo ->
            Card(
                onClick = { onPickDemo(demo) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("demo_doc_${demo.id}"),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (demo.id == DemoDocuments.strukThermal58.id) {
                            Icons.AutoMirrored.Filled.ReceiptLong
                        } else {
                            Icons.Filled.Description
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = demo.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = demo.sourceLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                    )
                }
            }
        }

        TextButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text("Tutup")
        }
    }
}

@Composable
private fun PhotoSourceSheetContent(
    onPickFromGallery: () -> Unit,
    onPickDemoPhoto: () -> Unit,
    onClose: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Pilih Sumber Foto",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Button(
            onClick = onPickFromGallery,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = accessibility.minButtonHeight)
                .testTag("pick_device_photo_button"),
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Pilih Foto dari Galeri (Photo Picker)")
        }
        OutlinedButton(
            onClick = onPickDemoPhoto,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = accessibility.minButtonHeight)
                .testTag("pick_demo_photo_button"),
        ) {
            Text("Gunakan Foto Demo Studio (4×6 / A6)")
        }
        TextButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text("Tutup")
        }
    }
}

@Composable
private fun WebUrlInputDialog(
    onDismiss: () -> Unit,
    onConfirmUrl: (String, Boolean) -> Unit,
) {
    val urlState = rememberTextFieldState(initialText = "https://id.wikipedia.org/wiki/Kertas_F4")
    var cleanReaderMode by remember { mutableStateOf(true) }
    val isValidUrl by remember {
        computedStateOf {
            urlState.text.toString().trim().length >= 4
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Language, contentDescription = null) },
        title = { Text("Cetak Halaman Web") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Masukkan alamat situs yang ingin dikonversi menjadi dokumen siap cetak.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    state = urlState,
                    label = { Text("Alamat URL") },
                    placeholder = { Text("https://contoh.id/artikel") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_url_input"),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AssistChip(
                        onClick = { urlState.setTextAndPlaceCursorAtEnd("https://id.wikipedia.org/wiki/Kertas_F4") },
                        label = { Text("Wikipedia F4") },
                    )
                    AssistChip(
                        onClick = { urlState.setTextAndPlaceCursorAtEnd("https://example.com") },
                        label = { Text("Contoh Web") },
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { cleanReaderMode = !cleanReaderMode }
                        .testTag("web_clean_reader_toggle"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mode Baca Bersih",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (cleanReaderMode) {
                                    "Singkirkan iklan, popup, dan menu navigasi"
                                } else {
                                    "Cetak tampilan halaman web penuh"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = cleanReaderMode,
                            onCheckedChange = { cleanReaderMode = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmUrl(urlState.text.toString(), cleanReaderMode) },
                enabled = isValidUrl,
                modifier = Modifier.testTag("web_url_confirm_button"),
            ) {
                Text("Konversi & Pratinjau")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}
