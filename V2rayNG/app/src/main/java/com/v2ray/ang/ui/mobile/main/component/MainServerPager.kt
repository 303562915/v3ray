package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.entities.NodeProbe
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServersCache
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.extension.moveItem
import com.v2ray.ang.extension.nullIfBlank
import com.v2ray.ang.handler.AngConfigManager
import com.v2ray.ang.ui.mobile.compose.FlagIcon
import com.v2ray.ang.ui.mobile.compose.ReorderableGridItem
import com.v2ray.ang.ui.mobile.compose.ReorderableListItem
import com.v2ray.ang.ui.mobile.compose.colorConfigType
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.compose.rememberVectorResource
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.vm.MainViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

internal data class ServerRowUiModel(
    val guid: String,
    val profile: ProfileItem,
    val remarks: String,
    val statistics: String,
    val typeDescription: String,
    val testDelayMillis: Long,
    val subscriptionBadge: String,
    /**
     * Last standalone probe, the only measurement that actually moved traffic. Null means the row
     * was never probed, so whatever delay it shows came from a cheaper test.
     */
    val probe: NodeProbe? = null,
    /** TCPing result, shown only when no real-connection figure exists. */
    val tcpDelayMillis: Long = 0L,
    /** Whether the user marked this node as a favorite. */
    val isFavorite: Boolean = false,
)

internal data class ServerGroupUiState(
    val servers: List<ServersCache> = emptyList(),
    val rows: List<ServerRowUiModel> = emptyList(),
    val isFiltered: Boolean = false,
) {
    fun canReorder(groupId: String, searchQuery: String): Boolean =
        groupId.isNotEmpty() && searchQuery.isEmpty() && !isFiltered

    fun moveServer(fromGuid: String, toGuid: String): ServerGroupUiState? {
        if (isFiltered) return null
        val from = servers.indexOfFirst { it.guid == fromGuid }
        val to = servers.indexOfFirst { it.guid == toGuid }
        if (from == to || from < 0 || to < 0) return null
        return ServerGroupUiState(
            servers = servers.toMutableList().apply { moveItem(from, to) },
            rows = rows.toMutableList().apply { moveItem(from, to) }
        )
    }
}

internal fun buildServerRowUiModel(
    server: ServersCache,
    subscriptionRemarks: String,
): ServerRowUiModel {
    val profile = server.profile
    return ServerRowUiModel(
        guid = server.guid,
        profile = profile,
        remarks = profile.remarks,
        statistics = profile.description.nullIfBlank()
            ?: AngConfigManager.generateDescription(profile),
        typeDescription = serverProtocolDescription(profile),
        testDelayMillis = server.testDelayMillis,
        tcpDelayMillis = server.tcpDelayMillis,
        subscriptionBadge = subscriptionRemarks.firstOrNull()?.toString().orEmpty(),
        probe = server.probe,
    )
}

private fun serverProtocolDescription(profile: ProfileItem): String {
    if (profile.configType.isComplexType()) return profile.configType.name
    val parts = mutableListOf(profile.configType.name)
    profile.network?.let { network ->
        if (network.isNotBlank() && !network.equals("tcp", ignoreCase = true)) {
            parts.add(network)
        }
    }
    profile.security?.let { security ->
        if (security.isNotBlank()) {
            parts.add(
                if (profile.insecure == true && security.equals("tls", ignoreCase = true)) {
                    "$security insecure"
                } else {
                    security
                }
            )
        }
    }
    return parts.joinToString(" / ")
}

@Composable
fun GroupPagerPage(
    groupId: String,
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    doubleColumnDisplay: Boolean,
    searchQuery: String,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
    hiddenServerGuids: Set<String>,
    showHiddenServers: Boolean,
    contentPadding: PaddingValues,
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true
) {
    val groupStateFlow = remember(groupId) {
        mainViewModel.serverGroupState(groupId)
    }
    val groupState by groupStateFlow.collectAsStateWithLifecycle()
    val rows = remember(groupState.rows, hiddenServerGuids, showHiddenServers) {
        filterNodeRows(groupState.rows, hiddenServerGuids, showHiddenServers)
            .filterNot { it.profile.configType == EConfigType.POLICYGROUP }
    }
    val canReorder = rows.size == groupState.rows.size && groupState.canReorder(groupId, searchQuery)
    val groupLocateTarget = locateTarget?.takeIf { it.groupId == groupId }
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

    ServerListPage(
        groupId = groupId,
        mainViewModel = mainViewModel,
        rows = rows,
        nodeCount = rows.size,
        selectedGuid = selectedGuid,
        locateTarget = groupLocateTarget,
        canReorder = canReorder,
        doubleColumnDisplay = doubleColumnDisplay,
        searchQuery = searchQuery,
        actions = actions,
        onLocateHandled = { groupLocateTarget?.let { mainViewModel.onAction(MainAction.LocateHandled(it)) } },
        onMoveServer = { from, to ->
            mainViewModel.onAction(MainAction.MoveServer(groupId, from, to))
        },
        contentPadding = contentPadding,
        showPurity = showPurity,
        showAddress = showAddress,
        showType = showType,
    )
}

internal class ServerRowActions(
    val select: (String) -> Unit,
    val edit: (String, ProfileItem) -> Unit,
    val share: (String, ProfileItem) -> Unit,
    val more: (String, ProfileItem) -> Unit,
    val remove: (String, String) -> Unit,
)

/** Side margin of a server card, so the list reads as cards rather than full-bleed rows. */
internal val SERVER_CARD_MARGIN = 12.dp

/** Half of the gap between two server cards; the other half comes from the neighbouring card. */
internal val SERVER_CARD_GAP = 4.dp

/** Corner radius of a server card, matching the other rounded surfaces in the app. */
internal val SERVER_CARD_SHAPE = RoundedCornerShape(20.dp)

@Composable
internal fun Modifier.nodeSelection(selected: Boolean): Modifier {
    var keepHighlight by remember { mutableStateOf(selected) }
    if (!selected && !keepHighlight) return this

    var progress by remember { mutableFloatStateOf(if (keepHighlight) 1f else 0f) }
    LaunchedEffect(selected) {
        keepHighlight = true
        val target = if (selected) 1f else 0f
        if (progress != target) {
            animate(progress, target, animationSpec = tween(if (selected) 380 else 180)) { value, _ ->
                progress = value
            }
        }
        keepHighlight = selected
    }
    val primary = MaterialTheme.colorScheme.primary
    return drawWithCache {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val gradient = Brush.horizontalGradient(
            colors = listOf(primary.copy(alpha = 0.23f), primary.copy(alpha = 0.08f)),
            startX = if (rtl) size.width else 0f,
            endX = if (rtl) 0f else size.width
        )
        val inset = 6.dp.toPx()
        val marker = if (rtl) size.width - inset else inset
        onDrawBehind {
            val fraction = progress
            if (fraction <= 0f) return@onDrawBehind
            val width = size.width * fraction
            val left = if (rtl) size.width - width else 0f
            clipRect(left = left, right = left + width) {
                drawRect(gradient, alpha = fraction)
            }
            val halfHeight = size.height * 0.22f * fraction
            drawLine(
                color = primary,
                start = Offset(marker, center.y - halfHeight),
                end = Offset(marker, center.y + halfHeight),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Minimum height of a server card per density. The reference client keeps the three densities on
 * fixed row heights (two-line name with two footer lines, two-line name with one, one-line name)
 * rather than letting the content decide, so a group keeps the same rhythm whatever the names are.
 */
private fun serverCardMinHeight(density: String) = when (density) {
    AppConfig.NODES_DENSITY_LOOSE -> 104.dp
    AppConfig.NODES_DENSITY_TIGHT -> 64.dp
    else -> 84.dp
}

/** Vertical padding inside a server card: the room the density adds on top of the minimum height. */
private fun serverCardVerticalPadding(density: String) = when (density) {
    AppConfig.NODES_DENSITY_LOOSE -> 14.dp
    AppConfig.NODES_DENSITY_TIGHT -> 6.dp
    else -> 10.dp
}

/** Keys of the two list items that are not servers; a GUID can never collide with them. */
private const val GROUP_HEADER_KEY = "group-header"
private const val EMPTY_STATE_KEY = "group-empty-state"

/** The header card is an item of its own, so locating a server has to scroll past it. */
private const val HEADER_ITEM_COUNT = 1

@Composable
private fun ServerListPage(
    groupId: String,
    mainViewModel: MainViewModel,
    rows: List<ServerRowUiModel>,
    nodeCount: Int,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    canReorder: Boolean,
    doubleColumnDisplay: Boolean,
    searchQuery: String,
    actions: ServerRowActions,
    onLocateHandled: () -> Unit,
    onMoveServer: (String, String) -> Unit,
    contentPadding: PaddingValues,
    showPurity: Boolean = true,
    showAddress: Boolean = true,
    showType: Boolean = true
) {
    fun move(from: Any?, to: Any?) {
        if (from is String && to is String) onMoveServer(from, to)
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    if (doubleColumnDisplay) {
        val reorderableGridState = if (canReorder) {
            rememberReorderableLazyGridState(gridState) { from, to ->
                move(from.key, to.key)
            }
        } else null

        LocateTargetEffect(locateTarget, rows, gridState, onLocateHandled, HEADER_ITEM_COUNT)

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(gridState),
            contentPadding = contentPadding
        ) {
            item(key = GROUP_HEADER_KEY, span = { GridItemSpan(maxLineSpan) }) {
                GroupSectionHeader(
                    groupId = groupId,
                    mainViewModel = mainViewModel,
                    nodeCount = nodeCount,
                    rows = rows,
                    selectedGuid = selectedGuid
                )
            }
            // Only a search miss shows the empty state: a group that has not loaded yet is also
            // empty, and flashing "no data" over a list that is about to arrive is worse than
            // letting the header's count speak for itself.
            if (rows.isEmpty() && searchQuery.isNotEmpty()) {
                item(key = EMPTY_STATE_KEY, span = { GridItemSpan(maxLineSpan) }) {
                    EmptyServersState(isSearching = true)
                }
            }
            itemsIndexed(items = rows, key = { _, item -> item.guid }) { _, row ->
                val content: @Composable () -> Unit = {
                    ServerListItem(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        compact = true,
                        actions = actions,
                        actionsInFooter = true,
                        showPurity = showPurity,
                        showAddress = showAddress,
                        showType = showType,
                    )
                }
                if (canReorder && reorderableGridState != null) {
                    ReorderableItem(
                        reorderableGridState,
                        key = row.guid
                    ) { isDragging ->
                        ReorderableGridItem(
                            scope = this,
                            isDragging = isDragging
                        ) { content() }
                    }
                } else {
                    content()
                }
            }
        }
    } else {
        val reorderableState = if (canReorder) {
            rememberReorderableLazyListState(listState) { from, to ->
                move(from.key, to.key)
            }
        } else null

        LocateTargetEffect(locateTarget, rows, listState, onLocateHandled, HEADER_ITEM_COUNT)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(listState),
            contentPadding = contentPadding
        ) {
            item(key = GROUP_HEADER_KEY) {
                GroupSectionHeader(
                    groupId = groupId,
                    mainViewModel = mainViewModel,
                    nodeCount = nodeCount,
                    rows = rows,
                    selectedGuid = selectedGuid
                )
            }
            if (rows.isEmpty() && searchQuery.isNotEmpty()) {
                item(key = EMPTY_STATE_KEY) {
                    EmptyServersState(isSearching = true)
                }
            }
            itemsIndexed(items = rows, key = { _, item -> item.guid }) { _, row ->
                if (canReorder && reorderableState != null) {
                    ReorderableItem(
                        reorderableState,
                        key = row.guid
                    ) { isDragging ->
                        // Each card carries its own margin, so no divider is needed between them.
                        ReorderableListItem(
                            scope = this,
                            isDragging = isDragging
                        ) {
                            ServerListItem(
                                row = row,
                                isSelected = row.guid == selectedGuid,
                                compact = false,
                                actions = actions,
                                showPurity = showPurity,
                                showAddress = showAddress,
                                showType = showType,
                            )
                        }
                    }
                } else {
                    ServerListItem(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        compact = false,
                        actions = actions,
                        showPurity = showPurity,
                        showAddress = showAddress,
                        showType = showType,
                    )
                }
            }
        }
    }
}

/**
 * Binds the group header card to the state it needs. The subscription lives here, inside the list
 * item, so a test-progress tick recomposes this card alone instead of every server row of the page.
 */
@Composable
private fun GroupSectionHeader(
    groupId: String,
    mainViewModel: MainViewModel,
    nodeCount: Int,
    rows: List<ServerRowUiModel>,
    selectedGuid: String?
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    // Only the group the app has selected can be tested: the bulk test action always works on the
    // selected group, and a neighbouring page is composed before the pager settles on it.
    val isSelectedGroup = groupId == uiState.selectedGroupId
    val title = uiState.groups.firstOrNull { it.id == groupId }?.remarks
        ?.takeIf { it.isNotBlank() }
        .orEmpty()
    GroupHeaderCard(
        title = title,
        nodeCount = nodeCount,
        onTcpTest = if (isSelectedGroup) {
            { mainViewModel.onAction(MainAction.TestAllServers) }
        } else null,
        onCancelTest = if (isSelectedGroup && uiState.isTesting) {
            { mainViewModel.onAction(MainAction.CancelTesting) }
        } else null,
        selectedRemarks = rows.firstOrNull { it.guid == selectedGuid }?.remarks
    )
}

/** Group identity and measurement actions, with a separate fold control when the group has rows below. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupHeaderCard(
    title: String,
    nodeCount: Int,
    countryCode: String? = null,
    onTcpTest: (() -> Unit)? = null,
    onRealPingTest: (() -> Unit)? = null,
    onProbeTest: (() -> Unit)? = null,
    onCancelTest: (() -> Unit)? = null,
    collapsed: Boolean = false,
    onToggle: (() -> Unit)? = null,
    selectedRemarks: String? = null,
    isCurrent: Boolean = false,
    onSelectGroup: (() -> Unit)? = null,
    detail: String? = null,
    onMore: (() -> Unit)? = null,
    testProgress: String? = null
) {
    val colors = MaterialTheme.colorScheme
    val kindLabel = stringResource(R.string.dashboard_groups_title)
    val countLabel = stringResource(R.string.dashboard_group_nodes, nodeCount)
    val subtitle = kindLabel + " · " + (selectedRemarks?.takeIf { it.isNotBlank() } ?: countLabel) +
        (detail?.takeIf { it.isNotBlank() }?.let { " · " + it } ?: "") +
        (if (onCancelTest != null && !testProgress.isNullOrBlank()) " · $testProgress" else "")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SERVER_CARD_MARGIN, vertical = SERVER_CARD_GAP)
            .clip(SERVER_CARD_SHAPE)
            .background(colors.surfaceContainerHigh)
            .nodeSelection(isCurrent)
            .border(
                width = if (isCurrent) 1.5.dp else 0.8.dp,
                color = if (isCurrent) colors.primary else colors.outlineVariant.copy(alpha = 0.45f),
                shape = SERVER_CARD_SHAPE
            )
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The name area is the group switch: tapping it makes this group the active one, while the
        // chevron on the far right stays the fold control. A current group marks itself with the tick
        // the node cards use, so the active group is readable without a label. A long press opens
        // the group actions without adding another visible overflow button.
        Row(
            modifier = Modifier
                .weight(1f)
                .then(
                    when {
                        onSelectGroup != null && onMore != null ->
                            Modifier.combinedClickable(
                                onClick = onSelectGroup,
                                onLongClick = onMore
                            )

                        onSelectGroup != null -> Modifier.clickable(onClick = onSelectGroup)
                        onMore != null -> Modifier.combinedClickable(onClick = {}, onLongClick = onMore)
                        else -> Modifier
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (countryCode != null) Color.Transparent
                        else if (isCurrent) colors.primary
                        else colors.primary.copy(alpha = 0.14f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    countryCode != null -> {
                        FlagIcon(
                            code = countryCode,
                            modifier = Modifier.size(40.dp)
                        )
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(16.dp)
                                    .background(colors.primary, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    rememberVectorResource(R.drawable.ic_action_done),
                                    contentDescription = stringResource(R.string.acc_selected_server),
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }
                    isCurrent -> Icon(
                        rememberVectorResource(R.drawable.ic_action_done),
                        contentDescription = stringResource(R.string.acc_selected_server),
                        tint = colors.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    else -> Text(
                        text = groupAvatarText(title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrent) colors.primary else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onCancelTest != null) {
            TextButton(onClick = onCancelTest) {
                Text(stringResource(R.string.action_cancel))
            }
        } else {
            if (onTcpTest != null) {
                HeaderTestButton(
                    iconRes = R.drawable.ic_stopwatch_24dp,
                    label = stringResource(R.string.nodes_test_chip_tcp),
                    tint = colors.primary,
                    onClick = onTcpTest
                )
            }
            if (onRealPingTest != null) {
                HeaderTestButton(
                    iconRes = R.drawable.ic_activity_24dp,
                    label = stringResource(R.string.title_real_ping_all_server),
                    tint = colors.tertiary,
                    onClick = onRealPingTest
                )
            }
            if (onProbeTest != null) {
                HeaderTestButton(
                    iconRes = R.drawable.ic_flash_on_24dp,
                    label = stringResource(R.string.title_probe_all_nodes),
                    tint = colors.secondary,
                    onClick = onProbeTest
                )
            }
        }
        if (onToggle != null) {
            val target = if (collapsed) 0f else 180f
            var angle by remember { mutableFloatStateOf(target) }
            LaunchedEffect(target) {
                if (angle != target) {
                    animate(angle, target, animationSpec = tween(260)) { value, _ -> angle = value }
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    rememberVectorResource(R.drawable.ic_expand_more_24dp),
                    contentDescription = stringResource(
                        if (collapsed) R.string.contribution_board_expand_open else R.string.contribution_board_collapse
                    ),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .drawWithContent {
                            rotate(angle) { this@drawWithContent.drawContent() }
                        }
                )
            }
        }
    }
}

/** One of the group header's measurement buttons; the label is what tells them apart. */
@Composable
private fun HeaderTestButton(
    @DrawableRes iconRes: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            rememberVectorResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * The live badge of the node being probed: a translucent cover over that card, the running wave and
 * the downstream sample just read. It replaces the card's own content instead of pushing it, so the
 * grid never reflows while the batch moves from one node to the next.
 */
@Composable
private fun BoxScope.ProbeLiveOverlay(mbps: Double, samples: List<Double>) {
    val colors = MaterialTheme.colorScheme
    val speedText = if (mbps > 0.0) {
        stringResource(R.string.server_probe_speed_value, mbps / 8.0)
    } else {
        stringResource(R.string.connection_test_testing)
    }
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(SERVER_CARD_SHAPE)
            .background(colors.surface.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ProbeSpark(
                samples = samples,
                color = colors.primary,
                modifier = Modifier
                    .width(84.dp)
                    .height(22.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = speedText,
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                maxLines = 1
            )
        }
    }
}

/** How many samples the spark line keeps: the recent shape matters, not the whole run. */
private const val PROBE_SPARK_POINTS = 32

/**
 * The measured sample points, drawn as they arrived. There is no synthetic wave here: an empty
 * list draws nothing, and the line is only ever as long as the number of samples read off the wire.
 */
@Composable
internal fun ProbeSpark(samples: List<Double>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (samples.isEmpty()) return@Canvas
        val points = samples.takeLast(PROBE_SPARK_POINTS)
        val max = (points.maxOrNull() ?: 0.0).coerceAtLeast(1.0).toFloat()
        val slot = size.width / (PROBE_SPARK_POINTS - 1).coerceAtLeast(1)
        val offset = (PROBE_SPARK_POINTS - points.size) * slot
        val stroke = 1.8.dp.toPx()
        val path = Path()
        points.forEachIndexed { index, value ->
            val x = offset + index * slot
            val y = size.height - (value.toFloat() / max) * size.height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        val lastX = offset + (points.size - 1) * slot
        val lastY = size.height - (points.last().toFloat() / max) * size.height
        drawCircle(color = color, radius = 2.dp.toPx(), center = Offset(lastX, lastY))
    }
}

/**
 * The running batch's heartbeat: a thin wave flowing rightward while a test is in flight.
 *
 * Drawn instead of shipped as an asset, and composed only while the card is testing, so nothing
 * animates — and nothing keeps a frame clock alive — once the batch ends.
 */
@Composable
internal fun ProbeWave(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "probeWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "probeWavePhase"
    )
    Canvas(modifier = modifier) {
        val path = Path()
        val midY = size.height / 2f
        val amplitude = size.height * 0.3f
        val wavelength = (size.width / 2.4f).coerceAtLeast(1f)
        var x = 0f
        while (x <= size.width) {
            val y = midY + sin((x / wavelength) * 2f * PI.toFloat() + phase) * amplitude
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += 1.5f
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/**
 * The batch bar that sits over the node list while a test runs: the live wave, how far the batch
 * got, and a way out.
 *
 * It is a floating strip rather than a card in the list, so nothing shifts when the run starts and
 * the list is exactly as it was once the bar disappears again.
 */
@Composable
internal fun TestOverlay(
    progress: String?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProbeWave(
                color = colors.primary,
                modifier = Modifier
                    .width(56.dp)
                    .height(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.connection_test_testing) +
                    (progress?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

/**
 * The avatar text of a group card: the flag a group name usually starts with, otherwise its first
 * letter. A name that starts with a regional-indicator pair is a flag and needs both code points,
 * so the first character alone is not enough.
 */
internal fun groupAvatarText(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    val first = trimmed.codePointAt(0)
    val firstLength = Character.charCount(first)
    if (first !in 0x1F1E6..0x1F1FF) return trimmed.substring(0, firstLength).uppercase()
    // A lone regional indicator has no pair to read, so it stays a one-code-point avatar.
    if (firstLength >= trimmed.length) return trimmed.substring(0, firstLength)
    val second = trimmed.codePointAt(firstLength)
    return if (second in 0x1F1E6..0x1F1FF) {
        trimmed.substring(0, firstLength + Character.charCount(second))
    } else {
        trimmed.substring(0, firstLength)
    }
}

/** Bettbox's NullStatus, reduced to an icon and one line: shown for an empty group or a miss. */
@Composable
private fun EmptyServersState(isSearching: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SERVER_CARD_MARGIN, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(
                    if (isSearching) R.drawable.ic_search_24dp else R.drawable.ic_subscriptions_24dp
                ),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.toast_none_data),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
    }
}

@Composable
private fun LocateTargetEffect(
    target: LocateTarget?,
    rows: List<ServerRowUiModel>,
    state: LazyListState,
    onHandled: () -> Unit,
    headerItemCount: Int = 0,
) {
    if (target == null) return
    LaunchedEffect(target, rows) {
        val index = rows.indexOfFirst { it.guid == target.serverGuid }
        if (index < 0) return@LaunchedEffect
        val offset = if (index == 0) 0 else -state.layoutInfo.viewportSize.height / 3
        state.scrollToItem(index + headerItemCount, offset)
        onHandled()
    }
}

@Composable
private fun LocateTargetEffect(
    target: LocateTarget?,
    rows: List<ServerRowUiModel>,
    state: LazyGridState,
    onHandled: () -> Unit,
    headerItemCount: Int = 0,
) {
    if (target == null) return
    LaunchedEffect(target, rows) {
        val index = rows.indexOfFirst { it.guid == target.serverGuid }
        if (index < 0) return@LaunchedEffect
        val offset = if (index == 0) 0 else -state.layoutInfo.viewportSize.height / 3
        state.scrollToItem(index + headerItemCount, offset)
        onHandled()
    }
}

/**
 * One proxy as a Bettbox-style card: the name, the address line, then a footer that carries the
 * protocol, the subscription initial, the latency chip and a tick when this is the active proxy.
 * The per-row edit/share/delete buttons collapse into the single overflow action, which is what
 * Bettbox's proxy cards offer.
 *
 * [compact] is the two-column layout: the card is half as wide, so the name keeps two lines, the
 * footer shares its width through weights, and the trailing controls shrink instead of pushing the
 * text out of the card.
 *
 * [density] is the node page's card density setting; it only moves the vertical padding and the
 * minimum card height, so the type scale is the same in every density. [onLongClick] is the flat
 * list's shortcut to the same menu the trailing button opens.
 *
 * [actionsInFooter] moves that overflow button into the footer line, bottom-right, which is where
 * the reference client puts its per-card control: in a two-column grid a full-height button would
 * eat the width the name needs. [modifier] lets the grid stretch a card to the height of the card
 * beside it, so a row never shows two different card heights.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ServerListItem(
    row: ServerRowUiModel,
    isSelected: Boolean,
    compact: Boolean,
    actions: ServerRowActions,
    density: String = AppConfig.NODES_DENSITY_STANDARD,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actionsInFooter: Boolean = false,
    /** True while this exact node is the one being probed; the card carries the live badge. */
    testing: Boolean = false,
    /** Live downstream of that probe in Mbit/s (0 before the first sample). */
    testingMbps: Double = 0.0,
    /** Measured points of that probe, drawn as a real spark line. */
    testingSamples: List<Double> = emptyList(),
    /** Whether the probed cleanliness (purity) chip is shown. */
    showPurity: Boolean = true,
    /** Whether the masked address/port line is shown. */
    showAddress: Boolean = true,
    /** Whether the protocol type line is shown. */
    showType: Boolean = true,
    /** True for the group's best measured member; uses a distinct tint and badge. */
    best: Boolean = false,
) {
    // The real-connection figure wins; a TCPing value only fills the slot while nothing better
    // exists, and it is drawn in the muted colour because it proves the port, not the node.
    val tcpOnly = row.testDelayMillis == 0L && row.tcpDelayMillis != 0L
    val displayedDelay = when {
        row.testDelayMillis != 0L -> row.testDelayMillis
        row.tcpDelayMillis != 0L -> row.tcpDelayMillis
        else -> 0L
    }
    val testResult = if (displayedDelay == 0L) {
        ""
    } else {
        stringResource(R.string.server_test_delay_value, displayedDelay)
    }
    // The probe is the only test that moves traffic, so the row says which measurement it has: a
    // measured downstream, "measured but zero", or nothing yet. A delay badge alone cannot tell
    // "never tested" from "tested and slow", and that is exactly the difference the probe makes.
    val probe = row.probe
    val probeMbps = probe?.downMbps ?: 0.0
    val probeSpeedText = when {
        probe == null -> ""
        // Stored as Mbit/s because that is what the download measures; shown as M/s (MB/s) because
        // that is the number a user compares against a file transfer.
        probeMbps > 0.0 -> stringResource(R.string.server_probe_speed_value, probeMbps / 8.0)
        else -> stringResource(R.string.server_probe_speed_unknown)
    }
    val probeUnmeasured = probe == null
    val probeUnmeasuredLabel = stringResource(R.string.acc_node_probe_unmeasured)
    val selectedStateDescription = when {
        isSelected -> stringResource(R.string.acc_selected_server)
        best -> stringResource(R.string.policy_group_best_node_badge)
        else -> null
    }
    val cardColor by animateColorAsState(
        targetValue = if (best && !isSelected) {
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(durationMillis = 220),
        label = "nodeCardColor"
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            best -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 220),
        label = "nodeCardBorder"
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "nodeCardPress"
    )
    val selection = key(row.guid) { Modifier.nodeSelection(isSelected) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            // A grid card sits beside another one, so its own margin is only half of the gap the
            // two cards have to show between them.
            .padding(horizontal = if (compact) 8.dp else SERVER_CARD_MARGIN, vertical = SERVER_CARD_GAP)
            .heightIn(min = serverCardMinHeight(density))
            .clip(SERVER_CARD_SHAPE)
            .background(cardColor)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                )
            )
            .then(selection)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = cardBorder,
                shape = SERVER_CARD_SHAPE
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics {
                if (selectedStateDescription != null) {
                    stateDescription = selectedStateDescription
                }
            }
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = { actions.select(row.guid) },
                        onLongClick = onLongClick
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current
                    ) { actions.select(row.guid) }
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (compact) 12.dp else 14.dp,
                    top = serverCardVerticalPadding(density),
                    bottom = serverCardVerticalPadding(density)
                )
        ) {
        Column(Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    row.remarks,
                    modifier = Modifier.weight(1f),
                    style = if (compact) {
                        MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Paragraph)
                    } else {
                        MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Paragraph)
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.isFavorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_star_24dp),
                        contentDescription = stringResource(R.string.nodes_favorites),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (best) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.policy_group_best_node_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (showAddress && row.statistics.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    row.statistics,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(if (compact) 4.dp else 6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // The type label takes whatever width the chips beside it leave over, so a long
                // "VMess / ws / tls" is ellipsized rather than overflowing the card. When hidden,
                // an equal spacer keeps the chips right-aligned.
                if (showType) {
                    Text(
                        row.typeDescription,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorConfigType,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (row.subscriptionBadge.isNotBlank()) {
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    Box(
                        Modifier
                            .size(if (compact) 16.dp else 18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                        Alignment.Center
                    ) {
                        Text(
                            row.subscriptionBadge.uppercase(),
                            fontSize = if (compact) 9.sp else 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (isSelected) {
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    Icon(
                        painterResource(R.drawable.ic_action_done),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(if (compact) 16.dp else 18.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                            .padding(2.dp)
                    )
                }
                if (testResult.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    val latencyColor = when {
                        row.testDelayMillis < 0L -> colorPingRed
                        tcpOnly -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> colorPing
                    }
                    Text(
                        text = testResult,
                        style = MaterialTheme.typography.labelSmall,
                        color = latencyColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(latencyColor.copy(alpha = 0.14f))
                            .padding(
                                horizontal = if (compact) 6.dp else 8.dp,
                                vertical = if (compact) 1.dp else 2.dp
                            )
                    )
                }
                if (probeSpeedText.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    val speedColor = if (probeMbps > 0.0) {
                        colorPing
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = probeSpeedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = speedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(speedColor.copy(alpha = 0.14f))
                            .padding(
                                horizontal = if (compact) 6.dp else 8.dp,
                                vertical = if (compact) 1.dp else 2.dp
                            )
                    )
                } else if (probeUnmeasured) {
                    // Never probed: a dim dot occupies the same slot the speed chip will, so the
                    // row reads as "no measurement yet" instead of silently looking measured.
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    Box(
                        Modifier
                            .size(if (compact) 5.dp else 6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                            .semantics { contentDescription = probeUnmeasuredLabel }
                    )
                }
                val probePurity = probe?.purity
                if (showPurity && probePurity != null) {
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    val purityColor = when {
                        probePurity >= PURITY_GOOD -> colorPing
                        probePurity >= PURITY_FAIR -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = stringResource(R.string.node_probe_purity, probePurity),
                        style = MaterialTheme.typography.labelSmall,
                        color = purityColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(purityColor.copy(alpha = 0.14f))
                            .padding(
                                horizontal = if (compact) 6.dp else 8.dp,
                                vertical = if (compact) 1.dp else 2.dp
                            )
                    )
                }
                val probeLoss = probe?.lossPercent ?: 0
                if (probeLoss > 0) {
                    // A node that answers only part of the time is not usable, however fast it is.
                    Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                    Text(
                        text = stringResource(R.string.node_probe_loss, probeLoss),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorPingRed,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colorPingRed.copy(alpha = 0.12f))
                            .padding(
                                horizontal = if (compact) 5.dp else 7.dp,
                                vertical = 1.dp
                            )
                    )
                }
                if (actionsInFooter) {
                    Spacer(modifier = Modifier.width(2.dp))
                    IconButton(
                        onClick = { actions.more(row.guid, row.profile) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert_24dp),
                            stringResource(R.string.acc_more),
                            Modifier.size(16.dp),
                            MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (!actionsInFooter) {
            IconButton(
                onClick = { actions.more(row.guid, row.profile) },
                modifier = Modifier.size(if (compact) 32.dp else 40.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_more_vert_24dp),
                    stringResource(R.string.acc_more),
                    Modifier.size(if (compact) 18.dp else 20.dp)
                )
            }
        }
        }
        // The probe runs on one node at a time, so the live badge belongs on that card and nowhere
        // else: the list keeps its size, and the number shown is the sample just read off the wire.
        if (testing) {
            ProbeLiveOverlay(mbps = testingMbps, samples = testingSamples)
        }
    }
}

internal suspend fun PagerState.navigateToPageOptimized(
    targetPage: Int,
    animateAdjacentPage: Boolean = true
) {
    if (pageCount <= 0) return
    val target = targetPage.coerceIn(0, pageCount - 1)
    val current = settledPage.coerceIn(0, pageCount - 1)
    if (target == current) return

    if (abs(target - current) == 1 && animateAdjacentPage) {
        animateScrollToPage(target)
    } else {
        scrollToPage(target)
    }
}

/** Purity thresholds for the node card's cleanliness chip, mirroring the home IP tag. */
internal const val PURITY_GOOD = 85
internal const val PURITY_FAIR = 60
