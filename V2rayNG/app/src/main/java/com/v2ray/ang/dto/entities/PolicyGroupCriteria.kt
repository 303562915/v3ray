package com.v2ray.ang.dto.entities

import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.util.JsonUtil

/**
 * The checked conditions behind a policy group, evaluated against [NodeProbe] instead of against the
 * node's name.
 *
 * Every list is a whitelist: an empty list means "do not constrain on this". All filled conditions
 * are ANDed, which is what the editor shows: region AND line type AND speed AND delay.
 *
 * A condition that needs a measurement never matches an unmeasured node, so a group called
 * "residential, 20 Mbit/s" cannot quietly contain nodes nobody ever probed. Region is the single
 * exception: when no exit country was measured, the node name is the only evidence left and is used
 * instead — which the editor says in one line, because a node labelled 日本 is still a Japanese node.
 */
data class PolicyGroupCriteria(
    /** [CountryPreset] names, matched by exit country code, or by remark when the probe has none. */
    val countries: List<String> = emptyList(),
    /** [com.v2ray.ang.enums.IpQuality] names: Residential / Datacenter / Mobile / Proxy. */
    val lineTypes: List<String> = emptyList(),
    /** Minimum measured downstream bandwidth in Mbit/s; 0 disables the condition. */
    val minMbps: Int = 0,
    /** Maximum delay in milliseconds; 0 disables the condition. */
    val maxDelayMs: Int = 0,
) {

    fun isEmpty(): Boolean =
        countries.isEmpty() && lineTypes.isEmpty() && minMbps <= 0 && maxDelayMs <= 0

    fun toJson(): String = JsonUtil.toJson(this)

    /** Compact persisted summary, used for the profile's stored description. */
    fun describe(): String = buildList {
        if (countries.isNotEmpty()) add(countries.joinToString("/"))
        if (lineTypes.isNotEmpty()) add(lineTypes.joinToString("/"))
        if (minMbps > 0) add(">=$minMbps Mbps")
        if (maxDelayMs > 0) add("<=$maxDelayMs ms")
    }.joinToString(", ")

    /**
     * True when [probe] satisfies every filled condition.
     *
     * @param remarks node name, used as the region fallback when the probe could not name a country.
     * @param delayMillis last measured delay of the node, used when the probe recorded none.
     */
    fun matches(remarks: String?, probe: NodeProbe?, delayMillis: Long): Boolean {
        if (countries.isNotEmpty()) {
            val code = probe?.country?.trim()?.uppercase().orEmpty()
            // Some geo endpoints answer with a country name instead of the ISO code, so a name is
            // matched through the preset's own keywords as well.
            val byProbe = code.isNotEmpty() && countries.any { name ->
                preset(name)?.let { p -> p.isoCode == code || (code.length > 2 && p.matches(code)) } == true
            }
            // Without an exit country the name is the only evidence left; a probed node whose
            // country is known must match on the code, so a remark such as "US 中转" cannot drag a
            // Japanese exit into the US group.
            val byRemarks = code.isEmpty() && countries.any { preset(it)?.matches(remarks) == true }
            if (!byProbe && !byRemarks) return false
        }
        if (lineTypes.isNotEmpty()) {
            val type = probe?.quality ?: return false
            if (lineTypes.none { it == type }) return false
        }
        if (minMbps > 0) {
            val mbps = probe?.downMbps ?: 0.0
            if (mbps < minMbps) return false
        }
        if (maxDelayMs > 0) {
            val delay = probe?.delayMillis?.takeIf { it > 0L } ?: delayMillis
            if (delay <= 0L || delay > maxDelayMs) return false
        }
        return true
    }

    companion object {
        /** Parses the stored form; null when absent or unreadable, which means "no conditions". */
        fun fromJson(raw: String?): PolicyGroupCriteria? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            return JsonUtil.fromJsonSafe(text, PolicyGroupCriteria::class.java)
                ?.takeUnless { it.isEmpty() }
        }

        private fun preset(name: String): CountryPreset? =
            CountryPreset.entries.firstOrNull { it.name == name }
    }
}
