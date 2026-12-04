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
