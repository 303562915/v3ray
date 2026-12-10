package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opt-in collection of the per-app proxy selection.
 *
 * Both package lists this app consults (`assets/proxy_package_name` and the remote `proxy.txt`) are
 * inherited from upstream, so the project learns nothing from how people actually route apps. This
 * collector is the only path that could: it runs only after the user turns the switch on, sends
 * bare package names (no app labels, no UIDs, no device identifiers) and skips everything a known
 * list, the local learned set or an earlier upload already carries.
 *
 * Nothing here keeps a timer or a service alive; it is one request per explicit action.
 */
object AppListCollector {

    /** Bundled list consulted before anything is sent. */
    const val ASSET_PACKAGE_LIST = "proxy_package_name"

    /** What one collection attempt did, so the caller can report it without guessing. */
    enum class UploadResult { NoSwitch, NothingNew, NoEndpoint, Success, Failed }

    /** Outcome of [collect]: the result, plus how many package names it covered. */
    data class Outcome(val result: UploadResult, val count: Int = 0)

    /**
     * The part of [selected] that no known list, no earlier upload and no recorded contribution
     * already has.
     *
     * Compared by whole package name, not by substring: the legacy `contains` matching is how the
     * proxy list is applied, but the same looseness here would let a prefix of an installed
     * package stand in for the package itself.
     */
    fun pending(
        selected: Collection<String>,
        known: Set<String>,
        learned: Set<String>,
        uploaded: Set<String>
    ): List<String> =
        selected.asSequence()
            .filter { it.isNotBlank() }
            .filterNot { it in known || it in learned || it in uploaded }
            .distinct()
            .sorted()
            .toList()

    /** Package names carried by the bundled asset list, taken as whole lines. */
    fun knownFromAsset(context: Context): Set<String> {
        val text = Utils.readTextFromAssets(context, ASSET_PACKAGE_LIST)
        return text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    /** Payload shape the collector service reads. */
    fun buildPayload(packages: List<String>, versionName: String): String =
        JsonUtil.toJson(
            mapOf(
                "app" to "v3ray",
                "versionName" to versionName,
                "packages" to packages
            )
        )

    /**
     * Sends the not-yet-known part of [selected] and records what happened.
     *
     * The learned set is written only when the contribution reached a destination — the endpoint or,
     * with no endpoint configured, this device. A failed request writes nothing, so the same names
     * stay pending and the user can retry instead of losing them to a silent local mark.
     */
    suspend fun collect(context: Context, selected: Set<String>): Outcome =
        withContext(Dispatchers.IO) {
            if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_APP_LIST_COLLECT, false)) {
                return@withContext Outcome(UploadResult.NoSwitch)
            }
            val known = knownFromAsset(context)
            val packages = pending(selected, known, learnedSet(), uploadedSet())
            if (packages.isEmpty()) return@withContext Outcome(UploadResult.NothingNew)

            val body = buildPayload(packages, BuildConfig.VERSION_NAME)
            val url = AppConfig.APP_LIST_COLLECT_URL
            if (url.isBlank()) {
                LogUtil.w(
                    AppConfig.TAG,
                    "Collector endpoint is not configured; kept ${packages.size} package names locally"
                )
                rememberLearned(selected)
                return@withContext Outcome(UploadResult.NoEndpoint, packages.size)
            }

            // Direct first, then through the local inbound — the same order the proxy-list download
            // uses, because a device that only runs the local proxy cannot reach the endpoint
            // directly and one with the VPN up already has its traffic routed anyway.
            val accepted = HttpUtil.postJson(url, body) || HttpUtil.postJson(
                url = url,
                body = body,
                httpPort = SettingsManager.getHttpPort(),
                proxyUsername = SettingsManager.getSocksUsername(),
                proxyPassword = SettingsManager.getSocksPassword()
            )
            if (!accepted) {
                LogUtil.w(AppConfig.TAG, "Collector rejected ${packages.size} package names; left pending")
                return@withContext Outcome(UploadResult.Failed, packages.size)
            }

            rememberLearned(selected)
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_UPLOADED_SET, (uploadedSet() + packages).toMutableSet())
            Outcome(UploadResult.Success, packages.size)
        }

    /** Merges [selected] into the local learned set; returns whether anything was new. */
    fun rememberLearned(selected: Set<String>): Boolean {
        val learned = MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_LEARNED_SET)?.toMutableSet()
            ?: mutableSetOf()
        val added = learned.addAll(selected.filter { it.isNotBlank() })
        if (added) {
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_LEARNED_SET, learned)
        }
        return added
    }

    /** Package names this device has contributed successfully. */
    fun uploadedSet(): Set<String> =
        MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_UPLOADED_SET)?.toSet().orEmpty()

    /** Package names this device has contributed, uploaded or kept locally. */
    fun learnedSet(): Set<String> =
        MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_LEARNED_SET)?.toSet().orEmpty()
}
