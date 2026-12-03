package com.v2ray.ang.dto

/** Where an update package comes from. */
enum class UpdateChannel(val label: String) {
    /** Self-hosted image bed; usually the fastest route on mainland networks. */
    IMAGE_BED("imagebed"),

    /** GitHub release assets; the fallback when the image bed is unreachable. */
    GITHUB("github"),
}

/**
 * One concrete download URL plus the channel it belongs to.
 *
 * The update screen walks these in order and switches as soon as a route fails, so a blocked or
 * unreachable GitHub host never stops the download.
 */
data class UpdateRoute(
    val channel: UpdateChannel,
    val url: String,
)
