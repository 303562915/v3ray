package com.v2ray.ang.ui.mobile.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.ui.mobile.dashboard.TopologyGraph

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
) {
    /** A configured app route is proxied unless it is disabled, direct, or blocked. */
    val isProxied: Boolean
        get() = enabled && tag != AppConfig.TAG_DIRECT && tag != AppConfig.TAG_BLOCKED
}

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

/** Icons a node shows; the rest collapse into a +N label. */
internal const val MAX_APP_ICONS = 5

/**
 * mihomo-style routing map: every policy is a node on the left, every outbound a node on the right,
 * and one curve joins each policy to the outbound it resolves to. It reuses the dashboard's
 * [TopologyGraph] so the two pages read the same: tap a policy for its actions, long-press to drag
 * it to another slot, and tap an outbound to highlight the edges ending on it.
 */
@Composable
internal fun AppPolicyRouteMapCard(
    policies: List<AppPolicyItem>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    runtimeReady: Boolean,
    onOpenPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onMove: (fromPolicyId: String, toPolicyId: String) -> Unit,
    onSwitchProxy: (() -> Unit)?,
) {
    val nodes = remember(policies) { buildAppPolicyRouteNodes(policies) }
    val traffic = rememberTopologyTraffic()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.app_policy_route_map_title),
                style = MaterialTheme.typography.titleSmall
            )

            if (nodes.isEmpty()) {
                Text(
                    text = stringResource(R.string.app_policy_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else {
                TopologyGraph(
                    nodes = nodes,
                    appIcons = appIcons,
                    targetStatus = targetStatus,
                    trafficByTag = traffic.byTagBps,
                    trafficByTagTotal = traffic.byTagTotal,
                    activePolicyApps = traffic.activePolicyApps,
                    running = traffic.running && runtimeReady,
                    interactive = true,
                    onOpenPolicy = onOpenPolicy,
                    onSetOutbound = onSetOutbound,
                    onToggleEnabled = onToggleEnabled,
                    onMove = onMove,
                    onSwitchProxy = onSwitchProxy
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIconRow(
    node: AppPolicyRouteNode,
    appIcons: Map<String, ImageBitmap>,
    colorScheme: ColorScheme,
    /** Edge length of one icon; the dashboard sketch draws them larger than the policy page. */
    iconSize: Dp = 15.dp,
    /** All app icons stay in color; current proxy activity is shown by an animated halo. */
    activePackages: Set<String>,
    /** Let icons flow onto another line instead of overflowing a single row. */
    wrap: Boolean = false,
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

    val hidden = node.appCount - node.iconPackages.size
    if (wrap) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            node.iconPackages.forEach { packageName ->
                PolicyAppIcon(
                    packageName = packageName,
                    appIcons = appIcons,
                    colorScheme = colorScheme,
                    iconSize = iconSize,
                    activePackages = activePackages
                )
            }
            if (hidden > 0) {
                Text(
                    text = "+$hidden",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            node.iconPackages.forEach { packageName ->
                PolicyAppIcon(
                    packageName = packageName,
                    appIcons = appIcons,
                    colorScheme = colorScheme,
                    iconSize = iconSize,
                    activePackages = activePackages
                )
            }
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
}

@Composable
private fun PolicyAppIcon(
    packageName: String,
    appIcons: Map<String, ImageBitmap>,
    colorScheme: ColorScheme,
    iconSize: Dp,
    activePackages: Set<String>,
) {
    key(packageName) {
        val active = packageName in activePackages
        val haloAlpha by animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec = tween(durationMillis = 350),
            label = "topologyAppActivityHalo"
        )
        val icon = appIcons[packageName]
        Box(
            modifier = Modifier
                .size(iconSize + 6.dp)
                .drawBehind {
                    if (haloAlpha > 0f) {
                        val haloColor = colorScheme.primary
                        val inset = 1.5.dp.toPx()
                        val outlineTopLeft = Offset(inset, inset)
                        val outlineSize = Size(
                            width = size.width - inset * 2f,
                            height = size.height - inset * 2f,
                        )
                        val outlineRadius = CornerRadius(7.dp.toPx())
                        // A soft, substantial rounded-square stroke follows the app icon
                        // instead of putting a circular ring around it.
                        drawRoundRect(
                            color = haloColor.copy(alpha = 0.28f * haloAlpha),
                            topLeft = outlineTopLeft,
                            size = outlineSize,
                            cornerRadius = outlineRadius,
                            style = Stroke(width = 4.dp.toPx())
                        )
                        drawRoundRect(
                            color = haloColor.copy(alpha = 0.96f * haloAlpha),
                            topLeft = outlineTopLeft,
                            size = outlineSize,
                            cornerRadius = outlineRadius,
                            style = Stroke(width = 2.4.dp.toPx())
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(iconSize)
                        .clip(RoundedCornerShape(4.dp))
                )
            } else {
                // Keep missing icons bright as well; the halo alone indicates current activity.
                Box(
                    modifier = Modifier
                        .size(iconSize)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colorScheme.surfaceVariant)
                )
            }
        }
    }
}

/** Point on the cubic curve the edges are drawn with, at [t] in 0..1. */
internal fun cubicAt(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
    val u = 1f - t
    return u * u * u * p0 + 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t * p3
}
