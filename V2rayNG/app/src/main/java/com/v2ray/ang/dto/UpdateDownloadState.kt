package com.v2ray.ang.dto

/**
 * State of the in-app update download shown by the update screen.
 *
 * @param isDownloading true while the release APK is being fetched.
 * @param progressPercent 0..100 download progress; 0 when the total size is unknown.
 * @param failed true when the last download attempt ended without a usable package.
 * @param source channel currently being used (or last used) for the transfer.
 */
data class UpdateDownloadState(
    val isDownloading: Boolean = false,
    val progressPercent: Int = 0,
    val failed: Boolean = false,
    val source: UpdateChannel? = null,
)
