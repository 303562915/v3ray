package com.v2ray.ang.dto.entities

data class SubscriptionItem(
    var remarks: String = "",
    var url: String = "",
    var enabled: Boolean = true,
    val addedTime: Long = System.currentTimeMillis(),
    var lastUpdated: Long = -1,
    var autoUpdate: Boolean = false,
    var updateInterval: Long = 1440, // in minutes, default to 24 hours
    var prevProfile: String? = null,
    var nextProfile: String? = null,
    var filter: String? = null,
    var allowInsecureUrl: Boolean = false,
    var userAgent: String? = null,
    var requestHeaders: String? = null,
    var usageInfo: SubscriptionUsageInfo? = null,
    /**
     * Null or true while [remarks] is generated from the subscription URL fragment or the panel's
     * `Profile-Title` header, so a later update may refresh it. False once the user edits the name
     * themselves; updates then leave it untouched. Null is what records written before this field
     * existed decode to, and it means the same as true.
     */
    var remarksAuto: Boolean? = null,
    /** Missing in older subscriptions. Keep the last successful timestamp on a failed refresh. */
    var lastUpdateFailed: Boolean = false,
)

