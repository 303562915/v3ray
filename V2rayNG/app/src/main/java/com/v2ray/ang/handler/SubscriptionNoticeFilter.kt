package com.v2ray.ang.handler

/**
 * Recognises the pseudo "servers" subscription panels inject to carry account notices
 * ("剩余流量：100 GB", "距离下次重置：12 天", "当前套餐：Pro", "官网：example.com").
 *
 * The keyword families are the ones FlClash ships as its notice presets in `lib/models/config.dart`
 * (`defaultFilters`: Remaining Traffic, Expiry Date, Traffic Reset, Website & Notices) plus the
 * `订阅` / `https://` reminders from its profile-script fixture. Unlike FlClash, where a preset only
 * hides matches inside one proxy group, this runs while a subscription is parsed, so the entry never
 * becomes a server: a mistake here deletes a working node.
 *
 * That is why the keywords an airport can also use as a routing name (`流量`, `tg`, `traffic`,
 * `reset`, ...) need a notice shape next to them: a colon, a URL, a date or a traffic amount.
 * "香港-TG-01" and "US 大流量" stay servers, "TG 频道" and "流量：10G / 100G" do not.
 */
object SubscriptionNoticeFilter {

    /**
     * Unambiguous: no airport names a working server this way. The second line is the copy notices
     * actually carry — "建议使用 Clash 客户端", "点击此处查看教程", "续费请访问官网" — none of which an
     * airport uses as a node name.
     */
    private val NOTICE_WORDS = Regex(
        """(?i)剩余|剩餘|已用|到期|过期|過期|有效期|官网|官網|网址|網址|域名|公告|套餐|客服""" +
            """|群组|群組|频道|頻道|订阅|website""" +
            """|建议|建議|推荐|推薦|提示|注意|通知|教程|客户端|客戶端|续费|續費|充值|退款|邀请""" +
            """|售后|更新|点击|點擊"""
    )

    /** Also used in routing names (TG 专线, 大流量, Reset), so these need [NOTICE_SHAPE] too. */
    private val WEAK_WORDS = Regex(
        """(?i)流量|traffic|remaining|reset|expir|telegram|(?<![a-z])tg(?![a-z])"""
    )

    private val URL_PATTERN = Regex("""(?i)\b[a-z][a-z0-9+.-]*://""")

    private val NOTICE_SHAPE: List<Regex> = listOf(
        Regex("""[:：]"""),
        Regex("""\d{4}\s*[-/.年]\s*\d{1,2}"""),
        Regex("""\d+(?:\.\d+)?\s*(?:GB|TB|MB|KB|G|T|M|%|天|日)""", RegexOption.IGNORE_CASE),
    )

    /** True when [remarks] names an account notice instead of a server. */
    fun isNotice(remarks: String?): Boolean {
        val text = remarks?.trim().orEmpty()
        if (text.isEmpty()) return false
        // A share link never carries a scheme in its own remarks; a notice always does.
        if (URL_PATTERN.containsMatchIn(text)) return true
        if (NOTICE_WORDS.containsMatchIn(text)) return true
        if (!WEAK_WORDS.containsMatchIn(text)) return false
        return NOTICE_SHAPE.any { it.containsMatchIn(text) }
    }
}
