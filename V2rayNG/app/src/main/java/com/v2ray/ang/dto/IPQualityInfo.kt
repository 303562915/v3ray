package com.v2ray.ang.dto

/**
 * The subset of ipapi.is' answer that tells a residential line from a datacenter one.
 *
 * Field names keep the wire names because Gson maps them directly.
 */
data class IPQualityInfo(
    var is_datacenter: Boolean? = null,
    var is_mobile: Boolean? = null,
    var is_proxy: Boolean? = null,
    var is_vpn: Boolean? = null,
    /** Abuse reports already filed against the address; drives the home page's purity score. */
    var is_abuser: Boolean? = null,
    var is_tor: Boolean? = null,
    var is_relay: Boolean? = null,
    var is_crawler: Boolean? = null,
    /** Reserved or unroutable space, so no real client ever answers from it. */
    var is_bogon: Boolean? = null,
    var company: Company? = null,
    var asn: Asn? = null,
) {
    data class Company(
        var type: String? = null,
        var name: String? = null,
    )

    data class Asn(
        var type: String? = null,
        var org: String? = null,
    )
}
