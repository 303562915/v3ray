package com.v2ray.ang.ui.mobile.dashboard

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.TrafficSample
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.compose.reorderableDragHandle
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.ui.mobile.main.component.ServerGroupUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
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
    displayText: String,
    selectedGuid: String?,
    groups: List<GroupMapItem>,
    selectedGroupId: String,
    /** Rows of one group, for the in-place node sheet; the owner decides how they are cached. */
    serversOfGroup: (String) -> StateFlow<ServerGroupUiState>,
    /** Asks the owner to load a group whose rows the sheet is about to show. */
    onEnsureGroup: (String) -> Unit,
    onAction: (MainAction) -> Unit,
    onOpenNodes: () -> Unit,
    traffic: TrafficSample,
    modifier: Modifier = Modifier,
    contentPaddingBottom: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var cards by remember { mutableStateOf(DashboardLayoutStore.load()) }
    // The group whose nodes the sheet is showing; null means no sheet. Bettbox switches nodes from
    // the home page itself, so a tap on a group row never navigates away.
    var sheetGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    val tick = rememberDashboardTick(isRunning, traffic)

    val profile = remember(selectedGuid) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val test = (status as? MainStatus.ConnectionTest)?.result

    // Group sizes are read once per group list change, not on the one-second beat.
    val groupRows by produceState(
        initialValue = groups.map { DashboardGroup(it.id, it.remarks, 0, it.id == selectedGroupId) },
        groups,
        selectedGroupId
    ) {
        value = withContext(Dispatchers.IO) {
            groups.map { group ->
                DashboardGroup(
                    id = group.id,
                    name = group.remarks,
                    // A blank id is the "all groups" pseudo entry, and its size is the whole list.
                    nodeCount = if (group.id.isBlank()) MmkvManager.decodeAllServerList().size
                    else MmkvManager.decodeServerList(group.id).size,
                    selected = group.id == selectedGroupId,
                )
            }
        }
    }

    val view = DashboardViewState(
        isRunning = isRunning,
        statusText = displayText,
        delayMillis = test?.delayMillis,
        testing = status is MainStatus.Testing,
        country = test?.country,
        ipAddress = test?.ipAddress,
        ipQuality = test?.ipQuality,
        ipOrganization = test?.ipOrganization,
        profileName = profile?.remarks.orEmpty(),
        profileServer = profile?.server.orEmpty(),
        tick = tick,
        groups = groupRows,
    )
    val callbacks = DashboardCallbacks(
        onToggle = { onAction(MainAction.ToggleService) },
        onTestCurrent = { onAction(MainAction.TestCurrentServer) },
        onTestAll = { onAction(MainAction.TestAllServers) },
        onUpdateSubscriptions = { onAction(MainAction.UpdateSubscriptions) },
        onOpenNodes = onOpenNodes,
        onOpenGroup = { groupId ->
            // Opening a group is also selecting it: the sheet's test button and the nodes tab then
            // both talk about the group the user just tapped, exactly as before but without a jump.
            onAction(MainAction.SelectGroup(groupId))
            sheetGroupId = groupId
        },
        onOpenPerApp = {
            context.startActivity(
                android.content.Intent(
                    context,
                    com.v2ray.ang.ui.mobile.PerAppProxyActivity::class.java
                )
            )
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
                title = { Text(stringResource(R.string.menu_home)) },
                actions = {
                    // FlClash puts editing behind a round pencil button and swaps it for a check.
                    Box(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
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

    val sheetId = sheetGroupId
    if (sheetId != null) {
        // The view model hands out a fresh wrapper per call, so the flow is pinned to the group id;
        // otherwise every recomposition (each test tick) would restart the collection.
        val groupFlow = remember(sheetId) { serversOfGroup(sheetId) }
        val groupState by groupFlow.collectAsStateWithLifecycle()
        LaunchedEffect(sheetId) { onEnsureGroup(sheetId) }
        GroupServersSheet(
            groupName = groups.firstOrNull { it.id == sheetId }?.remarks.orEmpty(),
            state = groupState,
            selectedGuid = selectedGuid,
            isTesting = status is MainStatus.Testing,
            // Nothing to test while the rows are still loading, and a test with no rows is silent.
            canTest = groupState.rows.isNotEmpty(),
            onDismiss = { sheetGroupId = null },
            onSelect = { guid ->
                onAction(MainAction.SelectServer(guid))
                sheetGroupId = null
            },
            onToggleTest = {
                onAction(
                    if (status is MainStatus.Testing) MainAction.CancelTesting
                    else MainAction.TestAllServers
                )
            }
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
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (editing) dragHandle else Modifier)
            .then(if (dragging) Modifier.alpha(0.95f) else Modifier)
    ) {
        DashboardCardBody(card = card, view = view, callbacks = callbacks)
        if (editing && card.removable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_24dp),
                    contentDescription = stringResource(R.string.dashboard_remove_widget),
                    tint = MaterialTheme.colorScheme.onError,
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
