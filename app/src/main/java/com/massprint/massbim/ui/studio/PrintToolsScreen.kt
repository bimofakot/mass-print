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
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Portrait
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.massprint.massbim.ui.navigation.AppRoutes

private data class StudioToolCardSpec(
    val id: String,
    val route: String,
    val title: String,
    val description: String,
    val badgeText: String,
    val icon: ImageVector,
)

private val v3StudioTools = listOf(
    StudioToolCardSpec(
        id = "ktp_card",
        route = AppRoutes.STUDIO_KTP,
        title = "Cetak KTP / Kartu",
        description = "Bingkai sisi depan & belakang presisi 85,6 × 53,98 mm di 1 lembar A4 dengan garis potong.",
        badgeText = "Bolak-Balik",
        icon = Icons.Outlined.Badge,
    ),
    StudioToolCardSpec(
        id = "pas_foto",
        route = AppRoutes.STUDIO_PAS_FOTO,
        title = "Pas Foto Otomatis",
        description = "Susun rapi 2×3, 3×4, atau 4×6 cm sebanyak 1–12 lembar dalam 1 kertas A4.",
        badgeText = "2×3 • 3×4 • 4×6",
        icon = Icons.Outlined.Portrait,
    ),
    StudioToolCardSpec(
        id = "label_resi",
        route = AppRoutes.STUDIO_RESI,
        title = "Label Resi Marketplace",
        description = "Impor PDF atau gambar resi, potong tepi putih otomatis ke A6 atau 4-in-1 A4.",
        badgeText = "Auto-Trim",
        icon = Icons.Outlined.QrCode2,
    ),
    StudioToolCardSpec(
        id = "nozzle_check",
        route = AppRoutes.STUDIO_NOZZLE,
        title = "Cek Nozzle & Tes",
        description = "Buat lembar garis CMYK presisi dan teks uji untuk merawat kepala cetak.",
        badgeText = "CMYK Presisi",
        icon = Icons.Outlined.Colorize,
    ),
)

@Composable
fun PrintToolsScreen(
    onOpenStudioTool: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize()
                .testTag("studio_tools_grid"),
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
                        text = "Susun kartu, pas foto, resi belanja, dan cek nozzle menjadi PDF siap cetak dalam hitungan detik.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            items(v3StudioTools, key = { it.id }) { tool ->
                Card(
                    onClick = { onOpenStudioTool(tool.route) },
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
                                    text = tool.badgeText,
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
}
