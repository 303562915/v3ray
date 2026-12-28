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
import com.v2ray.ang.dto.TrafficSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface

/** Samples kept for the speed sparklines, matching Bettbox's 30-point buffer. */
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
 * When the current tunnel came up.
 *
 * The home page is rebuilt every time a tab is switched, so a start time kept inside the page
 * restarted the run time from zero on every switch. This lives outside the composable and is only
 * reset when the tunnel stops, so the figure keeps counting while the page is gone.
 */
internal object ConnectionClock {
    private var startedAtElapsed = 0L

    /** Starts the clock on the first frame that reports a running tunnel; stops it when it drops. */
    fun syncRunning(running: Boolean) {
        if (!running) {
            startedAtElapsed = 0L
        } else if (startedAtElapsed == 0L) {
            startedAtElapsed = SystemClock.elapsedRealtime()
        }
    }

    /** How long the tunnel has been up, or 0 while it is down. */
    fun uptimeMillis(): Long =
        if (startedAtElapsed == 0L) {
            0L
        } else {
            (SystemClock.elapsedRealtime() - startedAtElapsed).coerceAtLeast(0L)
        }
}

/**
 * The page's beat.
 *
 * Speeds come from [traffic], the one-second sample the `:daemon` process broadcasts: the core
 * counter can only be read there, and reading it twice would reset it. Everything else here is
 * read locally and only while the screen is actually resumed, so nothing polls in the background.
 */
@Composable
internal fun rememberDashboardTick(
    isRunning: Boolean,
    traffic: TrafficSample,
    cards: List<DashboardCard>,
): DashboardTick {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var tick by remember { mutableStateOf(DashboardTick()) }
    val showSpeed = DashboardCard.Speed in cards
    val showMemory = DashboardCard.Memory in cards
    val showIntranet = DashboardCard.Intranet in cards

    LaunchedEffect(isRunning, lifecycle) {
        ConnectionClock.syncRunning(isRunning)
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
            while (isActive) {
                // Read from the shared clock, never from a start time captured here: this block is
                // cancelled when the page leaves the screen and would otherwise restart the count.
                tick = tick.copy(uptimeMillis = ConnectionClock.uptimeMillis())
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    LaunchedEffect(traffic, isRunning, showSpeed) {
        if (!isRunning) return@LaunchedEffect

        // Topology still uses the current rates when the speed graph is hidden.
        tick = tick.copy(
            downBps = traffic.proxyDownBps,
            upBps = traffic.proxyUpBps,
            totalDown = traffic.totalDown,
            totalUp = traffic.totalUp,
            speedHistory = if (showSpeed) tick.speedHistory.withSpeedSample(traffic.proxyDownBps) else emptyList(),
            upHistory = if (showSpeed) tick.upHistory.withSpeedSample(traffic.proxyUpBps) else emptyList(),
        )
    }

    LaunchedEffect(showMemory, showIntranet, lifecycle) {
        if (!showMemory && !showIntranet) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var slowTick = 0
            while (isActive) {
                if (showMemory && slowTick % MEMORY_EVERY_SLOW_TICKS == 0) {
                    val memory = withContext(Dispatchers.IO) { readMemory(context) }
                    tick = tick.copy(memory = memory)
                }
                if (showIntranet && slowTick % INTRANET_EVERY_SLOW_TICKS == 0) {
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

internal fun List<Long>.withSpeedSample(sample: Long): List<Long> = buildList(SPEED_HISTORY_SIZE) {
    val start = (this@withSpeedSample.size - SPEED_HISTORY_SIZE + 1).coerceAtLeast(0)
    for (index in start until this@withSpeedSample.size) add(this@withSpeedSample[index])
    add(sample)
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
            ?: return@runCatching null
        val network = manager.activeNetwork ?: return@runCatching null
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
