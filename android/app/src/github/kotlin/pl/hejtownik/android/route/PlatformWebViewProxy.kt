package pl.hejtownik.android.route

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

private class ProxyControllerWebViewProxy : WebViewProxy {
    override val supported: Boolean get() = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    override suspend fun override(rule: WebViewProxyRule): Boolean {
        if (!supported) return false
        return suspendCancellableCoroutine { cont ->
            try {
                val config = ProxyConfig.Builder().addProxyRule(rule.url).removeImplicitRules().build()
                ProxyController.getInstance().setProxyOverride(config, { it.run() }) { if (cont.isActive) cont.resume(true) }
            } catch (_: RuntimeException) {

                if (cont.isActive) cont.resume(false)
            }
        }
    }

    override suspend fun clear(): Boolean {
        if (!supported) return false
        return suspendCancellableCoroutine { cont ->
            try {
                ProxyController.getInstance().clearProxyOverride({ it.run() }) { if (cont.isActive) cont.resume(true) }
            } catch (_: RuntimeException) {
                if (cont.isActive) cont.resume(false)
            }
        }
    }
}

fun platformWebViewProxy(): WebViewProxy = ProxyControllerWebViewProxy()
