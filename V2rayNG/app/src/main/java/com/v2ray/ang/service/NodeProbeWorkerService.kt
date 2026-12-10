package com.v2ray.ang.service

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.RealPingEvent
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NodeProbeManager
import com.v2ray.ang.handler.ProbeLog
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs the standalone probe over a batch of profiles, two nodes at a time.
 *
 * Each probe starts its own throwaway core instance, so they are independent by construction; the
 * limit is memory and native state rather than logic, which is why it is a small fixed number and
 * not the delay batch's 16. One node's probe takes a few seconds, so a large group is a long but
 * cancellable foreground run.
 *
 * The result is persisted per profile before it is reported, so a batch that is cancelled halfway
 * keeps everything it already measured instead of discarding it with the batch.
 */
class NodeProbeWorkerService(
    private val context: Context,
    private val guids: List<String>,
    private val onEvent: (RealPingEvent) -> Unit = {},
) : ServerTestWorker {

    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.IO + CoroutineName("NodeProbeBatchWorker"))

    override fun start() {
        scope.launch {
            try {
                // 相同 server 地址的节点共享一次探测：机场常把同一 IP 拆成多个备注/端口，它们的
                // 出口国家、线路类型、纯净度和带宽完全一致，重复探测只是重复花钱和时间。
                val addressOf = HashMap<String, String>()
                val groupByAddress = LinkedHashMap<String, MutableList<String>>()
                for (guid in guids) {
                    val profile = MmkvManager.decodeServerConfig(guid)
                    val addr = profile
                        ?.let { (it.server.orEmpty().trim()) + ":" + (it.serverPort.orEmpty()) }
                        .orEmpty()
                    addressOf[guid] = addr
                    if (addr.isNotBlank() && addr != ":") {
                        groupByAddress.getOrPut(addr) { ArrayList() }.add(guid)
                    }
                }
                val representatives = groupByAddress.values.mapTo(HashSet()) { it.first() }
                val toProbe = guids.filter { guid ->
                    val addr = addressOf[guid].orEmpty()
                    addr.isBlank() || addr == ":" || guid in representatives
                }

                val total = toProbe.size
                val batchStartedAt = System.currentTimeMillis()
                ProbeLog.batch("start", total)
                val done = AtomicInteger(0)
                val succeeded = AtomicInteger(0)
                val failed = AtomicInteger(0)
                // Two at a time: enough to halve a large group's wall time, small enough that two
                // core instances and two downloads still fit the memory rule.
                val permits = Semaphore(PROBE_CONCURRENCY)
                coroutineScope {
                    toProbe.forEach { guid ->
                        launch {
                            permits.withPermit {
                                if (!isActive) return@withPermit
                                val progressText = "${done.get()} / $total"
                                onEvent(RealPingEvent.Progress(progressText, guid = guid))
                                // A probe that throws (allocation, port, native start) must not take
                                // the batch process down with it: one node failing is one node fewer.
                                // The chart draws real points, so the samples are accumulated here and
                                // sent with every update instead of a synthetic wave.
                                val samples = ArrayList<Double>(24)
                                val probe = runCatching {
                                    NodeProbeManager.probe(context, guid) { mbps ->
                                        if (isActive) {
                                            val snapshot = synchronized(samples) {
                                                samples.add(mbps)
                                                samples.toList()
                                            }
                                            onEvent(
                                                RealPingEvent.Progress(
                                                    text = progressText,
                                                    guid = guid,
                                                    mbps = mbps,
                                                    samples = snapshot,
                                                )
                                            )
                                        }
                                    }
                                }
                                    .onFailure { error ->
                                        LogUtil.e(AppConfig.TAG, "Probe failed for profile $guid", error)
                                    }
                                    .getOrNull()
                                if (probe != null) {
                                    succeeded.incrementAndGet()
                                    // Cancelled while this probe was running: the batch owner already
                                    // answered the cancel, so nothing may be written now.
                                    if (!isActive) return@withPermit
                                    // A probe only fills a delay nobody measured yet; a real
                                    // connection result is the number the list shows.
                                    val storedDelay =
                                        MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis ?: 0L
                                    if (storedDelay <= 0L) {
                                        MmkvManager.encodeServerTestDelayMillis(guid, probe.delayMillis)
                                    }
                                    MmkvManager.encodeServerProbe(guid, probe)
                                    if (isActive) {
                                        onEvent(
                                            RealPingEvent.Result(
                                                guid,
                                                if (storedDelay > 0L) storedDelay else probe.delayMillis,
                                            )
                                        )
                                    }
                                } else {
                                    failed.incrementAndGet()
                                }
                                val finished = done.incrementAndGet()
                                if (isActive) {
                                    onEvent(RealPingEvent.Progress("$finished / $total"))
                                }
                            }
                        }
                    }
                }
                // 把代表节点的结果复制给同地址的其它节点，它们不重复探测就拿到同样的出口/纯净度/带宽。
                if (isActive) {
                    for ((_, group) in groupByAddress) {
                        val rep = group.firstOrNull() ?: continue
                        val probe = MmkvManager.decodeServerProbe(rep) ?: continue
                        for (target in group.drop(1)) {
                            val storedDelay =
                                MmkvManager.decodeServerAffiliationInfo(target)?.testDelayMillis ?: 0L
                            if (storedDelay <= 0L) {
                                MmkvManager.encodeServerTestDelayMillis(target, probe.delayMillis)
                            }
                            MmkvManager.encodeServerProbe(target, probe)
                        }
                    }
                }
                if (isActive) {
                    ProbeLog.summary(
                        success = succeeded.get(),
                        failed = failed.get(),
                        total = total,
                        elapsedMs = System.currentTimeMillis() - batchStartedAt,
                    )
                    ProbeLog.batch("finish", done.get(), "total=$total")
                    onEvent(RealPingEvent.Finish("0"))
                }
            } catch (_: CancellationException) {
                // Cancelled batches report nothing: the service already answered the cancel.
            } finally {
                job.cancel()
            }
        }
    }

    override fun cancel() {
        ProbeLog.batch("cancel", guids.size)
        job.cancel()
    }

    private companion object {
        /** How many probes run side by side; see the class comment for why it is small. */
        const val PROBE_CONCURRENCY = 2
    }
}
