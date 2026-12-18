package com.massbim.massprint.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.batch.BatchQueueUiState
import com.massbim.massprint.core.ui.components.WarmEmptyResumeIllustration
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.PrintDocument
import com.massbim.massprint.core.workspace.PrintHistoryEntry
import com.massbim.massprint.core.workspace.PrintJobSession
import com.massbim.massprint.core.workspace.PrintStage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PrintHistoryScreen(
    history: List<PrintHistoryEntry>,
    activeDocument: PrintDocument,
    activePrintJob: PrintJobSession,
    selectedPrinterName: String,
    canReprint: (PrintHistoryEntry) -> Boolean,
    onReprintEntry: (PrintHistoryEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenActivePreview: () -> Unit,
    onContinueDuplexEven: () -> Unit,
    onCancelActivePrint: () -> Unit,
    batchState: BatchQueueUiState = BatchQueueUiState(),
    onOpenBatchQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val formatter = remember {
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
            .withZone(ZoneId.systemDefault())
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (history.isEmpty() && !activePrintJob.isActive && batchState.items.isEmpty()) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                WarmEmptyResumeIllustration(
                    modifier = Modifier.size(140.dp),
                )
                Spacer(Modifier.size(16.dp))
                Text(
                    text = "Belum Ada Riwayat Cetak",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "Catatan setiap dokumen, foto, atau resi yang selesai Anda cetak akan tersimpan aman di perangkat dan siap dicetak ulang kapan saja.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (batchState.items.isNotEmpty()) {
                    item(key = "batch_queue_banner") {
                        BatchQueueMonitorBannerCard(
                            batchState = batchState,
                            onOpenBatchQueue = onOpenBatchQueue,
                        )
                    }
                }

                if (activePrintJob.isActive) {
                    item(key = "active_queue_monitor") {
                        ActiveQueueMonitorCard(
                            documentTitle = activeDocument.title,
                            printerName = selectedPrinterName,
                            session = activePrintJob,
                            onOpenActivePreview = onOpenActivePreview,
                            onContinueDuplexEven = onContinueDuplexEven,
                            onCancelActivePrint = onCancelActivePrint,
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    item(key = "history_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "Riwayat Cetak",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${history.size} tugas tersimpan di history.json",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = onClearHistory,
                                modifier = Modifier.testTag("clear_history_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("Bersihkan")
                            }
                        }
                    }

                    items(history, key = { it.id }) { entry ->
                        HistoryEntryCard(
                            entry = entry,
                            formattedTime = formatter.format(Instant.ofEpochMilli(entry.timestampMillis)),
                            reprintable = canReprint(entry),
                            onReprint = { onReprintEntry(entry) },
                            onDelete = { onDeleteEntry(entry.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchQueueMonitorBannerCard(
    batchState: BatchQueueUiState,
    onOpenBatchQueue: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_batch_queue_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        ),
        border = BorderStroke(1.dp, CrispTeal.copy(alpha = 0.5f)),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Antrean Cetak Massal",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (batchState.isRunning) {
                            "Sedang mencetak berurutan • ${batchState.completedCount}/${batchState.totalCount} selesai"
                        } else {
                            "${batchState.totalCount} berkas di daftar (${batchState.queuedCount} menunggu)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = onOpenBatchQueue,
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("history_open_batch_button"),
                ) {
                    Text("Buka Antrean")
                }
            }
            if (batchState.isRunning) {
                LinearWavyProgressIndicator(
                    progress = { batchState.overallProgress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ActiveQueueMonitorCard(
    documentTitle: String,
    printerName: String,
    session: PrintJobSession,
    onOpenActivePreview: () -> Unit,
    onContinueDuplexEven: () -> Unit,
    onCancelActivePrint: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    val stageBadge = when (session.stage) {
        PrintStage.PREPARING -> "Menyiapkan"
        PrintStage.SENDING -> "Mengirim"
        PrintStage.WAITING_PAPER_FLIP -> "Balik Kertas"
        PrintStage.COMPLETED -> "Selesai"
        PrintStage.CANCELLED -> "Dibatalkan"
        PrintStage.ERROR -> "Gangguan"
        PrintStage.IDLE -> "Siaga"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_print_queue_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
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
                        imageVector = Icons.Outlined.Print,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Monitor Antrean Aktif",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = stageBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = documentTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$printerName • ${session.statusMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (session.stage == PrintStage.PREPARING ||
                session.stage == PrintStage.SENDING ||
                session.stage == PrintStage.WAITING_PAPER_FLIP
            ) {
                LinearWavyProgressIndicator(
                    progress = { session.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (session.detailMessage.isNotBlank()) {
                Text(
                    text = session.detailMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenActivePreview,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("queue_open_preview_button"),
                ) {
                    Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Pratinjau", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                when (session.stage) {
                    PrintStage.WAITING_PAPER_FLIP -> {
                        Button(
                            onClick = onContinueDuplexEven,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight)
                                .testTag("queue_continue_duplex_button"),
                        ) {
                            Text("Lanjut Genap", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    PrintStage.PREPARING, PrintStage.SENDING -> {
                        OutlinedButton(
                            onClick = onCancelActivePrint,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight)
                                .testTag("queue_cancel_print_button"),
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Batalkan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: PrintHistoryEntry,
    formattedTime: String,
    reprintable: Boolean,
    onReprint: () -> Unit,
    onDelete: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_card_${entry.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        imageVector = when (entry.sourceType) {
                            DocumentSourceType.DOCUMENT -> Icons.Outlined.Description
                            DocumentSourceType.PHOTO -> Icons.Outlined.PhotoLibrary
                            DocumentSourceType.WEB -> Icons.Outlined.Language
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = entry.documentTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.printerName} • ${entry.paperSizeLabel} • ${entry.copies}× salinan",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (entry.wasDuplex) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = "Bolak-Balik",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Text(
                        text = "${entry.totalPagesPrinted} hal",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onReprint,
                    enabled = reprintable,
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("reprint_button_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(if (reprintable) "Cetak Ulang" else "Arsip Tidak Tersedia")
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_history_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Hapus entri riwayat",
                    )
                }
            }
        }
    }
}
