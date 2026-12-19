package com.massbim.massprint.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.DemoDocuments
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.printer.model.DiscoveredPrinter

@Composable
internal fun UniversalPrinterConnectionCard(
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
internal fun DocumentSourceSheetContent(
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
internal fun PhotoSourceSheetContent(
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
internal fun WebUrlInputDialog(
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
