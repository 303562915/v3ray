package com.v2ray.ang.handler

import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.util.Utils
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Parses the account information subscription panels put in the response headers of the
 * subscription URL (the de-facto standard shared by 3x-ui, Marzban, Remnawave, Clash, v2rayN,
 * Hiddify and others):
 *
 * - `Subscription-Userinfo: upload=<bytes>; download=<bytes>; total=<bytes>; expire=<unix seconds>`
 * - `Profile-Title: <text>` or `base64:<base64 text>`
 * - `Support-Url: <link>` (usually a Telegram link)
 * - `Profile-Web-Page-Url: <link>` (the panel's subscription information page)
 *
 * Pure functions only, so the logic is covered by plain JVM tests.
 */
object SubscriptionInfoParser {
    private const val BASE64_PREFIX = "base64:"
    private const val MAX_TITLE_LENGTH = 100
    private const val MAX_URL_LENGTH = 2048

    /** Values at or above this are epoch milliseconds, not seconds (year 5138 in seconds). */
    private const val MILLIS_THRESHOLD = 100_000_000_000L

    private val SAFE_SCHEMES = setOf("http", "https", "tg")
    private val TELEGRAM_HOSTS = setOf("t.me", "telegram.me", "telegram.dog", "telegram.org")

    /**
     * Shorter than this and a "base64" body is more likely to be a short plain remark. A wrong
     * guess is harmless: a decode that produces nothing falls back to the raw text.
     */
    private const val BASE64_MIN_LENGTH = 16

    /** A whole-body base64 blob: the alphabet only, no scheme, no YAML/JSON punctuation. */
    private val BASE64_BODY = Regex("^[A-Za-z0-9+/=\\s]+$")

    /** Number plus unit, the shape every airport writes its quota in (`1024.5 GB`, `100G`). */
    private const val TRAFFIC_NUMBER = """(\d+(?:\.\d+)?)\s*(PB|TB|GB|MB|KB|B|P|T|G|M|K)(?![A-Za-z0-9])"""

    private val REMAINING_SIZE = Regex(
        """(?i)(?:剩余流量|剩餘流量|剩余|剩餘|remaining|left)[^\r\n\d]{0,8}""" + TRAFFIC_NUMBER
    )
    private val USED_SIZE = Regex(
        """(?i)(?:已用流量|已用|已消耗|已使用|消耗|used|consumed)[^\r\n\d]{0,8}""" + TRAFFIC_NUMBER
    )
    private val TOTAL_SIZE = Regex(
        """(?i)(?:总流量|總流量|流量总量|套餐流量|套餐总量|总用量|总量|總量|可用流量|配额|quota|total)""" +
            """[^\r\n\d]{0,8}""" + TRAFFIC_NUMBER
    )
    private val EXPIRE_DATE = Regex(
        """(?i)(?:到期时间|到期日期|到期|过期|過期|有效期至|有效期|expire|expires)""" +
            """[^\r\n\d]{0,10}(20\d{2})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})"""
    )
    private val EXPIRE_EPOCH = Regex("""(?i)(?:expire|expires|到期时间)[^\r\n\d]{0,6}(\d{10,13})""")

    /**
     * Builds usage info from raw header values.
     *
     * @return null when the panel sent none of the supported headers, so the UI shows nothing.
     */
    fun parse(
        userInfo: String?,
        profileTitle: String?,
        supportUrl: String?,
        webPageUrl: String?,
        decodeBase64: (String) -> String = Utils::decode,
    ): SubscriptionUsageInfo? {
        val fields = parseUserInfoFields(userInfo)
        val title = decodeTitle(profileTitle, decodeBase64)
        val support = sanitizeLink(supportUrl)
        val webPage = sanitizeLink(webPageUrl)

        if (fields == null && title == null && support == null && webPage == null) return null

        return SubscriptionUsageInfo(
            upload = fields?.get("upload") ?: 0,
            download = fields?.get("download") ?: 0,
            total = fields?.get("total") ?: 0,
            expire = normalizeExpire(fields?.get("expire") ?: 0),
            title = title,
            supportUrl = support,
            webPageUrl = webPage,
        )
    }

    /**
     * Extracts the subscription name carried in the URL fragment, the way panels and share links
     * write it (`https://panel.example.com/sub?token=abc#My Airport`).
     *
     * The fragment is percent-decoded but `+` stays a literal plus, so names containing a plus
     * sign survive. Returns null when the URL has no usable fragment.
     */
    fun subscriptionTitle(url: String?): String? {
        val value = url?.trim().orEmpty()
        val hash = value.indexOf('#')
        if (hash < 0 || hash == value.lastIndex) return null
        val fragment = value.substring(hash + 1)
        val decoded = if (fragment.contains('%')) {
            runCatching { URLDecoder.decode(fragment.replace("+", "%2B"), "UTF-8") }
                .getOrDefault(fragment)
        } else {
            fragment
        }
        return decoded.trim().take(MAX_TITLE_LENGTH).ifEmpty { null }
    }

    /**
     * The subscription URL itself answers with the panel's information page when it is opened in
     * a browser (3x-ui, Marzban), so it is the fallback target of the "info page" button.
     */
    fun withWebPageFallback(info: SubscriptionUsageInfo, subscriptionUrl: String): SubscriptionUsageInfo {
        if (info.webPageUrl != null) return info
        return info.copy(webPageUrl = sanitizeLink(subscriptionUrl))
    }

    /** Returns [raw] when it is an http(s) or tg:// link that is safe to hand to ACTION_VIEW. */
    fun sanitizeLink(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty() || value.length > MAX_URL_LENGTH) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme !in SAFE_SCHEMES) return null
        if (scheme != "tg" && uri.host.isNullOrEmpty()) return null
        return value
    }

    /** True for links that open in the Telegram app. */
    fun isTelegramLink(url: String?): Boolean {
        val uri = runCatching { URI(url.orEmpty().trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme == "tg") return true
        return uri.host?.lowercase(Locale.ROOT) in TELEGRAM_HOSTS
    }

    /**
     * Reads the account numbers out of the profile body itself.
     *
     * Not every panel sends `Subscription-Userinfo`. The common alternative is the one subconverter
     * and most Chinese airports use: pseudo "nodes" whose remark carries the account notice
     * (`剩余流量：1024.5 GB`, `套餐到期：2026-03-01`, `距离下次重置剩余：12 天`). Those entries are
     * filtered out before they become profiles, so the only place to read them back is the raw
     * response — which is what this function takes.
     *
     * Only a quota (total, used or remaining) or an expiry produces a result: a body with none of
     * those notices returns null, so the card keeps saying the panel sent nothing instead of
     * showing zeros.
     *
     * @param text raw subscription body, either base64 (the de-facto v2ray encoding) or plain.
     */
    fun parseFromProfileText(
        text: String?,
        decodeBase64: (String) -> String = Utils::decode,
    ): SubscriptionUsageInfo? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        // The plain text is tried first: a short body such as `expire=1893456000` is made of the
        // base64 alphabet too, and the decoder would hand back bytes instead of the notice.
        parseNotices(raw)?.let { return it }
        if (!looksBase64(raw)) return null
        val decoded = decodeBase64(raw)
        if (decoded.isBlank() || decoded == raw) return null
        // Notices can also live inside a node's percent-encoded remark, not only on their own
        // line. Decoding the fragments is a superset of the plain scan: lines without a '#'
        // pass through unchanged, while "#%E5%89%A9%E4%BD%99..." becomes "#剩余流量...".
        return parseNotices(decodeFragments(decoded))
    }

    /**
     * URL-decodes the `#...` remark of every line so a notice an airport stores inside a node
     * remark is still readable — a v2ray subscription stores remarks percent-encoded. `+` is kept
     * literal the same way [subscriptionTitle] keeps it, instead of turning into a space.
     */
    private fun decodeFragments(body: String): String =
        body.lineSequence().joinToString("\n") { line ->
            val hash = line.indexOf('#')
            if (hash < 0 || hash == line.lastIndex) {
                line
            } else {
                val fragment = line.substring(hash + 1)
                val decoded = runCatching {
                    URLDecoder.decode(fragment.replace("+", "%2B"), "UTF-8")
                }.getOrDefault(fragment)
                line.substring(0, hash + 1) + decoded
            }
        }

    private fun parseNotices(body: String): SubscriptionUsageInfo? {
        val remaining = sizeOf(REMAINING_SIZE.find(body))
        val used = sizeOf(USED_SIZE.find(body))
        val reportedTotal = sizeOf(TOTAL_SIZE.find(body))
        val expire = expireOf(body)

        var total = reportedTotal ?: 0L
        var consumed = used ?: 0L
        // Panels publish two of the three numbers at most; the missing one is arithmetic.
        if (total <= 0L && consumed > 0L && remaining != null) total = consumed + remaining
        if (consumed <= 0L && total > 0L && remaining != null) consumed = (total - remaining).coerceAtLeast(0L)

        if (total <= 0L && consumed <= 0L && remaining == null && expire <= 0L) return null
        // `used` is derived from upload + download, so the bytes read here land in `download`.
        return SubscriptionUsageInfo(
            upload = 0,
            download = consumed,
            total = total,
            remaining = remaining ?: 0L,
            expire = expire,
        )
    }

    private fun sizeOf(match: MatchResult?): Long? {
        if (match == null) return null
        val value = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0) return null
        val unit = match.groupValues.getOrNull(2).orEmpty().uppercase(Locale.ROOT)
        val factor = when (unit) {
            "B" -> 1L
            "K", "KB" -> 1L shl 10
            "M", "MB" -> 1L shl 20
            "G", "GB" -> 1L shl 30
            "T", "TB" -> 1L shl 40
            "P", "PB" -> 1L shl 50
            else -> return null
        }
        return (value * factor).toLong()
    }

    private fun expireOf(body: String): Long {
        EXPIRE_DATE.find(body)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return@let
            val month = match.groupValues[2].toIntOrNull() ?: return@let
            val day = match.groupValues[3].toIntOrNull() ?: return@let
            if (month !in 1..12 || day !in 1..31) return@let
            return runCatching {
                val calendar = java.util.Calendar.getInstance()
                calendar.clear()
                calendar.set(year, month - 1, day, 0, 0, 0)
                calendar.timeInMillis / 1000L
            }.getOrDefault(0L)
        }
        EXPIRE_EPOCH.find(body)?.let { match ->
            return normalizeExpire(match.groupValues[1].toLongOrNull() ?: 0L)
        }
        return 0L
    }

    /** True for a whole-body base64 blob; a plain profile always carries a `://` scheme in it. */
    private fun looksBase64(raw: String): Boolean =
        raw.length >= BASE64_MIN_LENGTH && !raw.contains("://") && BASE64_BODY.matches(raw)

    private fun parseUserInfoFields(header: String?): Map<String, Long>? {
        if (header.isNullOrBlank()) return null
        val result = HashMap<String, Long>()
        for (part in header.split(';')) {
            val separator = part.indexOf('=')
            if (separator <= 0) continue
            val key = part.substring(0, separator).trim().lowercase(Locale.ROOT)
            val raw = part.substring(separator + 1).trim()
            val number = raw.toLongOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
            if (number != null) result[key] = number.coerceAtLeast(0)
        }
        return result.takeIf { it.isNotEmpty() }
    }

    private fun normalizeExpire(value: Long): Long =
        if (value >= MILLIS_THRESHOLD) value / 1000 else value

    private fun decodeTitle(raw: String?, decodeBase64: (String) -> String): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val decoded = when {
            value.startsWith(BASE64_PREFIX, ignoreCase = true) ->
                decodeBase64(value.substring(BASE64_PREFIX.length).trim())

            value.contains('%') ->
                runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

            else -> value
        }
        return decoded.trim().take(MAX_TITLE_LENGTH).ifEmpty { null }
    }
}
