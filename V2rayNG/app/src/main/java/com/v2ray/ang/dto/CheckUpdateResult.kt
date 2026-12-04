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
    /**
     * SHA-256 the manifest published for the file this device picked, hex.
     *
     * Null on the stable channel: a GitHub release asset has no manifest, so there is nothing to
     * check against and the downloader must not pretend otherwise. When it is set, a package whose
     * bytes do not match is dropped and the next source is tried — a truncated APK handed to the
     * installer is a failure the user cannot act on.
     */
    val expectedSha256: String? = null,
)
