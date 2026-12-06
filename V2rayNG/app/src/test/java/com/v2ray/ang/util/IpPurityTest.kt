package com.v2ray.ang.util

import com.v2ray.ang.dto.IPQualityInfo
import com.v2ray.ang.enums.IpQuality
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IpPurityTest {

    private fun info(
        datacenter: Boolean? = null,
        mobile: Boolean? = null,
        proxy: Boolean? = null,
        vpn: Boolean? = null,
        abuser: Boolean? = null,
        tor: Boolean? = null,
        relay: Boolean? = null,
        crawler: Boolean? = null,
        bogon: Boolean? = null,
    ) = IPQualityInfo(
        is_datacenter = datacenter,
        is_mobile = mobile,
        is_proxy = proxy,
        is_vpn = vpn,
        is_abuser = abuser,
        is_tor = tor,
        is_relay = relay,
        is_crawler = crawler,
        is_bogon = bogon,
    )

    @Test
    fun unknownTypeHasNoScore() {
        assertNull(IpPurity.score(null))
        assertNull(IpPurity.score(IpQuality.Unknown))
        assertNull(IpPurity.score(IpQuality.Unknown, info()))
    }

    @Test
    fun classesAreOrderedFromResidentialDownToProxy() {
        val residential = IpPurity.score(IpQuality.Residential)!!
        val mobile = IpPurity.score(IpQuality.Mobile)!!
        val datacenter = IpPurity.score(IpQuality.Datacenter)!!
        val proxy = IpPurity.score(IpQuality.Proxy)!!

        assertTrue(residential > mobile)
        assertTrue(mobile > datacenter)
        assertTrue(datacenter > proxy)
        assertTrue(proxy >= IpPurity.MIN_SCORE)
        assertTrue(residential <= IpPurity.MAX_SCORE)
    }

    @Test
    fun eachAbuseFlagLowersTheResidentialScore() {
        val clean = IpPurity.score(IpQuality.Residential, info())!!
        assertEquals(clean, IpPurity.score(IpQuality.Residential, null))

        val tor = IpPurity.score(IpQuality.Residential, info(tor = true))!!
        val abuser = IpPurity.score(IpQuality.Residential, info(abuser = true))!!
        val bogon = IpPurity.score(IpQuality.Residential, info(bogon = true))!!
        val relay = IpPurity.score(IpQuality.Residential, info(relay = true))!!
        val crawler = IpPurity.score(IpQuality.Residential, info(crawler = true))!!

        listOf(tor, abuser, bogon, relay, crawler).forEach { assertTrue(it < clean) }
        assertTrue(bogon < tor)
        assertTrue(crawler < relay)
    }

    @Test
    fun contradictionBetweenClassAndFlagsIsPenalisedOnce() {
        // The class already says datacenter: the flag must not charge the same fact twice.
        assertEquals(
            IpPurity.score(IpQuality.Datacenter)!!,
            IpPurity.score(IpQuality.Datacenter, info(datacenter = true))
        )
        assertEquals(
            IpPurity.score(IpQuality.Proxy)!!,
            IpPurity.score(IpQuality.Proxy, info(proxy = true, vpn = true))
        )
        // A residential label that still carries a hosting/proxy flag pays for the contradiction.
        assertTrue(
            IpPurity.score(IpQuality.Residential, info(proxy = true))!! <
                IpPurity.score(IpQuality.Residential, null)!!
        )
        assertTrue(
            IpPurity.score(IpQuality.Residential, info(datacenter = true))!! <
                IpPurity.score(IpQuality.Residential, null)!!
        )
    }

    @Test
    fun scoreNeverLeavesTheScale() {
        val worst = IpPurity.score(
            IpQuality.Proxy,
            info(tor = true, abuser = true, bogon = true, crawler = true, relay = true, datacenter = true),
        )!!
        assertTrue(worst >= IpPurity.MIN_SCORE)
        assertTrue(worst <= IpPurity.MAX_SCORE)
    }
}
