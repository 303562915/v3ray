package com.v2ray.ang.handler

import com.v2ray.ang.enums.IpQuality
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The exit address is read from more than one endpoint, so every shape the fallback chain can
 * return has to land in the same fields. A body that names neither an address nor a country must
 * not be mistaken for an answer, otherwise the card would print an empty exit as a real one.
 */
class GeoResponseParseTest {
    @Test
    fun ipSbAnswerGivesAddressCountryAndOperatorClass() {
        val body = """
            {"organization":"Akamai Connected Cloud","isp":"Akamai Connected Cloud",
             "ip":"139.162.63.240","continent_code":"AS","country":"Singapore","country_code":"SG"}
        """.trimIndent()

        val info = SpeedtestManager.parseGeoResponse(body)
        assertNotNull(info)

        val parsed = info!!
        assertEquals("139.162.63.240", parsed.ipAddress)
        assertEquals("SG", parsed.country)
        assertEquals("Akamai Connected Cloud", parsed.organization)
        assertEquals(IpQuality.Datacenter, parsed.quality)
        assertTrue((parsed.purity ?: 0) > 0)
    }

    @Test
    fun ipinfoAnswerUsesItsIsoCodeAndOrgField() {
        val body = """
            {"ip":"198.51.100.7","city":"Tokyo","region":"Tokyo","country":"JP",
             "loc":"35.68,139.69","org":"AS2516 KDDI CORPORATION","timezone":"Asia/Tokyo"}
        """.trimIndent()

        val info = SpeedtestManager.parseGeoResponse(body)
        assertNotNull(info)

        val parsed = info!!
        assertEquals("198.51.100.7", parsed.ipAddress)
        assertEquals("JP", parsed.country)
        assertEquals("AS2516 KDDI CORPORATION", parsed.organization)
    }

    @Test
    fun ipapiIsAnswerReadsTheNestedLocation() {
        val body = """
            {"ip":"203.0.113.9","is_datacenter":true,
             "location":{"country":"Japan","country_code":"JP"}}
        """.trimIndent()

        val info = SpeedtestManager.parseGeoResponse(body)
        assertNotNull(info)

        val parsed = info!!
        assertEquals("203.0.113.9", parsed.ipAddress)
        // The nested ISO code wins over the nested name, so the flag lookup gets a code.
        assertEquals("JP", parsed.country)
    }

    @Test
    fun responseWithoutAddressOrCountryIsNotAnAnswer() {
        assertNull(SpeedtestManager.parseGeoResponse("""{"error":"rate limited"}"""))
        assertNull(SpeedtestManager.parseGeoResponse("{}"))
    }
}
