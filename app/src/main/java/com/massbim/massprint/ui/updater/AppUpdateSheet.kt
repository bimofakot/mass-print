package com.massbim.massprint.ui.updater

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.massbim.massprint.core.ui.theme.CobaltPrintBlue
import com.massbim.massprint.core.ui.theme.CrispTeal
import com.massbim.massprint.core.ui.theme.JetBrainsMonoFontFamily
import com.massbim.massprint.core.ui.theme.LocalAccessibilityConfig
import com.massbim.massprint.core.ui.theme.WarmPaperAmber
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.updater.AppUpdatePhase
import com.massbim.massprint.updater.AppUpdateUiState
import com.massbim.massprint.updater.GitHubAppUpdater
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppUpdateModalSheet(
    updateState: AppUpdateUiState,
    onCheckUpdates: () -> Unit,
    onStartDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenFallbackInstaller: () -> Unit,
    onResumeCheckPermission: () -> Unit,
    onConsumePendingConfirmIntent: () -> Unit,
    onOpenChangelog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val accessibility = LocalAccessibilityConfig.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    LifecycleResumeEffect(Unit) {
        onResumeCheckPermission()
        onPauseOrDispose {}
    }

    LaunchedEffect(updateState.pendingConfirmIntent) {
        val intent = updateState.pendingConfirmIntent ?: return@LaunchedEffect
        try { context.startActivity(intent) } catch (_: Throwable) {}
        onConsumePendingConfirmIntent()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("app_update_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Decorative Cobalt -> Teal header banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.linearGradient(listOf(CobaltPrintBlue, CrispTeal)),
                        shape = RoundedCornerShape(18.dp),
                    )
                    .padding(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.2f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pembaruan Aplikasi Mass Print",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "Versi terpasang: v${updateState.currentVersionName} (Kode ${updateState.currentVersionCode})",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }
            }

            when (updateState.phase) {
                AppUpdatePhase.IDLE, AppUpdatePhase.UP_TO_DATE -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = CrispTeal,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (updateState.phase == AppUpdatePhase.UP_TO_DATE) {
                                        "Anda Sudah Memakai Versi Terbaru"
                                    } else {
                                        "Siap Memeriksa Pembaruan Resmi"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = updateState.statusMessage.ifBlank {
                                        "Mass Print mengambil berkas APK resmi langsung dari GitHub Releases dengan pemeriksaan keamanan SHA-256."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onCheckUpdates,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("updater_check_now_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Cek Pembaruan Sekarang")
                    }
                }

                AppUpdatePhase.CHECKING -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            LoadingIndicator(modifier = Modifier.size(36.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Memeriksa Rilis GitHub...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Mengambil metadata version.json dari GitHub Releases.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                AppUpdatePhase.UPDATE_AVAILABLE -> {
                    val remote = updateState.remoteRelease
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("updater_available_card"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        ),
                        border = BorderStroke(1.dp, CrispTeal.copy(alpha = 0.55f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Filled.NewReleases, contentDescription = null, tint = CrispTeal)
                                Text(
                                    text = "Tersedia Versi Baru v${remote?.versionName ?: ""}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            val changelog = remote?.changelogId
                            if (!changelog.isNullOrBlank()) {
                                Text(
                                    text = changelog,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = null,
                                    tint = CrispTeal,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Dilindungi verifikasi integritas SHA-256 otomatis",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onStartDownloadAndInstall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("updater_download_install_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Unduh & Pasang Sekarang")
                    }
                }

                AppUpdatePhase.DOWNLOADING -> {
                    val percent = (updateState.downloadProgress * 100).roundToInt()
                    val downloadedLabel = GitHubAppUpdater.formatByteSize(updateState.downloadedBytes)
                    val totalLabel = if (updateState.totalBytes > 0L) {
                        " / ${GitHubAppUpdater.formatByteSize(updateState.totalBytes)}"
                    } else {
                        ""
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = updateState.statusMessage,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            LinearWavyProgressIndicator(
                                progress = { updateState.downloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("updater_download_progress"),
                            )
                            Text(
                                text = "$percent% • $downloadedLabel$totalLabel",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("updater_cancel_download_button"),
                    ) {
                        Text("Batalkan Unduhan")
                    }
                }

                AppUpdatePhase.VERIFYING, AppUpdatePhase.INSTALLING, AppUpdatePhase.PENDING_USER_ACTION -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            LoadingIndicator(modifier = Modifier.size(36.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (updateState.phase) {
                                        AppUpdatePhase.VERIFYING -> "Memeriksa Keaslian APK..."
                                        AppUpdatePhase.PENDING_USER_ACTION -> "Menunggu Konfirmasi Anda"
                                        else -> "Memasang Pembaruan..."
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = updateState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (updateState.phase == AppUpdatePhase.PENDING_USER_ACTION ||
                        updateState.phase == AppUpdatePhase.INSTALLING
                    ) {
                        OutlinedButton(
                            onClick = onOpenFallbackInstaller,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = accessibility.minButtonHeight)
                                .testTag("updater_fallback_install_button"),
                        ) {
                            Icon(Icons.Filled.InstallMobile, contentDescription = null)
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Buka Pemasang Sistem (Alternatif)")
                        }
                    }
                }

                AppUpdatePhase.NEEDS_INSTALL_PERMISSION -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("updater_permission_card"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ),
                        border = BorderStroke(1.dp, WarmPaperAmber.copy(alpha = 0.6f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = WarmPaperAmber)
                                Text(
                                    text = "Perlu Izin Pasang Aplikasi",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = "Berkas APK sudah terverifikasi aman (SHA-256 cocok). Ketuk tombol di bawah, lalu aktifkan \"Izinkan dari sumber ini\" untuk Mass Print agar pemasangan dapat dilanjutkan.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    Button(
                        onClick = onOpenInstallPermissionSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight)
                            .testTag("updater_open_permission_button"),
                    ) {
                        Icon(Icons.Filled.InstallMobile, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Buka Pengaturan Izin Pasang")
                    }

                    OutlinedButton(
                        onClick = onRetryInstall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = accessibility.minButtonHeight),
                    ) {
                        Text("Sudah Diizinkan, Pasang Sekarang")
                    }
                }

                AppUpdatePhase.INSTALLED -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = CrispTeal)
                            Text(
                                text = updateState.statusMessage,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                AppUpdatePhase.ERROR -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Pembaruan Belum Berhasil",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = updateState.errorMessage ?: "Terjadi kesalahan saat memeriksa atau mengunduh pembaruan.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (updateState.remoteRelease != null && updateState.hasUpdateAvailable) {
                                    onStartDownloadAndInstall()
                                } else {
                                    onCheckUpdates()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight)
                                .testTag("updater_retry_button"),
                        ) {
                            Text("Coba Lagi")
                        }
                        OutlinedButton(
                            onClick = {
                                val browserIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("${AppVersionInfo.GITHUB_REPO_URL}/releases/latest"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                try { context.startActivity(browserIntent) } catch (_: Throwable) {}
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = accessibility.minButtonHeight),
                        ) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Buka GitHub")
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onOpenChangelog()
                    },
                    modifier = Modifier
                        .heightIn(min = accessibility.minButtonHeight)
                        .testTag("updater_open_changelog_button"),
                ) {
                    Text("Catatan Versi (Apa yang Baru)")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = accessibility.minButtonHeight),
                ) {
                    Text("Tutup")
                }
            }
        }
    }
}
