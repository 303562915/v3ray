package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionNoticeFilterTest {

    /** Same samples FlClash uses for its notice presets in `core/filter_test.go`. */
    @Test
    fun matchesNoticeEntries() {
        val notices = listOf(
            "剩余流量：10 GB",
            "剩餘流量: 1.2 TB",
            "已用流量 20%",
            "流量：10G / 100G",
            "Traffic: 10 GB",
            "Remaining 1 TB",
            "套餐到期：2026-12-31",
            "过期时间：2026-01-01",
            "Expire: 2026-12-31",
            "Expiration 2026-12-31",
            "距离下次重置剩余：12 天",
            "Next Reset: 12 days",
            "官网：example.com",
            "最新网址 example.com",
            "公告：请更新订阅",
            "当前套餐：Pro",
            "Telegram 群组",
            "TG 频道",
            "Website: example.com",
            "订阅链接：https://example.com/sub?token=abc",
            "请重新订阅",
            "https://example.com",
            "建议使用 Clash 客户端",
            "点击此处查看教程",
            "⚠️ 注意：本订阅仅供个人使用",
            "邀请好友得 10 GB",
            "客户端下载地址",
            "续费后请重新获取订阅",
        )
        notices.forEach { assertTrue(SubscriptionNoticeFilter.isNotice(it), it) }
    }

    @Test
    fun keepsRealServerNames() {
        val servers = listOf(
            "香港 01",
            "US 大带宽",
            "HK 大流量",
            "US Montgomery",
            "US Reserved",
            "Taiwan 01",
            "CHKS 1",
            "Japan 01",
            "Russia 01",
            "Ukraine 01",
            "🇭🇰 HK IPLC",
            "🇯🇵 JP-大阪-01",
            "新加坡 家宽 02",
            // Routing names that reuse a notice keyword: still servers, no notice shape around it.
            "香港-TG-01",
            "TG 专线 日本",
            "Reset 01",
            "Traffic 美国",
            "US 大流量 IEPL",
            "",
            "   ",
        )
        servers.forEach { assertFalse(SubscriptionNoticeFilter.isNotice(it), it) }
    }

    @Test
    fun ignoresMissingRemarks() {
        assertFalse(SubscriptionNoticeFilter.isNotice(null))
    }
}
