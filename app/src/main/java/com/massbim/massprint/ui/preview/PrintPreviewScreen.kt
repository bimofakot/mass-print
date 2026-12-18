package com.massbim.massprint.ui.preview

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.adaptive.LocalAdaptiveLayout
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.ui.theme.WarmPaperAmber
import com.massbim.massprint.core.workspace.PaperSize
import com.massbim.massprint.core.workspace.PreviewUiState
import com.massbim.massprint.core.workspace.PrintColorMode
import com.massbim.massprint.core.workspace.PrintConfig
import com.massbim.massprint.printer.model.DiscoveredPrinter
import com.massbim.massprint.printer.permission.JustInTimePermissionHelper

@Composable
fun PrintPreviewScreen(
    previewState: PreviewUiState,
    selectedHardwarePrinter: DiscoveredPrinter? = null,
    onOpenPrinterPicker: () -> Unit = {},
    onUpdateConfig: ((PrintConfig) -> PrintConfig) -> Unit,
    onApplySmartGuardF4: () -> Unit,
    onAdjustCopies: (Int) -> Unit,
    onPageIndexChanged: (Int) -> Unit,
    onZoomScaleChanged: (Float) -> Unit,
    onSetShowAdvancedSheet: (Boolean) -> Unit,
    onSetShowPageRangeDialog: (Boolean) -> Unit,
    onStartPrint: (testPageOneOnly: Boolean) -> Unit,
    onContinueDuplexEven: () -> Unit,
    onCancelPrint: () -> Unit,
    onDismissPrintSheet: () -> Unit,
    onAddToBatchQueue: () -> Unit = {},
    autoSmartGuardF4: Boolean = true,
    autoKeepScreenOn: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val adaptive = LocalAdaptiveLayout.current
    val haptic = LocalHapticFeedback.current

    var pendingTestPageOne by remember { mutableStateOf<Boolean?>(null) }
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val testOnly = pendingTestPageOne ?: false
        pendingTestPageOne = null
        onStartPrint(testOnly)
    }

    fun triggerPrintJustInTime(testOnly: Boolean) {
        if (selectedHardwarePrinter == null) {
            onStartPrint(testOnly)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !JustInTimePermissionHelper.hasNotificationPermission(context)
        ) {
            pendingTestPageOne = testOnly
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onStartPrint(testOnly)
        }
    }

    val activePrinterName = selectedHardwarePrinter?.displayName ?: "Belum Tersambung (Pratinjau Bebas)"
    val activeSupportedPapers = selectedHardwarePrinter?.supportedPapers
        ?: listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6, PaperSize.THERMAL_58, PaperSize.THERMAL_80)

    val showSmartGuard by remember(autoSmartGuardF4, previewState.activeDocument, previewState.printConfig.paperSize) {
        computedStateOf {
            autoSmartGuardF4 && previewState.printConfig.isSmartGuardF4Active(previewState.activeDocument)
        }
    }

    if (adaptive.useSplitPanePreview) {
        // Tablet / Foldable Split-Pane layout
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(visible = showSmartGuard) {
                    SmartGuardF4Banner(
                        onFixToF4 = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onApplySmartGuardF4()
                        },
                    )
                }
                InteractivePaperStage(
                    document = previewState.activeDocument,
                    config = previewState.printConfig,
                    isLoading = previewState.isPreviewLoading,
                    initialPageIndex = previewState.currentPageIndex,
                    onPageIndexChanged = onPageIndexChanged,
                    persistedZoomScale = previewState.zoomScale,
                    onZoomScaleChanged = onZoomScaleChanged,
                    onToggleBlackAndWhite = {
                        onUpdateConfig {
                            it.copy(filter = it.filter.copy(blackAndWhite = !it.filter.blackAndWhite))
                        }
                    },
                    onToggleWhitenBackground = {
                        onUpdateConfig {
                            it.copy(filter = it.filter.copy(whitenBackground = !it.filter.whitenBackground))
                        }
                    },
                    onContrastChange = { contrast ->
                        onUpdateConfig {
                            it.copy(filter = it.filter.copy(contrast = contrast))
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DocumentSummaryHeader(
                    title = previewState.activeDocument.title,
                    pageCount = previewState.activeDocument.pageCount,
                    printerName = activePrinterName,
                    onPickPrinter = onOpenPrinterPicker,
                )
                ThumbControlGrid(
                    supportedPapers = activeSupportedPapers,
                    config = previewState.printConfig,
                    onSelectPaper = { paper ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUpdateConfig { it.copy(paperSize = paper) }
                    },
                    onToggleColorMode = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUpdateConfig {
                            val next = if (it.colorMode == PrintColorMode.COLOR) {
                                PrintColorMode.MONOCHROME
                            } else {
                                PrintColorMode.COLOR
                            }
                            it.copy(colorMode = next)
                        }
                    },
                    onAdjustCopies = { delta ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAdjustCopies(delta)
                    },
                    onOpenPageRange = { onSetShowPageRangeDialog(true) },
                )
                PreviewActionBar(
                    onOpenAdvanced = { onSetShowAdvancedSheet(true) },
                    onPrintNow = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        triggerPrintJustInTime(false)
                    },
                    onTestPageOne = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        triggerPrintJustInTime(true)
                    },
                    onAddToBatchQueue = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onAddToBatchQueue()
                    },
                )
            }
        }
    } else {
        // Handheld portrait layout with ergonomically reachable Bottom Thumb Zone
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(visible = showSmartGuard) {
                SmartGuardF4Banner(
                    onFixToF4 = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onApplySmartGuardF4()
                    },
                )
            }

            InteractivePaperStage(
                document = previewState.activeDocument,
                config = previewState.printConfig,
                isLoading = previewState.isPreviewLoading,
                initialPageIndex = previewState.currentPageIndex,
                onPageIndexChanged = onPageIndexChanged,
                persistedZoomScale = previewState.zoomScale,
                onZoomScaleChanged = onZoomScaleChanged,
                onToggleBlackAndWhite = {
                    onUpdateConfig {
                        it.copy(filter = it.filter.copy(blackAndWhite = !it.filter.blackAndWhite))
                    }
                },
                onToggleWhitenBackground = {
                    onUpdateConfig {
                        it.copy(filter = it.filter.copy(whitenBackground = !it.filter.whitenBackground))
                    }
                },
                onContrastChange = { contrast ->
                    onUpdateConfig {
                        it.copy(filter = it.filter.copy(contrast = contrast))
                    }
                },
                modifier = Modifier.weight(1f),
            )

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ThumbControlGrid(
                        supportedPapers = activeSupportedPapers,
                        config = previewState.printConfig,
                        onSelectPaper = { paper ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateConfig { it.copy(paperSize = paper) }
                        },
                        onToggleColorMode = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateConfig {
                                val next = if (it.colorMode == PrintColorMode.COLOR) {
                                    PrintColorMode.MONOCHROME
                                } else {
                                    PrintColorMode.COLOR
                                }
                                it.copy(colorMode = next)
                            }
                        },
                        onAdjustCopies = { delta ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAdjustCopies(delta)
                        },
                        onOpenPageRange = { onSetShowPageRangeDialog(true) },
                    )
                    PreviewActionBar(
                        onOpenAdvanced = { onSetShowAdvancedSheet(true) },
                        onPrintNow = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            triggerPrintJustInTime(false)
                        },
                        onTestPageOne = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            triggerPrintJustInTime(true)
                        },
                        onAddToBatchQueue = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAddToBatchQueue()
                        },
                    )
                }
            }
        }
    }

    if (previewState.showAdvancedSheet) {
        AdvancedPrintSettingsSheet(
            config = previewState.printConfig,
            onUpdateConfig = onUpdateConfig,
            onDismiss = { onSetShowAdvancedSheet(false) },
        )
    }

    if (previewState.showPageRangeDialog) {
        PageRangeDialog(
            currentRange = previewState.printConfig.pageRangeText,
            totalPages = previewState.activeDocument.pageCount,
            onDismiss = { onSetShowPageRangeDialog(false) },
            onConfirm = { newRange ->
                onUpdateConfig { it.copy(pageRangeText = newRange) }
                onSetShowPageRangeDialog(false)
            },
        )
    }

    if (previewState.printJob.isActive) {
        PrintProgressSheet(
            session = previewState.printJob,
            autoKeepScreenOn = autoKeepScreenOn,
            onContinueDuplexEven = onContinueDuplexEven,
            onCancelPrint = onCancelPrint,
            onDismiss = onDismissPrintSheet,
        )
    }
}

@Composable
private fun DocumentSummaryHeader(
    title: String,
    pageCount: Int,
    printerName: String,
    onPickPrinter: () -> Unit,
) {
    Card(
        onClick = onPickPrinter,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_printer_status_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "$printerName • $pageCount halaman (Ketuk untuk ganti printer)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SmartGuardF4Banner(
    onFixToF4: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smart_guard_f4_banner"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
        border = BorderStroke(1.dp, WarmPaperAmber.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = WarmPaperAmber,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Dokumen terdeteksi berasio F4",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Kertas A4 dapat memotong bagian bawah dokumen.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = onFixToF4,
                modifier = Modifier
                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                    .testTag("smart_guard_fix_f4_button"),
            ) {
                Text("Ubah ke F4")
            }
        }
    }
}

@Composable
private fun ThumbControlGrid(
    supportedPapers: List<PaperSize>,
    config: PrintConfig,
    onSelectPaper: (PaperSize) -> Unit,
    onToggleColorMode: () -> Unit,
    onAdjustCopies: (Int) -> Unit,
    onOpenPageRange: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    var paperMenuExpanded by remember { mutableStateOf(false) }

    // FlowRow ensures 320dp-360dp small phones and Elderly 1.22x text scale wrap cleanly without clipping
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2,
    ) {
        // 1. Ukuran Kertas
        Box(modifier = Modifier.weight(1f)) {
            Surface(
                onClick = { paperMenuExpanded = true },
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight)
                    .testTag("control_paper_size"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Kertas",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = config.paperSize.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            DropdownMenu(
                expanded = paperMenuExpanded,
                onDismissRequest = { paperMenuExpanded = false },
            ) {
                val options = (supportedPapers + listOf(PaperSize.A4, PaperSize.F4, PaperSize.A6, PaperSize.THERMAL_58, PaperSize.THERMAL_80)).distinct()
                options.forEach { size ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(size.displayName, fontWeight = FontWeight.SemiBold)
                                Text(
                                    size.dimensionsLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            paperMenuExpanded = false
                            onSelectPaper(size)
                        },
                        modifier = Modifier.testTag("paper_option_${size.name}"),
                    )
                }
            }
        }

        // 2. Mode Warna
        Surface(
            onClick = onToggleColorMode,
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = accessibility.minButtonHeight)
                .testTag("control_color_mode"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Warna",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = config.colorMode.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 3. Salinan -/+
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = accessibility.minButtonHeight),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { onAdjustCopies(-1) },
                    enabled = config.copies > 1,
                    modifier = Modifier.testTag("copies_minus_button"),
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "Kurangi salinan")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Salinan",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${config.copies}",
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(
                    onClick = { onAdjustCopies(1) },
                    modifier = Modifier.testTag("copies_plus_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Tambah salinan")
                }
            }
        }

        // 4. Rentang Halaman
        Surface(
            onClick = onOpenPageRange,
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = accessibility.minButtonHeight)
                .testTag("control_page_range"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FormatListNumbered,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Halaman",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = config.pageRangeText,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewActionBar(
    onOpenAdvanced: () -> Unit,
    onPrintNow: () -> Unit,
    onTestPageOne: () -> Unit,
    onAddToBatchQueue: () -> Unit = {},
) {
    val accessibility = LocalAccessibilityConfig.current
    var splitMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onOpenAdvanced,
            modifier = Modifier
                .heightIn(min = accessibility.minButtonHeight)
                .testTag("advanced_settings_button"),
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = "Pengaturan Lanjutan",
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Lanjutan",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            SplitButtonLayout(
                leadingButton = {
                    SplitButtonDefaults.LeadingButton(
                        onClick = onPrintNow,
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("print_now_split_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Print,
                            contentDescription = null,
                            modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
                        )
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(
                            text = "Cetak Sekarang",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                trailingButton = {
                    SplitButtonDefaults.TrailingButton(
                        checked = splitMenuExpanded,
                        onCheckedChange = { splitMenuExpanded = it },
                        modifier = Modifier
                            .heightIn(min = accessibility.minButtonHeight)
                            .semantics {
                                stateDescription = if (splitMenuExpanded) "Terbuka" else "Tertutup"
                                contentDescription = "Opsi cetak lainnya"
                            }
                            .testTag("print_split_dropdown_button"),
                    ) {
                        val rotation by animateFloatAsState(
                            targetValue = if (splitMenuExpanded) 180f else 0f,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "split_arrow_rotation",
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier
                                .size(SplitButtonDefaults.TrailingIconSize)
                                .graphicsLayer { rotationZ = rotation },
                        )
                    }
                },
            )

            DropdownMenu(
                expanded = splitMenuExpanded,
                onDismissRequest = { splitMenuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Coba Halaman 1 Dulu") },
                    onClick = {
                        splitMenuExpanded = false
                        onTestPageOne()
                    },
                    modifier = Modifier.testTag("test_page_one_menu_item"),
                )
                DropdownMenuItem(
                    text = { Text("Masukkan ke Antrean Massal") },
                    onClick = {
                        splitMenuExpanded = false
                        onAddToBatchQueue()
                    },
                    modifier = Modifier.testTag("add_to_batch_menu_item"),
                )
            }
        }
    }
}
