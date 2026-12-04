package com.v2ray.ang.ui.mobile.main.component

import android.app.Activity
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.v2ray.ang.AppConfig.RELEASE_UI_FINISH
import com.v2ray.ang.AppConfig.RELEASE_UI_OFF
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.PerAppProxyActivity
import com.v2ray.ang.ui.mobile.RoutingEditActivity
import com.v2ray.ang.ui.mobile.RoutingSettingScreen
import com.v2ray.ang.ui.mobile.SubEditActivity
import com.v2ray.ang.ui.mobile.SubSettingScreen
import com.v2ray.ang.ui.mobile.UserAssetActivity
import com.v2ray.ang.ui.mobile.settings.SettingsScreen
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.compose.TabAnimation
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.dashboard.DashboardScreen
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel
import com.v2ray.ang.vm.RoutingSettingsViewModel
import com.v2ray.ang.vm.SettingsViewModel
import com.v2ray.ang.vm.SubscriptionsViewModel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Room between the test pill and the dock, so the glass bar never covers it. */
private val NODE_TEST_FAB_BOTTOM_INSET = 76.dp

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val groups = uiState.groups
    val countryPresets by mainViewModel.countryPresets.collectAsStateWithLifecycle()
    val isLoading by mainViewModel.isLoading.collectAsStateWithLifecycle()
    val isRunning = uiState.isRunning
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    // The daemon samples the core counters and broadcasts them; the page only listens.
    val traffic by mainViewModel.traffic.collectAsStateWithLifecycle()
    val doubleColumnDisplay = uiState.doubleColumnDisplay
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap
    val nodesListView by mainViewModel.nodesListView.collectAsStateWithLifecycle()
    val hiddenGroupIds by mainViewModel.hiddenGroupIds.collectAsStateWithLifecycle()
    val nodesCardDensity by mainViewModel.nodesCardDensity.collectAsStateWithLifecycle()
    val nodesStickyHeader by mainViewModel.nodesStickyHeader.collectAsStateWithLifecycle()
    val hiddenServerGuids by mainViewModel.hiddenServerGuids.collectAsStateWithLifecycle()
    val showHiddenServers by mainViewModel.showHiddenServers.collectAsStateWithLifecycle()
    val visibleGroups = remember(groups, hiddenGroupIds) {
        groups.filter { group -> group.id !in hiddenGroupIds }
    }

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
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(MainTab.Home.ordinal) }
    val currentTab = MainTab.entries.getOrElse(selectedTab) { MainTab.Home }

    val settingsViewModel: SettingsViewModel = viewModel()
    val subscriptionsViewModel: SubscriptionsViewModel = viewModel()
    val subscriptionsLoading by subscriptionsViewModel.isLoading.collectAsStateWithLifecycle()

    LaunchedEffect(currentTab) {
        when (currentTab) {
            MainTab.Subscriptions -> subscriptionsViewModel.reload()
            MainTab.Settings -> settingsViewModel.refreshSystemVpnSettingsAvailability()
            MainTab.Nodes, MainTab.Home -> Unit
        }
    }

    var showSearch by rememberSaveable { mutableStateOf(false) }
    val searchQuery = uiState.searchQuery
    var showDelAllConfirm by remember { mutableStateOf(false) }
    var showDelDuplicateConfirm by remember { mutableStateOf(false) }
    var showDelInvalidConfirm by remember { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable(stateSaver = ServerDeleteTarget.Saver) {
        mutableStateOf<ServerDeleteTarget?>(null)
    }
    var showUpdateSubDialog by remember { mutableStateOf(false) }
    var showGroupVisibility by remember { mutableStateOf(false) }
    var showNodePageSettings by remember { mutableStateOf(false) }

    var shareTarget by remember { mutableStateOf<Triple<String, ProfileItem, Boolean>?>(null) }
    val removeServer: (String, String) -> Unit = { guid, profileName ->
        if (confirmRemove) {
            showRemoveConfirm = ServerDeleteTarget(guid, profileName)
        } else {
            onAction(MainAction.RemoveServer(guid))
        }
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { visibleGroups.size.coerceAtLeast(1) }
    )

    LaunchedEffect(visibleGroups, uiState.selectedGroupId) {
        if (visibleGroups.isEmpty()) return@LaunchedEffect
        val selectedIndex = visibleGroups.indexOfFirst { it.id == uiState.selectedGroupId }
            .takeIf { it >= 0 } ?: 0
        if (!pagerState.isScrollInProgress && pagerState.settledPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    // Release the UI only for the connection this window started. Binding it to "is running" made
    // every later launch quit immediately while the core stayed up, which left no way back into the
    // settings. Off by default: the user opts in under advanced settings.
    val releaseUiMode = remember {
        MmkvManager.decodeSettingsString(AppConfig.PREF_RELEASE_UI_ON_CONNECT, RELEASE_UI_OFF)
            ?: RELEASE_UI_OFF
    }
    var releasePending by remember { mutableStateOf(false) }
    // A release is armed only by a connect tap made in this window, so opening the app to look at
    // the state never dismisses it.
    val dispatchAction: (MainAction) -> Unit = { action ->
        if (action == MainAction.ToggleService) {
            releasePending = true
        }
        onAction(action)
    }
    LaunchedEffect(isRunning, releasePending) {
        if (!isRunning || !releasePending) return@LaunchedEffect
        releasePending = false
        if (releaseUiMode == RELEASE_UI_OFF) return@LaunchedEffect
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.finishAndRemoveTask()
        if (releaseUiMode == RELEASE_UI_EXIT) {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    val latestGroups by rememberUpdatedState(groups)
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
    val detailShift by animateDpAsState(
        targetValue = if (tabDetailOpen) barsHideShift else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "tabDetailShift"
    )
    val detailAlpha by animateFloatAsState(
        targetValue = if (tabDetailOpen) 0f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tabDetailAlpha"
    )

    // A hidden bar must not stay away once the page changes: the top bar's settings shortcut is the
    // one way to switch tabs while the bars are off screen, and the new tab has to show its bar.
    LaunchedEffect(currentTab) {
        dock.show()
        tabDetailOpen = false
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val currentGroups = latestGroups
                if (page in currentGroups.indices) {
                    onAction(MainAction.SelectGroup(currentGroups[page].id))
                }
            }
    }

    MainDialogs(
        showDelAllConfirm = showDelAllConfirm,
        onDismissDelAll = { showDelAllConfirm = false },
        onConfirmDelAll = { showDelAllConfirm = false; onAction(MainAction.RemoveAllServers) },
        showDelDuplicateConfirm = showDelDuplicateConfirm,
        onDismissDelDuplicate = { showDelDuplicateConfirm = false },
        onConfirmDelDuplicate = { showDelDuplicateConfirm = false; onAction(MainAction.RemoveDuplicateServers) },
        showDelInvalidConfirm = showDelInvalidConfirm,
        onDismissDelInvalid = { showDelInvalidConfirm = false },
        onConfirmDelInvalid = { showDelInvalidConfirm = false; onAction(MainAction.RemoveInvalidServers) },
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
        )
    }
    if (shareQRCodeBitmap != null) {
        QRCodeDialog(bitmap = shareQRCodeBitmap, onDismiss = { onAction(MainAction.DismissQRCodeDialog) })
    }

    if (showUpdateSubDialog) {
        SubscriptionUpdateDialog(
            subId = uiState.selectedGroupId,
            onLoadingStateChanged = { loading -> mainViewModel.setLoading(loading) },
            onUpdated = { onAction(MainAction.RefreshGroups) },
            onDismiss = { showUpdateSubDialog = false }
        )
    }

    if (showGroupVisibility) {
        GroupVisibilityDialog(
            groups = groups,
            hiddenGroupIds = hiddenGroupIds,
            onToggle = { groupId, hidden -> mainViewModel.setGroupHidden(groupId, hidden) },
            onDismiss = { showGroupVisibility = false }
        )
    }

    if (showNodePageSettings) {
        NodePageSettingsDialog(
            listView = nodesListView,
            cardDensity = nodesCardDensity,
            stickyHeader = nodesStickyHeader,
            showHiddenServers = showHiddenServers,
            onListViewChange = { listView -> mainViewModel.setNodesListView(listView) },
            onCardDensityChange = { density -> mainViewModel.setNodesCardDensity(density) },
            onStickyHeaderChange = { enabled -> mainViewModel.setNodesStickyHeader(enabled) },
            onShowHiddenServersChange = { enabled -> mainViewModel.setShowHiddenServers(enabled) },
            onCollapseAll = {
                mainViewModel.collapseAllGroups()
                showNodePageSettings = false
            },
            onExpandAll = {
                mainViewModel.expandAllGroups()
                showNodePageSettings = false
            },
            // The group list keeps its own dialog: it can be long, and it has to stay a checklist
            // rather than a second column inside this panel.
            onOpenGroupVisibility = {
                showNodePageSettings = false
                showGroupVisibility = true
            },
            onDismiss = { showNodePageSettings = false }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (currentTab == MainTab.Nodes) {
                MainTopBar(
                    isLoading = isLoading,
                    showSearch = showSearch,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { onAction(MainAction.Search(it)) },
                    onSearchClose = {
                        onAction(MainAction.Search(""))
                        showSearch = false
                    },
                    onSearchToggle = { show: Boolean -> showSearch = show },
                    onMenuClick = { selectedTab = MainTab.Settings.ordinal },
                    menuIconRes = R.drawable.ic_settings_24dp,
                    menuContentDescription = R.string.title_settings,
                    onLocateClick = { onAction(MainAction.LocateSelectedServer) },
                    onAction = onAction,
                    onMoreMenuAction = { action ->
                        when (action) {
                            MainMoreMenuAction.RestartService -> onAction(MainAction.RestartService)
                            MainMoreMenuAction.DeleteAll -> showDelAllConfirm = true
                            MainMoreMenuAction.DeleteDuplicate -> showDelDuplicateConfirm = true
                            MainMoreMenuAction.DeleteInvalid -> showDelInvalidConfirm = true
                            MainMoreMenuAction.ExportAll -> onAction(MainAction.ExportAll)
                            MainMoreMenuAction.LocateSelected -> onAction(MainAction.LocateSelectedServer)
                            MainMoreMenuAction.SortByTestResults -> onAction(MainAction.SortByTestResults)
                            MainMoreMenuAction.TestAll -> onAction(MainAction.TestAllServers)
                            MainMoreMenuAction.TestAllRealPing -> onAction(MainAction.TestRealAllServers)
                            MainMoreMenuAction.UpdateSubscriptions -> showUpdateSubDialog = true
                            MainMoreMenuAction.PerAppProxy -> context.startActivity(
                                Intent(context, PerAppProxyActivity::class.java)
                            )
                            MainMoreMenuAction.NodePageSettings -> showNodePageSettings = true
                        }
                    }
                )
            } else if (currentTab != MainTab.Home && !tabDetailOpen) {
                TopAppBar(
                    title = { Text(stringResource(currentTab.labelRes)) },
                    actions = {
                        if (currentTab == MainTab.Subscriptions) {
                            // Adding lives on the screen's own floating button, as in Bettbox; the
                            // top bar keeps the bulk update only.
                            IconButton(onClick = { subscriptionsViewModel.updateSubscriptions() }) {
                                Icon(
                                    painterResource(R.drawable.ic_restore_24dp),
                                    contentDescription = stringResource(R.string.acc_update_subscriptions)
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            // The reference client puts the bulk delay test on a floating pill; it only makes sense
            // on the flat list, where every group is on screen at once.
            if (currentTab == MainTab.Nodes && nodesListView) {
                ExtendedFloatingActionButton(
                    onClick = {
                        onAction(if (uiState.isTesting) MainAction.CancelTesting else MainAction.TestAllServers)
                    },
                    modifier = Modifier.padding(bottom = NODE_TEST_FAB_BOTTOM_INSET),
                    icon = {
                        Icon(
                            painterResource(
                                if (uiState.isTesting) R.drawable.ic_stop_24dp
                                else R.drawable.ic_stopwatch_24dp
                            ),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            stringResource(
                                if (uiState.isTesting) R.string.connection_test_testing
                                else R.string.dashboard_test_all
                            )
                        )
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
                    .then(if (glassActive) Modifier.layerBackdrop(backdrop) else Modifier)
            ) {
                // The tab animation runs at cross-fade length in both modes because the outgoing and
                // the incoming page are composed side by side until it ends, and every page here is a
                // list on top of the layer the glass dock records. No SizeTransform is applied on
                // purpose: both branches fill the same box, so animating the container size would buy
                // nothing and cost a second measurement pass per frame.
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
                                } + fadeIn(tween(durationMillis = TAB_SLIDE_MS))) togetherWith
                                    (slideOutHorizontally(tween(durationMillis = TAB_SLIDE_MS)) { width ->
                                        if (forward) -width else width
                                    } + fadeOut(tween(durationMillis = TAB_FADE_MS)))

                            TabAnimation.FADE ->
                                fadeIn(tween(durationMillis = TAB_FADE_MS)) togetherWith
                                    fadeOut(tween(durationMillis = TAB_FADE_MS))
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
                                displayText = displayText,
                                selectedGuid = selectedGuid,
                                groups = groups,
                                selectedGroupId = uiState.selectedGroupId,
                                onAction = dispatchAction,
                                onOpenNodes = { selectedTab = MainTab.Nodes.ordinal },
                                traffic = traffic,
                                contentPaddingBottom = navBarHeight
                            )
                        }

                        MainTab.Nodes -> {
                            if (groups.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            start = innerPadding.calculateStartPadding(layoutDirection),
                                            top = innerPadding.calculateTopPadding(),
                                            end = innerPadding.calculateEndPadding(layoutDirection)
                                        )
                                ) {
                                    CountryPresetBar(
                                        presets = countryPresets,
                                        selectedGuid = selectedGuid,
                                        onPresetClick = { preset, label ->
                                            onAction(MainAction.ApplyCountryPreset(preset, label))
                                        }
                                    )

                                    if (nodesListView) {
                                        AllGroupsNodeList(
                                            groups = groups,
                                            mainViewModel = mainViewModel,
                                            selectedGuid = selectedGuid,
                                            locateTarget = uiState.locateTarget,
                                            hiddenGroupIds = hiddenGroupIds,
                                            cardDensity = nodesCardDensity,
                                            stickyHeader = nodesStickyHeader,
                                            hiddenServerGuids = hiddenServerGuids,
                                            showHiddenServers = showHiddenServers,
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
                                            onHideServer = { guid -> mainViewModel.setServerHidden(guid, true) },
                                            onLocateHandled = {
                                                uiState.locateTarget?.let { onAction(MainAction.LocateHandled(it)) }
                                            },
                                            contentPadding = PaddingValues(bottom = navBarHeight + 8.dp)
                                        )
                                    } else {
                                        if (visibleGroups.size > 1) {
                                            GroupTabBar(
                                                groups = visibleGroups,
                                                selectedTabIndex = pagerState.currentPage.coerceIn(
                                                    0,
                                                    visibleGroups.lastIndex
                                                ),
                                                mainViewModel = mainViewModel,
                                                onTabClick = { targetIndex ->
                                                    scope.launch {
                                                        pagerState.navigateToPageOptimized(
                                                            targetPage = targetIndex,
                                                            animateAdjacentPage = true
                                                        )
                                                    }
                                                }
                                            )
                                        }

                                        HorizontalPager(
                                            state = pagerState,
                                            modifier = Modifier.fillMaxSize(),
                                            userScrollEnabled = true,
                                            beyondViewportPageCount = 1,
                                            key = { page ->
                                                visibleGroups.getOrNull(page)?.id ?: "group-page-$page"
                                            }
                                        ) { page ->
                                            val group = visibleGroups.getOrNull(page) ?: return@HorizontalPager

                                            GroupPagerPage(
                                                groupId = group.id,
                                                mainViewModel = mainViewModel,
                                                selectedGuid = selectedGuid,
                                                locateTarget = uiState.locateTarget,
                                                doubleColumnDisplay = doubleColumnDisplay,
                                                searchQuery = searchQuery,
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
                                                contentPadding = PaddingValues(
                                                    start = 0.dp,
                                                    top = 0.dp,
                                                    end = 0.dp,
                                                    bottom = navBarHeight + 8.dp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        MainTab.Subscriptions -> {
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
                                onShareQRCode = { url -> subscriptionsViewModel.shareQRCode(url) },
                                onShareClipboard = { url -> subscriptionsViewModel.shareClipboard(url) },
                                selectedGroupId = uiState.selectedGroupId,
                                onApplyGroup = { groupId -> onAction(MainAction.SelectGroup(groupId)) },
                                // The host draws the floating bars over this screen, so its add button
                                // has to sit above them rather than behind the glass.
                                fabBottomInset = navBarHeight,
                                embedded = true
                            )
                        }

                        MainTab.Settings -> {
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onBackClick = { selectedTab = MainTab.Nodes.ordinal },
                                onModeHelpClicked = { settingsViewModel.openModeHelp(context) },
                                onSystemVpnSettingsClicked = { settingsViewModel.openSystemVpnSettings(context) },
                                onDetailVisibilityChange = { open -> tabDetailOpen = open },
                                embedded = true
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
                interactive = !barsHidden && !tabDetailOpen,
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
                        } else {
                            onAction(MainAction.TestAllServers)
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

/** Distance the floating bars slide down when they retreat. */
private val BARS_HIDE_SHIFT = 140.dp

/**
 * Tab switch lengths. Both stay well under a fifth of a second: an [AnimatedContent] transition keeps
 * the outgoing and the incoming page composed until it ends, and these pages are a node list, a
 * subscription list and a settings list, drawn over the layer the glass dock records. The exit fade
 * is the shorter of the two so the outgoing page is dropping out of the frame before the incoming one
 * lands.
 */
private const val TAB_SLIDE_MS = 180
private const val TAB_FADE_MS = 160