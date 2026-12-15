package com.v2ray.ang.vm

/**
 * Whether a remembered exit still describes the outbound that is running now.
 *
 * One rule serves both uses on the home page: a snapshot old enough to be worthless must not be
 * printed, and one fresh enough to still be true must not be measured again. A node change
 * invalidates it immediately — the address belonged to the previous outbound, not this one.
 */
internal fun isExitSnapshotReusable(
    snapshotGuid: String?,
    selectedGuid: String?,
    ageMs: Long,
    maxAgeMs: Long,
): Boolean = snapshotGuid == selectedGuid && ageMs <= maxAgeMs
