package com.massprint.massbim

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.massprint.massbim.core.ui.adaptive.LocalAdaptiveLayout
import com.massprint.massbim.core.ui.adaptive.rememberAdaptiveLayout
import com.massprint.massbim.core.ui.components.MassPrintTopBar
import com.massprint.massbim.core.ui.components.MiniBrandMark
import com.massprint.massbim.core.ui.theme.MassPrintTheme
import com.massprint.massbim.core.workspace.DocumentSourceType
import com.massprint.massbim.core.workspace.MassPrintViewModel
import com.massprint.massbim.ui.history.PrintHistoryScreen
import com.massprint.massbim.ui.home.HomeHubScreen
import com.massprint.massbim.ui.navigation.AppRoutes
import com.massprint.massbim.ui.navigation.AppTab
import com.massprint.massbim.ui.preview.PdfPasswordDialog
import com.massprint.massbim.ui.preview.PrintPreviewScreen
import com.massprint.massbim.ui.settings.SettingsModalSheet
import com.massprint.massbim.ui.settings.UpdatesInfoDialog
import com.massprint.massbim.ui.studio.PrintToolsScreen

class MainActivity : ComponentActivity() {

    private val viewModel: MassPrintViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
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
                    MassPrintAppShell(viewModel = viewModel)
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
        val uris = extractUrisFromIntent(incoming)
        if (uris.isEmpty()) return

        val mime = incoming.type.orEmpty().lowercase()
        val sourceHint = if (mime.startsWith("image/")) {
            DocumentSourceType.PHOTO
        } else {
            DocumentSourceType.DOCUMENT
        }

        if (action == Intent.ACTION_SEND ||
            action == Intent.ACTION_SEND_MULTIPLE ||
            action == Intent.ACTION_VIEW
        ) {
            // Immediately copy stream(s) on IO coroutine before temporary URI permissions expire
            viewModel.openDeviceUris(
                uris = uris,
                sourceType = sourceHint,
                navigateToPreview = true,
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

@Composable
private fun MassPrintAppShell(viewModel: MassPrintViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val adaptive = LocalAdaptiveLayout.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.HOME
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showUpdatesDialog by remember { mutableStateOf(false) }
    var handledPreviewToken by remember { mutableLongStateOf(0L) }

    val homeScrollState = rememberScrollState()
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(state = topAppBarState)

    val isPreviewRoute = currentRoute == AppRoutes.PREVIEW
    val topBarTitle = if (isPreviewRoute) {
        uiState.activeDocument.title
    } else {
        "Mass Print"
    }

    fun navigateToTab(tab: AppTab) {
        navController.navigate(tab.route) {
            popUpTo(AppRoutes.HOME) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateToPreview() {
        navController.navigate(AppRoutes.PREVIEW) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(uiState.pendingPreviewNavToken) {
        val token = uiState.pendingPreviewNavToken
        if (token > 0L && token != handledPreviewToken) {
            handledPreviewToken = token
            navigateToPreview()
        }
    }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusBanner()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        if (adaptive.useNavigationRail) {
            NavigationRail(
                modifier = Modifier.fillMaxHeight(),
                header = {
                    MiniBrandMark(
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                    )
                },
            ) {
                AppTab.activeTabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationRailItem(
                        selected = selected,
                        onClick = { navigateToTab(tab) },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("nav_rail_${tab.route}"),
                    )
                }
            }
        }

        Scaffold(
            modifier = Modifier
                .weight(1f)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                MassPrintTopBar(
                    title = topBarTitle,
                    scrollBehavior = scrollBehavior,
                    hasUpdateDot = uiState.hasUnseenUpdateBadge,
                    showBackButton = isPreviewRoute,
                    onBackClick = { navController.popBackStack() },
                    onUpdatesClick = {
                        viewModel.markUpdateChecked()
                        showUpdatesDialog = true
                    },
                    onSettingsClick = {
                        viewModel.refreshCacheSize()
                        showSettingsSheet = true
                    },
                )
            },
            bottomBar = {
                if (!adaptive.useNavigationRail && !isPreviewRoute) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        AppTab.activeTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_bar_${tab.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = AppRoutes.HOME,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(AppRoutes.HOME) {
                    HomeHubScreen(
                        uiState = uiState,
                        scrollState = homeScrollState,
                        onToggleSimulation = viewModel::toggleSimulationMode,
                        onSelectPrinter = viewModel::selectPrinterProfile,
                        onOpenDemoDocument = { doc ->
                            viewModel.openDemoDocument(doc)
                            navigateToPreview()
                        },
                        onOpenDeviceUri = { uri, sourceType ->
                            viewModel.openDeviceUri(uri, sourceType, navigateToPreview = true)
                        },
                        onOpenWebUrl = { url, cleanReaderMode ->
                            viewModel.openWebUrl(url, cleanReaderMode)
                        },
                        onResumeLastDocument = {
                            navigateToPreview()
                        },
                    )
                }

                composable(AppRoutes.TOOLS) {
                    PrintToolsScreen(
                        onOpenSampleInPreview = { doc ->
                            viewModel.openDemoDocument(doc)
                            navigateToPreview()
                        },
                    )
                }

                composable(AppRoutes.HISTORY) {
                    PrintHistoryScreen(
                        history = uiState.history,
                        onClearHistory = viewModel::clearHistory,
                    )
                }

                composable(AppRoutes.PREVIEW) {
                    PrintPreviewScreen(
                        uiState = uiState,
                        onUpdateConfig = viewModel::updateConfig,
                        onApplySmartGuardF4 = viewModel::applySmartGuardF4,
                        onAdjustCopies = viewModel::adjustCopies,
                        onStartPrint = viewModel::startPrint,
                        onContinueDuplexEven = viewModel::continueDuplexEvenPass,
                        onCancelPrint = viewModel::cancelPrintJob,
                        onDismissPrintSheet = viewModel::dismissPrintJobSheet,
                    )
                }
            }
        }
    }

    if (uiState.isConvertingDocument) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Memproses Dokumen") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    Text(
                        text = uiState.conversionMessage.ifBlank { "Menyiapkan berkas..." },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {},
        )
    }

    uiState.pdfPasswordPrompt?.let { prompt ->
        PdfPasswordDialog(
            prompt = prompt,
            isBusy = uiState.isConvertingDocument,
            onSubmitPassword = viewModel::submitPdfPassword,
            onDismiss = viewModel::dismissPdfPasswordPrompt,
        )
    }

    uiState.activeErrorMessage?.let { errorMsg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissErrorDialog,
            icon = {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Berkas Belum Dapat Dibuka") },
            text = {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = viewModel::dismissErrorDialog) {
                    Text("Mengerti")
                }
            },
        )
    }

    if (showSettingsSheet) {
        SettingsModalSheet(
            preferences = uiState.preferences,
            cacheSizeLabel = uiState.cacheSizeLabel,
            onSelectThemeMode = viewModel::setThemeMode,
            onToggleDynamicColor = viewModel::setDynamicColor,
            onToggleElderlyMode = viewModel::setElderlyMode,
            onClearCache = viewModel::clearWorkspaceCacheManual,
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showUpdatesDialog) {
        UpdatesInfoDialog(
            onDismiss = { showUpdatesDialog = false },
        )
    }
}
