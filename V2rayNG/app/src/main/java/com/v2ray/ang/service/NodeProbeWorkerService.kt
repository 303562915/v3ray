package com.v2ray.ang.service

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.RealPingEvent
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NodeProbeManager
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Runs the standalone probe over a batch of profiles, one node at a time.
 *
 * Sequential on purpose: every probe starts a throwaway core instance in this process, and the
 * native core is not built to run several of them side by side. One node's probe takes a few
 * seconds, so a large group is a long but cancellable foreground run.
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
                guids.forEachIndexed { index, guid ->
                    if (!isActive) return@launch
                    // The card being measured gets the live badge from this event: the batch is
                    // sequential, so exactly one node is "current" at any moment.
                    val progressText = "${index + 1} / ${guids.size}"
                    onEvent(RealPingEvent.Progress(progressText, guid = guid))
                    // A probe that throws (allocation, port, native start) must not take the batch
                    // process down with it: one node failing is one node fewer, not a dead run.
                    // The chart draws real points, so the samples are accumulated here and sent
                    // with every update instead of a synthetic wave.
                    val samples = ArrayList<Double>(24)
                    val probe = runCatching {
                        NodeProbeManager.probe(context, guid) { mbps ->
                            if (isActive) {
                                synchronized(samples) { samples.add(mbps) }
                                val snapshot = synchronized(samples) { samples.toList() }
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
                        // Cancelled while this probe was running: the batch owner already answered
                        // the cancel and the UI has been reset, so nothing may be written now.
                        if (!isActive) return@launch
                        // A probe only fills a delay nobody measured yet; a real ping result is the
                        // number the node list shows and must not be replaced by the probe's.
                        val storedDelay = MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis ?: 0L
                        if (storedDelay <= 0L) {
                            MmkvManager.encodeServerTestDelayMillis(guid, probe.delayMillis)
                        }
                        MmkvManager.encodeServerProbe(guid, probe)
                        if (isActive) {
                            onEvent(RealPingEvent.Result(guid, if (storedDelay > 0L) storedDelay else probe.delayMillis))
                        }
                    }
                    if (isActive) {
                        onEvent(RealPingEvent.Progress("${index + 1} / ${guids.size}"))
                    }
                }
                if (isActive) {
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
        job.cancel()
    }
}
