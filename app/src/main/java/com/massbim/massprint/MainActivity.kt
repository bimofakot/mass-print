package com.massbim.massprint

import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massbim.massprint.core.ui.adaptive.LocalAdaptiveLayout
import com.massbim.massprint.core.ui.adaptive.rememberAdaptiveLayout
import com.massbim.massprint.core.ui.theme.MassPrintTheme
import com.massbim.massprint.core.workspace.AppServices
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.MassPrintViewModel
import com.massbim.massprint.core.workspace.PreviewViewModel
import com.massbim.massprint.scanner.ScanViewModel
import com.massbim.massprint.studio.StudioViewModel
import com.massbim.massprint.ui.navigation.MassPrintAppShell

class MainActivity : ComponentActivity() {

    private val viewModel: MassPrintViewModel by viewModels()
    private val previewViewModel: PreviewViewModel by viewModels()
    private val studioViewModel: StudioViewModel by viewModels()
    private val scanViewModel: ScanViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        CrashRecoveryManager.install(
            context = applicationContext,
            appName = "MassPrint",
            versionName = AppVersionInfo.resolveVersionName(applicationContext),
            versionCode = AppVersionInfo.resolveVersionCode(applicationContext),
        )
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val adaptiveLayout = rememberAdaptiveLayout(windowSizeClass.widthSizeClass)
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            CompositionLocalProvider(LocalAdaptiveLayout provides adaptiveLayout) {
                MassPrintTheme(
                    themeMode = uiState.preferences.themeMode,
                    dynamicColor = uiState.preferences.dynamicColor,
                    elderlyMode = uiState.preferences.elderlyMode,
                ) {
                    MassPrintAppShell(
                        viewModel = viewModel,
                        previewViewModel = previewViewModel,
                        studioViewModel = studioViewModel,
                        scanViewModel = scanViewModel,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        val action = incoming.action ?: return
        if (action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            viewModel.refreshUsbPrinters()
            AppServices.esclScannerManager(this).refreshUsbScanners()
            incoming.action = null
            return
        }
        val uris = extractUrisFromIntent(incoming)
        if (uris.isEmpty()) return

        val mime = incoming.type.orEmpty().lowercase()
        val sourceHint = if (mime.startsWith("image/")) {
            DocumentSourceType.PHOTO
        } else {
            DocumentSourceType.DOCUMENT
        }

        if (action == Intent.ACTION_SEND_MULTIPLE && uris.size > 1) {
            // Multiple shared files enter the sequential Batch Print Queue individually
            viewModel.enqueueDeviceUrisToBatch(
                uris = uris,
                sourceType = sourceHint,
                openBatchScreen = true,
            )
            incoming.action = null
        } else if (action == Intent.ACTION_SEND ||
            action == Intent.ACTION_SEND_MULTIPLE ||
            action == Intent.ACTION_VIEW
        ) {
            // Immediately copy stream(s) on IO coroutine before temporary URI permissions expire
            viewModel.openDeviceUris(
                uris = uris,
                sourceType = sourceHint,
            )
            // Clear action so configuration changes don't re-import the same intent
            incoming.action = null
        }
    }

    private fun extractUrisFromIntent(intent: Intent): List<Uri> {
        val result = linkedSetOf<Uri>()
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { result.add(it) }
            }
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.let { result.add(it) }
                intent.data?.let { result.add(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.let { result.addAll(it) }
            }
        }
        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { result.add(it) }
            }
        }
        return result.toList()
    }
}
