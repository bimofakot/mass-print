package com.massprint.massbim.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.massprint.massbim.core.workspace.AppSettingsState
import com.massprint.massbim.core.workspace.AppVersionInfo
import com.massprint.massbim.core.workspace.PaperSize
import com.massprint.massbim.core.workspace.PrintColorMode
import com.massprint.massbim.core.workspace.PrintQuality

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModalSheet(
    preferences: AppSettingsState,
    cacheSizeLabel: String,
    cachedDriverCount: Int = 0,
    hasPendingCrashReport: Boolean = false,
    onSelectDefaultPaper: (PaperSize) -> Unit = {},
    onSelectDefaultColor: (PrintColorMode) -> Unit = {},
    onSelectDefaultQuality: (PrintQuality) -> Unit = {},
    onToggleAutoSmartGuardF4: (Boolean) -> Unit = {},
    onToggleAutoKeepScreenOn: (Boolean) -> Unit = {},
    onToggleAutoDownloadDriverCdn: (Boolean) -> Unit = {},
    onTogglePreferSystemWifiPicker: (Boolean) -> Unit = {},
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleElderlyMode: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    onClearCache: () -> Unit,
    onOpenChangelog: () -> Unit = {},
    onOpenUpdatesInfo: () -> Unit = {},
    onOpenHelpDiagnostics: () -> Unit = {},
    onOpenBugReport: () -> Unit = {},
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

            // GROUP 1: CETAK BAWAAN
            SettingsGroupCard(
                title = "1. Cetak Bawaan",
                icon = Icons.Outlined.Print,
                tag = "settings_group_print_defaults",
            ) {
                Text(
                    text = "Kertas Bawaan",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val paperOptions = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    paperOptions.forEachIndexed { idx, paper ->
                        ToggleButton(
                            checked = preferences.defaultPaperSize == paper,
                            onCheckedChange = { onSelectDefaultPaper(paper) },
                            shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                paperOptions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight)
                                .semantics { role = Role.RadioButton }
                                .testTag("settings_default_paper_${paper.name}"),
                        ) {
                            Text(
                                text = if (paper == PaperSize.F4) "F4" else paper.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Text(
                    text = "Warna & Kualitas Bawaan",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    PrintColorMode.entries.forEachIndexed { idx, mode ->
                        ToggleButton(
                            checked = preferences.defaultColorMode == mode,
                            onCheckedChange = { onSelectDefaultColor(mode) },
                            shapes = if (idx == 0) {
                                ButtonGroupDefaults.connectedLeadingButtonShapes()
                            } else {
                                ButtonGroupDefaults.connectedTrailingButtonShapes()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight)
                                .semantics { role = Role.RadioButton }
                                .testTag("settings_default_color_${mode.name}"),
                        ) {
                            Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    PrintQuality.entries.forEachIndexed { idx, q ->
                        ToggleButton(
                            checked = preferences.defaultQuality == q,
                            onCheckedChange = { onSelectDefaultQuality(q) },
                            shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                PrintQuality.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight)
                                .semantics { role = Role.RadioButton }
                                .testTag("settings_default_quality_${q.name}"),
                        ) {
                            Text(
                                text = when (q) {
                                    PrintQuality.INK_SAVER -> "Hemat"
                                    PrintQuality.STANDARD -> "Standar"
                                    PrintQuality.SHARP_PHOTO -> "Tajam"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                SettingsSwitchRow(
                    title = "Smart Guard F4 Otomatis",
                    subtitle = "Peringatkan bila dokumen panjang F4 terbuka pada setting A4",
                    checked = preferences.autoSmartGuardF4,
                    onCheckedChange = onToggleAutoSmartGuardF4,
                    testTag = "settings_smart_guard_switch",
                )
                SettingsSwitchRow(
                    title = "Layar Tetap Menyala Saat Cetak",
                    subtitle = "Mencegah layar padam saat mengirim data atau jeda bolak-balik",
                    checked = preferences.autoKeepScreenOn,
                    onCheckedChange = onToggleAutoKeepScreenOn,
                    testTag = "settings_keep_screen_on_switch",
                )
            }

            // GROUP 2: PRINTER & DRIVER OFFLINE
            SettingsGroupCard(
                title = "2. Printer & Driver Offline",
                icon = Icons.Outlined.CloudDownload,
                tag = "settings_group_printer_driver",
            ) {
                Text(
                    text = if (preferences.simulationEnabled) {
                        "Mode Aktif: Simulasi (${preferences.selectedPrinter.displayName}) • $cachedDriverCount profil driver tersimpan offline"
                    } else {
                        "Mode Aktif: Printer Fisik / Sistem • $cachedDriverCount profil driver tersimpan offline"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingsSwitchRow(
                    title = "Unduh Driver Otomatis (GitHub CDN)",
                    subtitle = "Ambil profil terverifikasi SHA-256 (< 200 KB) saat printer baru dipilih",
                    checked = preferences.autoDownloadDriverCdn,
                    onCheckedChange = onToggleAutoDownloadDriverCdn,
                    testTag = "settings_auto_driver_cdn_switch",
                )
                SettingsSwitchRow(
                    title = "Prioritaskan Pemilih Wi-Fi Sistem",
                    subtitle = "Gunakan system picker Android tanpa izin lokasi tambahan bila didukung",
                    checked = preferences.preferSystemWifiPicker,
                    onCheckedChange = onTogglePreferSystemWifiPicker,
                    testTag = "settings_system_wifi_picker_switch",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                    OutlinedButton(
                        onClick = onClearCache,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("clear_cache_button"),
                    ) {
                        Text("Bersihkan Cache")
                    }
                }
            }

            // GROUP 3: TAMPILAN & AKSESIBILITAS
            SettingsGroupCard(
                title = "3. Tampilan & Aksesibilitas",
                icon = Icons.Outlined.Palette,
                tag = "settings_group_appearance",
            ) {
                Text(
                    text = "Tampilan Tema",
                    style = MaterialTheme.typography.labelLarge,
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                            .padding(12.dp)
                            .testTag("settings_elderly_mode_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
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

                if (reduceMotion) {
                    Text(
                        text = "Animasi Dikurangi (Mengikuti pengaturan aksesibilitas sistem)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            // GROUP 4: PEMBARUAN & CATATAN VERSI
            SettingsGroupCard(
                title = "4. Pembaruan & Catatan Versi",
                icon = Icons.Outlined.SystemUpdate,
                tag = "settings_group_updates",
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mass Print • v${AppVersionInfo.CURRENT_VERSION_NAME} (Kode ${AppVersionInfo.CURRENT_VERSION_CODE})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Rilis Tahap 6: Pengaturan 5 Kelompok, Panduan OEM, Apa yang Baru & Lapor Masalah",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                SettingsSwitchRow(
                    title = "Sapa Otomatis Saat Versi Naik",
                    subtitle = "Tampilkan ringkasan Apa yang Baru 1× setiap kali pembaruan dipasang",
                    checked = preferences.autoCheckUpdatesOnStart,
                    onCheckedChange = onToggleAutoCheckUpdates,
                    testTag = "settings_auto_check_updates_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenChangelog()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("settings_open_changelog_button"),
                    ) {
                        Icon(Icons.Filled.NewReleases, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Apa yang Baru")
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenUpdatesInfo()
                        },
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("settings_open_updates_dialog_button"),
                    ) {
                        Text("Ringkasan")
                    }
                }
            }

            // GROUP 5: BANTUAN, DIAGNOSTIK & LAPORAN MASALAH
            SettingsGroupCard(
                title = "5. Bantuan, Diagnostik & Laporan",
                icon = Icons.Outlined.SupportAgent,
                tag = "settings_group_help_report",
            ) {
                if (hasPendingCrashReport) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Tersedia log crash terakhir yang siap dilampirkan saat Anda melaporkan masalah.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onOpenHelpDiagnostics()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("settings_open_help_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Bantuan 3 Langkah, Pintasan OEM & Diagnostik")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenBugReport()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("settings_open_bug_report_button"),
                ) {
                    Icon(Icons.Filled.BugReport, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Laporkan Masalah ke Massbim Dev")
                }
            }

            HorizontalDivider()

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
private fun SettingsGroupCard(
    title: String,
    icon: ImageVector,
    tag: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val accessibility = LocalAccessibilityConfig.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = accessibility.minButtonHeight)
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
fun UpdatesInfoDialog(
    onOpenChangelog: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pembaruan Mass Print v${AppVersionInfo.CURRENT_VERSION_NAME}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Apa yang Baru di Rilis Tahap 6:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "• Pengaturan 5 Kelompok persisten di filesDir/settings.json (Cetak Bawaan, Driver, Tampilan, Pembaruan, Bantuan)\n" +
                        "• OemQuirkManager: pintasan OTG OPPO/Vivo/Realme, panduan baterai HyperOS/MIUI Xiaomi, & info jeda USB Samsung\n" +
                        "• In-App Changelog (Apa yang Baru) dengan gradien Cobalt→Teal & lencana kategori berwarna\n" +
                        "• Lapor Masalah ke report.massbim.my.id (minimal 10 kata, jeda 60 detik, maks 3 foto <= 500 KB, email fallback) + Crash Recovery",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpenChangelog()
                },
            ) {
                Text("Buka Apa yang Baru")
            }
        },
    )
}
