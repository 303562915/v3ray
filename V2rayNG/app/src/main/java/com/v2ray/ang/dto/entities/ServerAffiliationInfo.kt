package com.v2ray.ang.dto.entities

/**
 * Per-profile runtime measurements, stored beside the profile and dropped with it.
 *
 * @param testDelayMillis last result of the real-connection test; negative means the node failed.
 *   This is the number the node card shows and the sort key, because it is the only delay that
 *   proves the protocol and TLS actually work.
 * @param tcpDelayMillis last TCP-handshake-only result. Kept apart on purpose: a TCPing is a port
 *   probe, not a usability answer, and it must never overwrite the real-connection figure.
 * @param probe what a standalone probe measured: exit country, line type and downstream bandwidth.
 */
data class ServerAffiliationInfo(
    var testDelayMillis: Long = 0L,
    var tcpDelayMillis: Long = 0L,
    var probe: NodeProbe? = null,
)
