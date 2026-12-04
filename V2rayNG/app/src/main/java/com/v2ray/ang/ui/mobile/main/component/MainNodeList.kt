package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction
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
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    hiddenGroupIds: Set<String>,
    cardDensity: String,
    stickyHeader: Boolean,
    hiddenServerGuids: Set<String>,
    showHiddenServers: Boolean,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
    onHideServer: (String) -> Unit,
    onLocateHandled: () -> Unit,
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
    // them, so the header's pill always matches what is on screen.
    val groupRows = visibleGroups.map { group ->
        val state = groupStates.firstOrNull { it.first.id == group.id }?.second
            ?: ServerGroupUiState()
        group to filterNodeRows(state.rows, hiddenServerGuids, showHiddenServers)
    }

    // The first visit opens the page with every group folded, the way the reference client shows
    // its proxy list; from then on the stored fold set is the user's own and is left alone.
    LaunchedEffect(visibleGroups) {
        if (visibleGroups.isNotEmpty()) mainViewModel.applyDefaultGroupCollapse()
    }

    LaunchedEffect(locateTarget, groupRows) {
        val target = locateTarget ?: return@LaunchedEffect
        var index = 0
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

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .topEdgeFade(state = listState, enabled = !stickyHeader)
            .verticalScrollbar(listState),
        contentPadding = contentPadding
    ) {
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
                    isTesting = isSelectedGroup && uiState.isTesting,
                    canTest = isSelectedGroup,
                    collapsed = collapsed,
                    selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks,
                    // The locate button only makes sense while the cards are on screen, and only
                    // for the group the selected server belongs to.
                    showLocate = !collapsed && selectedInGroup,
                    onLocate = { mainViewModel.onAction(MainAction.LocateSelectedServer) },
                    onTestToggle = {
                        mainViewModel.onAction(
                            if (uiState.isTesting) MainAction.CancelTesting else MainAction.TestAllServers
                        )
                    },
                    onToggle = onToggle
                )
            }
            if (stickyHeader) {
                stickyHeader(key = GROUP_HEADER_ITEM_KEY_PREFIX + group.id) { header() }
            } else {
                item(key = GROUP_HEADER_ITEM_KEY_PREFIX + group.id) { header() }
            }
            if (!collapsed) {
                // Two cards per list item: the pair is one row of the grid, so the list keeps its
                // lazy rows while the cards sit side by side. The row takes the height of its
                // taller card so a long remark never leaves a ragged edge.
                val rowPairs = rows.chunked(NODE_GRID_COLUMNS)
                items(items = rowPairs, key = { pair -> "${group.id}:${pair.first().guid}" }) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        pair.forEach { row ->
                            ServerListItem(
                                row = row,
                                isSelected = row.guid == selectedGuid,
                                compact = true,
                                actions = actions,
                                density = cardDensity,
                                onLongClick = { onMoreServer(row.guid, row.profile) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                actionsInFooter = true
                            )
                        }
                        // The odd card in the last row keeps its half width instead of stretching.
                        if (pair.size < NODE_GRID_COLUMNS) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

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
    selectedRemarks: String?,
    showLocate: Boolean,
    onLocate: () -> Unit,
    onTestToggle: () -> Unit,
    onToggle: () -> Unit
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
            collapsed = collapsed,
            onToggle = onToggle,
            selectedRemarks = selectedRemarks,
            showLocate = showLocate,
            onLocate = onLocate
        )
    }
}
