package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.BalancerStrategyType
import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.ui.mobile.main.TestMode
import com.v2ray.ang.vm.MainViewModel

/**
 * Bettbox's default proxies layout: every group is a card of its own, laid out one after another,
 * and its proxies are the two-column grid of cards underneath once the group is open.
 *
 * The group tab bar remains the alternative layout; this one is what a user picks when they want
 * to compare servers across groups without switching tabs. The group card doubles as the fold
 * control for the cards below it, and can be pinned while they scroll.
 *
 * @param cardDensity one of the [com.v2ray.ang.AppConfig.NODES_DENSITY_*] values; it only changes
 * the card's vertical rhythm, never the type scale.
 * @param stickyHeader pins the current group card at the top while its cards scroll under it.
 * @param hiddenServerGuids servers the user hid from the page; they stay stored and connectable.
 * @param showHiddenServers brings the hidden servers back without unhiding them.
 * @param onHideServer hides one server. The row menu that offers it is the next step: hiding exists
 * in the settings and is persisted, but no row action calls it yet, so it is wired here already.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AllGroupsNodeList(
    groups: List<GroupMapItem>,
    /**
     * The region cards, drawn with the same card as a group: the reference client has no region
     * strip, a region is just a group whose name carries a flag. A region is a card of its own here
     * because the policies behind it are generated on demand rather than stored as a group.
     */
    presetGroups: List<CountryPresetUi>,
    /**
     * The policy groups as cards of their own, drawn after the subscription cards: a strategy group
     * is not an entry of a subscription card, so it gets the same card and the same grid as a group
     * and is listed whether or not its bucket has a subscription card behind it.
     */
    policyGroups: List<MainViewModel.PolicyGroupNodeCard>,
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    hiddenGroupIds: Set<String>,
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
    onHideServer: (String) -> Unit,
    onApplyPreset: (CountryPreset, String) -> Unit,
    onLocateHandled: () -> Unit,
    /** Opens the overflow menu of a policy-group card; null leaves the cards without one. */
    onMoreGroup: ((String) -> Unit)? = null,
    contentPadding: PaddingValues
) {
    val visibleGroups = remember(groups, hiddenGroupIds) {
        groups.filter { it.id !in hiddenGroupIds }
    }
    val actions = remember(
        onSelectServer,
        onEditServer,
        onShareServer,
        onMoreServer,
        onRemoveServer,
    ) {
        ServerRowActions(
            select = onSelectServer,
            edit = onEditServer,
            share = onShareServer,
            more = onMoreServer,
            remove = onRemoveServer,
        )
    }
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    // Which of the three measurement buttons a group header shows; see the node page settings.
    val showTcpButton by MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_TCP, false)
    val showRealButton by MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_REAL, true)
    val showProbeButton by MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_PROBE, true)
    // The batch reports "i / n" as it lands; the header shows it, so a long probe run is not a
    // silent "testing…" with no sign of how far it got.
    val testProgress = (uiState.status as? MainStatus.TestProgress)?.progress
    // Fold state lives in the view model: the settings panel can fold or unfold everything, and a
    // fold has to survive leaving the tab.
    val collapsedGroupIds by mainViewModel.collapsedGroupIds.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // One state per visible group, collected here because the header and its rows are separate
    // list items and must agree on the same snapshot.
    val groupStates = ArrayList<Pair<GroupMapItem, ServerGroupUiState>>(visibleGroups.size)
    for (group in visibleGroups) {
        key(group.id) {
            val flow = remember(group.id) { mainViewModel.serverGroupState(group.id) }
            val state by flow.collectAsStateWithLifecycle()
            groupStates.add(group to state)
        }
    }

    // The rows each group actually renders: the hidden ones are filtered out before anything counts
    // them, so the header's pill always matches what is on screen. A policy group has its own card
    // further down, so its row is dropped here instead of being listed twice.
    val groupRows = visibleGroups.map { group ->
        val state = groupStates.firstOrNull { it.first.id == group.id }?.second
            ?: ServerGroupUiState()
        group to filterNodeRows(state.rows, hiddenServerGuids, showHiddenServers)
            .filter { it.profile.configType != EConfigType.POLICYGROUP }
    }

    // Region cards are a filter over the rows the groups already loaded, so a card costs no second
    // copy of the list and fetches nothing of its own.
    val regionCards = remember(presetGroups, groupRows) {
        val allRows = groupRows.flatMap { it.second }.distinctBy { it.guid }
        presetGroups.map { ui -> ui to allRows.filter { ui.preset.matches(it.remarks) } }
    }
    // A region card has no profile behind it until it is applied, so its fold lives in memory and
    // starts folded, exactly like the group cards.
    val foldedRegions = remember { mutableStateMapOf<String, Boolean>() }
    val regionItemCount = regionCards.sumOf { (ui, nodes) ->
        if (foldedRegions[ui.preset.name] != false) 1 else 1 + nodes.chunked(NODE_GRID_COLUMNS).size
    }

    // The rows of each policy card, resolved once here: the locate effect and the list both read the
    // same snapshot, so a jump can never land on a card the list draws differently.
    val policyRows = policyGroups.map { card ->
        card to filterNodeRows(card.rows, hiddenServerGuids, showHiddenServers)
    }

    // The first visit opens the page with every group folded, the way the reference client shows
    // its proxy list; from then on the stored fold set is the user's own and is left alone.
    LaunchedEffect(visibleGroups) {
        if (visibleGroups.isNotEmpty()) mainViewModel.applyDefaultGroupCollapse()
    }

    LaunchedEffect(locateTarget, policyRows, groupRows, regionItemCount) {
        val target = locateTarget ?: return@LaunchedEffect
        var index = regionItemCount
        // Policy cards come first, so a strategy the page just created is found before the node
        // cards and its GUID is the card key.
        for ((card, rows) in policyRows) {
            val collapsed = card.guid in collapsedGroupIds
            if (card.guid == target.groupId) {
                if (collapsed) mainViewModel.setGroupCollapsed(card.guid, false)
                val rowIndex = rows.indexOfFirst { it.guid == target.serverGuid }
                listState.animateScrollToItem(
                    if (rowIndex >= 0) index + 1 + rowIndex / NODE_GRID_COLUMNS else index
                )
                onLocateHandled()
                return@LaunchedEffect
            }
            index += if (collapsed) 1 else 1 + rows.chunked(NODE_GRID_COLUMNS).size
        }
        for ((group, rows) in groupRows) {
            val collapsed = group.id in collapsedGroupIds
            if (group.id == target.groupId) {
                // A folded group cannot show the target card, so locating it opens the group first.
                if (collapsed) mainViewModel.setGroupCollapsed(group.id, false)
                val rowIndex = rows.indexOfFirst { it.guid == target.serverGuid }
                listState.animateScrollToItem(
                    if (rowIndex >= 0) index + 1 + rowIndex / NODE_GRID_COLUMNS else index
                )
                onLocateHandled()
                return@LaunchedEffect
            }
            index += if (collapsed) 1 else 1 + rows.chunked(NODE_GRID_COLUMNS).size
        }
    }

    if (displayMode == AppConfig.NODES_DISPLAY_WATERFALL) {
        WaterfallGroups(
            regionCards = regionCards,
            foldedRegions = foldedRegions,
            policyRows = policyRows,
            groupRows = groupRows,
            collapsedGroupIds = collapsedGroupIds,
            selectedGuid = selectedGuid,
            actions = actions,
            cardDensity = cardDensity,
            onMoreServer = onMoreServer,
            onApplyPreset = onApplyPreset,
            mainViewModel = mainViewModel,
            onMoreGroup = onMoreGroup,
            testProgress = testProgress,
            contentPadding = contentPadding
        )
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
        // Region cards come first, with the same card and the same two-column grid as a group; the
        // reference client has no separate strip for them because a region is an ordinary group
        // there. Only the trailing action differs: it applies the region instead of testing it.
        regionCards.forEach { (ui, nodes) ->
            val folded = foldedRegions[ui.preset.name] != false
            item(key = REGION_HEADER_ITEM_KEY_PREFIX + ui.preset.name) {
                // Resolved inside the item: the lazy-list content lambda is not a composable scope.
                val label = stringResource(ui.preset.labelRes)
                GroupHeaderCard(
                    title = "${ui.preset.flag} $label",
                    nodeCount = nodes.size,
                    isTesting = uiState.isTesting,
                    canTest = nodes.isNotEmpty(),
                    onTestToggle = {
                        mainViewModel.onAction(
                            MainAction.TestGuids(nodes.map { it.guid }, TestMode.TCP)
                        )
                    },
                    onRealPingTest = if (showRealButton) {
                        {
                            mainViewModel.onAction(
                                MainAction.TestGuids(nodes.map { it.guid }, TestMode.REAL_PING)
                            )
                        }
                    } else null,
                    onProbeTest = if (showProbeButton) {
                        {
                            mainViewModel.onAction(
                                MainAction.TestGuids(nodes.map { it.guid }, TestMode.PROBE)
                            )
                        }
                    } else null,
                    collapsed = folded,
                    onToggle = { foldedRegions[ui.preset.name] = !folded },
                    selectedRemarks = nodes.firstOrNull { it.guid == selectedGuid }?.remarks,
                    applyIconRes = R.drawable.ic_play_24dp,
                    onApply = { onApplyPreset(ui.preset, label) }
                )
            }
            if (!folded) {
                nodeItems(
                    keyPrefix = ui.preset.name,
                    rows = nodes,
                    displayMode = displayMode,
                    selectedGuid = selectedGuid,
                    actions = actions,
                    cardDensity = cardDensity,
                    onMoreServer = onMoreServer,
                    testingGuid = uiState.testingGuid,
                    testingMbps = uiState.testingMbps,
                    testingSamples = uiState.testingSamples
                )
            }
        }

        // Policy groups are strategies of their own: each one is a card of its own, with the same
        // header and the same grid and the nodes it balances underneath. They sit above the node
        // cards because a strategy is what the user picks first, and because a group whose bucket
        // has no subscription card — the default subscription, or a device with no subscription at
        // all — has to be listed here instead of being invisible.
        policyRows.forEach { (card, rows) ->
            val collapsed = card.guid in collapsedGroupIds
            val selectedInGroup = rows.any { it.guid == selectedGuid }
            item(key = GROUP_HEADER_ITEM_KEY_PREFIX + card.guid) {
                // The card carries the group's delay, not just its size: the fastest measured member
                // is the one a latency strategy will send traffic to, so the two cache strategies
                // name it as in use while random and round-robin only name the fastest.
                val fastest = rows
                    .filter { it.testDelayMillis > 0L }
                    .minByOrNull { it.testDelayMillis }
                val latencyStrategy = card.strategy == BalancerStrategyType.LEAST_PING ||
                    card.strategy == BalancerStrategyType.LEAST_LOAD
                val delayLabel = fastest?.let {
                    stringResource(
                        if (latencyStrategy) {
                            R.string.policy_group_active_member
                        } else {
                            R.string.policy_group_best_member
                        },
                        it.remarks,
                        it.testDelayMillis
                    )
                }
                NodeGroupHeader(
                    title = card.remarks,
                    nodeCount = rows.size,
                    isTesting = uiState.isTesting,
                    canTest = rows.isNotEmpty(),
                    collapsed = collapsed,
                    isCurrent = selectedInGroup,
                    // Tapping the name selects the strategy as the current exit, the same result the
                    // row menu's select would give on the group's own card. A group that has never
                    // been measured would read as an empty card, so that same tap also starts one.
                    onSelectGroup = {
                        onSelectServer(card.guid)
                        if (rows.none { it.testDelayMillis > 0L }) {
                            mainViewModel.testPolicyGroupRealPing(card.guid)
                        }
                    },
                    selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks,
                    showLocate = false,
                    onLocate = {},
                    // The strategy's own card measures its balanced members, scoped to the group.
                    onTestToggle = {
                        mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.TCP))
                    },
                    onRealPingTest = if (showRealButton) {
                        { mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.REAL_PING)) }
                    } else null,
                    onProbeTest = if (showProbeButton) {
                        { mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.PROBE)) }
                    } else null,
                    onToggle = { mainViewModel.setGroupCollapsed(card.guid, !collapsed) },
                    detail = delayLabel,
                    onMore = onMoreGroup?.let { open -> { open(card.guid) } },
                    testProgress = testProgress
                )
            }
            if (!collapsed) {
                nodeItems(
                    keyPrefix = card.guid,
                    rows = rows,
                    displayMode = displayMode,
                    selectedGuid = selectedGuid,
                    actions = actions,
                    cardDensity = cardDensity,
                    onMoreServer = onMoreServer,
                    testingGuid = uiState.testingGuid,
                    testingMbps = uiState.testingMbps,
                    testingSamples = uiState.testingSamples
                )
            }
        }

        groupRows.forEach { (group, rows) ->
            val collapsed = group.id in collapsedGroupIds
            val isSelectedGroup = group.id == uiState.selectedGroupId
            val onToggle = {
                mainViewModel.setGroupCollapsed(group.id, !collapsed)
            }
            val selectedInGroup = rows.any { it.guid == selectedGuid }
            val header: @Composable () -> Unit = {
                NodeGroupHeader(
                    title = group.remarks,
                    nodeCount = rows.size,
                    isTesting = uiState.isTesting,
                    canTest = rows.isNotEmpty(),
                    collapsed = collapsed,
                    isCurrent = isSelectedGroup,
                    onSelectGroup = { mainViewModel.onAction(MainAction.SelectGroup(group.id)) },
                    selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks,
                    // The locate button only makes sense while the cards are on screen, and only
                    // for the group the selected server belongs to.
                    showLocate = !collapsed && selectedInGroup,
                    onLocate = { mainViewModel.onAction(MainAction.LocateSelectedServer) },
                    onTestToggle = {
                        mainViewModel.onAction(
                            if (uiState.isTesting) {
                                MainAction.CancelTesting
                            } else {
                                MainAction.TestGuids(rows.map { it.guid }, TestMode.TCP)
                            }
                        )
                    },
                    onRealPingTest = if (showRealButton) {
                        { mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.REAL_PING)) }
                    } else null,
                    onProbeTest = if (showProbeButton) {
                        { mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.PROBE)) }
                    } else null,
                    onToggle = onToggle,
                    testProgress = if (isSelectedGroup) testProgress else null
                )
            }
            if (stickyHeader) {
                stickyHeader(key = GROUP_HEADER_ITEM_KEY_PREFIX + group.id) { header() }
            } else {
                item(key = GROUP_HEADER_ITEM_KEY_PREFIX + group.id) { header() }
            }
            if (!collapsed) {
                nodeItems(
                    keyPrefix = group.id,
                    rows = rows,
                    displayMode = displayMode,
                    selectedGuid = selectedGuid,
                    actions = actions,
                    cardDensity = cardDensity,
                    onMoreServer = onMoreServer,
                    testingGuid = uiState.testingGuid,
                    testingMbps = uiState.testingMbps,
                    testingSamples = uiState.testingSamples
                )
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
    actions: ServerRowActions,
    cardDensity: String,
    onMoreServer: (String, ProfileItem) -> Unit,
    testingGuid: String? = null,
    testingMbps: Double = 0.0,
    testingSamples: List<Double> = emptyList()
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
                testingSamples = if (item.guid == testingGuid) testingSamples else emptyList()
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
    actions: ServerRowActions,
    cardDensity: String,
    onMoreServer: (String, ProfileItem) -> Unit,
    testingGuid: String? = null,
    testingMbps: Double = 0.0,
    testingSamples: List<Double> = emptyList()
) {
    if (displayMode == AppConfig.NODES_DISPLAY_TABLE) {
        // The column header repeats per group: a long page keeps the columns readable without
        // scrolling back to the first table, and a group with no rows still says what it lacks.
        item(key = "$keyPrefix:table-header") { NodeTableHeader() }
        items(items = rows, key = { "$keyPrefix:table:${it.guid}" }) { row ->
            NodeTableRow(
                row = row,
                isSelected = row.guid == selectedGuid,
                actions = actions,
                onMoreServer = onMoreServer,
                testing = row.guid == testingGuid,
                testingMbps = if (row.guid == testingGuid) testingMbps else 0.0,
                testingSamples = if (row.guid == testingGuid) testingSamples else emptyList()
            )
        }
        return
    }
    if (displayMode == AppConfig.NODES_DISPLAY_LIST) {
        items(items = rows, key = { "$keyPrefix:${it.guid}" }) { row ->
            ServerListItem(
                row = row,
                isSelected = row.guid == selectedGuid,
                compact = false,
                actions = actions,
                density = cardDensity,
                onLongClick = { onMoreServer(row.guid, row.profile) },
                testing = row.guid == testingGuid,
                testingMbps = if (row.guid == testingGuid) testingMbps else 0.0,
                testingSamples = if (row.guid == testingGuid) testingSamples else emptyList()
            )
        }
    } else {
        val rowPairs = rows.chunked(NODE_GRID_COLUMNS)
        items(items = rowPairs, key = { pair -> "$keyPrefix:${pair.first().guid}" }) { pair ->
            NodeCardRow(
                row = pair,
                selectedGuid = selectedGuid,
                actions = actions,
                cardDensity = cardDensity,
                onMoreServer = onMoreServer,
                testingGuid = testingGuid,
                testingMbps = testingMbps,
                testingSamples = testingSamples
            )
        }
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
    actions: ServerRowActions,
    onMoreServer: (String, ProfileItem) -> Unit,
    testing: Boolean,
    testingMbps: Double,
    testingSamples: List<Double> = emptyList()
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
    val nameColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val selectedRowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    // The probed row carries its own faint tint, so a long table shows which row the batch is on
    // even when the live figure is too small to read at a glance.
    val testingRowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
    val rowColor = when {
        isSelected -> selectedRowColor
        testing -> testingRowColor
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowColor)
            .combinedClickable(
                onClick = { actions.select(row.guid) },
                onLongClick = { onMoreServer(row.guid, row.profile) }
            )
            .drawBehind {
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
    }
}

/**
 * The header row of one group's table: the three columns the layout keeps, named once per group so
 * a long page stays readable without scrolling back to the first table.
 */
@Composable
private fun NodeTableHeader() {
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

/** Width of the delay column of the table layout. */
private val TABLE_DELAY_WIDTH = 76.dp

/** Width of the speed column of the table layout. */
private val TABLE_SPEED_WIDTH = 92.dp

/** Size of the live probe wave drawn at the end of a table row's name cell. */
private val TABLE_SPARK_WIDTH = 40.dp
private val TABLE_SPARK_HEIGHT = 16.dp

/** Side padding of a table row; the header uses the same value so its titles sit over the cells. */
private val TABLE_EDGE_PADDING = 16.dp

/** Placeholder of a table cell whose measurement does not exist yet. */
private const val TABLE_EMPTY_CELL = "—"

/**
 * The waterfall layout: the same stacked region / policy / group cards, but the node cards flow
 * down two staggered columns so a card's height follows its own content instead of the card beside
 * it. Headers span the full width; there is no sticky header or locate jump here, only folding.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WaterfallGroups(
    regionCards: List<Pair<CountryPresetUi, List<ServerRowUiModel>>>,
    foldedRegions: MutableMap<String, Boolean>,
    policyRows: List<Pair<MainViewModel.PolicyGroupNodeCard, List<ServerRowUiModel>>>,
    groupRows: List<Pair<GroupMapItem, List<ServerRowUiModel>>>,
    collapsedGroupIds: Set<String>,
    selectedGuid: String?,
    actions: ServerRowActions,
    cardDensity: String,
    onMoreServer: (String, ProfileItem) -> Unit,
    onApplyPreset: (CountryPreset, String) -> Unit,
    mainViewModel: MainViewModel,
    onMoreGroup: ((String) -> Unit)?,
    testProgress: String?,
    contentPadding: PaddingValues
) {
    val gridState = rememberLazyStaggeredGridState()
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    // Which of the three measurement buttons a group header shows; see the node page settings.
    val showTcpButton by MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_TCP, false)
    val showRealButton by MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_REAL, true)
    val showProbeButton by MmkvManager.rememberMmkvBool(AppConfig.PREF_NODE_TEST_SHOW_PROBE, true)

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(NODE_GRID_COLUMNS),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding
    ) {
        regionCards.forEach { (ui, nodes) ->
            val folded = foldedRegions[ui.preset.name] != false
            item(key = REGION_HEADER_ITEM_KEY_PREFIX + ui.preset.name, span = StaggeredGridItemSpan.FullLine) {
                val label = stringResource(ui.preset.labelRes)
                GroupHeaderCard(
                    title = "${ui.preset.flag} $label",
                    nodeCount = nodes.size,
                    isTesting = uiState.isTesting,
                    canTest = nodes.isNotEmpty(),
                    onTestToggle = {
                        mainViewModel.onAction(
                            MainAction.TestGuids(nodes.map { it.guid }, TestMode.TCP)
                        )
                    },
                    onRealPingTest = if (showRealButton) {
                        {
                            mainViewModel.onAction(
                                MainAction.TestGuids(nodes.map { it.guid }, TestMode.REAL_PING)
                            )
                        }
                    } else null,
                    onProbeTest = if (showProbeButton) {
                        {
                            mainViewModel.onAction(
                                MainAction.TestGuids(nodes.map { it.guid }, TestMode.PROBE)
                            )
                        }
                    } else null,
                    collapsed = folded,
                    onToggle = { foldedRegions[ui.preset.name] = !folded },
                    selectedRemarks = nodes.firstOrNull { it.guid == selectedGuid }?.remarks,
                    applyIconRes = R.drawable.ic_play_24dp,
                    onApply = { onApplyPreset(ui.preset, label) }
                )
            }
            if (!folded) {
                items(items = nodes, key = { "${ui.preset.name}:${it.guid}" }) { row ->
                    ServerListItem(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        compact = true,
                        actions = actions,
                        density = cardDensity,
                        onLongClick = { onMoreServer(row.guid, row.profile) },
                        actionsInFooter = true,
                        testing = row.guid == uiState.testingGuid,
                        testingMbps = if (row.guid == uiState.testingGuid) uiState.testingMbps else 0.0,
                        testingSamples = if (row.guid == uiState.testingGuid) uiState.testingSamples else emptyList()
                    )
                }
            }
        }

        policyRows.forEach { (card, rows) ->
            val collapsed = card.guid in collapsedGroupIds
            val selectedInGroup = rows.any { it.guid == selectedGuid }
            item(key = GROUP_HEADER_ITEM_KEY_PREFIX + card.guid, span = StaggeredGridItemSpan.FullLine) {
                val fastest = rows
                    .filter { it.testDelayMillis > 0L }
                    .minByOrNull { it.testDelayMillis }
                val latencyStrategy = card.strategy == BalancerStrategyType.LEAST_PING ||
                    card.strategy == BalancerStrategyType.LEAST_LOAD
                val delayLabel = fastest?.let {
                    stringResource(
                        if (latencyStrategy) R.string.policy_group_active_member
                        else R.string.policy_group_best_member,
                        it.remarks,
                        it.testDelayMillis
                    )
                }
                NodeGroupHeader(
                    title = card.remarks,
                    nodeCount = rows.size,
                    isTesting = uiState.isTesting,
                    canTest = rows.isNotEmpty(),
                    collapsed = collapsed,
                    isCurrent = selectedInGroup,
                    onSelectGroup = {
                        mainViewModel.onAction(MainAction.SelectServer(card.guid))
                        if (rows.none { it.testDelayMillis > 0L }) {
                            mainViewModel.testPolicyGroupRealPing(card.guid)
                        }
                    },
                    selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks,
                    showLocate = false,
                    onLocate = {},
                    onTestToggle = { mainViewModel.testPolicyGroupRealPing(card.guid) },
                    onToggle = { mainViewModel.setGroupCollapsed(card.guid, !collapsed) },
                    detail = delayLabel,
                    onMore = onMoreGroup?.let { open -> { open(card.guid) } },
                    testProgress = testProgress
                )
            }
            if (!collapsed) {
                items(items = rows, key = { "${card.guid}:${it.guid}" }) { row ->
                    ServerListItem(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        compact = true,
                        actions = actions,
                        density = cardDensity,
                        onLongClick = { onMoreServer(row.guid, row.profile) },
                        actionsInFooter = true,
                        testing = row.guid == uiState.testingGuid,
                        testingMbps = if (row.guid == uiState.testingGuid) uiState.testingMbps else 0.0,
                        testingSamples = if (row.guid == uiState.testingGuid) uiState.testingSamples else emptyList()
                    )
                }
            }
        }

        groupRows.forEach { (group, rows) ->
            val collapsed = group.id in collapsedGroupIds
            val isSelectedGroup = group.id == uiState.selectedGroupId
            item(key = GROUP_HEADER_ITEM_KEY_PREFIX + group.id, span = StaggeredGridItemSpan.FullLine) {
                NodeGroupHeader(
                    title = group.remarks,
                    nodeCount = rows.size,
                    isTesting = uiState.isTesting,
                    canTest = rows.isNotEmpty(),
                    collapsed = collapsed,
                    isCurrent = isSelectedGroup,
                    onSelectGroup = { mainViewModel.onAction(MainAction.SelectGroup(group.id)) },
                    selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks,
                    showLocate = false,
                    onLocate = {},
                    onTestToggle = {
                        mainViewModel.onAction(
                            if (uiState.isTesting) {
                                MainAction.CancelTesting
                            } else {
                                MainAction.TestGuids(rows.map { it.guid }, TestMode.TCP)
                            }
                        )
                    },
                    onRealPingTest = if (showRealButton) {
                        { mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.REAL_PING)) }
                    } else null,
                    onProbeTest = if (showProbeButton) {
                        { mainViewModel.onAction(MainAction.TestGuids(rows.map { it.guid }, TestMode.PROBE)) }
                    } else null,
                    onToggle = { mainViewModel.setGroupCollapsed(group.id, !collapsed) },
                    testProgress = if (isSelectedGroup) testProgress else null
                )
            }
            if (!collapsed) {
                items(items = rows, key = { "${group.id}:${it.guid}" }) { row ->
                    ServerListItem(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        compact = true,
                        actions = actions,
                        density = cardDensity,
                        onLongClick = { onMoreServer(row.guid, row.profile) },
                        actionsInFooter = true,
                        testing = row.guid == uiState.testingGuid,
                        testingMbps = if (row.guid == uiState.testingGuid) uiState.testingMbps else 0.0,
                        testingSamples = if (row.guid == uiState.testingGuid) uiState.testingSamples else emptyList()
                    )
                }
            }
        }
    }
}

/** Prefix of a region card's item key; a server row key is "region:guid", so the two never collide. */
private const val REGION_HEADER_ITEM_KEY_PREFIX = "region-header-"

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

/**
 * One group card of the stacked layout. The card carries an opaque background strip so a pinned
 * card never lets the grid scrolling under it show through the rounded corners.
 */
@Composable
private fun NodeGroupHeader(
    title: String,
    nodeCount: Int,
    isTesting: Boolean,
    canTest: Boolean,
    collapsed: Boolean,
    isCurrent: Boolean,
    onSelectGroup: () -> Unit,
    selectedRemarks: String?,
    showLocate: Boolean,
    onLocate: () -> Unit,
    onTestToggle: () -> Unit,
    onToggle: () -> Unit,
    detail: String? = null,
    onMore: (() -> Unit)? = null,
    testProgress: String? = null,
    onRealPingTest: (() -> Unit)? = null,
    onProbeTest: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        GroupHeaderCard(
            title = title,
            nodeCount = nodeCount,
            isTesting = isTesting,
            canTest = canTest,
            onTestToggle = onTestToggle,
            onRealPingTest = onRealPingTest,
            onProbeTest = onProbeTest,
            collapsed = collapsed,
            onToggle = onToggle,
            selectedRemarks = selectedRemarks,
            showLocate = showLocate,
            onLocate = onLocate,
            isCurrent = isCurrent,
            onSelectGroup = onSelectGroup,
            detail = detail,
            onMore = onMore,
            testProgress = testProgress
        )
    }
}
