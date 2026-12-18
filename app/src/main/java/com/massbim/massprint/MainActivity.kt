package com.massbim.massprint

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
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.material3.TextButton
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massbim.massprint.core.ui.adaptive.LocalAdaptiveLayout
import com.massbim.massprint.core.ui.adaptive.rememberAdaptiveLayout
import com.massbim.massprint.core.ui.components.MassPrintTopBar
import com.massbim.massprint.core.ui.components.MiniBrandMark
import com.massbim.massprint.core.ui.theme.MassPrintTheme
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.core.workspace.DocumentSourceType
import com.massbim.massprint.core.workspace.MassPrintViewModel
import com.massbim.massprint.core.workspace.PreviewViewModel
import com.massbim.massprint.scanner.ScanViewModel
import com.massbim.massprint.studio.StudioViewModel
import com.massbim.massprint.ui.changelog.ChangelogGreetingDialog
import com.massbim.massprint.ui.changelog.ChangelogScreen
import com.massbim.massprint.ui.batch.BatchQueueScreen
import com.massbim.massprint.ui.help.HelpAndDiagnosticsScreen
import com.massbim.massprint.ui.history.PrintHistoryScreen
import com.massbim.massprint.ui.home.HomeHubScreen
import com.massbim.massprint.ui.navigation.AppRoutes
import com.massbim.massprint.ui.navigation.AppTab
import com.massbim.massprint.ui.preview.PdfPasswordDialog
import com.massbim.massprint.ui.preview.PrintPreviewScreen
import com.massbim.massprint.ui.report.BugReportScreen
import com.massbim.massprint.ui.scan.ScanTabScreen
import com.massbim.massprint.ui.settings.SettingsModalSheet
import com.massbim.massprint.ui.studio.KtpStudioScreen
import com.massbim.massprint.ui.studio.NozzleStudioScreen
import com.massbim.massprint.ui.studio.PasFotoStudioScreen
import com.massbim.massprint.ui.studio.PrintToolsScreen
import com.massbim.massprint.ui.studio.ResiStudioScreen
import com.massbim.massprint.ui.updater.AppUpdateModalSheet
import com.massbim.massprint.updater.AppUpdatePhase
import kotlinx.coroutines.launch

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
        if (action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            viewModel.refreshUsbPrinters()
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MassPrintAppShell(
    viewModel: MassPrintViewModel,
    previewViewModel: PreviewViewModel,
    studioViewModel: StudioViewModel,
    scanViewModel: ScanViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val batchQueueState by viewModel.batchQueueState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val previewState by previewViewModel.uiState.collectAsStateWithLifecycle()
    val studioState by studioViewModel.uiState.collectAsStateWithLifecycle()

    val adaptive = LocalAdaptiveLayout.current
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.HOME
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var bugReportPrefillCrash by remember { mutableStateOf(false) }
    var handledPreviewToken by remember { mutableLongStateOf(0L) }

    val homeScrollState = rememberScrollState()
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(state = topAppBarState)

    val isSecondaryRoute = AppRoutes.isSecondaryRoute(currentRoute)
    val topBarTitle = when (currentRoute) {
        AppRoutes.SCAN -> "Scan Dokumen"
        AppRoutes.PREVIEW -> previewState.activeDocument.title
        AppRoutes.BATCH_QUEUE -> "Antrean Cetak Massal"
        AppRoutes.STUDIO_KTP -> "Cetak KTP / Kartu"
        AppRoutes.STUDIO_PAS_FOTO -> "Pas Foto Otomatis"
        AppRoutes.STUDIO_RESI -> "Label Resi Marketplace"
        AppRoutes.STUDIO_NOZZLE -> "Cek Nozzle & Tes"
        AppRoutes.CHANGELOG -> "Apa yang Baru"
        AppRoutes.HELP_DIAGNOSTICS -> "Bantuan & Diagnostik"
        AppRoutes.BUG_REPORT -> "Laporkan Masalah"
        else -> "Mass Print"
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

    fun navigateToSecondary(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(uiState.pendingPreviewDispatch) {
        val dispatch = uiState.pendingPreviewDispatch
        if (dispatch != null && dispatch.token > 0L && dispatch.token != handledPreviewToken) {
            handledPreviewToken = dispatch.token
            previewViewModel.openDocument(
                document = dispatch.document,
                selectedPrinter = uiState.preferences.selectedPrinter,
                overrideConfig = dispatch.overrideConfig,
            )
            viewModel.markPreviewDispatchConsumed()
            navigateToPreview()
        }
    }

    LaunchedEffect(uiState.pendingBatchNavigationToken) {
        if (uiState.pendingBatchNavigationToken > 0L) {
            viewModel.markBatchNavigationConsumed()
            navigateToSecondary(AppRoutes.BATCH_QUEUE)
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
                    showBackButton = isSecondaryRoute,
                    onBackClick = { navController.popBackStack() },
                    onUpdatesClick = {
                        viewModel.markUpdateChecked()
                        if (appUpdateState.phase == AppUpdatePhase.IDLE) {
                            viewModel.checkForAppUpdates(silentIfOffline = false)
                        }
                        showUpdateSheet = true
                    },
                    onSettingsClick = {
                        viewModel.refreshCacheSize()
                        showSettingsSheet = true
                    },
                )
            },
            bottomBar = {
                if (!adaptive.useNavigationRail && !isSecondaryRoute) {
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
                        onSelectPrinter = { profile ->
                            viewModel.selectPrinterProfile(profile)
                            previewViewModel.syncPrinterDefaultPaper(profile)
                        },
                        onRefreshUsbPrinters = viewModel::refreshUsbPrinters,
                        onRequestUsbPermission = viewModel::requestUsbPermission,
                        onLoadBondedBluetooth = viewModel::loadBondedBluetoothPrinters,
                        onScanBluetooth = viewModel::scanBluetoothPrinters,
                        onScanWifi = viewModel::scanWifiPrinters,
                        onAddManualWifi = { host, port, name ->
                            viewModel.addManualWifiPrinter(host, port, name)
                            uiState.selectedHardwarePrinter?.let { previewViewModel.syncHardwarePrinterPaper(it) }
                        },
                        onSelectHardwarePrinter = { hwPrinter ->
                            viewModel.selectHardwarePrinter(hwPrinter)
                            if (!hwPrinter.isUnsupportedGdi) {
                                previewViewModel.syncHardwarePrinterPaper(hwPrinter)
                            }
                        },
                        onOpenDemoDocument = { doc ->
                            viewModel.openDemoDocument(doc)
                        },
                        onOpenDeviceUri = { uri, sourceType ->
                            viewModel.openDeviceUri(uri, sourceType)
                        },
                        onOpenWebUrl = { url, cleanReaderMode ->
                            viewModel.openWebUrl(url, cleanReaderMode)
                        },
                        onResumeLastDocument = {
                            val resumeDoc = uiState.lastResumeDocument
                            if (resumeDoc != null && resumeDoc.id != previewState.activeDocument.id) {
                                previewViewModel.openDocument(
                                    document = resumeDoc,
                                    selectedPrinter = uiState.preferences.selectedPrinter,
                                    showSkeleton = false,
                                )
                            }
                            navigateToPreview()
                        },
                        batchQueueCount = batchQueueState.queuedCount,
                        onOpenBatchQueue = {
                            navigateToSecondary(AppRoutes.BATCH_QUEUE)
                        },
                    )
                }

                composable(AppRoutes.TOOLS) {
                    PrintToolsScreen(
                        onOpenStudioTool = { route ->
                            navController.navigate(route) {
                                launchSingleTop = true
                            }
                        },
                    )
                }

                composable(AppRoutes.STUDIO_KTP) {
                    KtpStudioScreen(
                        studioState = studioState,
                        viewModel = studioViewModel,
                        onGeneratedPdfReady = { doc ->
                            viewModel.openStudioGeneratedDocument(doc)
                        },
                    )
                }

                composable(AppRoutes.STUDIO_PAS_FOTO) {
                    PasFotoStudioScreen(
                        studioState = studioState,
                        viewModel = studioViewModel,
                        onGeneratedPdfReady = { doc ->
                            viewModel.openStudioGeneratedDocument(doc)
                        },
                    )
                }

                composable(AppRoutes.STUDIO_RESI) {
                    ResiStudioScreen(
                        studioState = studioState,
                        viewModel = studioViewModel,
                        onGeneratedPdfReady = { doc ->
                            viewModel.openStudioGeneratedDocument(doc)
                        },
                        onAddResiToBatch = { doc ->
                            viewModel.enqueueDocumentToBatch(doc)
                            navigateToSecondary(AppRoutes.BATCH_QUEUE)
                        },
                    )
                }

                composable(AppRoutes.STUDIO_NOZZLE) {
                    NozzleStudioScreen(
                        studioState = studioState,
                        selectedPrinter = uiState.preferences.selectedPrinter,
                        viewModel = studioViewModel,
                        onGeneratedPdfReady = { doc ->
                            viewModel.openStudioGeneratedDocument(doc)
                        },
                    )
                }

                composable(AppRoutes.HISTORY) {
                    val activePrinterName = uiState.selectedHardwarePrinter
                        ?.takeIf { !uiState.preferences.simulationEnabled && !it.isSimulation }
                        ?.displayName
                        ?: uiState.preferences.selectedPrinter.displayName
                    PrintHistoryScreen(
                        history = uiState.history,
                        activeDocument = previewState.activeDocument,
                        activePrintJob = previewState.printJob,
                        selectedPrinterName = activePrinterName,
                        canReprint = viewModel::canReprintEntry,
                        onReprintEntry = { entry ->
                            scope.launch {
                                val doc = previewViewModel.prepareReprintDocument(entry)
                                if (doc != null) {
                                    previewViewModel.openDocument(
                                        document = doc,
                                        selectedPrinter = uiState.preferences.selectedPrinter,
                                        overrideConfig = entry.savedConfig.toPrintConfig(),
                                    )
                                    viewModel.onResumeDocumentUpdated(doc)
                                    navigateToPreview()
                                } else {
                                    viewModel.showStatusBanner("Arsip dokumen cetak ulang tidak ditemukan.")
                                }
                            }
                        },
                        onDeleteEntry = viewModel::deleteHistoryEntry,
                        onClearHistory = viewModel::clearHistory,
                        onOpenActivePreview = ::navigateToPreview,
                        onContinueDuplexEven = {
                            val activeHw = uiState.selectedHardwarePrinter
                                ?.takeIf { !uiState.preferences.simulationEnabled }
                            previewViewModel.continueDuplexEvenPass(
                                printer = uiState.preferences.selectedPrinter,
                                hardwarePrinter = activeHw,
                                onCacheUpdated = viewModel::refreshCacheSize,
                            )
                        },
                        onCancelActivePrint = {
                            previewViewModel.cancelPrintJob(
                                onCacheUpdated = viewModel::refreshCacheSize,
                            )
                        },
                        batchState = batchQueueState,
                        onOpenBatchQueue = {
                            navigateToSecondary(AppRoutes.BATCH_QUEUE)
                        },
                    )
                }

                composable(AppRoutes.SCAN) {
                    ScanTabScreen(
                        scanViewModel = scanViewModel,
                        onOpenScannedInPreview = { doc ->
                            viewModel.openStudioGeneratedDocument(doc)
                        },
                        onAddScannedToBatch = { doc ->
                            viewModel.enqueueDocumentToBatch(doc)
                            navigateToSecondary(AppRoutes.BATCH_QUEUE)
                        },
                        onShowMessage = viewModel::showStatusBanner,
                    )
                }

                composable(AppRoutes.PREVIEW) {
                    val activeHw = uiState.selectedHardwarePrinter
                        ?.takeIf { !uiState.preferences.simulationEnabled }
                    PrintPreviewScreen(
                        previewState = previewState,
                        selectedPrinter = uiState.preferences.selectedPrinter,
                        selectedHardwarePrinter = activeHw,
                        onUpdateConfig = previewViewModel::updateConfig,
                        onApplySmartGuardF4 = previewViewModel::applySmartGuardF4,
                        onAdjustCopies = previewViewModel::adjustCopies,
                        onPageIndexChanged = previewViewModel::setCurrentPageIndex,
                        onZoomScaleChanged = previewViewModel::setZoomScale,
                        onSetShowAdvancedSheet = previewViewModel::setShowAdvancedSheet,
                        onSetShowPageRangeDialog = previewViewModel::setShowPageRangeDialog,
                        onStartPrint = { testOnly ->
                            if (activeHw == null) {
                                if (!uiState.preferences.simulationEnabled) {
                                    viewModel.toggleSimulationMode(true)
                                }
                                previewViewModel.startPrint(
                                    testPageOneOnly = testOnly,
                                    printer = uiState.preferences.selectedPrinter,
                                    hardwarePrinter = null,
                                    onCacheUpdated = viewModel::refreshCacheSize,
                                )
                            } else if (activeHw.needsPermission) {
                                viewModel.requestUsbPermission(activeHw)
                                viewModel.showStatusBanner("Berikan izin USB pada dialog sistem, lalu tekan Cetak kembali.")
                            } else {
                                previewViewModel.startPrint(
                                    testPageOneOnly = testOnly,
                                    printer = uiState.preferences.selectedPrinter,
                                    hardwarePrinter = activeHw,
                                    onCacheUpdated = viewModel::refreshCacheSize,
                                )
                            }
                        },
                        onContinueDuplexEven = {
                            previewViewModel.continueDuplexEvenPass(
                                printer = uiState.preferences.selectedPrinter,
                                hardwarePrinter = activeHw,
                                onCacheUpdated = viewModel::refreshCacheSize,
                            )
                        },
                        onCancelPrint = {
                            previewViewModel.cancelPrintJob(
                                onCacheUpdated = viewModel::refreshCacheSize,
                            )
                        },
                        onDismissPrintSheet = previewViewModel::dismissPrintJobSheet,
                        onAddToBatchQueue = {
                            viewModel.enqueueDocumentToBatch(
                                document = previewState.activeDocument,
                                overrideConfig = previewState.printConfig,
                            )
                        },
                        autoSmartGuardF4 = uiState.preferences.autoSmartGuardF4,
                        autoKeepScreenOn = uiState.preferences.autoKeepScreenOn,
                    )
                }

                composable(AppRoutes.BATCH_QUEUE) {
                    val activeHw = uiState.selectedHardwarePrinter
                        ?.takeIf { !uiState.preferences.simulationEnabled }
                    BatchQueueScreen(
                        batchState = batchQueueState,
                        selectedPrinter = uiState.preferences.selectedPrinter,
                        selectedHardwarePrinter = activeHw,
                        autoKeepScreenOn = uiState.preferences.autoKeepScreenOn,
                        onAddDeviceUris = { uris, sourceType ->
                            viewModel.enqueueDeviceUrisToBatch(
                                uris = uris,
                                sourceType = sourceType,
                                openBatchScreen = false,
                            )
                        },
                        onAddDemoDocument = { doc ->
                            viewModel.enqueueDocumentToBatch(doc)
                        },
                        onStartBatch = viewModel::startBatchPrint,
                        onCancelAll = viewModel::cancelBatchAll,
                        onCancelItem = viewModel::cancelBatchItem,
                        onRetryItem = viewModel::retryBatchItem,
                        onRemoveItem = viewModel::removeBatchItem,
                        onMoveItem = viewModel::moveBatchItem,
                        onUpdateItemConfig = viewModel::updateBatchItemConfig,
                        onPreviewItem = { item ->
                            previewViewModel.openDocument(
                                document = item.document,
                                selectedPrinter = uiState.preferences.selectedPrinter,
                                overrideConfig = item.config,
                                showSkeleton = false,
                            )
                            navigateToPreview()
                        },
                        onClearFinished = viewModel::clearBatchFinished,
                    )
                }

                composable(AppRoutes.CHANGELOG) {
                    ChangelogScreen(
                        currentVersionName = AppVersionInfo.resolveVersionName(context),
                    )
                }

                composable(AppRoutes.HELP_DIAGNOSTICS) {
                    HelpAndDiagnosticsScreen(
                        discoveryState = uiState.hardwareDiscovery,
                        cachedDriverCount = uiState.driverSyncState.cachedCount,
                        cacheSizeLabel = uiState.cacheSizeLabel,
                        hasCrashReport = uiState.pendingCrashReport != null,
                        onShowMessage = viewModel::showStatusBanner,
                        onOpenBugReport = {
                            bugReportPrefillCrash = uiState.pendingCrashReport != null
                            navigateToSecondary(AppRoutes.BUG_REPORT)
                        },
                    )
                }

                composable(AppRoutes.BUG_REPORT) {
                    BugReportScreen(
                        discoveryState = uiState.hardwareDiscovery,
                        cachedDriverCount = uiState.driverSyncState.cachedCount,
                        cacheSizeLabel = uiState.cacheSizeLabel,
                        pendingCrashReport = uiState.pendingCrashReport,
                        lastSentAtMillis = uiState.preferences.lastBugReportSentAtMillis,
                        defaultReplyEmail = uiState.preferences.defaultReplyEmail,
                        prefillCrashTemplate = bugReportPrefillCrash,
                        onRecordBugReportSent = { email, sentAt, clearedCrash ->
                            bugReportPrefillCrash = false
                            viewModel.recordBugReportSent(email, sentAt, clearedCrash)
                        },
                        onShowMessage = viewModel::showStatusBanner,
                    )
                }
            }
        }
    }

    if (uiState.isConvertingDocument || studioState.isGeneratingPdf) {
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    if (studioState.isGeneratingPdf) "Menyusun PDF Studio" else "Memproses Dokumen",
                )
            },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(36.dp))
                    Text(
                        text = if (studioState.isGeneratingPdf) {
                            studioState.generatingMessage.ifBlank { "Menyiapkan PDF siap cetak..." }
                        } else {
                            uiState.conversionMessage.ifBlank { "Menyiapkan berkas..." }
                        },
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
            onDismiss = { viewModel.dismissPdfPasswordPrompt(previewState.activeDocument.workspaceJobId) },
        )
    }

    val activeError = uiState.activeErrorMessage ?: studioState.errorMessage
    activeError?.let { errorMsg ->
        AlertDialog(
            onDismissRequest = {
                viewModel.dismissErrorDialog()
                studioViewModel.dismissError()
            },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Berkas Belum Dapat Diproses") },
            text = {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissErrorDialog()
                        studioViewModel.dismissError()
                    },
                ) {
                    Text("Mengerti")
                }
            },
        )
    }

    if (showSettingsSheet) {
        SettingsModalSheet(
            preferences = uiState.preferences,
            cacheSizeLabel = uiState.cacheSizeLabel,
            cachedDriverCount = uiState.driverSyncState.cachedCount,
            hasPendingCrashReport = uiState.pendingCrashReport != null,
            onSelectDefaultPaper = viewModel::setDefaultPaperSize,
            onSelectDefaultColor = viewModel::setDefaultColorMode,
            onSelectDefaultQuality = viewModel::setDefaultQuality,
            onToggleAutoSmartGuardF4 = viewModel::setAutoSmartGuardF4,
            onToggleAutoKeepScreenOn = viewModel::setAutoKeepScreenOn,
            onToggleAutoDownloadDriverCdn = viewModel::setAutoDownloadDriverCdn,
            onTogglePreferSystemWifiPicker = viewModel::setPreferSystemWifiPicker,
            onSelectThemeMode = viewModel::setThemeMode,
            onToggleDynamicColor = viewModel::setDynamicColor,
            onToggleElderlyMode = viewModel::setElderlyMode,
            onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdatesOnStart,
            onClearCache = {
                viewModel.clearWorkspaceCacheManual(
                    onCleared = { previewViewModel.fallbackToDemoIfWorkspaceCleared() },
                )
            },
            onOpenChangelog = {
                viewModel.acknowledgeChangelogGreeting()
                navigateToSecondary(AppRoutes.CHANGELOG)
            },
            onOpenUpdatesInfo = {
                viewModel.markUpdateChecked()
                if (appUpdateState.phase == AppUpdatePhase.IDLE) {
                    viewModel.checkForAppUpdates(silentIfOffline = false)
                }
                showUpdateSheet = true
            },
            onOpenHelpDiagnostics = {
                navigateToSecondary(AppRoutes.HELP_DIAGNOSTICS)
            },
            onOpenBugReport = {
                bugReportPrefillCrash = uiState.pendingCrashReport != null
                navigateToSecondary(AppRoutes.BUG_REPORT)
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showUpdateSheet) {
        AppUpdateModalSheet(
            updateState = appUpdateState,
            onCheckUpdates = { viewModel.checkForAppUpdates(silentIfOffline = false) },
            onStartDownloadAndInstall = viewModel::startAppUpdateDownload,
            onCancelDownload = viewModel::cancelAppUpdateDownload,
            onOpenInstallPermissionSettings = {
                runCatching {
                    context.startActivity(viewModel.buildManageInstallPermissionIntent())
                }.onFailure {
                    viewModel.showStatusBanner("Buka Pengaturan perangkat untuk mengizinkan pemasangan aplikasi.")
                }
            },
            onRetryInstall = viewModel::retryAppUpdateInstall,
            onOpenFallbackInstaller = {
                val fallback = viewModel.buildFallbackFileProviderIntent()
                if (fallback != null) {
                    runCatching { context.startActivity(fallback) }.onFailure {
                        viewModel.showStatusBanner("Pemasang paket sistem tidak tersedia di perangkat ini.")
                    }
                } else {
                    viewModel.showStatusBanner("Berkas APK unduhan belum siap untuk dipasang.")
                }
            },
            onResumeCheckPermission = viewModel::onResumeCheckInstallPermission,
            onConsumePendingConfirmIntent = viewModel::consumePendingConfirmIntent,
            onOpenChangelog = {
                viewModel.acknowledgeChangelogGreeting()
                navigateToSecondary(AppRoutes.CHANGELOG)
            },
            onDismiss = { showUpdateSheet = false },
        )
    }

    if (uiState.showCrashRecoveryDialog && uiState.pendingCrashReport != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissCrashRecoveryDialog(clearCrashFile = false) },
            icon = {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Mass Print Sebelumnya Tertutup Mendadak") },
            text = {
                Text(
                    text = "Aplikasi menemukan catatan error dari sesi sebelumnya. Anda dapat melaporkannya sekarang agar kendala tersebut segera diperbaiki.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissCrashRecoveryDialog(clearCrashFile = true) },
                ) {
                    Text("Abaikan")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissCrashRecoveryDialog(clearCrashFile = false)
                        bugReportPrefillCrash = true
                        navigateToSecondary(AppRoutes.BUG_REPORT)
                    },
                ) {
                    Text("Laporkan Crash")
                }
            },
        )
    } else if (uiState.shouldShowChangelogGreeting &&
        uiState.preferences.autoCheckUpdatesOnStart &&
        !showUpdateSheet &&
        !showSettingsSheet
    ) {
        ChangelogGreetingDialog(
            onOpenFullChangelog = {
                viewModel.acknowledgeChangelogGreeting()
                navigateToSecondary(AppRoutes.CHANGELOG)
            },
            onDismiss = viewModel::acknowledgeChangelogGreeting,
        )
    }
}
