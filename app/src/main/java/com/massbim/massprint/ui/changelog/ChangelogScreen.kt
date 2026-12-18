package com.massbim.massprint.ui.changelog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.NewReleases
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.theme.CobaltDeep
import com.massbim.massprint.core.ui.theme.CobaltPrintBlue
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.ChangelogCatalog
import com.massbim.massprint.core.workspace.ChangelogCategory
import com.massbim.massprint.core.workspace.ChangelogRelease

@Composable
fun ChangelogScreen(
    currentVersionName: String,
    releases: List<ChangelogRelease> = ChangelogCatalog.releases,
) {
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
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Decorative Cobalt -> Teal Gradient Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(CobaltDeep, CobaltPrintBlue, CrispTeal),
                        ),
                    )
                    .padding(20.dp)
                    .testTag("changelog_hero_banner"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.2f),
                        ) {
                            Text(
                                text = "Versi Aktif v$currentVersionName",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Text(
                        text = "Apa yang Baru di Mass Print",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "Riwayat pembaruan fitur, peningkatan kinerja, dan perbaikan kendala yang selalu sinkron dengan catatan rilis resmi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }

            // Timeline Release Cards
            releases.forEachIndexed { index, release ->
                TimelineReleaseRow(
                    release = release,
                    isLatest = index == 0,
                    isLast = index == releases.lastIndex,
                )
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun TimelineReleaseRow(
    release: ChangelogRelease,
    isLatest: Boolean,
    isLast: Boolean,
) {
    val dotColor = if (isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    val lineColor = MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .testTag("changelog_release_${release.versionName}"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Timeline Rail
        Canvas(
            modifier = Modifier
                .width(22.dp)
                .fillMaxHeight(),
        ) {
            val centerX = size.width / 2f
            val nodeY = 26.dp.toPx()
            if (!isLast) {
                drawLine(
                    color = lineColor,
                    start = Offset(centerX, nodeY),
                    end = Offset(centerX, size.height),
                    strokeWidth = 3.dp.toPx(),
                )
            }
            if (isLatest) {
                drawCircle(
                    color = dotColor.copy(alpha = 0.22f),
                    radius = 10.dp.toPx(),
                    center = Offset(centerX, nodeY),
                )
            }
            drawCircle(
                color = dotColor,
                radius = 5.5.dp.toPx(),
                center = Offset(centerX, nodeY),
            )
        }

        // Release Card
        Card(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 14.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isLatest) {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isLatest) 2.dp else 0.dp),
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
                    ) {
                        Text(
                            text = "v${release.versionName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (isLatest) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = "Terbaru",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = release.dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = release.headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = release.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    release.items.forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ChangelogCategoryBadge(category = item.category)
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = item.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChangelogCategoryBadge(category: ChangelogCategory) {
    val (bgColor, textColor) = when (category) {
        ChangelogCategory.FITUR_BARU ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ChangelogCategory.PENINGKATAN ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ChangelogCategory.PERBAIKAN ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
    ) {
        Text(
            text = category.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun ChangelogGreetingDialog(
    release: ChangelogRelease = ChangelogCatalog.latestRelease,
    onOpenFullChangelog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.NewReleases,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text("Apa yang Baru • v${release.versionName}")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(Brush.linearGradient(listOf(CobaltPrintBlue, CrispTeal)))
                        .padding(12.dp),
                ) {
                    Text(
                        text = release.headline,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                release.items.take(3).forEach { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ChangelogCategoryBadge(category = item.category)
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenFullChangelog,
                modifier = Modifier
                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                    .testTag("changelog_greeting_open_full"),
            ) {
                Text("Lihat Semua")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                    .testTag("changelog_greeting_dismiss"),
            ) {
                Text("Mengerti")
            }
        },
    )
}
