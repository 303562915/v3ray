package com.v2ray.ang.dto

import java.io.Serializable

/**
 * One progress line of a test batch, carried to the UI process.
 *
 * [guid] is the node being measured right now and [mbps] the latest downstream sample of its probe,
 * so the list can carry the live badge on that one card. Both are absent for a delay batch, which
 * has no single "current" node and no traffic to report.
 */
data class TestProgressInfo(
    val text: String,
    val guid: String? = null,
    val mbps: Double = 0.0,
    /** The measured points of this node's download, in order; empty for a delay batch. */
    val samples: List<Double> = emptyList(),
) : Serializable
