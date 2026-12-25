package pl.hejtownik.android.route

import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.route.RouteProxy

sealed interface WebViewProxyRule {
    val url: String

    data class Socks5(val port: Int) : WebViewProxyRule {
        init {
            require(port in 1..65535) { "not a port" }
        }

        override val url: String get() = "socks5://${RouteProxy.Loopback}:$port"
    }

    data class HttpTunnel(val port: Int) : WebViewProxyRule {
        init {
            require(port in 1..65535) { "not a port" }
        }

        override val url: String get() = "http://${RouteProxy.Loopback}:$port"
    }
}

interface WebViewProxy {
    val supported: Boolean

    suspend fun override(rule: WebViewProxyRule): Boolean

    suspend fun clear(): Boolean
}

interface HttpTunnelPortSource {
    val httpTunnelPort: StateFlow<Int?>
}
