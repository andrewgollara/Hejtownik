package pl.hejtownik.core.route

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.io.IOException

enum class RouteMode { Off, Tor, WireGuard, Proxy }

sealed interface RouteBlock {
    data object ModuleMissing : RouteBlock

    data object ModuleInvalid : RouteBlock

    data class Starting(val percent: Int?) : RouteBlock

    data class Failed(val cause: String) : RouteBlock

    data object TunnelDown : RouteBlock

    data object ConsentNeeded : RouteBlock

    data object Switching : RouteBlock

    data object WebViewUnsupported : RouteBlock
}

sealed interface RouteState {
    data object Off : RouteState

    data class Blocked(val reason: RouteBlock) : RouteState

    data object Ready : RouteState
}

sealed interface RouteProxy {
    data object System : RouteProxy

    data class Socks(val host: String, val port: Int) : RouteProxy

    companion object {
        const val ClosedPort: Int = 1
        const val Loopback: String = "127.0.0.1"

        fun isIpv4Literal(text: String): Boolean {
            val parts = text.split('.')
            return parts.size == 4 && parts.all { part ->
                part.isNotEmpty() && part.length <= 3 && part.all { it in '0'..'9' } && (part.length == 1 || part[0] != '0') && part.toInt() in 0..255
            }
        }

        fun isUsableProxyHost(text: String): Boolean = isIpv4Literal(text) && text.substringBefore('.').toInt() in 1..223
    }
}

class RouteBlockedException(val state: RouteState) : IOException("the route is not ready: ${state::class.simpleName}")

interface RoutePolicy {
    val mode: RouteMode

    val state: StateFlow<RouteState>

    val epoch: StateFlow<Int>

    fun check() {
        if (mode == RouteMode.Off) return
        val seen = state.value
        if (seen != RouteState.Ready) throw RouteBlockedException(seen)
    }

    fun proxyFor(): RouteProxy

    companion object {
        val Off: RoutePolicy = OffRoutePolicy
    }
}

private object OffRoutePolicy : RoutePolicy {
    override val mode: RouteMode = RouteMode.Off
    override val state: StateFlow<RouteState> = MutableStateFlow(RouteState.Off)
    override val epoch: StateFlow<Int> = MutableStateFlow(0)
    override fun proxyFor(): RouteProxy = RouteProxy.System
}
