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
 * Picks the best measured member by the same rule used on every policy-group surface.
 *
 * The balancer's leastPing strategy only uses live latency, so the UI highlights the best recorded
 * downstream separately: highest measured speed wins, while a failed last delay test is excluded.
 * When no member has a speed record, the lowest positive delay is the fallback.
 */
internal fun bestMeasuredGuid(
    candidates: Sequence<Triple<String, Long, Double>>,
): String? {
    candidates
        .filter { it.second >= 0L && it.third > 0.0 }
        .maxByOrNull { it.third }
        ?.let { return it.first }
    return candidates
        .filter { it.second > 0L }
        .minByOrNull { it.second }
        ?.first
}

/** Picks the member the picker should mark as the best measured route. */
internal fun bestDashboardGroupMember(members: List<DashboardGroupMember>): DashboardGroupMember? {
    val bestGuid = bestMeasuredGuid(
        members.asSequence().map { Triple(it.guid, it.delayMillis, it.downMbps) }
    )
    return members.firstOrNull { it.guid == bestGuid }
}
