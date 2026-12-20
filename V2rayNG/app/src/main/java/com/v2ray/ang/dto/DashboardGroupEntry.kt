package com.v2ray.ang.dto

/** Summary of a stored policy group and its currently eligible members. */
data class DashboardGroupEntry(
    val id: String,
    val name: String,
    /** ISO code of the managed region this group belongs to, so the UI can draw its flag. */
    val countryCode: String? = null,
    val nodeCount: Int,
    /** Members' GUIDs, so a caller can tell whether the current exit belongs to this group. */
    val memberGuids: List<String> = emptyList(),
    /** Fastest measured delay among the members; 0 when nothing was measured yet. */
    val delayMillis: Long = 0L,
    /** Highest probed downstream among the members in Mbit/s; 0 when nobody was probed. */
    val downMbps: Double = 0.0,
    /** Whether the group has candidates before measurement criteria are applied. */
    val canTest: Boolean = false,
)
