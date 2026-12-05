package com.v2ray.ang.dto.entities

/**
 * Per-profile runtime measurements, stored beside the profile and dropped with it.
 *
 * @param testDelayMillis last result of the delay / real-ping test; negative means the node failed.
 * @param probe what a standalone probe measured: exit country, line type and downstream bandwidth.
 */
data class ServerAffiliationInfo(
    var testDelayMillis: Long = 0L,
    var probe: NodeProbe? = null,
)
