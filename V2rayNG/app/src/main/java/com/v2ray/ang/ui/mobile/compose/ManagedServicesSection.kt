package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.handler.ManagedServiceCatalog
import com.v2ray.ang.vm.ManagedModeViewModel

/**
 * The managed mode's built-in services, as a dialog rather than a block on the page.
 *
 * A service is routed by domain while an app policy is routed by package, but both answer the same
 * question — which traffic leaves through which outbound. The list is long and set once, so it stays
 * behind one row on the app-policy page and unfolds here instead of pushing the route map down.
 *
 * Each row is one service; the last row is the outbound they all point at, which opens its own
 * picker.
 */
@Composable
fun ManagedServicesDialog(
    viewModel: ManagedModeViewModel,
    onDismiss: () -> Unit
) {
    val enabledServices by viewModel.services.collectAsStateWithLifecycle()
    val target by viewModel.target.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    var showTargetPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.managed_mode_services)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.managed_mode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(items = ManagedServiceCatalog.services, key = { it.id }) { service ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable {
                                    viewModel.setService(service.id, service.id !in enabledServices)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = service.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            // The row is the toggle; the switch only draws the state.
                            Switch(
                                checked = service.id in enabledServices,
                                onCheckedChange = null,
                                modifier = Modifier.scale(0.7f),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                                    checkedTrackColor = MaterialTheme.colorScheme.secondary
                                )
                            )
                        }
                    }
                    item(key = "target") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable { showTargetPicker = true }
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.managed_mode_service_target),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = stringResource(
                                        R.string.managed_mode_target_summary,
                                        target.ifBlank {
                                            stringResource(R.string.managed_mode_target_follow)
                                        }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = stringResource(R.string.action_ok),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } }
    )

    if (showTargetPicker) {
        ManagedServiceTargetDialog(
            targets = targets,
            selected = target,
            onSelect = { tag ->
                viewModel.setTarget(tag)
                showTargetPicker = false
            },
            onDismiss = { showTargetPicker = false }
        )
    }
}

/** 跟随当前选择 first, then every node and policy group by name. */
@Composable
private fun ManagedServiceTargetDialog(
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect("") }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = followLabel, modifier = Modifier.weight(1f))
                        if (selected.isBlank()) {
                            Text(
                                text = stringResource(R.string.action_ok),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                items(items = targets, key = { it }) { tag ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(tag) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = tag, modifier = Modifier.weight(1f))
                        if (tag == selected) {
                            Text(
                                text = stringResource(R.string.action_ok),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } }
    )
}
