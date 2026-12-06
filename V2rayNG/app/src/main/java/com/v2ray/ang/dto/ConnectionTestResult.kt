package com.v2ray.ang.dto

import com.v2ray.ang.enums.IpQuality
import java.io.Serializable

/** Locale-neutral result sent from the daemon for presentation by the UI process. */
data class ConnectionTestResult(
    val delayMillis: Long,
    val errorMessage: String = "",
    val country: String? = null,
    val ipAddress: String? = null,
    /** Residential / datacenter / mobile, as far as the lookup could tell. */
    val ipQuality: IpQuality? = null,
    /** Local 0-100 cleanliness estimate for the same exit; null until the type is known. */
    val ipPurity: Int? = null,
    /** Company or ASN behind the exit address, shown under the type label. */
    val ipOrganization: String? = null,
) : Serializable
