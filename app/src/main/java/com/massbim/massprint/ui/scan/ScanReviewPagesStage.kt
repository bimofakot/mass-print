package com.massbim.massprint.ui.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Scanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.scanner.ScanUiState
import com.massbim.massprint.scanner.ScannedPageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun ScanReviewPagesStage(
    uiState: ScanUiState,
    onAddFromCamera: () -> Unit,
    onAddFromHardware: () -> Unit,
    onAddFromGallery: () -> Unit,
    onEditPage: (String) -> Unit,
    onMovePage: (String, Int) -> Unit,
    onRemovePage: (String) -> Unit,
    onSelectPaper: (PaperSize) -> Unit,
    onClearSession: () -> Unit,
    onSavePdf: () -> Unit,
    onPreviewAndPrint: () -> Unit,
    onSendToBatch: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    val paperOptions = listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6)

    Column(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("scan_review_grid"),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hasil Scan (${uiState.scannedPages.size} Halaman)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Gabungkan hasil Kamera & Scanner Hardware jadi PDF siap cetak.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = onClearSession,
                                modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                            ) {
                                Text("Ulangi")
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            paperOptions.forEach { size ->
                                FilterChip(
                                    selected = uiState.targetPaperSize == size,
                                    onClick = { onSelectPaper(size) },
                                    label = { Text("Kertas ${size.displayName}") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onAddFromCamera,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("scan_add_more_button"),
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Kamera", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onAddFromHardware,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .testTag("scan_add_hardware_button"),
                            ) {
                                Icon(Icons.Filled.Scanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Scanner", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onAddFromGallery,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight),
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Galeri", maxLines = 1)
                            }
                        }
                    }
                }
            }

            itemsIndexed(uiState.scannedPages, key = { _, p -> p.id }) { index, page ->
                ScannedPageThumbnailCard(
                    index = index,
                    totalCount = uiState.scannedPages.size,
                    page = page,
                    onEdit = { onEditPage(page.id) },
                    onMovePrev = { onMovePage(page.id, -1) },
                    onMoveNext = { onMovePage(page.id, 1) },
                    onDelete = { onRemovePage(page.id) },
                )
            }
        }

        // Bottom PDF export actions
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onPreviewAndPrint,
                    enabled = uiState.scannedPages.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("scan_export_preview_button"),
                ) {
                    Icon(Icons.Filled.Print, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Buat PDF & Pratinjau Cetak")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onSavePdf,
                        enabled = uiState.scannedPages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("scan_export_save_button"),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Simpan PDF")
                    }
                    FilledTonalButton(
                        onClick = onSendToBatch,
                        enabled = uiState.scannedPages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("scan_export_batch_button"),
                    ) {
                        Icon(Icons.Filled.Queue, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("+ Massal")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannedPageThumbnailCard(
    index: Int,
    totalCount: Int,
    page: ScannedPageItem,
    onEdit: () -> Unit,
    onMovePrev: () -> Unit,
    onMoveNext: () -> Unit,
    onDelete: () -> Unit,
) {
    val thumb by produceState<Bitmap?>(initialValue = null, page.processedFilePath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(page.processedFilePath)
                if (!file.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while ((bounds.outWidth / sample) > 480 || (bounds.outHeight / sample) > 640) {
                    sample *= 2
                }
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
                )
            }.getOrNull()
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .background(Color.White, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumb
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = remember(bmp) { bmp.asImageBitmap() },
                        contentDescription = "Halaman scan ke-${index + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "#${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = page.filterMode.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row {
                    IconButton(
                        onClick = onMovePrev,
                        enabled = index > 0,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Geser halaman ke kiri",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onMoveNext,
                        enabled = index < totalCount - 1,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Geser halaman ke kanan",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Ubah potong atau filter halaman",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Hapus halaman",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
