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
    ) : RealPingEvent()

    /** A single server result is available. */
    data class Result(val guid: String, val delayMillis: Long) : RealPingEvent()

    /** The entire batch has finished or been cancelled. */
    data class Finish(val status: String) : RealPingEvent()
}
