package pl.hejtownik.android.route

import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode

enum class RouteUnavailable {
    NotInThisVersion,

    NoConfig,

    NoProxy,
}

sealed interface RouteAvailability {
    data object Available : RouteAvailability

    data class Unavailable(val why: RouteUnavailable) : RouteAvailability
}

object RouteFailure {
    const val NotAvailable = "not_available"

    const val StartFailed = "start_failed"

    const val NoConfig = "no_config"

    const val InvalidConfig = "invalid_config"

    const val HandshakeTimeout = "handshake_timeout"

    const val ServerNotFound = "server_not_found"

    const val TorTimeout = "tor_timeout"

    const val TorStopped = "tor_stopped"

    const val TorStartRefused = "tor_start_refused"

    const val NoProxy = "no_proxy"

    const val InvalidProxy = "invalid_proxy"

    const val ProxyUnreachable = "proxy_unreachable"
}

sealed interface RouteCheck {
    data object NotAvailable : RouteCheck

    data object TunnelNotUp : RouteCheck

    data class Handshake(val ageSeconds: Long?, val rxBytes: Long, val txBytes: Long) : RouteCheck
}

interface RouteEngine {
    val mode: RouteMode

    val availability: RouteAvailability

    suspend fun start(controller: RouteController)

    suspend fun stop()

    suspend fun check(): RouteCheck = RouteCheck.NotAvailable

    suspend fun reapStray() = Unit
}

class NotYetEngine(override val mode: RouteMode) : RouteEngine {
    override val availability: RouteAvailability = RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)

    override suspend fun start(controller: RouteController) {
        controller.report(mode, RouteBlock.Failed(RouteFailure.NotAvailable))
    }

    override suspend fun stop() = Unit
}

fun defaultRouteEngines(wireGuard: RouteEngine? = null, tor: RouteEngine? = null, proxy: RouteEngine? = null): List<RouteEngine> =
    listOf(tor ?: NotYetEngine(RouteMode.Tor), wireGuard ?: NotYetEngine(RouteMode.WireGuard), proxy ?: NotYetEngine(RouteMode.Proxy))
