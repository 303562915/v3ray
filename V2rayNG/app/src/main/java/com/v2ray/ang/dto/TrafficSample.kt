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
 * [running] is false only for the sample the monitor sends as it stops, which is how a reader tells
 * "idle tunnel" apart from "no tunnel": every periodic sample carries true.
 */
data class TrafficSample(
    val proxyUpBps: Long = 0L,
    val proxyDownBps: Long = 0L,
    val directUpBps: Long = 0L,
    val directDownBps: Long = 0L,
    val totalUp: Long = 0L,
    val totalDown: Long = 0L,
    val proxyByTagBps: Map<String, Long> = emptyMap(),
    val running: Boolean = true,
) : Serializable {

    companion object {
        private const val serialVersionUID = 3L
    }
}
