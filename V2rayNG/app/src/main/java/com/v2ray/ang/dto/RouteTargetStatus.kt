package com.v2ray.ang.dto

/**
 * What an outbound on the app-policy route map currently resolves to.
 *
 * A policy group resolves to its pinned member when that member is not known dead; otherwise it
 * uses the shared favorite/purity/real-delay/speed ranking. A plain node resolves to itself. Builtin
 * outbounds (proxy / direct / block) have neither.
 *
 * @param delayMillis Last real-ping result; 0 = never tested, negative = timed out, null = unknown.
 */
data class RouteTargetStatus(
    val nodeName: String? = null,
    val delayMillis: Long? = null,
)
