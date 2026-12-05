package com.v2ray.ang.enums

import androidx.annotation.StringRes
import com.v2ray.ang.R

/**
 * One-tap policy group presets for the regions subscription providers actually label.
 *
 * A preset supplies nothing but a remarks filter and the least-ping strategy: the tap creates or
 * reuses an ordinary [EConfigType.POLICYGROUP] profile, so the generated xray configuration is the
 * one the manual policy-group editor already produces.
 *
 * @param flag The region's flag, so a preset is recognised before its name is read.
 * @param isoCode ISO 3166-1 alpha-2 code, which is what a probe's geo lookup returns for the exit.
 * @param labelRes Name shown on the chip.
 * @param keywords Fragments matched against a profile's remarks, case-insensitively. Short ASCII
 *   codes are word-bounded so that `de` cannot match "Denmark" and `us` cannot match "Russia".
 */
enum class CountryPreset(
    val flag: String,
    val isoCode: String,
    @StringRes val labelRes: Int,
    private val keywords: List<String>,
) {
    Japan(
        "🇯🇵",
        "JP",
        R.string.country_preset_japan,
        listOf("日本", "japan", "jp", "东京", "東京", "tokyo", "osaka", "大阪"),
    ),
    UnitedStates(
        "🇺🇸",
        "US",
        R.string.country_preset_united_states,
        listOf("美国", "美國", "usa", "united states", "america", "us", "洛杉矶", "圣何塞", "西雅图", "seattle"),
    ),
    Singapore(
        "🇸🇬",
        "SG",
        R.string.country_preset_singapore,
        listOf("新加坡", "singapore", "sg"),
    ),
    HongKong(
        "🇭🇰",
        "HK",
        R.string.country_preset_hong_kong,
        listOf("香港", "hong kong", "hk"),
    ),
    Taiwan(
        "🇹🇼",
        "TW",
        R.string.country_preset_taiwan,
        listOf("台湾", "台灣", "taiwan", "tw"),
    ),
    Korea(
        "🇰🇷",
        "KR",
        R.string.country_preset_korea,
        listOf("韩国", "韓國", "korea", "kr", "首尔", "首爾", "seoul"),
    ),
    Germany(
        "🇩🇪",
        "DE",
        R.string.country_preset_germany,
        listOf("德国", "德國", "germany", "de", "法兰克福", "frankfurt"),
    ),
    UnitedKingdom(
        "🇬🇧",
        "GB",
        R.string.country_preset_united_kingdom,
        listOf("英国", "英國", "uk", "united kingdom", "britain", "london", "伦敦", "倫敦"),
    ),
    ;

    /** Filter stored in [com.v2ray.ang.dto.entities.ProfileItem.policyGroupFilter]. */
    val filter: String = keywords.joinToString("|", prefix = "(?i)(", postfix = ")") { escapeKeyword(it) }

    private val regex: Regex by lazy { Regex(filter) }

    /** True when [remarks] names this region, using exactly the filter written into the profile. */
    fun matches(remarks: String?): Boolean =
        !remarks.isNullOrBlank() && regex.containsMatchIn(remarks)

    /** True when [countryCode] (as a probe reports it) is this region. */
    fun matchesCountry(countryCode: String?): Boolean =
        countryCode?.trim()?.equals(isoCode, ignoreCase = true) == true

    companion object {
        /** The preset a probe's country code belongs to; null for regions the presets do not cover. */
        fun fromIsoCode(countryCode: String?): CountryPreset? =
            countryCode?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { code -> entries.firstOrNull { it.isoCode.equals(code, ignoreCase = true) } }
    }
}

/**
 * Escapes a keyword and word-bounds it when it is a plain ASCII token, so `sg` matches
 * "SG-01 / Singapore" but not "Osgiliath". CJK keywords are matched as they are, since `\b` has no
 * meaning between two Han characters.
 */
private fun escapeKeyword(keyword: String): String {
    val escaped = Regex.escape(keyword)
    val asciiToken = keyword.all { it.code < 128 } && keyword.any { it.isLetterOrDigit() }
    return if (asciiToken) "\\b$escaped\\b" else escaped
}
