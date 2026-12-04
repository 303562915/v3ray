package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.compose.reorderableDragHandle
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Home dashboard, arranged the way FlClash arranges its dashboard: one column of fixed-height
 * cards in a user-chosen order. Edit mode lets the user drag a card, remove it (the connection card
 * stays) and add cards back from a sheet; the order is stored and the first card opens every time.
 *
 * All the data comes from one 1 s tick ([rememberDashboardTick]) owned by this page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    isRunning: Boolean,
    status: MainStatus,
    displayText: String,
    selectedGuid: String?,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPaddingBottom: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var cards by remember { mutableStateOf(DashboardLayoutStore.load()) }
    var showAddSheet by remember { mutableStateOf(false) }
    val tick = rememberDashboardTick(isRunning)

    val profile = remember(selectedGuid) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val test = (status as? MainStatus.ConnectionTest)?.result
    val view = DashboardViewState(
        isRunning = isRunning,
        statusText = displayText,
        delayMillis = test?.delayMillis,
        testing = status is MainStatus.Testing,
        country = test?.country,
        ipAddress = test?.ipAddress,
        profileName = profile?.remarks.orEmpty(),
        profileServer = profile?.server.orEmpty(),
        tick = tick,
    )
    val callbacks = DashboardCallbacks(
        onToggle = { onAction(MainAction.ToggleService) },
        onTestCurrent = { onAction(MainAction.TestCurrentServer) },
        onTestAll = { onAction(MainAction.TestAllServers) },
        onUpdateSubscriptions = { onAction(MainAction.UpdateSubscriptions) },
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

    // A drag emits a new list on every frame; only the settled order reaches the settings store.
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
                        stringResource(R.string.menu_home)
                    )
                },
                actions = {
                    if (editing) {
                        IconButton(onClick = { showAddSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add_24dp),
                                contentDescription = stringResource(R.string.dashboard_add_widget)
                            )
                        }
                    }
                    TextButton(onClick = { editing = !editing }) {
                        Text(
                            stringResource(if (editing) R.string.acc_save else R.string.action_edit)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = DashboardMetrics.PAGE_PADDING_DP.dp,
                end = DashboardMetrics.PAGE_PADDING_DP.dp,
                top = 4.dp,
                bottom = 16.dp + contentPaddingBottom
            ),
            verticalArrangement = Arrangement.spacedBy(DashboardMetrics.SPACING_DP.dp)
        ) {
            items(cards, key = { it.key }) { card ->
                ReorderableItem(state = reorderState, key = card.key) { isDragging ->
                    DashboardCardSlot(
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
        }
    }

    if (showAddSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = sheetState
        ) {
            AddCardSheet(
                placed = cards.toSet(),
                onAdd = { card ->
                    cards = cards + card
                    showAddSheet = false
                }
            )
        }
    }
}

/** One card plus its edit-mode chrome: remove badge and the drag handle. */
@Composable
private fun DashboardCardSlot(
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
            .height(card.heightDp.dp)
            .then(if (editing) dragHandle else Modifier)
            .then(if (dragging) Modifier.alpha(0.95f) else Modifier)
    ) {
        DashboardCardBody(card = card, view = view, callbacks = callbacks)
        if (editing && card.deletable) {
            // FlClash puts the remove badge on the card's top-start corner and blocks the rest.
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

@Composable
private fun AddCardSheet(
    placed: Set<DashboardCard>,
    onAdd: (DashboardCard) -> Unit,
) {
    val available = DashboardCard.entries.filterNot { it in placed }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
    ) {
        Text(
            text = stringResource(R.string.dashboard_add_widget),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        if (available.isEmpty()) {
            Text(
                text = stringResource(R.string.dashboard_add_widget_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            available.forEach { card ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAdd(card) }
                        .padding(vertical = 12.dp),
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
            }
        }
    }
}

/** Quiet period before a rearranged card list is written to the settings store. */
private const val LAYOUT_SAVE_DEBOUNCE_MS = 400L
