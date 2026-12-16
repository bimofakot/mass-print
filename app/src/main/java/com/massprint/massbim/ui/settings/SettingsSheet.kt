package com.massprint.massbim.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massprint.massbim.core.ui.theme.LocalAccessibilityConfig
import com.massprint.massbim.core.ui.theme.LocalReduceMotion
import com.massprint.massbim.core.ui.theme.ThemeMode
import com.massprint.massbim.core.workspace.AppPreferencesState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModalSheet(
    preferences: AppPreferencesState,
    cacheSizeLabel: String,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleElderlyMode: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    val reduceMotion = LocalReduceMotion.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Pengaturan Mass Print",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            // Theme mode selection
            Text(
                text = "Tampilan Tema",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val modes = ThemeMode.entries
                modes.forEachIndexed { index, mode ->
                    ToggleButton(
                        checked = preferences.themeMode == mode,
                        onCheckedChange = { onSelectThemeMode(mode) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .semantics { role = Role.RadioButton }
                            .testTag("settings_theme_${mode.name}"),
                    ) {
                        Text(
                            text = when (mode) {
                                ThemeMode.SYSTEM -> "Sistem"
                                ThemeMode.LIGHT -> "Terang"
                                ThemeMode.DARK -> "Gelap"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Dynamic Color toggle
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .clickable { onToggleDynamicColor(!preferences.dynamicColor) }
                        .testTag("settings_dynamic_color_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ColorLens,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Warna Dinamis (Wallpaper)",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Nonaktif secara bawaan agar biru-teal khas tetap tampil",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = preferences.dynamicColor,
                        onCheckedChange = onToggleDynamicColor,
                    )
                }
            }

            // Elderly Mode toggle (1.22x text scale + 64dp buttons)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .clickable { onToggleElderlyMode(!preferences.elderlyMode) }
                        .padding(14.dp)
                        .testTag("settings_elderly_mode_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccessibilityNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Mode Tombol & Teks Besar (Lansia)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Perbesar teks 1,22× dan tinggi tombol minimal 64 dp",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = preferences.elderlyMode,
                        onCheckedChange = onToggleElderlyMode,
                    )
                }
            }

            HorizontalDivider()

            // Workspace Cache Status + Manual Clear Button
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                    ) {
                        Text(
                            text = "Ruang Kerja Cache (active_job)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Terpakai: $cacheSizeLabel • Dibersihkan otomatis saat mulai & selesai cetak",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = onClearCache,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("clear_cache_button"),
                    ) {
                        Text("Bersihkan Cache")
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Column {
                        Text(
                            text = "Mass Print • v0.4.0",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (reduceMotion) {
                                "Animasi Dikurangi (Mengikuti pengaturan aksesibilitas sistem)"
                            } else {
                                "Mesin Cetak Hardware Universal • USB, Bluetooth & Wi-Fi IPP"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight),
            ) {
                Text("Selesai")
            }
        }
    }
}

@Composable
fun UpdatesInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pembaruan Mass Print v0.4.0") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Mesin Cetak Hardware Universal kini aktif:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "• USB OTG Class 7 (IEEE-1284, klaim eksklusif antarmuka printer, IPP-over-USB, jeda stabilisasi 150 ms Samsung)\n" +
                        "• 5 Jalur Protokol Pure Kotlin: IPP PWG Raster/PDF, Epson ESC/P2 & ESC/P-R, Canon IVEC, HP PCL, Brother & SPL\n" +
                        "• Bluetooth Dual Stack (Classic SPP & BLE GATT) dengan Floyd-Steinberg 1-bit Dithering (ESC/POS 58/80mm & TSPL)\n" +
                        "• Wi-Fi IPP lewat NsdManager System Picker & input IP manual dengan izin Just-in-Time tanpa pop-up startup\n" +
                        "• Layanan cetak latar depan (connectedDevice), pemantauan status kertas/penutup, serta deteksi ramah printer GDI tertutup",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Mengerti")
            }
        },
    )
}
