package com.v2ray.ang.ui.mobile

import android.content.Intent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.v2ray.ang.R
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppPolicyRouteMapCard
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.ConfirmDialog
import com.v2ray.ang.ui.mobile.compose.ItemDivider
import com.v2ray.ang.ui.mobile.compose.ManagedServicesDialog
import com.v2ray.ang.ui.mobile.compose.NavigationBarsBottomPadding
import com.v2ray.ang.ui.mobile.compose.ReorderableListItem
import com.v2ray.ang.ui.mobile.compose.colorConfigType
import com.v2ray.ang.ui.mobile.compose.resolvedOutboundTag
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.vm.AppPolicyViewModel
import com.v2ray.ang.vm.ManagedModeViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

class AppPolicyActivity : BaseComponentActivity() {

    private val viewModel: AppPolicyViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        viewModel.reload()
    }

    @Composable
    override fun ScreenContent() {
        val policies by viewModel.policies.collectAsStateWithLifecycle()
        val runtimeReady by viewModel.runtimeReady.collectAsStateWithLifecycle()
        val knownOutboundTags by viewModel.knownOutboundTags.collectAsStateWithLifecycle()
        val appIcons by viewModel.appIcons.collectAsStateWithLifecycle()
        val targetStatus by viewModel.targetStatus.collectAsStateWithLifecycle()
        // The managed mode's service switches live on this page too: routing a domain and routing a
        // package are the same picture, so both are read and changed in one place.
        val managedViewModel: ManagedModeViewModel = viewModel()

        // Only the packages the map can show are resolved, and the view model cancels the previous
        // load when the list changes.
        LaunchedEffect(policies) {
            viewModel.loadAppIcons(policies.flatMap { it.packages.orEmpty() })
            viewModel.refreshTargetStatus(policies.map { it.resolvedOutboundTag() })
        }

        AppPolicyScreen(
            policies = policies,
            runtimeReady = runtimeReady,
            knownOutboundTags = knownOutboundTags,
            appIcons = appIcons,
            targetStatus = targetStatus,
            managedViewModel = managedViewModel,
            onBackClick = { finish() },
            onAddClick = { startActivity(Intent(this, AppPolicyEditActivity::class.java)) },
            onEditClick = { position ->
                startActivity(Intent(this, AppPolicyEditActivity::class.java).putExtra("position", position))
            },
            onEnabledChange = { position, enabled -> viewModel.setEnabled(position, enabled) },
            onOutboundChange = { position, tag -> viewModel.setOutboundTag(position, tag) },
            onMove = { from, to -> viewModel.move(from, to) },
            onApplyRuntimeMode = { viewModel.applyRuntimeMode() }
        )
    }
}

@Composable
fun AppPolicyScreen(
    policies: List<AppPolicyItem>,
    runtimeReady: Boolean,
    knownOutboundTags: Set<String>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    managedViewModel: ManagedModeViewModel,
    onBackClick: () -> Unit,
    onAddClick: () -> Unit,
    onEditClick: (Int) -> Unit,
    onEnabledChange: (Int, Boolean) -> Unit,
    onOutboundChange: (Int, String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onApplyRuntimeMode: () -> Unit
) {
    val lazyListState = rememberLazyListState()
    var selectedPolicyId by remember { mutableStateOf<String?>(null) }
    var filterTag by remember { mutableStateOf<String?>(null) }
    val visiblePolicies = if (filterTag.isNullOrBlank()) {
        policies
    } else {
        policies.filter { it.resolvedOutboundTag() == filterTag }
    }
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // The list starts with non-policy content, so map stable keys back to policy indices.
        val fromIndex = policies.indexOfFirst { it.id == from.key }
        val toIndex = policies.indexOfFirst { it.id == to.key }
        onMove(fromIndex, toIndex)
    }
    var showRuntimeConfirm by rememberSaveable { mutableStateOf(false) }
    // The managed services are a long, set-once list: one row summarises them and the dialog holds
    // the switches, so the route map stays the first thing on the page.
    var showServices by remember { mutableStateOf(false) }
    val enabledServices by managedViewModel.services.collectAsStateWithLifecycle()
    val serviceTarget by managedViewModel.target.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.app_policy_title),
                onBackClick = onBackClick,
                actions = {
                    IconButton(onClick = onAddClick) {
                        Icon(
                            painterResource(R.drawable.ic_add_24dp),
                            contentDescription = stringResource(R.string.app_policy_add)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScrollbar(lazyListState),
            contentPadding = NavigationBarsBottomPadding()
        ) {
            if (!runtimeReady) {
                item(key = "runtime") {
                    RuntimeModeCard(onApply = { showRuntimeConfirm = true })
                }
            }
            item(key = "hint") {
                Text(
                    text = stringResource(R.string.app_policy_list_order_tip),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            item(key = "managed_services") {
                ManagedServicesRow(
                    enabledCount = enabledServices.size,
                    target = serviceTarget,
                    onClick = { showServices = true }
                )
            }
            if (policies.isNotEmpty() || enabledServices.isNotEmpty()) {
                item(key = "route_map") {
                    AppPolicyRouteMapCard(
                        policies = policies,
                        knownOutboundTags = knownOutboundTags,
                        appIcons = appIcons,
                        targetStatus = targetStatus,
                        serviceCount = enabledServices.size,
                        serviceTarget = serviceTarget,
                        onOpenServices = { showServices = true },
                        selectedPolicyId = selectedPolicyId,
                        filterTag = filterTag,
                        onSelectPolicy = { selectedPolicyId = it },
                        onFilterTag = { filterTag = it },
                        onEditPolicy = { id ->
                            val index = policies.indexOfFirst { it.id == id }
                            if (index >= 0) onEditClick(index)
                        },
                        onSetOutbound = { id, tag ->
                            val index = policies.indexOfFirst { it.id == id }
                            if (index >= 0) onOutboundChange(index, tag)
                        },
                        onToggleEnabled = { id, enabled ->
                            val index = policies.indexOfFirst { it.id == id }
                            if (index >= 0) onEnabledChange(index, enabled)
                        }
                    )
                }
            }
            if (policies.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 32.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_policy_empty),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.app_policy_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (visiblePolicies.isEmpty() && policies.isNotEmpty()) {
                item(key = "filter_empty") {
                    Text(
                        text = stringResource(R.string.app_policy_route_map_no_match),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                    )
                }
            }

            itemsIndexed(
                items = visiblePolicies,
                key = { _, policy -> policy.id }
            ) { _, policy ->
                val policyIndex = policies.indexOfFirst { it.id == policy.id }
                ReorderableItem(reorderableState, key = policy.id) { isDragging ->
                    ReorderableListItem(
                        scope = this,
                        isDragging = isDragging
                    ) {
                        AppPolicyRow(
                            policy = policy,
                            outboundKnown = policy.outboundTag.isNullOrBlank() ||
                                policy.outboundTag in knownOutboundTags,
                            onEdit = { if (policyIndex >= 0) onEditClick(policyIndex) },
                            onEnabledChange = { enabled ->
                                if (policyIndex >= 0) onEnabledChange(policyIndex, enabled)
                            }
                        )
                    }
                    ItemDivider()
                }
            }
        }
    }

    if (showRuntimeConfirm) {
        ConfirmDialog(
            message = stringResource(R.string.app_policy_runtime_fix_confirm),
            onConfirm = onApplyRuntimeMode,
            onDismiss = { showRuntimeConfirm = false }
        )
    }

    if (showServices) {
        ManagedServicesDialog(
            viewModel = managedViewModel,
            onDismiss = { showServices = false }
        )
    }
}

/** One row that stands for the managed service switches, and opens them in a dialog. */
@Composable
private fun ManagedServicesRow(
    enabledCount: Int,
    target: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_flash_on_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.managed_mode_services),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(
                        R.string.managed_mode_target_summary,
                        target.ifBlank { stringResource(R.string.managed_mode_target_follow) }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (enabledCount > 0) {
                Text(
                    text = enabledCount.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(
                painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RuntimeModeCard(onApply: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.app_policy_runtime_missing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.app_policy_runtime_missing_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            TextButton(onClick = onApply) {
                Icon(
                    painterResource(R.drawable.ic_per_apps_24dp),
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.app_policy_runtime_fix))
            }
        }
    }
}

@Composable
private fun AppPolicyRow(
    policy: AppPolicyItem,
    outboundKnown: Boolean,
    onEdit: () -> Unit,
    onEnabledChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = policy.remarks.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val appCount = policy.packages.orEmpty().size
                Text(
                    text = if (appCount > 0) {
                        stringResource(R.string.app_policy_summary_apps, appCount)
                    } else {
                        stringResource(R.string.app_policy_all_apps)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val nestedCount = policy.includes.orEmpty().count { it.isNotBlank() }
                if (nestedCount > 0) {
                    Text(
                        text = stringResource(R.string.app_policy_summary_includes, nestedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            policy.outboundTag?.takeIf { it.isNotBlank() }?.let { tag ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (outboundKnown) {
                        tag
                    } else {
                        stringResource(R.string.app_policy_outbound_missing, tag)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (outboundKnown) {
                        colorConfigType
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.padding(start = 8.dp)
        ) {
            IconButton(onClick = onEdit) {
                Icon(
                    painterResource(R.drawable.ic_edit_24dp),
                    contentDescription = stringResource(R.string.acc_edit)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Switch(
                checked = policy.enabled,
                onCheckedChange = onEnabledChange,
                modifier = Modifier.scale(0.7f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                    checkedTrackColor = MaterialTheme.colorScheme.secondary
                )
            )
        }
    }
}
