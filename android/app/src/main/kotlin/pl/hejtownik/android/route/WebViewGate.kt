package pl.hejtownik.android.route

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

enum class WebViewRefusal {
    RouteNotReady,

    WireGuardNotVerified,

    Unsupported,

    TorWebViewsHeld,

    ProxyWebViewsHeld,

    NotConfirmed,
}

sealed interface WebViewAccess {
    data object Pending : WebViewAccess

    data class Allowed(val epoch: Int) : WebViewAccess

    data class Refused(val why: WebViewRefusal) : WebViewAccess
}

interface WebViewGate {
    val access: StateFlow<WebViewAccess>

    fun permits(allowed: WebViewAccess.Allowed): Boolean

        companion object {
        val Open: WebViewGate = object : WebViewGate {
            override val access: StateFlow<WebViewAccess> = MutableStateFlow(WebViewAccess.Allowed(0))
            override fun permits(allowed: WebViewAccess.Allowed): Boolean = true
        }
    }
}

suspend fun WebViewGate.awaitDecision(): WebViewAccess = access.first { it !is WebViewAccess.Pending }

class LazyWebViewGate(private val delegate: Lazy<WebViewGate>) : WebViewGate {
    override val access: StateFlow<WebViewAccess> get() = delegate.value.access
    override fun permits(allowed: WebViewAccess.Allowed): Boolean = delegate.value.permits(allowed)
}
