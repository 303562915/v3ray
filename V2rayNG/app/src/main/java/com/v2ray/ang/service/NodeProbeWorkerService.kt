package com.v2ray.ang.service

import android.content.Context
import com.v2ray.ang.dto.RealPingEvent
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NodeProbeManager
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
                    val probe = NodeProbeManager.probe(context, guid)
                    if (probe != null) {
                        MmkvManager.encodeServerProbe(guid, probe)
                        MmkvManager.encodeServerTestDelayMillis(guid, probe.delayMillis)
                        if (isActive) {
                            onEvent(RealPingEvent.Result(guid, probe.delayMillis))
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
