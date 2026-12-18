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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.massbim.massprint.studio.KtpArrangement
import com.massbim.massprint.studio.PasFotoSize
import com.massbim.massprint.studio.StudioLayoutCalculator
import com.massbim.massprint.studio.StudioSourceInput
import com.massbim.massprint.studio.StudioUiState
import com.massbim.massprint.studio.StudioViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun KtpStudioScreen(
    studioState: StudioUiState,
    viewModel: StudioViewModel,
    onGeneratedPdfReady: (PrintDocument) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    val ktp = studioState.ktp

    val frontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.setKtpSource(isBack = false, source = StudioSourceInput.DeviceUri(uri, "Sisi Depan"))
        }
    }

    val backPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.setKtpSource(isBack = true, source = StudioSourceInput.DeviceUri(uri, "Sisi Belakang"))
        }
    }

    val activeSource = if (ktp.editingBackSide) ktp.backSource else ktp.frontSource
    val activeTransform = if (ktp.editingBackSide) ktp.backTransform else ktp.frontTransform
    val previewBitmap = rememberStudioPreviewBitmap(
        source = activeSource,
        isFrontKtpSample = !ktp.editingBackSide,
    )

    fun launchActivePicker() {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (ktp.editingBackSide) {
            backPicker.launch(request)
        } else {
            frontPicker.launch(request)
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Cetak KTP / Kartu Bolak-Balik",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Geser, zoom, atau putar 90° sisi depan & belakang. Hasil otomatis ditata presisi 85,6 × 53,98 mm pada 1 lembar A4.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Switcher Sisi Depan / Sisi Belakang
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                listOf(false to "Sisi Depan", true to "Sisi Belakang").forEachIndexed { index, (isBack, label) ->
                    val selected = ktp.editingBackSide == isBack
                    val hasSource = if (isBack) ktp.backSource != null else ktp.frontSource != null
                    ToggleButton(
                        checked = selected,
                        onCheckedChange = { viewModel.setKtpSide(isBack) },
                        shapes = if (index == 0) {
                            ButtonGroupDefaults.connectedLeadingButtonShapes()
                        } else {
                            ButtonGroupDefaults.connectedTrailingButtonShapes()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .semantics { role = Role.RadioButton }
                            .testTag(if (isBack) "ktp_tab_back" else "ktp_tab_front"),
                    ) {
                        if (hasSource) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                        }
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            InteractivePhotoFrameBox(
                previewBitmap = previewBitmap,
                targetAspectRatio = StudioLayoutCalculator.KTP_WIDTH_MM / StudioLayoutCalculator.KTP_HEIGHT_MM,
                transform = activeTransform,
                emptyHint = if (ktp.editingBackSide) {
                    "Opsional: pilih foto sisi belakang kartu"
                } else {
                    "Pilih foto sisi depan KTP, SIM, atau kartu anggota"
                },
                frameBadgeLabel = if (ktp.editingBackSide) "Belakang • 85,6×53,98 mm" else "Depan • 85,6×53,98 mm",
                onTransformChange = { updater ->
                    viewModel.updateKtpTransform(ktp.editingBackSide, updater)
                },
                onPickImageClick = ::launchActivePicker,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = ::launchActivePicker,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("ktp_pick_photo_button"),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(if (ktp.editingBackSide) "Pilih Foto Belakang" else "Pilih Foto Depan")
                }

                AssistChip(
                    onClick = {
                        viewModel.setKtpSource(
                            isBack = ktp.editingBackSide,
                            source = StudioSourceInput.SampleBuiltin("Contoh Kartu"),
                        )
                    },
                    label = { Text("Kartu Contoh") },
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("ktp_sample_chip"),
                )
            }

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
                        text = "Tata Letak di Lembar A4",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                        val arrangements = KtpArrangement.entries
                        arrangements.forEachIndexed { idx, arr ->
                            ToggleButton(
                                checked = ktp.arrangement == arr,
                                onCheckedChange = { viewModel.setKtpArrangement(arr) },
                                shapes = if (idx == 0) {
                                    ButtonGroupDefaults.connectedLeadingButtonShapes()
                                } else {
                                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = accessibility.minButtonHeight)
                                    .semantics { role = Role.RadioButton }
                                    .testTag("ktp_arrangement_${arr.name}"),
                            ) {
                                Text(arr.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .clickable { viewModel.setKtpCropMarks(!ktp.includeCropMarks) }
                            .testTag("ktp_crop_marks_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tampilkan Garis Potong",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Tanda siku di tiap sudut untuk memudahkan pengguntingan",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = ktp.includeCropMarks,
                            onCheckedChange = viewModel::setKtpCropMarks,
                        )
                    }
                }
            }

            Button(
                onClick = { viewModel.generateKtpPdf(onGeneratedPdfReady) },
                enabled = ktp.frontSource != null && !studioState.isGeneratingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight)
                    .testTag("ktp_generate_pdf_button"),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Buat PDF A4 & Pratinjau")
            }
        }
    }
}

@Composable
fun PasFotoStudioScreen(
    studioState: StudioUiState,
    viewModel: StudioViewModel,
    onGeneratedPdfReady: (PrintDocument) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityConfig.current
    val pf = studioState.pasFoto

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.setPasFotoSource(StudioSourceInput.DeviceUri(uri, "Pas Foto"))
        }
    }

    val previewBitmap = rememberStudioPreviewBitmap(
        source = pf.photoSource,
        isPasFotoSample = true,
    )

    val gridSpec = remember(pf.size, pf.count, pf.includeCropMarks) {
        StudioLayoutCalculator.calculatePasFotoGridLayout(
            size = pf.size,
            count = pf.count,
            includeCropMarks = pf.includeCropMarks,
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
                text = "Pas Foto Otomatis",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Bingkai menyesuaikan rasio ukuran foto secara otomatis lalu menyusun kisi rapi di kertas A4.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ButtonGroup ukuran 2x3, 3x4, 4x6 cm
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val sizes = PasFotoSize.entries
                sizes.forEachIndexed { index, sizeOption ->
                    ToggleButton(
                        checked = pf.size == sizeOption,
                        onCheckedChange = { viewModel.setPasFotoSize(sizeOption) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            sizes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = accessibility.minButtonHeight)
                            .semantics { role = Role.RadioButton }
                            .testTag("pas_foto_size_${sizeOption.name}"),
                    ) {
                        Text(sizeOption.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            InteractivePhotoFrameBox(
                previewBitmap = previewBitmap,
                targetAspectRatio = pf.size.aspectRatio,
                transform = pf.transform,
                emptyHint = "Pilih foto wajah dari galeri untuk dipotong ke ukuran ${pf.size.label}",
                frameBadgeLabel = "Rasio ${pf.size.label}",
                onTransformChange = viewModel::updatePasFotoTransform,
                onPickImageClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("pas_foto_pick_button"),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Pilih Foto Galeri")
                }

                AssistChip(
                    onClick = {
                        viewModel.setPasFotoSource(StudioSourceInput.SampleBuiltin("Pas Foto Contoh"))
                    },
                    label = { Text("Foto Contoh") },
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("pas_foto_sample_chip"),
                )
            }

            // SliderState jumlah (1-12)
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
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
                        Text(
                            text = "Jumlah Foto per Cetak",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.setPasFotoCount(pf.count - 1) },
                                    enabled = pf.count > 1,
                                    modifier = Modifier.testTag("pas_foto_count_minus"),
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Kurangi jumlah")
                                }
                                Text(
                                    text = "${pf.count} lembar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                IconButton(
                                    onClick = { viewModel.setPasFotoCount(pf.count + 1) },
                                    enabled = pf.count < 12,
                                    modifier = Modifier.testTag("pas_foto_count_plus"),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Tambah jumlah")
                                }
                            }
                        }
                    }

                    val countSliderState = rememberSliderState(
                        value = pf.count.toFloat(),
                        steps = 10,
                        trackRange = 1f..12f,
                    )
                    LaunchedEffect(pf.count) {
                        if (abs(countSliderState.value - pf.count.toFloat()) > 0.1f) {
                            countSliderState.value = pf.count.toFloat()
                        }
                    }
                    Slider(
                        state = countSliderState,
                        onValueChange = { newVal ->
                            val rounded = newVal.roundToInt().coerceIn(1, 12)
                            countSliderState.value = rounded.toFloat()
                            viewModel.setPasFotoCount(rounded)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pas_foto_count_slider"),
                    )

                    Text(
                        text = "Tata letak otomatis: ${gridSpec.columns} kolom × ${gridSpec.rows} baris pada ${gridSpec.totalPages} lembar A4",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    PasFotoGridMiniPreview(spec = gridSpec)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .clickable { viewModel.setPasFotoCropMarks(!pf.includeCropMarks) }
                            .testTag("pas_foto_crop_marks_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Garis Potong Sudut",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Switch(
                            checked = pf.includeCropMarks,
                            onCheckedChange = viewModel::setPasFotoCropMarks,
                        )
                    }
                }
            }

            Button(
                onClick = { viewModel.generatePasFotoPdf(onGeneratedPdfReady) },
                enabled = pf.photoSource != null && !studioState.isGeneratingPdf,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight)
                    .testTag("pas_foto_generate_pdf_button"),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Buat PDF Kisi & Pratinjau")
            }
        }
    }
}
