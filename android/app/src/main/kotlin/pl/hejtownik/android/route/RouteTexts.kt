package pl.hejtownik.android.route

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.android.route.proxy.ProxyRejectKind
import pl.hejtownik.android.route.wg.WgRejectKind
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState

data class RouteLine(@StringRes val res: Int, val args: List<Any> = emptyList())

@StringRes
fun routeModeNameRes(mode: RouteMode): Int = when (mode) {
    RouteMode.Off -> R.string.route_mode_off
    RouteMode.Tor -> R.string.route_mode_tor
    RouteMode.WireGuard -> R.string.route_mode_wireguard
    RouteMode.Proxy -> R.string.route_mode_proxy
}

fun reasonLine(mode: RouteMode, reason: RouteBlock): RouteLine = when (reason) {
    RouteBlock.ModuleMissing -> RouteLine(R.string.route_reason_module_missing)
    RouteBlock.ModuleInvalid -> RouteLine(R.string.route_reason_module_invalid)
    is RouteBlock.Starting -> reason.percent.let { percent ->
        if (percent == null) RouteLine(R.string.route_reason_starting, listOf(mode)) else RouteLine(R.string.route_reason_starting_percent, listOf(mode, percent))
    }
    is RouteBlock.Failed ->

        when (reason) {
            RouteBlock.Failed(RouteFailure.NotAvailable) -> RouteLine(R.string.route_reason_not_available, listOf(mode))
            RouteBlock.Failed(RouteFailure.NoConfig) -> RouteLine(R.string.route_reason_no_config)
            RouteBlock.Failed(RouteFailure.InvalidConfig) -> RouteLine(R.string.route_reason_invalid_config)
            RouteBlock.Failed(RouteFailure.HandshakeTimeout) -> RouteLine(R.string.route_reason_handshake_timeout)
            RouteBlock.Failed(RouteFailure.ServerNotFound) -> RouteLine(R.string.route_reason_server_not_found)
            RouteBlock.Failed(RouteFailure.TorTimeout) -> RouteLine(R.string.route_reason_tor_timeout)
            RouteBlock.Failed(RouteFailure.TorStartRefused) -> RouteLine(R.string.route_reason_tor_start_refused)
            RouteBlock.Failed(RouteFailure.NoProxy) -> RouteLine(R.string.route_reason_no_proxy)
            RouteBlock.Failed(RouteFailure.InvalidProxy) -> RouteLine(R.string.route_reason_invalid_proxy)
            RouteBlock.Failed(RouteFailure.ProxyUnreachable) -> RouteLine(R.string.route_reason_proxy_unreachable)
            else -> RouteLine(R.string.route_reason_failed, listOf(mode))
        }
    RouteBlock.TunnelDown -> RouteLine(R.string.route_reason_tunnel_down)
    RouteBlock.ConsentNeeded -> RouteLine(R.string.route_reason_consent)
    RouteBlock.Switching -> RouteLine(R.string.route_reason_switching)
    RouteBlock.WebViewUnsupported -> RouteLine(R.string.route_reason_webview)
}

fun statusLine(view: RouteView): RouteLine = when (val state = view.state) {
    RouteState.Off -> RouteLine(R.string.route_status_off)

    RouteState.Ready -> if (view.mode == RouteMode.Proxy) RouteLine(R.string.route_status_proxy_ready) else RouteLine(R.string.route_status_ready, listOf(view.mode))
    is RouteState.Blocked -> reasonLine(view.mode, state.reason)
}

fun bannerLine(view: RouteView): RouteLine? = (view.state as? RouteState.Blocked)?.let { reasonLine(view.mode, it.reason) }

fun moduleLine(state: TorModuleState): RouteLine? = when (state) {
    TorModuleState.Hidden -> null
    TorModuleState.Checking -> RouteLine(R.string.route_module_checking)
    TorModuleState.UnsupportedPhone -> RouteLine(R.string.route_module_unsupported_phone)
    is TorModuleState.NotInstalled -> RouteLine(R.string.route_module_not_installed, listOf(formatMegabytes(state.sizeBytes)))
    is TorModuleState.Outdated -> RouteLine(R.string.route_module_outdated)
    is TorModuleState.Damaged -> RouteLine(R.string.route_module_damaged)
    is TorModuleState.Installed -> RouteLine(R.string.route_module_installed, listOf(formatMegabytes(state.sizeBytes)))
    is TorModuleState.Downloading -> RouteLine(R.string.route_module_downloading, listOf(formatMegabytes(state.read), formatMegabytes(state.total)))
    is TorModuleState.Failed -> RouteLine(
        when (state.why) {
            TorInstallFailure.NetworkFailed -> R.string.route_module_fail_network
            TorInstallFailure.NotPublished -> R.string.route_module_fail_not_published
            TorInstallFailure.BadSize, TorInstallFailure.BadDigest -> R.string.route_module_fail_bad
            TorInstallFailure.AddressRefused -> R.string.route_module_fail_address
        },
    )
}

@StringRes
fun rejectRes(kind: WgRejectKind): Int = when (kind) {
    WgRejectKind.Empty -> R.string.route_wg_reject_empty
    WgRejectKind.TooLong -> R.string.route_wg_reject_too_long
    WgRejectKind.Syntax -> R.string.route_wg_reject_syntax
    WgRejectKind.UnknownSection -> R.string.route_wg_reject_unknown_section
    WgRejectKind.UnknownOption -> R.string.route_wg_reject_unknown_option
    WgRejectKind.Script -> R.string.route_wg_reject_script
    WgRejectKind.DuplicateOption -> R.string.route_wg_reject_duplicate
    WgRejectKind.NoInterface -> R.string.route_wg_reject_no_interface
    WgRejectKind.ManyInterfaces -> R.string.route_wg_reject_many_interfaces
    WgRejectKind.NoPeer -> R.string.route_wg_reject_no_peer
    WgRejectKind.ManyPeers -> R.string.route_wg_reject_many_peers
    WgRejectKind.MissingPrivateKey -> R.string.route_wg_reject_missing_private_key
    WgRejectKind.BadPrivateKey -> R.string.route_wg_reject_bad_private_key
    WgRejectKind.MissingAddress -> R.string.route_wg_reject_missing_address
    WgRejectKind.BadAddress -> R.string.route_wg_reject_bad_address
    WgRejectKind.MissingDns -> R.string.route_wg_reject_missing_dns
    WgRejectKind.BadDns -> R.string.route_wg_reject_bad_dns
    WgRejectKind.BadMtu -> R.string.route_wg_reject_bad_mtu
    WgRejectKind.BadListenPort -> R.string.route_wg_reject_bad_listen_port
    WgRejectKind.MissingPublicKey -> R.string.route_wg_reject_missing_public_key
    WgRejectKind.BadPublicKey -> R.string.route_wg_reject_bad_public_key
    WgRejectKind.BadPresharedKey -> R.string.route_wg_reject_bad_preshared_key
    WgRejectKind.MissingEndpoint -> R.string.route_wg_reject_missing_endpoint
    WgRejectKind.BadEndpoint -> R.string.route_wg_reject_bad_endpoint
    WgRejectKind.MissingAllowedIps -> R.string.route_wg_reject_missing_allowed_ips
    WgRejectKind.BadAllowedIps -> R.string.route_wg_reject_bad_allowed_ips
    WgRejectKind.NotFullTunnelV4 -> R.string.route_wg_reject_not_full_v4
    WgRejectKind.NotFullTunnelV6 -> R.string.route_wg_reject_not_full_v6
    WgRejectKind.BadKeepalive -> R.string.route_wg_reject_bad_keepalive
}

@StringRes
fun proxyRejectRes(kind: ProxyRejectKind): Int = when (kind) {
    ProxyRejectKind.Empty -> R.string.route_proxy_reject_empty
    ProxyRejectKind.TooLong -> R.string.route_proxy_reject_too_long
    ProxyRejectKind.Credentials -> R.string.route_proxy_reject_credentials
    ProxyRejectKind.Scheme -> R.string.route_proxy_reject_scheme
    ProxyRejectKind.NotAnAddress -> R.string.route_proxy_reject_not_address
    ProxyRejectKind.BadAddress -> R.string.route_proxy_reject_bad_address
    ProxyRejectKind.NoPort -> R.string.route_proxy_reject_no_port
    ProxyRejectKind.BadPort -> R.string.route_proxy_reject_bad_port
}

fun checkLines(check: RouteCheck): List<RouteLine> = when (check) {
    RouteCheck.NotAvailable -> listOf(RouteLine(R.string.route_check_unavailable))
    RouteCheck.TunnelNotUp -> listOf(RouteLine(R.string.route_check_tunnel_down), RouteLine(R.string.route_check_no_request))
    is RouteCheck.Handshake -> buildList {
        val age = check.ageSeconds
        add(
            when {
                age == null -> RouteLine(R.string.route_check_no_handshake)
                age < 120 -> RouteLine(R.string.route_check_handshake_seconds, listOf(age.toInt()))
                age < 2 * 3600 -> RouteLine(R.string.route_check_handshake_minutes, listOf((age / 60).toInt()))
                else -> RouteLine(R.string.route_check_handshake_hours, listOf((age / 3600).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            },
        )
        add(RouteLine(R.string.route_check_traffic, listOf(formatBytes(check.rxBytes), formatBytes(check.txBytes))))
        add(RouteLine(R.string.route_check_no_request))
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    val tenths = Math.round(value * 10)
    return "${tenths / 10},${tenths % 10} ${units[unit]}"
}
