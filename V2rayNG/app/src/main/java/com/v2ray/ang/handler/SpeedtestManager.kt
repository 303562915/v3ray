package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.IPAPIInfo
import com.v2ray.ang.dto.IPQualityInfo
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.enums.IpQuality
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException

object SpeedtestManager {

    /** A short timeout on purpose: this lookup runs on top of the delay test and must not stall it. */
    private const val IP_QUALITY_TIMEOUT_MS = 3_000

    data class RemoteEndpointInfo(
        val country: String?,
        val ipAddress: String?,
        val quality: IpQuality? = null,
        val organization: String? = null,
    )

    /**
     * Measures the time taken to establish a TCP connection to a given URL and port.
     *
     * @param url The URL to connect to.
     * @param port The port to connect to.
     * @return The connection time in milliseconds, or -1 if the connection failed.
     */
    fun socketConnectTime(url: String, port: Int, timeoutMs: Int = 1500): Long {
        var socket: Socket? = null
        val start = System.currentTimeMillis()

        try {
            socket = Socket()
            socket.connect(InetSocketAddress(url, port), timeoutMs)

            return System.currentTimeMillis() - start
        } catch (e: UnknownHostException) {
            LogUtil.e(AppConfig.TAG, "Unknown host: $url", e)
        } catch (e: IOException) {
            LogUtil.e(AppConfig.TAG, "socketConnectTime IOException: ${e.message}")
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to establish socket connection to $url:$port", e)
        } finally {
            socket?.let { s ->
                try {
                    if (!s.isClosed) {
                        s.close()
                    }
                } catch (closeEx: IOException) {
                }
            }
        }
        return -1
    }

    /**
     * Reads the exit address the app is currently using.
     *
     * @param direct When true the lookup bypasses the local proxy and goes out over the system
     *   network, which is what the home page shows while the tunnel is off ("what am I on right
     *   now"), and mirrors what the reference client calls the DIRECT outbound.
     */
    fun getRemoteIPInfo(direct: Boolean = false): RemoteEndpointInfo? {
        val url = MmkvManager.decodeSettingsString(AppConfig.PREF_IP_API_URL)
            .takeIf { !it.isNullOrBlank() } ?: AppConfig.IP_API_URL

        val proxyUsername = SettingsManager.getSocksUsername()
        val proxyPassword = SettingsManager.getSocksPassword()
        val httpPort = if (direct) 0 else SettingsManager.getHttpPort()
        if (httpPort == 0 && !direct) return null
        val content = HttpUtil.getUrlContent(
            UrlContentRequest(
                url = url,
                timeout = 5000,
                httpPort = httpPort,
                proxyUsername = proxyUsername,
                proxyPassword = proxyPassword
            )
        ) ?: return null
        val ipInfo = JsonUtil.fromJsonSafe(content, IPAPIInfo::class.java) ?: return null

        val ip = listOf(
            ipInfo.ip,
            ipInfo.clientIp,
            ipInfo.ip_addr,
            ipInfo.query
        ).firstOrNull { !it.isNullOrBlank() }

        val country = listOf(
            ipInfo.country_code,
            ipInfo.country,
            ipInfo.countryCode,
            ipInfo.location?.country_code
        ).firstOrNull { !it.isNullOrBlank() }

        val quality = ip?.let { queryIpQuality(it, direct) }

        // Two independent sources: the geo endpoint knows the operator, the quality endpoint knows
        // the address class. Either one is enough to label the exit.
        val organization = quality?.second
            ?: ipInfo.organization?.takeIf { it.isNotBlank() }
            ?: ipInfo.isp?.takeIf { it.isNotBlank() }

        return RemoteEndpointInfo(
            country = country,
            ipAddress = ip,
            quality = quality?.first ?: organization?.let(::classifyByOperator),
            organization = organization,
        )
    }

    /**
     * Last-resort classification from the operator name, used when the quality endpoint does not
     * answer. A hosting brand in the name means datacenter; anything else is treated as a line from
     * an ordinary carrier, which is what the label is for.
     */
    private fun classifyByOperator(organization: String): IpQuality {
        val name = organization.uppercase()
        val datacenter = listOf(
            "AMAZON", "AWS", "GOOGLE", "GCP", "MICROSOFT", "AZURE", "CLOUDFLARE", "DIGITALOCEAN",
            "HETZNER", "OVH", "VULTR", "LINODE", "AKAMAI", "ORACLE", "ALIBABA", "ALICLOUD",
            "TENCENT", "CONTABO", "SCALEWAY", "LEASEWEB", "M247", "CHOOPA", "DATACENTER",
            "DATA CENTER", "HOSTING", "SERVER", "CLOUD", "VPS"
        )
        return if (datacenter.any { name.contains(it) }) IpQuality.Datacenter
        else IpQuality.Residential
    }

    /**
     * Asks the quality endpoint what kind of address the exit is, so the home page can label it
     * residential or datacenter like the reference client does.
     *
     * Any failure returns null and simply leaves the label off — this is decoration on top of the
     * delay test, never a reason to fail it.
     */
    private fun queryIpQuality(ip: String, direct: Boolean = false): Pair<IpQuality, String?>? {
        val httpPort = if (direct) 0 else SettingsManager.getHttpPort()
        if (httpPort == 0 && !direct) return null

        return runCatching {
            val content = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = AppConfig.IP_QUALITY_API_URL + ip,
                    timeout = IP_QUALITY_TIMEOUT_MS,
                    httpPort = httpPort,
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword(),
                )
            ) ?: return@runCatching null
            val info = JsonUtil.fromJsonSafe(content, IPQualityInfo::class.java)
                ?: return@runCatching null

            val hosting = info.is_datacenter == true ||
                info.asn?.type?.equals("hosting", ignoreCase = true) == true ||
                info.company?.type?.equals("hosting", ignoreCase = true) == true
            val quality = when {
                hosting -> IpQuality.Datacenter
                info.is_mobile == true -> IpQuality.Mobile
                info.is_proxy == true || info.is_vpn == true -> IpQuality.Proxy
                else -> IpQuality.Residential
            }
            quality to (info.company?.name?.takeIf { it.isNotBlank() } ?: info.asn?.org)
        }.getOrNull()
    }
}
