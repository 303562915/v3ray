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
 * [TOPOLOGY_FLOW_QUIET_MILLIS] is the slow drift of an outbound carrying nothing,
 * [TOPOLOGY_FLOW_BUSY_MILLIS] the cap for a firehose, and anything in between is interpolated from
 * the measured rate by [topologyEdgeCycleMillis].
 *
 * The scale is logarithmic between [TOPOLOGY_FLOW_FLOOR_BPS] and [TOPOLOGY_FLOW_CEIL_BPS], because
 * real link speeds do not sit in a narrow band: a text page and a 4K stream are three orders of
 * magnitude apart, and a linear scale would pin both ends (everything above a few tens of KB/s
 * read as "full speed"). On this curve 30 KB/s, 300 KB/s and 3 MB/s all look clearly different, and
 * the crawl of an idle edge is never mistaken for a busy one.
 */
internal const val TOPOLOGY_FLOW_QUIET_MILLIS = 7000
internal const val TOPOLOGY_FLOW_BUSY_MILLIS = 260

/** Below this rate an edge is treated as idle and only drifts, in bytes per second. */
private const val TOPOLOGY_FLOW_FLOOR_BPS = 2 * 1024f

/** At this rate an edge reaches the busy cap, in bytes per second. */
private const val TOPOLOGY_FLOW_CEIL_BPS = 8 * 1024 * 1024f

/**
 * How quickly an edge adopts a new rate, in seconds. Speeding up is meant to be felt within a frame
 * or two of the sample arriving, while slowing down is deliberately lazier so the end of a burst
 * settles instead of snapping the packet back to a crawl.
 */
private const val TOPOLOGY_FLOW_SPEED_UP_SECONDS = 0.25f
private const val TOPOLOGY_FLOW_SLOW_DOWN_SECONDS = 0.6f

/** Each edge starts this far into the cycle, so several packets never line up. */
internal const val TOPOLOGY_FLOW_STAGGER = 0.17f

/** Bytes per second the edge behind [node] is carrying right now. */
internal fun topologyEdgeBps(node: AppPolicyRouteNode, byTag: Map<String, Long>): Long {
    if (byTag.isEmpty()) return 0L

    val cloneTag = "${AppConfig.TAG_APP_POLICY_PREFIX}-${node.policyId}"
    val clonePrefix = "$cloneTag-"
    var clonedTotal: Long? = byTag[cloneTag]
    byTag.forEach { (key, value) ->
        if (key.startsWith(clonePrefix)) clonedTotal = (clonedTotal ?: 0L) + value
    }
    clonedTotal?.let { return it }

    var shared = byTag[node.tag] ?: 0L
    val memberPrefix = AppConfig.TAG_PROXY + "-" + node.tag + "-"
    byTag.forEach { (key, value) ->
        if (key.startsWith(memberPrefix)) shared += value
    }
    return shared
}

/**
 * Milliseconds one crossing of an edge takes at [bps].
 *
 * The scale is logarithmic between [TOPOLOGY_FLOW_FLOOR_BPS] and [TOPOLOGY_FLOW_CEIL_BPS]: an edge
 * carrying nothing drifts at [TOPOLOGY_FLOW_QUIET_MILLIS], one carrying the ceiling or more crosses
 * in [TOPOLOGY_FLOW_BUSY_MILLIS], and every step in between is an order of magnitude of the real
 * rate, so the sketch keeps following the link instead of pinning at full speed as soon as any
 * traffic starts.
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
                    val target = topologyEdgeCycleMillis(topologyEdgeBps(node, latestTraffic))
                    val current = cycles.getOrElse(index) { target }
                    val tau = if (target < current) {
                        TOPOLOGY_FLOW_SPEED_UP_SECONDS
                    } else {
                        TOPOLOGY_FLOW_SLOW_DOWN_SECONDS
                    }
                    val next = current + (target - current) * (1f - exp(-elapsed / tau))
                    cycles[index] = next
                    phases[index] = (phases[index] + elapsed / (next / 1_000f)) % 1f
                }
            }
        }
    }
    return TopologyFlow(phases = phases, alpha = alpha)
}

/** Per-outbound rates and whether the core is running, as a page that is not the dashboard sees it. */
internal data class TopologyTraffic(
    val byTagBps: Map<String, Long> = emptyMap(),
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
        running = newest?.running == true,
    )
}
