package pl.hejtownik.android.login

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.core.auth.WebLoginDriver
import pl.hejtownik.core.auth.WebSignInOutcome
import kotlin.coroutines.resume

class AndroidWebLoginDriver(private val contextProvider: () -> Context) : WebLoginDriver {

    private val appContext: Context get() = contextProvider().applicationContext
    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override suspend fun signIn(loginUrl: String, username: String, password: String): WebSignInOutcome = withContext(Dispatchers.Main) {
        if (!WebLoginScripts.isAllowedNavigation(loginUrl)) return@withContext WebSignInOutcome.FormNotFound
        destroyView()
        val view = WebView(appContext)
        webView = view
        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            saveFormData = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !WebLoginScripts.isAllowedNavigation(request.url.toString())

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!WebLoginScripts.isAllowedNavigation(url)) view.stopLoading()
            }
        }
        view.loadUrl(loginUrl)
        val outcome = withTimeoutOrNull(TIMEOUT_MS) {

            var seen = "none"
            var waited = 0L
            while (seen != "form") {
                seen = probe(view)
                if (seen == "form") break
                if (seen == "challenge" && waited >= CHALLENGE_GRACE_MS) return@withTimeoutOrNull WebSignInOutcome.Challenge
                if (seen == "none" && waited >= FORM_WAIT_MS) return@withTimeoutOrNull WebSignInOutcome.FormNotFound
                delay(POLL_MS)
                waited += POLL_MS
            }

            if (evaluate(view, WebLoginScripts.fillAndSubmit(username, password)) != "submitted") return@withTimeoutOrNull WebSignInOutcome.FormNotFound

            var after = 0L
            while (after < RESULT_WAIT_MS) {
                delay(POLL_MS)
                after += POLL_MS
                if (hasSessionCookie()) return@withTimeoutOrNull WebSignInOutcome.Submitted
                when (probe(view)) {
                    "rejected" -> return@withTimeoutOrNull WebSignInOutcome.CredentialsRejected
                    "challenge" -> if (after >= CHALLENGE_GRACE_MS) return@withTimeoutOrNull WebSignInOutcome.Challenge
                }
            }

            WebSignInOutcome.Submitted
        }
        outcome ?: WebSignInOutcome.TimedOut
    }

    override suspend fun cookies(siteUrl: String, acceptCookie: (String) -> Boolean): Map<String, String> = withContext(Dispatchers.Main) {

        WebLoginScripts.acceptedCookies(CookieManager.getInstance().getCookie(siteUrl), acceptCookie)
    }

    override suspend fun clear() {
        withContext(NonCancellable + Dispatchers.Main) {
            destroyView()
            val cookies = CookieManager.getInstance()
            cookies.removeAllCookies(null)
            cookies.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    private fun destroyView() {
        webView?.let { view ->
            view.stopLoading()
            view.clearCache(true)
            view.clearHistory()
            view.destroy()
        }
        webView = null
    }

    private fun hasSessionCookie(): Boolean =
        WebLoginScripts.acceptedCookies(CookieManager.getInstance().getCookie("https://${WebLoginScripts.ALLOWED_HOST}")) { name ->
            pl.hejtownik.core.auth.HejtoWebLogin.isSessionCookieName(name) && name != "sesscookie"
        }.isNotEmpty()

    private suspend fun probe(view: WebView): String = evaluate(view, WebLoginScripts.PROBE)

    private suspend fun evaluate(view: WebView, script: String): String = suspendCancellableCoroutine { cont ->
        view.evaluateJavascript(script) { raw -> if (cont.isActive) cont.resume(raw?.trim('"').orEmpty()) }
    }

    private companion object {
        const val POLL_MS = 500L
        const val FORM_WAIT_MS = 15_000L
        const val CHALLENGE_GRACE_MS = 20_000L
        const val RESULT_WAIT_MS = 20_000L
        const val TIMEOUT_MS = 70_000L
    }
}
