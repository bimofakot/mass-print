package com.massprint.massbim.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.massprint.massbim.core.workspace.DemoDocuments
import com.massprint.massbim.core.workspace.PrintDocument

private data class PrintToolCardItem(
    val id: String,
    val title: String,
    val description: String,
    val phaseLabel: String,
    val icon: ImageVector,
    val sampleDocument: PrintDocument?,
)

private val phase3ToolCards = listOf(
    PrintToolCardItem(
        id = "merge_pdf",
        title = "Gabung Dokumen",
        description = "Satukan beberapa berkas A4/F4 dalam satu antrean cetak rapi.",
        phaseLabel = "Siap Tahap 3",
        icon = Icons.Outlined.Layers,
        sampleDocument = DemoDocuments.suratDinasF4,
    ),
    PrintToolCardItem(
        id = "poster_tile",
        title = "Cetak Poster",
        description = "Pecah gambar besar ke susunan 2×2 atau 3×3 lembar A4.",
        phaseLabel = "Siap Tahap 3",
        icon = Icons.Outlined.GridView,
        sampleDocument = DemoDocuments.foto4x6,
    ),
    PrintToolCardItem(
        id = "label_maker",
        title = "Label & Stiker",
        description = "Cetak label alamat paket dan nota thermal 58 mm untuk UMKM.",
        phaseLabel = "Siap Tahap 3",
        icon = Icons.Outlined.QrCode2,
        sampleDocument = DemoDocuments.strukThermal58,
    ),
    PrintToolCardItem(
        id = "scan_enhance",
        title = "Scan Dokumen",
        description = "Pindai kertas dengan pemutih latar otomatis & koreksi tepi.",
        phaseLabel = "Slot Fase 2",
        icon = Icons.Outlined.DocumentScanner,
        sampleDocument = DemoDocuments.invoiceA4,
    ),
)

@Composable
fun PrintToolsScreen(
    onOpenSampleInPreview: (PrintDocument) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTool by remember { mutableStateOf<PrintToolCardItem?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .widthIn(max = 800.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Studio Alat Cetak",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Koleksi alat bantu tata letak yang disiapkan untuk produktivitas cetak harian.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            items(phase3ToolCards, key = { it.id }) { tool ->
                Card(
                    onClick = { selectedTool = tool },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tool_card_${tool.id}"),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Icon(
                                    imageVector = tool.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(24.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = tool.phaseLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Text(
                            text = tool.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = tool.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    selectedTool?.let { tool ->
        AlertDialog(
            onDismissRequest = { selectedTool = null },
            icon = { Icon(tool.icon, contentDescription = null) },
            title = { Text(tool.title) },
            text = {
                Text(
                    text = "${tool.description}\n\nAnda dapat langsung menguji format dokumen terkait di Layar Pratinjau sekarang.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                if (tool.sampleDocument != null) {
                    Button(
                        onClick = {
                            val doc = tool.sampleDocument
                            selectedTool = null
                            onOpenSampleInPreview(doc)
                        },
                    ) {
                        Text("Uji di Pratinjau")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedTool = null }) {
                    Text("Tutup")
                }
            },
        )
    }
}
