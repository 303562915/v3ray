package com.v2ray.ang.ui.mobile.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.VPN
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.enums.BalancerStrategyType
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.v2ray.ang.handler.MmkvManager.rememberMmkvString
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.root.RootManager
import com.v2ray.ang.ui.mobile.BackupActivity
import com.v2ray.ang.ui.mobile.RoutingSettingActivity
import com.v2ray.ang.ui.mobile.UserAssetActivity
import com.v2ray.ang.ui.mobile.compose.ColorPickerDialog
import com.v2ray.ang.ui.mobile.compose.ColorStyle
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.MiniScreenThumb
import com.v2ray.ang.ui.mobile.compose.PreviewChoice
import com.v2ray.ang.ui.mobile.compose.PreviewChoiceGroup
import com.v2ray.ang.ui.mobile.compose.SegmentedControl
import com.v2ray.ang.ui.mobile.compose.SettingsEditItem
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsGroupDivider
import com.v2ray.ang.ui.mobile.compose.SettingsListItem
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.TabAnimation
import com.v2ray.ang.ui.mobile.compose.BackAnimation
import com.v2ray.ang.ui.mobile.compose.THEME_SEED_DEFAULT
import com.v2ray.ang.ui.mobile.compose.TextScaleRange
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.compose.formatScalePercent
import com.v2ray.ang.ui.mobile.compose.hexLabel
import com.v2ray.ang.ui.mobile.compose.perceivedLuminance
import com.v2ray.ang.ui.mobile.compose.themeAccentSwatches
import com.v2ray.ang.ui.mobile.compose.themeSeedSwatches
import com.v2ray.ang.vm.ManagedModeViewModel
import com.v2ray.ang.vm.SettingsViewModel
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent

// The screens below are split out of the former single scrolling settings page. Each one owns the
// state of its own section only, so a section can be opened directly instead of being scrolled to.

@Composable
fun VpnSettingsPage() {
    var mode by rememberMmkvString(AppConfig.PREF_MODE, VPN)
    var useHevTun by rememberMmkvBool(AppConfig.PREF_USE_HEV_TUNNEL, false)
    var enableLocalProxy by rememberMmkvBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)

    var ipv6Enabled by rememberMmkvBool(AppConfig.PREF_IPV6_ENABLED, false)
    var preferIpv6 by rememberMmkvBool(AppConfig.PREF_PREFER_IPV6, false)
    var localDns by rememberMmkvBool(AppConfig.PREF_LOCAL_DNS_ENABLED, false)
    var fakeDns by rememberMmkvBool(AppConfig.PREF_FAKE_DNS_ENABLED, false)
    var vpnDns by rememberMmkvString(AppConfig.PREF_VPN_DNS, "")
    var appendHttpProxy by rememberMmkvBool(AppConfig.PREF_APPEND_HTTP_PROXY, false)
    var vpnBypassLan by rememberMmkvString(AppConfig.PREF_VPN_BYPASS_LAN, AppConfig.DEFAULT_VPN_BYPASS_LAN)
    var vpnInterfaceAddress by rememberMmkvString(AppConfig.PREF_VPN_INTERFACE_ADDRESS_CONFIG_INDEX, "0")
    var vpnMtu by rememberMmkvString(AppConfig.PREF_VPN_MTU, "")
    var hevTunLogLevel by rememberMmkvString(AppConfig.PREF_HEV_TUNNEL_LOGLEVEL, AppConfig.DEFAULT_HEV_TUNNEL_LOGLEVEL)
    var hevTunRwTimeout by rememberMmkvString(AppConfig.PREF_HEV_TUNNEL_RW_TIMEOUT, "")

    val isVpn = mode == VPN
    val hevTunEnabled = isVpn && useHevTun
    val effectiveLocalProxy = enableLocalProxy || hevTunEnabled

    val bypassLanEntries = stringArrayResource(R.array.vpn_bypass_lan).toList()
    val bypassLanValues = stringArrayResource(R.array.vpn_bypass_lan_value).toList()
    val interfaceAddrEntries = stringArrayResource(R.array.vpn_interface_address).toList()
    val interfaceAddrValues = stringArrayResource(R.array.vpn_interface_address_value).toList()
    val hevLogEntries = stringArrayResource(R.array.hev_tunnel_loglevel).toList()

    // One card per section, the way the reference settings pages stack them: the VPN's own
    // switches first, the connection knobs next, the tunnel's own knobs last.
    SettingsGroupCard {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_ipv6_enabled),
            summary = stringResource(R.string.summary_pref_ipv6_enabled),
            checked = ipv6Enabled,
            onCheckedChange = { ipv6Enabled = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_prefer_ipv6),
            summary = stringResource(R.string.summary_pref_prefer_ipv6),
            checked = preferIpv6,
            onCheckedChange = { preferIpv6 = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_local_dns_enabled),
            summary = stringResource(R.string.summary_pref_local_dns_enabled),
            checked = localDns,
            enabled = isVpn,
            onCheckedChange = { localDns = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_fake_dns_enabled),
            summary = stringResource(R.string.summary_pref_fake_dns_enabled),
            checked = fakeDns,
            enabled = isVpn && localDns,
            onCheckedChange = { fakeDns = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_vpn_dns),
            value = vpnDns,
            enabled = isVpn && !localDns,
            onValueChanged = { vpnDns = it }
        )
    }

    SettingsGroupCard(title = stringResource(R.string.settings_group_connection)) {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_append_http_proxy),
            summary = stringResource(R.string.summary_pref_append_http_proxy),
            checked = appendHttpProxy,
            enabled = effectiveLocalProxy,
            onCheckedChange = { appendHttpProxy = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_vpn_bypass_lan),
            entries = bypassLanEntries,
            values = bypassLanValues,
            selectedValue = vpnBypassLan,
            enabled = isVpn,
            onSelected = { vpnBypassLan = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_vpn_interface_address),
            entries = interfaceAddrEntries,
            values = interfaceAddrValues,
            selectedValue = vpnInterfaceAddress,
            enabled = isVpn,
            onSelected = { vpnInterfaceAddress = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_vpn_mtu),
            value = vpnMtu,
            enabled = isVpn,
            keyboardNumber = true,
            onValueChanged = { vpnMtu = it }
        )
    }

    SettingsGroupCard {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_use_hev_tunnel),
            summary = stringResource(R.string.summary_pref_use_hev_tunnel),
            checked = useHevTun,
            enabled = isVpn,
            onCheckedChange = {
                useHevTun = it
                if (it && !enableLocalProxy) {
                    enableLocalProxy = true
                }
            },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_hev_tunnel_loglevel),
            entries = hevLogEntries,
            values = hevLogEntries,
            selectedValue = hevTunLogLevel,
            enabled = hevTunEnabled,
            onSelected = { hevTunLogLevel = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_hev_tunnel_rw_timeout),
            value = hevTunRwTimeout,
            enabled = hevTunEnabled,
            keyboardNumber = true,
            onValueChanged = { hevTunRwTimeout = it }
        )
    }
}

@Composable
fun LocalProxySettingsPage() {
    var mode by rememberMmkvString(AppConfig.PREF_MODE, VPN)
    var useHevTun by rememberMmkvBool(AppConfig.PREF_USE_HEV_TUNNEL, false)
    var enableLocalProxy by rememberMmkvBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)
    var appendHttpProxy by rememberMmkvBool(AppConfig.PREF_APPEND_HTTP_PROXY, false)
    var proxySharing by rememberMmkvBool(AppConfig.PREF_PROXY_SHARING, false)
    var socksPort by rememberMmkvString(AppConfig.PREF_SOCKS_PORT, "")
    var dynamicSocksPort by rememberMmkvBool(AppConfig.PREF_DYNAMIC_SOCKS_PORT, false)
    var socksUsername by rememberMmkvString(AppConfig.PREF_SOCKS_USERNAME, "")
    var socksPassword by rememberMmkvString(AppConfig.PREF_SOCKS_PASSWORD, "")
    var socksEnableUdp by rememberMmkvBool(AppConfig.PREF_SOCKS_ENABLE_UDP, AppConfig.DEFAULT_SOCKS_ENABLE_UDP)

    val localProxyForced = mode == VPN && useHevTun
    val effectiveLocalProxy = enableLocalProxy || localProxyForced

    SettingsGroupCard {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_enable_local_proxy),
            summary = stringResource(R.string.summary_pref_enable_local_proxy),
            checked = enableLocalProxy,
            enabled = !localProxyForced,
            onCheckedChange = {
                if (!localProxyForced) {
                    enableLocalProxy = it
                    if (!it && appendHttpProxy) {
                        appendHttpProxy = false
                    }
                }
            },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_proxy_sharing_enabled),
            summary = stringResource(R.string.summary_pref_proxy_sharing_enabled),
            checked = proxySharing,
            enabled = effectiveLocalProxy,
            onCheckedChange = { proxySharing = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_dynamic_socks_port),
            summary = stringResource(R.string.summary_pref_dynamic_socks_port),
            checked = dynamicSocksPort,
            enabled = effectiveLocalProxy,
            onCheckedChange = { dynamicSocksPort = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_socks_port),
            value = socksPort,
            enabled = effectiveLocalProxy && !dynamicSocksPort,
            keyboardNumber = true,
            onValueChanged = { socksPort = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_socks_username),
            value = socksUsername,
            enabled = effectiveLocalProxy,
            onValueChanged = { socksUsername = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_socks_password),
            value = socksPassword,
            enabled = effectiveLocalProxy,
            isPassword = true,
            onValueChanged = { socksPassword = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_socks_enable_udp),
            summary = stringResource(R.string.summary_pref_socks_enable_udp),
            checked = socksEnableUdp,
            enabled = effectiveLocalProxy,
            onCheckedChange = { socksEnableUdp = it }
        )
    }
}

@Composable
fun DnsSettingsPage() {
    var localDns by rememberMmkvBool(AppConfig.PREF_LOCAL_DNS_ENABLED, false)
    var remoteDns by rememberMmkvString(AppConfig.PREF_REMOTE_DNS, "")
    var domesticDns by rememberMmkvString(AppConfig.PREF_DOMESTIC_DNS, "")
    var dnsParallelQuery by rememberMmkvBool(AppConfig.PREF_DNS_PARALLEL_QUERY, false)
    var dnsServeStale by rememberMmkvBool(AppConfig.PREF_DNS_SERVE_STALE, false)
    var validateRegion by rememberMmkvBool(AppConfig.PREF_DNS_VALIDATE_REGION, true)
    var dnsHosts by rememberMmkvString(AppConfig.PREF_DNS_HOSTS, "")

    SettingsGroupCard {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_local_dns_enabled),
            summary = stringResource(R.string.summary_pref_local_dns_enabled),
            checked = localDns,
            onCheckedChange = { localDns = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_remote_dns),
            value = remoteDns,
            onValueChanged = { remoteDns = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_domestic_dns),
            value = domesticDns,
            onValueChanged = { domesticDns = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_dns_parallel_query),
            summary = stringResource(R.string.summary_dns_parallel_query),
            checked = dnsParallelQuery,
            onCheckedChange = { dnsParallelQuery = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_dns_serve_stale),
            summary = stringResource(R.string.summary_dns_serve_stale),
            checked = dnsServeStale,
            onCheckedChange = { dnsServeStale = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_dns_validate_region),
            summary = stringResource(R.string.summary_pref_dns_validate_region),
            checked = validateRegion,
            onCheckedChange = { validateRegion = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_dns_hosts),
            value = dnsHosts,
            onValueChanged = { dnsHosts = it }
        )
    }
}

@Composable
fun CoreSettingsPage() {
    var ignoreInsecureNodeWarning by rememberMmkvBool(AppConfig.PREF_IGNORE_INSECURE_NODE_WARNING, false)
    var sniffingEnabled by rememberMmkvBool(AppConfig.PREF_SNIFFING_ENABLED, true)
    var routeOnlyEnabled by rememberMmkvBool(AppConfig.PREF_ROUTE_ONLY_ENABLED, false)
    var coreLogLevel by rememberMmkvString(AppConfig.PREF_LOGLEVEL, "warning")
    var outboundResolveMethod by rememberMmkvString(AppConfig.PREF_OUTBOUND_DOMAIN_RESOLVE_METHOD, AppConfig.DEFAULT_OUTBOUND_DOMAIN_RESOLVE_METHOD)
    var hysteriaPortHoppingInterval by rememberMmkvString(AppConfig.PREF_HYSTERIA_PORT_HOPPING_INTERVAL, "30")

    val coreLogLevelEntries = stringArrayResource(R.array.core_loglevel).toList()
    val outboundResolveEntries = stringArrayResource(R.array.outbound_domain_resolve_method).toList()
    val outboundResolveValues = stringArrayResource(R.array.outbound_domain_resolve_method_value).toList()

    SettingsGroupCard {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_ignore_insecure_node_warning),
            summary = stringResource(R.string.summary_pref_ignore_insecure_node_warning),
            checked = ignoreInsecureNodeWarning,
            onCheckedChange = { ignoreInsecureNodeWarning = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_sniffing_enabled),
            summary = stringResource(R.string.summary_pref_sniffing_enabled),
            checked = sniffingEnabled,
            onCheckedChange = { sniffingEnabled = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_route_only_enabled),
            summary = stringResource(R.string.summary_pref_route_only_enabled),
            checked = routeOnlyEnabled,
            onCheckedChange = { routeOnlyEnabled = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_core_loglevel),
            entries = coreLogLevelEntries,
            values = coreLogLevelEntries,
            selectedValue = coreLogLevel,
            onSelected = { coreLogLevel = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_outbound_domain_resolve_method),
            entries = outboundResolveEntries,
            values = outboundResolveValues,
            selectedValue = outboundResolveMethod,
            onSelected = { outboundResolveMethod = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_hysteria_port_hopping_interval),
            value = hysteriaPortHoppingInterval,
            onValueChanged = { hysteriaPortHoppingInterval = it }
        )
    }
}

@Composable
fun MuxSettingsPage() {
    var mux by rememberMmkvBool(AppConfig.PREF_MUX_ENABLED, false)
    var muxConcurrency by rememberMmkvString(AppConfig.PREF_MUX_CONCURRENCY, "8")
    var muxXudpConcurrency by rememberMmkvString(AppConfig.PREF_MUX_XUDP_CONCURRENCY, AppConfig.DEFAULT_MUX_XUDP_CONCURRENCY)
    var muxXudpQuic by rememberMmkvString(AppConfig.PREF_MUX_XUDP_QUIC, "reject")

    val xudpQuicEntries = stringArrayResource(R.array.mux_xudp_quic_entries).toList()
    val xudpQuicValues = stringArrayResource(R.array.mux_xudp_quic_value).toList()
    val muxXudpConcurrencyInt = muxXudpConcurrency.toIntOrNull() ?: AppConfig.DEFAULT_MUX_XUDP_CONCURRENCY.toInt()

    SettingsGroupCard(title = stringResource(R.string.title_mux_settings)) {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_mux_enabled),
            summary = stringResource(R.string.summary_pref_mux_enabled),
            checked = mux,
            onCheckedChange = { mux = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_mux_concurrency),
            value = muxConcurrency,
            enabled = mux,
            keyboardNumber = true,
            onValueChanged = { muxConcurrency = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_mux_xudp_concurrency),
            value = muxXudpConcurrency,
            enabled = mux,
            keyboardNumber = true,
            onValueChanged = { muxXudpConcurrency = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_mux_xudp_quic),
            entries = xudpQuicEntries,
            values = xudpQuicValues,
            selectedValue = muxXudpQuic,
            enabled = mux && muxXudpConcurrencyInt >= 0,
            onSelected = { muxXudpQuic = it }
        )
    }
}

@Composable
fun FragmentSettingsPage() {
    var fragment by rememberMmkvBool(AppConfig.PREF_FRAGMENT_ENABLED, false)
    var fragmentPackets by rememberMmkvString(AppConfig.PREF_FRAGMENT_PACKETS, "tlshello")
    var fragmentLength by rememberMmkvString(AppConfig.PREF_FRAGMENT_LENGTH, "50-100")
    var fragmentInterval by rememberMmkvString(AppConfig.PREF_FRAGMENT_INTERVAL, "10-20")
    var fragmentMaxSplit by rememberMmkvString(AppConfig.PREF_FRAGMENT_MAXSPLIT, "10")

    val fragmentPacketsEntries = stringArrayResource(R.array.fragment_packets).toList()

    SettingsGroupCard(title = stringResource(R.string.title_fragment_settings)) {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_fragment_enabled),
            checked = fragment,
            onCheckedChange = { fragment = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_fragment_packets),
            entries = fragmentPacketsEntries,
            values = fragmentPacketsEntries,
            selectedValue = fragmentPackets,
            enabled = fragment,
            onSelected = { fragmentPackets = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_fragment_length),
            value = fragmentLength,
            enabled = fragment,
            onValueChanged = { fragmentLength = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_fragment_interval),
            value = fragmentInterval,
            enabled = fragment,
            onValueChanged = { fragmentInterval = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_fragment_maxsplit),
            value = fragmentMaxSplit,
            enabled = fragment,
            keyboardNumber = true,
            onValueChanged = { fragmentMaxSplit = it }
        )
    }
}

/**
 * 策略组检测：新建策略组默认用哪种负载策略，以及内核多久探测一轮、按多久超时判定。
 */
@Composable
fun PolicyGroupDetectionPage(viewModel: SettingsViewModel) {
    var policyGroupDefaultType by rememberMmkvString(
        AppConfig.PREF_POLICY_GROUP_DEFAULT_TYPE,
        BalancerStrategyType.LEAST_PING.policyGroupTypeIndex.toString()
    )
    val policyGroupTypeEntries = stringArrayResource(R.array.policy_group_type).toList()
    // The same switch the subscription update dialog exposes. It stays off by default, so one failed
    // measurement — a network hiccup, a node that is only temporarily rate-limited — never costs a
    // node. Group tests themselves never remove members; this only governs subscription batches.
    var autoRemoveInvalidAfterTest by rememberMmkvBool(AppConfig.PREF_AUTO_REMOVE_INVALID_AFTER_TEST, false)
    SettingsGroupCard {
        SettingsListItem(
            title = stringResource(R.string.title_policy_group_type),
            entries = policyGroupTypeEntries,
            values = policyGroupTypeEntries.indices.map(Int::toString),
            selectedValue = policyGroupDefaultType,
            onSelected = { policyGroupDefaultType = it },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_auto_remove_invalid_after_test),
            summary = stringResource(R.string.summary_pref_auto_remove_invalid_after_test),
            checked = autoRemoveInvalidAfterTest,
            onCheckedChange = { autoRemoveInvalidAfterTest = it }
        )
    }
    ObservatorySettingsPage(viewModel = viewModel)
}

@Composable
fun ObservatorySettingsPage(viewModel: SettingsViewModel) {
    var observatoryLeastPingInterval by rememberMmkvString(AppConfig.PREF_OBSERVATORY_LEAST_PING_INTERVAL, AppConfig.OBSERVATORY_LEAST_PING_INTERVAL)
    var observatoryLeastLoadInterval by rememberMmkvString(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_INTERVAL, AppConfig.OBSERVATORY_LEAST_LOAD_INTERVAL)
    var observatoryLeastLoadMethod by rememberMmkvString(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_METHOD, AppConfig.OBSERVATORY_LEAST_LOAD_METHOD)
    var observatoryLeastLoadSampling by rememberMmkvString(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_SAMPLING, AppConfig.OBSERVATORY_LEAST_LOAD_SAMPLING)
    var observatoryLeastLoadTimeout by rememberMmkvString(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_TIMEOUT, AppConfig.OBSERVATORY_LEAST_LOAD_TIMEOUT)

    val observatoryLeastLoadMethodEntries = stringArrayResource(R.array.observatory_least_load_method).toList()

    SettingsGroupCard(title = stringResource(R.string.title_observatory_settings)) {
        SettingsEditItem(
            title = stringResource(R.string.title_pref_observatory_least_ping_interval),
            value = observatoryLeastPingInterval,
            onValueChanged = {
                viewModel.validateObservatoryDuration(it)?.let { value ->
                    observatoryLeastPingInterval = value
                }
            },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_observatory_least_load_interval),
            value = observatoryLeastLoadInterval,
            onValueChanged = {
                viewModel.validateObservatoryDuration(it)?.let { value ->
                    observatoryLeastLoadInterval = value
                }
            },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_observatory_least_load_method),
            entries = observatoryLeastLoadMethodEntries,
            values = observatoryLeastLoadMethodEntries,
            selectedValue = observatoryLeastLoadMethod,
            onSelected = { observatoryLeastLoadMethod = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_observatory_least_load_sampling),
            value = observatoryLeastLoadSampling,
            keyboardNumber = true,
            onValueChanged = {
                viewModel.validateObservatorySampling(it)?.let { value ->
                    observatoryLeastLoadSampling = value
                }
            },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_observatory_least_load_timeout),
            value = observatoryLeastLoadTimeout,
            onValueChanged = {
                viewModel.validateObservatoryDuration(it)?.let { value ->
                    observatoryLeastLoadTimeout = value
                }
            }
        )
    }
}

@Composable
private fun AdvancedCoreSettingsPage(
    systemVpnSettingsAvailable: Boolean,
    onSystemVpnSettingsClicked: () -> Unit
) {
    var isBooted by rememberMmkvBool(AppConfig.PREF_IS_BOOTED, false)
    var delayTestUrl by rememberMmkvString(AppConfig.PREF_DELAY_TEST_URL, "")
    var speedTestUrl by rememberMmkvString(AppConfig.PREF_SPEED_TEST_URL, AppConfig.PROBE_SPEED_URL)
    var realPingConcurrency by rememberMmkvString(AppConfig.PREF_REAL_PING_CONCURRENCY, "16")
    var ipApiUrl by rememberMmkvString(AppConfig.PREF_IP_API_URL, "")

    SettingsGroupCard(title = stringResource(R.string.settings_group_advanced)) {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_is_booted),
            summary = stringResource(R.string.summary_pref_is_booted),
            checked = isBooted,
            onCheckedChange = { isBooted = it },
            divider = true,
        )
        if (systemVpnSettingsAvailable) {
            SettingsMenuItem(
                title = stringResource(R.string.title_system_vpn_settings),
                subtitle = stringResource(R.string.summary_system_vpn_settings),
                onClick = onSystemVpnSettingsClicked,
                divider = true,
            )
        }
        SettingsListItem(
            title = stringResource(R.string.title_pref_delay_test_url),
            entries = AppConfig.DELAY_TEST_URLS,
            values = AppConfig.DELAY_TEST_URLS,
            selectedValue = delayTestUrl.ifBlank { AppConfig.DELAY_TEST_URL },
            onSelected = { delayTestUrl = it },
            divider = true,
        )
        SettingsListItem(
            title = stringResource(R.string.title_pref_speed_test_url),
            entries = AppConfig.SPEED_TEST_URLS,
            values = AppConfig.SPEED_TEST_URLS,
            selectedValue = speedTestUrl.takeIf { it in AppConfig.SPEED_TEST_URLS }
                ?: SettingsManager.getSpeedTestUrl(),
            onSelected = { speedTestUrl = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_real_ping_concurrency),
            value = realPingConcurrency,
            keyboardNumber = true,
            onValueChanged = { realPingConcurrency = it },
            divider = true,
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_ip_api_url),
            value = ipApiUrl,
            onValueChanged = { ipApiUrl = it }
        )
    }
}

@Composable
fun ModeSettingsPage(
    viewModel: SettingsViewModel,
    onModeHelpClicked: () -> Unit
) {
    var mode by rememberMmkvString(AppConfig.PREF_MODE, VPN)
    var enableRootMode by rememberMmkvBool(AppConfig.PREF_ROOT_MODE_ENABLE, false)
    var lanSharing by rememberMmkvBool(AppConfig.PREF_ROOT_LAN_SHARING, false)

    val modeEntries = stringArrayResource(R.array.mode_entries).toList()
    val modeValues = stringArrayResource(R.array.mode_value).toList()

    SettingsGroupCard {
        SettingsListItem(
            title = stringResource(R.string.title_mode),
            entries = modeEntries,
            values = modeValues,
            selectedValue = mode,
            onSelected = { mode = it },
            divider = true,
        )
        SettingsMenuItem(
            title = stringResource(R.string.title_mode_help),
            onClick = onModeHelpClicked,
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_root_mode_enabled),
            summary = stringResource(R.string.summary_root_mode_enabled),
            checked = enableRootMode,
            onCheckedChange = { newValue ->
                if (newValue && !RootManager.cachedRoot()) {
                    viewModel.checkAndRequestRoot {
                        enableRootMode = true
                    }
                } else {
                    enableRootMode = newValue
                }
            },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_root_lan_sharing),
            summary = stringResource(R.string.summary_root_lan_sharing),
            checked = lanSharing,
            onCheckedChange = { newValue ->
                if (newValue && !RootManager.cachedRoot()) {
                    viewModel.checkAndRequestRoot {
                        lanSharing = true
                    }
                } else {
                    lanSharing = newValue
                }
            }
        )
    }
}

@Composable
fun AppearanceSettingsPage() {
    var speedEnabled by rememberMmkvBool(AppConfig.PREF_SPEED_ENABLED, false)
    var confirmRemove by rememberMmkvBool(AppConfig.PREF_CONFIRM_REMOVE, false)
    var doubleColumnDisplay by rememberMmkvBool(AppConfig.PREF_DOUBLE_COLUMN_DISPLAY, false)
    var groupAllDisplay by rememberMmkvBool(AppConfig.PREF_GROUP_ALL_DISPLAY, false)
    var dynamicColor by rememberMmkvBool(AppConfig.PREF_DYNAMIC_COLOR, true)
    var uiModeNight by rememberMmkvString(AppConfig.PREF_UI_MODE_NIGHT, "0")
    var language by remember {
        mutableStateOf(
            MmkvManager.decodeSettingsString(AppConfig.PREF_LANGUAGE, "auto") ?: "auto"
        )
    }
    val themeSeedIndex by ThemeManager.seedIndex.collectAsStateWithLifecycle()
    val pureBlackMode by ThemeManager.pureBlack.collectAsStateWithLifecycle()
    val dockStyle by ThemeManager.dockStyle.collectAsStateWithLifecycle()
    val liquidGlass by ThemeManager.liquidGlass.collectAsStateWithLifecycle()
    val colorStyle by ThemeManager.colorStyle.collectAsStateWithLifecycle()
    val tabAnimation by ThemeManager.tabAnimation.collectAsStateWithLifecycle()
    val backAnimation by ThemeManager.backAnimation.collectAsStateWithLifecycle()
    val customAccents by ThemeManager.customAccents.collectAsStateWithLifecycle()
    val textScaleEnabled by ThemeManager.textScaleEnabled.collectAsStateWithLifecycle()
    val textScale by ThemeManager.textScale.collectAsStateWithLifecycle()
    var showColorPicker by remember { mutableStateOf(false) }
    // The miniatures have to be drawn on the side the user is actually looking at.
    val dark = LocalDarkTheme.current

    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    LaunchedEffect(dynamicColorSupported) {
        if (!dynamicColorSupported && dynamicColor) {
            dynamicColor = false
            ThemeManager.setDynamicColorEnabled(false)
        }
    }

    val languageEntries = stringArrayResource(R.array.language_select).toList()
    val languageValues = stringArrayResource(R.array.language_select_value).toList()
    val uiModeNightEntries = stringArrayResource(R.array.ui_mode_night).toList()
    val uiModeNightValues = stringArrayResource(R.array.ui_mode_night_value).toList()
    val nightIndex = uiModeNightValues.indexOf(uiModeNight).coerceAtLeast(0)
    // The swatches the page draws are the theme's own list: the built-in twelve plus the ones the
    // user added, in the same order the stored index points into.
    val swatches = themeAccentSwatches(customAccents)
    val swatchIndex = themeSeedIndex.coerceIn(0, swatches.lastIndex)

    /**
     * Picks an accent: stores the index, and turns dynamic colour off if it was on — otherwise the
     * wallpaper's colours would keep winning and the page would look unresponsive.
     */
    val pickAccent: (Int) -> Unit = { index ->
        ThemeManager.setSeedIndex(index)
        if (dynamicColor) {
            dynamicColor = false
            ThemeManager.setDynamicColorEnabled(false)
        }
    }

    if (showColorPicker) {
        ColorPickerDialog(
            initialColor = Color(swatches[swatchIndex]),
            onConfirm = { picked ->
                showColorPicker = false
                val argb = picked.toArgb().toLong() and 0xFFFFFFFFL
                val existing = customAccents.indexOf(argb)
                // A colour that is already in the list is selected rather than appended twice.
                val index = if (existing >= 0) {
                    themeSeedSwatches.size + existing
                } else {
                    ThemeManager.addCustomAccent(argb)
                    themeSeedSwatches.size + customAccents.size
                }
                pickAccent(index)
            },
            onDismiss = { showColorPicker = false }
        )
    }

    // One card for the theme itself, the way the reference apps stack it: a live preview, the
    // swatches, then the dark-mode switch. Everything below is ordinary display preference.
    SettingsGroupCard(title = stringResource(R.string.settings_group_appearance)) {
        ThemePreview()
        SettingsGroupDivider()
        ThemeSectionLabel(stringResource(R.string.title_pref_theme_color))
        ThemeAccentPicker(
            swatches = swatches,
            builtInCount = themeSeedSwatches.size,
            selectedIndex = swatchIndex,
            canAdd = customAccents.size < ThemeManager.MAX_CUSTOM_ACCENTS,
            onSelect = pickAccent,
            onAdd = { showColorPicker = true },
            onRemove = { ThemeManager.removeCustomAccent(it) }
        )
        if (customAccents.isNotEmpty()) {
            SettingsMenuItem(
                title = stringResource(R.string.theme_accent_reset),
                divider = true,
                onClick = {
                    ThemeManager.resetCustomAccents()
                    pickAccent(THEME_SEED_DEFAULT)
                }
            )
        }
        SettingsGroupDivider()
        ThemeSectionLabel(stringResource(R.string.title_pref_color_style))
        SegmentedControl(
            segments = listOf(
                stringResource(R.string.color_style_vivid),
                stringResource(R.string.color_style_soft),
                stringResource(R.string.color_style_monochrome)
            ),
            selectedIndex = colorStyle.ordinal,
            onSelect = { index ->
                ThemeManager.setColorStyle(
                    ColorStyle.entries.getOrNull(index) ?: ColorStyle.Default
                )
            }
        )
        SettingsGroupDivider()
        ThemeSectionLabel(stringResource(R.string.title_pref_ui_mode_night))
        SegmentedControl(
            segments = uiModeNightEntries,
            selectedIndex = nightIndex,
            onSelect = { index ->
                val value = uiModeNightValues.getOrNull(index) ?: return@SegmentedControl
                uiModeNight = value
                ThemeManager.setThemeMode(value)
            }
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_dynamic_color),
            summary = stringResource(R.string.summary_pref_dynamic_color),
            checked = dynamicColor,
            enabled = dynamicColorSupported,
            divider = true,
            onCheckedChange = {
                dynamicColor = it
                ThemeManager.setDynamicColorEnabled(it)
            }
        )
        // The two dark-mode surfaces with a screen miniature each, the way the reference theme
        // page shows them: the difference between standard and pure black is invisible in words.
        PreviewChoiceGroup(
            title = stringResource(R.string.title_pref_pure_black),
            value = pureBlackMode,
            choices = listOf(
                PreviewChoice(
                    value = false,
                    label = stringResource(R.string.liquid_glass_standard),
                    thumb = { MiniScreenThumb(dark = true, pureBlack = false) }
                ),
                PreviewChoice(
                    value = true,
                    label = stringResource(R.string.title_pref_pure_black),
                    thumb = { MiniScreenThumb(dark = true, pureBlack = true) }
                )
            ),
            onSelect = { enabled ->
                // Pure black is a dark-mode surface. Choosing it while the app is light would
                // store a setting that visibly changes nothing, so the theme follows along.
                if (enabled && !dark) {
                    uiModeNight = UI_MODE_DARK
                    ThemeManager.setThemeMode(UI_MODE_DARK)
                }
                ThemeManager.setPureBlack(enabled)
            }
        )
    }

    Spacer(modifier = Modifier.height(12.dp))
    // Motion: how a page arrives, and how large the app's own text is drawn.
    SettingsGroupCard(title = stringResource(R.string.title_pref_motion)) {
        ThemeSectionLabel(stringResource(R.string.title_pref_tab_animation))
        SegmentedControl(
            segments = listOf(
                stringResource(R.string.tab_animation_slide),
                stringResource(R.string.tab_animation_fade)
            ),
            selectedIndex = tabAnimation.ordinal,
            onSelect = { index ->
                ThemeManager.setTabAnimation(
                    TabAnimation.entries.getOrNull(index) ?: TabAnimation.Default
                )
            }
        )
        SettingsGroupDivider()
        ThemeSectionLabel(stringResource(R.string.title_pref_back_animation))
        SegmentedControl(
            segments = listOf(
                stringResource(R.string.back_animation_card),
                stringResource(R.string.tab_animation_slide),
                stringResource(R.string.tab_animation_fade)
            ),
            selectedIndex = backAnimation.ordinal,
            onSelect = { index ->
                BackAnimation.entries.getOrNull(index)?.let(ThemeManager::setBackAnimation)
            }
        )
        SettingsGroupDivider()
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_text_scale),
            summary = stringResource(R.string.summary_pref_text_scale),
            checked = textScaleEnabled,
            divider = true,
            onCheckedChange = { ThemeManager.setTextScaleEnabled(it) }
        )
        TextScaleRow(
            enabled = textScaleEnabled,
            scale = textScale,
            onScale = { ThemeManager.setTextScale(it) }
        )
    }

    Spacer(modifier = Modifier.height(12.dp))
    // The bar's own card, the way the reference theme page groups it: how it sits on the page,
    // then how much glass it draws.
    SettingsGroupCard(title = stringResource(R.string.title_pref_dock_style)) {
        // Both dock styles with a screen miniature: "floating" and "docked" only mean something
        // once you see the bar leave the edge or lean on it.
        PreviewChoiceGroup(
            title = "",
            value = dockStyle,
            choices = listOf(
                PreviewChoice(
                    value = DockStyle.FLOATING,
                    label = stringResource(R.string.dock_style_floating),
                    thumb = { MiniScreenThumb(dark = dark, floatingBar = true) }
                ),
                PreviewChoice(
                    value = DockStyle.DOCKED,
                    label = stringResource(R.string.dock_style_docked),
                    thumb = { MiniScreenThumb(dark = dark, floatingBar = false) }
                )
            ),
            onSelect = { ThemeManager.setDockStyle(it) }
        )
        SettingsGroupDivider()
        // The glass levels with a miniature each: three words cannot show what "ultra" looks like.
        PreviewChoiceGroup(
            title = stringResource(R.string.title_pref_liquid_glass),
            value = liquidGlass,
            choices = listOf(
                PreviewChoice(
                    value = LiquidGlass.NONE,
                    label = stringResource(R.string.liquid_glass_none),
                    thumb = { MiniScreenThumb(dark = dark, liquidGlass = false) }
                ),
                PreviewChoice(
                    value = LiquidGlass.STANDARD,
                    label = stringResource(R.string.liquid_glass_standard),
                    thumb = { MiniScreenThumb(dark = dark, liquidGlass = true, glassStrength = 1f) }
                ),
                PreviewChoice(
                    value = LiquidGlass.ULTRA,
                    label = stringResource(R.string.liquid_glass_ultra),
                    thumb = { MiniScreenThumb(dark = dark, liquidGlass = true, glassStrength = 1.4f) }
                ),
                PreviewChoice(
                    value = LiquidGlass.MAX,
                    label = stringResource(R.string.liquid_glass_max),
                    thumb = { MiniScreenThumb(dark = dark, liquidGlass = true, glassStrength = 1.7f) }
                )
            ),
            onSelect = { ThemeManager.setLiquidGlass(it) }
        )
        ThemeHint(stringResource(R.string.summary_pref_liquid_glass))
        // A real gaussian needs Android 12; below it the bar can only paint a translucent colour,
        // and saying so beats letting the setting look broken.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            ThemeHint(stringResource(R.string.liquid_glass_unsupported))
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    SettingsGroupCard {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_speed_enabled),
            summary = stringResource(R.string.summary_pref_speed_enabled),
            checked = speedEnabled,
            divider = true,
            onCheckedChange = { speedEnabled = it }
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_confirm_remove),
            summary = stringResource(R.string.summary_pref_confirm_remove),
            checked = confirmRemove,
            divider = true,
            onCheckedChange = { confirmRemove = it }
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_double_column_display),
            summary = stringResource(R.string.summary_pref_double_column_display),
            checked = doubleColumnDisplay,
            divider = true,
            onCheckedChange = {
                doubleColumnDisplay = it
                SettingsChangeManager.makeSetupGroupTab()
            }
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_group_all_display),
            summary = stringResource(R.string.summary_pref_group_all_display),
            checked = groupAllDisplay,
            onCheckedChange = {
                groupAllDisplay = it
                SettingsChangeManager.makeSetupGroupTab()
            }
        )
    }

    Spacer(modifier = Modifier.height(12.dp))
    SettingsGroupCard {
        SettingsListItem(
            title = stringResource(R.string.title_language),
            entries = languageEntries,
            values = languageValues,
            selectedValue = language,
            onSelected = {
                language = it
                AppLocaleManager.setApplicationLanguage(it)
            }
        )
    }
}

/** Side inset inside a card: the same 14dp the reference theme page uses. */
private val ThemeRowInset = 14.dp

/** The `PREF_UI_MODE_NIGHT` value that means "always dark"; see `resolveDarkTheme`. */
private const val UI_MODE_DARK = "2"

/** A small label over one block of the theme card: the row below it needs a name. */
@Composable
private fun ThemeSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = ThemeRowInset,
            end = ThemeRowInset,
            top = 12.dp,
            bottom = 2.dp
        )
    )
}

/** One line of explanation under a control that cannot explain itself. */
@Composable
private fun ThemeHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = ThemeRowInset,
            end = ThemeRowInset,
            top = 2.dp,
            bottom = 12.dp
        )
    )
}

/**
 * The text scale as a stepper: the current percentage on the left, minus and plus on the right.
 *
 * A stepper rather than a slider because the range is small and every step is a deliberate choice;
 * the buttons stop at the ends of the range instead of letting the value run past it.
 */
@Composable
private fun TextScaleRow(enabled: Boolean, scale: Float, onScale: (Float) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = ThemeRowInset + 14.dp, end = ThemeRowInset, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = formatScalePercent(scale),
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.weight(1f)
        )
        ScaleStepButton(
            glyph = "\u2212",
            enabled = enabled && scale > TextScaleRange.MIN,
            onClick = { onScale(scale - TextScaleRange.STEP) }
        )
        Spacer(modifier = Modifier.width(8.dp))
        ScaleStepButton(
            glyph = "+",
            enabled = enabled && scale < TextScaleRange.MAX,
            onClick = { onScale(scale + TextScaleRange.STEP) }
        )
    }
}

@Composable
private fun ScaleStepButton(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                if (enabled) scheme.surfaceContainerHigh else scheme.surfaceContainerLow
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
    }
}

/** How many accent swatches share a row; twelve accents make two even rows of six. */
private const val ACCENTS_PER_ROW = 6

/** Outer diameter of one accent swatch, ring included. */
private val AccentSwatchSize = 34.dp

/**
 * The accent as the app actually fills things: a pill on primary, a dot on its container and one
 * on the secondary container. It repaints the moment a swatch is picked, because the theme is
 * applied above this page.
 *
 * The hex is read back off [MaterialTheme.colorScheme] rather than off the swatch: what the theme
 * paints is the derived accent, which is a different tone from the seed on either side of the
 * light/dark divide.
 */
@Composable
private fun ThemePreview() {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThemeRowInset, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(scheme.primary)
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(
                text = scheme.primary.hexLabel(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onPrimary
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(scheme.primaryContainer)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(scheme.secondaryContainer)
        )
    }
}

/**
 * The accent swatches, six to a row: a bare circle each, and the selected one is ringed rather
 * than filled with a badge over its own colour.
 *
 * The last slot is the "add" affordance while there is room for another accent, and an accent the
 * user added can be removed by a long press — the two things the reference app's swatch strip does
 * that a fixed palette cannot.
 */
@Composable
private fun ThemeAccentPicker(
    swatches: List<Long>,
    builtInCount: Int,
    selectedIndex: Int,
    canAdd: Boolean,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onRemove: (Long) -> Unit
) {
    val cells = swatches.size + if (canAdd) 1 else 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThemeRowInset, vertical = 10.dp)
    ) {
        (0 until cells).toList().chunked(ACCENTS_PER_ROW).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { index ->
                    if (index < swatches.size) {
                        AccentSwatch(
                            argb = swatches[index],
                            selected = index == selectedIndex,
                            onSelect = { onSelect(index) },
                            onRemove = if (index >= builtInCount) {
                                { onRemove(swatches[index]) }
                            } else {
                                null
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        AddAccentSwatch(onAdd = onAdd, modifier = Modifier.weight(1f))
                    }
                }
                // The last row may be short; the empty slots keep the columns aligned.
                repeat(ACCENTS_PER_ROW - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AccentSwatch(
    argb: Long,
    selected: Boolean,
    onSelect: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val fill = Color(argb)
    // A ring in the text colour rather than in primary: on the accent's own circle a primary ring
    // would be the very same colour and read as no ring at all.
    val ring = if (selected) scheme.onSurface else scheme.outlineVariant.copy(alpha = 0.6f)
    val label = stringResource(R.string.title_pref_theme_color) + " " + fill.hexLabel()
    val removeLabel = stringResource(R.string.theme_accent_remove) + " " + fill.hexLabel()
    Box(
        modifier = modifier.padding(vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(AccentSwatchSize)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = ring,
                    shape = CircleShape
                )
                .padding(4.dp)
                .clip(CircleShape)
                .background(fill)
                .semantics {
                    this.selected = selected
                    contentDescription = if (onRemove != null) removeLabel else label
                }
                .combinedClickable(
                    role = Role.RadioButton,
                    onClick = onSelect,
                    onLongClick = onRemove
                ),
            contentAlignment = Alignment.Center
        ) {
            // The selected accent keeps a dot of its own ink so it still reads on bright fills.
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (fill.perceivedLuminance() > 0.45f) Color(0xFF16181D) else Color.White
                        )
                )
            }
        }
    }
}

/** The empty slot that opens the colour picker. */
@Composable
private fun AddAccentSwatch(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val addLabel = stringResource(R.string.theme_accent_add)
    Box(
        modifier = modifier.padding(vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(AccentSwatchSize)
                .border(
                    width = 1.dp,
                    color = scheme.outlineVariant.copy(alpha = 0.8f),
                    shape = CircleShape
                )
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh)
                .semantics { contentDescription = addLabel }
                .clickable(role = Role.Button, onClick = onAdd),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "+",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The general settings page: the core card and the log, both unfolded in place so nothing needs a
 * second page in between.
 */
@Composable
fun GeneralSettingsPage(viewModel: SettingsViewModel, isRunning: Boolean) {
    val context = LocalContext.current

    // Card 1 — the core: start/stop, what happens to this window once it connects, the restore
    // policy, and the battery whitelist that keeps the core alive after the task is swiped away.
    SettingsGroupCard(title = stringResource(R.string.settings_group_core)) {
        // A real switch that mirrors the live core state. A flip follows isRunning instead of
        // flipping a local copy; with the core stopped the daemon receiver does not exist, so the
        // "start" side has to launch the service directly instead of broadcasting a toggle.
        SettingsSwitchItem(
            icon = painterResource(R.drawable.ic_qu_switch_24dp),
            title = stringResource(R.string.title_kernel_toggle),
            summary = stringResource(R.string.summary_kernel_toggle),
            checked = isRunning,
            onCheckedChange = {
                if (isRunning) {
                    LauncherManager.stopService(context)
                } else {
                    LauncherManager.startService(context)
                }
            },
            divider = true,
        )
        // The old three-way picker collapsed into a switch: off keeps the window, on exits the
        // process once this window's connect lands. Either way the core keeps running in the
        // :daemon process, so exiting never drops the tunnel.
        var releaseUiMode by remember {
            mutableStateOf(
                MmkvManager.decodeSettingsString(
                    AppConfig.PREF_RELEASE_UI_ON_CONNECT,
                    AppConfig.RELEASE_UI_OFF
                ) ?: AppConfig.RELEASE_UI_OFF
            )
        }
        SettingsSwitchItem(
            title = stringResource(R.string.title_release_ui_on_connect),
            summary = stringResource(R.string.summary_release_ui_on_connect),
            checked = releaseUiMode == AppConfig.RELEASE_UI_EXIT,
            onCheckedChange = { exit ->
                releaseUiMode = if (exit) AppConfig.RELEASE_UI_EXIT else AppConfig.RELEASE_UI_OFF
                MmkvManager.encodeSettings(AppConfig.PREF_RELEASE_UI_ON_CONNECT, releaseUiMode)
            },
            divider = true,
        )
        var kernelAutoRestore by rememberMmkvBool(AppConfig.PREF_KERNEL_AUTO_RESTORE, true)
        SettingsSwitchItem(
            title = stringResource(R.string.title_kernel_auto_restore),
            summary = stringResource(R.string.summary_kernel_auto_restore),
            checked = kernelAutoRestore,
            onCheckedChange = { kernelAutoRestore = it },
            divider = true,
        )
        // Background keep-alive is a detection, not a toggle: a red dot until the battery exemption
        // is granted, then "done". Re-checked on resume; a long-press also marks it done for ROMs
        // whose vendor battery page never updates the AOSP whitelist this API reads.
        val lifecycleOwner = LocalLifecycleOwner.current
        var batteryIgnored by remember { mutableStateOf(viewModel.isBatteryOptimizationIgnored(context)) }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    batteryIgnored = viewModel.isBatteryOptimizationIgnored(context)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        var batteryManualDone by rememberMmkvBool(AppConfig.PREF_BATTERY_OPTIMIZATION_MANUALLY_DONE, false)
        val batteryDone = batteryIgnored || batteryManualDone
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_lock_24dp),
            title = stringResource(R.string.title_battery_optimization),
            subtitle = stringResource(
                if (batteryDone) R.string.battery_optimization_done else R.string.battery_optimization_needed
            ),
            trailingDot = !batteryDone,
            onClick = { viewModel.openBatteryOptimizationSettings(context) },
            onLongClick = { batteryManualDone = true }
        )
    }

    // Backup and restore act on this install's own data, so the entry sits on the general page
    // instead of hiding behind the about page.
    SettingsGroupCard(title = stringResource(R.string.settings_group_data)) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_backup_24dp),
            title = stringResource(R.string.title_configuration_backup_restore),
            showChevron = true,
            onClick = { context.startActivity(Intent(context, BackupActivity::class.java)) }
        )
    }

    // The log entry moved to the settings tab itself: it is the first thing a bug report needs, so
    // two taps down in this page was the wrong depth for it.
}

/** The network page: how the traffic leaves the phone, plus the engine knobs behind it. */
@Composable
fun NetworkSettingsPage(onPageSelected: (SettingsPage) -> Unit) {
    SettingsGroupCard(title = stringResource(R.string.settings_group_connection)) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_privacy_24dp),
            title = stringResource(R.string.title_vpn_settings),
            showChevron = true,
            onClick = { onPageSelected(SettingsPage.Vpn) },
            divider = true,
        )
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_share_24dp),
            title = stringResource(R.string.title_local_proxy_settings),
            showChevron = true,
            onClick = { onPageSelected(SettingsPage.LocalProxy) },
            divider = true,
        )
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_routing_24dp),
            title = stringResource(R.string.title_dns_settings),
            showChevron = true,
            onClick = { onPageSelected(SettingsPage.Dns) },
            divider = true,
        )
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_qu_switch_24dp),
            title = stringResource(R.string.title_mode_settings),
            showChevron = true,
            onClick = { onPageSelected(SettingsPage.Mode) }
        )
    }

    // The engine internals and the traffic tuning are network settings too: they change how packets
    // leave the phone, so they live on this page instead of a separate "advanced" one.
    SettingsGroupCard(title = stringResource(R.string.settings_group_advanced)) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_source_code_24dp),
            title = stringResource(R.string.title_core_settings),
            showChevron = true,
            onClick = { onPageSelected(SettingsPage.Core) },
            divider = true,
        )
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_edit_24dp),
            title = stringResource(R.string.title_tuning),
            showChevron = true,
            onClick = { onPageSelected(SettingsPage.Tuning) }
        )
    }
}

/**
 * The managed mode: every service switch plus the knobs that decide where those rules point.
 *
 * It is its own page rather than a row on the general page because the service list is long and the
 * two pickers below it each need a dialog; keeping them together groups one feature in one place.
 */
@Composable
fun ManagedSettingsPage() {
    val viewModel: ManagedModeViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    ManagedServiceSwitchCard(viewModel = viewModel)
    ManagedOtherCard(viewModel = viewModel)
}

/** Split tunnelling rules and the bundled asset lists they can reference. */
@Composable
fun RouteSettingsPage() {
    val context = LocalContext.current
    // The card is labelled with the group name, not the first row's: the row below already says
    // "routing rules", and a card titled with it would read as a field of its own.
    SettingsGroupCard(title = stringResource(R.string.settings_group_routing)) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_routing_24dp),
            title = stringResource(R.string.title_route_rules),
            showChevron = true,
            onClick = { context.startActivity(Intent(context, RoutingSettingActivity::class.java)) },
            divider = true,
        )
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_file_24dp),
            title = stringResource(R.string.title_user_asset_setting),
            showChevron = true,
            onClick = { context.startActivity(Intent(context, UserAssetActivity::class.java)) }
        )
    }
}

/**
 * Routing seen as one page: the rule list the user edits, and the managed mode whose service
 * switches generate part of that same list.
 *
 * They used to be two entries in the settings card, which split one routing table across two
 * screens that only differ by whether a rule is written by hand or by a service switch.
 */
@Composable
fun BuiltinSplitSettingsPage() {
    RouteSettingsPage()
    ManagedSettingsPage()
}

/** Everything that only ever gets tuned once: reuse, splitting and the diagnostic knobs. */
@Composable
fun TuningSettingsPage(
    systemVpnSettingsAvailable: Boolean,
    onSystemVpnSettingsClicked: () -> Unit
) {
    MuxSettingsPage()
    FragmentSettingsPage()
    AdvancedCoreSettingsPage(
        systemVpnSettingsAvailable = systemVpnSettingsAvailable,
        onSystemVpnSettingsClicked = onSystemVpnSettingsClicked
    )
}