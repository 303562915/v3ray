package com.v2ray.ang.dto

data class CheckUpdateResult(
    val hasUpdate: Boolean,
    val latestVersion: String? = null,
    val releaseNotes: String? = null,
    val downloadUrl: String? = null,
    val error: String? = null,
    val isPreRelease: Boolean = false,
    /** Ordered download routes; the first one is the preferred (image bed) source. */
    val downloadUrls: List<UpdateRoute> = emptyList(),
    /** Channel of the preferred route, for the "source" line on the update screen. */
    val source: UpdateChannel? = null,
)
