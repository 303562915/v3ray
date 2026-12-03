package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.util.LogUtil

/**
 * Migrates the removed `allowInsecure` switch onto a pinned certificate.
 *
 * The bundled core no longer accepts `allowInsecure` at all: a config containing it fails to parse,
 * so nodes that were imported with "skip certificate verification" cannot start. The supported
 * equivalent is `pinnedPeerCertSha256`, which trusts exactly one certificate instead of disabling
 * verification. This resolves that fingerprint once from the node itself, stores it on the profile
 * and turns the old flag off, so later starts use the pinned value without any network work.
 *
 * The fetch runs on the start path, which already blocks on native core startup, and is capped by
 * [STARTUP_TIMEOUT_MS] so a slow or unreachable node delays the start once and then never again.
 */
object InsecureCertPinner {
    private const val STARTUP_TIMEOUT_MS = 2500L

    /**
     * Pins the certificate of [guid] when its profile still relies on the removed flag.
     *
     * @return true when the profile was changed and persisted; callers that cached a config must
     * rebuild it.
     */
    fun ensurePinned(guid: String): Boolean {
        val profile = MmkvManager.decodeServerConfig(guid) ?: return false
        if (profile.insecure != true) return false

        if (!profile.pinnedCA256.isNullOrEmpty()) {
            // An explicit pin already exists; the stale flag only aborts config parsing.
            profile.insecure = false
            MmkvManager.encodeServerConfig(guid, profile)
            return true
        }

        val sha256 = CertificateFingerprintManager.fetchForManualFill(profile, STARTUP_TIMEOUT_MS)
        if (sha256.isNullOrEmpty()) {
            LogUtil.w(
                AppConfig.TAG,
                "InsecureCertPinner: could not pin certificate, leaving strict verification for $guid"
            )
            return false
        }

        profile.pinnedCA256 = sha256
        profile.insecure = false
        MmkvManager.encodeServerConfig(guid, profile)
        LogUtil.i(AppConfig.TAG, "InsecureCertPinner: pinned certificate for $guid")
        return true
    }

    /** True when [profile] still carries the removed flag and has no pinned certificate. */
    fun needsPin(profile: ProfileItem): Boolean =
        profile.insecure == true && profile.pinnedCA256.isNullOrEmpty()
}
