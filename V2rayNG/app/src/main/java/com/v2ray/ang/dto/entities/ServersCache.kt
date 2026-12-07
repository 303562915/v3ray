package com.v2ray.ang.dto.entities

data class ServersCache(
    val guid: String,
    val profile: ProfileItem,
    val testDelayMillis: Long = 0L,
    /** Last standalone probe result, the only measurement that actually moved traffic. */
    val probe: NodeProbe? = null,
)
