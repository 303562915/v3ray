package com.v2ray.ang.ui.mobile.compose

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.TrafficSample
import com.v2ray.ang.extension.serializable
import com.v2ray.ang.util.Utils
import kotlin.math.exp
import kotlin.math.ln

/**
 * Packet timing per edge, in milliseconds for one crossing of the edge.
 *
 * An edge is driven by the outbound it points at, not by one global clock:
 * [TOPOLOGY_FLOW_QUIET_MILLIS] is the slow drift of an edge carrying nothing,
 * [TOPOLOGY_FLOW_BUSY_MILLIS] the cap for a firehose, and anything in between is interpolated from
 * the measured rate by [topologyEdgeCycleMillis].
 *
 * The band is deliberately wide at the quiet end: a tunnel's own housekeeping — DNS lookups,
 * keepalives, balancer probes to every member of a group, the app's delay tests — is tens of KB/s
 * on a connection nobody is using, and an animation that reacts to that would claim traffic the
 * phone is not making. Only a real transfer, hundreds of KB/s and up, is allowed to move an edge
 * visibly.
 *
 * Every crossing is deliberately unhurried: reading the map is a glance, and a packet that laps an
 * edge several times a second turns the card into flicker. A saturated link still crosses in about
 * a second, which reads as "full speed" without becoming a strobe.
 */
internal const val TOPOLOGY_FLOW_QUIET_MILLIS = 12000
internal const val TOPOLOGY_FLOW_BUSY_MILLIS = 850

/** Below this rate an edge is treated as idle and only drifts, in bytes per second. */
private const val TOPOLOGY_FLOW_FLOOR_BPS = 32 * 1024f

/** At this rate an edge reaches the busy cap, in bytes per second. */
private const val TOPOLOGY_FLOW_CEIL_BPS = 4 * 1024 * 1024f

/**
 * How quickly an edge adopts a new rate, in seconds. Speeding up is meant to be felt within a frame
 * or two of the sample arriving, while slowing down is deliberately lazier so the end of a burst
 * settles instead of snapping the packet back to a crawl.
 */
private const val TOPOLOGY_FLOW_SPEED_UP_SECONDS = 0.25f
private const val TOPOLOGY_FLOW_SLOW_DOWN_SECONDS = 0.6f

/** Each edge starts this far into the cycle, so several packets never line up. */
internal const val TOPOLOGY_FLOW_STAGGER = 0.17f

/**
 * Bytes per second the edge behind [node] is carrying right now.
 *
 * The core counts per outbound tag, and each enabled policy gets its own copy
 * (`apppolicy-<policy id>`, group members under `apppolicy-<policy id>-…`), so the policy's own
 * counters are read first: that is what makes one edge follow the app it belongs to instead of
 * following every app that happens to share the same node.
 *
 * When the policy has no copy of its own — a builtin target, or a policy the copy budget skipped —
 * the counter it reads is shared with everything else on that tag, including every other edge in
 * the same sketch. Showing that total on each of those edges would claim the whole link for each
 * app, so it is divided by [sharedBy]: the most the shared counter can honestly say about one edge.
 */
internal fun activePolicyIconPackages(
    node: AppPolicyRouteNode,
    activePolicyApps: Map<String, Set<String>>,
    running: Boolean,
): Set<String> {
    if (!running || !node.isProxied) return emptySet()
    val activePackages = activePolicyApps[node.policyId].orEmpty()
    return node.iconPackages.filterTo(HashSet()) { it in activePackages }
}

internal fun topologyEdgeBps(node: AppPolicyRouteNode, byTag: Map<String, Long>, sharedBy: Int = 1): Long {
    if (byTag.isEmpty()) return 0L

    val cloneTag = "${AppConfig.TAG_APP_POLICY_PREFIX}-${node.policyId}"
    val clonePrefix = "$cloneTag-"
    var clonedTotal: Long? = byTag[cloneTag]
    byTag.forEach { (key, value) ->
        if (key.startsWith(clonePrefix)) clonedTotal = (clonedTotal ?: 0L) + value
    }
    clonedTotal?.let { return it }

    var shared = byTag[node.tag] ?: 0L
    // The bare proxy rides whatever group the tunnel picked, so its members (`proxy-…`) are summed
    // in too; a concrete outbound only sums its own members (`proxy-<tag>-…`).
    val memberPrefix = if (node.tag == AppConfig.TAG_PROXY) {
        "${AppConfig.TAG_PROXY}-"
    } else {
        "${AppConfig.TAG_PROXY}-${node.tag}-"
    }
    byTag.forEach { (key, value) ->
        if (key.startsWith(memberPrefix)) shared += value
    }
    return shared / sharedBy.coerceAtLeast(1)
}

/**
 * Cumulative bytes behind [node]'s outbound, from the same clone-tag lookup as [topologyEdgeBps].
 *
 * Unlike the rate, the total is never divided: a policy with its own outbound copy gets that copy's
 * exact total, and a policy sharing a tag reports the whole tag's total. A cumulative "used" figure
 * must not change with how many nodes happen to be visible, so the per-visible-node share heuristic
 * used for the rate does not apply here.
 */
internal fun topologyEdgeTotal(node: AppPolicyRouteNode, byTag: Map<String, Long>): Long {
    if (byTag.isEmpty()) return 0L

    val cloneTag = "${AppConfig.TAG_APP_POLICY_PREFIX}-${node.policyId}"
    val clonePrefix = "$cloneTag-"
    var clonedTotal: Long? = byTag[cloneTag]
    byTag.forEach { (key, value) ->
        if (key.startsWith(clonePrefix)) clonedTotal = (clonedTotal ?: 0L) + value
    }
    clonedTotal?.let { return it }

    var shared = byTag[node.tag] ?: 0L
    val memberPrefix = if (node.tag == AppConfig.TAG_PROXY) {
        "${AppConfig.TAG_PROXY}-"
    } else {
        "${AppConfig.TAG_PROXY}-${node.tag}-"
    }
    byTag.forEach { (key, value) ->
        if (key.startsWith(memberPrefix)) shared += value
    }
    return shared
}

/**
 * Milliseconds one crossing of an edge takes at [bps].
 *
 * The scale is logarithmic between [TOPOLOGY_FLOW_FLOOR_BPS] and [TOPOLOGY_FLOW_CEIL_BPS]: at or
 * under the floor the edge still reads as [TOPOLOGY_FLOW_QUIET_MILLIS] — the caller holds that edge
 * still — one carrying the ceiling or more crosses in [TOPOLOGY_FLOW_BUSY_MILLIS], and every step in
 * between is an order of magnitude of the real rate, so the sketch keeps following the link instead
 * of pinning at full speed as soon as any traffic starts.
 */
internal fun topologyEdgeCycleMillis(bps: Long): Float {
    val quiet = TOPOLOGY_FLOW_QUIET_MILLIS.toFloat()
    val busy = TOPOLOGY_FLOW_BUSY_MILLIS.toFloat()
    val rate = bps.toFloat()
    if (rate <= 0f) return quiet
    val idleBps = TOPOLOGY_FLOW_FLOOR_BPS
    val fullBps = TOPOLOGY_FLOW_CEIL_BPS
    val load = if (rate <= idleBps) {
        0f
    } else {
        val span = ln(1f + (fullBps - idleBps) / idleBps)
        (ln(1f + (rate - idleBps) / idleBps) / span).coerceIn(0f, 1f)
    }
    return quiet - (quiet - busy) * load
}

/** What one edge of a route sketch is doing: where its packet is, and whether it exists at all. */
internal data class TopologyFlow(
    val phases: List<Float>,
    val alpha: Float,
)

/**
 * One packet per edge, each travelling at the rate its own outbound is carrying.
 *
 * This is the only clock a route sketch needs. Every edge keeps its own crossing time, eased toward
 * the newest measured rate instead of snapped to it, and the whole set fades in the instant the
 * tunnel starts and fades out the instant it stops: the service state is what has to read first,
 * because the first sample only arrives a second later. A stopped tunnel parks every packet at its
 * start, so starting the service launches them from the app side rather than resuming a stale
 * mid-edge run.
 *
 * The frame loop runs only while a sketch is composed, which is exactly while its page is on screen.
 */
@Composable
internal fun rememberTopologyFlow(
    nodes: List<AppPolicyRouteNode>,
    trafficByTag: Map<String, Long>,
    running: Boolean,
): TopologyFlow {
    val phases = remember(nodes.size) {
        mutableStateListOf<Float>().apply {
            repeat(nodes.size) { index -> add((index * TOPOLOGY_FLOW_STAGGER) % 1f) }
        }
    }
    // The crossing time each edge is currently drawn at. Plain array: the phases above are state and
    // already drive redraw every frame, so this rides along without a second snapshot write.
    val cycles = remember(nodes.size) {
        FloatArray(nodes.size) { TOPOLOGY_FLOW_QUIET_MILLIS.toFloat() }
    }
    val alpha by animateFloatAsState(
        targetValue = if (running) 1f else 0f,
        animationSpec = tween(durationMillis = if (running) 220 else 320),
        label = "topologyFlowAlpha"
    )
    val latestNodes by rememberUpdatedState(nodes)
    val latestTraffic by rememberUpdatedState(trafficByTag)
    val latestRunning by rememberUpdatedState(running)
    // How many edges in this sketch read the same shared counter: a tag with no per-policy copy is
    // reported on every edge that points at it, so each one is shown only its own share.
    val latestSharedBy by rememberUpdatedState(
        remember(nodes) { nodes.groupingBy { it.tag }.eachCount() }
    )
    LaunchedEffect(nodes.size) {
        var previousFrame = 0L
        // True once a stopped tunnel has parked its packets: rewriting the same zero every frame
        // would keep waking the snapshot system for nothing.
        var parked = false
        while (true) {
            withFrameNanos { now ->
                // The frame clock stops while the host is not visible, so a single step is capped
                // instead of letting packets jump most of an edge when the page comes back.
                val elapsed = if (previousFrame == 0L) {
                    0f
                } else {
                    ((now - previousFrame) / 1_000_000f).coerceAtMost(0.25f)
                }
                previousFrame = now
                if (elapsed <= 0f) return@withFrameNanos
                if (!latestRunning) {
                    if (!parked) {
                        parked = true
                        cycles.fill(TOPOLOGY_FLOW_QUIET_MILLIS.toFloat())
                        for (index in phases.indices) phases[index] = 0f
                    }
                    return@withFrameNanos
                }
                parked = false
                latestNodes.forEachIndexed { index, node ->
                    if (index >= phases.size) return@forEachIndexed
                    val bps = topologyEdgeBps(
                        node,
                        latestTraffic,
                        latestSharedBy[node.tag] ?: 1
                    )
                    val target = topologyEdgeCycleMillis(bps)
                    val current = cycles.getOrElse(index) { target }
                    val tau = if (target < current) {
                        TOPOLOGY_FLOW_SPEED_UP_SECONDS
                    } else {
                        TOPOLOGY_FLOW_SLOW_DOWN_SECONDS
                    }
                    val next = current + (target - current) * (1f - exp(-elapsed / tau))
                    cycles[index] = next
                    // A rate under the floor is idle, and an edge that draws an idle drift is a lie
                    // about the link: it holds still instead, so only real transfer reads as motion.
                    phases[index] = if (bps >= TOPOLOGY_FLOW_FLOOR_BPS.toLong()) {
                        (phases[index] + elapsed / (next / 1_000f)) % 1f
                    } else {
                        0f
                    }
                }
            }
        }
    }
    return TopologyFlow(phases = phases, alpha = alpha)
}

/** Per-outbound rates and whether the core is running, as a page that is not the dashboard sees it. */
internal data class TopologyTraffic(
    val byTagBps: Map<String, Long> = emptyMap(),
    val byTagTotal: Map<String, Long> = emptyMap(),
    val activePolicyApps: Map<String, Set<String>> = emptyMap(),
    val running: Boolean = false,
)

/**
 * The daemon's traffic sample for a page that does not own [com.v2ray.ang.vm.MainViewModel].
 *
 * The daemon is the only traffic reader (the core runs in `:daemon`), so this listens to the same
 * broadcast and keeps the newest sample. The receiver exists only while the calling composable is
 * composed; [TrafficSample.running] goes false when the service stops, which is what parks the
 * sketch instead of leaving the last sample animating a tunnel that is already down.
 */
@Composable
internal fun rememberTopologyTraffic(): TopologyTraffic {
    val context = LocalContext.current
    var sample by remember { mutableStateOf<TrafficSample?>(null) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                val safeIntent = intent ?: return
                if (safeIntent.getIntExtra("key", 0) != AppConfig.MSG_TRAFFIC_STATS) return
                // A sample from a core of another build cannot be read as this class: dropping it
                // costs one second of animation, while letting it throw would hit the main thread.
                runCatching { safeIntent.serializable<TrafficSample>("content") }
                    .getOrNull()
                    ?.let { sample = it }
            }
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(AppConfig.BROADCAST_ACTION_ACTIVITY),
                Utils.receiverFlags()
            )
        }.isSuccess
        onDispose {
            if (registered) runCatching { context.unregisterReceiver(receiver) }
        }
    }
    val newest = sample
    return TopologyTraffic(
        byTagBps = newest?.proxyByTagBps.orEmpty(),
        byTagTotal = newest?.proxyByTagTotal.orEmpty(),
        activePolicyApps = newest?.activePolicyApps.orEmpty(),
        running = newest?.running == true,
    )
}
