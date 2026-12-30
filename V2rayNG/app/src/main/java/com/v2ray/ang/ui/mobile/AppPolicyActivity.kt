package com.v2ray.ang.ui.mobile

import android.content.Intent
import androidx.activity.viewModels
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
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.DashboardGroupMember
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.v2ray.ang.ui.mobile.compose.AppPolicyRouteMapCard
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.dashboard.GroupServersSheet
import com.v2ray.ang.ui.mobile.compose.ConfirmDialog
import com.v2ray.ang.ui.mobile.compose.ItemDivider
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarButton
import com.v2ray.ang.ui.mobile.compose.NavigationBarsBottomPadding
import com.v2ray.ang.ui.mobile.compose.ReorderableListItem
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.compose.colorConfigType
import com.v2ray.ang.ui.mobile.compose.resolvedOutboundTag
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.component.isGlassBackdropSupported
import com.v2ray.ang.vm.AppPolicyViewModel
import com.v2ray.ang.vm.MainViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

class AppPolicyActivity : BaseComponentActivity() {

    private val viewModel: AppPolicyViewModel by viewModels()
    // Reuse the main screen's strategy-group data and selection lifecycle for the topology switch.
    private val mainViewModel: MainViewModel by viewModels()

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
        val dashboardGroups by mainViewModel.dashboardGroups.collectAsStateWithLifecycle()
        val mainState by mainViewModel.uiState.collectAsStateWithLifecycle()

        // Only the packages the map can show are resolved, and the view model cancels the previous
        // load when the list changes.
        LaunchedEffect(policies) {
            viewModel.loadAppIcons(policies.flatMap { it.packages.orEmpty() })
            viewModel.refreshTargetStatus(policies.map { it.resolvedOutboundTag() })
        }

        AppPolicyScreen(
            policies = policies,
            runtimeReady = runtimeReady,
            running = mainState.isRunning,
            knownOutboundTags = knownOutboundTags,
            appIcons = appIcons,
            targetStatus = targetStatus,
            dashboardGroups = dashboardGroups,
            selectedGuid = mainState.selectedGuid,
            loadGroupMembers = mainViewModel::groupMembers,
            onSelectServer = { guid ->
                if (guid != mainState.selectedGuid) {
                    mainViewModel.updateSelectedGuid(guid)
                    viewModel.reload()
                    // Restart messages do not start the service when the tunnel is stopped.
                    LauncherManager.restartService(this)
                }
            },
            onRefreshGroups = { mainViewModel.onAction(MainAction.UpdateSubscriptions) },
            onBackClick = { finish() },
            onAddClick = { startActivity(Intent(this, AppPolicyEditActivity::class.java)) },
            onEditClick = { position ->
                startActivity(Intent(this, AppPolicyEditActivity::class.java).putExtra("position", position))
            },
            onEnabledChange = { position, enabled -> viewModel.setEnabled(position, enabled) },
            onOutboundChange = { position, tag -> viewModel.setOutboundTag(position, tag) },
            onMove = { from, to -> viewModel.move(from, to) },
            onToggleFavorite = mainViewModel::toggleFavorite,
            onApplyRuntimeMode = { viewModel.applyRuntimeMode() }
        )
    }
}

@Composable
fun AppPolicyScreen(
    policies: List<AppPolicyItem>,
    runtimeReady: Boolean,
    running: Boolean,
    knownOutboundTags: Set<String>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    dashboardGroups: List<DashboardGroupEntry>,
    selectedGuid: String?,
    loadGroupMembers: suspend (String) -> List<DashboardGroupMember>,
    onSelectServer: (String) -> Unit,
    onRefreshGroups: () -> Unit,
    onBackClick: () -> Unit,
    onAddClick: () -> Unit,
    onEditClick: (Int) -> Unit,
    onEnabledChange: (Int, Boolean) -> Unit,
    onOutboundChange: (Int, String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onApplyRuntimeMode: () -> Unit
) {
    val lazyListState = rememberLazyListState()
    // The content list is the backdrop source; the top-bar button is outside this layer.
    val glassBackdrop = rememberLayerBackdrop()
    val liquidGlass by ThemeManager.liquidGlass.collectAsStateWithLifecycle()
    val glassActive = liquidGlass.isGlass && isGlassBackdropSupported()
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // The list starts with non-policy content, so map stable keys back to policy indices.
        val fromIndex = policies.indexOfFirst { it.id == from.key }
        val toIndex = policies.indexOfFirst { it.id == to.key }
        onMove(fromIndex, toIndex)
    }
    val toggle = policyToggleWithRestartNotice(running && runtimeReady) { id, enabled ->
        val position = policies.indexOfFirst { it.id == id }
        if (position >= 0) onEnabledChange(position, enabled)
    }
    var showRuntimeConfirm by rememberSaveable { mutableStateOf(false) }
    var sheetGroupId by remember { mutableStateOf<String?>(null) }
    var sheetMembers by remember { mutableStateOf<List<DashboardGroupMember>?>(null) }

    fun openProxyPicker() {
        val selectedGroup = dashboardGroups.firstOrNull { it.id == selectedGuid }
            ?: dashboardGroups.firstOrNull { selectedGuid != null && selectedGuid in it.memberGuids }
            ?: dashboardGroups.firstOrNull()
        if (selectedGroup != null) {
            sheetMembers = null
            sheetGroupId = selectedGroup.id
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.app_policy_title),
                onBackClick = onBackClick,
                actions = {
                    LiquidGlassTopBarButton(
                        onClick = onAddClick,
                        painter = painterResource(R.drawable.ic_add_24dp),
                        contentDescription = stringResource(R.string.app_policy_add),
                        backdrop = glassBackdrop.takeIf { glassActive },
                        liquidGlass = liquidGlass,
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (glassActive) Modifier.layerBackdrop(glassBackdrop) else Modifier)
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
            if (policies.isNotEmpty()) {
                item(key = "route_map") {
                    AppPolicyRouteMapCard(
                        policies = policies,
                        appIcons = appIcons,
                        targetStatus = targetStatus,
                        runtimeReady = runtimeReady,
                        onOpenPolicy = { id ->
                            val index = policies.indexOfFirst { it.id == id }
                            if (index >= 0) onEditClick(index)
                        },
                        onSetOutbound = { id, tag ->
                            val index = policies.indexOfFirst { it.id == id }
                            if (index >= 0) onOutboundChange(index, tag)
                        },
                        onToggleEnabled = toggle,
                        onMove = { fromId, toId ->
                            val from = policies.indexOfFirst { it.id == fromId }
                            val to = policies.indexOfFirst { it.id == toId }
                            if (from >= 0 && to >= 0) onMove(from, to)
                        },
                        onSwitchProxy = if (dashboardGroups.isNotEmpty()) {
                            ::openProxyPicker
                        } else {
                            null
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

            itemsIndexed(
                items = policies,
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
                            runtimeReady = runtimeReady,
                            onEnabledChange = { enabled -> toggle(policy.id, enabled) }
                        )
                    }
                    ItemDivider()
                }
            }
        }
    }

    val openGroup = sheetGroupId?.let { id ->
        dashboardGroups.firstOrNull { it.id == id } ?: dashboardGroups.firstOrNull()
    }
    if (openGroup != null) {
        LaunchedEffect(openGroup) {
            sheetMembers = loadGroupMembers(openGroup.id)
        }
        GroupServersSheet(
            groups = dashboardGroups,
            group = openGroup,
            members = sheetMembers,
            selectedGuid = selectedGuid,
            refreshing = false,
            isTesting = false,
            showTcpTest = false,
            showRealPingTest = false,
            showProbeTest = false,
            onCancelTest = {},
            onDismiss = {
                sheetGroupId = null
                sheetMembers = null
            },
            onSelectGroup = { entry ->
                onSelectServer(entry.id)
                if (entry.id != openGroup.id) sheetMembers = null
                sheetGroupId = entry.id
            },
            onSelectMember = { guid ->
                onSelectServer(guid)
                sheetGroupId = null
                sheetMembers = null
            },
            onToggleFavorite = { guid ->
                onToggleFavorite(guid)
                sheetMembers = sheetMembers?.map {
                    if (it.guid == guid) it.copy(favorite = !it.favorite) else it
                }
            },
            onRefresh = onRefreshGroups,
            onTest = {}
        )
    }

    if (showRuntimeConfirm) {
        ConfirmDialog(
            message = stringResource(R.string.app_policy_runtime_fix_confirm),
            onConfirm = onApplyRuntimeMode,
            onDismiss = { showRuntimeConfirm = false }
        )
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
            if (SettingsManager.canConfigureAppPolicies()) {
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
}

@Composable
private fun AppPolicyRow(
    policy: AppPolicyItem,
    outboundKnown: Boolean,
    runtimeReady: Boolean,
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
            if (policy.enabled && !runtimeReady) {
                Text(stringResource(R.string.policy_inactive), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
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

/** The policy list and both maps must ask before a toggle interrupts a running connection. */
@Composable
internal fun policyToggleWithRestartNotice(
    restartRequired: Boolean,
    apply: (String, Boolean) -> Unit
): (String, Boolean) -> Unit {
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingValue by rememberSaveable { mutableStateOf(false) }
    pendingId?.let { id ->
        ConfirmDialog(
            message = stringResource(R.string.policy_restart_hint),
            onConfirm = { apply(id, pendingValue) },
            onDismiss = { pendingId = null }
        )
    }
    return { id, enabled ->
        if (restartRequired) {
            pendingId = id
            pendingValue = enabled
        } else {
            apply(id, enabled)
        }
    }
}
