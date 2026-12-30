package com.v2ray.ang.dto

import com.v2ray.ang.dto.entities.ServerAffiliationInfo

/**
 * The measurements one policy-group member contributes to the app-side route choice.
 *
 * Favorites decide first, then purity (when known), then a successful real connection (lower delay
 * first), then measured downstream speed. A failed real connection is always last; TCP-only
 * measurements never choose a route.
 */
internal data class PolicyNodeCandidate(
    val guid: String,
    val purity: Int?,
    val realDelayMillis: Long,
    val downMbps: Double,
    val favorite: Boolean = false,
)

internal fun ServerAffiliationInfo?.toPolicyNodeCandidate(
    guid: String,
    favorite: Boolean = false,
): PolicyNodeCandidate =
    PolicyNodeCandidate(
        guid = guid,
        purity = this?.probe?.purity,
        realDelayMillis = this?.testDelayMillis ?: 0L,
        downMbps = this?.probe?.downMbps ?: 0.0,
        favorite = favorite,
    )

/**
 * Comparison used both for the generated policy-group member order and for the UI's best-node mark.
 *
 * Dead nodes (`realDelayMillis < 0`) sort last regardless of their old purity/speed records.
 * Missing purity sorts after known purity; missing real delay sorts after a positive delay; a
 * missing speed sorts after a measured speed. Equal candidates keep the caller's order.
 */
internal fun comparePolicyNodeCandidates(a: PolicyNodeCandidate, b: PolicyNodeCandidate): Int {
    val aDead = a.realDelayMillis < 0L
    val bDead = b.realDelayMillis < 0L
    if (aDead != bDead) return if (aDead) 1 else -1
    if (aDead) return 0
    if (a.favorite != b.favorite) return if (a.favorite) -1 else 1

    val aPurity = a.purity
    val bPurity = b.purity
    if ((aPurity != null) != (bPurity != null)) return if (aPurity != null) -1 else 1
    if (aPurity != null && bPurity != null && aPurity != bPurity) {
        return bPurity.compareTo(aPurity)
    }

    val aDelay = if (a.realDelayMillis > 0L) a.realDelayMillis else Long.MAX_VALUE
    val bDelay = if (b.realDelayMillis > 0L) b.realDelayMillis else Long.MAX_VALUE
    if (aDelay != bDelay) return aDelay.compareTo(bDelay)

    val aSpeed = if (a.downMbps > 0.0) a.downMbps else -1.0
    val bSpeed = if (b.downMbps > 0.0) b.downMbps else -1.0
    return bSpeed.compareTo(aSpeed)
}

/** Picks a pinned live member for this group, or the best measured member when no pin is usable. */
internal fun preferredPolicyNodeGuid(
    candidates: Sequence<PolicyNodeCandidate>,
    pinnedGuid: String?,
): String? {
    val resolved = candidates.toList()
    resolved.firstOrNull { it.guid == pinnedGuid && it.realDelayMillis >= 0L }?.let { return it.guid }
    return bestPolicyNodeGuid(resolved.asSequence())
}

/** Picks the highest-priority member that has at least one usable measurement. */
internal fun bestPolicyNodeGuid(candidates: Sequence<PolicyNodeCandidate>): String? =
    candidates
        .filter { it.realDelayMillis >= 0L && it.hasMeasurement() }
        .toList()
        .minWithOrNull(Comparator { a, b -> comparePolicyNodeCandidates(a, b) })
        ?.guid

private fun PolicyNodeCandidate.hasMeasurement(): Boolean =
    favorite || purity != null || realDelayMillis > 0L || downMbps > 0.0
