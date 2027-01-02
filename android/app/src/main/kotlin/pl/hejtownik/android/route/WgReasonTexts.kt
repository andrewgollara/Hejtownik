package pl.hejtownik.android.route

import pl.hejtownik.android.R
import pl.hejtownik.android.route.wg.WgFailure
import pl.hejtownik.core.route.RouteBlock

internal fun wgFailureLine(reason: RouteBlock.Failed): RouteLine? = when (reason) {
    RouteBlock.Failed(RouteFailure.HandshakeTimeout) -> RouteLine(R.string.route_wg_diag_timeout, listOf(WgFailure.HANDSHAKE_SECONDS))
    RouteBlock.Failed(RouteFailure.ServerNotFound) -> RouteLine(R.string.route_wg_diag_server_not_found)
    RouteBlock.Failed(WgFailure.NothingSent) -> RouteLine(R.string.route_wg_diag_nothing_sent)
    RouteBlock.Failed(WgFailure.VpnNotStarted) -> RouteLine(R.string.route_wg_diag_vpn_not_started)
    RouteBlock.Failed(WgFailure.TunnelRefused) -> RouteLine(R.string.route_wg_diag_tunnel_refused)
    else -> WgFailure.fieldOf(reason)?.let { kind ->
        val field = checkNotNull(WgFailure.optionOf(kind))
        RouteLine(if (field.missing) R.string.route_wg_diag_missing_field else R.string.route_wg_diag_invalid_field, listOf(field.option))
    }
}

internal fun wgNoHandshakeHint(check: RouteCheck.Handshake): RouteLine =
    RouteLine(if (check.txBytes == 0L) R.string.route_wg_diag_check_nothing_sent else R.string.route_wg_diag_check_silent)
