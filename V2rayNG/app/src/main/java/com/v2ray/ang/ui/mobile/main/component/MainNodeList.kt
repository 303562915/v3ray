package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel

/**
 * Bettbox's second proxies layout: every group is laid out one after another, each under its own
 * header card, instead of hiding the other groups behind a tab.
 *
 * The group tab bar remains the alternative layout; this one is what a user picks when they want
 * to compare servers across groups without switching tabs.
 */
@Composable
internal fun AllGroupsNodeList(
    groups: List<GroupMapItem>,
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    hiddenGroupIds: Set<String>,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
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

    LaunchedEffect(locateTarget, visibleGroups) {
        val target = locateTarget ?: return@LaunchedEffect
        var index = 0
        for (group in visibleGroups) {
            val rows = groupStates.firstOrNull { it.first.id == group.id }?.second?.rows.orEmpty()
            if (group.id == target.groupId) {
                val rowIndex = rows.indexOfFirst { it.guid == target.serverGuid }
                listState.animateScrollToItem(if (rowIndex >= 0) index + 1 + rowIndex else index)
                onLocateHandled()
                return@LaunchedEffect
            }
            index += 1 + rows.size
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .verticalScrollbar(listState),
        contentPadding = contentPadding
    ) {
        visibleGroups.forEach { group ->
            val state = groupStates.firstOrNull { it.first.id == group.id }?.second
                ?: ServerGroupUiState()
            val rows = state.rows
            val isSelectedGroup = group.id == uiState.selectedGroupId

            item(key = "group-header-${group.id}") {
                GroupHeaderCard(
                    title = group.remarks,
                    nodeCount = rows.size,
                    isTesting = isSelectedGroup && uiState.isTesting,
                    canTest = isSelectedGroup,
                    onTestToggle = {
                        mainViewModel.onAction(
                            if (uiState.isTesting) MainAction.CancelTesting else MainAction.TestAllServers
                        )
                    }
                )
            }
            items(items = rows, key = { row -> "${group.id}:${row.guid}" }) { row ->
                ServerListItem(
                    row = row,
                    isSelected = row.guid == selectedGuid,
                    compact = false,
                    actions = actions
                )
            }
        }
    }
}
