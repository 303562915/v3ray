package com.v2ray.ang.handler

import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class SubscriptionInfoParserTest {
    private val decode: (String) -> String = { String(Base64.getDecoder().decode(it), Charsets.UTF_8) }

    private fun parse(
        userInfo: String? = null,
        title: String? = null,
        support: String? = null,
        web: String? = null,
    ) = SubscriptionInfoParser.parse(userInfo, title, support, web, decode)

    @Test
    fun noHeadersGivesNull() {
        assertNull(parse())
        assertNull(parse(userInfo = "  ", title = "", support = "ftp://x", web = "javascript:alert(1)"))
    }

    @Test
    fun parsesStandardUserInfo() {
        val info = parse(userInfo = "upload=100; download=200; total=1000; expire=1893456000")!!
        assertEquals(100, info.upload)
        assertEquals(200, info.download)
        assertEquals(300, info.used)
        assertEquals(1000, info.total)
        assertEquals(1893456000, info.expire)
    }

    @Test
    fun toleratesCaseSpacesFloatsAndUnknownKeys() {
        val info = parse(userInfo = "Upload=1.5e3;DOWNLOAD = 10 ;foo=bar;total=-5;expire=")!!
        assertEquals(1500, info.upload)
        assertEquals(10, info.download)
        assertEquals(0, info.total)
        assertEquals(0, info.expire)
    }

    @Test
    fun expireInMillisecondsIsNormalizedToSeconds() {
        assertEquals(1893456000, parse(userInfo = "expire=1893456000000")!!.expire)
    }

    @Test
    fun garbageUserInfoWithoutOtherHeadersGivesNull() {
        assertNull(parse(userInfo = "hello world"))
    }

    @Test
    fun decodesBase64PlainAndPercentEncodedTitles() {
        val b64 = Base64.getEncoder().encodeToString("اشتراک من".toByteArray())
        assertEquals("اشتراک من", parse(title = "base64:$b64")!!.title)
        assertEquals("My Plan", parse(title = "My Plan")!!.title)
        assertEquals("My Plan", parse(title = "My%20Plan")!!.title)
    }

    @Test
    fun onlyHttpHttpsAndTgLinksAreAccepted() {
        assertEquals("https://t.me/support", parse(support = " https://t.me/support ")!!.supportUrl)
        assertEquals("tg://resolve?domain=x", parse(support = "tg://resolve?domain=x")!!.supportUrl)
        assertNull(SubscriptionInfoParser.sanitizeLink("javascript:alert(1)"))
        assertNull(SubscriptionInfoParser.sanitizeLink("intent://x#Intent;end"))
        assertNull(SubscriptionInfoParser.sanitizeLink("file:///etc/passwd"))
        assertNull(SubscriptionInfoParser.sanitizeLink("https://"))
        assertNull(SubscriptionInfoParser.sanitizeLink(null))
    }

    @Test
    fun detectsTelegramLinks() {
        assertTrue(SubscriptionInfoParser.isTelegramLink("https://t.me/abc"))
        assertTrue(SubscriptionInfoParser.isTelegramLink("tg://resolve?domain=abc"))
        assertFalse(SubscriptionInfoParser.isTelegramLink("https://example.com/t.me"))
        assertFalse(SubscriptionInfoParser.isTelegramLink(null))
    }

    @Test
    fun webPageFallsBackToSubscriptionUrl() {
        val base = SubscriptionUsageInfo(total = 1)
        assertEquals("https://p.example/sub/abc", SubscriptionInfoParser.withWebPageFallback(base, "https://p.example/sub/abc").webPageUrl)
        val own = base.copy(webPageUrl = "https://p.example/info")
        assertEquals("https://p.example/info", SubscriptionInfoParser.withWebPageFallback(own, "https://p.example/sub/abc").webPageUrl)
        assertNull(SubscriptionInfoParser.withWebPageFallback(base, "not a url").webPageUrl)
    }

    @Test
    fun readsSubscriptionTitleFromUrlFragment() {
        assertEquals(
            "My Airport",
            SubscriptionInfoParser.subscriptionTitle("https://p.example/sub?token=abc#My Airport")
        )
        assertEquals(
            "My Airport",
            SubscriptionInfoParser.subscriptionTitle("https://p.example/sub?token=abc#My%20Airport")
        )
        assertEquals(
            "我的机场",
            SubscriptionInfoParser.subscriptionTitle("https://p.example/sub?token=abc#%E6%88%91%E7%9A%84%E6%9C%BA%E5%9C%BA")
        )
    }

    @Test
    fun plusSignInFragmentStaysLiteral() {
        assertEquals(
            "A+B",
            SubscriptionInfoParser.subscriptionTitle("https://p.example/sub#A+B")
        )
        assertEquals(
            "A+B",
            SubscriptionInfoParser.subscriptionTitle("https://p.example/sub#A%2BB")
        )
    }

    @Test
    fun missingOrEmptyFragmentGivesNull() {
        assertNull(SubscriptionInfoParser.subscriptionTitle(null))
        assertNull(SubscriptionInfoParser.subscriptionTitle(""))
        assertNull(SubscriptionInfoParser.subscriptionTitle("https://p.example/sub?token=abc"))
        assertNull(SubscriptionInfoParser.subscriptionTitle("https://p.example/sub#"))
        assertNull(SubscriptionInfoParser.subscriptionTitle("https://p.example/sub#   "))
        assertNull(SubscriptionInfoParser.subscriptionTitle("not a url#"))
    }

    // ---- notice nodes: the fallback for panels that send no Subscription-Userinfo ----

    private fun fromText(text: String) = SubscriptionInfoParser.parseFromProfileText(text, decode)

    @Test
    fun readsRemainingTotalAndExpiryFromNoticeNodes() {
        val body = listOf(
            "vmess://eyJhZGQiOiJhIn0=",
            // 剩余 + 总 gives the used number by subtraction.
            "剩余流量：512 GB",
            "总流量：1024 GB",
            "套餐到期：2026-03-01",
        ).joinToString("\n")
        val info = fromText(body)!!
        assertEquals(1024L shl 30, info.total)
        assertEquals(512L shl 30, info.used)
        assertTrue(info.expire > 0L)
    }

    @Test
    fun readsUsedAndRemainingIntoATotal() {
        val body = "已用流量：100.5 MB" + "\n" + "剩余流量：1.5 GB"
        val info = fromText(body)!!
        assertEquals((100.5 * (1 shl 20)).toLong() + (1.5 * (1 shl 30)).toLong(), info.total)
        assertEquals((100.5 * (1 shl 20)).toLong(), info.used)
    }

    @Test
    fun readsEpochExpiry() {
        val info = fromText("expire=1893456000")!!
        assertEquals(1893456000L, info.expire)
        assertEquals(0L, info.total)
    }

    @Test
    fun decodesABase64BodyBeforeScanning() {
        val plain = "剩余流量：10 GB"
        val encoded = Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        val info = fromText(encoded)!!
        // Only the remaining quota was published, so it is the only number reported.
        assertEquals(0L, info.total)
        assertEquals(10L shl 30, info.remaining)
    }

    @Test
    fun readsNoticesFromPercentEncodedNodeRemarks() {
        // A notice published as a node remark: the "#" fragment is percent-encoded in a v2ray
        // profile, so a plain scan of the decoded body sees "%E5%89%A9..." and misses it.
        val plain = listOf(
            "vmess://eyJhZGQiOiJhIn0=#%E5%89%A9%E4%BD%99%E6%B5%81%E9%87%8F%EF%BC%9A512%20GB",
            "套餐到期：2026-03-01",
        ).joinToString("\n")
        val encoded = Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        val info = fromText(encoded)!!
        assertEquals(512L shl 30, info.remaining)
        assertTrue(info.expire > 0L)
    }

    @Test
    fun workingNodeWithoutANoticeGivesNull() {
        assertNull(fromText(""))
        assertNull(fromText("vmess://eyJhZGQiOiJhIn0="))
        assertNull(fromText("香港 01 大流量 5 倍"))
        // A reset countdown is a notice, but not a number this card can print.
        assertNull(fromText("距离下次重置剩余：12 天"))
    }

    @Test
    fun rejectsImpossibleDates() {
        val info = fromText("到期时间：2026-13-45")
        assertNull(info)
    }
}