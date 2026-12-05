package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.DashboardGroupMember
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed

/**
 * The policy picker, opened from the status card the way Bettbox opens its proxy sheet.
 *
 * The chips are the policy groups: tapping one makes that group the exit, and its balancer keeps
 * choosing the fastest member on its own interval. Below the chips are that group's members —
 * tapping one pins the exit to that node, which is what Bettbox does when a member is chosen inside
 * a computed group. Members are resolved on demand and dropped with the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupServersSheet(
    groups: List<DashboardGroupEntry>,
    group: DashboardGroupEntry,
    members: List<DashboardGroupMember>?,
    selectedGuid: String?,
    refreshing: Boolean,
    onDismiss: () -> Unit,
    onSelectGroup: (DashboardGroupEntry) -> Unit,
    onSelectMember: (String) -> Unit,
    onOpenNodes: () -> Unit,
    onRefresh: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.dashboard_group_nodes, group.nodeCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                // Pulls the subscriptions again; the groups (and their members) are rebuilt from
                // the refreshed profiles, so one tap after a provider update is enough.
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh_24dp),
                            contentDescription = stringResource(R.string.dashboard_update_subscriptions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenNodes)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_groups_all),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_expand_more_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .size(16.dp)
                    )
                }
            }

            if (groups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groups.forEach { entry ->
                        GroupChip(
                            entry = entry,
                            selected = entry.id == group.id,
                            onClick = { onSelectGroup(entry) }
                        )
                    }
                }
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

                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(MIN_MEMBER_CARD_WIDTH),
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
                            selected = member.guid == selectedGuid,
                            onClick = { onSelectMember(member.guid) },
                        )
                    }
                }
            }
        }
    }
}

/** One policy group as a capsule; the selected one is filled with the accent colour. */
@Composable
private fun GroupChip(
    entry: DashboardGroupEntry,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.surfaceContainerHigh)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = entry.preset?.let { "${it.flag} ${entry.name}" } ?: entry.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimary else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (entry.nodeCount > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = entry.nodeCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.onPrimary.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (entry.preset != null) {
            Icon(
                painter = painterResource(R.drawable.ic_add_24dp),
                contentDescription = stringResource(R.string.dashboard_add_widget_hint),
                tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(14.dp)
            )
        }
    }
}

/** Narrowest a member card may get; the grid then fits as many columns as the sheet allows. */
private val MIN_MEMBER_CARD_WIDTH = 158.dp

/** Fixed height of the member area, so the sheet never resizes with how many nodes a group has. */
private val MEMBER_AREA_HEIGHT = 300.dp

/**
 * Bettbox's proxy card, in Compose: the name takes up to two lines, the delay sits on the second
 * row, and the chosen card is filled with a tinted accent plus a hairline instead of a bare tick.
 */
@Composable
private fun MemberCard(
    name: String,
    delayMillis: Long,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .clip(shape)
            .background(
                if (selected) colors.primary.copy(alpha = 0.16f) else colors.surfaceContainerHigh
            )
            .then(
                if (selected) Modifier.border(1.dp, colors.primary.copy(alpha = 0.5f), shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) colors.primary else colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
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

/** Same reading as the node cards: a dash means untested, a negative value means timed out. */
@Composable
private fun delayLabel(millis: Long): String = when {
    millis == 0L -> "—"
    millis < 0L -> stringResource(R.string.dashboard_timeout)
    else -> stringResource(R.string.server_test_delay_value, millis)
}
