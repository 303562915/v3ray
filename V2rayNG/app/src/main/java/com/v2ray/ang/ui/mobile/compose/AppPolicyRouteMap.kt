package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.dto.entities.AppPolicyItem

/**
 * One node of the app-policy route map: a policy on the left, the outbound it resolves to on the
 * right. The map is a projection of the stored list, so it never holds a second copy of the data.
 */
internal data class AppPolicyRouteNode(
    val policyId: String,
    val title: String,
    val untitled: Boolean,
    val appCount: Int,
    /** The first few packages, in stored order, so the node can show their icons. */
    val iconPackages: List<String>,
    val nestedCount: Int,
    val enabled: Boolean,
    val tag: String,
)

/** A policy without an outbound falls back to the main proxy, same as the expanded rule does. */
internal fun AppPolicyItem.resolvedOutboundTag(): String =
    outboundTag?.trim().takeIf { !it.isNullOrEmpty() } ?: AppConfig.TAG_PROXY

internal fun buildAppPolicyRouteNodes(policies: List<AppPolicyItem>): List<AppPolicyRouteNode> =
    policies.map { policy ->
        val packages = policy.packages.orEmpty().filter { it.isNotBlank() }
        AppPolicyRouteNode(
            policyId = policy.id.orEmpty(),
            title = policy.remarks.orEmpty(),
            untitled = policy.remarks.isNullOrBlank(),
            appCount = packages.size,
            iconPackages = packages.take(MAX_APP_ICONS),
            nestedCount = policy.includes.orEmpty().count { it.isNotBlank() },
            enabled = policy.enabled,
            tag = policy.resolvedOutboundTag(),
        )
    }

/**
 * The id of the aggregate node standing for the managed service switches.
 *
 * The services are routed by domain and the policies by package, so they cannot share the list; one
 * node that says "N services" carries them onto the map and opens the dialog when tapped.
 */
internal const val MANAGED_SERVICES_NODE_ID = "managed_services"

/** One node for the managed services, or none while every switch is off. */
internal fun buildManagedServicesRouteNode(
    enabledCount: Int,
    target: String,
    title: String
): AppPolicyRouteNode? {
    if (enabledCount <= 0) return null
    return AppPolicyRouteNode(
        policyId = MANAGED_SERVICES_NODE_ID,
        title = title,
        untitled = false,
        appCount = enabledCount,
        iconPackages = emptyList(),
        nestedCount = 0,
        enabled = true,
        tag = target.ifBlank { AppConfig.TAG_PROXY },
    )
}

/** Icons a node shows; the rest collapse into a +N label. */
internal const val MAX_APP_ICONS = 5

private const val MAX_ROUTE_NODES = 6

/**
 * mihomo-style routing map: every policy is a node on the left, every outbound a node on the right,
 * and one curve joins each policy to the outbound it resolves to.
 *
 * Interaction is deliberately tap-only (no drag inside a scrolling list):
 * - tap a policy node to select it, which reveals edit / re-target / enable actions;
 * - tap an outbound node to filter the policy list below by that outbound;
 * - both are pure UI state owned by the caller.
 */
@Composable
internal fun AppPolicyRouteMapCard(
    policies: List<AppPolicyItem>,
    knownOutboundTags: Set<String>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    selectedPolicyId: String?,
    filterTag: String?,
    onSelectPolicy: (String?) -> Unit,
    onFilterTag: (String?) -> Unit,
    onEditPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    /** Switches that are on in the managed mode; 0 hides its node. */
    serviceCount: Int = 0,
    /** The outbound those switches point at, as stored (empty = follow the selection). */
    serviceTarget: String = "",
    onOpenServices: () -> Unit = {},
) {
    val serviceTitle = stringResource(R.string.managed_mode_services)
    val serviceNode = remember(serviceCount, serviceTarget, serviceTitle) {
        buildManagedServicesRouteNode(serviceCount, serviceTarget, serviceTitle)
    }
    val nodes = remember(policies, serviceNode) {
        // The service node leads: it is the one node whose count changes as switches are flipped,
        // and the map only shows the first few.
        listOfNotNull(serviceNode) + buildAppPolicyRouteNodes(policies)
    }
    val targets = remember(nodes) { nodes.map { it.tag }.distinct() }
    val visibleNodes = remember(nodes) { nodes.take(MAX_ROUTE_NODES) }
    val outboundOptions = remember(knownOutboundTags) {
        (
            listOf(AppConfig.TAG_PROXY, AppConfig.TAG_DIRECT, AppConfig.TAG_BLOCKED) +
                knownOutboundTags.filter { it.isNotBlank() }.sorted()
            ).distinct()
    }
    val selectedNode = nodes.firstOrNull { it.policyId == selectedPolicyId }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.app_policy_route_map_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (!filterTag.isNullOrBlank()) {
                    TextButton(onClick = { onFilterTag(null) }) {
                        Text(stringResource(R.string.app_policy_route_map_clear))
                    }
                }
            }
            Text(
                text = stringResource(R.string.app_policy_route_map_summary),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (nodes.isEmpty()) {
                Text(
                    text = stringResource(R.string.app_policy_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else {
                RouteGraph(
                    nodes = visibleNodes,
                    targets = targets,
                    appIcons = appIcons,
                    targetStatus = targetStatus,
                    selectedPolicyId = selectedPolicyId,
                    filterTag = filterTag,
                    onSelectPolicy = onSelectPolicy,
                    onFilterTag = onFilterTag
                )
                if (nodes.size > visibleNodes.size) {
                    Text(
                        text = stringResource(
                            R.string.app_policy_route_map_more,
                            nodes.size - visibleNodes.size
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            if (selectedNode != null) {
                if (selectedNode.policyId == MANAGED_SERVICES_NODE_ID) {
                    // The service node is not a stored policy: its actions are the dialog's.
                    TextButton(onClick = onOpenServices) {
                        Text(stringResource(R.string.managed_mode_services))
                    }
                } else {
                    RouteSelectionActions(
                        node = selectedNode,
                        outboundOptions = outboundOptions,
                        onEditPolicy = onEditPolicy,
                        onSetOutbound = onSetOutbound,
                        onToggleEnabled = onToggleEnabled
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteSelectionActions(
    node: AppPolicyRouteNode,
    outboundOptions: List<String>,
    onEditPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit
) {
    var showMoveMenu by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = stringResource(
                R.string.app_policy_route_map_selected,
                node.title.ifBlank { stringResource(R.string.app_policy_route_map_untitled) }
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = { onEditPolicy(node.policyId) }) {
                Text(stringResource(R.string.acc_edit))
            }
            Box {
                TextButton(onClick = { showMoveMenu = true }) {
                    Text(stringResource(R.string.app_policy_route_map_move))
                }
                DropdownMenu(
                    expanded = showMoveMenu,
                    onDismissRequest = { showMoveMenu = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    outboundOptions.forEach { tag ->
                        DropdownMenuItem(
                            text = { Text(if (tag == node.tag) "$tag ✓" else tag) },
                            onClick = {
                                showMoveMenu = false
                                onSetOutbound(node.policyId, tag)
                            }
                        )
                    }
                }
            }
            TextButton(onClick = { onToggleEnabled(node.policyId, !node.enabled) }) {
                Text(
                    stringResource(
                        if (node.enabled) R.string.app_policy_route_map_disable
                        else R.string.app_policy_route_map_enable
                    )
                )
            }
        }
    }
}

@Composable
private fun RouteGraph(
    nodes: List<AppPolicyRouteNode>,
    targets: List<String>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    selectedPolicyId: String?,
    filterTag: String?,
    onSelectPolicy: (String?) -> Unit,
    onFilterTag: (String?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val fallbackColors = remember(colorScheme) {
        listOf(colorScheme.secondary, colorScheme.primary, colorScheme.tertiary, colorScheme.error)
    }

    fun colorOf(tag: String): Color = when (tag) {
        AppConfig.TAG_PROXY -> colorScheme.primary
        AppConfig.TAG_DIRECT -> colorScheme.tertiary
        AppConfig.TAG_BLOCKED -> colorScheme.error
        else -> fallbackColors[Math.floorMod(tag.hashCode(), fallbackColors.size)]
    }

    val nodeHeight = 52.dp
    val nodeGap = 10.dp
    val targetHeight = 56.dp
    val targetGap = 10.dp
    val connector = 32.dp

    // Each edge moves at the rate its own outbound is carrying, exactly like the dashboard sketch,
    // and the packets only exist while the core does: a stopped tunnel parks them at the start
    // instead of leaving the last sample animating a tunnel that is already down.
    val traffic = rememberTopologyTraffic()
    val flow = rememberTopologyFlow(
        nodes = nodes,
        trafficByTag = traffic.byTagBps,
        running = traffic.running
    )

    BoxWithConstraints(modifier = Modifier
        .fillMaxWidth()
        .padding(top = 10.dp)) {
        val maxWidthDp = maxWidth
        val rightWidth = (maxWidthDp * 0.34f).coerceIn(84.dp, 148.dp)
        val leftWidth = (maxWidthDp - rightWidth - connector).coerceAtLeast(104.dp)

        val leftColumnHeight = nodeHeight * nodes.size.toFloat() +
            nodeGap * (nodes.size - 1).coerceAtLeast(0).toFloat()
        val rightColumnHeight = targetHeight * targets.size.toFloat() +
            targetGap * (targets.size - 1).coerceAtLeast(0).toFloat()
        val graphHeight = maxOf(leftColumnHeight, rightColumnHeight).coerceAtLeast(nodeHeight)
        val rightTop = (graphHeight - rightColumnHeight) / 2f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(graphHeight)
        ) {
            val focusActive = !selectedPolicyId.isNullOrBlank() || !filterTag.isNullOrBlank()

            Canvas(modifier = Modifier.fillMaxSize()) {
                val startX = leftWidth.toPx()
                val endX = size.width - rightWidth.toPx()
                val controlOffset = connector.toPx() * 0.55f
                // One Path reused per edge keeps the draw pass allocation-free per curve.
                val path = Path()

                nodes.forEachIndexed { index, node ->
                    val targetIndex = targets.indexOf(node.tag)
                    if (targetIndex < 0) return@forEachIndexed

                    val active = when {
                        !selectedPolicyId.isNullOrBlank() -> node.policyId == selectedPolicyId
                        !filterTag.isNullOrBlank() -> node.tag == filterTag
                        else -> true
                    }
                    val baseAlpha = when {
                        !active -> 0.12f
                        focusActive -> 1f
                        else -> 0.55f
                    }
                    // A disabled policy never routes, so its curve stays visible but muted.
                    val alpha = baseAlpha * if (node.enabled) 1f else 0.35f
                    val startY = ((nodeHeight + nodeGap) * index.toFloat() + nodeHeight / 2f).toPx()
                    val endY = (rightTop + (targetHeight + targetGap) * targetIndex.toFloat() +
                        targetHeight / 2f).toPx()

                    path.reset()
                    path.moveTo(startX, startY)
                    path.cubicTo(
                        startX + controlOffset,
                        startY,
                        endX - controlOffset,
                        endY,
                        endX,
                        endY
                    )
                    drawPath(
                        path = path,
                        color = colorOf(node.tag).copy(alpha = alpha),
                        style = Stroke(
                            width = if (active && focusActive) 2.4.dp.toPx() else 1.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    )

                    // A packet running along the edge: it only travels toward the outbound, so the
                    // direction of the route reads without a legend, and it only exists while the
                    // core is running.
                    if (flow.alpha > 0.01f) {
                        val travel = flow.phases.getOrElse(index) { 0f }
                        drawCircle(
                            color = colorOf(node.tag).copy(
                                alpha = (if (active) 0.95f else 0.2f) * flow.alpha
                            ),
                            radius = 2.2.dp.toPx(),
                            center = Offset(
                                cubicAt(
                                    startX,
                                    startX + controlOffset,
                                    endX - controlOffset,
                                    endX,
                                    travel
                                ),
                                cubicAt(startY, startY, endY, endY, travel)
                            )
                        )
                    }
                }
            }

            nodes.forEachIndexed { index, node ->
                val selected = node.policyId == selectedPolicyId
                val shape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .offset(x = 0.dp, y = (nodeHeight + nodeGap) * index.toFloat())
                        .width(leftWidth)
                        .height(nodeHeight)
                        .clip(shape)
                        .background(
                            if (selected) colorScheme.secondaryContainer
                            else colorScheme.surface
                        )
                        .border(
                            width = if (selected) 1.4.dp else 0.6.dp,
                            color = if (selected) colorScheme.primary else colorScheme.outlineVariant,
                            shape = shape
                        )
                        .clickable { onSelectPolicy(if (selected) null else node.policyId) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (node.untitled) {
                            stringResource(R.string.app_policy_route_map_untitled)
                        } else {
                            node.title
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (node.enabled) colorScheme.onSurface
                        else colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    AppIconRow(
                        node = node,
                        appIcons = appIcons,
                        colorScheme = colorScheme
                    )
                }
            }

            targets.forEachIndexed { index, tag ->
                val focused = tag == filterTag
                val color = colorOf(tag)
                val status = targetStatus[tag]
                val nodeName = status?.nodeName?.takeIf { it.isNotBlank() && it != tag }
                val delayMillis = status?.delayMillis ?: 0L
                val chipShape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .offset(
                            x = maxWidthDp - rightWidth,
                            y = rightTop + (targetHeight + targetGap) * index.toFloat()
                        )
                        .width(rightWidth)
                        .height(targetHeight)
                        .clip(chipShape)
                        .background(
                            if (focused) color.copy(alpha = 0.20f) else colorScheme.surface
                        )
                        .border(
                            width = if (focused) 1.4.dp else 0.6.dp,
                            color = if (focused) color else colorScheme.outlineVariant,
                            shape = chipShape
                        )
                        .clickable { onFilterTag(if (focused) null else tag) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (nodeName != null || delayMillis > 0L) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (nodeName != null) {
                                Text(
                                    text = nodeName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            if (delayMillis > 0L) {
                                Text(
                                    text = stringResource(
                                        R.string.server_test_delay_value,
                                        delayMillis
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorPing,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppIconRow(
    node: AppPolicyRouteNode,
    appIcons: Map<String, ImageBitmap>,
    colorScheme: ColorScheme,
    /** Edge length of one icon; the dashboard sketch draws them larger than the policy page. */
    iconSize: Dp = 15.dp
) {
    if (node.iconPackages.isEmpty()) {
        Text(
            text = stringResource(R.string.app_policy_all_apps),
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        return
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        node.iconPackages.forEach { packageName ->
            val icon = appIcons[packageName]
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(iconSize)
                        .clip(RoundedCornerShape(4.dp))
                )
            } else {
                // Placeholder while the icon loads, so the row keeps its height and does not jump.
                Box(
                    modifier = Modifier
                        .size(iconSize)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colorScheme.surfaceVariant)
                )
            }
        }
        val hidden = node.appCount - node.iconPackages.size
        if (hidden > 0) {
            Text(
                text = "+$hidden",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Point on the cubic curve the edges are drawn with, at [t] in 0..1. */
internal fun cubicAt(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
    val u = 1f - t
    return u * u * u * p0 + 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t * p3
}