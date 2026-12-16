package com.massprint.massbim.ui.report

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.massprint.massbim.core.crash.CrashRecoveryReport
import com.massprint.massbim.core.ui.theme.LocalAccessibilityConfig
import com.massprint.massbim.core.workspace.AppServices
import com.massprint.massbim.core.workspace.AppVersionInfo
import com.massprint.massbim.printer.oem.OemQuirkManager
import com.massprint.massbim.printer.transport.HardwareDiscoveryState
import com.massprint.massbim.report.BugReportRepository
import com.massprint.massbim.report.BugReportSubmissionRequest
import com.massprint.massbim.report.BugReportSubmitOutcome
import com.massprint.massbim.report.BugReportTemplates
import com.massprint.massbim.report.BugReportValidationResult
import com.massprint.massbim.report.CompressedBugAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BugReportScreen(
    discoveryState: HardwareDiscoveryState,
    cachedDriverCount: Int,
    cacheSizeLabel: String,
    pendingCrashReport: CrashRecoveryReport?,
    lastSentAtMillis: Long,
    defaultReplyEmail: String,
    prefillCrashTemplate: Boolean = false,
    onRecordBugReportSent: (replyEmail: String, sentAtMillis: Long, clearedCrash: Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val accessibility = LocalAccessibilityConfig.current
    val scope = rememberCoroutineScope()
    val repository = remember { AppServices.bugReportRepository(context) }

    val initialTemplate = remember(prefillCrashTemplate, pendingCrashReport) {
        if (prefillCrashTemplate || pendingCrashReport != null) {
            BugReportTemplates.all.firstOrNull { it.id == "app_crash" } ?: BugReportTemplates.all.first()
        } else {
            BugReportTemplates.all.first()
        }
    }

    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    val descriptionState = rememberTextFieldState(
        initialText = if (prefillCrashTemplate) initialTemplate.starterText else "",
    )
    val replyEmailState = rememberTextFieldState(initialText = defaultReplyEmail)
    var includeDiagnostics by remember { mutableStateOf(true) }
    var includeCrashLog by remember(pendingCrashReport) { mutableStateOf(pendingCrashReport != null) }

    val attachments = remember { mutableStateListOf<CompressedBugAttachment>() }
    var isCompressingImages by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var recommendEmailFallback by remember { mutableStateOf(false) }
    var submitSuccessMessage by remember { mutableStateOf<String?>(null) }

    var cooldownRemainingSec by remember(lastSentAtMillis) {
        mutableIntStateOf(BugReportRepository.calculateRemainingCooldownSec(lastSentAtMillis))
    }

    LaunchedEffect(lastSentAtMillis) {
        while (true) {
            val remaining = BugReportRepository.calculateRemainingCooldownSec(lastSentAtMillis)
            cooldownRemainingSec = remaining
            if (remaining <= 0) break
            delay(1000L)
        }
    }

    val currentMessageText by remember {
        derivedStateOf { descriptionState.text.toString() }
    }
    val wordCount by remember {
        derivedStateOf { BugReportRepository.countWords(currentMessageText) }
    }

    val diagnosticsSummary = remember(discoveryState, cachedDriverCount, cacheSizeLabel, pendingCrashReport) {
        OemQuirkManager.buildFullDiagnosticsReport(
            usbPrinters = discoveryState.usbPrinters,
            bluetoothPrinters = discoveryState.bluetoothPrinters,
            wifiPrinters = discoveryState.wifiPrinters,
            cachedDriverCount = cachedDriverCount,
            workspaceCacheLabel = cacheSizeLabel,
            hasCrashReport = pendingCrashReport != null,
            versionName = AppVersionInfo.resolveVersionName(context),
            versionCode = AppVersionInfo.resolveVersionCode(context),
        )
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(BugReportRepository.MAX_IMAGES),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isCompressingImages = true
            val remainingSlots = (BugReportRepository.MAX_IMAGES - attachments.size).coerceAtLeast(0)
            uris.take(remainingSlots).forEachIndexed { idx, uri ->
                val compressed = repository.compressUriAttachment(
                    context = context,
                    uri = uri,
                    displayNameHint = "lampiran_${attachments.size + idx + 1}.jpg",
                )
                if (compressed != null) {
                    attachments.add(compressed)
                }
            }
            isCompressingImages = false
        }
    }

    fun buildRequest(): BugReportSubmissionRequest {
        return BugReportSubmissionRequest(
            categoryLabel = selectedTemplate.chipLabel,
            message = descriptionState.text.toString(),
            replyEmail = replyEmailState.text.toString().trim(),
            includeDeviceAndPrinterInfo = includeDiagnostics,
            deviceAndPrinterSummary = diagnosticsSummary,
            includeCrashLog = includeCrashLog && pendingCrashReport != null,
            crashLogText = pendingCrashReport?.summaryText,
            attachments = attachments.toList(),
            versionName = AppVersionInfo.resolveVersionName(context),
            versionCode = AppVersionInfo.resolveVersionCode(context),
        )
    }

    fun launchEmailFallback(req: BugReportSubmissionRequest) {
        val intent = BugReportRepository.buildFallbackEmailIntent(context, req)
        runCatching {
            context.startActivity(android.content.Intent.createChooser(intent, "Kirim Laporan via Email"))
        }.onFailure {
            onShowMessage("Tidak ditemukan aplikasi email. Kirim manual ke ${AppVersionInfo.SUPPORT_EMAIL}.")
        }
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Laporkan Masalah / Saran",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Ceritakan kendala Anda (minimal 10 kata). Laporan dikirim aman ke report.massbim.my.id atau via email ke ${AppVersionInfo.SUPPORT_EMAIL}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Crash recovery notice if last_crash.txt exists
            if (pendingCrashReport != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crash_recovery_notice_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Log Crash Terakhir Ditemukan",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Ringkasan error terakhir siap dilampirkan otomatis tanpa data pribadi dokumen Anda.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Switch(
                            checked = includeCrashLog,
                            onCheckedChange = { includeCrashLog = it },
                        )
                    }
                }
            }

            // Quick template chips
            Text(
                text = "Pilih Topik Cepat",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BugReportTemplates.all.forEach { template ->
                    val isSelected = selectedTemplate.id == template.id
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            selectedTemplate = template
                            val current = descriptionState.text.toString().trim()
                            val isStarterOrEmpty = current.isEmpty() ||
                                BugReportTemplates.all.any { current == it.starterText.trim() }
                            if (isStarterOrEmpty) {
                                descriptionState.setTextAndPlaceCursorAtEnd(template.starterText)
                            }
                        },
                        label = { Text(template.chipLabel) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bug_template_chip_${template.id}"),
                    )
                }
            }

            // Description input with 10-word counter
            OutlinedTextField(
                state = descriptionState,
                label = { Text("Ceritakan kendala atau saran Anda") },
                placeholder = { Text("Contoh: Saat mencetak surat F4 ke Epson L350 lewat kabel OTG, hasil halaman 2 terpotong...") },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 8),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bug_report_message_input"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (wordCount >= BugReportRepository.MIN_WORDS) {
                        "Deskripsi sudah memenuhi syarat ($wordCount kata)"
                    } else {
                        "Minimal ${BugReportRepository.MIN_WORDS} kata ($wordCount/${BugReportRepository.MIN_WORDS} kata)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (wordCount >= BugReportRepository.MIN_WORDS) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("bug_report_word_count_label"),
                )
                if (cooldownRemainingSec > 0) {
                    Text(
                        text = "Jeda kirim ulang: ${cooldownRemainingSec}d",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            // Optional reply email
            OutlinedTextField(
                state = replyEmailState,
                label = { Text("Email Balasan (opsional)") },
                placeholder = { Text("nama@contoh.com") },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bug_report_email_input"),
            )

            // Photo attachments (max 3 via PickVisualMedia)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Foto / Tangkapan Layar (${attachments.size}/${BugReportRepository.MAX_IMAGES})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Otomatis dikompresi <= 500 KB (maks 1080 px) tanpa izin galeri luas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    enabled = attachments.size < BugReportRepository.MAX_IMAGES && !isCompressingImages,
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                        .testTag("bug_report_add_photo_button"),
                ) {
                    if (isCompressingImages) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    }
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Tambah Foto")
                }
            }

            if (attachments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    attachments.forEach { att ->
                        AttachmentPreviewRow(
                            attachment = att,
                            onRemove = {
                                attachments.remove(att)
                                repository.cleanupAttachments(listOf(att))
                            },
                        )
                    }
                }
            }

            // Toggle device + printer metadata
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Sertakan info perangkat & printer",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Membantu mengecek seri HP, Android API, & VID/PID printer tanpa nama file pribadi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = includeDiagnostics,
                        onCheckedChange = { includeDiagnostics = it },
                    )
                }
            }

            AnimatedVisibility(visible = submitSuccessMessage != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = submitSuccessMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = feedbackMessage != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = feedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        if (recommendEmailFallback) {
                            OutlinedButton(
                                onClick = { launchEmailFallback(buildRequest()) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                                    .testTag("bug_report_email_fallback_button"),
                            ) {
                                Icon(Icons.Filled.Email, contentDescription = null)
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Kirim via Aplikasi Email (${AppVersionInfo.SUPPORT_EMAIL})")
                            }
                        }
                    }
                }
            }

            // Submit button
            Button(
                onClick = {
                    val req = buildRequest()
                    val validation = BugReportRepository.validateReportInput(
                        message = req.message,
                        replyEmail = req.replyEmail,
                        attachmentCount = req.attachments.size,
                    )
                    if (validation is BugReportValidationResult.Invalid) {
                        feedbackMessage = validation.message
                        recommendEmailFallback = false
                        return@Button
                    }
                    if (cooldownRemainingSec > 0) {
                        feedbackMessage = "Mohon tunggu ${cooldownRemainingSec} detik sebelum mengirim laporan berikutnya."
                        recommendEmailFallback = false
                        return@Button
                    }
                    scope.launch {
                        isSubmitting = true
                        feedbackMessage = null
                        submitSuccessMessage = null
                        recommendEmailFallback = false
                        when (val outcome = repository.submitReport(req)) {
                            is BugReportSubmitOutcome.Sent -> {
                                val sentAt = System.currentTimeMillis()
                                val sentCopy = attachments.toList()
                                attachments.clear()
                                repository.cleanupAttachments(sentCopy)
                                onRecordBugReportSent(req.replyEmail, sentAt, req.includeCrashLog)
                                submitSuccessMessage = outcome.serverMessage
                                descriptionState.setTextAndPlaceCursorAtEnd("")
                            }
                            is BugReportSubmitOutcome.Failed -> {
                                feedbackMessage = outcome.message
                                recommendEmailFallback = outcome.recommendEmailFallback
                            }
                        }
                        isSubmitting = false
                    }
                },
                enabled = !isSubmitting && cooldownRemainingSec == 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                    .testTag("bug_report_submit_button"),
            ) {
                if (isSubmitting) {
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Mengirim Laporan...")
                } else if (cooldownRemainingSec > 0) {
                    Text("Tunggu ${cooldownRemainingSec}d untuk Kirim Lagi")
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Kirim Laporan Sekarang")
                }
            }

            // Always available direct email option
            OutlinedButton(
                onClick = {
                    val req = buildRequest()
                    if (BugReportRepository.countWords(req.message) < BugReportRepository.MIN_WORDS) {
                        feedbackMessage = "Mohon tulis minimal ${BugReportRepository.MIN_WORDS} kata terlebih dahulu sebelum membuka email."
                        return@OutlinedButton
                    }
                    launchEmailFallback(req)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = accessibility.minButtonHeight.coerceAtLeast(48.dp))
                    .testTag("bug_report_direct_email_button"),
            ) {
                Icon(Icons.Filled.Email, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Atau Kirim Langsung ke ${AppVersionInfo.SUPPORT_EMAIL}")
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun AttachmentPreviewRow(
    attachment: CompressedBugAttachment,
    onRemove: () -> Unit,
) {
    var thumbnail by remember(attachment.id) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    LaunchedEffect(attachment.file.absolutePath) {
        thumbnail = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(attachment.file.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val bmp = thumbnail
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = attachment.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val sizeKb = (attachment.sizeBytes / 1024L).coerceAtLeast(1L)
                Text(
                    text = "${attachment.widthPx}×${attachment.heightPx} px • $sizeKb KB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag("remove_attachment_${attachment.id}"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Hapus lampiran ${attachment.displayName}",
                )
            }
        }
    }
}
