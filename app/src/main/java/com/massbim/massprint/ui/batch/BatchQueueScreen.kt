package com.massbim.massprint.ui.batch

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.batch.BatchItemStatus
import com.massbim.massprint.batch.BatchPrintItem
import com.massbim.massprint.batch.BatchQueueUiState
import com.massbim.massprint.core.ui.components.WarmEmptyResumeIllustration
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.DemoDocuments
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintConfig
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper
import kotlin.math.roundToInt

@Composable
fun BatchQueueScreen(
    batchState: BatchQueueUiState,
    selectedHardwarePrinter: DiscoveredPrinter?,
    onOpenPrinterPicker: () -> Unit = {},
    autoKeepScreenOn: Boolean,
    onAddDeviceUris: (List<Uri>, DocumentSourceType) -> Unit,
    onAddDemoDocument: (PrintDocument) -> Unit,
    onStartBatch: () -> Unit,
    onCancelAll: () -> Unit,
    onCancelItem: (String) -> Unit,
    onRetryItem: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onMoveItem: (String, Int) -> Unit,
    onUpdateItemConfig: (String, (PrintConfig) -> PrintConfig) -> Unit,
    onPreviewItem: (BatchPrintItem) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val accessibility = LocalAccessibilityConfig.current

    if (autoKeepScreenOn && batchState.isRunning) {
        DisposableEffect(view) {
            val prev = view.keepScreenOn
            view.keepScreenOn = true
            onDispose {
                view.keepScreenOn = prev
            }
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        onStartBatch()
    }

    fun triggerBatchStartJustInTime() {
        if (selectedHardwarePrinter == null) {
            onStartBatch()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !JustInTimePermissionHelper.hasNotificationPermission(context)
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onStartBatch()
        }
    }

    val multiDocsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddDeviceUris(uris, DocumentSourceType.DOCUMENT)
        }
    }

    val multiPhotosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddDeviceUris(uris, DocumentSourceType.PHOTO)
        }
    }

    val activePrinterName = selectedHardwarePrinter?.displayName ?: "Belum Tersambung"
    val supportedPapers = selectedHardwarePrinter?.supportedPapers ?: PaperSize.entries

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .testTag("batch_queue_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "batch_header_card") {
                BatchSummaryHeaderCard(
                    batchState = batchState,
                    activePrinterName = activePrinterName,
                    hasPrinterConnected = selectedHardwarePrinter != null,
                    minButtonHeight = accessibility.minButtonHeight,
                    onOpenPrinterPicker = onOpenPrinterPicker,
                    onPickMultipleDocs = {
                        multiDocsLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "image/*",
                            ),
                        )
                    },
                    onPickMultiplePhotos = {
                        multiPhotosLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onAddDemoSample = {
                        onAddDemoDocument(DemoDocuments.invoiceA4)
                    },
                    onStartBatch = ::triggerBatchStartJustInTime,
                    onCancelAll = onCancelAll,
                    onClearFinished = onClearFinished,
                )
            }

            if (batchState.items.isEmpty()) {
                item(key = "batch_empty_state") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_empty_card"),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            WarmEmptyResumeIllustration(modifier = Modifier.size(120.dp))
                            Text(
                                text = "Antrean Cetak Massal Masih Kosong",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Pilih beberapa PDF, dokumen Word/Excel, foto, atau label resi sekaligus untuk dicetak berurutan tanpa harus membuka satu per satu.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AssistChip(
                                    onClick = { onAddDemoDocument(DemoDocuments.suratDinasF4) },
                                    label = { Text("+ Contoh Surat F4") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                                AssistChip(
                                    onClick = { onAddDemoDocument(DemoDocuments.foto4x6) },
                                    label = { Text("+ Contoh Foto A6") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(batchState.items, key = { _, item -> item.id }) { index, item ->
                    BatchQueueItemCard(
                        index = index,
                        totalItems = batchState.items.size,
                        item = item,
                        supportedPapers = supportedPapers,
                        onMoveUp = { onMoveItem(item.id, -1) },
                        onMoveDown = { onMoveItem(item.id, 1) },
                        onUpdateConfig = { transform -> onUpdateItemConfig(item.id, transform) },
                        onPreview = { onPreviewItem(item) },
                        onCancel = { onCancelItem(item.id) },
                        onRetry = { onRetryItem(item.id) },
                        onRemove = { onRemoveItem(item.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchSummaryHeaderCard(
    batchState: BatchQueueUiState,
    activePrinterName: String,
    hasPrinterConnected: Boolean,
    minButtonHeight: androidx.compose.ui.unit.Dp,
    onOpenPrinterPicker: () -> Unit,
    onPickMultipleDocs: () -> Unit,
    onPickMultiplePhotos: () -> Unit,
    onAddDemoSample: () -> Unit,
    onStartBatch: () -> Unit,
    onCancelAll: () -> Unit,
    onClearFinished: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_summary_card"),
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
                        text = "Antrean Cetak Massal",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = onOpenPrinterPicker,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("batch_choose_printer_button"),
                    ) {
                        Text(
                            text = if (hasPrinterConnected) {
                                "Printer: $activePrinterName (Ganti)"
                            } else {
                                "Printer: Belum Tersambung (Ketuk Pilih)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (batchState.isRunning) {
                        CrispTeal.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                ) {
                    Text(
                        text = "${batchState.completedCount}/${batchState.totalCount} selesai",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = if (batchState.isRunning) CrispTeal else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (batchState.totalCount > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearWavyProgressIndicator(
                        progress = { batchState.overallProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_overall_progress"),
                    )
                    Text(
                        text = if (batchState.isRunning) {
                            "Sedang mencetak berurutan (${(batchState.overallProgress * 100).roundToInt()}%) • Layar dijaga tetap menyala"
                        } else {
                            "${batchState.queuedCount} menunggu dicetak • Tekan Cetak Semua untuk mulai berurutan"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onPickMultipleDocs,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = minButtonHeight)
                        .testTag("batch_add_docs_button"),
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Tambah Dokumen", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = onPickMultiplePhotos,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = minButtonHeight)
                        .testTag("batch_add_photos_button"),
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Tambah Foto", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (batchState.isRunning) {
                    OutlinedButton(
                        onClick = onCancelAll,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = minButtonHeight)
                            .testTag("batch_cancel_all_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Batalkan Semua Antrean")
                    }
                } else {
                    Button(
                        onClick = onStartBatch,
                        enabled = batchState.queuedCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = minButtonHeight)
                            .testTag("batch_start_all_button"),
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(
                            if (batchState.queuedCount > 0) {
                                "Cetak Semua (${batchState.queuedCount})"
                            } else {
                                "Cetak Semua Antrean"
                            },
                        )
                    }
                }

                if (batchState.hasFinishedItems) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier
                            .heightIn(min = minButtonHeight)
                            .testTag("batch_clear_finished_button"),
                    ) {
                        Text("Rapikan")
                    }
                } else if (batchState.totalCount == 0) {
                    TextButton(
                        onClick = onAddDemoSample,
                        modifier = Modifier
                            .heightIn(min = minButtonHeight)
                            .testTag("batch_add_demo_button"),
                    ) {
                        Text("+ Contoh")
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchQueueItemCard(
    index: Int,
    totalItems: Int,
    item: BatchPrintItem,
    supportedPapers: List<PaperSize>,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onUpdateConfig: ((PrintConfig) -> PrintConfig) -> Unit,
    onPreview: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    var paperDropdownExpanded by remember { mutableStateOf(false) }

    val statusColor = when (item.status) {
        BatchItemStatus.QUEUED -> MaterialTheme.colorScheme.secondaryContainer
        BatchItemStatus.PRINTING -> MaterialTheme.colorScheme.primary
        BatchItemStatus.COMPLETED -> CrispTeal.copy(alpha = 0.18f)
        BatchItemStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceContainerHigh
        BatchItemStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
    }
    val statusTextColor = when (item.status) {
        BatchItemStatus.QUEUED -> MaterialTheme.colorScheme.onSecondaryContainer
        BatchItemStatus.PRINTING -> MaterialTheme.colorScheme.onPrimary
        BatchItemStatus.COMPLETED -> CrispTeal
        BatchItemStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        BatchItemStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_item_card_${item.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        border = BorderStroke(
            width = if (item.status == BatchItemStatus.PRINTING) 1.5.dp else 1.dp,
            color = if (item.status == BatchItemStatus.PRINTING) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        imageVector = when (item.document.sourceType) {
                            DocumentSourceType.DOCUMENT -> Icons.Filled.Description
                            DocumentSourceType.PHOTO -> Icons.Filled.PhotoLibrary
                            DocumentSourceType.WEB -> Icons.Filled.Language
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(8.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${index + 1} • ${item.document.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.document.pageCount} hal • ${item.config.paperSize.displayName} • ${item.config.copies}× salinan",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor,
                ) {
                    Text(
                        text = item.status.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusTextColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (item.status == BatchItemStatus.PRINTING) {
                LinearWavyProgressIndicator(
                    progress = { item.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Text(
                text = item.errorMessage ?: item.statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = if (item.status == BatchItemStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )

            if (item.status == BatchItemStatus.QUEUED) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        AssistChip(
                            onClick = { paperDropdownExpanded = true },
                            label = { Text("Kertas: ${item.config.paperSize.displayName}") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        DropdownMenu(
                            expanded = paperDropdownExpanded,
                            onDismissRequest = { paperDropdownExpanded = false },
                        ) {
                            val options = (supportedPapers + listOf(
                                PaperSize.A4,
                                PaperSize.F4,
                                PaperSize.A6,
                                PaperSize.THERMAL_58,
                                PaperSize.THERMAL_80,
                            )).distinct()
                            options.forEach { size ->
                                DropdownMenuItem(
                                    text = { Text("${size.displayName} (${size.dimensionsLabel})") },
                                    onClick = {
                                        paperDropdownExpanded = false
                                        onUpdateConfig { it.copy(paperSize = size) }
                                    },
                                )
                            }
                        }
                    }

                    AssistChip(
                        onClick = {
                            onUpdateConfig {
                                val nextColor = if (it.colorMode == PrintColorMode.COLOR) {
                                    PrintColorMode.MONOCHROME
                                } else {
                                    PrintColorMode.COLOR
                                }
                                it.copy(colorMode = nextColor)
                            }
                        },
                        label = { Text(item.config.colorMode.label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                onUpdateConfig {
                                    it.copy(copies = (it.copies - 1).coerceAtLeast(1))
                                }
                            },
                            enabled = item.config.copies > 1,
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Kurangi salinan")
                        }
                        Text(
                            text = "${item.config.copies}×",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(
                            onClick = {
                                onUpdateConfig {
                                    it.copy(copies = (it.copies + 1).coerceAtMost(99))
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah salinan")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onPreview,
                        modifier = Modifier.testTag("batch_preview_${item.id}"),
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = "Lihat pratinjau dokumen")
                    }
                    if (item.status == BatchItemStatus.QUEUED) {
                        IconButton(
                            onClick = onMoveUp,
                            enabled = index > 0,
                        ) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "Naikkan urutan")
                        }
                        IconButton(
                            onClick = onMoveDown,
                            enabled = index < totalItems - 1,
                        ) {
                            Icon(Icons.Filled.ArrowDownward, contentDescription = "Turunkan urutan")
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (item.status) {
                        BatchItemStatus.QUEUED, BatchItemStatus.PRINTING -> {
                            OutlinedButton(
                                onClick = onCancel,
                                modifier = Modifier
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("batch_cancel_item_${item.id}"),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Batalkan")
                            }
                        }
                        BatchItemStatus.CANCELLED, BatchItemStatus.FAILED -> {
                            FilledTonalButton(
                                onClick = onRetry,
                                modifier = Modifier
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("batch_retry_item_${item.id}"),
                            ) {
                                Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Antrekan Lagi")
                            }
                        }
                        BatchItemStatus.COMPLETED -> Unit
                    }

                    if (item.status != BatchItemStatus.PRINTING) {
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.testTag("batch_remove_item_${item.id}"),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus dari antrean")
                        }
                    }
                }
            }
        }
    }
}
