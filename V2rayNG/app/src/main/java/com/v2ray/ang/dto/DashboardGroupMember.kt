package com.v2ray.ang.dto

/**
 * One member of a policy group, as the home page's sheet lists it: what it is called and the last
 * measured delay. Members are resolved from the group's subscription scope and remarks filter, so
 * the sheet lists exactly what the balancer would receive.
 *
 * @param delayMillis Last real-ping result; 0 = never tested, negative = timed out.
 */
data class DashboardGroupMember(
    val guid: String,
    val name: String,
    val delayMillis: Long,
)
