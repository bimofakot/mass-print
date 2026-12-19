package com.massbim.massprint.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.massbim.massprint.core.ui.components.WarmEmptyResumeIllustration
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.workspace.DemoDocuments
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.MassPrintUiState
import com.massbim.massprint.core.workspace.PrintDocument

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeHubScreen(
    uiState: MassPrintUiState,
    scrollState: ScrollState,
    onOpenPrinterPicker: () -> Unit,
    onDisconnectHardwarePrinter: () -> Unit,
    onOpenConnectionGuide: () -> Unit,
    onOpenDemoDocument: (PrintDocument) -> Unit,
    onOpenDeviceUri: (Uri, DocumentSourceType) -> Unit,
    onOpenWebUrl: (String, Boolean) -> Unit,
    onResumeLastDocument: () -> Unit,
    batchQueueCount: Int = 0,
    onOpenBatchQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    val haptic = LocalHapticFeedback.current

    var showDocumentPickerSheet by remember { mutableStateOf(false) }
    var showPhotoPickerSheet by remember { mutableStateOf(false) }
    var showWebUrlDialog by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onOpenDeviceUri(uri, DocumentSourceType.PHOTO)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onOpenDeviceUri(uri, DocumentSourceType.DOCUMENT)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UniversalPrinterConnectionCard(
                selectedHardwarePrinter = uiState.selectedHardwarePrinter,
                usbFoundCount = uiState.hardwareDiscovery.usbPrinters.size,
                bluetoothFoundCount = uiState.hardwareDiscovery.bluetoothPrinters.size,
                wifiFoundCount = uiState.hardwareDiscovery.wifiPrinters.size,
                onOpenHardwarePicker = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenPrinterPicker()
                },
                onDisconnectPrinter = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDisconnectHardwarePrinter()
                },
                onOpenConnectionGuide = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenConnectionGuide()
                },
            )

            Text(
                text = "Mulai Cetak Cepat",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ThumbActionCard(
                    title = "Cetak Dokumen",
                    subtitle = "PDF, Word (.docx), Excel (.xlsx), atau Surat F4/A4",
                    badgeText = "PDF • DOCX • XLSX",
                    icon = Icons.Filled.Description,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_print_document_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showDocumentPickerSheet = true
                    },
                )

                ThumbActionCard(
                    title = "Cetak Foto",
                    subtitle = "Pilih foto galeri atau foto demo 4×6 tajam",
                    badgeText = "Photo Picker",
                    icon = Icons.Filled.PhotoLibrary,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_print_photo_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showPhotoPickerSheet = true
                    },
                )

                ThumbActionCard(
                    title = "Cetak Halaman Web",
                    subtitle = "Tempel tautan artikel atau tiket untuk dirapikan",
                    badgeText = "Tanpa Iklan",
                    icon = Icons.Filled.Language,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_print_web_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showWebUrlDialog = true
                    },
                )

                ThumbActionCard(
                    title = "Cetak Massal (Antrean)",
                    subtitle = "Gabung beberapa PDF, foto, dan resi lalu cetak berurutan",
                    badgeText = if (batchQueueCount > 0) "$batchQueueCount antre" else "Multi-File",
                    icon = Icons.Filled.Queue,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    minHeight = accessibility.minButtonHeight.coerceAtLeast(80.dp),
                    testTag = "home_batch_print_card",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenBatchQueue()
                    },
                )
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = "Lanjutkan Terakhir",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            ResumeLastSection(
                document = uiState.lastResumeDocument,
                onResume = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onResumeLastDocument()
                },
            )

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDocumentPickerSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showDocumentPickerSheet = false },
            sheetState = sheetState,
        ) {
            DocumentSourceSheetContent(
                onPickDeviceFile = {
                    showDocumentPickerSheet = false
                    documentPickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/msword",
                            "application/vnd.ms-excel",
                        ),
                    )
                },
                onPickDemo = { demo ->
                    showDocumentPickerSheet = false
                    onOpenDemoDocument(demo)
                },
                onClose = { showDocumentPickerSheet = false },
            )
        }
    }

    if (showPhotoPickerSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showPhotoPickerSheet = false },
            sheetState = sheetState,
        ) {
            PhotoSourceSheetContent(
                onPickFromGallery = {
                    showPhotoPickerSheet = false
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onPickDemoPhoto = {
                    showPhotoPickerSheet = false
                    onOpenDemoDocument(DemoDocuments.foto4x6)
                },
                onClose = { showPhotoPickerSheet = false },
            )
        }
    }

    if (showWebUrlDialog) {
        WebUrlInputDialog(
            onDismiss = { showWebUrlDialog = false },
            onConfirmUrl = { url, cleanReaderMode ->
                showWebUrlDialog = false
                onOpenWebUrl(url, cleanReaderMode)
            },
        )
    }
}

@Composable
private fun ThumbActionCard(
    title: String,
    subtitle: String,
    badgeText: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    minHeight: Dp,
    testTag: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = contentColor.copy(alpha = 0.12f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(12.dp)
                        .size(28.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = contentColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.85f),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun ResumeLastSection(
    document: PrintDocument?,
    onResume: () -> Unit,
) {
    val accessibility = LocalAccessibilityConfig.current
    if (document == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WarmEmptyResumeIllustration(
                    modifier = Modifier.size(84.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Meja Kerja Masih Bersih",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Dokumen atau foto terakhir yang Anda buka akan tampil di sini agar mudah dilanjutkan kapan saja.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_resume_card"),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Icon(
                            imageVector = when (document.sourceType) {
                                DocumentSourceType.DOCUMENT -> Icons.Filled.Description
                                DocumentSourceType.PHOTO -> Icons.Filled.PhotoLibrary
                                DocumentSourceType.WEB -> Icons.Filled.Language
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = document.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${document.sourceLabel} • ${document.pageCount} halaman",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("home_resume_button"),
                ) {
                    Text("Lanjut ke Pratinjau")
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                    )
                }
            }
        }
    }
}
