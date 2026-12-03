package com.v2ray.ang.ui.mobile

/**
 * One selectable User-Agent value for a subscription request.
 *
 * [label] is a client brand name and is intentionally not localized. [value] is sent verbatim in
 * the `User-Agent` header; an empty value means "use the built-in default"
 * (`v2rayNG/<version>`), which is what [com.v2ray.ang.util.HttpUtil] already does for a blank value.
 */
data class UserAgentPreset(
    val label: String,
    val value: String
)

/**
 * Client identities subscription panels recognize. Panels commonly answer with a different
 * configuration format per User-Agent, so being able to imitate another client is a real fix when
 * a provider returns the wrong list for the default header.
 */
object UserAgentPresets {

    val list: List<UserAgentPreset> = listOf(
        UserAgentPreset("Clash", "Clash/1.0"),
        UserAgentPreset("Clash Meta", "clash.meta/1.19.1"),
        UserAgentPreset("Clash Verge", "clash-verge/v2.2.3"),
        UserAgentPreset("mihomo", "mihomo/1.19.1"),
        UserAgentPreset("v2rayN", "v2rayN/7.11.2"),
        UserAgentPreset("v2rayNG", "v2rayNG/1.10.31"),
        UserAgentPreset("Shadowrocket", "Shadowrocket/2.2.66"),
        UserAgentPreset("Karing", "Karing/1.1.2"),
        UserAgentPreset("sing-box", "SFA/1.11.1"),
        UserAgentPreset("Hiddify", "Hiddify/2.5.7"),
        UserAgentPreset("Quantumult X", "Quantumult%20X/1.4.2"),
        UserAgentPreset("Surge", "Surge/5.23.0"),
    )

    /** Returns the brand label for an exact preset value, or null for a custom/default value. */
    fun labelOf(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return list.firstOrNull { it.value == trimmed }?.label
    }
}
