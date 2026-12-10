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
 * list or an earlier upload already carries.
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
     * The part of [selected] that no known list and no earlier upload already has.
     *
     * Compared against [known] and [uploaded] by whole package name, not by substring: the legacy
     * `contains` matching is how the proxy list is applied, but the same looseness here would let a
     * prefix of an installed package stand in for the package itself.
     */
    fun pending(selected: Collection<String>, known: Set<String>, uploaded: Set<String>): List<String> =
        selected.asSequence()
            .filter { it.isNotBlank() }
            .filterNot { it in known || it in uploaded }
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
     * Counts shown on the settings row: how many names would go out now, and how many already did.
     */
    fun stats(context: Context, selected: Set<String>): Pair<Int, Int> {
        val known = knownFromAsset(context)
        val uploaded = uploadedSet()
        return pending(selected, known, uploaded).size to uploaded.size
    }

    /**
     * Sends the not-yet-known part of [selected] and records what the peer accepted.
     *
     * The learned set is written before the request on purpose: even with no endpoint configured
     * the local list grows, which is what makes the switch useful offline.
     */
    suspend fun collect(context: Context, selected: Set<String>): Outcome =
        withContext(Dispatchers.IO) {
            if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_APP_LIST_COLLECT, false)) {
                return@withContext Outcome(UploadResult.NoSwitch)
            }
            val known = knownFromAsset(context)
            val uploaded = uploadedSet()
            val packages = pending(selected, known, uploaded)
            if (packages.isEmpty()) return@withContext Outcome(UploadResult.NothingNew)

            rememberLearned(selected)

            val url = AppConfig.APP_LIST_COLLECT_URL
            if (url.isBlank()) {
                LogUtil.w(
                    AppConfig.TAG,
                    "Collector endpoint is not configured; kept ${packages.size} package names locally"
                )
                return@withContext Outcome(UploadResult.NoEndpoint, packages.size)
            }

            if (!HttpUtil.postJson(url, buildPayload(packages, BuildConfig.VERSION_NAME))) {
                return@withContext Outcome(UploadResult.Failed, packages.size)
            }
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_UPLOADED_SET, (uploaded + packages).toMutableSet())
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

    /** Package names every contribution of this device has added, uploaded or not. */
    fun learnedSet(): Set<String> =
        MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_LEARNED_SET)?.toSet().orEmpty()
}
