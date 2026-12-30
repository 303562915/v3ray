package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.PolicyNodeCandidate
import com.v2ray.ang.dto.bestPolicyNodeGuid
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.compose.FlagIcon
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.ui.mobile.main.MainUiState
import com.v2ray.ang.ui.mobile.main.TestMode
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Picks the best measured visible member of one policy group page, using the picker's rule. */
internal fun bestServerRowGuid(rows: List<ServerRowUiModel>): String? =
    bestPolicyNodeGuid(
        rows.asSequence().map {
            PolicyNodeCandidate(
                guid = it.guid,
                purity = it.probe?.purity,
                realDelayMillis = it.testDelayMillis,
                downMbps = it.probe?.downMbps ?: 0.0,
                favorite = it.isFavorite,
            )
        }
    )

/** Displays policy groups and their visible member rows in the configured node layout. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AllGroupsNodeList(
    policyGroups: List<MainViewModel.PolicyGroupNodeCard>,
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    cardDensity: String,
    displayMode: String,
    stickyHeader: Boolean,
    hiddenServerGuids: Set<String>,
    showHiddenServers: Boolean,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
    onLocateHandled: () -> Unit,
    onMoreGroup: ((String) -> Unit)? = null,
    contentPadding: PaddingValues,
    showTcpButton: Boolean = MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_TCP, true).value,
    showRealButton: Boolean = MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_REAL, true).value,
    showProbeButton: Boolean = MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_PROBE, true).value,
    showPurity: Boolean = MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_SHOW_PURITY, true).value,
    showAddress: Boolean = MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_SHOW_ADDRESS, true).value,
    showType: Boolean = MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_SHOW_TYPE, true).value
) {
    val actions = remember(onSelectServer, onEditServer, onShareServer, onMoreServer, onRemoveServer) {
        ServerRowActions(onSelectServer, onEditServer, onShareServer, onMoreServer, onRemoveServer)
    }
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val savedCollapsed by mainViewModel.collapsedGroupIds.collectAsStateWithLifecycle()
    val searching = uiState.searchQuery.isNotBlank()
    val collapsedGroupIds = searchCollapsedGroups(savedCollapsed, searching)
    val listState = rememberLazyListState()
    val gridState = rememberLazyStaggeredGridState()
    val isWaterfall = displayMode == AppConfig.NODES_DISPLAY_WATERFALL
    val policyRows = remember(policyGroups, hiddenServerGuids, showHiddenServers) {
        policyGroups.map { card ->
            card to filterNodeRows(card.rows, hiddenServerGuids, showHiddenServers)
        }
    }
    val bestByGroup = remember(policyRows) {
        policyRows.associate { (card, rows) -> card.guid to bestServerRowGuid(rows) }
    }
    val header: @Composable (MainViewModel.PolicyGroupNodeCard, List<ServerRowUiModel>, Boolean) -> Unit =
        { card, rows, collapsed ->
            PolicyGroupHeader(
                card = card,
                rows = rows,
                selectedGuid = selectedGuid,
                collapsed = collapsed,
                uiState = uiState,
                showTcpButton = showTcpButton,
                showRealButton = showRealButton,
                showProbeButton = showProbeButton,
                onSelectGroup = { actions.select(card.guid) },
                showFold = !searching,
                onToggle = { mainViewModel.setGroupCollapsed(card.guid, !collapsed) },
                onMore = onMoreGroup?.let { open -> { open(card.guid) } },
                onTest = { mode -> mainViewModel.testPolicyGroup(card.guid, mode) },
                onCancelTest = { mainViewModel.onAction(MainAction.CancelTesting) }
            )
        }

    val hasPolicyGroups = policyGroups.isNotEmpty()
    LaunchedEffect(hasPolicyGroups) {
        if (hasPolicyGroups) mainViewModel.applyDefaultGroupCollapse()
    }

    LaunchedEffect(locateTarget, policyRows, collapsedGroupIds, displayMode) {
        val target = locateTarget ?: return@LaunchedEffect
        val targetGroupIndex = policyRows.indexOfFirst { (card, _) ->
            card.guid == target.groupId || card.guid == target.serverGuid
        }.takeIf { it >= 0 } ?: policyRows.indexOfFirst { (_, rows) ->
            rows.any { it.guid == target.serverGuid }
        }
        if (targetGroupIndex < 0) return@LaunchedEffect

        var headerIndex = 0
        for (index in 0 until targetGroupIndex) {
            val (card, rows) = policyRows[index]
            headerIndex += 1
            if (card.guid !in collapsedGroupIds) {
                headerIndex += when (displayMode) {
                    AppConfig.NODES_DISPLAY_TABLE -> 1 + rows.size
                    AppConfig.NODES_DISPLAY_LIST, AppConfig.NODES_DISPLAY_WATERFALL -> rows.size
                    else -> (rows.size + NODE_GRID_COLUMNS - 1) / NODE_GRID_COLUMNS
                }
            }
        }
        val (card, rows) = policyRows[targetGroupIndex]
        if (card.guid in collapsedGroupIds) {
            mainViewModel.setGroupCollapsed(card.guid, false)
            return@LaunchedEffect
        }
        val rowIndex = rows.indexOfFirst { it.guid == target.serverGuid }
        val itemIndex = when {
            rowIndex < 0 -> headerIndex
            displayMode == AppConfig.NODES_DISPLAY_TABLE -> headerIndex + 2 + rowIndex
            displayMode == AppConfig.NODES_DISPLAY_LIST || isWaterfall -> headerIndex + 1 + rowIndex
            else -> headerIndex + 1 + rowIndex / NODE_GRID_COLUMNS
        }
        if (isWaterfall) {
            gridState.animateScrollToItem(itemIndex)
        } else {
            val offset = if (stickyHeader && rowIndex >= 0) -listState.layoutInfo.viewportSize.height / 3 else 0
            listState.animateScrollToItem(itemIndex, offset)
        }
        onLocateHandled()
    }

    if (isWaterfall) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(NODE_GRID_COLUMNS),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding
        ) {
            policyRows.forEach { (card, rows) ->
                val collapsed = card.guid in collapsedGroupIds
                item(key = GROUP_HEADER_ITEM_KEY_PREFIX + card.guid, span = StaggeredGridItemSpan.FullLine) {
                    header(card, rows, collapsed)
                }
                if (!collapsed) {
                    items(items = rows, key = { "${card.guid}:${it.guid}" }) { row ->
                        ServerListItem(
                            row = row,
                            isSelected = row.guid == selectedGuid,
                            best = row.guid == bestByGroup[card.guid],
                            compact = true,
                            actions = actions,
                            density = cardDensity,
                            onLongClick = { onMoreServer(row.guid, row.profile) },
                            actionsInFooter = true,
                            testing = row.guid == uiState.testingGuid,
                            testingMbps = if (row.guid == uiState.testingGuid) uiState.testingMbps else 0.0,
                            testingSamples = if (row.guid == uiState.testingGuid) uiState.testingSamples else emptyList(),
                            showPurity = showPurity,
                            showAddress = showAddress,
                            showType = showType
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .topEdgeFade(state = listState, enabled = !stickyHeader)
            .verticalScrollbar(listState),
        contentPadding = contentPadding
    ) {
        policyRows.forEach { (card, rows) ->
            val collapsed = card.guid in collapsedGroupIds
            val headerKey = GROUP_HEADER_ITEM_KEY_PREFIX + card.guid
            if (stickyHeader) {
                stickyHeader(key = headerKey) { header(card, rows, collapsed) }
            } else {
                item(key = headerKey) { header(card, rows, collapsed) }
            }
            if (!collapsed) {
                nodeItems(
                    keyPrefix = card.guid,
                    rows = rows,
                    displayMode = displayMode,
                    selectedGuid = selectedGuid,
                    bestGuid = bestByGroup[card.guid],
                    actions = actions,
                    cardDensity = cardDensity,
                    onMoreServer = onMoreServer,
                    testingGuid = uiState.testingGuid,
                    testingMbps = uiState.testingMbps,
                    testingSamples = uiState.testingSamples,
                    showPurity = showPurity,
                    showAddress = showAddress,
                    showType = showType,
                )
            }
        }
    }
}

/**
 * The "tabs" display mode for policy groups: a horizontal bar of one pill per strategy on top, and
 * a pager that shows one strategy's members per page. It restores the old horizontal tab layout the
 * node page used for subscription buckets, now over strategy cards — the top bar is the same shape,
 * but each tab is a strategy and each page is that strategy's member grid.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PolicyTabsLayout(
    policyGroups: List<MainViewModel.PolicyGroupNodeCard>,
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    cardDensity: String,
    hiddenServerGuids: Set<String>,
    showHiddenServers: Boolean,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
    onMoreGroup: ((String) -> Unit)?,
    contentPadding: PaddingValues,
    showTcpButton: Boolean,
    showRealButton: Boolean,
    showProbeButton: Boolean,
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(onSelectServer, onEditServer, onShareServer, onMoreServer, onRemoveServer) {
        ServerRowActions(onSelectServer, onEditServer, onShareServer, onMoreServer, onRemoveServer)
    }
    val rowsByGroup = remember(policyGroups, hiddenServerGuids, showHiddenServers) {
        policyGroups.map { card ->
            card to filterNodeRows(card.rows, hiddenServerGuids, showHiddenServers)
        }
    }
    if (policyGroups.isEmpty()) return
    val initialPage = policyGroups.indexOfFirst { it.guid == selectedGuid }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { policyGroups.size })
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        PolicyGroupTabBar(
            groups = policyGroups,
            selectedIndex = pagerState.currentPage,
            onTabClick = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
        )
        HorizontalPager(
            state = pagerState,
            key = { policyGroups[it].guid },
            modifier = Modifier.weight(1f),
        ) { page ->
            val (card, rows) = rowsByGroup[page]
            PolicyGroupPage(
                card = card,
                rows = rows,
                selectedGuid = selectedGuid,
                cardDensity = cardDensity,
                actions = actions,
                onMoreServer = onMoreServer,
                onMoreGroup = onMoreGroup,
                uiState = uiState,
                showTcpButton = showTcpButton,
                showRealButton = showRealButton,
                showProbeButton = showProbeButton,
                showPurity = showPurity,
                showAddress = showAddress,
                showType = showType,
                mainViewModel = mainViewModel,
                contentPadding = contentPadding,
            )
        }
    }
}

/** One strategy's page in the tab layout: its header, then its members as the two-column grid. */
@Composable
private fun PolicyGroupPage(
    card: MainViewModel.PolicyGroupNodeCard,
    rows: List<ServerRowUiModel>,
    selectedGuid: String?,
    cardDensity: String,
    actions: ServerRowActions,
    onMoreServer: (String, ProfileItem) -> Unit,
    onMoreGroup: ((String) -> Unit)?,
    uiState: MainUiState,
    showTcpButton: Boolean,
    showRealButton: Boolean,
    showProbeButton: Boolean,
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true,
    mainViewModel: MainViewModel,
    contentPadding: PaddingValues,
) {
    val bestGuid = remember(rows) { bestServerRowGuid(rows) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = GROUP_HEADER_ITEM_KEY_PREFIX + card.guid) {
            PolicyGroupHeader(
                card = card,
                rows = rows,
                selectedGuid = selectedGuid,
                collapsed = false,
                uiState = uiState,
                showTcpButton = showTcpButton,
                showRealButton = showRealButton,
                showProbeButton = showProbeButton,
                onSelectGroup = { actions.select(card.guid) },
                onToggle = {},
                onMore = onMoreGroup?.let { open -> { open(card.guid) } },
                onTest = { mode -> mainViewModel.testPolicyGroup(card.guid, mode) },
                onCancelTest = { mainViewModel.onAction(MainAction.CancelTesting) },
                showFold = false,
            )
        }
        nodeItems(
            keyPrefix = card.guid,
            rows = rows,
            displayMode = AppConfig.NODES_DISPLAY_GRID,
            selectedGuid = selectedGuid,
            bestGuid = bestGuid,
            actions = actions,
            cardDensity = cardDensity,
            onMoreServer = onMoreServer,
            testingGuid = uiState.testingGuid,
            testingMbps = uiState.testingMbps,
            testingSamples = uiState.testingSamples,
            showPurity = showPurity,
            showAddress = showAddress,
            showType = showType,
        )
    }
}

/** A horizontal row of strategy pills, one per policy group; the selected pill carries the tint. */
@Composable
private fun PolicyGroupTabBar(
    groups: List<MainViewModel.PolicyGroupNodeCard>,
    selectedIndex: Int,
    onTabClick: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        groups.forEachIndexed { index, card ->
            val selected = index == selectedIndex
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) colors.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .border(
                        width = 0.5.dp,
                        color = if (selected) colors.primary.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.3f),
                        shape = CircleShape,
                    )
                    .selectable(selected = selected, role = Role.Tab) { onTabClick(index) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (card.entry.countryCode != null) {
                    FlagIcon(
                        code = card.entry.countryCode,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = card.remarks,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) colors.primary else colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.entry.nodeCount > 0) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = card.entry.nodeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.primary.copy(alpha = 0.7f) else colors.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

/**
 * One row of the node grid: up to [NODE_GRID_COLUMNS] cards side by side, and a spacer keeping the
 * odd last card at half width. The row itself takes the height of its taller card.
 */
@Composable
private fun NodeCardRow(
    row: List<ServerRowUiModel>,
    selectedGuid: String?,
    bestGuid: String? = null,
    actions: ServerRowActions,
    cardDensity: String,
    onMoreServer: (String, ProfileItem) -> Unit,
    testingGuid: String? = null,
    testingMbps: Double = 0.0,
    testingSamples: List<Double> = emptyList(),
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        row.forEach { item ->
            ServerListItem(
                row = item,
                isSelected = item.guid == selectedGuid,
                best = item.guid == bestGuid,
                compact = true,
                actions = actions,
                density = cardDensity,
                onLongClick = { onMoreServer(item.guid, item.profile) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                actionsInFooter = true,
                testing = item.guid == testingGuid,
                testingMbps = if (item.guid == testingGuid) testingMbps else 0.0,
                testingSamples = if (item.guid == testingGuid) testingSamples else emptyList(),
                showPurity = showPurity,
                showAddress = showAddress,
                showType = showType,
            )
        }
        if (row.size < NODE_GRID_COLUMNS) {
            Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * Renders one group's node rows into a [LazyListScope], either as a single full-width column
 * ([AppConfig.NODES_DISPLAY_LIST]), as the two-column card grid (any other card mode), or as the
 * three-column table ([AppConfig.NODES_DISPLAY_TABLE]) that keeps only the numbers that can be
 * compared across nodes.
 */
private fun LazyListScope.nodeItems(
    keyPrefix: String,
    rows: List<ServerRowUiModel>,
    displayMode: String,
    selectedGuid: String?,
    bestGuid: String? = null,
    actions: ServerRowActions,
    cardDensity: String,
    onMoreServer: (String, ProfileItem) -> Unit,
    testingGuid: String? = null,
    testingMbps: Double = 0.0,
    testingSamples: List<Double> = emptyList(),
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true
) {
    if (displayMode == AppConfig.NODES_DISPLAY_TABLE) {
        // The column header repeats per group: a long page keeps the columns readable without
        // scrolling back to the first table, and a group with no rows still says what it lacks.
        item(key = "$keyPrefix:table-header") { NodeTableHeader(showPurity = showPurity) }
        itemsIndexed(items = rows, key = { _, row -> "$keyPrefix:table:${row.guid}" }) { index, row ->
            NodeEntrance(row.guid, index) {
                NodeTableRow(
                    row = row,
                    isSelected = row.guid == selectedGuid,
                    best = row.guid == bestGuid,
                    actions = actions,
                    onMoreServer = onMoreServer,
                    testing = row.guid == testingGuid,
                    testingMbps = if (row.guid == testingGuid) testingMbps else 0.0,
                    testingSamples = if (row.guid == testingGuid) testingSamples else emptyList(),
                    showPurity = showPurity
                )
            }
        }
        return
    }
    if (displayMode == AppConfig.NODES_DISPLAY_LIST) {
        itemsIndexed(items = rows, key = { _, row -> "$keyPrefix:${row.guid}" }) { index, row ->
            NodeEntrance(row.guid, index) {
                ServerListItem(
                    row = row,
                    isSelected = row.guid == selectedGuid,
                    best = row.guid == bestGuid,
                    compact = false,
                    actions = actions,
                    density = cardDensity,
                    onLongClick = { onMoreServer(row.guid, row.profile) },
                    testing = row.guid == testingGuid,
                    testingMbps = if (row.guid == testingGuid) testingMbps else 0.0,
                    testingSamples = if (row.guid == testingGuid) testingSamples else emptyList(),
                    showPurity = showPurity,
                    showAddress = showAddress,
                    showType = showType,
                )
            }
        }
    } else {
        val rowPairs = rows.chunked(NODE_GRID_COLUMNS)
        itemsIndexed(items = rowPairs, key = { _, pair -> "$keyPrefix:${pair.first().guid}" }) { index, pair ->
            NodeEntrance(pair.first().guid, index) {
                NodeCardRow(
                    row = pair,
                    selectedGuid = selectedGuid,
                    bestGuid = bestGuid,
                    actions = actions,
                    cardDensity = cardDensity,
                    onMoreServer = onMoreServer,
                    testingGuid = testingGuid,
                    testingMbps = testingMbps,
                    testingSamples = testingSamples,
                    showPurity = showPurity,
                    showAddress = showAddress,
                    showType = showType,
                )
            }
        }
    }
}

/** One list item rises and fades in when it first appears, without blocking touch input. */
@Composable
private fun NodeEntrance(key: String, index: Int, content: @Composable () -> Unit) {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        delay(index.coerceAtMost(6) * 35L)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 300,
                easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
            )
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress.value
                translationY = (1f - progress.value) * 18.dp.toPx()
            }
    ) {
        content()
    }
}

/**
 * The table layout: one compact table per group, three columns and nothing else — the node's name,
 * its delay and its measured speed. Tapping a row selects the node and a long press opens its menu,
 * the same two gestures a card carries; the table deliberately keeps no other decoration, because
 * the point of this layout is that the numbers line up column by column.
 *
 * While this node is being probed the row keeps the same columns and adds the card's live feedback
 * inside them: the running wave sits at the end of the name cell, the speed cell carries the sample
 * just read, and the row is tinted — a table that reflowed mid-test would defeat its own purpose.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeTableRow(
    row: ServerRowUiModel,
    isSelected: Boolean,
    best: Boolean = false,
    actions: ServerRowActions,
    onMoreServer: (String, ProfileItem) -> Unit,
    testing: Boolean,
    testingMbps: Double,
    testingSamples: List<Double> = emptyList(),
    showPurity: Boolean = true
) {
    // The real-connection figure wins; a TCPing value only fills the cell while nothing better
    // exists, the same rule the cards follow.
    val tcpOnly = row.testDelayMillis == 0L && row.tcpDelayMillis != 0L
    val displayedDelay = when {
        row.testDelayMillis != 0L -> row.testDelayMillis
        row.tcpDelayMillis != 0L -> row.tcpDelayMillis
        else -> 0L
    }
    val delayText = if (displayedDelay == 0L) {
        TABLE_EMPTY_CELL
    } else {
        stringResource(R.string.server_test_delay_value, displayedDelay)
    }
    val delayColor = when {
        row.testDelayMillis < 0L -> colorPingRed
        tcpOnly || displayedDelay == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> colorPing
    }
    val probe = row.probe
    // A running probe replaces the stored figure in the same cell, so a node never shows two
    // speeds at once.
    val speedMbps = if (testing && testingMbps > 0.0) testingMbps else probe?.downMbps ?: 0.0
    val speedText = when {
        speedMbps > 0.0 -> stringResource(R.string.server_probe_speed_value, speedMbps / 8.0)
        probe != null -> stringResource(R.string.server_probe_speed_unknown)
        else -> TABLE_EMPTY_CELL
    }
    val speedColor = if (speedMbps > 0.0) {
        colorPing
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    // Purity describes the last probe, so the cell stays empty until one produced a score; the
    // thresholds are the chip's own, so both layouts agree on what counts as clean.
    val purity = probe?.purity
    val purityText = if (purity != null) {
        stringResource(R.string.node_probe_purity, purity)
    } else {
        TABLE_EMPTY_CELL
    }
    val purityColor = when {
        purity == null -> MaterialTheme.colorScheme.onSurfaceVariant
        purity >= PURITY_GOOD -> colorPing
        purity >= PURITY_FAIR -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val nameColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        best -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val selectedRowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    // The probed row carries its own faint tint, so a long table shows which row the batch is on
    // even when the live figure is too small to read at a glance.
    val testingRowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
    val rowColor = when {
        isSelected -> selectedRowColor
        testing -> testingRowColor
        best -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    val bestBarColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
    val bestLabel = if (best) stringResource(R.string.policy_group_best_node_badge) else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowColor)
            .semantics {
                selected = isSelected
                if (bestLabel != null && !isSelected) {
                    stateDescription = bestLabel
                }
            }
            .combinedClickable(
                onClick = { actions.select(row.guid) },
                onLongClickLabel = stringResource(R.string.acc_more),
                onLongClick = { onMoreServer(row.guid, row.profile) }
            )
            .drawBehind {
                if (best) {
                    drawRect(
                        color = bestBarColor,
                        topLeft = Offset.Zero,
                        size = Size(3.dp.toPx(), size.height),
                    )
                }
                val stroke = 1.dp.toPx()
                val y = size.height - stroke / 2f
                drawLine(dividerColor, Offset(0f, y), Offset(size.width, y), stroke)
            }
            .padding(horizontal = TABLE_EDGE_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (row.isFavorite) {
                Icon(
                    painter = painterResource(R.drawable.ic_star_24dp),
                    contentDescription = stringResource(R.string.nodes_favorites),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = row.remarks,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // The running wave lives inside the name cell: the two measured columns keep their
            // fixed width, so the table stays aligned while samples stream in.
            if (testing && testingSamples.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                ProbeSpark(
                    samples = testingSamples,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .width(TABLE_SPARK_WIDTH)
                        .height(TABLE_SPARK_HEIGHT)
                )
            }
        }
        Text(
            text = delayText,
            modifier = Modifier.width(TABLE_DELAY_WIDTH),
            style = MaterialTheme.typography.labelMedium,
            color = delayColor,
            maxLines = 1,
            textAlign = TextAlign.End
        )
        Text(
            text = speedText,
            modifier = Modifier.width(TABLE_SPEED_WIDTH),
            style = MaterialTheme.typography.labelMedium,
            color = speedColor,
            maxLines = 1,
            textAlign = TextAlign.End
        )
        if (showPurity) {
            Text(
                text = purityText,
                modifier = Modifier.width(TABLE_PURITY_WIDTH),
                style = MaterialTheme.typography.labelMedium,
                color = purityColor,
                maxLines = 1,
                textAlign = TextAlign.End
            )
        }
    }
}

/**
 * The header row of one group's table: the columns the layout keeps, named once per group so a long
 * page stays readable without scrolling back to the first table. The purity column follows the node
 * page's switch, so hiding it there also hides it here instead of leaving an empty column.
 */
@Composable
private fun NodeTableHeader(showPurity: Boolean = true) {
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(
                start = TABLE_EDGE_PADDING,
                end = TABLE_EDGE_PADDING,
                top = 6.dp,
                bottom = 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NodeTableColumnLabel(
            text = stringResource(R.string.nodes_table_name),
            modifier = Modifier.weight(1f),
            color = labelColor
        )
        NodeTableColumnLabel(
            text = stringResource(R.string.nodes_table_delay),
            modifier = Modifier.width(TABLE_DELAY_WIDTH),
            color = labelColor
        )
        NodeTableColumnLabel(
            text = stringResource(R.string.nodes_table_speed),
            modifier = Modifier.width(TABLE_SPEED_WIDTH),
            color = labelColor
        )
        if (showPurity) {
            NodeTableColumnLabel(
                text = stringResource(R.string.nodes_table_purity),
                modifier = Modifier.width(TABLE_PURITY_WIDTH),
                color = labelColor
            )
        }
    }
}

/** One column title of the table header; the measured columns end-align with their cells. */
@Composable
private fun NodeTableColumnLabel(
    text: String,
    modifier: Modifier,
    color: Color,
    textAlign: TextAlign = TextAlign.End
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign
    )
}

/**
 * Column geometry of the table layout. Shared with the home page's policy sheet, so a member listed
 * there lines up with the same columns the node page draws.
 */
internal val TABLE_DELAY_WIDTH = 76.dp

/** Width of the speed column of the table layout. */
internal val TABLE_SPEED_WIDTH = 92.dp

/** Width of the purity column; wide enough for the "纯 88" chip text at the label scale. */
internal val TABLE_PURITY_WIDTH = 64.dp

/** Size of the live probe wave drawn at the end of a table row's name cell. */
private val TABLE_SPARK_WIDTH = 40.dp
private val TABLE_SPARK_HEIGHT = 16.dp

/** Side padding of a table row; the header uses the same value so its titles sit over the cells. */
internal val TABLE_EDGE_PADDING = 16.dp

/** Placeholder of a table cell whose measurement does not exist yet. */
private const val TABLE_EMPTY_CELL = "—"

/** Cards per row of the group grid: two, so a card stays wide enough for a two-line remark. */
internal const val NODE_GRID_COLUMNS = 2

/** Prefix of the group header item key; a server row key is "group:guid", so the two never collide. */
private const val GROUP_HEADER_ITEM_KEY_PREFIX = "group-header-"

/** Height of the fade the flat list draws over its own top edge. */
private val EDGE_FADE_HEIGHT = 24.dp

/**
 * Fades the top edge while the list can still scroll up. The reference client does the same and
 * only when the header is not pinned: a pinned header already covers that seam, so adding a fade
 * there would just dim the header.
 */
@Composable
private fun Modifier.topEdgeFade(state: LazyListState, enabled: Boolean): Modifier {
    if (!enabled) return this
    val background = MaterialTheme.colorScheme.surface
    val fadeHeight = with(LocalDensity.current) { EDGE_FADE_HEIGHT.toPx() }
    return this.drawWithContent {
        drawContent()
        if (state.canScrollBackward) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(background, background.copy(alpha = 0f)),
                    startY = 0f,
                    endY = fadeHeight,
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, fadeHeight),
            )
        }
    }
}

/** The opaque background keeps rows from showing through the pinned header's rounded corners. */
@Composable
private fun PolicyGroupHeader(
    card: MainViewModel.PolicyGroupNodeCard,
    rows: List<ServerRowUiModel>,
    selectedGuid: String?,
    collapsed: Boolean,
    uiState: MainUiState,
    showTcpButton: Boolean,
    showRealButton: Boolean,
    showProbeButton: Boolean,
    onSelectGroup: () -> Unit,
    onToggle: () -> Unit,
    onMore: (() -> Unit)?,
    onTest: (TestMode) -> Unit,
    onCancelTest: () -> Unit,
    showFold: Boolean = true
) {
    val bestGuid = bestServerRowGuid(rows)
    val bestRow = rows.firstOrNull { it.guid == bestGuid }
    val delayLabel = bestRow?.let {
        stringResource(
            R.string.policy_group_best_member,
            it.remarks,
            it.testDelayMillis
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        GroupHeaderCard(
            title = card.remarks,
            countryCode = card.entry.countryCode,
            nodeCount = rows.size,
            onTcpTest = if (card.canTest && showTcpButton) ({ onTest(TestMode.TCP) }) else null,
            onRealPingTest = if (card.canTest && showRealButton) ({ onTest(TestMode.REAL_PING) }) else null,
            onProbeTest = if (card.canTest && showProbeButton) ({ onTest(TestMode.PROBE) }) else null,
            onCancelTest = onCancelTest.takeIf { uiState.isTesting },
            collapsed = collapsed,
            onToggle = if (showFold) onToggle else null,
            selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks,
            isCurrent = card.guid == selectedGuid,
            onSelectGroup = onSelectGroup,
            detail = delayLabel,
            onMore = onMore,
            testProgress = (uiState.status as? MainStatus.TestProgress)?.progress
        )
    }
}
