package com.v2ray.ang.service

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.v2ray.ang.AppConfig
import com.v2ray.ang.extension.delay
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Watches the network that carries the tunnel and reports topology changes.
 *
 * Cellular -> Wi-Fi is a make-before-break handover: the new network is announced while the old one
 * is still connected, so the socket to the server is never reset and the core keeps using a dead
 * connection. Deciding that a handover happened is what this class is for, acting on it is not.
 *
 * Only used from Android P and above, see CoreServiceManager.startNetworkMonitor().
 * [onHandover] is invoked on a background thread after the debounce window and may block.
 */
class NetworkMonitor(
    private val connectivity: ConnectivityManager,
    private val scope: CoroutineScope,
    private val onUnderlyingNetworksChanged: (Array<Network>?) -> Unit,
    private val onHandover: () -> Unit,
) {
    private companion object {
        const val HANDOVER_DEBOUNCE_MS = 1000L
    }

    private val stateLock = Any()
    private val state = NetworkMonitorState<Network>()
    private var handoverJob: Job? = null

    val isRegistered: Boolean
        get() = synchronized(stateLock) { state.isRegistered() }

    /**
     * Unfortunately registerDefaultNetworkCallback is going to return our VPN interface:
     * https://android.googlesource.com/platform/frameworks/base/+/dda156ab0c5d66ad82bdcf76cda07cbc0a9c8a2e
     *
     * This makes doing a requestNetwork with REQUEST necessary so that we don't get ALL possible networks that
     * satisfies default network capabilities but only THE default network. Unfortunately we need to have
     * android.permission.CHANGE_NETWORK_STATE to be able to call requestNetwork.
     *
     * Source: https://android.googlesource.com/platform/frameworks/base/+/2df4c7d/services/core/java/com/android/server/ConnectivityService.java#887
     */
    private val request by lazy {
        NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()
    }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val generation = synchronized(stateLock) {
                if (!state.isRegistered()) return
                val nextGeneration = state.onAvailable(network)
                if (nextGeneration != null) {
                    handoverJob?.cancel()
                    handoverJob = null
                }
                onUnderlyingNetworksChanged(arrayOf(network))
                nextGeneration
            }
            if (generation != null) scheduleHandover(network, generation)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            synchronized(stateLock) {
                if (!state.shouldPublishCapabilities(network)) return
                onUnderlyingNetworksChanged(arrayOf(network))
            }
        }

        override fun onLost(network: Network) {
            synchronized(stateLock) {
                if (!state.onLost(network)) return
                handoverJob?.cancel()
                handoverJob = null
                onUnderlyingNetworksChanged(null)
            }
        }
    }

    /**
     * Starts watching. Safe to call more than once, only the first call registers.
     */
    fun register() {
        synchronized(stateLock) {
            if (!state.register()) return
            try {
                connectivity.requestNetwork(request, callback)
            } catch (e: Exception) {
                state.unregister()
                handoverJob?.cancel()
                handoverJob = null
                LogUtil.e(AppConfig.TAG, "NetworkMonitor: Failed to request network", e)
            }
        }
    }

    /**
     * Stops watching and drops the tracked state. Safe to call more than once.
     */
    fun unregister() {
        synchronized(stateLock) {
            if (!state.unregister()) return
            handoverJob?.cancel()
            handoverJob = null
            try {
                connectivity.unregisterNetworkCallback(callback)
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "NetworkMonitor: Failed to unregister callback", e)
            }
        }
    }

    private fun scheduleHandover(network: Network, generation: Long) {
        LogUtil.i(AppConfig.TAG, "NetworkMonitor: Upstream is now $network")
        val job = scope.launch {
            try {
                delay(HANDOVER_DEBOUNCE_MS)
                synchronized(stateLock) {
                    if (!state.isCurrentHandover(generation)) return@synchronized
                    onHandover()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "NetworkMonitor: Failed to handle upstream change", e)
            }
        }
        synchronized(stateLock) {
            if (state.isCurrentHandover(generation)) {
                handoverJob = job
            } else {
                job.cancel()
            }
        }
    }
}
