package com.v2ray.ang.vm

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.R
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.extension.moveItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SubscriptionInfoParser
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.QRCodeDecoder
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SubscriptionsViewModel(application: Application) : BaseViewModel(application) {
    private var qrCodeJob: Job? = null
    /** In-flight or finished header read; a second call while it runs is dropped. */
    private var usageRefreshJob: Job? = null
    /** When the last header read started, so a tab switch does not repeat it. */
    private var lastUsageRefreshAt = 0L
    private val _qrCode = MutableStateFlow<Bitmap?>(null)
    internal val qrCode = _qrCode.asStateFlow()
    private val subscriptions: MutableList<SubscriptionCache> =
        MmkvManager.decodeSubscriptions().toMutableList()

    private val _subsFlow = MutableStateFlow(subscriptions.toList())
    val subsFlow: StateFlow<List<SubscriptionCache>> = _subsFlow.asStateFlow()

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
        }
        _subsFlow.value = subscriptions.toList()
        return changed
    }

    fun update(subId: String, item: SubscriptionItem) {
        val idx = subscriptions.indexOfFirst { it.guid == subId }
        if (idx >= 0) {
            subscriptions[idx] = SubscriptionCache(subId, item)
            MmkvManager.encodeSubscription(subId, item)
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

    fun updateSubscriptions(subId: String? = null) {
        SubscriptionUpdateViewModel(app).updateSubscriptions(
            subId = subId,
            onLoadingStateChanged = { loading -> setLoading(loading) },
            onUpdated = { reload() }
        )
    }

    /**
     * Re-reads the account headers of every enabled subscription, without downloading a profile.
     *
     * The traffic and expiry a panel reports only arrive on an update, which is why a card could
     * sit on an old — or empty — quota for days. This asks each URL for its headers alone and
     * keeps the result, so opening the subscription list is enough to see the current numbers.
     * Throttled because a tab switch must not hammer the provider.
     */
    fun refreshUsageInfo() {
        if (usageRefreshJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (now - lastUsageRefreshAt < USAGE_REFRESH_INTERVAL_MS) return

        val targets = subscriptions
            .filter { it.subscription.enabled && it.subscription.url.isNotEmpty() }
            .map { it.guid to it.subscription }
        if (targets.isEmpty()) return

        lastUsageRefreshAt = now
        usageRefreshJob = viewModelScope.launch {
            val httpPort = SettingsManager.getHttpPort()
            val proxyUsername = SettingsManager.getSocksUsername()
            val proxyPassword = SettingsManager.getSocksPassword()
            val changed = withContext(Dispatchers.IO) {
                var any = false
                for ((guid, subscription) in targets) {
                    val info = runCatching {
                        val headers = HttpUtil.fetchResponseHeaders(
                            UrlContentRequest(
                                url = HttpUtil.toIdnUrl(subscription.url),
                                userAgent = subscription.userAgent,
                                requestHeaders = subscription.requestHeaders,
                                timeout = USAGE_REFRESH_TIMEOUT_MS,
                                httpPort = httpPort,
                                proxyUsername = proxyUsername,
                                proxyPassword = proxyPassword
                            )
                        ) ?: return@runCatching null
                        SubscriptionInfoParser.parse(
                            userInfo = headers["Subscription-Userinfo"],
                            profileTitle = headers["Profile-Title"],
                            supportUrl = headers["Support-Url"],
                            webPageUrl = headers["Profile-Web-Page-Url"]
                        )
                    }.getOrNull() ?: continue

                    val index = subscriptions.indexOfFirst { it.guid == guid }
                    if (index < 0) continue
                    val current = subscriptions[index].subscription
                    if (current.usageInfo == info) continue
                    val updated = current.copy().apply { usageInfo = info }
                    subscriptions[index] = SubscriptionCache(guid, updated)
                    MmkvManager.encodeSubscription(guid, updated)
                    any = true
                }
                any
            }
            if (changed) _subsFlow.value = subscriptions.toList()
        }
    }
}

/** How long a read of the account headers stays fresh before the list asks again. */
private const val USAGE_REFRESH_INTERVAL_MS = 5 * 60 * 1000L

/** Headers-only requests are cheap, but a panel that never answers must not hold the list open. */
private const val USAGE_REFRESH_TIMEOUT_MS = 8000
