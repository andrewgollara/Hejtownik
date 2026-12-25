package pl.hejtownik.android.route

private object UnsupportedWebViewProxy : WebViewProxy {
    override val supported: Boolean = false
    override suspend fun override(rule: WebViewProxyRule): Boolean = false
    override suspend fun clear(): Boolean = false
}

fun platformWebViewProxy(): WebViewProxy = UnsupportedWebViewProxy
