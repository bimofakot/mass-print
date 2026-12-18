package com.massbim.massprint.ui.help

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.printer.oem.OemQuirkManager
import com.massbim.massprint.printer.oem.OemShortcutAction
import com.massbim.massprint.printer.transport.HardwareDiscoveryState

@Composable
fun HelpAndDiagnosticsScreen(
    discoveryState: HardwareDiscoveryState,
    cachedDriverCount: Int,
    cacheSizeLabel: String,
    hasCrashReport: Boolean,
    onShowMessage: (String) -> Unit,
    onOpenBugReport: () -> Unit,
) {
    val context = LocalContext.current
    val accessibility = LocalAccessibilityConfig.current
    val oemProfile = remember { OemQuirkManager.inspectDevice() }
    val diagnosticsText = remember(discoveryState, cachedDriverCount, cacheSizeLabel, hasCrashReport) {
        OemQuirkManager.buildFullDiagnosticsReport(
            usbPrinters = discoveryState.usbPrinters,
            bluetoothPrinters = discoveryState.bluetoothPrinters,
            wifiPrinters = discoveryState.wifiPrinters,
            cachedDriverCount = cachedDriverCount,
            workspaceCacheLabel = cacheSizeLabel,
            hasCrashReport = hasCrashReport,
            versionName = AppVersionInfo.resolveVersionName(context),
            versionCode = AppVersionInfo.resolveVersionCode(context),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Panduan Cepat 3 Langkah",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Ikuti tiga langkah sederhana ini agar hasil cetak dari HP rapi dan bebas kendala.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HelpStepCard(
                stepNumber = 1,
                title = "Sambungkan Printer (USB OTG, Bluetooth, atau Wi-Fi)",
                description = "Colokkan kabel USB printer lewat adaptor OTG, pasangkan Bluetooth struk 58/80mm, atau pilih printer Wi-Fi IPP di kartu Printer Beranda.",
                illustration = { StepConnectPrinterIllustration(Modifier.size(84.dp)) },
            )

            HelpStepCard(
                stepNumber = 2,
                title = "Periksa Kertas & Smart Guard F4",
                description = "Saat membuka surat resmi berasio panjang, Smart Guard F4 akan memberi tanda otomatis supaya bagian tanda tangan bawah tidak terpotong.",
                illustration = { StepPaperGuardIllustration(Modifier.size(84.dp)) },
            )

            HelpStepCard(
                stepNumber = 3,
                title = "Cetak Uji 1 Halaman & Pantau 3 Tahap",
                description = "Gunakan Coba Halaman 1 Dulu bila perlu, lalu pantau proses Menyiapkan Halaman → Mengirim ke Printer → Selesai Tercetak.",
                illustration = { StepStreamProgressIllustration(Modifier.size(84.dp)) },
            )

            // OEM Quirk Manager Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("oem_quirk_card"),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BuildCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = oemProfile.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondary,
                        ) {
                            Text(
                                text = oemProfile.badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Text(
                        text = "${oemProfile.manufacturerDisplay} • ${oemProfile.summary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        oemProfile.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        oemProfile.primaryActionLabel?.let { label ->
                            FilledTonalButton(
                                onClick = {
                                    val launched = OemQuirkManager.launchShortcut(context, oemProfile.primaryAction)
                                    if (!launched) {
                                        onShowMessage("Buka menu Pengaturan HP Anda secara manual untuk mengatur opsi ini.")
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                                    .testTag("oem_primary_shortcut_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(label)
                            }
                        }
                        if (oemProfile.secondaryAction != OemShortcutAction.NONE &&
                            oemProfile.secondaryActionLabel != null
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val launched = OemQuirkManager.launchShortcut(context, oemProfile.secondaryAction)
                                    if (!launched) {
                                        onShowMessage("Tidak dapat membuka halaman pengaturan aplikasi.")
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                                    .testTag("oem_secondary_shortcut_button"),
                            ) {
                                Text(oemProfile.secondaryActionLabel)
                            }
                        }
                    }
                }
            }

            // Technical Diagnostics Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Diagnostik Teknis Perangkat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = diagnosticsText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .padding(12.dp)
                                .testTag("technical_diagnostics_text"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Diagnostik Mass Print", diagnosticsText))
                                onShowMessage("Diagnostik teknis disalin ke papan klip.")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                                .testTag("copy_full_diagnostics_button"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null)
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Salin Diagnostik")
                        }
                        Button(
                            onClick = onOpenBugReport,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                                .testTag("help_open_bug_report_button"),
                        ) {
                            Icon(Icons.Filled.BugReport, contentDescription = null)
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Laporkan Masalah")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HelpStepCard(
    stepNumber: Int,
    title: String,
    description: String,
    illustration: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("help_step_card_$stepNumber"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ) {
                illustration()
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Langkah $stepNumber",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StepConnectPrinterIllustration(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surfaceInk = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Phone silhouette
        drawRoundRect(
            color = primary,
            topLeft = Offset(w * 0.12f, h * 0.22f),
            size = Size(w * 0.26f, h * 0.56f),
            cornerRadius = CornerRadius(10f, 10f),
            style = Stroke(width = 4f),
        )
        // Printer silhouette
        drawRoundRect(
            color = surfaceInk.copy(alpha = 0.78f),
            topLeft = Offset(w * 0.54f, h * 0.34f),
            size = Size(w * 0.34f, h * 0.36f),
            cornerRadius = CornerRadius(10f, 10f),
            style = Stroke(width = 4f),
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.61f, h * 0.22f),
            size = Size(w * 0.20f, h * 0.14f),
            cornerRadius = CornerRadius(4f, 4f),
        )
        // Connection curve
        val path = Path().apply {
            moveTo(w * 0.38f, h * 0.52f)
            cubicTo(w * 0.44f, h * 0.32f, w * 0.49f, h * 0.72f, w * 0.54f, h * 0.52f)
        }
        drawPath(path, color = secondary, style = Stroke(width = 5f, cap = StrokeCap.Round))
        drawCircle(color = secondary, radius = 6f, center = Offset(w * 0.78f, h * 0.46f))
    }
}

@Composable
private fun StepPaperGuardIllustration(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // F4 tall sheet
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.24f, h * 0.14f),
            size = Size(w * 0.44f, h * 0.72f),
            cornerRadius = CornerRadius(10f, 10f),
        )
        drawRoundRect(
            color = primary,
            topLeft = Offset(w * 0.24f, h * 0.14f),
            size = Size(w * 0.44f, h * 0.72f),
            cornerRadius = CornerRadius(10f, 10f),
            style = Stroke(width = 4f),
        )
        // Content lines
        drawLine(primary, Offset(w * 0.32f, h * 0.28f), Offset(w * 0.60f, h * 0.28f), strokeWidth = 5f, cap = StrokeCap.Round)
        drawLine(primary.copy(alpha = 0.55f), Offset(w * 0.32f, h * 0.40f), Offset(w * 0.58f, h * 0.40f), strokeWidth = 4f, cap = StrokeCap.Round)
        // Bottom signature safety highlight (Amber)
        drawRoundRect(
            color = tertiary.copy(alpha = 0.28f),
            topLeft = Offset(w * 0.29f, h * 0.66f),
            size = Size(w * 0.34f, h * 0.14f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        // Teal check badge
        drawCircle(color = secondary, radius = w * 0.14f, center = Offset(w * 0.73f, h * 0.25f))
        drawLine(Color.White, Offset(w * 0.67f, h * 0.25f), Offset(w * 0.72f, h * 0.30f), strokeWidth = 4.5f, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.72f, h * 0.30f), Offset(w * 0.80f, h * 0.20f), strokeWidth = 4.5f, cap = StrokeCap.Round)
    }
}

@Composable
private fun StepStreamProgressIllustration(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // 3 stacked horizontal 256px render strips
        val stripHeights = listOf(0.24f, 0.42f, 0.60f)
        val stripColors = listOf(primary, secondary, tertiary)
        stripHeights.forEachIndexed { idx, yFrac ->
            drawRoundRect(
                color = stripColors[idx].copy(alpha = 0.85f),
                topLeft = Offset(w * 0.18f, h * yFrac),
                size = Size(w * (0.64f - idx * 0.08f), h * 0.11f),
                cornerRadius = CornerRadius(8f, 8f),
            )
        }
        // Progress line at bottom
        drawLine(
            color = primary.copy(alpha = 0.25f),
            start = Offset(w * 0.18f, h * 0.82f),
            end = Offset(w * 0.82f, h * 0.82f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = secondary,
            start = Offset(w * 0.18f, h * 0.82f),
            end = Offset(w * 0.70f, h * 0.82f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )
    }
}
