package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil

/**
 * Removes the pseudo "servers" a subscription injects to carry account notices ("剩余流量：100 GB",
 * "距离下次重置：12 天", "官网：example.com") before they become profiles.
 *
 * The rule list is user data, not compiled-in behaviour: [defaultRules] is only the starting point, and every match is
 * a plain regex ([NodeFilterRule.pattern]) run against the remark. What the settings page shows is therefore exactly
 * what a parse runs — no hidden keyword families, no implicit "weak word needs a colon next to it" pass beside it.
 *
 * A mistake here deletes a working node, so two guards stay outside the regex itself:
 * - a disabled rule or a disabled switch removes nothing,
 * - a rule whose pattern does not compile is skipped instead of failing the whole parse.
 */
object NodeFilter {

    /** Label of the single rule a legacy keyword list is migrated into; visible in the settings list like any other. */
    const val LEGACY_RULE_LABEL = "自定义（旧）"

    /** Same bounds the old keyword field enforced, so a migrated list keeps the words it used to. */
    private const val MAX_LEGACY_WORDS = 50
    private const val MAX_LEGACY_WORD_LENGTH = 25

    /** Both comma forms, the enumeration comma and any whitespace, so pasted lists and newlines split alike. */
    private val LEGACY_WORD_SEPARATORS = Regex("""[,，、\s]+""")

    /** Returned by [compileError] for an empty pattern: an empty regex matches every remark, i.e. every node. */
    private const val EMPTY_PATTERN_ERROR = "empty pattern"

    /**
     * Shipped rules. `流量` and `traffic` only match next to a colon, and `reset` only next to a colon or after
     * `下次重置`, because airports also name working servers "HK 大流量" / "Traffic 美国" / "Reset 01".
     */
    private val DEFAULT_RULES: List<NodeFilterRule> = listOf(
        NodeFilterRule(
            "流量与用量",
            """(?i)剩余|剩餘|已用|可用流量|套餐|流量\s*(?:[:：]|[\d.]+)|traffic\s*(?:[:：]|[\d.]+)|remaining"""
        ),
        NodeFilterRule("到期时间", """(?i)到期|过期|過期|有效期|expir"""),
        NodeFilterRule("重置", """(?i)距离下次重置|下次重置|重置时间|(重置|reset)\s*[:：]"""),
        NodeFilterRule("官网与公告", """(?i)官网|官網|网址|網址|域名|公告|website"""),
        NodeFilterRule("订阅提醒", """(?i)群组|群組|频道|頻道|订阅|客服|telegram\s*[:：]|(?<![a-z])tg(?![a-z])\s*[:：]"""),
        NodeFilterRule(
            "客户端提示",
            """(?i)建议|建議|推荐|推薦|提示|注意|通知|教程|客户端|客戶端|续费|續費|充值|退款|邀请|售后|更新|点击|點擊"""
        ),
        NodeFilterRule("带链接", """(?i)[a-z][a-z0-9+.-]*://"""),
    )

    /**
     * Last rule list handed to [isFiltered] and its compiled form: one slot per rule, in order, `null` for a rule that
     * must not be evaluated. A parse reuses one snapshot list instance for every node, so identity is enough: compiling
     * a regex per node would cost more than the parse itself.
     */
    @Volatile
    private var cachedRules: List<NodeFilterRule>? = null

    @Volatile
    private var cachedCompiled: List<Regex?> = emptyList()

    /** The shipped list, in display order. Callers may edit their copy; the returned instance stays the cache key. */
    fun defaultRules(): List<NodeFilterRule> = DEFAULT_RULES

    /**
     * True when [remarks] names a notice instead of a server.
     *
     * @param enabled The global switch; false keeps every entry.
     */
    fun isFiltered(remarks: String?, rules: List<NodeFilterRule>, enabled: Boolean): Boolean {
        if (!enabled) return false
        val text = remarks?.trim().orEmpty()
        if (text.isEmpty()) return false
        return compiledRules(rules).any { it?.containsMatchIn(text) == true }
    }

    /**
     * Validates a pattern for the settings dialog.
     *
     * @return null when the pattern can be compiled, otherwise a message describing why it cannot.
     */
    fun compileError(pattern: String?): String? {
        if (pattern.isNullOrBlank()) return EMPTY_PATTERN_ERROR
        return try {
            Regex(pattern, RegexOption.IGNORE_CASE)
            null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    /**
     * Splits the legacy keyword string into words, keeping input order.
     *
     * Words over [MAX_LEGACY_WORD_LENGTH] and entries past [MAX_LEGACY_WORDS] are dropped rather than rejected: the old
     * setting was a free text field, and a stray overlong paste must not fail the whole migration.
     */
    fun parseLegacyWords(raw: String?): List<String> {
        return raw?.split(LEGACY_WORD_SEPARATORS).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_LEGACY_WORD_LENGTH }
            .distinct()
            .take(MAX_LEGACY_WORDS)
    }

    /**
     * Turns the migrated keyword list into one ordinary rule, so the user can edit or delete it like a shipped one.
     *
     * Words are matched literally ([Regex.escape]) — the old field never accepted regex, and a keyword like `a|b` must
     * not turn into alternation that deletes "香港 a 01".
     *
     * @return null when [words] holds nothing to match.
     */
    fun legacyWordsToRule(words: List<String>): NodeFilterRule? {
        val joined = words.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("|") { Regex.escape(it) }
        if (joined.isEmpty()) return null
        return NodeFilterRule(LEGACY_RULE_LABEL, "(?i)$joined")
    }

    /** Compiled rules for [rules], rebuilt only when the caller hands in a different list instance. */
    private fun compiledRules(rules: List<NodeFilterRule>): List<Regex?> {
        if (cachedRules === rules) return cachedCompiled
        val compiled = rules.map { if (it.enabled) compileRule(it) else null }
        // Publish the compiled form first: a reader that sees the key is guaranteed to see what it produced.
        cachedCompiled = compiled
        cachedRules = rules
        return compiled
    }

    /** Null regex = skip this rule. A user-edited pattern must never break the parse or match everything. */
    private fun compileRule(rule: NodeFilterRule): Regex? {
        if (rule.pattern.isBlank()) {
            LogUtil.w(AppConfig.TAG, "node-filter rule '${rule.label}' has an empty pattern; skipped")
            return null
        }
        return try {
            Regex(rule.pattern, RegexOption.IGNORE_CASE)
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "node-filter rule '${rule.label}' is not a valid regex; skipped", e)
            null
        }
    }
}
