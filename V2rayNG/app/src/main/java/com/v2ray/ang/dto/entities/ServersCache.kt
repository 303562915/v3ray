package com.v2ray.ang.dto.entities

data class ServersCache(
    val guid: String,
    val profile: ProfileItem,
    val testDelayMillis: Long = 0L,
    /** TCPing result, kept apart: a port probe must never stand in for a real-connection result. */
    val tcpDelayMillis: Long = 0L,
    /** Last standalone probe result, the only measurement that actually moved traffic. */
    val probe: NodeProbe? = null,
)
