package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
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
    private const val MAX_UPLOAD_BATCH_SIZE = 100

    /** What one collection attempt did, so the caller can report it without guessing. */
    enum class UploadResult { NoSwitch, NothingNew, NoEndpoint, Success, Failed }

    /** Outcome of [collect]: the result, plus how many package names it covered. */
    data class Outcome(val result: UploadResult, val count: Int = 0)

    /**
     * The current selection plus legacy ImageBed contribution history, minus names already known
     * or successfully sent to Appwrite. Legacy ImageBed history is a backfill source, not proof
     * that those names reached the new Appwrite table.
     *
     * Compared by whole package name, not by substring: the legacy `contains` matching is how the
     * proxy list is applied, but the same looseness here would let a prefix of an installed
     * package stand in for the package itself.
     */
    fun pending(
        selected: Collection<String>,
        known: Set<String>,
        uploaded: Set<String>,
        legacyLearned: Set<String> = emptySet()
    ): List<String> =
        (selected.asSequence() + legacyLearned.asSequence())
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

    /** Payload contains only the contributed package identifiers. */
    fun buildPayload(packages: List<String>): String =
        JsonUtil.toJson(mapOf("packages" to packages))

    /**
     * Sends the not-yet-known part of [selected] and records what happened.
     *
     * The learned set is written only when the contribution reached Appwrite. A failed request
     * writes nothing, so the same names
     * stay pending and the user can retry instead of losing them to a silent local mark.
     */
    suspend fun collect(context: Context, selected: Set<String>): Outcome =
        withContext(Dispatchers.IO) {
            if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_APP_LIST_COLLECT, false)) {
                return@withContext Outcome(UploadResult.NoSwitch)
            }
            val known = knownFromAsset(context)
            val packages = pending(selected, known, uploadedSet(), learnedSet())
            if (packages.isEmpty()) return@withContext Outcome(UploadResult.NothingNew)

            // Keep the public Appwrite request bounded; a failed later chunk is safe to retry
            // because the function stores each package under a deterministic row ID.
            for (packagesChunk in packages.chunked(MAX_UPLOAD_BATCH_SIZE)) {
                val body = JsonUtil.toJson(
                    mapOf(
                        "body" to buildPayload(packagesChunk),
                        "async" to false,
                        "method" to "POST"
                    )
                )
                val upload = { port: Int ->
                    HttpUtil.postAppwriteFunctionExecution(
                        url = AppConfig.APP_LIST_COLLECT_UPLOAD_URL,
                        body = body,
                        projectId = AppConfig.APP_LIST_COLLECT_PROJECT_ID,
                        httpPort = port,
                        proxyUsername = if (port == 0) null else SettingsManager.getSocksUsername(),
                        proxyPassword = if (port == 0) null else SettingsManager.getSocksPassword()
                    )
                }
                // Direct first, then through the local inbound, matching other app requests.
                val accepted = upload(0) || upload(SettingsManager.getHttpPort())
                if (!accepted) {
                    LogUtil.w(AppConfig.TAG, "Collector rejected ${packages.size} package names; left pending")
                    return@withContext Outcome(UploadResult.Failed, packages.size)
                }
            }

            rememberLearned(selected)
            MmkvManager.encodeSettings(
                AppConfig.PREF_APP_LIST_APPWRITE_UPLOADED_SET,
                (uploadedSet() + packages).toMutableSet()
            )
            Outcome(UploadResult.Success, packages.size)
        }

    /** Package names this device has contributed successfully. */
    fun uploadedSet(): Set<String> =
        MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_APPWRITE_UPLOADED_SET)?.toSet().orEmpty()

    /** Package names the legacy ImageBed collector remembers as locally contributed. */
    fun learnedSet(): Set<String> =
        MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_LEARNED_SET)?.toSet().orEmpty()

    /** Retains prior collector behavior so opted-in selections remain available for backfill. */
    private fun rememberLearned(selected: Set<String>) {
        val learned = learnedSet().toMutableSet()
        if (learned.addAll(selected.filter { it.isNotBlank() })) {
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_LEARNED_SET, learned)
        }
    }
}
