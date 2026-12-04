package com.v2ray.ang.handler

/**
 * One service the managed mode can route on its own.
 *
 * [domains] are the rule targets Xray matches: `geosite:` tags, which the core resolves from the geo
 * data the app already keeps, so a service needs no bundled domain list of its own. [block] marks the
 * services that are meant to be refused rather than proxied.
 */
data class ManagedService(
    val id: String,
    val name: String,
    val domains: List<String>,
    val block: Boolean = false,
)

/**
 * The services the managed mode offers, mirroring the reference client's list.
 *
 * The names are brand names and stay untranslated on purpose: every locale shows them the same way,
 * and a user recognises "YouTube" faster than a translation.
 */
object ManagedServiceCatalog {

    val services: List<ManagedService> = listOf(
        ManagedService("ai", "AI", listOf("geosite:category-ai-!cn")),
        ManagedService("youtube", "YouTube", listOf("geosite:youtube")),
        ManagedService("fcm", "FCM", listOf("geosite:googlefcm")),
        ManagedService("google", "Google", listOf("geosite:google")),
        ManagedService("github", "GitHub", listOf("geosite:github")),
        ManagedService("telegram", "Telegram", listOf("geosite:telegram")),
        ManagedService("microsoft", "Microsoft", listOf("geosite:microsoft")),
        ManagedService("apple", "Apple", listOf("geosite:apple")),
        ManagedService("steam", "Steam", listOf("geosite:steam")),
        ManagedService("tiktok", "TikTok", listOf("geosite:tiktok")),
        ManagedService("twitter", "Twitter", listOf("geosite:twitter")),
        ManagedService("meta", "Meta", listOf("geosite:meta")),
        ManagedService("netflix", "Netflix", listOf("geosite:netflix")),
        ManagedService("spotify", "Spotify", listOf("geosite:spotify")),
        ManagedService("pikpak", "PikPak", listOf("geosite:pikpak")),
        ManagedService("crypto", "Crypto", listOf("geosite:category-cryptocurrency")),
        ManagedService("adblock", "AdBlock", listOf("geosite:category-ads"), block = true),
    )

    fun byId(id: String): ManagedService? = services.firstOrNull { it.id == id }
}
