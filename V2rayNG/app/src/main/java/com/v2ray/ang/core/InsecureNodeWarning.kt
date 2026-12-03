package com.v2ray.ang.core

/**
 * Pure decision for the unencrypted-node start warning.
 *
 * The warning is advisory: [LauncherManager] shows it and then starts the service regardless.
 * Keeping the decision here keeps the start dispatch testable without an Android context.
 */
object InsecureNodeWarning {

    /**
     * True when the start path must show the unencrypted-node warning for this profile.
     *
     * The warning targets nodes that skip transport encryption and have no pinned certificate;
     * pinning [pinnedCA256] secures the transport, so the warning no longer applies.
     */
    fun shouldWarn(
        insecure: Boolean?,
        pinnedCA256: String?,
        ignoreWarning: Boolean
    ): Boolean {
        if (ignoreWarning) return false
        if (insecure != true) return false
        return pinnedCA256.isNullOrEmpty()
    }
}
