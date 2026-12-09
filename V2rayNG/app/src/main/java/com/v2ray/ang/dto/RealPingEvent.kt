package com.v2ray.ang.dto

sealed class RealPingEvent {

    /**
     * Periodic progress update while the batch is still running.
     *
     * [guid] names the node being measured right now, so the list can put its live badge on that
     * card instead of a bar somewhere else. [mbps] is the latest downstream sample of a probe,
     * already throttled by the measurer; 0 when nothing has been transferred yet.
     */
    data class Progress(
        val text: String,
        val guid: String? = null,
        val mbps: Double = 0.0,
        /** Every sample of this node's download so far, in order; the chart draws these points. */
        val samples: List<Double> = emptyList(),
    ) : RealPingEvent()

    /** A single server result is available. */
    data class Result(
        val guid: String,
        val delayMillis: Long,
        /** True for the TCPing button: the UI and the store keep it apart from the real result. */
        val onlyTcp: Boolean = false,
    ) : RealPingEvent()

    /** The entire batch has finished or been cancelled. */
    data class Finish(val status: String) : RealPingEvent()
}
