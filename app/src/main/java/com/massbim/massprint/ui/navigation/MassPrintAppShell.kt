package com.massbim.massprint.ui.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.massbim.massprint.core.ui.adaptive.LocalAdaptiveLayout
import com.massbim.massprint.core.ui.components.MassPrintTopBar
import com.massbim.massprint.core.ui.components.MiniBrandMark
import com.massbim.massprint.core.workspace.AppVersionInfo
import com.massbim.massprint.core.workspace.MassPrintViewModel
import com.massbim.massprint.core.workspace.PreviewViewModel
import com.massbim.massprint.scanner.ScanViewModel
import com.massbim.massprint.studio.StudioViewModel
import com.massbim.massprint.ui.batch.BatchQueueScreen
import com.massbim.massprint.ui.changelog.ChangelogScreen
import com.massbim.massprint.ui.help.HelpAndDiagnosticsScreen
import com.massbim.massprint.ui.history.PrintHistoryScreen
import com.massbim.massprint.ui.home.HomeHubScreen
import com.massbim.massprint.ui.preview.PrintPreviewScreen
import com.massbim.massprint.ui.report.BugReportScreen
import com.massbim.massprint.ui.scan.ScanTabScreen
import com.massbim.massprint.ui.studio.KtpStudioScreen
import com.massbim.massprint.ui.studio.NozzleStudioScreen
import com.massbim.massprint.ui.studio.PasFotoStudioScreen
import com.massbim.massprint.ui.studio.PrintToolsScreen
import com.massbim.massprint.ui.studio.ResiStudioScreen
import com.massbim.massprint.updater.AppUpdatePhase
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MassPrintAppShell(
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
    var showPrinterPickerSheet by remember { mutableStateOf(false) }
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
                selectedPrinter = uiState.selectedHardwarePrinter,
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
                        onOpenPrinterPicker = { showPrinterPickerSheet = true },
                        onDisconnectHardwarePrinter = viewModel::disconnectHardwarePrinter,
                        onOpenConnectionGuide = { navigateToSecondary(AppRoutes.HELP_DIAGNOSTICS) },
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
                                    selectedPrinter = uiState.selectedHardwarePrinter,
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
                        selectedPrinterName = uiState.selectedHardwarePrinter?.displayName
                            ?: "Printer Umum (CMYK / Mono)",
                        viewModel = studioViewModel,
                        onGeneratedPdfReady = { doc ->
                            viewModel.openStudioGeneratedDocument(doc)
                        },
                    )
                }

                composable(AppRoutes.HISTORY) {
                    val activePrinterName = uiState.selectedHardwarePrinter?.displayName
                        ?: "Belum Tersambung"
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
                                        selectedPrinter = uiState.selectedHardwarePrinter,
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
                            previewViewModel.continueDuplexEvenPass(
                                hardwarePrinter = uiState.selectedHardwarePrinter,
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
                    PrintPreviewScreen(
                        previewState = previewState,
                        selectedHardwarePrinter = activeHw,
                        onOpenPrinterPicker = { showPrinterPickerSheet = true },
                        onUpdateConfig = previewViewModel::updateConfig,
                        onApplySmartGuardF4 = previewViewModel::applySmartGuardF4,
                        onAdjustCopies = previewViewModel::adjustCopies,
                        onPageIndexChanged = previewViewModel::setCurrentPageIndex,
                        onZoomScaleChanged = previewViewModel::setZoomScale,
                        onSetShowAdvancedSheet = previewViewModel::setShowAdvancedSheet,
                        onSetShowPageRangeDialog = previewViewModel::setShowPageRangeDialog,
                        onStartPrint = { testOnly ->
                            if (activeHw == null) {
                                viewModel.showStatusBanner("Hubungkan printer USB, Bluetooth, atau Wi-Fi terlebih dahulu untuk mencetak.")
                                showPrinterPickerSheet = true
                            } else if (activeHw.needsPermission) {
                                viewModel.requestUsbPermission(activeHw)
                                viewModel.showStatusBanner("Berikan izin USB pada dialog sistem, lalu tekan Cetak kembali.")
                            } else {
                                previewViewModel.startPrint(
                                    testPageOneOnly = testOnly,
                                    hardwarePrinter = activeHw,
                                    onCacheUpdated = viewModel::refreshCacheSize,
                                )
                            }
                        },
                        onContinueDuplexEven = {
                            previewViewModel.continueDuplexEvenPass(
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
                    BatchQueueScreen(
                        batchState = batchQueueState,
                        selectedHardwarePrinter = activeHw,
                        onOpenPrinterPicker = { showPrinterPickerSheet = true },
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
                        onStartBatch = {
                            if (activeHw == null) {
                                viewModel.showStatusBanner("Hubungkan printer USB, Bluetooth, atau Wi-Fi terlebih dahulu untuk mencetak antrean.")
                                showPrinterPickerSheet = true
                            } else {
                                viewModel.startBatchPrint()
                            }
                        },
                        onCancelAll = viewModel::cancelBatchAll,
                        onCancelItem = viewModel::cancelBatchItem,
                        onRetryItem = viewModel::retryBatchItem,
                        onRemoveItem = viewModel::removeBatchItem,
                        onMoveItem = viewModel::moveBatchItem,
                        onUpdateItemConfig = viewModel::updateBatchItemConfig,
                        onPreviewItem = { item ->
                            previewViewModel.openDocument(
                                document = item.document,
                                selectedPrinter = activeHw,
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

    MassPrintAppOverlays(
        context = context,
        uiState = uiState,
        appUpdateState = appUpdateState,
        previewState = previewState,
        studioState = studioState,
        viewModel = viewModel,
        previewViewModel = previewViewModel,
        studioViewModel = studioViewModel,
        showSettingsSheet = showSettingsSheet,
        showUpdateSheet = showUpdateSheet,
        showPrinterPickerSheet = showPrinterPickerSheet,
        onDismissSettingsSheet = { showSettingsSheet = false },
        onOpenUpdateSheetFromSettings = { showUpdateSheet = true },
        onDismissUpdateSheet = { showUpdateSheet = false },
        onDismissPrinterPickerSheet = { showPrinterPickerSheet = false },
        onNavigateSecondary = ::navigateToSecondary,
        onPrepareBugReport = { prefill -> bugReportPrefillCrash = prefill },
    )
}
