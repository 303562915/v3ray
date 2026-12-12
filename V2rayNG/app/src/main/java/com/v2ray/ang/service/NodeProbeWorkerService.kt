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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/** Runs one native probe at a time; Xray/libv2ray shares process-wide native state. */
class NodeProbeWorkerService(
    private val context: Context,
    private val guids: List<String>,
    private val onEvent: (RealPingEvent) -> Unit = {},
) : ServerTestWorker {
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.IO + CoroutineName("NodeProbeBatchWorker"))

    override fun start() {
        scope.launch {
            val total = guids.distinct().size
            val batchStartedAt = System.currentTimeMillis()
            val succeeded = AtomicInteger(0)
            val failed = AtomicInteger(0)
            var done = 0
            ProbeLog.batch("start", total)
            try {
                for (guid in guids.distinct()) {
                    if (!isActive) break
                    val progressText = "$done / $total"
                    onEvent(RealPingEvent.Progress(progressText, guid = guid))
                    val samples = ArrayList<Double>(24)
                    val probe = runCatching {
                        NodeProbeManager.probe(context, guid) { mbps ->
                            if (isActive) {
                                val snapshot = synchronized(samples) {
                                    samples.add(mbps)
                                    samples.toList()
                                }
                                onEvent(RealPingEvent.Progress(progressText, guid, mbps, snapshot))
                            }
                        }
                    }.onFailure { error ->
                        LogUtil.e(AppConfig.TAG, "Probe failed for profile $guid", error)
                    }.getOrNull()
                    if (probe != null) {
                        succeeded.incrementAndGet()
                        if (!isActive) break
                        val storedDelay = MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis ?: 0L
                        if (storedDelay <= 0L) MmkvManager.encodeServerTestDelayMillis(guid, probe.delayMillis)
                        MmkvManager.encodeServerProbe(guid, probe)
                        onEvent(RealPingEvent.Result(guid, if (storedDelay > 0L) storedDelay else probe.delayMillis))
                    } else {
                        failed.incrementAndGet()
                    }
                    done++
                    if (isActive) onEvent(RealPingEvent.Progress("$done / $total"))
                }
                if (isActive) {
                    ProbeLog.summary(succeeded.get(), failed.get(), total, System.currentTimeMillis() - batchStartedAt)
                    ProbeLog.batch("finish", done, "total=$total")
                    onEvent(RealPingEvent.Finish("0"))
                }
            } catch (_: CancellationException) {
                // The service already answered cancellation; completed nodes remain persisted.
            } finally {
                job.cancel()
            }
        }
    }

    override fun cancel() {
        ProbeLog.batch("cancel", guids.size)
        job.cancel()
    }
}
