package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Reachability probe for update sources.
 *
 * The two channels fail in different ways on mainland networks: the image bed is normally
 * reachable directly while `api.github.com` / `github.com` often only answer through the core's
 * local HTTP proxy, and sometimes not at all. Instead of assuming one host works, each route is
 * probed with a one-byte ranged GET — through the local proxy first, then direct — and the first
 * route that answers is used.
 */
object UpdateSourceProbe {

    private const val PROBE_TIMEOUT_SECONDS = 5L
    private const val LOOPBACK = "127.0.0.1"

    /**
     * Whether [url] answers within [timeoutSeconds] through the local proxy on [httpPort] or,
     * failing that, directly.
     */
    suspend fun isReachable(
        url: String,
        httpPort: Int = 0,
        timeoutSeconds: Long = PROBE_TIMEOUT_SECONDS,
    ): Boolean = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext false
        // The local proxy is tried first: this app is excluded from its own VPN, so a direct
        // request leaves over the raw carrier network while a browser leaves through the node.
        // When the release hosts are throttled on the raw path, the direct probe hangs until its
        // timeout and the tunnel — which is already known-good — is never used.
        val ports = buildList {
            if (httpPort > 0) add(httpPort)
            add(0)
        }
        ports.any { port -> probeOnce(url, port, timeoutSeconds) }
    }

    /**
     * Probe [routes] in order and return the first usable one, or null when every route failed.
     *
     * Nothing is cached on purpose: the network can change between an update check and the user
     * tapping download (proxy toggled, VPN connected), and a stale answer would pick the dead host.
     */
    suspend fun firstReachable(routes: List<UpdateRoute>, httpPort: Int = 0): UpdateRoute? {
        for (route in routes) {
            if (route.url.isBlank()) continue
            if (isReachable(route.url, httpPort)) {
                LogUtil.i(AppConfig.TAG, "Update source reachable: ${route.channel.label}")
                return route
            }
            LogUtil.w(AppConfig.TAG, "Update source unreachable: ${route.channel.label}")
        }
        return null
    }

    private fun probeOnce(url: String, httpPort: Int, timeoutSeconds: Long): Boolean {
        return runCatching {
            val client = OkHttpClient.Builder()
                .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .apply {
                    if (httpPort > 0) {
                        proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, httpPort)))
                    }
                }
                .build()

            val requestBuilder = Request.Builder()
                .url(url)
                .get()
                .header("Range", "bytes=0-0")
                .header("Connection", "close")
            if (httpPort > 0) {
                val username = SettingsManager.getSocksUsername()
                val password = SettingsManager.getSocksPassword()
                if (!username.isNullOrBlank() && !password.isNullOrBlank()) {
                    requestBuilder.header("Proxy-Authorization", Credentials.basic(username, password))
                }
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                response.isSuccessful || response.code == 206
            }
        }.getOrElse {
            LogUtil.w(AppConfig.TAG, "Update source probe failed (port=$httpPort): ${it.message}")
            false
        }
    }
}
