@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.v2ray.ang.telemetrycleaner.ui.cleaner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.telemetrycleaner.data.Carrier
import com.v2ray.ang.telemetrycleaner.data.DhizukuStatus
import com.v2ray.ang.telemetrycleaner.data.PackageAction
import com.v2ray.ang.telemetrycleaner.data.PackageDirectory
import com.v2ray.ang.telemetrycleaner.data.PackageFamily
import com.v2ray.ang.telemetrycleaner.data.PackageState
import com.v2ray.ang.telemetrycleaner.feature.cleaner.CleanerIntent
import com.v2ray.ang.telemetrycleaner.feature.cleaner.CleanerState
import com.v2ray.ang.telemetrycleaner.ui.components.CleanerModalSheet
import com.v2ray.ang.telemetrycleaner.ui.components.SegmentedListDefaults
import com.v2ray.ang.telemetrycleaner.ui.components.label
import kotlinx.coroutines.launch

/** Displays the cleaner's immutable state with Material 3 Expressive cards, segmented lists, and floating bars. */
@Composable
fun CleanerScreen(
    state: CleanerState,
    onIntent: (CleanerIntent) -> Unit,
    onBack: () -> Unit,
    customPackageNames: Set<String>,
    onRemoveCustomPackage: (String) -> Unit,
    modifier: Modifier = Modifier,
    dhizukuFallbackEnabled: Boolean = false,
    dhizukuStatus: DhizukuStatus = DhizukuStatus.MISSING,
    onRequestDhizukuPermission: () -> Unit = {},
    onRefreshDhizukuStatus: () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val hasSelectionActions = PackageAction.entries.any { state.targetsFor(it).isNotEmpty() }

    val isSummaryVisible by remember(listState) {
        derivedStateOf {
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                listState.firstVisibleItemIndex == 0
            } else {
                visibleItems.any { it.key == "summary" }
            }
        }
    }
    val showFloatingStatus = state.shouldShowFloatingStatusPill(isSummaryVisible)

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CleanerTopBar(
                activity = state.activity,
                onRefresh = { onIntent(CleanerIntent.Refresh) },
                onBack = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding()),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = (if (hasSelectionActions) 112.dp else 24.dp) + insets.calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                item(key = "summary") {
                    Box(Modifier.padding(bottom = 10.dp)) { SummaryCard(state, onIntent) }
                }
                state.error?.let { error ->
                    item(key = "error") {
                        Box(Modifier.padding(bottom = 10.dp)) { CleanerErrorCard(error) }
                    }
                }
                state.snapshot?.let { snapshot ->
                    item(key = "carrier_heading") {
                        Box(Modifier.padding(bottom = 10.dp)) { CarrierSectionHeading(state, onIntent) }
                    }

                    val carrierData = Carrier.entries.map { carrier ->
                        val entries = snapshot.packages.filter { carrier in it.entry.carriers }
                        val (visible, hidden) = entries.partition { it.hasVisibleRecord() }
                        val unresolved = hidden.filter { result ->
                            state.selectedUserIds.any { result.hasUnresolvedStatus(it) }
                        }
                        Triple(carrier, visible, entries to unresolved)
                    }
                    val (activeCarriers, emptyCarriers) = carrierData.partition { (_, visible, pair) ->
                        visible.isNotEmpty() || pair.second.isNotEmpty()
                    }

                    activeCarriers.forEach { (carrier, visible, pair) ->
                        item(key = "carrier_${carrier.name}") {
                            Box(Modifier.padding(bottom = 10.dp)) {
                                PackageCard(
                                    title = carrier.label(),
                                    packages = visible,
                                    snapshot = snapshot,
                                    state = state,
                                    onIntent = onIntent,
                                    issues = pair.second,
                                    watermark = carrier,
                                )
                            }
                        }
                    }

                    if (emptyCarriers.isNotEmpty()) {
                        item(key = "carrier_empty_group") {
                            Column(
                                modifier = Modifier.padding(bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                            ) {
                                emptyCarriers.forEachIndexed { index, (carrier, _, pair) ->
                                    val entries = pair.first
                                    val statusLabel = when {
                                        state.selectedUserIds.isEmpty() -> R.string.tc_scope_empty
                                        entries.isNotEmpty() && entries.all { result ->
                                            state.selectedUserIds.all { result.users[it] == PackageState.NOT_FOUND }
                                        } -> R.string.tc_status_known_components_not_found
                                        else -> R.string.tc_status_known_components_not_found
                                    }
                                    EmptyCarrierSegmentedRow(
                                        carrier = carrier,
                                        statusLabel = statusLabel,
                                        index = index,
                                        count = emptyCarriers.size,
                                    )
                                }
                            }
                        }
                    }

                    val manufacturerPackages = snapshot.packages
                        .filter { it.entry.carriers.isEmpty() && it.entry.packageName !in customPackageNames }
                        .associateBy { it.entry.packageName }
                    PackageDirectory.groups.forEach { (family, entries) ->
                        val (visible, hidden) = entries.mapNotNull { manufacturerPackages[it.packageName] }
                            .partition { it.hasVisibleRecord() }
                        val issues = hidden.filter { result ->
                            state.selectedUserIds.any { result.hasUnresolvedStatus(it) }
                        }
                        if (visible.isEmpty() && issues.isEmpty()) return@forEach

                        item(key = "manufacturer_${family.name}") {
                            Box(Modifier.padding(bottom = 10.dp)) {
                                PackageCard(
                                    title = when (family) {
                                        PackageFamily.COLOR_OS -> R.string.tc_manufacturer_oppo
                                        PackageFamily.XIAOMI -> R.string.tc_manufacturer_xiaomi
                                        else -> family.label()
                                    },
                                    packages = visible,
                                    snapshot = snapshot,
                                    state = state,
                                    onIntent = onIntent,
                                    issues = issues,
                                )
                            }
                        }
                    }

                    val custom = snapshot.packages.filter { it.entry.packageName in customPackageNames }
                    if (custom.isNotEmpty()) {
                        item(key = "custom_heading") {
                            Column(Modifier.padding(top = 4.dp, bottom = 10.dp)) {
                                Text(
                                    stringResource(R.string.tc_section_custom_packages),
                                    modifier = Modifier.padding(start = 8.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                )
                            }
                        }
                        itemsIndexed(custom, key = { _, result -> "custom_${result.entry.packageName}" }) { index, result ->
                            CustomPackageSegmentedCard(
                                result = result,
                                snapshot = snapshot,
                                state = state,
                                index = index,
                                count = custom.size,
                                onIntent = onIntent,
                                onRemove = onRemoveCustomPackage,
                            )
                        }
                    }
                }
            }

            AnimatedFloatingStatusPill(
                visible = showFloatingStatus,
                state = state,
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                modifier = Modifier.align(Alignment.TopCenter),
            )

            AnimatedSelectionBar(
                state = state,
                onIntent = onIntent,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    state.panel?.let { panel ->
        CleanerModalSheet(onDismiss = { onIntent(CleanerIntent.DismissPanel) }) {
            CleanerSheetContent(
                panel = panel,
                state = state,
                onIntent = onIntent,
                dhizukuFallbackEnabled = dhizukuFallbackEnabled,
                dhizukuStatus = dhizukuStatus,
                onRequestDhizukuPermission = onRequestDhizukuPermission,
                onRefreshDhizukuStatus = onRefreshDhizukuStatus,
            )
        }
    }
}
