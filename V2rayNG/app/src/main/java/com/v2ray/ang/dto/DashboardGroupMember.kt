package com.v2ray.ang.dto

/**
 * One member of a policy group, as the home page's sheet lists it: what it is called, the last
 * measured delay and the last probed downstream. Members are resolved from the group's subscription
 * scope and remarks filter, so the sheet lists exactly what the balancer would receive.
 *
 * @param delayMillis Last real-ping result; 0 = never tested, negative = timed out.
 * @param downMbps Last probe result in Mbit/s; 0 when the node was never probed.
 * @param purity Cleanliness score of the last probe (0-100); null when no probe produced one.
 */
data class DashboardGroupMember(
    val guid: String,
    val name: String,
    val delayMillis: Long,
    val downMbps: Double = 0.0,
    val purity: Int? = null,
)

/**
 * Picks the best measured member by the same rule used on every policy-group surface:
 * purity, then real-connection delay, then measured downstream speed.
 */
internal fun bestDashboardGroupMember(members: List<DashboardGroupMember>): DashboardGroupMember? {
    val bestGuid = bestPolicyNodeGuid(
        members.asSequence().map {
            PolicyNodeCandidate(
                guid = it.guid,
                purity = it.purity,
                realDelayMillis = it.delayMillis,
                downMbps = it.downMbps,
            )
        }
    )
    return members.firstOrNull { it.guid == bestGuid }
}
