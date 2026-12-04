package com.v2ray.ang.ui.mobile.dashboard

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Debug
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreServiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface

/** Samples kept for the speed sparkline, matching Bettbox's 30-point buffer. */
internal const val SPEED_HISTORY_SIZE = 30

private const val TICK_INTERVAL_MS = 1_000L
private const val SLOW_INTERVAL_MS = 2_000L
private const val MEMORY_EVERY_SLOW_TICKS = 1
private const val INTRANET_EVERY_SLOW_TICKS = 3

internal data class MemoryUsage(
    val processBytes: Long = 0L,
    val systemUsedBytes: Long = 0L,
    val systemTotalBytes: Long = 0L,
) {
    val systemFraction: Float
        get() = if (systemTotalBytes <= 0L) 0f
        else (systemUsedBytes.toFloat() / systemTotalBytes).coerceIn(0f, 1f)
}

/** Everything the dashboard widgets read on one beat. */
internal data class DashboardTick(
    val downBps: Long = 0L,
    val upBps: Long = 0L,
    val totalDown: Long = 0L,
    val totalUp: Long = 0L,
    /** Downstream bytes per second, oldest first; drives the download sparkline. */
    val speedHistory: List<Long> = emptyList(),
    /** Upstream bytes per second, oldest first; the upload block draws its own sparkline. */
    val upHistory: List<Long> = emptyList(),
    val uptimeMillis: Long = 0L,
    val memory: MemoryUsage = MemoryUsage(),
    val intranetIp: String? = null,
    val intranetTransport: String? = null,
)

/**
 * One 1 s sampler for the whole page — Bettbox runs a single dashboard ticker, and it only runs
 * while the screen is actually resumed, so no widget owns a timer and nothing polls in the
 * background.
 *
 * Traffic is gated on the service being up; memory and the local address are not, because they have
 * nothing to do with the tunnel and would otherwise sit at zero before the first connect.
 */
@Composable
internal fun rememberDashboardTick(isRunning: Boolean): DashboardTick {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var tick by remember { mutableStateOf(DashboardTick()) }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            tick = tick.copy(
                downBps = 0L,
                upBps = 0L,
                totalDown = 0L,
                totalUp = 0L,
                speedHistory = emptyList(),
                upHistory = emptyList(),
                uptimeMillis = 0L,
            )
            return@LaunchedEffect
        }

        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val history = ArrayDeque<Long>(SPEED_HISTORY_SIZE)
            val upHistory = ArrayDeque<Long>(SPEED_HISTORY_SIZE)
            var totalDown = 0L
            var totalUp = 0L
            var lastAt = SystemClock.elapsedRealtime()
            val startedAt = lastAt
            var first = true

            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val elapsedMs = now - lastAt
                lastAt = now

                // The core can go away mid-loop; a failed read must not take the page down with it.
                val sample = runCatching {
                    withContext(Dispatchers.IO) {
                        var down = 0L
                        var up = 0L
                        CoreServiceManager.queryAllOutboundTrafficStats()
                            .filterNot { it.tag == AppConfig.TAG_DIRECT || it.tag == AppConfig.TAG_BLOCKED }
                            .forEach { stat ->
                                when (stat.direction) {
                                    AppConfig.DOWNLINK -> down += stat.value
                                    AppConfig.UPLINK -> up += stat.value
                                }
                            }
                        down to up
                    }
                }.getOrDefault(0L to 0L)

                totalDown += sample.first
                totalUp += sample.second

                // The first pass has no interval to divide by, so it only primes the counters.
                if (first) {
                    first = false
                    delay(TICK_INTERVAL_MS)
                    continue
                }

                val seconds = (elapsedMs / 1000.0).coerceAtLeast(0.5)
                val downBps = (sample.first / seconds).toLong()
                val upBps = (sample.second / seconds).toLong()
                if (history.size >= SPEED_HISTORY_SIZE) history.removeFirst()
                history.addLast(downBps)
                if (upHistory.size >= SPEED_HISTORY_SIZE) upHistory.removeFirst()
                upHistory.addLast(upBps)

                tick = tick.copy(
                    downBps = downBps,
                    upBps = upBps,
                    totalDown = totalDown,
                    totalUp = totalUp,
                    speedHistory = history.toList(),
                    upHistory = upHistory.toList(),
                    uptimeMillis = now - startedAt,
                )
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var slowTick = 0
            while (isActive) {
                if (slowTick % MEMORY_EVERY_SLOW_TICKS == 0) {
                    val memory = withContext(Dispatchers.IO) { readMemory(context) }
                    tick = tick.copy(memory = memory)
                }
                if (slowTick % INTRANET_EVERY_SLOW_TICKS == 0) {
                    val local = withContext(Dispatchers.IO) { readLocalNetwork(context) }
                    tick = tick.copy(intranetIp = local.first, intranetTransport = local.second)
                }
                slowTick++
                delay(SLOW_INTERVAL_MS)
            }
        }
    }

    return tick
}

private fun readMemory(context: Context): MemoryUsage {
    val processBytes = runCatching {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        info.totalPss.toLong() * 1024L
    }.getOrDefault(0L)

    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ?: return MemoryUsage(processBytes = processBytes)
    val system = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(system)
    return MemoryUsage(
        processBytes = processBytes,
        systemUsedBytes = system.totalMem - system.availMem,
        systemTotalBytes = system.totalMem,
    )
}

/** Local address of the interface carrying the default route, plus its transport label. */
private fun readLocalNetwork(context: Context): Pair<String?, String?> {
    val transport = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = manager?.activeNetwork ?: return@runCatching null
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching null
        when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> null
        }
    }.getOrNull()

    // The tun interface carries the tunnel, so look for the first addressed physical interface.
    val address = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.asSequence()
            ?.filter { it.isUp && !it.isLoopback && !it.isVirtual }
            ?.flatMap { iface -> iface.inetAddresses.asSequence() }
            ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress
    }.getOrNull()

    return address to transport
}
