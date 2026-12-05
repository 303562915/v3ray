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
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.vm.ManagedModeViewModel

/**
 * The region switches: which countries own a policy group, and whether QUIC is refused.
 *
 * The service switches and the outbound they point at live on the app-policy page, next to the
 * per-app routes — both answer "which traffic leaves through what", so they are read together.
 */
@Composable
fun ManagedOtherCard(
    viewModel: ManagedModeViewModel,
    title: String = stringResource(R.string.managed_mode_other),
    extraRows: @Composable ColumnScope.() -> Unit = {}
) {
    val regions by viewModel.regions.collectAsStateWithLifecycle()
    val quicBlock by viewModel.quicBlock.collectAsStateWithLifecycle()

    var showRegions by remember { mutableStateOf(false) }

    SettingsGroupCard(title = title) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_explore_24dp),
            title = stringResource(R.string.managed_regions_title),
            subtitle = stringResource(R.string.dashboard_group_nodes, regions.size),
            showChevron = true,
            onClick = { showRegions = true },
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
