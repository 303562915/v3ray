package com.v2ray.ang.ui.mobile.main.component

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.v2ray.ang.R
import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.RELEASE_UI_EXIT
import com.v2ray.ang.AppConfig.RELEASE_UI_OFF
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.ui.mobile.NodeFilterActivity
import com.v2ray.ang.ui.mobile.SubEditActivity
import com.v2ray.ang.ui.mobile.SubSettingScreen
import com.v2ray.ang.ui.mobile.settings.SettingsScreen
import com.v2ray.ang.ui.mobile.settings.rememberSettingsNavState
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarGroup
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarGroupButton
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.compose.TabAnimation
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.dashboard.DashboardScreen
import com.v2ray.ang.ui.mobile.main.ConnectionRequest
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.TestMode
import com.v2ray.ang.vm.MainViewModel
import com.v2ray.ang.vm.SettingsViewModel
import com.v2ray.ang.vm.SubscriptionsViewModel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val groups = uiState.groups

    val dashboardGroups by mainViewModel.dashboardGroups.collectAsStateWithLifecycle()
    val policyGroupNodeCards by mainViewModel.policyGroupNodeCards.collectAsStateWithLifecycle()
    val directExit by mainViewModel.directExit.collectAsStateWithLifecycle()
    val managedRegions by mainViewModel.managedRegions.collectAsStateWithLifecycle()
    val isLoading by mainViewModel.isLoading.collectAsStateWithLifecycle()
    val isRunning = uiState.isRunning
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    // The daemon samples the core counters and broadcasts them; the page only listens.
    val traffic by mainViewModel.traffic.collectAsStateWithLifecycle()
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap

    val nodesCardDensity by mainViewModel.nodesCardDensity.collectAsStateWithLifecycle()
    val nodesStickyHeader by mainViewModel.nodesStickyHeader.collectAsStateWithLifecycle()
    val nodesDisplayMode by mainViewModel.nodesDisplayMode.collectAsStateWithLifecycle()
    val hiddenServerGuids by mainViewModel.hiddenServerGuids.collectAsStateWithLifecycle()
    val showHiddenServers by mainViewModel.showHiddenServers.collectAsStateWithLifecycle()
    val favoriteServerGuids by mainViewModel.favoriteServerGuids.collectAsStateWithLifecycle()
    val pendingAutoUpdate by mainViewModel.pendingAutoUpdate.collectAsStateWithLifecycle()

    val context = LocalContext.current
    // Recording the page into a graphics layer is only worth its memory when the glass bars can
    // actually sample it. With the switch off, or below API 31 where RenderEffect is missing, the
    // layer is never attached and the screen keeps its plain path.
    val glassBottomBar by ThemeManager.glassBottomBar.collectAsStateWithLifecycle()
    val dockStyle by ThemeManager.dockStyle.collectAsStateWithLifecycle()
    val liquidGlass by ThemeManager.liquidGlass.collectAsStateWithLifecycle()
    val tabAnimation by ThemeManager.tabAnimation.collectAsStateWithLifecycle()
    val glassActive = glassBottomBar && isGlassBackdropSupported()
    val backdrop = rememberLayerBackdrop()

    var selectedTab by rememberSaveable { mutableIntStateOf(MainTab.Home.ordinal) }
    val tabs = MainTab.entries
    val currentTab = tabs.getOrElse(selectedTab) { MainTab.Home }
    var horizontalDrag by remember { mutableStateOf(0f) }
    var rawNodesOpen by rememberSaveable { mutableStateOf(false) }
    val rawNodesVisible = currentTab == MainTab.Subscriptions && rawNodesOpen

    val settingsViewModel: SettingsViewModel = viewModel()
    val subscriptionsViewModel: SubscriptionsViewModel = viewModel()
    val subscriptionsLoading by subscriptionsViewModel.isLoading.collectAsStateWithLifecycle()

    LaunchedEffect(currentTab, isRunning) {
        // The settings tab writes things this page lists — a region switch creates or deletes a
        // policy group, an edit adds a subscription. Nobody else consumes that flag while the
        // settings screen is embedded here, so the return to either list is when it is picked up.
        // A subscription update may also finish in another process, which the in-memory flag cannot
        // carry; that path is recorded in MMKV and read through consumeNodesChanged().
        if (SettingsChangeManager.consumeSetupGroupTab() || mainViewModel.consumeNodesChanged()) {
            mainViewModel.reloadManagedRegions()
            onAction(MainAction.RefreshGroups)
            subscriptionsViewModel.reload()
        }
        when (currentTab) {
            MainTab.Subscriptions -> subscriptionsViewModel.reload()
            MainTab.Settings -> settingsViewModel.refreshSystemVpnSettingsAvailability()
            // With the tunnel down the home page still answers "what am I on": one DIRECT lookup,
            // re-run when the tunnel state changes.
            MainTab.Home -> if (!isRunning) mainViewModel.refreshDirectExit()
            MainTab.Nodes -> Unit
        }
    }

    var showSearch by rememberSaveable { mutableStateOf(false) }
    var rawSearchOpen by rememberSaveable { mutableStateOf(false) }
    val searchQuery = uiState.searchQuery
    fun closeNodeSearch() {
        showSearch = false
        onAction(MainAction.Search(""))
    }
    fun closeRawSearch() {
        onAction(MainAction.Search(""))
        rawSearchOpen = false
    }
    fun closeRawNodes() {
        closeRawSearch()
        rawNodesOpen = false
    }
    BackHandler(enabled = rawNodesVisible || (currentTab == MainTab.Nodes && showSearch)) {
        when {
            rawNodesVisible && rawSearchOpen -> closeRawSearch()
            rawNodesVisible -> closeRawNodes()
            else -> closeNodeSearch()
        }
    }
    var showDelAllConfirm by remember { mutableStateOf(false) }
    var showDelDuplicateConfirm by remember { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable(stateSaver = ServerDeleteTarget.Saver) {
        mutableStateOf<ServerDeleteTarget?>(null)
    }
    var showNodePageSettings by remember { mutableStateOf(false) }
    var showRegionGroups by remember { mutableStateOf(false) }
    // The strategy card's overflow menu: the GUID of the card whose menu is open, and the one
    // waiting for the delete confirmation.
    var policyGroupMenuGuid by remember { mutableStateOf<String?>(null) }
    var policyGroupDeleteGuid by remember { mutableStateOf<String?>(null) }

    // The subscription filter decides which entries survive a parse, so it belongs to the node
    // page's own panel instead of a screen under the settings tab. This screen stays composed
    // while the rules activity is open, so the count is re-read on the way back.
    val nodeFilterEnabled = rememberMmkvBool(AppConfig.PREF_SUB_NOTICE_FILTER, true)
    // Which measurement buttons the group headers offer; the same switches the panel edits.
    val showTcpButton = rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_TCP, true)
    val showRealButton = rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_REAL, true)
    val showProbeButton = rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_PROBE, true)
    val showPurity = rememberMmkvBool(AppConfig.PREF_NODE_SHOW_PURITY, true)
    val showAddress = rememberMmkvBool(AppConfig.PREF_NODE_SHOW_ADDRESS, true)
    val showType = rememberMmkvBool(AppConfig.PREF_NODE_SHOW_TYPE, true)
    var nodeFilterRules by remember { mutableStateOf(MmkvManager.readNodeFilterRules()) }
    val nodeFilterRulesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        nodeFilterRules = MmkvManager.readNodeFilterRules()
    }

    var shareTarget by remember { mutableStateOf<Triple<String, ProfileItem, Boolean>?>(null) }
    val removeServer: (String, String) -> Unit = { guid, profileName ->
        if (confirmRemove) {
            showRemoveConfirm = ServerDeleteTarget(guid, profileName)
        } else {
            onAction(MainAction.RemoveServer(guid))
        }
    }

    // Release the UI only for the connection this window started. Binding it to "is running" made
    // every later launch quit immediately while the core stayed up, which left no way back into the
    // settings. Off by default: the user opts in under the kernel switch page.
    // One action drives both directions: it starts the core and it stops it. Arming the release on
    // every tap left the flag set after a stop, so the next start from somewhere else (tile,
    // notification, the sticky restart) released this window too, and stopping looked like the app
    // quitting on its own. Only the tap that starts arms it, and an arm that never sees the core
    // come up expires instead of firing against a later connection.
    var releaseArmedAt by remember { mutableLongStateOf(0L) }
    // A release is armed only by a connect tap made in this window, so opening the app to look at
    // the state never dismisses it.
    val dispatchAction: (MainAction) -> Unit = { action ->
        // Arming the release only on a ToggleService missed the dashboard's start, which sends an
        // explicit SetServiceRunning(true) instead of flipping. A start arriving either way arms it,
        // a stop never does, so the release still cannot fire against a later connection started
        // from a tile, a notification, or the sticky restart.
        val starts = when (action) {
            MainAction.ToggleService -> !isRunning
            is MainAction.SetServiceRunning -> action.running
            else -> false
        }
        releaseArmedAt = if (starts) SystemClock.elapsedRealtime() else 0L
        onAction(action)
    }
    LaunchedEffect(isRunning, releaseArmedAt, uiState.connectionRequest) {
        if (uiState.connectionRequest is ConnectionRequest.Failed) releaseArmedAt = 0L
        if (!isRunning || releaseArmedAt == 0L) return@LaunchedEffect
        val armedAt = releaseArmedAt
        releaseArmedAt = 0L
        if (SystemClock.elapsedRealtime() - armedAt > RELEASE_ARM_TIMEOUT_MS) return@LaunchedEffect
        // Read the mode the moment the connection lands, not once at composition: a mode picked
        // after this screen was built used to be ignored, so "keep interface" could still quit.
        val mode = MmkvManager.decodeSettingsString(
            AppConfig.PREF_RELEASE_UI_ON_CONNECT,
            RELEASE_UI_OFF
        ) ?: RELEASE_UI_OFF
        if (mode == RELEASE_UI_OFF) return@LaunchedEffect
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.finishAndRemoveTask()
        if (mode == RELEASE_UI_EXIT) {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    // Height of the floating navigation bar, so the lists and the test button can scroll clear.
    var navBarHeightPx by remember { mutableIntStateOf(0) }

    // The floating bars retreat while the user reads further into a page and come back on the first
    // scroll towards its start, so long node and settings lists get the full screen height. When
    // that happens is the shared dock visibility's call; how the bars leave stays this screen's.
    val (dock, dockConnection) = rememberDockVisibility()
    // A docked bar is part of the page rather than floating over it, so there is nowhere for it to
    // retreat to: only the floating capsule follows the scroll.
    val barsHidden = dockStyle == DockStyle.FLOATING && !dock.visible
    val density = LocalDensity.current
    // A retreating bar slides out by its own measured height, so no strip of glass is left hanging
    // at the edge. The constant is only the fallback for the frames before the bar reports a size.
    val navBarHeightDp = with(density) { navBarHeightPx.toDp() }
    val barsHideShift = if (navBarHeightPx > 0) navBarHeightDp + 24.dp else BARS_HIDE_SHIFT
    val barShift by animateDpAsState(
        targetValue = if (barsHidden) barsHideShift else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "floatingBarsShift"
    )
    val barAlpha by animateFloatAsState(
        targetValue = if (barsHidden) 0f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "floatingBarsAlpha"
    )

    // A tab can push a page of its own (the settings sections). That page covers the tab, so the
    // dock steps aside with it and returns when the page is popped.
    var tabDetailOpen by remember { mutableStateOf(false) }
    var settingsHomePreview by remember { mutableStateOf(false) }
    // Keep the stack here so changing tabs can reset it.
    val settingsNav = rememberSettingsNavState()
    val detailShift by animateDpAsState(
        targetValue = if ((tabDetailOpen && !settingsHomePreview) || rawNodesVisible) barsHideShift else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "tabDetailShift"
    )
    val detailAlpha by animateFloatAsState(
        targetValue = if ((tabDetailOpen && !settingsHomePreview) || rawNodesVisible) 0f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tabDetailAlpha"
    )

    // A hidden bar must not stay away once the page changes: the top bar's settings shortcut is the
    // one way to switch tabs while the bars are off screen, and the new tab has to show its bar.
    LaunchedEffect(currentTab) {
        dock.show()
        tabDetailOpen = false
        if (currentTab != MainTab.Subscriptions) {
            rawNodesOpen = false
            rawSearchOpen = false
        }
        if (currentTab != MainTab.Nodes) {
            showSearch = false
        }
        if (!showSearch && !rawSearchOpen && searchQuery.isNotEmpty()) {
            onAction(MainAction.Search(""))
        }
        // A section belongs to the tab it was opened from: coming back to settings starts at the
        // entry list rather than inside the section that was left open.
        settingsNav.clear()
    }

    MainDialogs(
        showDelAllConfirm = showDelAllConfirm,
        onDismissDelAll = { showDelAllConfirm = false },
        onConfirmDelAll = { showDelAllConfirm = false; onAction(MainAction.RemoveAllServers) },
        showDelDuplicateConfirm = showDelDuplicateConfirm,
        onDismissDelDuplicate = { showDelDuplicateConfirm = false },
        onConfirmDelDuplicate = { showDelDuplicateConfirm = false; onAction(MainAction.RemoveDuplicateServers) },
        showRemoveConfirm = showRemoveConfirm,
        onDismissRemove = { showRemoveConfirm = null },
        onConfirmRemove = { guid -> showRemoveConfirm = null; onAction(MainAction.RemoveServer(guid)) }
    )

    if (shareTarget != null) {
        val (guid, profile, more) = shareTarget!!
        ShareMethodDialog(
            guid = guid,
            profile = profile,
            more = more,
            onDismiss = { shareTarget = null },
            onAction = onAction,
            onRemove = removeServer,
            onHide = { targetGuid -> mainViewModel.setServerHidden(targetGuid, true) },
            isFavorite = guid in favoriteServerGuids,
            onToggleFavorite = mainViewModel::toggleFavorite,
        )
    }
    if (shareQRCodeBitmap != null) {
        QRCodeDialog(bitmap = shareQRCodeBitmap, onDismiss = { onAction(MainAction.DismissQRCodeDialog) })
    }


    if (showRegionGroups) {
        RegionGroupDialog(
            enabled = managedRegions,
            onToggle = { preset, enabled -> mainViewModel.setRegionManaged(preset, enabled) },
            onDismiss = { showRegionGroups = false }
        )
    }

    // A strategy card's overflow menu: the same two actions the editor offers, reachable without
    // opening the page. It is opened by a long press on the card, so the header carries no button.
    // Deleting asks first when the confirmation setting is on, like a node does.
    policyGroupMenuGuid?.let { guid ->
        val menuOptions = listOf(R.string.acc_edit, R.string.acc_delete)
        SelectListDialog(
            options = menuOptions,
            optionText = { stringResource(it) },
            title = policyGroupNodeCards.firstOrNull { it.guid == guid }?.remarks,
            onSelected = { labelRes ->
                policyGroupMenuGuid = null
                when (labelRes) {
                    R.string.acc_edit -> MmkvManager.decodeServerConfig(guid)?.let { profile ->
                        onAction(MainAction.EditServer(guid, profile))
                    }

                    R.string.acc_delete -> {
                        if (confirmRemove) {
                            policyGroupDeleteGuid = guid
                        } else {
                            mainViewModel.removePolicyGroup(guid)
                        }
                    }
                }
            },
            onDismiss = { policyGroupMenuGuid = null }
        )
    }

    policyGroupDeleteGuid?.let { guid ->
        DeleteConfirmDialog(
            message = stringResource(R.string.confirm_delete_subscription_group),
            itemName = policyGroupNodeCards.firstOrNull { it.guid == guid }?.remarks.orEmpty(),
            onConfirm = {
                policyGroupDeleteGuid = null
                mainViewModel.removePolicyGroup(guid)
            },
            onDismiss = { policyGroupDeleteGuid = null }
        )
    }

    if (showNodePageSettings) {
        NodePageSettingsDialog(
            cardDensity = nodesCardDensity,
            displayMode = nodesDisplayMode,
            stickyHeader = nodesStickyHeader,
            showHiddenServers = showHiddenServers,
            nodeFilterEnabled = nodeFilterEnabled.value,
            nodeFilterActiveCount = nodeFilterRules.count { it.enabled },
            nodeFilterTotal = nodeFilterRules.size,
            regionCount = managedRegions.size,
            showTcpButton = showTcpButton.value,
            showRealPingButton = showRealButton.value,
            showProbeButton = showProbeButton.value,
            showPurity = showPurity.value,
            showAddress = showAddress.value,
            showType = showType.value,
            onToggleTcpButton = { enabled -> showTcpButton.value = enabled },
            onToggleRealPingButton = { enabled -> showRealButton.value = enabled },
            onToggleProbeButton = { enabled -> showProbeButton.value = enabled },
            onTogglePurity = { enabled -> showPurity.value = enabled },
            onToggleAddress = { enabled -> showAddress.value = enabled },
            onToggleType = { enabled -> showType.value = enabled },
            onCardDensityChange = { density -> mainViewModel.setNodesCardDensity(density) },
            onDisplayModeChange = { mode -> mainViewModel.setNodesDisplayMode(mode) },
            onStickyHeaderChange = { enabled -> mainViewModel.setNodesStickyHeader(enabled) },
            onShowHiddenServersChange = { enabled -> mainViewModel.setShowHiddenServers(enabled) },
            onNodeFilterChange = { enabled -> nodeFilterEnabled.value = enabled },
            onOpenNodeFilterRules = {
                showNodePageSettings = false
                nodeFilterRulesLauncher.launch(Intent(context, NodeFilterActivity::class.java))
            },
            onOpenRegions = {
                showNodePageSettings = false
                showRegionGroups = true
            },
            onCollapseAll = {
                mainViewModel.collapseAllGroups()
                showNodePageSettings = false
            },
            onExpandAll = {
                mainViewModel.expandAllGroups()
                showNodePageSettings = false
            },

            onDismiss = { showNodePageSettings = false }
        )
    }

    // The auto-update downloaded a package and "confirm before installing" is on: the dialog waits
    // for the one tap that turns a silent download into an install the user asked for.
    if (pendingAutoUpdate != null) {
        val pending = pendingAutoUpdate!!
        AlertDialog(
            onDismissRequest = { mainViewModel.dismissAutoUpdate() },
            title = { Text(stringResource(R.string.update_new_version_found, pending.version)) },
            text = { Text(stringResource(R.string.update_auto_install_confirm)) },
            confirmButton = {
                TextButton(onClick = { mainViewModel.confirmAutoUpdate() }) {
                    Text(stringResource(R.string.update_now))
                }
            },
            dismissButton = {
                TextButton(onClick = { mainViewModel.dismissAutoUpdate() }) {
                    Text(stringResource(R.string.update_later))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (rawNodesVisible) {
                MainTopBar(
                    title = stringResource(R.string.menu_nodes),
                    onBackClick = ::closeRawNodes,
                    isLoading = isLoading,
                    showSearch = rawSearchOpen,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { onAction(MainAction.Search(it)) },
                    onSearchClose = ::closeRawSearch,
                    onSearchToggle = { rawSearchOpen = it },
                    onLocateClick = { onAction(MainAction.LocateSelectedServer) },
                    menuActions = rawNodeMenuActions,
                    backdrop = backdrop.takeIf { glassActive },
                    liquidGlass = liquidGlass,
                    onMoreMenuAction = { action ->
                        when (action) {
                            MainMoreMenuAction.RestartService -> onAction(MainAction.RestartService)
                            MainMoreMenuAction.DeleteAll -> showDelAllConfirm = true
                            MainMoreMenuAction.DeleteDuplicate -> showDelDuplicateConfirm = true
                            MainMoreMenuAction.ExportAll -> onAction(MainAction.ExportAll)
                            MainMoreMenuAction.SortByTestResults -> onAction(MainAction.SortByTestResults)
                            MainMoreMenuAction.TestAllRealPing -> onAction(MainAction.TestRealAllServers)
                            MainMoreMenuAction.ProbeAllNodes -> onAction(MainAction.ProbeAllServers)
                            else -> Unit
                        }
                    }
                )
            } else if (currentTab == MainTab.Nodes) {
                MainTopBar(
                    isLoading = isLoading,
                    showSearch = showSearch,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { onAction(MainAction.Search(it)) },
                    onSearchClose = ::closeNodeSearch,
                    onSearchToggle = { show: Boolean -> showSearch = show },
                    onLocateClick = { onAction(MainAction.LocateSelectedServer) },
                    menuActions = policyMenuActions,
                    backdrop = backdrop.takeIf { glassActive },
                    liquidGlass = liquidGlass,
                    onMoreMenuAction = { action ->
                        when (action) {
                            MainMoreMenuAction.RestartService -> onAction(MainAction.RestartService)
                            MainMoreMenuAction.TestAll -> mainViewModel.testAllPolicyGroups(TestMode.TCP)
                            MainMoreMenuAction.TestAllRealPing -> mainViewModel.testAllPolicyGroups(TestMode.REAL_PING)
                            MainMoreMenuAction.ProbeAllNodes -> mainViewModel.testAllPolicyGroups(TestMode.PROBE)
                            MainMoreMenuAction.NewPolicyGroup -> onAction(MainAction.CreatePolicyGroup)
                            MainMoreMenuAction.NodePageSettings -> showNodePageSettings = true
                            else -> Unit
                        }
                    }
                )
            } else if (currentTab == MainTab.Subscriptions) {
                AppTopBar(
                    title = stringResource(currentTab.labelRes),
                    onBackClick = {},
                    showBackButton = false,
                    isLoading = subscriptionsLoading,
                    actions = {
                        // Import leads this tab's actions; subscription creation stays on the FAB,
                        // while node browsing remains a secondary navigation action.
                        ImportMenuButton(
                            onAction = onAction,
                            backdrop = backdrop.takeIf { glassActive },
                            liquidGlass = liquidGlass,
                        )
                        LiquidGlassTopBarGroup(
                            backdrop = backdrop.takeIf { glassActive },
                            liquidGlass = liquidGlass
                        ) {
                            TextButton(onClick = {
                                onAction(MainAction.Search(""))
                                rawNodesOpen = true
                            }) {
                                Text(stringResource(R.string.menu_nodes), maxLines = 1)
                            }
                            LiquidGlassTopBarGroupButton(
                                onClick = { subscriptionsViewModel.updateSubscriptions() },
                                painter = painterResource(R.drawable.ic_restore_24dp),
                                contentDescription = stringResource(R.string.acc_update_subscriptions),
                                enabled = !subscriptionsLoading
                            )
                        }
                    }
                )
            }
        },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val navBarHeight = with(LocalDensity.current) { navBarHeightPx.toDp() }

        Box(
            Modifier
                .fillMaxSize()
                .dockScroll(dockConnection)
        ) {
            // Every tab is captured when glass is on, so the bars refract whatever is behind them.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 左右滑动切换四个主页面。不用 HorizontalPager：pager 会同时组合相邻页，
                    // 把玻璃 backdrop 的渲染压力放大（该机型已出现过原生渲染崩溃），而节点页
                    // 内部本来就有自己的 pager，两层 pager 会抢手势。这里只在页面自己没消费
                    // 手势时才响应，页面内的左右翻页优先。
                    .tabSwipeGesture(
                        enabled = !tabDetailOpen && !rawNodesVisible,
                        key = currentTab,
                        onSwipeLeft = {
                            selectedTab = (selectedTab + 1).coerceAtMost(MainTab.entries.lastIndex)
                        },
                        onSwipeRight = {
                            selectedTab = (selectedTab - 1).coerceAtLeast(0)
                        },
                    )
                    .then(if (glassActive) Modifier.layerBackdrop(backdrop) else Modifier)
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        // Moving down the bar order means moving forward, so the incoming page enters
                        // from the end side and the outgoing one leaves towards the start side.
                        val forward = targetState.ordinal > initialState.ordinal
                        when (tabAnimation) {
                            TabAnimation.SLIDE ->
                                (slideInHorizontally(tween(durationMillis = TAB_SLIDE_MS)) { width ->
                                    if (forward) width else -width
                                } + fadeIn(tween(durationMillis = TAB_SLIDE_MS)) +
                                    scaleIn(tween(durationMillis = TAB_SLIDE_MS), initialScale = 0.94f)) togetherWith
                                    (slideOutHorizontally(tween(durationMillis = TAB_SLIDE_MS)) { width ->
                                        if (forward) -width else width
                                    } + fadeOut(tween(durationMillis = TAB_FADE_MS)) +
                                        scaleOut(tween(durationMillis = TAB_FADE_MS), targetScale = 0.98f))

                            TabAnimation.FADE ->
                                (fadeIn(tween(durationMillis = TAB_FADE_MS)) +
                                    scaleIn(tween(durationMillis = TAB_FADE_MS), initialScale = 0.96f)) togetherWith
                                    (fadeOut(tween(durationMillis = TAB_FADE_MS)) +
                                        scaleOut(tween(durationMillis = TAB_FADE_MS), targetScale = 0.98f))
                        }
                    },
                    contentKey = { it },
                    label = "tabContent"
                ) { targetTab ->
                    when (targetTab) {
                        MainTab.Home -> {
                            DashboardScreen(
                                isRunning = isRunning,
                                status = uiState.status,
                                connectionRequest = uiState.connectionRequest,
                                needsImport = uiState.hasProfiles == false && !isRunning,
                                directLookupFailed = uiState.directLookupFailed,
                                isTesting = uiState.isTesting,
                                displayText = displayText,
                                selectedGuid = selectedGuid,
                                dashboardGroups = dashboardGroups,
                                loadMembers = mainViewModel::groupMembers,
                                directExit = directExit,
                                onRefreshDirectExit = mainViewModel::refreshDirectExit,
                                refreshing = isLoading,
                                showTcpTest = showTcpButton.value,
                                showRealPingTest = showRealButton.value,
                                showProbeTest = showProbeButton.value,
                                onToggleFavorite = mainViewModel::toggleFavorite,
                                onPinGroupMember = mainViewModel::setGroupPinnedMember,
                                onAction = dispatchAction,
                                onOpenNodes = { selectedTab = MainTab.Nodes.ordinal },
                                traffic = traffic,
                                contentPaddingBottom = navBarHeight,
                                liquidGlass = liquidGlass,
                            )
                        }

                        MainTab.Nodes -> {
                            // A pull re-reads the profiles; the reload itself has no completion
                            // callback, so the indicator is released by the list changing or by a
                            // short timeout, whichever happens first.
                            var pullRefreshing by remember { mutableStateOf(false) }
                            LaunchedEffect(pullRefreshing) {
                                if (pullRefreshing) {
                                    kotlinx.coroutines.delay(PULL_REFRESH_INDICATOR_MS)
                                    pullRefreshing = false
                                }
                            }
                            LaunchedEffect(policyGroupNodeCards) {
                                if (pullRefreshing) pullRefreshing = false
                            }
                            PullToRefreshBox(
                                isRefreshing = pullRefreshing || isLoading,
                                onRefresh = {
                                    pullRefreshing = true
                                    onAction(MainAction.RefreshGroups)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = innerPadding.calculateStartPadding(layoutDirection),
                                        top = innerPadding.calculateTopPadding(),
                                        end = innerPadding.calculateEndPadding(layoutDirection)
                                    )
                            ) {
                                if (searchQuery.isNotBlank() && policyGroupNodeCards.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.nodes_no_matches),
                                        modifier = Modifier.align(Alignment.Center),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (nodesDisplayMode == AppConfig.NODES_DISPLAY_TABS) {
                                    PolicyTabsLayout(
                                        policyGroups = policyGroupNodeCards,
                                        mainViewModel = mainViewModel,
                                        selectedGuid = selectedGuid,
                                        cardDensity = nodesCardDensity,
                                        hiddenServerGuids = hiddenServerGuids,
                                        showHiddenServers = showHiddenServers,
                                        showTcpButton = showTcpButton.value,
                                        showRealButton = showRealButton.value,
                                        showProbeButton = showProbeButton.value,
                                        showPurity = showPurity.value,
                                        showAddress = showAddress.value,
                                        showType = showType.value,
                                        onSelectServer = { guid -> onAction(MainAction.SelectServer(guid)) },
                                        onEditServer = { guid, profile ->
                                            onAction(MainAction.EditServer(guid, profile))
                                        },
                                        onShareServer = { guid, profile ->
                                            shareTarget = Triple(guid, profile, false)
                                        },
                                        onMoreServer = { guid, profile ->
                                            shareTarget = Triple(guid, profile, true)
                                        },
                                        onRemoveServer = removeServer,
                                        onMoreGroup = { guid -> policyGroupMenuGuid = guid },
                                        contentPadding = PaddingValues(bottom = navBarHeight + 8.dp)
                                    )
                                } else {
                                    AllGroupsNodeList(
                                        policyGroups = policyGroupNodeCards,
                                        mainViewModel = mainViewModel,
                                        selectedGuid = selectedGuid,
                                        locateTarget = uiState.locateTarget,
                                        cardDensity = nodesCardDensity,
                                        displayMode = nodesDisplayMode,
                                        stickyHeader = nodesStickyHeader,
                                        hiddenServerGuids = hiddenServerGuids,
                                        showHiddenServers = showHiddenServers,
                                        showTcpButton = showTcpButton.value,
                                        showRealButton = showRealButton.value,
                                        showProbeButton = showProbeButton.value,
                                        showPurity = showPurity.value,
                                        showAddress = showAddress.value,
                                        showType = showType.value,
                                        onSelectServer = { guid -> onAction(MainAction.SelectServer(guid)) },
                                        onEditServer = { guid, profile ->
                                            onAction(MainAction.EditServer(guid, profile))
                                        },
                                        onShareServer = { guid, profile ->
                                            shareTarget = Triple(guid, profile, false)
                                        },
                                        onMoreServer = { guid, profile ->
                                            shareTarget = Triple(guid, profile, true)
                                        },
                                        onRemoveServer = removeServer,
                                        onLocateHandled = {
                                            uiState.locateTarget?.let { onAction(MainAction.LocateHandled(it)) }
                                        },
                                        onMoreGroup = { guid -> policyGroupMenuGuid = guid },
                                        contentPadding = PaddingValues(bottom = navBarHeight + 8.dp)
                                    )
                                }
                            }
                        }

                        MainTab.Subscriptions -> {
                            // The host owns this tab's title bar, so the embedded page starts below
                            // it: Scaffold only reports the bar height and leaves the offset to the
                            // content, which is why this page used to scroll underneath the bar.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = innerPadding.calculateTopPadding())
                            ) {
                                if (rawNodesOpen) {
                                    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                                        if (groups.isEmpty()) {
                                            if (!isLoading) {
                                                Text(
                                                    stringResource(R.string.toast_none_data),
                                                    modifier = Modifier.align(Alignment.Center)
                                                )
                                            }
                                        } else {
                                            NodeTabsLayout(
                                                groups = groups,
                                                mainViewModel = mainViewModel,
                                                selectedGroupId = uiState.selectedGroupId,
                                                selectedGuid = selectedGuid,
                                                locateTarget = uiState.locateTarget,
                                                searchQuery = searchQuery,
                                                doubleColumn = uiState.doubleColumnDisplay,
                                                hiddenServerGuids = hiddenServerGuids,
                                                showHiddenServers = showHiddenServers,
                                                onSelectGroup = { groupId -> onAction(MainAction.SelectGroup(groupId)) },
                                                onSelectServer = { guid -> onAction(MainAction.SelectServer(guid)) },
                                                onEditServer = { guid, profile ->
                                                    onAction(MainAction.EditServer(guid, profile))
                                                },
                                                onShareServer = { guid, profile ->
                                                    shareTarget = Triple(guid, profile, false)
                                                },
                                                onMoreServer = { guid, profile ->
                                                    shareTarget = Triple(guid, profile, true)
                                                },
                                                onRemoveServer = removeServer,
                                                contentPadding = PaddingValues(bottom = 8.dp),
                                                showPurity = showPurity.value,
                                                showAddress = showAddress.value,
                                                showType = showType.value
                                            )
                                        }
                                    }
                                } else {
                                    SubSettingScreen(
                                        viewModel = subscriptionsViewModel,
                                        isLoading = subscriptionsLoading,
                                        onBackClick = { selectedTab = MainTab.Nodes.ordinal },
                                        onAddClick = { context.startActivity(Intent(context, SubEditActivity::class.java)) },
                                        onSubUpdate = { subscriptionsViewModel.updateSubscriptions() },
                                        onSingleSubUpdate = { subId -> subscriptionsViewModel.updateSubscriptions(subId) },
                                        onEditSub = { subId ->
                                            context.startActivity(
                                                Intent(context, SubEditActivity::class.java).putExtra("subId", subId)
                                            )
                                        },
                                        onRemoveSub = { subId -> subscriptionsViewModel.remove(subId) },
                                        onGenerateGroup = { subId -> subscriptionsViewModel.ensurePolicyGroup(subId) },
                                        onShareQRCode = { url -> subscriptionsViewModel.shareQRCode(url) },
                                        onShareClipboard = { url -> subscriptionsViewModel.shareClipboard(url) },
                                        // The host draws the floating bars over this screen, so its add button
                                        // has to sit above them rather than behind the glass.
                                        fabBottomInset = navBarHeight,
                                        embedded = true,
                                        onGroupsChanged = { onAction(MainAction.RefreshGroups) }
                                    )
                                }
                            }
                        }

                        MainTab.Settings -> {
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onBackClick = { selectedTab = MainTab.Nodes.ordinal },
                                onModeHelpClicked = { settingsViewModel.openModeHelp(context) },
                                onSystemVpnSettingsClicked = { settingsViewModel.openSystemVpnSettings(context) },
                                onDetailVisibilityChange = { open -> tabDetailOpen = open },
                                embedded = true,
                                isRunning = isRunning,
                                navState = settingsNav,
                                active = currentTab == MainTab.Settings,
                                onHomePreviewChange = { settingsHomePreview = it }
                            )
                        }
                    }
                }
            }

            MainNavigationBar(
                selectedTab = currentTab,
                onTabSelected = { tab -> selectedTab = tab.ordinal },
                backdrop = backdrop,
                glassEnabled = glassActive,
                // Sliding the bar out with a graphics layer keeps it in the hit test path, unlike
                // AnimatedVisibility: a tap on the glass that is on its way down would still land
                // on a destination. The bar takes itself out of touch and accessibility instead.
                interactive = !barsHidden && !tabDetailOpen && !rawNodesVisible,
                dockStyle = dockStyle,
                liquidGlass = liquidGlass,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        translationY = barShift.toPx() + detailShift.toPx()
                        alpha = barAlpha * detailAlpha
                    }
                    .onSizeChanged { navBarHeightPx = it.height }
            )

            if (currentTab == MainTab.Nodes) {
                // The connection bar lives on the home dashboard now, so the node tab is a pure list;
                // only the delay test keeps a thumb-reach shortcut here.
                SmallFloatingActionButton(
                    onClick = {
                        if (uiState.isTesting) {
                            onAction(MainAction.CancelTesting)
                        } else if (selectedGuid != null && dashboardGroups.any { it.id == selectedGuid }) {
                            mainViewModel.testPolicyGroup(selectedGuid, TestMode.REAL_PING)
                        } else {
                            mainViewModel.testAllPolicyGroups(TestMode.REAL_PING)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 21.dp, bottom = navBarHeight + 12.dp)
                        .graphicsLayer {
                            translationY = barShift.toPx()
                            alpha = barAlpha
                        },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        painter = painterResource(
                            if (uiState.isTesting) {
                                R.drawable.ic_qu_stop_24dp
                            } else {
                                R.drawable.ic_flash_on_24dp
                            }
                        ),
                        contentDescription = stringResource(
                            if (uiState.isTesting) {
                                R.string.action_cancel
                            } else {
                                R.string.title_real_ping_all_server
                            }
                        )
                    )
                }
            }
        }
    }
}

/** One page per subscription bucket, with tab selection saved by group ID in the view model. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeTabsLayout(
    groups: List<GroupMapItem>,
    mainViewModel: MainViewModel,
    selectedGroupId: String,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    searchQuery: String,
    doubleColumn: Boolean,
    hiddenServerGuids: Set<String>,
    showHiddenServers: Boolean,
    onSelectGroup: (String) -> Unit,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
    contentPadding: PaddingValues,
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true
) {
    val savedIndex = groups.indexOfFirst { it.id == selectedGroupId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = savedIndex, pageCount = { groups.size })
    val scope = rememberCoroutineScope()
    val selectedIndex = pagerState.currentPage.coerceIn(0, groups.lastIndex)
    val currentGroupId by rememberUpdatedState(selectedGroupId)
    val selectGroup by rememberUpdatedState(onSelectGroup)

    LaunchedEffect(selectedGroupId, savedIndex) {
        if (pagerState.currentPage != savedIndex) pagerState.scrollToPage(savedIndex)
    }
    LaunchedEffect(groups, pagerState) {
        snapshotFlow { groups.getOrNull(pagerState.settledPage)?.id }
            .drop(1)
            .collect { groupId ->
                if (groupId != null && groupId != currentGroupId) selectGroup(groupId)
            }
    }

    Column(Modifier.fillMaxSize()) {
        GroupTabBar(
            groups = groups,
            selectedTabIndex = selectedIndex,
            mainViewModel = mainViewModel,
            onTabClick = { index ->
                scope.launch { pagerState.animateScrollToPage(index) }
            }
        )
        HorizontalPager(
            state = pagerState,
            key = { groups[it].id },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            val group = groups[page]
            GroupPagerPage(
                groupId = group.id,
                mainViewModel = mainViewModel,
                selectedGuid = selectedGuid,
                locateTarget = locateTarget,
                doubleColumnDisplay = doubleColumn,
                searchQuery = searchQuery,
                onSelectServer = onSelectServer,
                onEditServer = onEditServer,
                onShareServer = onShareServer,
                onMoreServer = onMoreServer,
                onRemoveServer = onRemoveServer,
                hiddenServerGuids = hiddenServerGuids,
                showHiddenServers = showHiddenServers,
                contentPadding = contentPadding,
                showPurity = showPurity,
                showAddress = showAddress,
                showType = showType
            )
        }
    }
}

private val policyMenuActions = listOf(
    MainMoreMenuAction.RestartService,
    MainMoreMenuAction.TestAll,
    MainMoreMenuAction.TestAllRealPing,
    MainMoreMenuAction.ProbeAllNodes,
    MainMoreMenuAction.NewPolicyGroup,
    MainMoreMenuAction.NodePageSettings
)

private val rawNodeMenuActions = listOf(
    MainMoreMenuAction.DeleteAll,
    MainMoreMenuAction.DeleteDuplicate,
    MainMoreMenuAction.ExportAll,
    MainMoreMenuAction.SortByTestResults,
    MainMoreMenuAction.TestAllRealPing,
    MainMoreMenuAction.ProbeAllNodes
)

/**
 * 四个主 tab 的左右滑动切换。
 *
 * 只做拖动识别，不引入 [androidx.compose.foundation.pager.HorizontalPager]：pager 会同时组合
 * 相邻页，把玻璃 backdrop 的渲染压力放大，而节点页内部已有自己的 pager，两层 pager 会互相
 * 抢手势。这里一旦发现这次拖动已被子节点（页面内的 pager、轮播）消费，就不再计数。
 */
private fun Modifier.tabSwipeGesture(
    enabled: Boolean,
    key: Any?,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
): Modifier = this.pointerInput(key, enabled) {
    if (!enabled) return@pointerInput
    var total = 0f
    detectHorizontalDragGestures(
        onDragStart = { total = 0f },
        onHorizontalDrag = { change, dragAmount ->
            if (change.isConsumed) return@detectHorizontalDragGestures
            total += dragAmount
        },
        onDragEnd = {
            val threshold = size.width * TAB_SWIPE_THRESHOLD
            if (total <= -threshold) {
                onSwipeLeft()
            } else if (total >= threshold) {
                onSwipeRight()
            }
            total = 0f
        },
        onDragCancel = { total = 0f },
    )
}

/** Fraction of the screen width a drag must cover before it counts as a tab switch. */
private const val TAB_SWIPE_THRESHOLD = 0.14f

/** Distance the floating bars slide down when they retreat. */
private val BARS_HIDE_SHIFT = 140.dp

/** Longest the pull-to-refresh indicator stays up when the reload produces no visible change. */
private const val PULL_REFRESH_INDICATOR_MS = 1_200L

/**
 * Tab switch lengths. Both stay well under a fifth of a second: an [AnimatedContent] transition keeps
 * the outgoing and the incoming page composed until it ends, and these pages are a node list, a
 * subscription list and a settings list, drawn over the layer the glass dock records. The exit fade
 * is the shorter of the two so the outgoing page is dropping out of the frame before the incoming one
 * lands.
 */
private const val TAB_SLIDE_MS = 180
private const val TAB_FADE_MS = 160

/**
 * How long a connect tap stays armed for releasing this window. Starting the core can take a few
 * seconds on a slow subscription; past this the tap is treated as a start that never landed, so it
 * cannot fire against a connection some other entry point (tile, notification) began later.
 */
private const val RELEASE_ARM_TIMEOUT_MS = 60_000L
