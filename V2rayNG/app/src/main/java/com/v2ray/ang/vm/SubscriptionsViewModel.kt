package com.v2ray.ang.vm

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.extension.moveItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SubscriptionInfoParser
import com.v2ray.ang.handler.SubscriptionPolicyGroups
import com.v2ray.ang.util.HttpHeaderSnapshot
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.QRCodeDecoder
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException

class SubscriptionsViewModel(application: Application) : BaseViewModel(application) {
    private var qrCodeJob: Job? = null
    /** In-flight or finished header read; a second call while it runs is dropped. */
    private var usageRefreshJob: Job? = null
    private val targetedUsageRefreshJobs = mutableMapOf<String, Job>()
    private val bulkUsageReadSemaphore = Semaphore(2)
    private val targetedUsageReadSemaphore = Semaphore(1)
    /** When the last header read started, so a tab switch does not repeat it. */
    private var lastUsageRefreshAt = 0L
    private var backgroundSubscriptionUpdatePending = false
    private val _qrCode = MutableStateFlow<Bitmap?>(null)
    internal val qrCode = _qrCode.asStateFlow()
    private val subscriptions: MutableList<SubscriptionCache> =
        MmkvManager.decodeSubscriptions().toMutableList()

    private val _subsFlow = MutableStateFlow(subscriptions.toList())
    val subsFlow: StateFlow<List<SubscriptionCache>> = _subsFlow.asStateFlow()

    private val subscriptionUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.getIntExtra("key", 0)) {
                AppConfig.MSG_SUB_UPDATE_RESULT -> reload()
                AppConfig.MSG_SUB_UPDATE_COMPLETE -> {
                    val remainingBatches = intent.getStringExtra("content")?.toIntOrNull() ?: 0
                    if (remainingBatches <= 0 && backgroundSubscriptionUpdatePending) {
                        backgroundSubscriptionUpdatePending = false
                        setLoading(false)
                    }
                    reload()
                }
            }
        }
    }

    init {
        runCatching {
            ContextCompat.registerReceiver(
                app,
                subscriptionUpdateReceiver,
                IntentFilter(AppConfig.BROADCAST_ACTION_ACTIVITY),
                Utils.receiverFlags()
            )
        }.onFailure {
            LogUtil.e(AppConfig.TAG, "Failed to register subscription update receiver", it)
        }
    }

    private val _usageOutcomes = MutableStateFlow<Map<String, UsageOutcome>>(emptyMap())

    /**
     * Result of the last account-header read per subscription id.
     *
     * A card with no numbers has to say which kind of nothing it is: still reading, a panel that
     * sends no account headers, or a request that failed. Without that the list looks unchanged.
     */
    val usageOutcomes: StateFlow<Map<String, UsageOutcome>> = _usageOutcomes.asStateFlow()

    fun getAll(): List<SubscriptionCache> = subscriptions.toList()

    fun reload() {
        subscriptions.clear()
        subscriptions.addAll(MmkvManager.decodeSubscriptions())
        _subsFlow.value = subscriptions.toList()
    }

    fun remove(subId: String): Boolean {
        val changed = subscriptions.removeAll { it.guid == subId }
        if (changed) {
            SettingsManager.removeSubscriptionWithDefault(subId)
            SettingsChangeManager.makeSetupGroupTab()
            // The node page is a different owner; it picks the change up from this timestamp.
            SettingsChangeManager.markNodesChanged()
        }
        _subsFlow.value = subscriptions.toList()
        return changed
    }

    fun update(subId: String, item: SubscriptionItem) {
        val idx = subscriptions.indexOfFirst { it.guid == subId }
        if (idx >= 0) {
            subscriptions[idx] = SubscriptionCache(subId, item)
            MmkvManager.encodeSubscription(subId, item)
            SettingsChangeManager.markNodesChanged()
        }
        _subsFlow.value = subscriptions.toList()
    }

    internal fun shareQRCode(url: String) {
        dismissQRCode()
        qrCodeJob = viewModelScope.launch {
            val bitmap = withContext(Dispatchers.Default) { QRCodeDecoder.createQRCode(url) }
            if (bitmap == null) toastError(R.string.toast_failure)
            _qrCode.value = bitmap
        }
    }

    fun shareClipboard(url: String) {
        Utils.setClipboard(app, url)
        toastSuccess(R.string.toast_success)
    }

    internal fun dismissQRCode() {
        qrCodeJob?.cancel()
        qrCodeJob = null
        _qrCode.value = null
    }

    fun move(fromPosition: Int, toPosition: Int) {
        if (subscriptions.moveItem(fromPosition, toPosition)) {
            MmkvManager.encodeSubsList(subscriptions.mapTo(mutableListOf()) { it.guid })
            SettingsChangeManager.makeSetupGroupTab()
            _subsFlow.value = subscriptions.toList()
        }
    }

    fun updateSubscriptions(subId: String? = null, forceUpdate: Boolean = true) {
        if (isLoading.value) return
        val backgroundUpdate = SubscriptionUpdateViewModel(app).updateSubscriptions(
            subId = subId,
            forceUpdate = forceUpdate,
            onLoadingStateChanged = { loading ->
                if (loading || !backgroundSubscriptionUpdatePending) setLoading(loading)
            },
            onUpdated = { reload() }
        )
        if (backgroundUpdate) backgroundSubscriptionUpdatePending = true
    }

    override fun onCleared() {
        runCatching {
            app.unregisterReceiver(subscriptionUpdateReceiver)
        }.onFailure {
            LogUtil.e(AppConfig.TAG, "Failed to unregister subscription update receiver", it)
        }
        super.onCleared()
    }

    /**
     * Brings back the generated strategy group of one subscription.
     *
     * The node page deletes such a group on request and remembers the choice, so a user who deleted
     * it — or never got one in the first place — needs an explicit way back. Saving the subscription
     * does the same thing; this is the one-tap version on its card.
     */
    fun ensurePolicyGroup(subId: String) {
        if (subId.isBlank()) return
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                SubscriptionPolicyGroups.ensureGroupFor(subId)
            }
            if (created) {
                SettingsChangeManager.makeSetupGroupTab()
                SettingsChangeManager.markNodesChanged()
            }
        }
    }

    /**
     * Re-reads the account headers of every enabled subscription, without downloading a profile.
     *
     * The traffic and expiry a panel reports only arrive on an update, which is why a card could
     * sit on an old — or empty — quota for days. This asks each URL for its headers alone and
     * keeps the result, so opening the subscription list is enough to see the current numbers.
     * Throttled because a tab switch must not hammer the provider; [force] skips the throttle for
     * the card menu's explicit refresh.
     */
    fun refreshUsageInfo(
        force: Boolean = false,
        onDone: (() -> Unit)? = null,
        targetSubId: String? = null
    ) {
        if (targetSubId == null && usageRefreshJob?.isActive == true) {
            // A read is already in flight; the caller that asked now still has to be released, or
            // its pull-to-refresh spinner never stops.
            onDone?.invoke()
            return
        }
        if (targetSubId != null && targetedUsageRefreshJobs[targetSubId]?.isActive == true) {
            onDone?.invoke()
            return
        }
        val now = System.currentTimeMillis()
        if (targetSubId == null && !force && now - lastUsageRefreshAt < USAGE_REFRESH_INTERVAL_MS) {
            onDone?.invoke()
            return
        }

        val targets = subscriptions
            .filter { (targetSubId == null || it.guid == targetSubId) && it.subscription.enabled && it.subscription.url.isNotEmpty() }
            .map { it.guid to it.subscription }
        if (targets.isEmpty()) {
            onDone?.invoke()
            return
        }

        if (targetSubId == null) lastUsageRefreshAt = now
        _usageOutcomes.value = _usageOutcomes.value + targets.associate { (guid, _) -> guid to UsageOutcome.Reading }
        val refreshJob = viewModelScope.launch {
            try {
                coroutineScope {
                    targets.forEach { (guid, requested) ->
                        launch {
                            val semaphore = if (targetSubId == null) {
                                bulkUsageReadSemaphore
                            } else {
                                targetedUsageReadSemaphore
                            }
                            val result = semaphore.withPermit {
                                withContext(Dispatchers.IO) { readUsageInfo(guid, requested) }
                            }
                            val info = result.getOrNull()
                            val outcome = when {
                                result.isFailure -> UsageOutcome.Failed
                                info == null -> UsageOutcome.NoAccountHeaders
                                else -> UsageOutcome.Read
                            }
                            _usageOutcomes.value = _usageOutcomes.value + (guid to outcome)
                            LogUtil.i(
                                AppConfig.TAG,
                                "usage refresh $guid: $outcome${result.exceptionOrNull()?.let { " ($it)" }.orEmpty()}"
                            )
                            if (info == null) return@launch
                            val index = subscriptions.indexOfFirst { it.guid == guid }
                            if (index < 0) return@launch
                            val current = MmkvManager.decodeSubscription(guid) ?: return@launch
                            if (current.url != requested.url || current.lastUpdated != requested.lastUpdated || current.usageInfo == info) {
                                return@launch
                            }
                            val updated = current.copy().apply { usageInfo = info }
                            subscriptions[index] = SubscriptionCache(guid, updated)
                            MmkvManager.encodeSubscription(guid, updated)
                            _subsFlow.value = subscriptions.toList()
                        }
                    }
                }
            } finally {
                if (targetSubId != null) targetedUsageRefreshJobs.remove(targetSubId)
                onDone?.invoke()
            }
        }
        if (targetSubId == null) {
            usageRefreshJob = refreshJob
        } else {
            targetedUsageRefreshJobs[targetSubId] = refreshJob
        }
    }

    /**
     * Reads one subscription's account headers.
     *
     * The local proxy is tried first and a direct connection second, the same pair the subscription
     * update uses: with the core stopped the proxy port answers nothing, and an update still works
     * on a network that can reach the panel directly. Each route is asked with the profile's own
     * user agent and then with a browser one, because panels commonly publish the account headers
     * to a browser and send a bare profile to a client.
     *
     * @return success with the parsed info (null when the panel sent neither account headers nor a
     * notice node), or failure when no route produced a response.
     */
    private fun readUsageInfo(guid: String, subscription: SubscriptionItem): Result<SubscriptionUsageInfo?> {
        val httpPort = SettingsManager.getHttpPort()
        val proxyUsername = SettingsManager.getSocksUsername()
        val proxyPassword = SettingsManager.getSocksPassword()
        var lastError: Throwable? = null
        var answered: HttpHeaderSnapshot? = null
        var answeredPort = DIRECT_CONNECTION

        for (port in intArrayOf(httpPort, DIRECT_CONNECTION)) {
            for ((label, userAgent) in userAgentAttempts(subscription.userAgent)) {
                val attempt = runCatching {
                    HttpUtil.fetchResponseHeaders(
                        UrlContentRequest(
                            url = HttpUtil.toIdnUrl(subscription.url),
                            userAgent = userAgent,
                            requestHeaders = subscription.requestHeaders,
                            timeout = USAGE_REFRESH_TIMEOUT_MS,
                            httpPort = port,
                            proxyUsername = proxyUsername,
                            proxyPassword = proxyPassword
                        )
                    )
                }
                val snapshot = attempt.getOrNull()
                if (snapshot == null) {
                    lastError = attempt.exceptionOrNull()
                    continue
                }
                // The panel answered: record what it actually sent, so a missing quota can be
                // traced to its headers instead of guessed at. Names only — values are account data.
                LogUtil.i(
                    AppConfig.TAG,
                    "usage headers $guid: ua=$label proxy=${port != DIRECT_CONNECTION} " +
                        "hops=${snapshot.hops} accountInfo=${snapshot.accountInfo != null} " +
                        "names=${snapshot.headers.names().sorted().joinToString(",")}"
                )
                if (snapshot.accountInfo != null) return Result.success(parseUsageInfo(snapshot))
                if (answered == null) {
                    answered = snapshot
                    answeredPort = port
                }
            }
        }
        val fallback = answered ?: return Result.failure(lastError ?: IOException("no response"))
        val headerInfo = parseUsageInfo(fallback)
        if (headerInfo != null && (headerInfo.total > 0L || headerInfo.used > 0L || headerInfo.expire > 0L)) {
            return Result.success(headerInfo)
        }
        // No account numbers on any hop: they may still be inside the profile body as the notice
        // nodes airports ship ("剩余流量：...", "套餐到期：..."). The body is read only in this case,
        // because the headers-only path exists to keep a big subscription from being pulled on
        // every visit to the list.
        val bodyInfo = readUsageFromBody(guid, subscription, answeredPort, proxyUsername, proxyPassword)
        return Result.success(bodyInfo ?: headerInfo)
    }

    /**
     * Reads the account numbers out of the profile body, for panels that publish them as notice
     * nodes instead of headers.
     *
     * @return null when the body holds no notice, so the card keeps reporting the panel sent none.
     */
    private fun readUsageFromBody(
        guid: String,
        subscription: SubscriptionItem,
        httpPort: Int,
        proxyUsername: String?,
        proxyPassword: String?,
    ): SubscriptionUsageInfo? {
        return try {
            val body = HttpUtil.getUrlContentWithUserAgent(
                UrlContentRequest(
                    url = HttpUtil.toIdnUrl(subscription.url),
                    userAgent = subscription.userAgent,
                    requestHeaders = subscription.requestHeaders,
                    timeout = USAGE_BODY_TIMEOUT_MS,
                    httpPort = httpPort,
                    proxyUsername = proxyUsername,
                    proxyPassword = proxyPassword
                )
            )
            val info = SubscriptionInfoParser.parseFromProfileText(body.takeIf { it.isNotEmpty() })
            LogUtil.i(AppConfig.TAG, "usage body $guid: bytes=${body.length} parsed=${info != null}")
            info
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "usage body $guid failed", e)
            null
        }
    }

    private fun parseUsageInfo(snapshot: HttpHeaderSnapshot): SubscriptionUsageInfo? =
        SubscriptionInfoParser.parse(
            userInfo = snapshot.accountInfo,
            profileTitle = snapshot.headers["Profile-Title"],
            supportUrl = snapshot.headers["Support-Url"],
            webPageUrl = snapshot.headers["Profile-Web-Page-Url"]
        )

    /** The profile's own user agent first, then the browser one the reference app sends. */
    private fun userAgentAttempts(configured: String?): List<Pair<String, String>> =
        if (configured.isNullOrBlank()) {
            listOf(
                "client" to HttpUtil.DEFAULT_USER_AGENT,
                "browser" to HttpUtil.BROWSER_USER_AGENT
            )
        } else {
            listOf(
                "configured" to configured,
                "browser" to HttpUtil.BROWSER_USER_AGENT
            )
        }
}

/** What the last account-header read produced for one subscription. */
enum class UsageOutcome {
    /** A read is in flight; the card shows it is working on it. */
    Reading,

    /** The panel answered with account headers. */
    Read,

    /** The panel answered, but sent no account headers: there is no quota to show. */
    NoAccountHeaders,

    /** Neither the local proxy nor a direct connection produced a response. */
    Failed,
}

/** How long a read of the account headers stays fresh before the list asks again. */
private const val USAGE_REFRESH_INTERVAL_MS = 5 * 60 * 1000L

/** Headers-only requests are cheap, but a panel that never answers must not hold the list open. */
private const val USAGE_REFRESH_TIMEOUT_MS = 8000

/** Reading the body for notice nodes downloads a whole profile, so it gets the update timeout. */
private const val USAGE_BODY_TIMEOUT_MS = 15000

/** The port value that tells [HttpUtil] to open no local proxy at all. */
private const val DIRECT_CONNECTION = 0
