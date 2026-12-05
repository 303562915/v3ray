package com.v2ray.ang.ui.mobile.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.handler.ManagedServiceCatalog
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.vm.ManagedModeViewModel

/**
 * The managed mode, as two cards the general settings page drops straight into its own scroll.
 *
 * Splitting it this way keeps the grouping the reference client uses — one card of service switches,
 * then the shared knobs — without asking for another page in between: both cards are read and
 * changed in place, and only the two pickers that cannot fit on a row open a dialog.
 */
@Composable
fun ManagedServiceSwitchCard(viewModel: ManagedModeViewModel) {
    val services by viewModel.services.collectAsStateWithLifecycle()

    SettingsGroupCard(title = stringResource(R.string.managed_mode_services)) {
        ManagedServiceCatalog.services.forEachIndexed { index, service ->
            SettingsSwitchItem(
                title = service.name,
                checked = service.id in services,
                onCheckedChange = { enabled -> viewModel.setService(service.id, enabled) },
                divider = index != ManagedServiceCatalog.services.lastIndex
            )
        }
    }
}

/**
 * The shared managed knobs: which regions own a policy group, where the service rules point, and
 * whether QUIC is refused. [extraRows] lets the caller append rows of its own to the same card, so
 * the page keeps one card for "the rest" instead of stacking another one.
 */
@Composable
fun ManagedOtherCard(
    viewModel: ManagedModeViewModel,
    title: String = stringResource(R.string.managed_mode_other),
    extraRows: @Composable ColumnScope.() -> Unit = {}
) {
    val regions by viewModel.regions.collectAsStateWithLifecycle()
    val target by viewModel.target.collectAsStateWithLifecycle()
    val quicBlock by viewModel.quicBlock.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()

    var showRegions by remember { mutableStateOf(false) }
    var showOther by remember { mutableStateOf(false) }
    // Resolved here: the summary below needs it inside a plain lambda, which cannot compose.
    val followLabel = stringResource(R.string.managed_mode_target_follow)
    val targetSummary = stringResource(
        R.string.managed_mode_target_summary,
        target.ifBlank { followLabel }
    )

    SettingsGroupCard(title = title) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_explore_24dp),
            title = stringResource(R.string.managed_regions_title),
            subtitle = stringResource(R.string.dashboard_group_nodes, regions.size),
            showChevron = true,
            onClick = { showRegions = true },
            divider = true
        )
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_settings_24dp),
            title = stringResource(R.string.managed_mode_service_target),
            subtitle = targetSummary,
            showChevron = true,
            onClick = { showOther = true },
            divider = true
        )
        SettingsSwitchItem(
            title = stringResource(R.string.managed_mode_quic_block),
            checked = quicBlock,
            onCheckedChange = viewModel::setQuicBlock,
            divider = true
        )
        extraRows()
    }

    if (showRegions) {
        RegionGroupDialog(
            enabled = regions,
            onToggle = { preset, enabled -> viewModel.setRegion(preset, enabled) },
            onDismiss = { showRegions = false }
        )
    }

    if (showOther) {
        // The target is the only thing the dialog still holds: QUIC moved onto the card above.
        TargetDialog(
            targets = targets,
            selected = target,
            onSelect = { tag ->
                viewModel.setTarget(tag)
                showOther = false
            },
            onDismiss = { showOther = false }
        )
    }
}

/** The region switches: one switch per preset, and the note the reference client puts above them. */
@Composable
private fun RegionGroupDialog(
    enabled: Set<CountryPreset>,
    onToggle: (CountryPreset, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.managed_regions_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.managed_regions_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(items = CountryPreset.entries.toList(), key = { it.name }) { preset ->
                        SettingsSwitchItem(
                            title = stringResource(preset.labelRes),
                            checked = preset in enabled,
                            onCheckedChange = { on -> onToggle(preset, on) }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } }
    )
}

/** The outbound picker: the built-in `proxy` first, then every node and policy group by name. */
@Composable
private fun TargetDialog(
    targets: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val followLabel = stringResource(R.string.managed_mode_target_follow)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.managed_mode_service_target)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item(key = "follow") {
                    SettingsMenuItem(
                        title = followLabel,
                        subtitle = selected.takeIf { it.isNotBlank() },
                        showChevron = selected.isBlank(),
                        onClick = { onSelect("") },
                        divider = true
                    )
                }
                items(items = targets, key = { it }) { tag ->
                    SettingsMenuItem(
                        title = tag,
                        showChevron = tag == selected,
                        onClick = { onSelect(tag) }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } }
    )
}
