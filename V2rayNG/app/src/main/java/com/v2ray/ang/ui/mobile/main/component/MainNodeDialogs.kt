package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.GroupMapItem

/**
 * Every switch that shapes the node page, in one panel: which of the two layouts the page opens
 * with, how tall a server card is, whether the group header is pinned, whether the servers the user
 * hid come back, and the way into the group visibility list.
 *
 * The layout used to be a menu toggle, which made the page's most consequential choice a one-way
 * action with no way to see the current state; here both layouts are listed with the active one
 * checked.
 */
@Composable
internal fun NodePageSettingsDialog(
    listView: Boolean,
    cardDensity: String,
    stickyHeader: Boolean,
    showHiddenServers: Boolean,
    onListViewChange: (Boolean) -> Unit,
    onCardDensityChange: (String) -> Unit,
    onStickyHeaderChange: (Boolean) -> Unit,
    onShowHiddenServersChange: (Boolean) -> Unit,
    onCollapseAll: () -> Unit,
    onExpandAll: () -> Unit,
    onOpenGroupVisibility: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nodes_page_settings)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                OptionRow(
                    labelRes = R.string.nodes_list_view,
                    selected = listView,
                    onSelect = { onListViewChange(true) }
                )
                OptionRow(
                    labelRes = R.string.nodes_view_tab,
                    selected = !listView,
                    onSelect = { onListViewChange(false) }
                )
                SectionLabel(R.string.nodes_card_density)
                OptionRow(
                    labelRes = R.string.nodes_density_loose,
                    selected = cardDensity == AppConfig.NODES_DENSITY_LOOSE,
                    onSelect = { onCardDensityChange(AppConfig.NODES_DENSITY_LOOSE) }
                )
                OptionRow(
                    labelRes = R.string.nodes_density_standard,
                    selected = cardDensity == AppConfig.NODES_DENSITY_STANDARD,
                    onSelect = { onCardDensityChange(AppConfig.NODES_DENSITY_STANDARD) }
                )
                OptionRow(
                    labelRes = R.string.nodes_density_tight,
                    selected = cardDensity == AppConfig.NODES_DENSITY_TIGHT,
                    onSelect = { onCardDensityChange(AppConfig.NODES_DENSITY_TIGHT) }
                )
                Spacer(Modifier.height(6.dp))
                SwitchRow(
                    labelRes = R.string.nodes_sticky_header,
                    checked = stickyHeader,
                    onCheckedChange = onStickyHeaderChange
                )
                SwitchRow(
                    labelRes = R.string.nodes_show_hidden,
                    checked = showHiddenServers,
                    onCheckedChange = onShowHiddenServersChange
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCollapseAll, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.nodes_collapse_all))
                    }
                    TextButton(onClick = onExpandAll, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.nodes_expand_all))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenGroupVisibility)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.nodes_group_visibility),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    // The same chevron the group headers use, turned into a "leads to another page"
                    // arrow: this row opens a dialog rather than flipping a value in place.
                    Icon(
                        painterResource(R.drawable.ic_expand_more_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(-90f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

/** One radio row of the panel: the label is the whole hit area, as in the settings screens. */
@Composable
private fun OptionRow(
    @StringRes labelRes: Int,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** One switch row of the panel; the label toggles too, not just the thumb. */
@Composable
private fun SwitchRow(
    @StringRes labelRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(labelRes),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** A group caption inside the panel; the labels below it read as one block. */
@Composable
private fun SectionLabel(@StringRes labelRes: Int) {
    Text(
        text = stringResource(labelRes),
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Which groups the node page shows.
 *
 * Hiding is a view filter: the group, its subscription and its servers stay stored, so the same
 * switch brings them back. It exists because both layouts list every group, and a subscription
 * with a dozen provider groups buries the two the user actually switches between.
 */
@Composable
internal fun GroupVisibilityDialog(
    groups: List<GroupMapItem>,
    hiddenGroupIds: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nodes_group_visibility_title)) },
        text = {
            if (groups.isEmpty()) {
                Text(stringResource(R.string.toast_none_data))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(items = groups, key = { group -> group.id }) { group ->
                        val visible = group.id !in hiddenGroupIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(group.id, visible) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = visible,
                                onCheckedChange = { onToggle(group.id, visible) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = group.remarks,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}
