package com.v2ray.ang.handler

import android.os.Build
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.GitHubRelease
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateManifest
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.extension.concatUrl
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves the newest build this device can install and the routes it can be fetched from.
 *
 * Two channels, checked in this order:
 *
 * 1. **Update manifest** — `update.json` written by CI on every push to `master`. Read from the
 *    image bed first (fast on mainland networks) and from the raw GitHub mirror second. The
 *    manifest names the version, the per-ABI file names and the ordered download roots, so a new
 *    build needs no release per ABI and no client-side guessing.
 * 2. **GitHub releases API** — the stable channel. Used directly when the pre-release switch is
 *    off, and as the fallback whenever the manifest cannot be read.
 *
 * The returned [CheckUpdateResult.downloadUrls] is an ordered list; the download path probes them
 * and switches on failure (see [UpdateSourceProbe] and [AppUpdateManager]).
 */
object UpdateCheckerManager {

    private const val MANIFEST_TIMEOUT_MS = 6000
    private const val GITHUB_TIMEOUT_MS = 15000

    suspend fun checkForUpdate(includePreRelease: Boolean = false): CheckUpdateResult {
        return withContext(Dispatchers.IO) {
            if (includePreRelease) {
                val manifest = fetchManifest()
                if (manifest != null) return@withContext fromManifest(manifest)
                return@withContext checkGitHub(includePreRelease = true)
            }

            // Stable channel: the GitHub releases API. Image-bed mirroring only applies to the
            // rolling dev channel, because a dev manifest reuses the stable version name and must
            // never be offered as the target of a stable update.
            val stable = runCatching { checkGitHub(includePreRelease = false) }.getOrNull()
            if (stable != null) return@withContext stable

            val manifest = fetchManifest()
            if (manifest != null) return@withContext fromManifest(manifest)
            throw IllegalStateException("No update source responded")
        }
    }

    /**
     * Read `update.json` from every mirror and keep the newest valid manifest.
     *
     * A mirror can lag behind the source of truth (a failed image-bed sync leaves the older file
     * in place), so returning the first readable manifest would hide a published build. A
     * manifest whose version is not plain dot-separated digits is ignored: that is how a broken
     * CI run (`dev`, `2.4.10-rc1`) is kept from turning the whole update screen into an error.
     */
    private fun fetchManifest(): UpdateManifest? {
        val candidates = listOf(
            AppConfig.APP_UPDATE_MANIFEST_URL to MANIFEST_TIMEOUT_MS,
            AppConfig.APP_UPDATE_MANIFEST_MIRROR_URL to GITHUB_TIMEOUT_MS,
        )
        var newest: UpdateManifest? = null
        var newestCode = Int.MIN_VALUE
        for ((url, timeout) in candidates) {
            val body = fetchText(url, timeout)
            if (body.isNullOrBlank()) continue
            val manifest = JsonUtil.fromJsonSafe(body, UpdateManifest::class.java) ?: continue
            if (normalizeVersion(manifest.version).isEmpty()) continue
            val code = manifest.versionCode.takeIf { it > 0 }
                ?: manifest.versionCodes.values.maxOrNull()
                ?: 0
            LogUtil.i(AppConfig.TAG, "Update manifest ${manifest.version} from $url (code=$code)")
            if (code > newestCode) {
                newest = manifest
                newestCode = code
            }
        }
        return newest
    }

    private fun fromManifest(manifest: UpdateManifest): CheckUpdateResult {
        val version = normalizeVersion(manifest.version)
        if (version.isEmpty()) return CheckUpdateResult(hasUpdate = false)

        val picked = pickFile(manifest, Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
        val routes = buildRoutes(manifest, picked?.second)
        if (routes.isEmpty()) {
            LogUtil.w(AppConfig.TAG, "Update manifest has no usable download route")
            return CheckUpdateResult(hasUpdate = false)
        }

        // The Gradle ABI split rewrites versionCode per split, so the per-ABI value from the
        // manifest is the only one comparable with what this installation reports. When the
        // manifest predates that field, fall back to the version name.
        val targetCode = picked?.let { manifest.versionCodes[it.first] } ?: 0
        val isNewer = if (targetCode > 0) {
            targetCode > BuildConfig.VERSION_CODE
        } else {
            compareVersions(version, BuildConfig.VERSION_NAME) > 0
        }
        if (!isNewer) {
            return CheckUpdateResult(hasUpdate = false)
        }

        LogUtil.i(
            AppConfig.TAG,
            "Found new version: $version (current: ${BuildConfig.VERSION_NAME}), routes=${routes.size}"
        )
        return CheckUpdateResult(
            hasUpdate = true,
            latestVersion = version,
            releaseNotes = manifest.notes,
            downloadUrl = routes.first().url,
            downloadUrls = routes,
            source = routes.first().channel,
            isPreRelease = !manifest.channel.equals("stable", ignoreCase = true),
            // Keyed by file name, not by ABI: the manifest names the exact asset each route serves.
            expectedSha256 = picked?.second?.let { name -> manifest.sha256[name] },
        )
    }

    /**
     * Pick the asset for this device: exact ABI, then `universal`, then any file the manifest
     * listed, so an uncommon ABI still gets an installable package.
     *
     * @return the manifest ABI key and the file name it maps to.
     */
    private fun pickFile(manifest: UpdateManifest, abi: String): Pair<String, String>? {
        val files = manifest.files
        if (files.isEmpty()) return null
        files[abi]?.let { return abi to it }
        files["universal"]?.let { return "universal" to it }
        files.entries.firstOrNull { abi.isNotBlank() && it.key.contains(abi, ignoreCase = true) }
            ?.let { return it.key to it.value }
        val first = files.entries.firstOrNull() ?: return null
        return first.key to first.value
    }

    private fun buildRoutes(manifest: UpdateManifest, fileName: String?): List<UpdateRoute> {
        val name = fileName ?: return emptyList()
        return manifest.sources
            .filter { it.base.isNotBlank() }
            .map { source ->
                UpdateRoute(
                    channel = channelOf(source.channel),
                    url = source.base.trimEnd('/') + "/" + name,
                )
            }
            .distinctBy { it.url }
    }

    private fun channelOf(raw: String): UpdateChannel {
        val value = raw.lowercase()
        return if (value.contains("image") || value.contains("imgbed")) {
            UpdateChannel.IMAGE_BED
        } else {
            UpdateChannel.GITHUB
        }
    }

    /** Stable channel: read the GitHub releases API. Throws when the API is unreachable. */
    private fun checkGitHub(includePreRelease: Boolean): CheckUpdateResult {
        val url = if (includePreRelease) {
            AppConfig.APP_API_URL
        } else {
            AppConfig.APP_API_URL.concatUrl("latest")
        }

        val response = fetchText(url, GITHUB_TIMEOUT_MS)
            ?: throw IllegalStateException("Failed to get release metadata")

        val latestRelease = if (includePreRelease) {
            JsonUtil.fromJsonSafe(response, Array<GitHubRelease>::class.java)?.firstOrNull()
        } else {
            JsonUtil.fromJsonSafe(response, GitHubRelease::class.java)
        } ?: throw IllegalStateException("No release found")

        // A rolling `dev` prerelease or a suffixed tag must never be read as a stable version.
        val latestVersion = normalizeVersion(latestRelease.tagName)
        if (latestVersion.isEmpty()) {
            LogUtil.w(AppConfig.TAG, "Ignoring release tag ${latestRelease.tagName}: not a version")
            return CheckUpdateResult(hasUpdate = false)
        }

        LogUtil.i(
            AppConfig.TAG,
            "Found new version: $latestVersion (current: ${BuildConfig.VERSION_NAME})"
        )

        return if (compareVersions(latestVersion, BuildConfig.VERSION_NAME) > 0) {
            val downloadUrl = getDownloadUrl(latestRelease, Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
            CheckUpdateResult(
                hasUpdate = true,
                latestVersion = latestVersion,
                releaseNotes = latestRelease.body,
                downloadUrl = downloadUrl,
                downloadUrls = listOf(UpdateRoute(UpdateChannel.GITHUB, downloadUrl)),
                source = UpdateChannel.GITHUB,
                isPreRelease = latestRelease.prerelease,
            )
        } else {
            CheckUpdateResult(hasUpdate = false)
        }
    }

    /**
     * Read a URL directly and, when that fails, through the local HTTP proxy used by the core.
     *
     * This is what makes a blocked `api.github.com` still answer on a device that already runs a
     * proxy node: the second attempt rides the tunnel instead of the carrier network.
     */
    private fun fetchText(url: String, timeoutMs: Int): String? {
        val direct = HttpUtil.getUrlContent(UrlContentRequest(url = url, timeout = timeoutMs))
        if (!direct.isNullOrBlank()) return direct

        val httpPort = SettingsManager.getHttpPort()
        val viaProxy = HttpUtil.getUrlContent(
            UrlContentRequest(
                url = url,
                timeout = timeoutMs,
                httpPort = httpPort,
                proxyUsername = SettingsManager.getSocksUsername(),
                proxyPassword = SettingsManager.getSocksPassword(),
            )
        )
        return viaProxy
    }

    /** Normalize `v2.4.10` / `2.4.10` to a comparable version, or "" when it is not one. */
    private fun normalizeVersion(raw: String?): String {
        val value = raw.orEmpty().trim().removePrefix("v").removePrefix("V")
        if (value.isEmpty()) return ""
        return if (VERSION_PATTERN.matches(value)) value else ""
    }

    private fun compareVersions(version1: String, version2: String): Int {
        val v1 = version1.split(".")
        val v2 = version2.split(".")

        for (i in 0 until maxOf(v1.size, v2.size)) {
            val num1 = if (i < v1.size) v1[i].toIntOrNull() ?: 0 else 0
            val num2 = if (i < v2.size) v2[i].toIntOrNull() ?: 0 else 0
            if (num1 != num2) return num1 - num2
        }
        return 0
    }

    /**
     * Pick the release asset for this device.
     *
     * An exact ABI match is preferred, then the universal package, then any APK in the release,
     * so a missing split for an uncommon ABI still yields a working download link.
     */
    private fun getDownloadUrl(release: GitHubRelease, abi: String): String {
        val apks = release.assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        val asset = apks.firstOrNull { abi.isNotBlank() && it.name.contains(abi, ignoreCase = true) }
            ?: apks.firstOrNull { it.name.contains("universal", ignoreCase = true) }
            ?: apks.firstOrNull()
            ?: throw IllegalStateException("No compatible APK found")

        return asset.browserDownloadUrl
    }

    private val VERSION_PATTERN = Regex("""^\d+(\.\d+)*$""")
}
