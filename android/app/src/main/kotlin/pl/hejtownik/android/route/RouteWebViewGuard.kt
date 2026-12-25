package pl.hejtownik.android.route

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteProxy
import pl.hejtownik.core.route.RouteState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class RouteWebViewGuard(
    private val route: RoutePolicy,
    private val proxy: WebViewProxy,
    private val httpTunnelPort: () -> Int? = { null },
    scope: CoroutineScope,
    private val confirmTimeout: Duration = 10.seconds,
    private val torWebViewsEnabled: Boolean = TOR_WEBVIEWS_ENABLED,
) : WebViewGate {

    companion object {
        const val TOR_WEBVIEWS_ENABLED: Boolean = false
    }

    private val published = MutableStateFlow<WebViewAccess>(
        if (route.mode == RouteMode.Off) WebViewAccess.Allowed(route.epoch.value) else WebViewAccess.Pending,
    )
    override val access: StateFlow<WebViewAccess> get() = published

    override fun permits(allowed: WebViewAccess.Allowed): Boolean =
        published.value == allowed &&
            route.epoch.value == allowed.epoch &&
            when (route.mode) {
                RouteMode.Off -> true
                RouteMode.Tor -> torWebViewsEnabled && route.state.value == RouteState.Ready
                RouteMode.WireGuard -> false
                RouteMode.Proxy -> false
            }

    private data class Applied(val epoch: Int, val rule: WebViewProxyRule)

    private var applied: Applied? = null

    private var mayBeOverridden = false

    init {
        scope.launch {
            combine(route.state, route.epoch) { state, epoch -> state to epoch }.collectLatest { evaluate() }
        }
    }

    private suspend fun evaluate() {
        val epoch = route.epoch.value
        try {
            when (route.mode) {
                RouteMode.Off -> allowInOff(epoch)
                RouteMode.WireGuard -> published.value = WebViewAccess.Refused(WebViewRefusal.WireGuardNotVerified)
                RouteMode.Proxy -> published.value = WebViewAccess.Refused(WebViewRefusal.ProxyWebViewsHeld)
                RouteMode.Tor -> allowThroughTor(epoch)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

            published.value = WebViewAccess.Refused(WebViewRefusal.NotConfirmed)
        }
    }

    private suspend fun allowInOff(epoch: Int) {
        if (mayBeOverridden) {
            published.value = WebViewAccess.Pending
            val cleared = withTimeoutOrNull(confirmTimeout) { proxy.clear() } == true
            if (!cleared) {
                published.value = WebViewAccess.Refused(WebViewRefusal.NotConfirmed)
                return
            }
            applied = null
            mayBeOverridden = false
        }

        if (route.mode == RouteMode.Off && route.epoch.value == epoch) published.value = WebViewAccess.Allowed(epoch)
    }

    private suspend fun allowThroughTor(epoch: Int) {
        if (!torWebViewsEnabled) {
            published.value = WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld)
            return
        }
        if (route.state.value != RouteState.Ready) {
            published.value = WebViewAccess.Refused(WebViewRefusal.RouteNotReady)
            return
        }
        if (!proxy.supported) {
            published.value = WebViewAccess.Refused(WebViewRefusal.Unsupported)
            return
        }
        val socks = route.proxyFor() as? RouteProxy.Socks
        if (socks == null || socks.port == RouteProxy.ClosedPort) {
            published.value = WebViewAccess.Refused(WebViewRefusal.RouteNotReady)
            return
        }
        val known = applied
        if (known != null && known.epoch == epoch) {
            published.value = WebViewAccess.Allowed(epoch)
            return
        }
        published.value = WebViewAccess.Pending
        val rule = confirm(socks.port)

        if (route.state.value != RouteState.Ready || route.epoch.value != epoch) return
        if (rule == null) {
            published.value = WebViewAccess.Refused(WebViewRefusal.NotConfirmed)
            return
        }
        applied = Applied(epoch, rule)
        published.value = WebViewAccess.Allowed(epoch)
    }

    private suspend fun confirm(socksPort: Int): WebViewProxyRule? {
        val socks = WebViewProxyRule.Socks5(socksPort)
        if (applyOne(socks)) return socks
        val http = httpTunnelPort()?.takeIf { it in 1..65535 }?.let { WebViewProxyRule.HttpTunnel(it) } ?: return null
        return http.takeIf { applyOne(it) }
    }

    private suspend fun applyOne(rule: WebViewProxyRule): Boolean {
        mayBeOverridden = true
        return withTimeoutOrNull(confirmTimeout) { proxy.override(rule) } == true
    }
}
