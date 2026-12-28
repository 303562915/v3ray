package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.IPAPIInfo
import com.v2ray.ang.dto.IPQualityInfo
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.enums.IpQuality
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.IpPurity
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object SpeedtestManager {

    /** What one multi-stream run produced: the rate, the bytes read and the target used. */
    data class DownloadStats(
        val mbps: Double,
        val bytes: Long,
        val elapsedMs: Long,
        /** The target that actually served bytes; null when nothing was read. */
        val url: String?,
        /** True when a stream used its whole share, so the aggregate may be truncated. */
        val capped: Boolean = false,
    )

    /** A short timeout on purpose: this lookup runs on top of the delay test and must not stall it. */
    private const val IP_QUALITY_TIMEOUT_MS = 3_000

    /**
     * Budget for one exit-geo request and how many times the configured endpoint is asked before
     * the backups are used. The whole fallback chain stays inside a few seconds so the card's
     * unknown state arrives while the user is still looking at it.
     */
    private const val GEO_LOOKUP_TIMEOUT_MS = 3_500
    private const val GEO_LOOKUP_ATTEMPTS = 2
    private const val GEO_LOOKUP_RETRY_MS = 200L

    data class RemoteEndpointInfo(
        val country: String?,
        val ipAddress: String?,
        val quality: IpQuality? = null,
        val organization: String? = null,
        /** Local 0-100 cleanliness estimate; null when the line type never answered. */
        val purity: Int? = null,
        /** Whether the separate, slower quality lookup has completed (successfully or not). */
        val qualityChecked: Boolean = false,
    ) {
        /**
         * Applies the slower lookup without discarding the useful estimate from the geo response.
         * A timeout is not a negative purity score; it means the estimate is all we have.
         */
        fun withQualityRefinement(refined: RemoteEndpointInfo?): RemoteEndpointInfo = copy(
            quality = refined?.quality ?: quality,
            organization = refined?.organization?.takeIf { it.isNotBlank() } ?: organization,
            purity = refined?.purity ?: purity,
            qualityChecked = true,
        )
    }

    /** One answer from the quality endpoint: the class, who runs it, and how clean it looks. */
    private data class QualityLookup(
        val quality: IpQuality,
        val organization: String?,
        val purity: Int?,
    )

    /**
     * Measures the time taken to establish a TCP connection to a given URL and port.
     *
     * @param url The URL to connect to.
     * @param port The port to connect to.
     * @return The connection time in milliseconds, or -1 if the connection failed.
     */
    fun socketConnectTime(url: String, port: Int, timeoutMs: Int = 1500): Long {
        var socket: Socket? = null
        val start = System.currentTimeMillis()

        try {
            socket = Socket()
            socket.connect(InetSocketAddress(url, port), timeoutMs)

            return System.currentTimeMillis() - start
        } catch (e: UnknownHostException) {
            LogUtil.e(AppConfig.TAG, "Unknown host: $url", e)
        } catch (e: IOException) {
            LogUtil.e(AppConfig.TAG, "socketConnectTime IOException: ${e.message}")
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to establish socket connection to $url:$port", e)
        } finally {
            socket?.let { s ->
                try {
                    if (!s.isClosed) {
                        s.close()
                    }
                } catch (closeEx: IOException) {
                }
            }
        }
        return -1
    }

    /**
     * Reads the exit address the app is currently using.
     *
     * @param direct When true the lookup bypasses the local proxy and goes out over the system
     *   network, which is what the home page shows while the tunnel is off ("what am I on right
     *   now"), and mirrors what the reference client calls the DIRECT outbound.
     * @param httpPortOverride Reads through this local port instead of the configured one. A node
     *   probe runs its own throwaway inbound, so the answer describes that node's exit rather than
     *   whatever the tunnel currently uses.
     * @param thorough Passed to [getRemoteIpGeo]: false keeps a probe on the configured endpoint
     *   only, because a batch measures many nodes and cannot spend the fallback budget on each.
     */
    fun getRemoteIPInfo(
        direct: Boolean = false,
        httpPortOverride: Int? = null,
        thorough: Boolean = true,
    ): RemoteEndpointInfo? {
        val geo = getRemoteIpGeo(direct, httpPortOverride, thorough) ?: return null
        val ip = geo.ipAddress ?: return geo
        val httpPort = httpPortOverride ?: if (direct) 0 else SettingsManager.getHttpPort()
        val refined = getRemoteIpQuality(ip, httpPort)
        return geo.withQualityRefinement(refined)
    }

    /**
     * Geo-only answer: IP + country + operator-derived class, from one request and no quality lookup.
     *
     * This is what the status card shows first, so a slow or unreachable quality endpoint never
     * delays the address itself.
     *
     * Endpoints are tried in order, and the configured one gets a second chance: the answer drives
     * a card that would otherwise shimmer until the tunnel stops, and one 429/5xx from a free
     * service is not worth leaving the address unknown for the rest of the session.
     *
     * @param thorough False for a caller with its own tight budget (a node probe measures many
     *   nodes): only the first endpoint is asked, once.
     */
    fun getRemoteIpGeo(
        direct: Boolean = false,
        httpPortOverride: Int? = null,
        thorough: Boolean = true,
    ): RemoteEndpointInfo? {
        val httpPort = httpPortOverride ?: if (direct) 0 else SettingsManager.getHttpPort()
        if (httpPort == 0 && !direct) return null

        val custom = MmkvManager.decodeSettingsString(AppConfig.PREF_IP_API_URL)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val urls = when {
            custom != null -> listOf(custom)
            thorough -> AppConfig.IP_API_URLS
            else -> AppConfig.IP_API_URLS.take(1)
        }
        val attempts = if (thorough) GEO_LOOKUP_ATTEMPTS else 1
        val proxyUsername = SettingsManager.getSocksUsername()
        val proxyPassword = SettingsManager.getSocksPassword()

        repeat(attempts) { attempt ->
            if (attempt > 0) Thread.sleep(GEO_LOOKUP_RETRY_MS)
            val info = if (custom == null && thorough && urls.size > 1) {
                firstSuccessfulGeoResponse(urls, httpPort, proxyUsername, proxyPassword, attempt + 1)
            } else {
                readGeoResponse(urls.single(), httpPort, proxyUsername, proxyPassword, attempt + 1)
            }
            if (info != null) return info
        }

        // Last resort after every endpoint failed through the proxy: the local inbound may not be
        // listening at all (the local proxy switch is off, or the port failed to bind). In VPN mode
        // the system network still leaves through the tunnel, so one request without the proxy
        // answers the card instead of leaving it unknown for the session.
        if (thorough && httpPort != 0) {
            val content = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = urls.first(),
                    timeout = GEO_LOOKUP_TIMEOUT_MS,
                    httpPort = 0,
                )
            )
            val direct = content?.let { parseGeoResponse(it) }
            if (direct != null) return direct
            LogUtil.w(AppConfig.TAG, "Exit geo lookup failed without the local proxy as well")
        }
        return null
    }

    private fun firstSuccessfulGeoResponse(
        urls: List<String>,
        httpPort: Int,
        proxyUsername: String?,
        proxyPassword: String?,
        attempt: Int,
    ): RemoteEndpointInfo? {
        val executor = Executors.newFixedThreadPool(urls.size)
        val completion = ExecutorCompletionService<RemoteEndpointInfo?>(executor)
        val requests = urls.map { url ->
            completion.submit(Callable {
                try {
                    readGeoResponse(url, httpPort, proxyUsername, proxyPassword, attempt)
                } catch (error: Exception) {
                    LogUtil.w(AppConfig.TAG, "Exit geo lookup failed for " + url + " (attempt " + attempt + "): " + error.message)
                    null
                }
            })
        }
        return try {
            repeat(urls.size) {
                completion.take().get()?.let { return it }
            }
            null
        } finally {
            requests.forEach { it.cancel(true) }
            executor.shutdownNow()
        }
    }

    private fun readGeoResponse(
        url: String,
        httpPort: Int,
        proxyUsername: String?,
        proxyPassword: String?,
        attempt: Int,
    ): RemoteEndpointInfo? {
        val content = HttpUtil.getUrlContent(
            UrlContentRequest(
                url = url,
                timeout = GEO_LOOKUP_TIMEOUT_MS,
                httpPort = httpPort,
                proxyUsername = proxyUsername,
                proxyPassword = proxyPassword
            )
        )
        return content?.let(::parseGeoResponse).also { info ->
            if (info == null) {
                LogUtil.w(AppConfig.TAG, "Exit geo lookup failed: " + url + " (attempt " + attempt + ")")
            }
        }
    }

    /**
     * Reads one geo answer. The endpoints disagree on field names only, so every shape is mapped
     * here instead of at each call site, and a body that names neither an address nor a country is
     * treated as no answer at all.
     */
    internal fun parseGeoResponse(content: String): RemoteEndpointInfo? {
        val ipInfo = JsonUtil.fromJsonSafe(content, IPAPIInfo::class.java) ?: return null

        val ip = listOf(
            ipInfo.ip,
            ipInfo.clientIp,
            ipInfo.ip_addr,
            ipInfo.query
        ).firstOrNull { !it.isNullOrBlank() }

        val country = listOf(
            ipInfo.country_code,
            ipInfo.country,
            ipInfo.countryCode,
            ipInfo.location?.country_code,
            ipInfo.location?.country
        ).firstOrNull { !it.isNullOrBlank() }

        if (ip == null && country == null) return null

        val organization = ipInfo.organization?.takeIf { it.isNotBlank() }
            ?: ipInfo.isp?.takeIf { it.isNotBlank() }
            ?: ipInfo.org?.takeIf { it.isNotBlank() }
        val quality = organization?.let(::classifyByOperator)
        return RemoteEndpointInfo(
            country = country,
            ipAddress = ip,
            quality = quality,
            organization = organization,
            purity = IpPurity.score(quality),
        )
    }

    /**
     * Quality endpoint only: refines the class, operator and purity from the address itself.
     * Returns null when the endpoint does not answer, so callers keep the geo-derived estimate.
     */
    fun getRemoteIpQuality(ip: String, httpPort: Int): RemoteEndpointInfo? {
        val quality = queryIpQuality(ip, httpPort) ?: return null
        return RemoteEndpointInfo(
            country = null,
            ipAddress = ip,
            quality = quality.quality,
            organization = quality.organization,
            purity = quality.purity,
        )
    }

    /**
     * Last-resort classification from the operator name, used when the quality endpoint does not
     * answer. A hosting brand in the name means datacenter; anything else is treated as a line from
     * an ordinary carrier, which is what the label is for.
     */
    private fun classifyByOperator(organization: String): IpQuality {
        val name = organization.uppercase()
        val datacenter = listOf(
            "AMAZON", "AWS", "GOOGLE", "GCP", "MICROSOFT", "AZURE", "CLOUDFLARE", "DIGITALOCEAN",
            "HETZNER", "OVH", "VULTR", "LINODE", "AKAMAI", "ORACLE", "ALIBABA", "ALICLOUD",
            "TENCENT", "CONTABO", "SCALEWAY", "LEASEWEB", "M247", "CHOOPA", "DATACENTER",
            "DATA CENTER", "HOSTING", "SERVER", "CLOUD", "VPS"
        )
        return if (datacenter.any { name.contains(it) }) IpQuality.Datacenter
        else IpQuality.Residential
    }

    /**
     * Asks the quality endpoint what kind of address the exit is, so the home page can label it
     * residential or datacenter like the reference client does.
     *
     * Any failure returns null and simply leaves the label off — this is decoration on top of the
     * delay test, never a reason to fail it.
     */
    private fun queryIpQuality(ip: String, httpPort: Int): QualityLookup? {
        return runCatching {
            val content = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = AppConfig.IP_QUALITY_API_URL + ip,
                    timeout = IP_QUALITY_TIMEOUT_MS,
                    httpPort = httpPort,
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword(),
                )
            ) ?: return@runCatching null
            val info = JsonUtil.fromJsonSafe(content, IPQualityInfo::class.java)
                ?: return@runCatching null

            val hosting = info.is_datacenter == true ||
                info.asn?.type?.equals("hosting", ignoreCase = true) == true ||
                info.company?.type?.equals("hosting", ignoreCase = true) == true
            val quality = when {
                hosting -> IpQuality.Datacenter
                info.is_mobile == true -> IpQuality.Mobile
                info.is_proxy == true || info.is_vpn == true -> IpQuality.Proxy
                else -> IpQuality.Residential
            }
            QualityLookup(
                quality = quality,
                organization = info.company?.name?.takeIf { it.isNotBlank() } ?: info.asn?.org,
                purity = IpPurity.score(quality, info),
            )
        }.getOrNull()
    }

    /**
     * Downloads [url] through a local proxy port and reports the achieved downstream in Mbit/s.
     *
     * One connection, a fixed time budget and a byte cap: a probe must cost a bounded amount of
     * traffic and must end even when the line is faster than the budget allows. The first bytes
     * count from the moment the request starts, so a slow handshake reduces the result — that is
     * the honest number for "can this node stream".
     *
     * @return 0 when the request failed or no byte arrived.
     */
    /**
     * Downloads from the first target that answers and reports the achieved downstream in Mbit/s.
     *
     * Several targets are tried in order because no single speed-test host is reachable from every
     * node: one that is blocked turns a perfectly good node into a zero. The measurement itself is
     * still one connection with a fixed time and byte budget, as [measureDownloadMbpsFrom] does it.
     */
    /**
     * Times one real HTTP round trip through [httpPort] (protocol, TLS and the response), which is
     * what "is this node usable" actually means. Returns -1 when the request fails.
     *
     * The URL is a 204 endpoint: no body to read, so the number is the round trip itself.
     */
    fun measureHttpDelay(
        httpPort: Int,
        url: String = AppConfig.DELAY_TEST_URL,
        timeoutMs: Int = 6_000,
    ): Long {
        if (httpPort == 0) return -1L
        val resolvedUrl = url.takeIf { it != AppConfig.DELAY_TEST_URL }
            ?: SettingsManager.getDelayTestUrl()
        val client = OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(AppConfig.LOOPBACK, httpPort)))
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
        val start = System.nanoTime()
        return try {
            val request = Request.Builder()
                .url(resolvedUrl)
                .get()
                .header("Connection", "close")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return -1L
                (System.nanoTime() - start) / 1_000_000
            }
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Probe HTTP delay failed: ${e.message}")
            -1L
        }
    }

    fun measureDownloadMbps(
        httpPort: Int,
        urls: List<String> = AppConfig.SPEED_TEST_URLS_QUICK,
        budgetMs: Long = PROBE_SPEED_BUDGET_MS,
        maxBytes: Long = PROBE_SPEED_MAX_BYTES,
        onSample: ((Double) -> Unit)? = null,
        connections: Int = SPEED_TEST_CONNECTIONS,
    ): DownloadStats {
        if (httpPort == 0 || urls.isEmpty() || connections <= 0) {
            return DownloadStats(0.0, 0L, 0L, null)
        }
        val selectedUrl = SettingsManager.getSpeedTestUrl()
        val targets = buildList {
            add(selectedUrl)
            addAll(urls.filterNot { it == selectedUrl })
        }
        val start = System.nanoTime()
        val deadline = start + budgetMs * 1_000_000
        val total = AtomicLong(0)
        val warmupEndAt = AtomicLong(0)
        val windowBytes = AtomicLong(0)
        val windowLastAt = AtomicLong(0)
        val lastSampleAt = AtomicLong(0)
        val servedUrl = AtomicReference<String?>(null)
        // Each stream gets an equal share so one fast connection cannot eat the whole budget
        // while the other streams are still connecting; the shared total remains the hard bound.
        val perConnection = (maxBytes / connections).coerceAtLeast(1L)
        val pool = Executors.newFixedThreadPool(connections)
        val results = ArrayList<StreamResult>(connections)
        try {
            val tasks = (0 until connections).map { index ->
                Callable {
                    downloadInto(
                        httpPort = httpPort,
                        urls = targets,
                        firstUrlIndex = 0,
                        streamMaxBytes = perConnection,
                        sharedMaxBytes = maxBytes,
                        deadlineNanos = deadline,
                        total = total,
                        warmupEndAt = warmupEndAt,
                        windowBytes = windowBytes,
                        windowLastAt = windowLastAt,
                        lastSampleAt = lastSampleAt,
                        servedUrl = servedUrl,
                        onSample = onSample,
                    )
                }
            }
            pool.invokeAll(tasks).forEach { future ->
                runCatching { future.get() }.getOrNull()?.let { results.add(it) }
            }
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Multi-stream speed run failed: ${e.message}")
        } finally {
            pool.shutdownNow()
        }
        val bytes = total.get()
        val first = results.filter { it.bytes > 0L && it.firstByteAt > 0L }.minOfOrNull { it.firstByteAt } ?: 0L
        val last = results.filter { it.bytes > 0L && it.lastByteAt > 0L }.maxOfOrNull { it.lastByteAt } ?: 0L
        val elapsedMs = ((last - first) / 1_000_000).coerceAtLeast(0L)
        val capped = results.any { it.bytes >= perConnection }
        if (bytes < PROBE_SPEED_MIN_BYTES || first <= 0L || last <= first) {
            return DownloadStats(
                mbps = 0.0,
                bytes = bytes,
                elapsedMs = elapsedMs,
                url = servedUrl.get(),
                capped = capped,
            )
        }
        // The rate is measured over a shared window that starts after a short warm-up, so the
        // handshakes and failed rotations of every stream are out of the denominator and the
        // streams are measured over the same period. A run that ends before the warm-up has no
        // steady window to report, so fall back to the whole first-to-last-byte span.
        val windowStart = warmupEndAt.get()
        val windowNanos = windowLastAt.get() - windowStart
        val windowSeen = windowBytes.get()
        val mbps = if (windowStart > 0L && windowNanos > 0L && windowSeen >= PROBE_SPEED_MIN_WINDOW_BYTES) {
            rateMbps(windowSeen, windowNanos)
        } else {
            rateMbps(bytes, last - first)
        }
        return DownloadStats(
            mbps = mbps,
            bytes = bytes,
            elapsedMs = elapsedMs,
            url = results.maxByOrNull { it.bytes }?.url ?: servedUrl.get(),
            capped = capped,
        )
    }

    /** What one stream read, and its own first-to-last-byte window (handshake excluded). */
    private data class StreamResult(
        val bytes: Long,
        val firstByteAt: Long,
        val lastByteAt: Long,
        val url: String?,
    )

    /**
     * Bytes read over the time between the first and the last received chunk, in Mbit/s. Connection
     * setup is excluded on purpose: it is already reported as delay, and including it turns a fast
     * line into a low number whenever the handshake is slow.
     */
    internal fun rateMbps(bytes: Long, activeNanos: Long): Double {
        if (bytes <= 0L || activeNanos <= 0L) return 0.0
        return bytes * 8.0 / (activeNanos / 1_000_000_000.0) / 1_000_000
    }

    /**
     * One stream of a multi-stream run. It rotates through the targets when a request fails, is
     * refused or ends before the per-stream budget does, so a blocked host cannot leave the
     * stream idle (or turn the whole probe into a zero) while another target still answers.
     */
    private fun downloadInto(
        httpPort: Int,
        urls: List<String>,
        firstUrlIndex: Int,
        streamMaxBytes: Long,
        sharedMaxBytes: Long,
        deadlineNanos: Long,
        total: AtomicLong,
        warmupEndAt: AtomicLong,
        windowBytes: AtomicLong,
        windowLastAt: AtomicLong,
        lastSampleAt: AtomicLong,
        servedUrl: AtomicReference<String?>,
        onSample: ((Double) -> Unit)?,
    ): StreamResult {
        var streamBytes = 0L
        var streamFirst = 0L
        var streamLast = 0L
        var streamUrl: String? = null
        var attempt = 0
        while (attempt < urls.size && System.nanoTime() < deadlineNanos && total.get() < sharedMaxBytes && streamBytes < streamMaxBytes) {
            val url = urls[(firstUrlIndex + attempt) % urls.size]
            attempt++
            val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000).coerceAtLeast(1L)
            val client = OkHttpClient.Builder()
                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(AppConfig.LOOPBACK, httpPort)))
                .connectTimeout(minOf(PROBE_CONNECT_TIMEOUT_MS, remainingMs), TimeUnit.MILLISECONDS)
                .readTimeout(minOf(PROBE_READ_TIMEOUT_MS, remainingMs), TimeUnit.MILLISECONDS)
                .callTimeout(remainingMs, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .build()
            try {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("Connection", "close")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    response.body.byteStream().use { stream ->
                        val buffer = ByteArray(PROBE_SPEED_BUFFER_BYTES)
                        while (System.nanoTime() < deadlineNanos && total.get() < sharedMaxBytes && streamBytes < streamMaxBytes) {
                            val count = stream.read(buffer)
                            if (count <= 0) break
                            val now = System.nanoTime()
                            streamBytes += count
                            if (streamFirst == 0L) streamFirst = now
                            streamLast = now
                            if (streamUrl == null) streamUrl = url
                            total.addAndGet(count.toLong())
                            servedUrl.compareAndSet(null, url)
                            var measureStart = warmupEndAt.get()
                            if (measureStart == 0L) {
                                warmupEndAt.compareAndSet(0L, now + PROBE_SPEED_WARMUP_MS * 1_000_000L)
                                measureStart = warmupEndAt.get()
                            }
                            if (measureStart > 0L && now >= measureStart) {
                                val windowSeen = windowBytes.addAndGet(count.toLong())
                                windowLastAt.raiseToMax(now)
                                if (onSample != null) reportSample(measureStart, windowSeen, lastSampleAt, onSample)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "Speed stream failed: ${e.message}")
            } finally {
                runCatching { client.connectionPool.evictAll() }
            }
        }
        return StreamResult(streamBytes, streamFirst, streamLast, streamUrl)
    }

    /** Keeps the latest timestamp without letting a late writer move it backward. */
    private fun AtomicLong.raiseToMax(value: Long) {
        while (true) {
            val current = get()
            if (current >= value) return
            if (compareAndSet(current, value)) return
        }
    }

    /** Throttled running rate: one sample per window, measured from the warm-up end. */
    private fun reportSample(
        windowStartNanos: Long,
        bytes: Long,
        lastSampleAt: AtomicLong,
        onSample: (Double) -> Unit,
    ) {
        val elapsedMs = (System.nanoTime() - windowStartNanos) / 1_000_000
        if (elapsedMs <= 0L) return
        val previous = lastSampleAt.get()
        if (elapsedMs - previous < PROBE_SPEED_SAMPLE_MS) return
        if (!lastSampleAt.compareAndSet(previous, elapsedMs)) return
        onSample(bytes * 8.0 / (elapsedMs / 1000.0) / 1_000_000)
    }


    private const val PROBE_SPEED_BUDGET_MS = 6_000L
    private const val PROBE_SPEED_MAX_BYTES = 24L * 1024 * 1024
    private const val PROBE_SPEED_BUFFER_BYTES = 16 * 1024
    private const val PROBE_SPEED_MIN_BYTES = 64L * 1024
    private const val PROBE_SPEED_MIN_WINDOW_BYTES = 64L * 1024
    private const val PROBE_SPEED_WARMUP_MS = 500L
    private const val PROBE_CONNECT_TIMEOUT_MS = 2_500L
    private const val PROBE_READ_TIMEOUT_MS = 3_000L

    /** A running sample is reported at most this often, so the UI is not flooded per read. */
    private const val PROBE_SPEED_SAMPLE_MS = 250L
    private const val PROBE_SPEED_SAMPLE_BYTES = 256L * 1024

    /** Streams per download test: one stream under-reports a fast line badly. */
    private const val SPEED_TEST_CONNECTIONS = 4
}
