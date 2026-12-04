package com.v2ray.ang.ui.mobile.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
 * The managed mode page: the switches that decide what the app writes into the core for the user.
 *
 * It is laid out like the reference client's own panel — one card of service switches, then the two
 * entries that open the region and the advanced panels — because the same three questions are being
 * asked: which apps get their own outbound, which regions get a group, and what the shared knobs do.
 */
@Composable
fun ManagedModeSettingsPage(viewModel: ManagedModeViewModel) {
    val services by viewModel.services.collectAsStateWithLifecycle()
    val regions by viewModel.regions.collectAsStateWithLifecycle()
    val target by viewModel.target.collectAsStateWithLifecycle()
    val quicBlock by viewModel.quicBlock.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()

    var showRegions by remember { mutableStateOf(false) }
    var showOther by remember { mutableStateOf(false) }
    var showTargets by remember { mutableStateOf(false) }
    // Resolved here: the summary below needs it inside a plain lambda, which cannot compose.
    val followLabel = stringResource(R.string.managed_mode_target_follow)
    val targetSummary = stringResource(
        R.string.managed_mode_target_summary,
        target.ifBlank { followLabel }
    )

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.managed_mode_hint),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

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

        SettingsGroupCard {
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
                title = stringResource(R.string.managed_mode_other),
                subtitle = targetSummary,
                showChevron = true,
                onClick = { showOther = true }
            )
        }
    }

    if (showRegions) {
        RegionGroupDialog(
            enabled = regions,
            onToggle = { preset, enabled -> viewModel.setRegion(preset, enabled) },
            onDismiss = { showRegions = false }
        )
    }

    if (showOther) {
        OtherSettingsDialog(
            target = target,
            quicBlock = quicBlock,
            onTargetClick = { showTargets = true },
            onQuicBlockChange = viewModel::setQuicBlock,
            onDismiss = { showOther = false }
        )
    }

    if (showTargets) {
        TargetDialog(
            targets = targets,
            selected = target,
            onSelect = { tag ->
                viewModel.setTarget(tag)
                showTargets = false
            },
            onDismiss = { showTargets = false }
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

/** The shared knobs: where the service rules point, and whether QUIC is refused. */
@Composable
private fun OtherSettingsDialog(
    target: String,
    quicBlock: Boolean,
    onTargetClick: () -> Unit,
    onQuicBlockChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.managed_mode_other)) },
        text = {
            Column {
                SettingsMenuItem(
                    title = stringResource(R.string.managed_mode_service_target),
                    subtitle = target.ifBlank { stringResource(R.string.managed_mode_target_follow) },
                    showChevron = true,
                    onClick = onTargetClick,
                    divider = true
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.managed_mode_quic_block),
                    checked = quicBlock,
                    onCheckedChange = onQuicBlockChange
                )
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
