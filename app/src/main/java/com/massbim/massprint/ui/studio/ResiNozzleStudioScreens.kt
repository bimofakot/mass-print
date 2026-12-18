package com.massbim.massprint.ui.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.core.workspace.PrinterProfile
import com.massbim.massprint.studio.NozzleTestMode
import com.massbim.massprint.studio.ResiTargetLayout
import com.massbim.massprint.studio.StudioLayoutCalculator
import com.massbim.massprint.studio.StudioUiState
import com.massbim.massprint.studio.StudioViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ResiStudioScreen(
    studioState: StudioUiState,
    viewModel: StudioViewModel,
    onGeneratedPdfReady: (PrintDocument) -> Unit,
    onAddResiToBatch: ((PrintDocument) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    val resi = studioState.resi

    val pdfOrImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importResiUri(uri)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.importResiUri(uri)
        }
    }

    val specPreview = remember(resi.items, resi.targetLayout, resi.autoTrimEnabled) {
        val ratios = resi.items.map {
            if (resi.autoTrimEnabled && it.trimBounds.height > 0) {
                it.trimBounds.width.toFloat() / it.trimBounds.height.toFloat()
            } else {
                it.widthPx.toFloat() / it.heightPx.coerceAtLeast(1).toFloat()
            }
        }
        StudioLayoutCalculator.calculateResiLayout(resi.targetLayout, ratios)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Potong & Cetak Label Resi",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Impor PDF atau screenshot resi marketplace. Tepi putih berlebih otomatis dipangkas sebelum ditata ke A6 atau 4-in-1 A4.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        pdfOrImagePicker.launch(arrayOf("application/pdf", "image/*"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("resi_import_pdf_button"),
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Impor PDF / Berkas", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("resi_import_photo_button"),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Dari Galeri", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    onClick = viewModel::addSampleResi,
                    label = { Text("+ Tambah Contoh Resi") },
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("resi_add_sample_chip"),
                )
                if (resi.items.isNotEmpty()) {
                    TextButton(
                        onClick = viewModel::clearResiItems,
                        modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                    ) {
                        Text("Kosongkan (${resi.items.size})")
                    }
                }
            }

            if (resi.isImporting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(32.dp))
                    Text("Menganalisis & memangkas tepi putih resi...")
                }
            }

            // Target layout selection: A6 vs 4-in-1 A4
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Format Kertas Target",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        val targets = ResiTargetLayout.entries
                        targets.forEachIndexed { idx, target ->
                            ToggleButton(
                                checked = resi.targetLayout == target,
                                onCheckedChange = { viewModel.setResiTargetLayout(target) },
                                shapes = if (idx == 0) {
                                    ButtonGroupDefaults.connectedLeadingButtonShapes()
                                } else {
                                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .semantics { role = Role.RadioButton }
                                    .testTag("resi_target_${target.name}"),
                            ) {
                                Text(
                                    text = if (target == ResiTargetLayout.A6_SINGLE) "A6 (105×148)" else "4-in-1 A4",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Text(
                        text = resi.targetLayout.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .clickable { viewModel.setResiAutoTrim(!resi.autoTrimEnabled) }
                            .testTag("resi_auto_trim_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCut,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Column {
                                Text(
                                    text = "Auto-Trim Tepi Putih",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Buang ruang kosong di pinggir kertas agar label lebih besar & terbaca",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = resi.autoTrimEnabled,
                            onCheckedChange = viewModel::setResiAutoTrim,
                        )
                    }
                }
            }

            if (resi.items.isNotEmpty()) {
                Text(
                    text = "Daftar Resi (${resi.items.size} label → ${specPreview.totalPages} lembar ${resi.targetLayout.paperSize.displayName})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )

                resi.items.forEachIndexed { idx, item ->
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${item.displayName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (resi.autoTrimEnabled && item.trimBounds.wasTrimmed) {
                                        "Dipotong otomatis: ${item.trimBounds.width}×${item.trimBounds.height} px (dari ${item.widthPx}×${item.heightPx} px)"
                                    } else {
                                        "Ukuran asli: ${item.widthPx}×${item.heightPx} px"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { viewModel.removeResiItem(idx) },
                                modifier = Modifier.testTag("resi_remove_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Hapus resi",
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { viewModel.generateResiPdf(onGeneratedPdfReady) },
                enabled = resi.items.isNotEmpty() && !studioState.isGeneratingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight)
                    .testTag("resi_generate_pdf_button"),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Buat PDF Resi & Pratinjau")
            }

            if (onAddResiToBatch != null) {
                OutlinedButton(
                    onClick = { viewModel.generateResiPdf(onAddResiToBatch) },
                    enabled = resi.items.isNotEmpty() && !studioState.isGeneratingPdf,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("resi_add_to_batch_button"),
                ) {
                    Text("Tambahkan ke Antrean Cetak Massal")
                }
            }
        }
    }
}

@Composable
fun NozzleStudioScreen(
    studioState: StudioUiState,
    selectedPrinter: PrinterProfile,
    viewModel: StudioViewModel,
    onGeneratedPdfReady: (PrintDocument) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    val nozzle = studioState.nozzle

    val spec = remember(nozzle.mode, nozzle.includeAlignmentGrid) {
        StudioLayoutCalculator.calculateNozzleTestLayout(
            mode = nozzle.mode,
            includeAlignmentGrid = nozzle.includeAlignmentGrid,
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Cek Nozzle & Tes Cetak",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Cetak pola garis tangga CMYK presisi dan teks uji untuk mendeteksi sumbatan print head dan menjaga aliran tinta.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            NozzleLivePreviewCanvas(spec = spec)

            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Pilihan Pola Tinta",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        val modes = NozzleTestMode.entries
                        modes.forEachIndexed { idx, mode ->
                            ToggleButton(
                                checked = nozzle.mode == mode,
                                onCheckedChange = { viewModel.setNozzleMode(mode) },
                                shapes = if (idx == 0) {
                                    ButtonGroupDefaults.connectedLeadingButtonShapes()
                                } else {
                                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .semantics { role = Role.RadioButton }
                                    .testTag("nozzle_mode_${mode.name}"),
                            ) {
                                Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .clickable { viewModel.setNozzleAlignmentGrid(!nozzle.includeAlignmentGrid) }
                            .testTag("nozzle_alignment_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sertakan Pola Kalibrasi Garis",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Mengecek kesejajaran garis vertikal, horizontal, dan diagonal",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = nozzle.includeAlignmentGrid,
                            onCheckedChange = viewModel::setNozzleAlignmentGrid,
                        )
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Tip perawatan: Cetak lembar cek ini seminggu sekali bila printer jarang dipakai agar tinta tidak mengering di saluran nozzle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }

            Button(
                onClick = { viewModel.generateNozzlePdf(selectedPrinter, onGeneratedPdfReady) },
                enabled = !studioState.isGeneratingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight)
                    .testTag("nozzle_generate_pdf_button"),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Buat PDF Tes Nozzle & Pratinjau")
            }
        }
    }
}
