package com.v2ray.ang.service

internal class NetworkMonitorState<NetworkType : Any> {
    private var upstream: NetworkType? = null
    private var upstreamLost = false
    private var registered = false
    private var handoverGeneration = 0L

    fun register(): Boolean {
        if (registered) return false
        registered = true
        handoverGeneration++
        return true
    }

    fun unregister(): Boolean {
        if (!registered) return false
        registered = false
        handoverGeneration++
        upstream = null
        upstreamLost = false
        return true
    }

    fun isRegistered(): Boolean = registered

    fun onAvailable(network: NetworkType): Long? {
        if (!registered) return null
        val handover = upstream != null && (upstream != network || upstreamLost)
        upstream = network
        upstreamLost = false
        if (!handover) return null
        handoverGeneration++
        return handoverGeneration
    }

    fun shouldPublishCapabilities(network: NetworkType): Boolean =
        registered && upstream == network && !upstreamLost

    fun onLost(network: NetworkType): Boolean {
        if (!registered || upstream != network || upstreamLost) return false
        upstreamLost = true
        handoverGeneration++
        return true
    }

    fun isCurrentHandover(generation: Long): Boolean =
        registered && handoverGeneration == generation
}
