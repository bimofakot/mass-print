package com.massprint.massbim.core.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massprint.massbim.core.ui.theme.CrispTeal
import com.massprint.massbim.core.ui.theme.LocalReduceMotion

@Composable
fun MassPrintTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    hasUpdateDot: Boolean,
    showBackButton: Boolean = false,
    onBackClick: () -> Unit = {},
    onUpdatesClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    TopAppBar(
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        navigationIcon = {
            if (showBackButton) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("top_bar_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                    )
                }
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                if (!showBackButton) {
                    MiniBrandMark(modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            IconButton(
                onClick = onUpdatesClick,
                modifier = Modifier.testTag("top_bar_updates_button"),
            ) {
                Box {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Info Pembaruan",
                    )
                    if (hasUpdateDot) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(CrispTeal),
                        )
                    }
                }
            }
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.testTag("top_bar_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Pengaturan",
                )
            }
        },
    )
}

@Composable
fun MiniBrandMark(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = primary,
            cornerRadius = CornerRadius(w * 0.26f, h * 0.26f),
            size = size,
        )
        // Top paper feed
        drawRoundRect(
            color = Color.White.copy(alpha = 0.88f),
            topLeft = Offset(w * 0.28f, h * 0.16f),
            size = Size(w * 0.44f, h * 0.22f),
            cornerRadius = CornerRadius(w * 0.06f, h * 0.06f),
        )
        // Printer body
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.16f, h * 0.34f),
            size = Size(w * 0.68f, h * 0.32f),
            cornerRadius = CornerRadius(w * 0.10f, h * 0.10f),
        )
        // Teal status dot
        drawCircle(
            color = secondary,
            radius = w * 0.055f,
            center = Offset(w * 0.72f, h * 0.45f),
        )
        // Output sheet
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.26f, h * 0.54f),
            size = Size(w * 0.48f, h * 0.30f),
            cornerRadius = CornerRadius(w * 0.05f, h * 0.05f),
        )
        drawLine(
            color = secondary,
            start = Offset(w * 0.34f, h * 0.66f),
            end = Offset(w * 0.66f, h * 0.66f),
            strokeWidth = h * 0.055f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = primary,
            start = Offset(w * 0.34f, h * 0.76f),
            end = Offset(w * 0.56f, h * 0.76f),
            strokeWidth = h * 0.05f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun WarmEmptyResumeIllustration(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceContainerHigh

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Soft warm backdrop circle
        drawCircle(
            color = tertiary.copy(alpha = 0.14f),
            radius = minOf(w, h) * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f),
        )
        // Back tilted sheet
        drawRoundRect(
            color = primary.copy(alpha = 0.18f),
            topLeft = Offset(w * 0.33f, h * 0.18f),
            size = Size(w * 0.38f, h * 0.52f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        // Front crisp white sheet
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.26f, h * 0.24f),
            size = Size(w * 0.40f, h * 0.54f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        drawRoundRect(
            color = surfaceVariant,
            topLeft = Offset(w * 0.26f, h * 0.24f),
            size = Size(w * 0.40f, h * 0.54f),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 3f),
        )
        // Document ink lines
        drawLine(
            color = primary,
            start = Offset(w * 0.33f, h * 0.36f),
            end = Offset(w * 0.56f, h * 0.36f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = secondary.copy(alpha = 0.75f),
            start = Offset(w * 0.33f, h * 0.46f),
            end = Offset(w * 0.59f, h * 0.46f),
            strokeWidth = 5f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = surfaceVariant,
            start = Offset(w * 0.33f, h * 0.55f),
            end = Offset(w * 0.52f, h * 0.55f),
            strokeWidth = 5f,
            cap = StrokeCap.Round,
        )
        // Small warm spark
        drawCircle(
            color = tertiary,
            radius = minOf(w, h) * 0.055f,
            center = Offset(w * 0.72f, h * 0.30f),
        )
    }
}

@Composable
fun ManualDuplexFlipIllustration(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val border = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Left stack: Printed Odd Pages
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.08f, h * 0.28f),
            size = Size(w * 0.28f, h * 0.54f),
            cornerRadius = CornerRadius(12f, 12f),
        )
        drawRoundRect(
            color = primary,
            topLeft = Offset(w * 0.08f, h * 0.28f),
            size = Size(w * 0.28f, h * 0.54f),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 3.5f),
        )
        drawLine(
            color = primary,
            start = Offset(w * 0.13f, h * 0.43f),
            end = Offset(w * 0.30f, h * 0.43f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = border,
            start = Offset(w * 0.13f, h * 0.54f),
            end = Offset(w * 0.28f, h * 0.54f),
            strokeWidth = 5f,
            cap = StrokeCap.Round,
        )

        // Curved flip arrow in the center
        val arcPath = Path().apply {
            moveTo(w * 0.39f, h * 0.36f)
            cubicTo(
                w * 0.46f, h * 0.12f,
                w * 0.54f, h * 0.12f,
                w * 0.61f, h * 0.36f,
            )
        }
        drawPath(
            path = arcPath,
            color = tertiary,
            style = Stroke(width = 6f, cap = StrokeCap.Round),
        )
        // Arrow head
        drawLine(
            color = tertiary,
            start = Offset(w * 0.61f, h * 0.36f),
            end = Offset(w * 0.56f, h * 0.29f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tertiary,
            start = Offset(w * 0.61f, h * 0.36f),
            end = Offset(w * 0.65f, h * 0.27f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )

        // Right stack: Flipped back into paper tray
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.64f, h * 0.28f),
            size = Size(w * 0.28f, h * 0.54f),
            cornerRadius = CornerRadius(12f, 12f),
        )
        drawRoundRect(
            color = secondary,
            topLeft = Offset(w * 0.64f, h * 0.28f),
            size = Size(w * 0.28f, h * 0.54f),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 3.5f),
        )
        drawLine(
            color = secondary,
            start = Offset(w * 0.69f, h * 0.45f),
            end = Offset(w * 0.87f, h * 0.45f),
            strokeWidth = 6f,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = secondary,
            radius = 8f,
            center = Offset(w * 0.78f, h * 0.65f),
        )
    }
}

@Composable
fun PaperShimmerSkeleton(modifier: Modifier = Modifier) {
    val reduceMotion = LocalReduceMotion.current
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerLowest

    if (reduceMotion) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .background(baseColor),
        )
    } else {
        val transition = rememberInfiniteTransition(label = "paper_shimmer")
        val offset by transition.animateFloat(
            initialValue = 0f,
            targetValue = 900f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmer_offset",
        )
        val brush = Brush.linearGradient(
            colors = listOf(baseColor, highlightColor, baseColor),
            start = Offset(offset - 300f, 0f),
            end = Offset(offset, 420f),
        )
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .background(brush),
        )
    }
}
