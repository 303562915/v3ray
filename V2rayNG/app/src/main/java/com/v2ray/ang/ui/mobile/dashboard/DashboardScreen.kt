package com.v2ray.ang.ui.mobile.dashboard

import android.content.Intent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.DashboardGroupMember
import com.v2ray.ang.dto.TrafficSample
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SpeedtestManager
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.v2ray.ang.ui.mobile.LogcatActivity
import com.v2ray.ang.ui.mobile.compose.AppPolicyRouteNode
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.buildAppPolicyRouteNodes
import com.v2ray.ang.ui.mobile.compose.reorderableDragHandle
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.vm.AppPolicyViewModel
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Home dashboard, arranged the way FlClash arranges its dashboard: one centred column (max 560 dp)
 * of cards that size themselves from their content, 8 dp apart, in a user-chosen order.
 *
 * Edit mode follows FlClash's editor: long-press to drag a card, remove it with the corner badge
 * (the status card stays), and add cards back from the list at the bottom.
 *
 * All data comes from one 1 s tick ([rememberDashboardTick]) owned by this page; nothing here polls
 * while the screen is not resumed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardScreen(
    isRunning: Boolean,
    status: MainStatus,
    isTesting: Boolean,
    showTcpTest: Boolean,
    showRealPingTest: Boolean,
    showProbeTest: Boolean,
    displayText: String,
    selectedGuid: String?,
    /** The same stored policy groups as the strategy tab. */
    dashboardGroups: List<DashboardGroupEntry>,
    /** Members of one group, resolved on demand for the group sheet. */
    loadMembers: suspend (String) -> List<DashboardGroupMember>,
    /** Exit read over the system network while the tunnel is off. */
    directExit: SpeedtestManager.RemoteEndpointInfo?,
    onRefreshDirectExit: () -> Unit,
    /** True while a subscription update runs, so the sheet's refresh button can show progress. */
    refreshing: Boolean,
    onAction: (MainAction) -> Unit,
    onOpenNodes: () -> Unit,
    traffic: TrafficSample,
    glassBackdrop: LayerBackdrop?,
    liquidGlass: LiquidGlass,
    modifier: Modifier = Modifier,
    contentPaddingBottom: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var cards by remember { mutableStateOf(DashboardLayoutStore.load()) }
    // The group whose members the sheet lists, plus the members once they have been resolved.
    // Both live only while the sheet is up, so a large group costs nothing afterwards.
    var sheetGroupId by remember { mutableStateOf<String?>(null) }
    var sheetMembers by remember { mutableStateOf<List<DashboardGroupMember>?>(null) }
    // The routing sketch the topology card draws. It is re-read whenever the page comes back to the
    // front — the policy page behind that card is where the list changes — never polled.
    var topology by remember { mutableStateOf(loadTopologyNodes()) }
    // The sketch draws the same icon row and outbound caption as the policy page, so it borrows
    // that page's caches instead of keeping its own: the view model loads icons on IO with a
    // bounded cache and cancels the previous pass, and only the few visible nodes are requested.
    val policyViewModel: AppPolicyViewModel = viewModel()
    val topologyIcons by policyViewModel.appIcons.collectAsStateWithLifecycle()
    val topologyTargets by policyViewModel.targetStatus.collectAsStateWithLifecycle()
    val sketchedNodes = remember(topology) { topology }

    fun refreshSketchDetails() {
        val nodes = topology
        if (nodes.isEmpty()) return
        policyViewModel.loadAppIcons(nodes.flatMap { it.iconPackages })
        policyViewModel.refreshTargetStatus(nodes.map { it.tag })
    }

    LaunchedEffect(sketchedNodes) { refreshSketchDetails() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        topology = loadTopologyNodes()
        refreshSketchDetails()
    }
    val tick = rememberDashboardTick(isRunning, traffic)
    val editSway = if (editing) {
        rememberInfiniteTransition(label = "dashboardEditSway").animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_600, easing = LinearEasing),
            ),
            label = "dashboardEditSwayPhase"
        )
    } else {
        null
    }

    val profile = remember(selectedGuid) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val test = (status as? MainStatus.ConnectionTest)?.result
    val showStatusSkeleton = !isRunning || test?.country.isNullOrBlank() ||
        test?.ipAddress.isNullOrBlank() || (test != null && !test.ipQualityChecked)
    val skeletonSweep = if (showStatusSkeleton) {
        rememberInfiniteTransition(label = "dashboardStatusSkeleton").animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_100, easing = LinearEasing),
            ),
            label = "dashboardStatusSkeletonSweep",
        )
    } else {
        null
    }

    val view = DashboardViewState(
        isRunning = isRunning,
        statusText = displayText,
        delayMillis = test?.delayMillis,
        testing = status is MainStatus.Testing || (test != null && !test.delayComplete),
        country = test?.country,
        ipAddress = test?.ipAddress,
        ipQuality = test?.ipQuality,
        ipQualityChecked = test?.ipQualityChecked ?: false,
        skeletonSweep = skeletonSweep,
        ipPurity = test?.ipPurity,
        ipOrganization = test?.ipOrganization,
        profileName = profile?.remarks.orEmpty(),
        profileServer = profile?.server.orEmpty(),
        profileType = profile?.configType,
        selectedGuid = selectedGuid,
        direct = directExit,
        tick = tick,
        groups = dashboardGroups,
        topology = topology,
        topologyIcons = topologyIcons,
        topologyTargets = topologyTargets,
        // Rates only ever come from a sample the running core produced. The daemon stops sending
        // when it stops and says so on its last message, so a stopped tunnel never keeps drawing
        // whatever it was carrying a second before.
        trafficByTag = if (isRunning && traffic.running) traffic.proxyByTagBps else emptyMap(),
        trafficByTagTotal = if (isRunning && traffic.running) traffic.proxyByTagTotal else emptyMap(),
        activePolicyApps = if (isRunning && traffic.running) traffic.activePolicyApps else emptyMap(),
        defaultProxyApps = if (isRunning && traffic.running) traffic.defaultProxyApps else emptyList(),
    )
    // The routing sketch edits the stored policies in place: a node action is the same write the
    // policy page performs, followed by one reload so the card and the page never disagree. The
    // list is a handful of MMKV records, so the read stays on the calling thread like the policy
    // view model does, and a stopped tunnel is never started by a sketch edit.
    fun reloadTopology() {
        topology = loadTopologyNodes()
    }

    fun policyIndex(policyId: String): Int =
        runCatching { SettingsManager.getAppPolicies().indexOfFirst { it.id == policyId } }
            .getOrDefault(-1)

    val callbacks = DashboardCallbacks(
        // The card works out which state the tap wants; the service is asked for that state
        // directly, so a second tap during a slow start still means "stop".
        onToggle = { running -> onAction(MainAction.SetServiceRunning(running)) },
        // With the tunnel down there is no delay to measure, so the badge re-reads the DIRECT exit.
        onTestCurrent = {
            if (isRunning) onAction(MainAction.TestCurrentServer) else onRefreshDirectExit()
        },
        onTestAll = { onAction(MainAction.TestAllServers) },
        onUpdateSubscriptions = { onAction(MainAction.UpdateSubscriptions) },
        onOpenNodes = onOpenNodes,
        onOpenGroupSheet = {
            // Opens on the group the exit belongs to — the group itself, or the group holding a
            // pinned member — otherwise the first group, so the sheet never lands arbitrarily.
            val current = dashboardGroups.firstOrNull { it.id == selectedGuid }
                ?: dashboardGroups.firstOrNull { selectedGuid != null && selectedGuid in it.memberGuids }
                ?: dashboardGroups.firstOrNull()
            if (current == null) {
                onOpenNodes()
            } else {
                sheetMembers = null
                sheetGroupId = current.id
            }
        },
        onOpenPerApp = {
            context.startActivity(
                android.content.Intent(
                    context,
                    com.v2ray.ang.ui.mobile.PerAppProxyActivity::class.java
                )
            )
        },
        onOpenAppPolicies = {
            context.startActivity(
                android.content.Intent(
                    context,
                    com.v2ray.ang.ui.mobile.AppPolicyActivity::class.java
                )
            )
        },
        onTopologyOpenPolicy = { policyId ->
            val index = policyIndex(policyId)
            if (index >= 0) {
                context.startActivity(
                    android.content.Intent(
                        context,
                        com.v2ray.ang.ui.mobile.AppPolicyEditActivity::class.java
                    ).putExtra("position", index)
                )
            }
        },
        onTopologySetOutbound = { policyId, tag ->
            val index = policyIndex(policyId)
            val policy = if (index >= 0) SettingsManager.getAppPolicy(index) else null
            if (policy != null && policy.outboundTag != tag) {
                SettingsManager.saveAppPolicy(index, policy.copy(outboundTag = tag))
                reloadTopology()
                if (isRunning) onAction(MainAction.RestartService)
            }
        },
        onTopologyToggleEnabled = { policyId, enabled ->
            val index = policyIndex(policyId)
            val policy = if (index >= 0) SettingsManager.getAppPolicy(index) else null
            if (policy != null && policy.enabled != enabled) {
                SettingsManager.saveAppPolicy(index, policy.copy(enabled = enabled))
                // Same rule the policy page follows: enabling needs a mode that can route by app.
                if (enabled) SettingsManager.ensureAppPolicyRuntimeMode()
                reloadTopology()
                if (isRunning) onAction(MainAction.RestartService)
            }
        },
        onTopologyMove = { fromPolicyId, toPolicyId ->
            val from = policyIndex(fromPolicyId)
            val to = policyIndex(toPolicyId)
            if (from >= 0 && to >= 0 && from != to) {
                SettingsManager.moveAppPolicy(from, to)
                reloadTopology()
                if (isRunning) onAction(MainAction.RestartService)
            }
        },
        interactive = !editing,
    )

    // A drag emits a new order on every frame; only the settled order reaches the settings store.
    LaunchedEffect(cards) {
        delay(LAYOUT_SAVE_DEBOUNCE_MS)
        DashboardLayoutStore.save(cards)
    }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val list = cards.toMutableList()
        val moved = list.removeAt(from.index)
        list.add(to.index.coerceIn(0, list.size), moved)
        cards = list
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.menu_home),
                        modifier = Modifier.clickable {
                            // The home title doubles as the log entry: tap it to read the session
                            // trace, the same way the settings about page opens the log screen.
                            context.startActivity(Intent(context, LogcatActivity::class.java))
                        }
                    )
                },
                actions = {
                    // FlClash routes both edit and confirmation actions through its glass-aware
                    // AppBarActionButton. Sample the page layer instead of painting an opaque pill.
                    val actionShape = CircleShape
                    val isDarkTheme = LocalDarkTheme.current
                    val actionTint = if (isDarkTheme) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                            alpha = liquidGlass.tintAlphaDark * liquidGlass.paneAlpha
                        )
                    } else {
                        Color(0xFFF4F4F4).copy(
                            alpha = liquidGlass.tintAlphaLight * liquidGlass.paneAlpha
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(40.dp)
                            .then(
                                if (liquidGlass.isGlass && glassBackdrop != null) {
                                    Modifier.drawBackdrop(
                                        backdrop = glassBackdrop,
                                        shape = { actionShape },
                                        effects = {
                                            colorControls(
                                                saturation = if (isDarkTheme) 1.925f else 2.1f
                                            )
                                            blur(
                                                liquidGlass.blur.toPx() *
                                                    (1f + 0.15f * (1f - liquidGlass.paneAlpha))
                                            )
                                            lens(
                                                liquidGlass.lens.toPx(),
                                                liquidGlass.lens.toPx(),
                                                chromaticAberration = liquidGlass.chromaticAberration
                                            )
                                        },
                                        highlight = { Highlight.Default },
                                        onDrawSurface = { drawRect(actionTint) }
                                    )
                                } else {
                                    Modifier
                                        .clip(actionShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = { editing = !editing }) {
                            Icon(
                                painter = painterResource(
                                    if (editing) R.drawable.ic_action_done else R.drawable.ic_edit_24dp
                                ),
                                contentDescription = stringResource(
                                    if (editing) R.string.acc_save else R.string.action_edit
                                ),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val side = maxOf(
                DashboardMetrics.MIN_SIDE_PADDING.toFloat(),
                (maxWidth.value - DashboardMetrics.MAX_COLUMN_WIDTH) / 2f
            ).dp
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = side,
                    end = side,
                    top = 4.dp,
                    bottom = 16.dp + contentPaddingBottom
                ),
                verticalArrangement = Arrangement.spacedBy(DashboardMetrics.CARD_GAP.dp)
            ) {
                items(cards, key = { it.key }) { card ->
                    ReorderableItem(state = reorderState, key = card.key) { isDragging ->
                        EditableCard(
                            card = card,
                            dragging = isDragging,
                            editing = editing,
                            view = view,
                            callbacks = callbacks,
                            onRemove = { cards = cards.filterNot { it == card } },
                            dragHandle = reorderableDragHandle(),
                            sway = editSway,
                            swayIndex = cards.indexOf(card),
                        )
                    }
                }
                if (editing) {
                    item(key = "add-section") {
                        AddSection(
                            available = DashboardCard.entries.filterNot { it in cards },
                            onAdd = { cards = cards + it },
                            onReset = { cards = DashboardCard.DEFAULT_ORDER }
                        )
                    }
                }
            }
        }
    }

    val openGroup = sheetGroupId?.let { id ->
        dashboardGroups.firstOrNull { it.id == id } ?: dashboardGroups.firstOrNull()
    }
    if (openGroup != null) {
        LaunchedEffect(openGroup, isTesting, refreshing) {
            sheetMembers = loadMembers(openGroup.id)
        }
        GroupServersSheet(
            groups = dashboardGroups,
            group = openGroup,
            members = sheetMembers,
            selectedGuid = selectedGuid,
            refreshing = refreshing,
            isTesting = isTesting,
            showTcpTest = showTcpTest,
            showRealPingTest = showRealPingTest,
            showProbeTest = showProbeTest,
            onTest = { mode -> onAction(MainAction.TestPolicyGroup(openGroup.id, mode)) },
            onCancelTest = { onAction(MainAction.CancelTesting) },
            onDismiss = {
                sheetGroupId = null
                sheetMembers = null
            },
            onSelectGroup = { entry ->
                onAction(MainAction.SelectServer(entry.id))
                if (entry.id != openGroup.id) sheetMembers = null
                sheetGroupId = entry.id
            },
            onSelectMember = { guid ->
                onAction(MainAction.SelectServer(guid))
                sheetGroupId = null
                sheetMembers = null
            },
            onRefresh = {
                // Re-pulls the subscription this exit belongs to; the group's members are rebuilt
                // from the refreshed profiles, so one tap after a provider update is enough.
                onAction(MainAction.UpdateSubscriptions)
            },
        )
    }
}

/** One card plus its edit-mode chrome: the drag handle and the corner remove badge. */
@Composable
private fun EditableCard(
    card: DashboardCard,
    dragging: Boolean,
    editing: Boolean,
    view: DashboardViewState,
    callbacks: DashboardCallbacks,
    onRemove: () -> Unit,
    dragHandle: Modifier,
    sway: State<Float>?,
    swayIndex: Int,
) {
    // Keep the per-card offset small enough for Float to preserve each animation frame.
    val phaseOffset = remember(card.key) {
        ((card.key.hashCode() and Int.MAX_VALUE) % 6_283) / 1_000f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (editing) dragHandle else Modifier)
            .then(if (dragging) Modifier.alpha(0.95f) else Modifier)
            .then(
                if (editing) {
                    Modifier.graphicsLayer {
                        // Read the shared animation inside the layer block, not this composable.
                        // Each card updates only its transform per frame instead of recomposing
                        // the whole dashboard (graphs, icons, cards and list content included).
                        val phase = if (dragging) {
                            0f
                        } else {
                            (sway?.value ?: 0f) *
                                EDIT_SWAYS_PER_LOOP[swayIndex.mod(EDIT_SWAYS_PER_LOOP.size)] +
                                phaseOffset
                        }
                        rotationZ = kotlin.math.sin(phase.toDouble()).toFloat() * 0.7f
                        translationY = kotlin.math.cos(phase.toDouble()).toFloat() * 1.25f * density
                    }
                } else {
                    Modifier
                }
            ),
    ) {
        DashboardCardBody(card = card, view = view, callbacks = callbacks)
        if (editing && card.removable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_remove_24dp),
                    contentDescription = stringResource(R.string.dashboard_remove_widget),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** FlClash's editor ends with the cards that are not on the page yet, one add row each. */
@Composable
private fun AddSection(
    available: List<DashboardCard>,
    onAdd: (DashboardCard) -> Unit,
    onReset: () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = stringResource(R.string.dashboard_add_widget),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 10.dp)
        )
        if (available.isEmpty()) {
            Text(
                text = stringResource(R.string.dashboard_add_widget_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
            )
        } else {
            available.forEach { card ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CARD_SHAPE)
                        .clickable { onAdd(card) }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(card.titleRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(R.string.dashboard_add_widget_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(DashboardMetrics.CARD_GAP.dp))
            }
        }

        // A way back to the shipped arrangement, so a card removed by mistake is one tap away.
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CARD_SHAPE)
                .clickable(onClick = onReset)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_restore_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.dashboard_reset_widgets),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Quiet period before a rearranged card list is written to the settings store. */
private const val LAYOUT_SAVE_DEBOUNCE_MS = 400L
private val EDIT_SWAYS_PER_LOOP = floatArrayOf(6f, 7f, 5f)

/**
 * The stored routing policies as map nodes. The list is small and the decode is bounded by it, so
 * one read on resume is cheaper than keeping a second copy warm; a broken store must not take the
 * home page down with it, hence the fallback to an empty sketch.
 */
private fun loadTopologyNodes(): List<AppPolicyRouteNode> =
    runCatching { buildAppPolicyRouteNodes(SettingsManager.getAppPolicies()) }
        .getOrDefault(emptyList())
