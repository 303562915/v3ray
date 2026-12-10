package com.v2ray.ang.dto.entities

/**
 * What one node measured when it was probed on its own.
 *
 * A probe opens the node once (its own throwaway inbound), asks a geo endpoint what exit it is and
 * downloads a fixed payload through it. That is the only way to tell a residential line from a
 * datacenter one and to know how fast the line actually is: the airport's remark is a claim, the
 * server address says nothing about the exit, and a delay test says nothing about throughput.
 *
 * Stored next to [ServerAffiliationInfo] per profile GUID and dropped with the profile, so it never
 * outlives the node it describes. [updatedAt] records when the numbers were taken; the group
 * conditions only use them as-is, because a group that silently ignored an old measurement would be
 * less predictable than one that keeps it until the node is probed again.
 */
data class NodeProbe(
    /** ISO 3166-1 alpha-2 code of the exit country, as the geo endpoint reports it. */
    val country: String? = null,
    /** Exit address the node presented to the geo endpoint. */
    val ip: String? = null,
    /** One of [com.v2ray.ang.enums.IpQuality]; null when the quality endpoint did not answer. */
    val quality: String? = null,
    /** Operator or hosting brand behind the exit, kept for display. */
    val organization: String? = null,
    /** Local 0-100 cleanliness estimate; null when the line type never answered. */
    val purity: Int? = null,
    /** Measured downstream bandwidth in Mbit/s; 0 when the speed run failed. */
    val downMbps: Double = 0.0,
    /** Median round trip of the stability samples through the node. */
    val delayMillis: Long = 0L,
    /** Share of the stability samples that failed, in percent; 0 means every attempt answered. */
    val lossPercent: Int = 0,
    /** Wall clock of the probe. */
    val updatedAt: Long = 0L,
)
