package com.v2ray.ang.dto

/**
 * What an outbound on the app-policy route map currently resolves to.
 *
 * A policy group has no stored "selected member": its balancer picks at runtime, so [nodeName] is
 * the member the strategy would pick right now (the fastest one with a measured delay). A plain
 * node resolves to itself. Builtin outbounds (proxy / direct / block) have neither.
 *
 * @param delayMillis Last real-ping result; 0 = never tested, negative = timed out, null = unknown.
 */
data class RouteTargetStatus(
    val nodeName: String? = null,
    val delayMillis: Long? = null,
)
