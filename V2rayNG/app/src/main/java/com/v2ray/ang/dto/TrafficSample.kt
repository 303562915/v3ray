package com.v2ray.ang.dto

import java.io.Serializable

/**
 * One traffic sample of the running core, in bytes per second plus the session totals.
 *
 * It crosses a process boundary, so it stays a plain [Serializable] with no core types in it.
 */
data class TrafficSample(
    val proxyUpBps: Long = 0L,
    val proxyDownBps: Long = 0L,
    val directUpBps: Long = 0L,
    val directDownBps: Long = 0L,
    val totalUp: Long = 0L,
    val totalDown: Long = 0L,
) : Serializable {

    companion object {
        private const val serialVersionUID = 1L
    }
}
