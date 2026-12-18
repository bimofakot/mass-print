package com.massbim.massprint.ui.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.components.ManualDuplexFlipIllustration
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.PageCombineMode
import com.massbim.massprint.core.workspace.PdfPasswordPromptState
import com.massbim.massprint.core.workspace.PrintConfig
import com.massbim.massprint.core.workspace.PrintJobSession
import com.massbim.massprint.core.workspace.PrintOrientation
import com.massbim.massprint.core.workspace.PrintQuality
import com.massbim.massprint.core.workspace.PrintStage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedPrintSettingsSheet(
    config: PrintConfig,
    onUpdateConfig: ((PrintConfig) -> PrintConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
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
                text = "Pengaturan Cetak Lanjutan",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            // 1. Kualitas Bahasa Awam
            Text(
                text = "Kualitas Hasil Cetak",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrintQuality.entries.forEach { quality ->
                    val selected = config.quality == quality
                    Card(
                        onClick = { onUpdateConfig { it.copy(quality = quality) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quality_option_${quality.name}"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ),
                        border = if (selected) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            null
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = quality.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = quality.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Dipilih",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // 2. Gabung Halaman (Normal / 2-in-1 / 4-in-1)
            Text(
                text = "Gabung Halaman per Lembar",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val modes = PageCombineMode.entries
                modes.forEachIndexed { index, mode ->
                    ToggleButton(
                        checked = config.combineMode == mode,
                        onCheckedChange = { onUpdateConfig { it.copy(combineMode = mode) } },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .semantics { role = Role.RadioButton }
                            .testTag("combine_mode_${mode.name}"),
                    ) {
                        Text(
                            text = mode.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 3. Orientasi
            Text(
                text = "Orientasi Kertas",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val orientations = PrintOrientation.entries
                orientations.forEachIndexed { index, orient ->
                    ToggleButton(
                        checked = config.orientation == orient,
                        onCheckedChange = { onUpdateConfig { it.copy(orientation = orient) } },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            else -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .semantics { role = Role.RadioButton }
                            .testTag("orientation_${orient.name}"),
                    ) {
                        Text(orient.label)
                    }
                }
            }

            HorizontalDivider()

            // 4. Urutkan dari Halaman Terakhir
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight)
                    .clickable { onUpdateConfig { it.copy(reverseOrder = !it.reverseOrder) } }
                    .testTag("reverse_order_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Urutkan dari Halaman Terakhir",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "Halaman keluar langsung tersusun urut dari atas",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = config.reverseOrder,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(reverseOrder = checked) } },
                )
            }

            // 5. Panduan Cetak Bolak-Balik Manual
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .clickable { onUpdateConfig { it.copy(manualDuplex = !it.manualDuplex) } }
                            .testTag("manual_duplex_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Flip,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text(
                                    text = "Panduan Cetak Bolak-Balik Manual",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Cetak halaman ganjil dulu, jeda balik kertas, lalu genap",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = config.manualDuplex,
                            onCheckedChange = { checked ->
                                onUpdateConfig { it.copy(manualDuplex = checked) }
                            },
                        )
                    }

                    AnimatedVisibility(visible = config.manualDuplex) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ManualDuplexFlipIllustration(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp),
                            )
                            Text(
                                text = "Saat mencetak, layar akan tetap menyala dan memandu posisi membalik tumpukan kertas secara interaktif.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight),
            ) {
                Text("Terapkan Pengaturan")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrintProgressSheet(
    session: PrintJobSession,
    autoKeepScreenOn: Boolean = true,
    onContinueDuplexEven: () -> Unit,
    onCancelPrint: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    // Keep screen awake during interactive manual duplex paper flip guidance
    val view = LocalView.current
    DisposableEffect(view, session.stage, autoKeepScreenOn) {
        val keepAwake = autoKeepScreenOn && (
            session.stage == PrintStage.WAITING_PAPER_FLIP ||
                session.stage == PrintStage.PREPARING ||
                session.stage == PrintStage.SENDING
            )
        view.keepScreenOn = keepAwake
        onDispose {
            view.keepScreenOn = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (session.stage == PrintStage.COMPLETED ||
                session.stage == PrintStage.CANCELLED ||
                session.stage == PrintStage.ERROR
            ) {
                onDismiss()
            }
        },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (session.stage) {
                PrintStage.PREPARING, PrintStage.SENDING -> {
                    LoadingIndicator(
                        modifier = Modifier.size(56.dp),
                    )
                    Text(
                        text = session.statusMessage,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = session.detailMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearWavyProgressIndicator(
                        progress = { session.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .testTag("print_wavy_progress"),
                    )
                    StageStepsRow(currentStage = session.stage)
                    OutlinedButton(
                        onClick = onCancelPrint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("cancel_print_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Batalkan Cetak")
                    }
                }

                PrintStage.WAITING_PAPER_FLIP -> {
                    Text(
                        text = "Balik Tumpukan Kertas",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    ManualDuplexFlipIllustration(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Halaman Ganjil (${session.oddPages.joinToString(", ")}) Selesai",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = "Ambil kertas dari baki keluar, balik sesuai ilustrasi tanpa memutar balik urutan, lalu masukkan ke baki masuk untuk mencetak halaman genap (${session.evenPages.joinToString(", ")}). Layar dijaga tetap menyala.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                    Button(
                        onClick = onContinueDuplexEven,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("duplex_continue_even_button"),
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Lanjut Cetak Sisi Genap")
                    }
                    TextButton(
                        onClick = onCancelPrint,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Batalkan Sisa Halaman")
                    }
                }

                PrintStage.COMPLETED -> {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Cetak Selesai",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(16.dp)
                                .size(48.dp),
                        )
                    }
                    Text(
                        text = session.statusMessage,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = session.detailMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearWavyProgressIndicator(
                        progress = { 1f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StageStepsRow(currentStage = session.stage)
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("print_done_button"),
                    ) {
                        Text("Selesai")
                    }
                }

                PrintStage.CANCELLED -> {
                    Text(
                        text = session.statusMessage,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = session.detailMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight),
                    ) {
                        Text("Tutup")
                    }
                }

                PrintStage.ERROR -> {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Gangguan Printer",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .padding(16.dp)
                                .size(48.dp),
                        )
                    }
                    Text(
                        text = session.statusMessage.ifBlank { "Gangguan Printer" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = session.detailMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("print_error_close_button"),
                    ) {
                        Text("Mengerti")
                    }
                }

                PrintStage.IDLE -> Unit
            }
        }
    }
}

@Composable
private fun StageStepsRow(currentStage: PrintStage) {
    val stepIndex = when (currentStage) {
        PrintStage.PREPARING -> 0
        PrintStage.SENDING -> 1
        PrintStage.COMPLETED -> 2
        else -> 0
    }
    val labels = listOf("Menyiapkan", "Mengirim", "Selesai")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        labels.forEachIndexed { idx, label ->
            val active = idx <= stepIndex
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (active) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            ) {
                Text(
                    text = "${idx + 1}. $label",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun PageRangeDialog(
    currentRange: String,
    totalPages: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val rangeState = rememberTextFieldState(initialText = currentRange)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rentang Halaman") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Dokumen memiliki $totalPages halaman. Tulis \"Semua\" atau contoh \"1-2, 3\".",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    state = rangeState,
                    label = { Text("Halaman yang Dicetak") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("page_range_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { rangeState.setTextAndPlaceCursorAtEnd("Semua") },
                        label = { Text("Semua") },
                    )
                    AssistChip(
                        onClick = { rangeState.setTextAndPlaceCursorAtEnd("1") },
                        label = { Text("Hal 1") },
                    )
                    if (totalPages >= 2) {
                        AssistChip(
                            onClick = { rangeState.setTextAndPlaceCursorAtEnd("1-2") },
                            label = { Text("1-2") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = rangeState.text.toString().trim().ifBlank { "Semua" }
                    onConfirm(value)
                },
                modifier = Modifier.testTag("page_range_confirm_button"),
            ) {
                Text("Simpan")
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
fun PdfPasswordDialog(
    prompt: PdfPasswordPromptState,
    isBusy: Boolean,
    onSubmitPassword: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val passwordState = rememberTextFieldState()
    val hasPassword by remember {
        computedStateOf { passwordState.text.isNotEmpty() }
    }

    if (prompt.canUnlockInApp) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) onDismiss() },
            icon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            title = { Text("Dokumen PDF Terkunci") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Berkas \"${prompt.displayName}\" dilindungi kata sandi. Masukkan kata sandinya untuk membuka pratinjau dan mencetak.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedSecureTextField(
                        state = passwordState,
                        label = { Text("Kata Sandi PDF") },
                        isError = prompt.isWrongPassword,
                        supportingText = if (prompt.isWrongPassword) {
                            { Text("Kata sandi tidak cocok. Silakan periksa dan coba lagi.") }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_password_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSubmitPassword(passwordState.text.toString()) },
                    enabled = hasPassword && !isBusy,
                    modifier = Modifier.testTag("pdf_password_unlock_button"),
                ) {
                    Text(if (isBusy) "Membuka..." else "Buka PDF")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                ) {
                    Text("Batal")
                }
            },
        )
    } else {
        // Friendly instructions on API 24-30 where PdfRenderer lacks LoadParams password support
        AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            title = { Text("PDF Dilindungi Kata Sandi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Berkas \"${prompt.displayName}\" terkunci kata sandi, sedangkan versi Android pada perangkat ini belum mendukung pembukaan sandi PDF secara langsung.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Cara mudah membukanya:\n" +
                                "1. Buka berkas PDF lewat Chrome atau penampil PDF bawaan dan masukkan sandinya.\n" +
                                "2. Pilih menu Cetak / Print -> Simpan sebagai PDF (Save as PDF) tanpa sandi.\n" +
                                "3. Buka kembali berkas PDF hasil simpanan tersebut di Mass Print.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("pdf_password_legacy_ok_button"),
                ) {
                    Text("Mengerti")
                }
            },
        )
    }
}
