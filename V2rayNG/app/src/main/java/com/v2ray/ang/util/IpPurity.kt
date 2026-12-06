package com.v2ray.ang.util

import com.v2ray.ang.dto.IPQualityInfo
import com.v2ray.ang.enums.IpQuality

/**
 * Local 0-100 cleanliness estimate for the exit address, shown next to the line type.
 *
 * Nothing here calls a reputation service: the score is derived from the same ipapi.is answer that
 * already labels the line, so it costs no extra request, no extra memory and no API key. Higher is
 * cleaner — a residential address with no abuse flag lands in the nineties, a datacenter line in the
 * forties, a known proxy exit in the twenties, and every additional abuse flag takes another slice.
 *
 * The number is an estimate, not a verdict: it never blanks the card, and when the line type itself
 * is unknown [score] returns null rather than inventing a figure.
 */
object IpPurity {

    /** Residential line, no flag raised. */
    private const val BASE_RESIDENTIAL = 96

    /** Cellular carrier: clean, but carrier NAT is shared and often resold. */
    private const val BASE_MOBILE = 84

    /** Cloud or hosting ASN: reachable everywhere, trusted by nothing. */
    private const val BASE_DATACENTER = 46

    /** Address already known as a proxy or VPN exit. */
    private const val BASE_PROXY = 24

    private const val PENALTY_TOR = 35
    private const val PENALTY_ABUSER = 30
    private const val PENALTY_BOGON = 45
    private const val PENALTY_CRAWLER = 12
    private const val PENALTY_RELAY = 10

    /** The class says residential/mobile, but the ASN is a hosting one. */
    private const val PENALTY_DATACENTER = 20

    /** The class says residential, but the address is listed as a proxy/VPN. */
    private const val PENALTY_PROXY = 18

    const val MIN_SCORE = 1
    const val MAX_SCORE = 100

    /**
     * @param quality What the exit turned out to be; null or [IpQuality.Unknown] means the lookup
     *   never answered, so there is nothing honest to print.
     * @param info The quality answer, when one arrived. Null is a classification taken from the
     *   operator name alone: the class still scores, but no abuse flag can subtract from it.
     */
    fun score(quality: IpQuality?, info: IPQualityInfo? = null): Int? {
        if (quality == null || quality == IpQuality.Unknown) return null
        val base = when (quality) {
            IpQuality.Residential -> BASE_RESIDENTIAL
            IpQuality.Mobile -> BASE_MOBILE
            IpQuality.Datacenter -> BASE_DATACENTER
            IpQuality.Proxy -> BASE_PROXY
            IpQuality.Unknown -> return null
        }
        if (info == null) return base.coerceIn(MIN_SCORE, MAX_SCORE)

        var value = base
        if (info.is_tor == true) value -= PENALTY_TOR
        if (info.is_abuser == true) value -= PENALTY_ABUSER
        if (info.is_bogon == true) value -= PENALTY_BOGON
        if (info.is_crawler == true) value -= PENALTY_CRAWLER
        if (info.is_relay == true) value -= PENALTY_RELAY
        // The class already paid for a datacenter or proxy label. Only a flag the class disagrees
        // with subtracts again, so one fact is never charged twice.
        if (quality != IpQuality.Datacenter && info.is_datacenter == true) value -= PENALTY_DATACENTER
        if (quality != IpQuality.Proxy && (info.is_proxy == true || info.is_vpn == true)) {
            value -= PENALTY_PROXY
        }
        return value.coerceIn(MIN_SCORE, MAX_SCORE)
    }
}
