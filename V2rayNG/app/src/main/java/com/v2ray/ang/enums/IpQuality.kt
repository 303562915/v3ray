package com.v2ray.ang.enums

/**
 * What kind of address the exit is, labelled on the home page the way the reference client does.
 */
enum class IpQuality {
    /** ISP / home address. */
    Residential,

    /** Cloud or hosting provider. */
    Datacenter,

    /** Cellular carrier. */
    Mobile,

    /** Known proxy or VPN exit. */
    Proxy,

    /** The lookup did not answer. */
    Unknown,
}
