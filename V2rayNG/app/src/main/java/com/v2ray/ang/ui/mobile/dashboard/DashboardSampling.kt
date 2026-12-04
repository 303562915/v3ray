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
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreServiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.NetworkInterface
import kotlin.math.max

/** Samples kept for the speed sparkline, matching Bettbox's 30-point buffer. */
internal const val SPEED_HISTORY_SIZE = 30

private const val TICK_INTERVAL_MS = 1_000L
private const val MEMORY_EVERY_TICKS = 2
private const val INTRANET_EVERY_TICKS = 5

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
    /** Downstream bits per second, oldest first; drives the sparkline. */
    val speedHistory: List<Long> = emptyList(),
    val uptimeMillis: Long = 0L,
    val memory: MemoryUsage = MemoryUsage(),
    val intranetIp: String? = null,
    val intranetTransport: String? = null,
)

/**
 * One 1 s sampler for the whole page — Bettbox runs a single dashboard ticker and stops it as soon
 * as the page leaves the screen, so no widget owns a timer of its own. Memory and the local address
 * ride on slower counters of the same loop.
 */
@Composable
internal fun rememberDashboardTick(isRunning: Boolean): DashboardTick {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(DashboardTick()) }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            tick = DashboardTick()
            return@LaunchedEffect
        }

        val history = ArrayDeque<Long>(SPEED_HISTORY_SIZE)
        var totalDown = 0L
        var totalUp = 0L
        var lastAt = SystemClock.elapsedRealtime()
        val startedAt = lastAt
        var counted = 0
        var memory = MemoryUsage()
        var intranetIp: String? = null
        var intranetTransport: String? = null

        while (isActive) {
            val now = SystemClock.elapsedRealtime()
            val seconds = max(1L, now - lastAt) / 1000.0
            lastAt = now

            val sample = withContext(Dispatchers.IO) {
                var down = 0L
                var up = 0L
                CoreServiceManager.queryAllOutboundTrafficStats().forEach { stat ->
                    when (stat.direction) {
                        AppConfig.DOWNLINK -> down += stat.value
                        AppConfig.UPLINK -> up += stat.value
                    }
                }
                down to up
            }
            totalDown += sample.first
            totalUp += sample.second
            val downBps = (sample.first / seconds).toLong()

            if (counted % MEMORY_EVERY_TICKS == 0) memory = readMemory(context)
            if (counted % INTRANET_EVERY_TICKS == 0) {
                val local = readLocalNetwork(context)
                intranetIp = local.first
                intranetTransport = local.second
            }
            counted++

            if (history.size >= SPEED_HISTORY_SIZE) history.removeFirst()
            history.addLast(downBps)

            tick = DashboardTick(
                downBps = downBps,
                upBps = (sample.second / seconds).toLong(),
                totalDown = totalDown,
                totalUp = totalUp,
                speedHistory = history.toList(),
                uptimeMillis = now - startedAt,
                memory = memory,
                intranetIp = intranetIp,
                intranetTransport = intranetTransport,
            )
            delay(TICK_INTERVAL_MS)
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

    // The tun interface is the VPN itself, so look for the first addressed non-virtual interface.
    val address = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.asSequence()
            ?.filter { it.isUp && !it.isLoopback && !it.isVirtual }
            ?.flatMap { iface -> iface.inetAddresses.asSequence() }
            ?.firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address }
            ?.hostAddress
    }.getOrNull()

    return address to transport
}
