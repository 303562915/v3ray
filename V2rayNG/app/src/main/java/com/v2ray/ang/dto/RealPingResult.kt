package com.v2ray.ang.dto

import java.io.Serializable

/**
 * One persisted delay-test result delivered from the task process to the UI.
 *
 * @param onlyTcp true when this came from the TCPing button: it is stored in its own field, because
 *   a port probe must not replace the real-connection figure the node card displays.
 */
data class RealPingResult(
    val guid: String,
    val delayMillis: Long,
    val onlyTcp: Boolean = false,
) : Serializable
