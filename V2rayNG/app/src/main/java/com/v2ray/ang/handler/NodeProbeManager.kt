package com.v2ray.ang.handler

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreConfigManager
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.dto.entities.NodeProbe
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import libv2ray.CoreCallbackHandler
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.roundToInt

/**
 * Probes one node on its own: what exit it presents, whether that exit is a residential line or a
 * datacenter one, and how fast the line actually is.
 *
 * Why it needs its own core run: the delay test only answers "how long does a request take", and
 * the configured local proxy carries the *currently selected* node, so neither can describe a node
 * that is not connected. The probe therefore takes the node's own single-outbound configuration,
 * swaps in a throwaway loopback HTTP inbound, runs it in this process, sends two requests through
 * it, and shuts it down again — the same native entry points the delay test already uses, so no
 * core change is involved.
 *
 * A probe is expensive on purpose-limited resources: it runs one core instance and downloads a
 * bounded payload. Callers must run it off the main thread and one node at a time per process.
 */
object NodeProbeManager {

    private const val PROBE_INBOUND_TAG = "probe-inbound"
    private const val PORT_WAIT_TIMEOUT_MS = 5_000L
    private const val PORT_POLL_INTERVAL_MS = 100L
    private const val PORT_CONNECT_TIMEOUT_MS = 200

    /** Budget of the deep stage: a bigger file, a longer window, still bounded. */
    private const val PROBE_DEEP_BUDGET_MS = 12_000L
    private const val PROBE_DEEP_MAX_BYTES = 120L * 1024 * 1024

    /** Stability samples per probe: enough for a median and a loss rate, cheap enough per node. */
    private const val STABILITY_ATTEMPTS = 5

    /**
     * Probes [guid] and returns what was measured.
     *
     * @return null when the node cannot even be reached: a profile that never answered must stay
     *   "not probed" rather than enter a group claiming a measurement it does not have.
     */
    fun probe(
        context: Context,
        guid: String,
        /** Running downstream samples of the speed phase, so the caller can show it live. */
        onSpeedSample: ((Double) -> Unit)? = null,
    ): NodeProbe? {
        if (guid.isBlank()) return null
        // A group or a chain is not a node: there is no single exit to describe, and its profile
        // carries no server of its own.
        val profile = MmkvManager.decodeServerConfig(guid) ?: run {
            ProbeLog.fail(guid, "profile-missing")
            return null
        }
        ProbeLog.start(guid, profile.remarks, profile.configType.name)
        if (profile.configType.isComplexType() || profile.server.isNullOrEmpty()) {
            ProbeLog.fail(guid, "unsupported-profile")
            return null
        }
        val configResult = CoreConfigManager.getV2rayConfig4Speedtest(context, guid)
        if (!configResult.status) {
            ProbeLog.config(guid, false, configResult.errorMessage.orEmpty())
            ProbeLog.fail(guid, "config")
            return null
        }
        ProbeLog.config(guid, true)
        val root = JsonUtil.parseString(configResult.content) ?: return null

        val port = Utils.findRandomFreePort()
        if (port <= 0) return null
        installProbeInbound(root, port)

        val startedAt = System.currentTimeMillis()
        // Port probe first, and a dead port ends the probe here: starting a core instance for a node
        // whose port does not even answer wastes seconds per node on a large group.
        val tcpDelayMillis = profile.serverPort?.toIntOrNull()?.let { serverPort ->
            SpeedtestManager.socketConnectTime(profile.server.orEmpty(), serverPort, 1000)
        } ?: -1L
        ProbeLog.tcp(guid, tcpDelayMillis)
        if (tcpDelayMillis <= 0L) {
            LogUtil.w(AppConfig.TAG, "Probe skipped for profile $guid: TCP port did not answer")
            ProbeLog.fail(guid, "tcp")
            return null
        }
        val controller = CoreNativeManager.newCoreController(QuietCoreCallback)
        try {
            val coreStartedAt = System.currentTimeMillis()
            controller.startLoop(root.toString(), 0)
            val ready = awaitPort(port)
            ProbeLog.core(guid, ready, System.currentTimeMillis() - coreStartedAt)
            if (!ready) {
                LogUtil.w(AppConfig.TAG, "Node probe inbound never became ready for profile $guid")
                ProbeLog.fail(guid, "core-not-ready")
                return null
            }
            // The delay this probe stores is a real request through the node (protocol, TLS and the
            // HTTP round trip), not the port handshake: the port may answer on a node whose
            // protocol or TLS is broken, and that node is not usable. Five attempts give both a
            // median (one slow sample cannot inflate it) and a loss rate (a node that answers four
            // times out of five is not the same as one that always answers).
            val delaySamples = ArrayList<Long>(STABILITY_ATTEMPTS)
            val delayStartedAt = System.currentTimeMillis()
            repeat(STABILITY_ATTEMPTS) { attempt ->
                val selectedDelayUrl = SettingsManager.getDelayTestUrl()
                var sample = SpeedtestManager.measureHttpDelay(
                    httpPort = port,
                    url = selectedDelayUrl,
                )
                if (sample < 0L && selectedDelayUrl == AppConfig.DELAY_TEST_URL) {
                    sample = SpeedtestManager.measureHttpDelay(
                        httpPort = port,
                        url = AppConfig.DELAY_TEST_URL_BACKUP,
                    )
                }
                if (sample > 0L) delaySamples.add(sample)
                ProbeLog.sample(guid, attempt + 1, STABILITY_ATTEMPTS, sample)
            }
            ProbeLog.step(guid, "delay", System.currentTimeMillis() - delayStartedAt)
            delaySamples.sort()
            val httpDelayMillis = delaySamples.getOrNull(delaySamples.size / 2) ?: -1L
            val lossPercent = if (delaySamples.isEmpty()) {
                100
            } else {
                (STABILITY_ATTEMPTS - delaySamples.size) * 100 / STABILITY_ATTEMPTS
            }
            ProbeLog.delay(guid, httpDelayMillis, lossPercent, delaySamplesToList(delaySamples))
            val endpoint = SpeedtestManager.getRemoteIPInfo(httpPortOverride = port, thorough = false)
            ProbeLog.geo(guid, endpoint != null, endpoint?.country, endpoint?.quality?.name)
            if (endpoint == null) {
                ProbeLog.fail(guid, "geo")
                return null
            }
            val roundTripMillis = System.currentTimeMillis() - startedAt
            val quickStartedAt = System.currentTimeMillis()
            val quick = SpeedtestManager.measureDownloadMbps(
                httpPort = port,
                urls = AppConfig.SPEED_TEST_URLS_QUICK,
                onSample = onSpeedSample,
            )
            ProbeLog.speed(guid, "quick", quick)
            ProbeLog.step(guid, "speed-quick", System.currentTimeMillis() - quickStartedAt)
            var mbps = quick.mbps
            // A fast line needs a longer sample to show its real rate: a short sample of a fast line
            // is mostly ramp-up. Slow nodes stop at the quick stage, so a large group does not spend
            // a minute per node. A quick run that used its whole byte budget may still be climbing,
            // so it also goes to the deep stage even when the rate landed under the threshold.
            if (mbps >= AppConfig.PROBE_DEEP_THRESHOLD_MBPS || quick.capped) {
                val deepStartedAt = System.currentTimeMillis()
                val deep = SpeedtestManager.measureDownloadMbps(
                    httpPort = port,
                    urls = AppConfig.SPEED_TEST_URLS_DEEP,
                    budgetMs = PROBE_DEEP_BUDGET_MS,
                    maxBytes = PROBE_DEEP_MAX_BYTES,
                    onSample = onSpeedSample,
                )
                ProbeLog.speed(guid, "deep", deep)
                ProbeLog.step(guid, "speed-deep", System.currentTimeMillis() - deepStartedAt)
                if (deep.mbps > mbps) mbps = deep.mbps
            }
            ProbeLog.done(guid, httpDelayMillis, lossPercent, mbps)
            ProbeLog.step(guid, "total", System.currentTimeMillis() - startedAt)
            return NodeProbe(
                country = endpoint.country,
                ip = endpoint.ipAddress,
                quality = endpoint.quality?.name,
                organization = endpoint.organization,
                purity = endpoint.purity,
                downMbps = (mbps * 10).roundToInt() / 10.0,
                delayMillis = when {
                    httpDelayMillis > 0L -> httpDelayMillis
                    tcpDelayMillis > 0L -> tcpDelayMillis
                    else -> roundTripMillis
                },
                lossPercent = lossPercent,
                updatedAt = System.currentTimeMillis(),
            )
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Node probe failed for profile $guid", e)
            ProbeLog.fail(guid, "exception", e.message.orEmpty())
            return null
        } finally {
            // The throwaway core owns its inbound port and native state; nothing may survive it.
            runCatching { controller.stopLoop() }
        }
    }

    /**
     * Replaces the configuration's inbound and drops the sections that reference tags this probe
     * did not build, so what starts here is exactly one loopback HTTP inbound over one outbound.
     */
    private fun installProbeInbound(root: JsonObject, port: Int) {
        val inbound = JsonObject().apply {
            addProperty("tag", PROBE_INBOUND_TAG)
            addProperty("listen", AppConfig.LOOPBACK)
            addProperty("port", port)
            addProperty("protocol", "http")
            add("settings", JsonObject())
        }
        root.add("inbounds", JsonArray().apply { add(inbound) })
        root.remove("routing")
        root.remove("observatory")
        root.remove("burstObservatory")
        root.remove("balancers")
        root.remove("reverse")
        // The native start loop reads the stats feature with an unchecked assertion, and Xray only
        // registers it when the config enables stats. The speed-test config drops every stats
        // section, so the probe core panicked before it ever listened — the batch reported nothing
        // and the app saw no probe at all. An empty stats block keeps the feature present without
        // collecting anything the probe would never read.
        root.add("stats", JsonObject())
    }

    /** The sorted samples as a plain list, for the log line only. */
    private fun delaySamplesToList(samples: MutableList<Long>): List<Long> = samples.toList()

    /** Waits for the inbound to accept connections; the core reports readiness asynchronously. */
    private fun awaitPort(port: Int): Boolean {
        val deadline = System.currentTimeMillis() + PORT_WAIT_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { it.connect(InetSocketAddress(AppConfig.LOOPBACK, port), PORT_CONNECT_TIMEOUT_MS) }
                return true
            } catch (_: Exception) {
                Thread.sleep(PORT_POLL_INTERVAL_MS)
            }
        }
        return false
    }

    /** The probe owns no logging surface; core status lines would only add noise to the log page. */
    private object QuietCoreCallback : CoreCallbackHandler {
        override fun startup(): Long = 0

        override fun shutdown(): Long = 0

        override fun onEmitStatus(l: Long, s: String?): Long = 0
    }
}
