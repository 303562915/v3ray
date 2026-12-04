package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.main.component.ServerGroupUiState
import com.v2ray.ang.ui.mobile.main.component.ServerRowUiModel

/**
 * One group's nodes as a sheet over the home page, the way Bettbox's profile card behaves: tapping
 * the node name opens that group's list, picking a row switches to the node and closes the sheet,
 * and the page itself never navigates away.
 *
 * The sheet is the only owner of the pending group. A dismissal leaves the selection untouched,
 * which is why nothing is written until a row is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupServersSheet(
    groupName: String,
    state: ServerGroupUiState,
    selectedGuid: String?,
    isTesting: Boolean,
    canTest: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onToggleTest: () -> Unit,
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
                        text = groupName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.dashboard_group_nodes, state.rows.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onToggleTest, enabled = canTest) {
                    Icon(
                        painter = painterResource(R.drawable.ic_stopwatch_24dp),
                        contentDescription = stringResource(R.string.dashboard_test_all),
                        tint = when {
                            isTesting -> MaterialTheme.colorScheme.primary
                            canTest -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }
            }
            // The rows are the node page's own flow, so a search left on that page still filters
            // them. Saying so is cheaper than a second unfiltered copy of every group in memory.
            if (state.isFiltered) {
                Text(
                    text = stringResource(R.string.dashboard_group_sheet_filtered),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                )
            }
            if (state.rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.dashboard_group_sheet_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    items(items = state.rows, key = { it.guid }) { row ->
                        ServerSheetRow(
                            row = row,
                            selected = row.guid == selectedGuid,
                            onClick = { onSelect(row.guid) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerSheetRow(row: ServerRowUiModel, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.remarks,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = row.statistics,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = delayLabel(row.testDelayMillis),
            style = MaterialTheme.typography.labelMedium,
            color = when {
                row.testDelayMillis < 0L -> colorPingRed
                row.testDelayMillis in 1L until 600L -> colorPing
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1
        )
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.ic_action_done),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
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
