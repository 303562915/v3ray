package com.v2ray.ang.ui.mobile.dashboard

import androidx.annotation.DrawableRes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.DashboardGroupMember
import com.v2ray.ang.dto.bestDashboardGroupMember
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.mobile.main.TestMode
import com.v2ray.ang.ui.mobile.compose.FlagIcon
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.main.component.PURITY_FAIR
import com.v2ray.ang.ui.mobile.main.component.PURITY_GOOD
import com.v2ray.ang.ui.mobile.main.component.TABLE_DELAY_WIDTH
import com.v2ray.ang.ui.mobile.main.component.TABLE_EDGE_PADDING
import com.v2ray.ang.ui.mobile.main.component.TABLE_PURITY_WIDTH
import com.v2ray.ang.ui.mobile.main.component.TABLE_SPEED_WIDTH
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The policy picker, opened from the status card the way Bettbox opens its proxy sheet.
 *
 * The chips are the policy groups: tapping one makes that group the exit, and its balancer keeps
 * choosing the lowest-latency member on its own interval. Below the chips are that group's members —
 * tapping one pins the exit to that node, which is what Bettbox does when a member is chosen inside
 * a computed group. Members are resolved on demand and dropped with the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun GroupServersSheet(
    groups: List<DashboardGroupEntry>,
    group: DashboardGroupEntry,
    members: List<DashboardGroupMember>?,
    selectedGuid: String?,
    refreshing: Boolean,
    isTesting: Boolean,
    showTcpTest: Boolean,
    showRealPingTest: Boolean,
    showProbeTest: Boolean,
    onCancelTest: () -> Unit,
    onDismiss: () -> Unit,
    onSelectGroup: (DashboardGroupEntry) -> Unit,
    onSelectMember: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRefresh: () -> Unit,
    onTest: (TestMode) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val gridState = rememberLazyGridState()
    val tableState = rememberLazyListState()
    // The sheet lists exactly the members the node page lists, so it follows that page's display
    // style: with the table layout chosen there, the members arrive as the same three columns
    // instead of cards. Read once per opening — the two pages are never on screen together.
    val tableLayout = remember {
        runCatching { SettingsManager.nodesDisplayMode() }
            .getOrDefault(AppConfig.NODES_DISPLAY_GRID) == AppConfig.NODES_DISPLAY_TABLE
    }
    // Same switch as the node page: a table whose purity column was turned off there stays two
    // measured columns here instead of showing an empty one.
    val showPurity = remember {
        runCatching { MmkvManager.decodeSettingsBool(AppConfig.PREF_NODE_SHOW_PURITY, true) }
            .getOrDefault(true)
    }

    val bestGuid = remember(members) { members?.let(::bestDashboardGroupMember)?.guid }

    // Where the member list should land when it appears: the selected member when one is pinned,
    // otherwise the best measured member (fastest recorded speed, falling back to lowest delay).
    // A group with no measurement yet stays at the top.
    val focusMember = remember(members, selectedGuid, bestGuid) {
        val list = members ?: return@remember -1
        val pinned = list.indexOfFirst { it.guid == selectedGuid }
        if (pinned >= 0) {
            pinned
        } else {
            list.indexOfFirst { it.guid == bestGuid }.takeIf { it >= 0 } ?: -1
        }
    }
    // Keyed on the index as well as the list, so switching to a group whose best member sits at the
    // same position still re-centres instead of inheriting the previous scroll offset.
    LaunchedEffect(focusMember, members?.size, tableLayout) {
        if (focusMember >= 0) {
            if (tableLayout) {
                // The table keeps its column header as the first item.
                tableState.animateScrollToItem(focusMember + 1)
            } else {
                gridState.animateScrollToItem(focusMember)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (group.countryCode != null) {
                            FlagIcon(
                                code = group.countryCode,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val statsText = buildList {
                        add(stringResource(R.string.dashboard_group_nodes, group.nodeCount))
                        if (group.delayMillis > 0L) add(delayLabel(group.delayMillis))
                        if (group.downMbps > 0.0) {
                            add(stringResource(R.string.server_probe_speed_value, group.downMbps / 8.0))
                        }
                    }.joinToString(" · ")
                    Text(
                        text = statsText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (isTesting) {
                    TextButton(onClick = onCancelTest) { Text(stringResource(R.string.action_cancel)) }
                } else if (group.canTest) {
                    if (showTcpTest) {
                        SheetTestButton(
                            iconRes = R.drawable.ic_stopwatch_24dp,
                            label = stringResource(R.string.nodes_test_chip_tcp)
                        ) { onTest(TestMode.TCP) }
                    }
                    if (showRealPingTest) {
                        SheetTestButton(
                            iconRes = R.drawable.ic_activity_24dp,
                            label = stringResource(R.string.title_real_ping_all_server)
                        ) { onTest(TestMode.REAL_PING) }
                    }
                    if (showProbeTest) {
                        SheetTestButton(
                            iconRes = R.drawable.ic_flash_on_24dp,
                            label = stringResource(R.string.title_probe_all_nodes)
                        ) { onTest(TestMode.PROBE) }
                    }
                }
                // Re-pulls the subscription these members come from; the members behind the group
                // are rebuilt from the refreshed profiles, so one tap after a provider update is
                // enough. Updating all subscriptions stays on the subscriptions page.
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_cloud_download_24dp),
                            contentDescription = stringResource(R.string.dashboard_update_subscriptions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (groups.isNotEmpty()) {
                GroupTabStrip(
                    groups = groups,
                    selectedId = group.id,
                    onSelect = onSelectGroup,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            when {
                members == null -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MEMBER_AREA_HEIGHT),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                members.isEmpty() -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MEMBER_AREA_HEIGHT),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_group_sheet_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> if (tableLayout) {
                    MemberTable(
                        members = members,
                        selectedGuid = selectedGuid,
                        bestGuid = bestGuid,
                        onSelect = onSelectMember,
                        onToggleFavorite = onToggleFavorite,
                        state = tableState,
                        showPurity = showPurity
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(MIN_MEMBER_CARD_WIDTH),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(MEMBER_AREA_HEIGHT),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items = members, key = { it.guid }) { member ->
                            MemberCard(
                                name = member.name,
                                delayMillis = member.delayMillis,
                                downMbps = member.downMbps,
                                selected = member.guid == selectedGuid,
                                best = member.guid == bestGuid,
                                favorite = member.favorite,
                                onClick = { onSelectMember(member.guid) },
                                onToggleFavorite = { onToggleFavorite(member.guid) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The policy groups as YouTube's top navigation: one grey capsule with a hairline pink outline sits
 * behind the current tab, is exactly as wide as that tab's label, and slides to whichever tab is
 * picked next. The other tabs carry no background, border or rounded box — only the label.
 *
 * The capsule is a layer behind the labels, placed from the box each label reports, so it keeps
 * following while the strip scrolls sideways and never needs a fixed slot per group.
 */
@Composable
private fun GroupTabStrip(
    groups: List<DashboardGroupEntry>,
    selectedId: String?,
    onSelect: (DashboardGroupEntry) -> Unit,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    // Label boxes in strip coordinates; a label reports a new box only when its size or place moves.
    val boxes = remember { mutableStateMapOf<String, Rect>() }
    val capsuleX = remember { Animatable(0f) }
    val capsuleWidth = remember { Animatable(0f) }
    // False until the capsule has been placed once, which seeds it without a slide from the edge.
    var anchored by remember { mutableStateOf(false) }
    // Width of the visible strip; measured before the scroll so it is the viewport, not the content.
    var viewportWidth by remember { mutableStateOf(0) }

    val target = selectedId?.let { boxes[it] }
    LaunchedEffect(target, viewportWidth) {
        val box = target ?: return@LaunchedEffect
        if (!anchored) {
            capsuleX.snapTo(box.left)
            capsuleWidth.snapTo(box.width)
            anchored = true
        } else {
            launch {
                capsuleX.animateTo(
                    targetValue = box.left,
                    animationSpec = tween(TAB_SLIDE_MS, easing = FastOutSlowInEasing)
                )
            }
            launch {
                capsuleWidth.animateTo(
                    targetValue = box.width,
                    animationSpec = tween(TAB_SLIDE_MS, easing = FastOutSlowInEasing)
                )
            }
        }
        // A strip wider than the sheet has to show the tab it just moved to, otherwise the capsule
        // can slide to a tab nobody can see.
        if (viewportWidth > 0) {
            val left = box.left.roundToInt()
            val right = box.right.roundToInt()
            when {
                left < scrollState.value -> scrollState.animateScrollTo(left)
                right > scrollState.value + viewportWidth ->
                    scrollState.animateScrollTo(right - viewportWidth)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .onSizeChanged { viewportWidth = it.width }
            .horizontalScroll(scrollState)
    ) {
        // The capsule is drawn as its own layer rather than a Material background: the fill is a
        // diagonal gradient built from the capsule's own size and the outline is a 1 dp stroke
        // inset by half its width, so the ends stay clean half-rounds. It reports a zero size to
        // the layout, so it never stretches the strip.
        Box(
            modifier = Modifier
                .floatingLayer()
                .offset { IntOffset(capsuleX.value.roundToInt(), 0) }
                .width(with(density) { capsuleWidth.value.toDp() })
                .height(TAB_CAPSULE_HEIGHT)
                .alpha(if (anchored) 1f else 0f)
                .drawWithCache {
                    val radius = size.height / 2f
                    val stroke = TAB_OUTLINE_WIDTH.toPx()
                    val corner = CornerRadius(radius, radius)
                    // Corner-to-corner base: most pink at the top-left, fading into the grey base.
                    val diagonal = Brush.linearGradient(
                        *TAB_GRADIENT_STOPS,
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                    // A second wash along the top edge keeps the whole upper side pink instead of
                    // letting the right end fall straight back to grey; it fades out before the
                    // bottom so the lower half stays the flat light grey.
                    val topWash = Brush.verticalGradient(
                        0f to TAB_TOP_PINK.copy(alpha = 0.7f),
                        1f to TAB_TOP_PINK.copy(alpha = 0f),
                        endY = size.height * 0.62f
                    )
                    onDrawBehind {
                        drawRoundRect(
                            brush = diagonal,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            brush = topWash,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = TAB_CAPSULE_OUTLINE,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(
                                (size.width - stroke).coerceAtLeast(0f),
                                (size.height - stroke).coerceAtLeast(0f)
                            ),
                            cornerRadius = CornerRadius(radius - stroke / 2f, radius - stroke / 2f),
                            style = Stroke(width = stroke)
                        )
                    }
                }
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(TAB_GAP),
            verticalAlignment = Alignment.CenterVertically
        ) {
            groups.forEach { entry ->
                GroupTab(
                    entry = entry,
                    selected = entry.id == selectedId,
                    onMeasured = { boxes[entry.id] = it },
                    onClick = { onSelect(entry) }
                )
            }
        }
    }
}

/**
 * Keeps a decorative layer out of the parent's measurement: it still draws at its real size, but
 * reports 0 × 0, so the strip is sized by the labels alone.
 */
private fun Modifier.floatingLayer(): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(0, 0) { placeable.place(0, 0) }
}

/** One tab: just the label, drawn over the moving capsule that the strip owns. */
@Composable
private fun GroupTab(
    entry: DashboardGroupEntry,
    selected: Boolean,
    onMeasured: (Rect) -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .height(TAB_CAPSULE_HEIGHT)
            .onGloballyPositioned { onMeasured(it.boundsInParent()) }
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = TAB_SIDE_PADDING),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry.countryCode != null) {
            FlagIcon(
                code = entry.countryCode,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = entry.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) TAB_LABEL_SELECTED else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (entry.nodeCount > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = entry.nodeCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) TAB_LABEL_SELECTED.copy(alpha = 0.6f) else colors.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * YouTube's current-tab look, taken from its top navigation: a pink-to-grey gradient inside a 1 dp
 * #FF91A8 outline, with a black bold label. The colours are fixed on purpose — the request
 * reproduces a specific look, not the theme's accent — so they do not go through [MaterialTheme];
 * an unselected label keeps the themed colour so it stays readable in dark.
 *
 * The fill is two layers: a corner-to-corner gradient that is most pink at the top-left, plus a
 * vertical wash that keeps the whole top edge pink. Both are built per capsule size in the draw
 * pass, because their end points follow the capsule's own width and height.
 */

/** The pink the capsule starts from; used by both the diagonal stops and the top wash. */
private val TAB_TOP_PINK = Color(0xFFF5DDE3)

private val TAB_GRADIENT_STOPS: Array<Pair<Float, Color>> = arrayOf(
    0f to Color(0xFFF5DDE3),
    0.45f to Color(0xFFF5EDF0),
    1f to Color(0xFFF2F2F2)
)
private val TAB_CAPSULE_OUTLINE = Color(0xFFFF91A8)
private val TAB_LABEL_SELECTED = Color(0xFF0F0F0F)

/** Capsule height; taller than the label so the fill reads as a container, not a highlighted word. */
private val TAB_CAPSULE_HEIGHT = 38.dp

/** Clear space between the label and the capsule edge. */
private val TAB_SIDE_PADDING = 18.dp

/** Gap between two neighbouring tabs, narrow like the reference strip. */
private val TAB_GAP = 6.dp

private val TAB_OUTLINE_WIDTH = 1.dp

/** Travel time of the capsule between two tabs. */
private const val TAB_SLIDE_MS = 260

/** Narrowest a member card may get; the grid then fits as many columns as the sheet allows. */
private val MIN_MEMBER_CARD_WIDTH = 158.dp

/** Fixed height of the member area, so the sheet never resizes with how many nodes a group has. */
private val MEMBER_AREA_HEIGHT = 300.dp

/**
 * Bettbox's proxy card, in Compose: the name takes up to two lines, the delay sits on the second
 * row, and the chosen card is filled with a tinted accent plus a hairline instead of a bare tick.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MemberCard(
    name: String,
    delayMillis: Long,
    downMbps: Double,
    selected: Boolean,
    best: Boolean = false,
    favorite: Boolean = false,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val accent = if (selected) colors.primary else colors.tertiary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .clip(shape)
            .background(
                when {
                    selected -> colors.primary.copy(alpha = 0.16f)
                    best -> colors.tertiary.copy(alpha = 0.12f)
                    else -> colors.surfaceContainerHigh
                }
            )
            .then(
                when {
                    selected -> Modifier.border(1.dp, colors.primary.copy(alpha = 0.5f), shape)
                    best -> Modifier.border(1.dp, colors.tertiary.copy(alpha = 0.5f), shape)
                    else -> Modifier
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onToggleFavorite)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    selected -> colors.primary
                    best -> colors.tertiary
                    else -> colors.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (favorite) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_star_24dp),
                    contentDescription = stringResource(R.string.nodes_favorites),
                    tint = colors.tertiary,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (best) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.policy_group_best_node_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = delayLabel(delayMillis),
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    delayMillis < 0L -> colorPingRed
                    delayMillis in 1L until 600L -> colorPing
                    else -> colors.onSurfaceVariant
                },
                maxLines = 1
            )
            if (downMbps > 0.0) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.server_probe_speed_value, downMbps / 8.0),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorPing,
                    maxLines = 1
                )
            }
            if (selected) {
                Spacer(Modifier.weight(1f))
                Icon(
                    painter = painterResource(R.drawable.ic_action_done),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * The member list in the table style of the node page: a name column plus the two measured columns,
 * drawn with the same widths and the same colours, so one node reads identically wherever it is
 * listed. Tapping a row pins the exit to that node; the sheet has no per-node menu, which is what
 * makes a bare three-column row enough here.
 */
@Composable
private fun MemberTable(
    members: List<DashboardGroupMember>,
    selectedGuid: String?,
    bestGuid: String?,
    onSelect: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    state: LazyListState,
    showPurity: Boolean = true,
) {
    LazyColumn(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .height(MEMBER_AREA_HEIGHT),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
    ) {
        // The header is an item, so it scrolls with the members rather than floating over them.
        item(key = "member-table-header") { MemberTableHeader(showPurity = showPurity) }
        listItems(items = members, key = { it.guid }) { member ->
            MemberTableRow(
                member = member,
                selected = member.guid == selectedGuid,
                best = member.guid == bestGuid,
                onClick = { onSelect(member.guid) },
                onToggleFavorite = { onToggleFavorite(member.guid) },
                showPurity = showPurity
            )
        }
    }
}

/** The column titles, matching the node page's table header. */
@Composable
private fun MemberTableHeader(showPurity: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // A faint wash rather than a container colour: the sheet's own background is already
            // the low container, so a second one would not separate the titles from the rows.
            .background(colors.onSurface.copy(alpha = 0.04f))
            .padding(
                start = TABLE_EDGE_PADDING,
                end = TABLE_EDGE_PADDING,
                top = 6.dp,
                bottom = 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MemberTableCell(
            text = stringResource(R.string.nodes_table_name),
            modifier = Modifier.weight(1f),
            color = colors.onSurfaceVariant,
            alignEnd = false
        )
        MemberTableCell(
            text = stringResource(R.string.nodes_table_delay),
            modifier = Modifier.width(TABLE_DELAY_WIDTH),
            color = colors.onSurfaceVariant
        )
        MemberTableCell(
            text = stringResource(R.string.nodes_table_speed),
            modifier = Modifier.width(TABLE_SPEED_WIDTH),
            color = colors.onSurfaceVariant
        )
        if (showPurity) {
            MemberTableCell(
                text = stringResource(R.string.nodes_table_purity),
                modifier = Modifier.width(TABLE_PURITY_WIDTH),
                color = colors.onSurfaceVariant
            )
        }
    }
}

/** One member row: name, delay, speed and purity, with the selected row tinted as on the node page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MemberTableRow(
    member: DashboardGroupMember,
    selected: Boolean,
    best: Boolean = false,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit = {},
    showPurity: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val delayColor = when {
        member.delayMillis < 0L -> colorPingRed
        member.delayMillis in 1L until 600L -> colorPing
        else -> colors.onSurfaceVariant
    }
    val speedText = if (member.downMbps > 0.0) {
        stringResource(R.string.server_probe_speed_value, member.downMbps / 8.0)
    } else {
        "—"
    }
    val dividerColor = colors.outlineVariant.copy(alpha = 0.4f)
    val rowColor = when {
        selected -> colors.primary.copy(alpha = 0.12f)
        best -> colors.tertiary.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowColor)
            .combinedClickable(onClick = onClick, onLongClick = onToggleFavorite)
            .drawBehind {
                if (best) {
                    drawRect(
                        color = colors.tertiary.copy(alpha = 0.85f),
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
        if (member.favorite) {
            Icon(
                painter = painterResource(R.drawable.ic_star_24dp),
                contentDescription = stringResource(R.string.nodes_favorites),
                tint = colors.tertiary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = member.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                selected -> colors.primary
                best -> colors.tertiary
                else -> colors.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        MemberTableCell(
            text = delayLabel(member.delayMillis),
            modifier = Modifier.width(TABLE_DELAY_WIDTH),
            color = delayColor
        )
        MemberTableCell(
            text = speedText,
            modifier = Modifier.width(TABLE_SPEED_WIDTH),
            color = if (member.downMbps > 0.0) colorPing else colors.onSurfaceVariant
        )
        if (showPurity) {
            val purity = member.purity
            val purityText = if (purity != null) {
                stringResource(R.string.node_probe_purity, purity)
            } else {
                "—"
            }
            MemberTableCell(
                text = purityText,
                modifier = Modifier.width(TABLE_PURITY_WIDTH),
                color = when {
                    purity == null -> colors.onSurfaceVariant
                    purity >= PURITY_GOOD -> colorPing
                    purity >= PURITY_FAIR -> colors.tertiary
                    else -> colors.onSurfaceVariant
                }
            )
        }
    }
}

/** One cell of the member table; the measured columns end-align with their titles. */
@Composable
private fun MemberTableCell(
    text: String,
    modifier: Modifier,
    color: Color,
    alignEnd: Boolean = true,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start
    )
}

/** Same reading as the node cards: a dash means untested, a negative value means timed out. */
@Composable
private fun delayLabel(millis: Long): String = when {
    millis == 0L -> "—"
    millis < 0L -> stringResource(R.string.dashboard_timeout)
    else -> stringResource(R.string.server_test_delay_value, millis)
}

/** One measurement button of the sheet header; the label is what tells the three apart. */
@Composable
private fun SheetTestButton(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(colors.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = colors.primary,
            modifier = Modifier.size(17.dp)
        )
    }
}
