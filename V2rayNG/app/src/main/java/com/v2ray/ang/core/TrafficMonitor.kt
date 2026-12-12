package com.v2ray.ang.core

import android.content.Context
import android.os.SystemClock
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.DefaultProxyAppTraffic
import com.v2ray.ang.dto.TrafficSample
import com.v2ray.ang.handler.SwitchLog
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray

/**
 * The single traffic reader of the app.
 *
 * Two facts force this shape: the core runs in the `:daemon` process, so the UI cannot read the
 * counter at all, and every read of the counter resets it, so two readers steal samples from each
 * other. So the daemon samples once per second, keeps the last sample for the notification, and
 * pushes it to the UI over the existing broadcast channel.
 *
 * The loop only runs while the core runs and is cancelled with [stop], so it adds nothing to the
 * idle footprint.
 */
object TrafficMonitor {
    private const val TICK_INTERVAL_MS = 1_000L
    // Native telemetry keeps at most 32 default UIDs and 256 current policy/UID pairs.
    private const val MAX_DASHBOARD_APP_TRAFFIC_ROWS = 32 + 256

    private var scope: CoroutineScope? = null
    private var job: Job? = null

    /** Kept so [stop] can tell the UI the tunnel is gone; cleared with the loop. */
    private var appContext: Context? = null

    @Volatile
    private var sample = TrafficSample()

    /** Last sample, zeroed after [stop]. */
    fun latest(): TrafficSample = sample

    fun start(context: Context) {
        // A job that already died (a thrown exception, an interrupted loop) must not block a restart
        // forever, so the guard asks whether it is still active instead of whether it exists.
        if (job?.isActive == true) return

        val appContext = context.applicationContext
        this.appContext = appContext
        val newScope = CoroutineScope(Dispatchers.IO)
        scope = newScope
        job = newScope.launch {
            var lastAt = SystemClock.elapsedRealtime()
            var totalUp = 0L
            var totalDown = 0L
            var first = true
            // Cumulative bytes per outbound tag, accumulated here across samples and reset with the
            // loop: the core counter is read-and-reset, so only this reader can hold a session total.
            val totalByTag = HashMap<String, Long>()
            // The member the default proxy group picked last sample; a change means leastPing moved
            // to another node (probe timeout / degradation), which is what the switch log records.
            var lastDefaultProxyMember: String? = null

            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val elapsedMs = now - lastAt
                lastAt = now

                var up = 0L
                var down = 0L
                var directUp = 0L
                var directDown = 0L
                // Bytes per outbound tag, summed over both directions. Raw bytes here; the rate is
                // divided by the measured interval once the interval is known.
                val tagBytes = HashMap<String, Long>()
                try {
                    CoreServiceManager.queryAllOutboundTrafficStats().forEach { stat ->
                        when {
                            stat.tag == AppConfig.TAG_DIRECT -> {
                                // Direct is kept in the per-tag map even though it is not proxy
                                // traffic: a policy pointed at DIRECT gets no outbound copy, so the
                                // dashboard still needs a rate to draw that edge with.
                                tagBytes[stat.tag] = (tagBytes[stat.tag] ?: 0L) + stat.value
                                when (stat.direction) {
                                    AppConfig.UPLINK -> directUp += stat.value
                                    AppConfig.DOWNLINK -> directDown += stat.value
                                }
                            }

                            stat.tag != AppConfig.TAG_BLOCKED -> {
                                tagBytes[stat.tag] = (tagBytes[stat.tag] ?: 0L) + stat.value
                                when (stat.direction) {
                                    AppConfig.UPLINK -> up += stat.value
                                    AppConfig.DOWNLINK -> down += stat.value
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "TrafficMonitor: traffic query failed", e)
                }

                val appCounters = CoreServiceManager.drainDefaultProxyApps()
                // The first read only primes both sets of counters; there is no interval yet.
                if (first) {
                    first = false
                    delay(TICK_INTERVAL_MS)
                    continue
                }

                val seconds = (elapsedMs / 1000.0).coerceAtLeast(0.5)
                totalUp += up
                totalDown += down
                tagBytes.forEach { (tag, bytes) ->
                    totalByTag[tag] = (totalByTag[tag] ?: 0L) + bytes
                }
                val (defaultApps, activePolicyApps) = resolveDashboardApps(appContext, appCounters, seconds)
                // A change of the traffic-dominant member is the observable effect of the balancer
                // switching nodes (a probe timed out, or another member became faster). Record it so
                // a timeout-driven switch is never silent.
                val dominant = defaultApps.asSequence()
                    .filter { it.outboundTag != null && it.rateBps > 0L }
                    .groupBy { it.outboundTag!! }
                    .maxByOrNull { (_, list) -> list.sumOf { it.rateBps } }
                    ?.key
                if (dominant != null && lastDefaultProxyMember != null && dominant != lastDefaultProxyMember) {
                    SwitchLog.autoSwitch(lastDefaultProxyMember!!, dominant)
                }
                if (dominant != null) lastDefaultProxyMember = dominant
                logDefaultProxyEvents(CoreServiceManager.drainDefaultProxyEvents())

                val next = TrafficSample(
                    proxyUpBps = (up / seconds).toLong(),
                    proxyDownBps = (down / seconds).toLong(),
                    directUpBps = (directUp / seconds).toLong(),
                    directDownBps = (directDown / seconds).toLong(),
                    totalUp = totalUp,
                    totalDown = totalDown,
                    proxyByTagBps = tagBytes.mapValues { (_, bytes) -> (bytes / seconds).toLong() },
                    proxyByTagTotal = totalByTag.toMap(),
                    running = true,
                    defaultProxyApps = defaultApps,
                    activePolicyApps = activePolicyApps,
                )
                sample = next
                MessageHelper.sendMsg2UI(appContext, AppConfig.MSG_TRAFFIC_STATS, next)
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    // Observatory probe steps arrive as JSON; each becomes a timestamped [PROBE] line in the log.
    private fun logDefaultProxyEvents(payload: String) {
        if (payload.isEmpty()) return
        try {
            val arr = JSONArray(payload)
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                SwitchLog.probe(
                    tag = e.optString("tag"),
                    alive = e.optBoolean("alive"),
                    delayMs = e.optLong("delay"),
                    reason = e.optString("reason"),
                )
            }
        } catch (ex: Exception) {
            LogUtil.e(AppConfig.TAG, "TrafficMonitor: parse default proxy events", ex)
        }
    }

    // A shared UID does not identify which of its packages owns the flow; omit it instead of guessing.
    private data class DashboardApps(
        val defaultApps: List<DefaultProxyAppTraffic> = emptyList(),
        val activePolicyApps: Map<String, Set<String>> = emptyMap(),
    )

    private fun resolveDashboardApps(context: Context, payload: String, seconds: Double): DashboardApps {
        if (payload.isEmpty()) return DashboardApps()
        return try {
            val data = JSONArray(payload)
            val rowCount = minOf(data.length(), MAX_DASHBOARD_APP_TRAFFIC_ROWS)
            val defaultApps = ArrayList<DefaultProxyAppTraffic>()
            val activePolicyApps = HashMap<String, MutableSet<String>>()
            val packageByUid = HashMap<Int, String?>()
            for (i in 0 until rowCount) {
                val row = data.getJSONObject(i)
                val uid = row.getInt("uid")
                if (!packageByUid.containsKey(uid)) {
                    packageByUid[uid] = context.packageManager.getPackagesForUid(uid)?.singleOrNull()
                }
                val pkg = packageByUid[uid] ?: continue
                if (pkg == context.packageName) continue
                val policyId = row.optString("policyId")
                if (policyId.isNotBlank()) {
                    activePolicyApps.getOrPut(policyId) { HashSet() }.add(pkg)
                    continue
                }
                defaultApps.add(DefaultProxyAppTraffic(
                    packageName = pkg,
                    upBps = (row.getLong("up") / seconds).toLong(),
                    downBps = (row.getLong("down") / seconds).toLong(),
                    outboundTag = row.optString("tag").takeIf { it.isNotBlank() },
                    connected = row.optBoolean("connected"),
                ))
            }
            DashboardApps(defaultApps, activePolicyApps)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TrafficMonitor: resolve dashboard app counters", e)
            DashboardApps()
        }
    }

    fun stop() {
        job?.cancel()
        scope?.cancel()
        job = null
        scope = null
        sample = TrafficSample()
        // The last periodic sample still sits in every UI reader, so a stopped tunnel says so: a
        // route sketch parks its packets on this instead of animating rates nobody is carrying.
        appContext?.let { context ->
            MessageHelper.sendMsg2UI(
                context,
                AppConfig.MSG_TRAFFIC_STATS,
                TrafficSample(running = false)
            )
        }
        appContext = null
    }
}
