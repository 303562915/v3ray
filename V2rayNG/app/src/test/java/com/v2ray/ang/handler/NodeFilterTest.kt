package com.v2ray.ang.handler

import com.v2ray.ang.util.LogUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class NodeFilterTest {

    /** Same samples FlClash uses for its notice presets in `core/filter_test.go`. */
    @Test
    fun matchesNoticeEntries() {
        notices.forEach { assertTrue(filtered(it), it) }
    }

    @Test
    fun keepsRealServerNames() {
        servers.forEach { assertFalse(filtered(it), it) }
        assertFalse(filtered(""))
        assertFalse(filtered("   "))
    }

    /**
     * Telegram routing names stay servers: `订阅提醒` needs a colon after `tg`/`telegram`, so "香港-TG-01" and
     * "TG 专线 日本" survive while "TG: @channel" and "Telegram 群组" do not.
     */
    @Test
    fun keepsTelegramRoutingNames() {
        listOf("香港-TG-01", "TG 专线 日本").forEach { assertFalse(filtered(it), it) }
        listOf("TG: @v3ray_channel", "Telegram：请关注").forEach { assertTrue(filtered(it), it) }
    }

    @Test
    fun ignoresMissingRemarks() {
        assertFalse(filtered(null))
    }

    @Test
    fun disabledSwitchKeepsEveryEntry() {
        notices.forEach { assertFalse(NodeFilter.isFiltered(it, NodeFilter.defaultRules(), false), it) }
        servers.forEach { assertFalse(NodeFilter.isFiltered(it, NodeFilter.defaultRules(), false), it) }
    }

    @Test
    fun singleDisabledRuleLeavesTheRestWorking() {
        val rules = NodeFilter.defaultRules().map {
            if (it.label == "带链接") it.copy(enabled = false) else it
        }
        assertFalse(NodeFilter.isFiltered("https://example.com", rules, true))
        assertTrue(NodeFilter.isFiltered("订阅链接：https://example.com", rules, true))
        assertTrue(NodeFilter.isFiltered("官网：example.com", rules, true))
    }

    @Test
    fun editedPatternOnlyAffectsItsOwnRule() {
        val rules = NodeFilter.defaultRules() + NodeFilterRule("用户改的", "^不存在的字")
        notices.forEach { assertTrue(NodeFilter.isFiltered(it, rules, true), it) }
        servers.forEach { assertFalse(NodeFilter.isFiltered(it, rules, true), it) }
    }

    @Test
    fun brokenPatternIsSkippedInsteadOfThrowing() {
        val broken = listOf(NodeFilterRule("坏正则", "("))
        assertFalse(NodeFilter.isFiltered("剩余流量：10 GB", broken, true))

        val mixed = broken + NodeFilterRule("用量", "剩余")
        assertTrue(NodeFilter.isFiltered("剩余流量：10 GB", mixed, true))
        assertFalse(NodeFilter.isFiltered("香港 01", mixed, true))
    }

    @Test
    fun blankPatternNeverMatchesEverything() {
        val rules = listOf(NodeFilterRule("空", ""), NodeFilterRule("空白", "   "))
        notices.forEach { assertFalse(NodeFilter.isFiltered(it, rules, true), it) }
        servers.forEach { assertFalse(NodeFilter.isFiltered(it, rules, true), it) }
    }

    @Test
    fun defaultRulesCompileCleanly() {
        NodeFilter.defaultRules().forEach { rule ->
            assertNull(NodeFilter.compileError(rule.pattern), rule.label)
        }
    }

    @Test
    fun defaultRulesListTheNoticeFamilies() {
        val rules = NodeFilter.defaultRules()
        assertEquals(
            listOf("流量与用量", "到期时间", "重置", "官网与公告", "订阅提醒", "客户端提示", "带链接"),
            rules.map { it.label },
        )
        assertTrue(rules.all { it.enabled })
        assertTrue(rules.all { it.pattern.contains("(?i)") })
    }

    @Test
    fun compileErrorRejectsInvalidPatterns() {
        assertNotNull(NodeFilter.compileError("("))
        assertNotNull(NodeFilter.compileError("[x"))
        assertNotNull(NodeFilter.compileError(""))
        assertNotNull(NodeFilter.compileError("   "))
        assertNotNull(NodeFilter.compileError(null))
        assertNull(NodeFilter.compileError("""(?i)剩余\s*[:：]"""))
        assertNull(NodeFilter.compileError("""(?<![a-z])tg(?![a-z])"""))
    }

    @Test
    fun legacyWordsBecomeOneEditableRule() {
        val rule = NodeFilter.legacyWordsToRule(listOf("必看", "购买请加"))!!
        assertEquals(NodeFilter.LEGACY_RULE_LABEL, rule.label)
        assertEquals("自定义（旧）", rule.label)
        assertTrue(rule.enabled)
        assertNull(NodeFilter.compileError(rule.pattern))

        val migrated = NodeFilter.defaultRules() + rule
        // Neither sample carries a shipped keyword: only the migrated rule can match them.
        assertTrue(NodeFilter.isFiltered("必看：节日特惠", migrated, true))
        assertTrue(NodeFilter.isFiltered("购买请加 微信", migrated, true))
        servers.forEach { assertFalse(NodeFilter.isFiltered(it, migrated, true), it) }
    }

    @Test
    fun legacyWordsStayLiteral() {
        val rule = NodeFilter.legacyWordsToRule(listOf("(测试)", "[x]", "a|b"))!!
        val migrated = NodeFilter.defaultRules() + rule
        assertTrue(NodeFilter.isFiltered("(测试) 节点", migrated, true))
        assertTrue(NodeFilter.isFiltered("[x] 备用", migrated, true))
        assertTrue(NodeFilter.isFiltered("a|b 分流", migrated, true))
        // Unescaped these would be regex groups and alternation: "香港 a 01" would die on `a|b`.
        assertFalse(NodeFilter.isFiltered("香港 a 01", migrated, true))
        assertFalse(NodeFilter.isFiltered("x 节点", migrated, true))
        assertFalse(NodeFilter.isFiltered("测试 节点", migrated, true))
    }

    @Test
    fun parsesLegacyWordList() {
        assertEquals(
            listOf("必看", "购买", "价格", "折扣"),
            NodeFilter.parseLegacyWords("必看,购买 、 价格\n折扣 必看"),
        )
        assertEquals(emptyList<String>(), NodeFilter.parseLegacyWords(null))
        assertEquals(emptyList<String>(), NodeFilter.parseLegacyWords(""))
        assertEquals(emptyList<String>(), NodeFilter.parseLegacyWords("  ，、\n "))

        val tooLong = "长".repeat(26)
        assertEquals(listOf("必看", "购买"), NodeFilter.parseLegacyWords("必看,$tooLong,购买"))

        val many = (1..80).joinToString(",") { "词$it" }
        val parsed = NodeFilter.parseLegacyWords(many)
        assertEquals(50, parsed.size)
        assertEquals("词1", parsed.first())
        assertEquals("词50", parsed.last())
    }

    @Test
    fun emptyLegacyWordListMigratesNothing() {
        assertNull(NodeFilter.legacyWordsToRule(emptyList()))
        assertNull(NodeFilter.legacyWordsToRule(listOf("", "  ")))
    }

    private fun filtered(remarks: String?): Boolean {
        return NodeFilter.isFiltered(remarks, NodeFilter.defaultRules(), true)
    }

    private val notices = listOf(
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
        // Traffic copy without a colon is still a notice; the digits give it away.
        "流量 10 GB / 100 GB",
        "可用流量 50 GB",
        "Traffic 10GB",
        "重置时间 2026-01-01",
    )

    private val servers = listOf(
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
        "Reset 01",
        "Traffic 美国",
        "US 大流量 IEPL",
        "香港-TG-01",
        "TG 专线 日本",
        "德国 法兰克福 01",
        "澳大利亚 悉尼 IEPL",
        // `可用流量` is a phrase, not the bare word: a node called "可用节点" survives.
        "可用节点 01",
        "大流量专线",
        "流量包 01",
    )

    companion object {
        /** The broken-pattern path logs through LogUtil; silence it so no Android or MMKV call runs. */
        @BeforeAll
        @JvmStatic
        fun silenceLogs() {
            LogUtil::class.java.getDeclaredField("cachedMinPriority")
                .apply { isAccessible = true }
                .set(null, Int.MAX_VALUE)
        }
    }
}
