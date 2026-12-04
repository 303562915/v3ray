package com.v2ray.ang.handler

/**
 * One immutable snapshot of the subscription notice-filter settings.
 *
 * Read once per parse run ([MmkvManager.readNoticeFilterRules]) and handed to every [SubscriptionNoticeFilter.isNotice]
 * call: a settings edit landing mid-parse must not leave one subscription half filtered and half kept.
 */
data class NoticeFilterRules(
    val enabled: Boolean = true,
    val extraWords: List<String> = emptyList(),
)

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

    /** The filter runs once per node on a background parse, so a user wordlist stays bounded. */
    private const val MAX_EXTRA_WORDS = 50
    private const val MAX_EXTRA_WORD_LENGTH = 25

    /** Both comma forms, the enumeration comma and any whitespace, so pasted lists and newlines split alike. */
    private val EXTRA_WORD_SEPARATORS = Regex("""[,，、\s]+""")

    /**
     * Single source for both matching and the settings dialog ([builtinKeywordGroups] renders the same table), so the
     * list the user reads cannot drift from the list that deletes nodes.
     *
     * [strong] words are unambiguous: no airport names a working server this way. [weak] ones are also used in routing
     * names, so they only match next to [NOTICE_SHAPE]; [weakLabel] is the readable form of [weak] when the regex needs
     * a word boundary the dialog should not show.
     */
    private data class BuiltinGroup(
        val name: String,
        val strong: String,
        val weak: String = "",
        val weakLabel: String = "",
    )

    private val BUILTIN_GROUPS: List<BuiltinGroup> = listOf(
        BuiltinGroup("流量与用量", "剩余|剩餘|已用|套餐", "流量|traffic|remaining"),
        BuiltinGroup("到期时间", "到期|过期|過期|有效期", "expir"),
        BuiltinGroup("重置", "", "重置|reset"),
        BuiltinGroup("官网与公告", "官网|官網|网址|網址|域名|公告|website"),
        BuiltinGroup(
            "订阅提醒",
            "群组|群組|频道|頻道|订阅|客服",
            weak = "telegram|(?<![a-z])tg(?![a-z])",
            weakLabel = "telegram|tg",
        ),
        BuiltinGroup(
            "客户端提示",
            "建议|建議|推荐|推薦|提示|注意|通知|教程|客户端|客戶端" +
                "|续费|續費|充值|退款|邀请|售后|更新|点击|點擊",
        ),
    )

    /** The second line is the copy notices actually carry — "建议使用 Clash 客户端", "点击此处查看教程". */
    private val NOTICE_WORDS = Regex(
        "(?i)" + BUILTIN_GROUPS.map { it.strong }.filter { it.isNotEmpty() }.joinToString("|")
    )

    private val WEAK_WORDS = Regex(
        "(?i)" + BUILTIN_GROUPS.map { it.weak }.filter { it.isNotEmpty() }.joinToString("|")
    )

    private val URL_PATTERN = Regex("""(?i)\b[a-z][a-z0-9+.-]*://""")

    private val NOTICE_SHAPE: List<Regex> = listOf(
        Regex("""[:：]"""),
        Regex("""\d{4}\s*[-/.年]\s*\d{1,2}"""),
        Regex("""\d+(?:\.\d+)?\s*(?:GB|TB|MB|KB|G|T|M|%|天|日)""", RegexOption.IGNORE_CASE),
    )

    /**
     * Last user wordlist handed to [isNotice] and its compiled form. A parse reuses one snapshot list instance for every
     * node, so identity is enough — no key hashing, no map that would outlive the need.
     */
    @Volatile
    private var cachedExtraWords: List<String>? = null

    @Volatile
    private var cachedExtraWordsRegex: Regex? = null

    /** True when [remarks] names an account notice instead of a server. */
    fun isNotice(remarks: String?, rules: NoticeFilterRules = NoticeFilterRules()): Boolean {
        if (!rules.enabled) return false
        val text = remarks?.trim().orEmpty()
        if (text.isEmpty()) return false
        // A share link never carries a scheme in its own remarks; a notice always does.
        if (URL_PATTERN.containsMatchIn(text)) return true
        if (NOTICE_WORDS.containsMatchIn(text)) return true
        // The user asked for this word by name, so it needs no notice shape around it.
        if (extraWordsRegex(rules.extraWords)?.containsMatchIn(text) == true) return true
        if (!WEAK_WORDS.containsMatchIn(text)) return false
        return NOTICE_SHAPE.any { it.containsMatchIn(text) }
    }

    /**
     * Splits the raw settings string into user keywords, keeping input order.
     *
     * Words over [MAX_EXTRA_WORD_LENGTH] and entries past [MAX_EXTRA_WORDS] are dropped rather than rejected: the setting
     * is edited from a text field, and a stray overlong paste must not fail the whole list.
     */
    fun parseExtraWords(raw: String?): List<String> {
        return raw?.split(EXTRA_WORD_SEPARATORS).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_EXTRA_WORD_LENGTH }
            .distinct()
            .take(MAX_EXTRA_WORDS)
    }

    /** Built-in keyword families for the settings dialog, in a stable order, `剩余|已用|流量` style without regex flags. */
    fun builtinKeywordGroups(): List<Pair<String, String>> {
        return BUILTIN_GROUPS.map { group ->
            group.name to listOfNotNull(
                group.strong.takeIf { it.isNotEmpty() },
                (group.weakLabel.ifEmpty { group.weak }).takeIf { it.isNotEmpty() },
            ).joinToString("|")
        }
    }

    /**
     * Compiled user keywords, matched literally so `(`, `[` or `|` typed by the user stay text instead of breaking the
     * regular expression. Null when the user added nothing.
     */
    private fun extraWordsRegex(words: List<String>): Regex? {
        if (words === cachedExtraWords) return cachedExtraWordsRegex
        // A blank entry would leave an empty alternative, and an empty alternative matches every node.
        val joined = words.filter { it.isNotBlank() }.joinToString("|") { Regex.escape(it) }
        val regex = if (joined.isEmpty()) null else Regex("(?i)$joined")
        // Publish the words last: a reader that sees them is guaranteed to see the regex they produced.
        cachedExtraWordsRegex = regex
        cachedExtraWords = words
        return regex
    }
}
