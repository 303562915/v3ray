package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.font.FontWeight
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.v2ray.ang.enums.CountryPreset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NodePageSettingsDialog(
    cardDensity: String,
    displayMode: String,
    stickyHeader: Boolean,
    showHiddenServers: Boolean,
    nodeFilterEnabled: Boolean,
    nodeFilterActiveCount: Int,
    nodeFilterTotal: Int,
    regionCount: Int,
    showTcpButton: Boolean,
    showRealPingButton: Boolean,
    showProbeButton: Boolean,
    showPurity: Boolean,
    showAddress: Boolean,
    showType: Boolean,
    onCardDensityChange: (String) -> Unit,
    onDisplayModeChange: (String) -> Unit,
    onStickyHeaderChange: (Boolean) -> Unit,
    onShowHiddenServersChange: (Boolean) -> Unit,
    onNodeFilterChange: (Boolean) -> Unit,
    onToggleTcpButton: (Boolean) -> Unit,
    onToggleRealPingButton: (Boolean) -> Unit,
    onToggleProbeButton: (Boolean) -> Unit,
    onTogglePurity: (Boolean) -> Unit,
    onToggleAddress: (Boolean) -> Unit,
    onToggleType: (Boolean) -> Unit,
    onOpenNodeFilterRules: () -> Unit,
    onOpenRegions: () -> Unit,
    onCollapseAll: () -> Unit,
    onExpandAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            Text(
                text = stringResource(R.string.nodes_page_settings),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            SectionLabel(R.string.nodes_display_style)
            ChipRow {
                ChoiceChip(
                    label = stringResource(R.string.nodes_display_list),
                    selected = displayMode == AppConfig.NODES_DISPLAY_LIST
                ) { onDisplayModeChange(AppConfig.NODES_DISPLAY_LIST) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_display_tabs),
                    selected = displayMode == AppConfig.NODES_DISPLAY_TABS
                ) { onDisplayModeChange(AppConfig.NODES_DISPLAY_TABS) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_display_grid),
                    selected = displayMode == AppConfig.NODES_DISPLAY_GRID
                ) { onDisplayModeChange(AppConfig.NODES_DISPLAY_GRID) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_display_waterfall),
                    selected = displayMode == AppConfig.NODES_DISPLAY_WATERFALL
                ) { onDisplayModeChange(AppConfig.NODES_DISPLAY_WATERFALL) }
                // Every group as one table: name, delay and speed columns only. The card layouts
                // stay the default; this one exists to compare a long group's numbers at a glance.
                ChoiceChip(
                    label = stringResource(R.string.nodes_display_table),
                    selected = displayMode == AppConfig.NODES_DISPLAY_TABLE
                ) { onDisplayModeChange(AppConfig.NODES_DISPLAY_TABLE) }
            }
            SectionLabel(R.string.nodes_card_density)
            ChipRow {
                ChoiceChip(
                    label = stringResource(R.string.nodes_density_loose),
                    selected = cardDensity == AppConfig.NODES_DENSITY_LOOSE
                ) { onCardDensityChange(AppConfig.NODES_DENSITY_LOOSE) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_density_standard),
                    selected = cardDensity == AppConfig.NODES_DENSITY_STANDARD
                ) { onCardDensityChange(AppConfig.NODES_DENSITY_STANDARD) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_density_tight),
                    selected = cardDensity == AppConfig.NODES_DENSITY_TIGHT
                ) { onCardDensityChange(AppConfig.NODES_DENSITY_TIGHT) }
            }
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
            // The node filter decides which entries a subscription parse keeps, which is the same
            // question as the two switches above: what this page lists.
            SwitchRow(
                labelRes = R.string.settings_node_filter,
                checked = nodeFilterEnabled,
                onCheckedChange = onNodeFilterChange,
                summaryRes = R.string.settings_node_filter_summary
            )
            NavRow(
                titleRes = R.string.settings_node_filter_rules,
                trailing = "$nodeFilterActiveCount/$nodeFilterTotal",
                onClick = onOpenNodeFilterRules
            )
            SectionLabel(R.string.nodes_test_buttons)
            ChipRow {
                ChoiceChip(
                    label = stringResource(R.string.nodes_test_chip_tcp),
                    selected = showTcpButton
                ) { onToggleTcpButton(!showTcpButton) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_test_chip_real),
                    selected = showRealPingButton
                ) { onToggleRealPingButton(!showRealPingButton) }
                ChoiceChip(
                    label = stringResource(R.string.nodes_test_chip_probe),
                    selected = showProbeButton
                ) { onToggleProbeButton(!showProbeButton) }
            }
            Text(
                text = stringResource(R.string.nodes_test_buttons_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
            SwitchRow(
                labelRes = R.string.nodes_show_purity,
                checked = showPurity,
                onCheckedChange = onTogglePurity,
                summaryRes = R.string.nodes_show_purity_hint
            )
            SwitchRow(
                labelRes = R.string.nodes_show_address,
                checked = showAddress,
                onCheckedChange = onToggleAddress,
                summaryRes = R.string.nodes_show_address_hint
            )
            SwitchRow(
                labelRes = R.string.nodes_show_type,
                checked = showType,
                onCheckedChange = onToggleType,
                summaryRes = R.string.nodes_show_type_hint
            )
            // The managed mode's switches live on their own panel: eight regions is already longer
            // than this list, and they change what is stored rather than how it is drawn.
            NavRow(
                titleRes = R.string.managed_regions_title,
                trailing = regionCount.toString(),
                onClick = onOpenRegions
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
        }
    }
}

/** One horizontal line of chips: the panel no longer stacks one radio row per choice. */
@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** A selected/unselected pill; the label is the whole hit area. */
@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(text = label, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    )
}

/** One switch row of the panel; the label toggles too, not just the thumb. */
@Composable
private fun SwitchRow(
    @StringRes labelRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    @StringRes summaryRes: Int? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (summaryRes != null) {
                Text(
                    text = stringResource(summaryRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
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
 * A row that leads to another panel rather than flipping a value in place: the title, an optional
 * count, and the chevron the group cards use, turned into a "goes deeper" arrow.
 */
@Composable
private fun NavRow(
    @StringRes titleRes: Int,
    trailing: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(titleRes),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
        }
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

@Composable
internal fun RegionGroupDialog(
    enabled: Set<CountryPreset>,
    onToggle: (CountryPreset, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.managed_regions_title)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(items = CountryPreset.entries.toList(), key = { it.name }) { preset ->
                    SwitchRow(
                        labelRes = preset.labelRes,
                        checked = preset in enabled,
                        onCheckedChange = { checked -> onToggle(preset, checked) }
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