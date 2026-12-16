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
 * The upstream lists do not reveal how people actually route apps. This collector runs only after
 * the user turns the switch on, sends bare package names (no app labels, UIDs or device
 * identifiers), and skips names already in the bundled list or this device's contribution history.
 *
 * Nothing here keeps a timer or a service alive; uploads run only after opt-in and selection
 * changes, with the ViewModel briefly debouncing rapid edits.
 */
object AppListCollector {

    /** Bundled list consulted before anything is sent. */
    const val ASSET_PACKAGE_LIST = "proxy_package_name"
    private const val MAX_UPLOAD_BATCH_SIZE = 100

    /**
     * Largest contribution one automatic upload may carry.
     *
     * The switch is meant to share the few apps a user deliberately routed. A selection above this
     * size comes from a bulk action (select all, invert, list import, automatic selection), and
     * sending it would publish the device's whole app inventory under the user's name. Such a
     * selection is reported as pending instead, so the user can still narrow it down and retry.
     */
    const val MAX_AUTO_UPLOAD_SIZE = 100

    /** Whether [pendingCount] names may be sent without another explicit user action. */
    fun isAutoUploadAllowed(pendingCount: Int): Boolean =
        pendingCount in 1..MAX_AUTO_UPLOAD_SIZE

    /** What one collection attempt did, so the caller can report it without guessing. */
    enum class UploadResult { NoSwitch, NothingNew, NoEndpoint, Success, Failed, BulkSkipped }

    private val packageNamePattern = Regex("^[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)+$")

    /** Outcome of [collect]: the result, plus how many package names it covered. */
    data class Outcome(val result: UploadResult, val count: Int = 0)

    /**
     * The current selection minus names already known or successfully sent to Appwrite.
     *
     * Only the selection counts. The retired ImageBed collector used to feed its own history back
     * in as a backfill source, which made the row report a pending count for apps the user never
     * ticked; that history is no longer read.
     *
     * Compared by whole package name, not by substring: the legacy `contains` matching is how the
     * proxy list is applied, but the same looseness here would let a prefix of an installed
     * package stand in for the package itself.
     */
    fun pending(
        selected: Collection<String>,
        known: Set<String>,
        uploaded: Set<String>
    ): List<String> =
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

    /** Extracts only package identifiers from a TablesDB list response. */
    fun parseAppwritePackageRows(content: String?): Set<String> {
        val rows = JsonUtil.parseString(content)?.getAsJsonArray("rows") ?: return emptySet()
        return rows.mapNotNull { row ->
            row.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?.get("packageName")
                ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString
                ?.takeIf { packageNamePattern.matches(it) }
        }.toSet()
    }

    /** Joins the upstream GitHub list with Appwrite contributions as newline-separated names. */
    fun mergeProxyLists(githubList: String?, appwritePackages: Collection<String>): String =
        (githubList.orEmpty().lineSequence().map { it.trim() } + appwritePackages.asSequence())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(System.lineSeparator())

    /** Converts the screen's selected set to the positive proxy list shared with other users. */
    fun proxyPackages(installed: Collection<String>, selected: Set<String>, bypassApps: Boolean): Set<String> =
        if (bypassApps) installed.filterNot { it in selected }.toSet() else selected

    /** Payload contains only the contributed package identifiers. */
    fun buildPayload(packages: List<String>): String =
        JsonUtil.toJson(mapOf("packages" to packages))

    /**
     * Sends the not-yet-known part of [selected] and records what happened.
     *
     * The contribution history is written only when the upload reached Appwrite. A failed request
     * writes nothing, so the same names stay pending and the user can retry instead of losing them
     * to a silent local mark.
     *
     * Bulk selections are refused here as well, not only at the call site: this object is the
     * single upload path, so the limit has to hold without every caller remembering it.
     */
    suspend fun collect(
        context: Context,
        selected: Set<String>
    ): Outcome =
        withContext(Dispatchers.IO) {
            if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_APP_LIST_COLLECT, false)) {
                return@withContext Outcome(UploadResult.NoSwitch)
            }
            val known = knownFromAsset(context)
            val packages = pending(selected, known, uploadedSet())
            if (packages.isEmpty()) return@withContext Outcome(UploadResult.NothingNew)
            if (!isAutoUploadAllowed(packages.size)) {
                LogUtil.w(
                    AppConfig.TAG,
                    "Refused bulk contribution of ${packages.size} package names; left pending"
                )
                return@withContext Outcome(UploadResult.BulkSkipped, packages.size)
            }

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

            rememberUploaded(packages)
            Outcome(UploadResult.Success, packages.size)
        }

    /** Package names this device has contributed successfully. */
    fun uploadedSet(): Set<String> =
        MmkvManager.decodeSettingsStringSet(AppConfig.PREF_APP_LIST_APPWRITE_UPLOADED_SET)?.toSet().orEmpty()

    /**
     * The part of [uploaded] the public table still carries.
     *
     * `uploaded` is this device's proof that a name reached Appwrite, so a name the server copy no
     * longer has was removed there — a rollback of a bad batch, or a write that only looked
     * successful. Keeping it locally would show a "sent" count the table cannot back up.
     */
    fun survivingUploads(uploaded: Set<String>, serverPackages: Set<String>): Set<String> =
        uploaded.intersect(serverPackages)

    /**
     * Rewrites the local contribution history so it only claims names the table still carries.
     *
     * @return true when the stored set had to change.
     */
    fun reconcileUploaded(serverPackages: Set<String>): Boolean {
        val uploaded = uploadedSet()
        val kept = survivingUploads(uploaded, serverPackages)
        if (kept == uploaded) return false
        MmkvManager.encodeSettings(
            AppConfig.PREF_APP_LIST_APPWRITE_UPLOADED_SET,
            kept.toMutableSet()
        )
        return true
    }

    /** Records the names this upload actually sent, which is what the row counts as `sent`. */
    private fun rememberUploaded(sent: Collection<String>) {
        val uploaded = uploadedSet().toMutableSet()
        if (uploaded.addAll(sent)) {
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_APPWRITE_UPLOADED_SET, uploaded)
        }
    }

    /**
     * Names that stopped using the proxy and are therefore no longer true of this device.
     *
     * A contribution says "this app uses the proxy", so unticking the app has to retract the
     * name. Only names this device sent are candidates: it must not remove a row another device
     * contributed.
     */
    fun withdrawCandidates(
        previousProxy: Set<String>,
        currentProxy: Set<String>,
        uploaded: Set<String>
    ): Set<String> =
        (previousProxy - currentProxy).intersect(uploaded)

    /**
     * Retracts [packages] from the public table and drops them from this device's history.
     *
     * The Function reports a missing row as success, so a retry after a partially applied request
     * converges instead of failing forever.
     */
    suspend fun withdraw(packages: Collection<String>): Boolean =
        withContext(Dispatchers.IO) {
            val targets = packages.filter { it.isNotBlank() }.distinct()
            if (targets.isEmpty()) return@withContext true
            for (chunk in targets.chunked(MAX_UPLOAD_BATCH_SIZE)) {
                val body = JsonUtil.toJson(
                    mapOf(
                        "body" to buildWithdrawPayload(chunk),
                        "async" to false,
                        "method" to "POST"
                    )
                )
                val send = { port: Int ->
                    HttpUtil.postAppwriteFunctionExecution(
                        url = AppConfig.APP_LIST_COLLECT_UPLOAD_URL,
                        body = body,
                        projectId = AppConfig.APP_LIST_COLLECT_PROJECT_ID,
                        httpPort = port,
                        proxyUsername = if (port == 0) null else SettingsManager.getSocksUsername(),
                        proxyPassword = if (port == 0) null else SettingsManager.getSocksPassword()
                    )
                }
                val accepted = send(0) || send(SettingsManager.getHttpPort())
                if (!accepted) {
                    LogUtil.w(AppConfig.TAG, "Collector rejected withdrawing ${chunk.size} package names")
                    return@withContext false
                }
            }
            forgetUploaded(targets)
            true
        }

    /** Withdraw payload: the same package list plus the action that retracts it. */
    fun buildWithdrawPayload(packages: List<String>): String =
        JsonUtil.toJson(mapOf("packages" to packages, "action" to "withdraw"))

    private fun forgetUploaded(withdrawn: Collection<String>) {
        val uploaded = uploadedSet()
        val kept = uploaded - withdrawn.toSet()
        if (kept != uploaded) {
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_APPWRITE_UPLOADED_SET, kept.toMutableSet())
        }
    }

    /**
     * Names this device sent earlier, still routes through the proxy, and the table no longer
     * carries.
     *
     * Withdrawal removes a row for every device, so a device that still proxies the same app has to
     * re-assert it the next time its contribution screen is opened; otherwise one user's untick
     * erases the entry for everyone until someone changes their selection again.
     */
    fun reassertCandidates(
        priorUploads: Set<String>,
        currentProxy: Set<String>,
        serverPackages: Set<String>
    ): Set<String> =
        (currentProxy intersect priorUploads) - serverPackages
}
