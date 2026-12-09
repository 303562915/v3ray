package com.v2ray.ang.dto

import com.v2ray.ang.enums.CountryPreset

/**
 * One row of the home page's policy-group card.
 *
 * A row is either an existing policy group ([preset] is null, [id] is its profile GUID) or a region
 * that has nodes but no group yet ([preset] names it). Tapping the latter creates the group, which
 * is what makes "pick Japan" a single tap on the home page.
 *
 * [nodeCount] is what the group actually balances right now — the profiles its subscription and
 * remarks filter currently resolve to — so it moves by itself when a subscription is updated.
 */
data class DashboardGroupEntry(
    val id: String,
    val name: String,
    val nodeCount: Int,
    val preset: CountryPreset? = null,
    /** Members' GUIDs, so a caller can tell whether the current exit belongs to this group. */
    val memberGuids: List<String> = emptyList(),
    /** Fastest measured delay among the members; 0 when nothing was measured yet. */
    val delayMillis: Long = 0L,
    /** Highest probed downstream among the members in Mbit/s; 0 when nobody was probed. */
    val downMbps: Double = 0.0,
) {
    companion object {
        /** Prefix of the transient id an uncreated region row carries; never a profile GUID. */
        const val PRESET_ID_PREFIX = "preset:"
    }
}
