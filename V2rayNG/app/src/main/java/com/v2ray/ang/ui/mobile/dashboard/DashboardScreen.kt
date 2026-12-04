package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.compose.reorderableDragHandle
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/**
 * Home dashboard, arranged the way Bettbox arranges its dashboard: a two-column grid of widgets
 * whose footprints cycle through small / wide / tall / large, with an edit mode that lets the user
 * add, remove and drag tiles and remembers the result.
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
    var tiles by remember { mutableStateOf(DashboardLayoutStore.load()) }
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
    )

    val persist: (List<DashboardTile>) -> Unit = { updated -> tiles = updated }

    // A drag emits a new list on every frame; only the settled layout reaches the settings store.
    LaunchedEffect(tiles) {
        delay(LAYOUT_SAVE_DEBOUNCE_MS)
        DashboardLayoutStore.save(tiles)
    }

    val gridState = rememberLazyGridState()
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        val list = tiles.toMutableList()
        val moved = list.removeAt(from.index)
        list.add(to.index.coerceIn(0, list.size), moved)
        persist(list)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.menu_home)) },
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
                            text = stringResource(
                                if (editing) R.string.acc_save else R.string.action_edit
                            )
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
        BoxWithUnitHeight(
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { unitHeightDp ->
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(DashboardMetrics.COLUMNS),
                contentPadding = PaddingValues(
                    start = DashboardMetrics.PAGE_PADDING_DP.dp,
                    end = DashboardMetrics.PAGE_PADDING_DP.dp,
                    top = 4.dp,
                    bottom = 16.dp + contentPaddingBottom
                ),
                horizontalArrangement = Arrangement.spacedBy(DashboardMetrics.SPACING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(DashboardMetrics.SPACING_DP.dp)
            ) {
                items(
                    items = tiles,
                    key = { it.widget.key },
                    // A tile that spans two columns is a property of the grid cell, not of the
                    // reorderable item inside it, so the span is declared here.
                    span = { tile -> GridItemSpan(tile.size.cross) }
                ) { tile ->
                    ReorderableItem(
                        state = reorderState,
                        key = tile.widget.key,
                    ) { isDragging ->
                        DashboardTileHolder(
                            tile = tile,
                            dragging = isDragging,
                            editing = editing,
                            unitHeightDp = unitHeightDp,
                            view = view,
                            callbacks = callbacks,
                            onResize = {
                                persist(
                                    tiles.map {
                                        if (it.widget == tile.widget) {
                                            it.copy(size = tile.widget.nextSize(it.size))
                                        } else {
                                            it
                                        }
                                    }
                                )
                            },
                            onRemove = {
                                persist(tiles.filterNot { it.widget == tile.widget })
                            },
                            dragHandle = reorderableDragHandle(),
                        )
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }, sheetState = sheetState) {
            AddWidgetSheet(
                placed = tiles.map { it.widget }.toSet(),
                onAdd = { widget ->
                    persist(tiles + DashboardTile(widget, widget.nativeSize))
                    showAddSheet = false
                }
            )
        }
    }
}

/**
 * Measures the viewport so the unit row height can honour Bettbox's rule: five rows have to fit the
 * screen without scrolling.
 */
@Composable
private fun BoxWithUnitHeight(
    modifier: Modifier = Modifier,
    content: @Composable (Float) -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    Box(modifier = modifier.onSizeChanged { size = it }) {
        val widthDp = with(density) { size.width.toDp().value }
        val heightDp = with(density) { size.height.toDp().value }
        content(DashboardMetrics.unitHeightDp(widthDp, heightDp))
    }
}

/** One tile plus its edit-mode chrome: remove badge, size arrow and the drag handle. */
@Composable
private fun DashboardTileHolder(
    tile: DashboardTile,
    dragging: Boolean,
    editing: Boolean,
    unitHeightDp: Float,
    view: DashboardViewState,
    callbacks: DashboardCallbacks,
    onResize: () -> Unit,
    onRemove: () -> Unit,
    dragHandle: Modifier,
) {
    val height = DashboardMetrics.tileHeightDp(tile.size, unitHeightDp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height.dp)
            .then(if (editing) dragHandle else Modifier)
            .then(if (dragging) Modifier.alpha(0.95f) else Modifier)
            .clickable(
                enabled = editing,
                onClickLabel = stringResource(R.string.dashboard_resize_widget),
                role = Role.Button,
                onClick = onResize
            )
    ) {
        DashboardTileBody(
            widget = tile.widget,
            size = tile.size,
            view = view,
            callbacks = if (editing) callbacks.copy(interactive = false) else callbacks,
        )
        if (editing) {
            // Bettbox puts the remove badge top-start and a non-interactive resize hint top-end.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_24dp),
                    contentDescription = stringResource(R.string.dashboard_remove_widget),
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(14.dp)
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(16.dp)
            )
        }
    }
}

@Composable
private fun AddWidgetSheet(
    placed: Set<DashboardWidget>,
    onAdd: (DashboardWidget) -> Unit,
) {
    val available = DashboardWidget.entries.filterNot { it in placed }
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
            available.forEach { widget ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAdd(widget) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = stringResource(widget.titleRes),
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

/** Quiet period before a rearranged layout is written to the settings store. */
private const val LAYOUT_SAVE_DEBOUNCE_MS = 400L
