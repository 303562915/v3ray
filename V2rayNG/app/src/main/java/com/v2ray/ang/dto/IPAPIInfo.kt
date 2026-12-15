package com.v2ray.ang.dto

data class IPAPIInfo(
    var ip: String? = null,
    var clientIp: String? = null,
    var ip_addr: String? = null,
    var query: String? = null,
    var country: String? = null,
    var country_name: String? = null,
    var country_code: String? = null,
    var countryCode: String? = null,
    var organization: String? = null,
    var isp: String? = null,
    /** `ipinfo.io/json` names the ASN this way instead of `organization`. */
    var org: String? = null,
    var location: LocationBean? = null
) {
    data class LocationBean(
        var country_code: String? = null,
        /** `api.ipapi.is` sends the country name here instead of a top-level code. */
        var country: String? = null
    )
}