package com.v2ray.ang.dto

import java.io.Serializable

/**
 * One traffic sample of the running core, in bytes per second plus the session totals.
 *
 * It crosses a process boundary, so it stays a plain [Serializable] with no core types in it.
 *
 * [proxyByTagBps] is the same sample split per outbound tag: it is what lets a route sketch move
 * one edge at the speed that edge is actually carrying, instead of every edge moving at one rate.
 * Policy-group members report under `proxy-<group tag>-…`, so a caller that wants the whole group
 * has to add those together — see the dashboard's edge rate lookup.
 *
 * [running] is false before the monitor publishes its first sample and after the tunnel stops.
 * Every periodic sample from the active monitor explicitly carries true.
 */
data class TrafficSample(
    val proxyUpBps: Long = 0L,
    val proxyDownBps: Long = 0L,
    val directUpBps: Long = 0L,
    val directDownBps: Long = 0L,
    val totalUp: Long = 0L,
    val totalDown: Long = 0L,
    val proxyByTagBps: Map<String, Long> = emptyMap(),
    /** Cumulative bytes per outbound tag since the tunnel came up; reset on the next connect. */
    val proxyByTagTotal: Map<String, Long> = emptyMap(),
    val running: Boolean = false,
    /** Actual default-route TUN payload rates; shared UID and unknown owners are omitted. */
    val defaultProxyApps: List<DefaultProxyAppTraffic> = emptyList(),
    /** Packages with measured proxy payload this tick, keyed by the policy that matched. */
    val activePolicyApps: Map<String, Set<String>> = emptyMap(),
) : Serializable {

    companion object {
        private const val serialVersionUID = 6L
    }
}

data class DefaultProxyAppTraffic(
    val packageName: String,
    val upBps: Long,
    val downBps: Long,
    /** Null if no bytes were sampled or the application's traffic used multiple members. */
    val outboundTag: String? = null,
    val connected: Boolean = false,
) : Serializable {
    val rateBps: Long get() = upBps + downBps
}
