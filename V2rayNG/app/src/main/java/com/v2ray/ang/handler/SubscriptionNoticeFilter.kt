package com.v2ray.ang.handler

/**
 * Recognises the pseudo "servers" subscription panels inject to carry account notices
 * ("剩余流量：100 GB", "距离下次重置：12 天", "当前套餐：Pro", "官网：example.com").
 *
 * The keyword families are the notice presets FlClash ships in `lib/models/config.dart`
 * (`defaultFilters`: Remaining Traffic, Expiry Date, Traffic Reset, Website & Notices), so a
 * subscription shows the same list in both clients.
 *
 * Only the remarks are inspected: a notice entry otherwise parses as a working server, because the
 * panel reuses a real share-link scheme (vmess/trojan/...) for it.
 */
object SubscriptionNoticeFilter {

    private val NOTICE_PATTERNS: List<Regex> = listOf(
        // Remaining traffic: 剩余流量：10 GB / 已用流量 20% / Traffic: 10 GB / Remaining 1 TB
        Regex("""(?i)剩余|剩餘|已用|流量\s*[:：]|traffic|remaining"""),
        // Expiry date: 套餐到期：2026-12-31 / 过期时间 / Expire: 2026-12-31
        Regex("""(?i)到期|过期|過期|有效期|expir"""),
        // Traffic reset: 距离下次重置剩余：12 天 / Next Reset: 12 days
        Regex("""(?i)重置|reset"""),
        // Website & notices: 官网：example.com / 公告 / 当前套餐 / Telegram 群组 / TG 频道
        Regex(
            """(?i)官网|官網|网址|網址|域名|公告|套餐|客服|群组|群組|频道|頻道""" +
                "|website|telegram|(?<![a-z])tg(?![a-z])"
        ),
    )

    /** True when [remarks] names an account notice instead of a server. */
    fun isNotice(remarks: String?): Boolean {
        if (remarks.isNullOrBlank()) return false
        return NOTICE_PATTERNS.any { it.containsMatchIn(remarks) }
    }
}
