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
    /** False only for an early geo update sent before the independent delay probe completes. */
    val delayComplete: Boolean = true,
    /** True once the slower quality/purity lookup has completed, including an unavailable result. */
    val ipQualityChecked: Boolean = false,
) : Serializable

/**
 * Merges independent delay, geo and quality updates for one connection test. Nullable metadata in
 * a later partial update means "not part of this update", not "erase the value already shown".
 */
internal fun ConnectionTestResult.mergePartialUpdate(
    previous: ConnectionTestResult?,
): ConnectionTestResult {
    if (previous == null) return this
    return copy(
        delayMillis = if (delayComplete || errorMessage.isNotBlank()) delayMillis else previous.delayMillis,
        errorMessage = errorMessage.ifBlank { previous.errorMessage },
        country = country ?: previous.country,
        ipAddress = ipAddress ?: previous.ipAddress,
        ipQuality = ipQuality ?: previous.ipQuality,
        ipPurity = ipPurity ?: previous.ipPurity,
        ipOrganization = ipOrganization ?: previous.ipOrganization,
        delayComplete = delayComplete || previous.delayComplete,
        ipQualityChecked = ipQualityChecked || previous.ipQualityChecked,
    )
}
