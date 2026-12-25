package pl.hejtownik.android.login

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.android.route.WebViewAccess
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.android.route.awaitDecision
import pl.hejtownik.android.route.watch
import pl.hejtownik.core.api.PrivacySignals
import pl.hejtownik.core.auth.WebLoginDriver
import pl.hejtownik.core.auth.WebSignInOutcome
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

class AndroidWebLoginDriver(
    private val contextProvider: () -> Context,
    private val gate: WebViewGate,
) : WebLoginDriver {

    private val appContext: Context get() = contextProvider().applicationContext
    private var webView: WebView? = null

    private var viewAllowed: WebViewAccess.Allowed? = null
    private var viewWatcher: Job? = null
    private val watcherScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @SuppressLint("SetJavaScriptEnabled")
    override suspend fun signIn(loginUrl: String, username: String, password: String): WebSignInOutcome = withContext(Dispatchers.Main) {
        if (!WebLoginScripts.isAllowedNavigation(loginUrl)) return@withContext WebSignInOutcome.FormNotFound


        val allowed = withTimeoutOrNull(GATE_WAIT_MS) { gate.awaitDecision() } as? WebViewAccess.Allowed ?: return@withContext WebSignInOutcome.FormNotFound
        destroyView()

        if (!gate.permits(allowed)) return@withContext WebSignInOutcome.FormNotFound
        val view = WebView(appContext)
        webView = view
        viewAllowed = allowed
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

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (LoginRequestPolicy.isAllowed(request.url.toString())) null else blockedResponse()

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!WebLoginScripts.isAllowedNavigation(url)) view.stopLoading()
            }
        }

        serviceWorkers()?.setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? =
                if (LoginRequestPolicy.isAllowed(request.url.toString())) null else blockedResponse()
        })
        val outcome = withTimeoutOrNull(TIMEOUT_MS) {
            coroutineScope {
                var revoked = false
                val steps = async(start = CoroutineStart.LAZY) { runSteps(view, allowed, loginUrl, username, password) }



                viewWatcher = gate.watch(allowed, watcherScope) {
                    revoked = true
                    destroyView()
                    steps.cancel()
                }
                try {
                    steps.start()
                    steps.await()
                } catch (e: CancellationException) {
                    if (revoked) WebSignInOutcome.FormNotFound else throw e
                }
            }
        }
        outcome ?: WebSignInOutcome.TimedOut
    }

    private suspend fun runSteps(view: WebView, allowed: WebViewAccess.Allowed, loginUrl: String, username: String, password: String): WebSignInOutcome {
        if (!gate.permits(allowed)) return stopForTheRoute()
        view.loadUrl(loginUrl, PrivacySignals.headers)

        var seen = "none"
        var waited = 0L
        while (seen != "form") {
            if (!gate.permits(allowed)) return stopForTheRoute()
            seen = probe(view)
            if (seen == "form") break
            if (seen == "challenge" && waited >= CHALLENGE_GRACE_MS) return WebSignInOutcome.Challenge
            if (seen == "none" && waited >= FORM_WAIT_MS) return WebSignInOutcome.FormNotFound
            delay(POLL_MS)
            waited += POLL_MS
        }

        if (!gate.permits(allowed)) return stopForTheRoute()
        if (evaluate(view, WebLoginScripts.fillAndSubmit(username, password)) != "submitted") return WebSignInOutcome.FormNotFound

        var after = 0L
        while (after < RESULT_WAIT_MS) {
            if (!gate.permits(allowed)) return stopForTheRoute()
            delay(POLL_MS)
            after += POLL_MS

            if (!gate.permits(allowed)) return stopForTheRoute()
            if (hasSessionCookie()) return WebSignInOutcome.Submitted
            when (probe(view)) {
                "rejected" -> return WebSignInOutcome.CredentialsRejected
                "challenge" -> if (after >= CHALLENGE_GRACE_MS) return WebSignInOutcome.Challenge
            }
        }

        return WebSignInOutcome.Submitted
    }

    override suspend fun cookies(siteUrl: String, acceptCookie: (String) -> Boolean): Map<String, String> = withContext(Dispatchers.Main) {

        val allowed = viewAllowed
        if (webView == null || allowed == null) return@withContext emptyMap()
        if (!gate.permits(allowed)) {
            destroyView()
            return@withContext emptyMap()
        }

        WebLoginScripts.acceptedCookies(CookieManager.getInstance().getCookie(siteUrl), acceptCookie)
    }

    override suspend fun clear() {
        withContext(NonCancellable + Dispatchers.Main) {
            destroyView()

            serviceWorkers()?.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? = null
            })
            val cookies = CookieManager.getInstance()
            cookies.removeAllCookies(null)
            cookies.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    private fun stopForTheRoute(): WebSignInOutcome {
        destroyView()
        return WebSignInOutcome.FormNotFound
    }

    private fun serviceWorkers(): ServiceWorkerController? = try {
        ServiceWorkerController.getInstance()
    } catch (_: UnsupportedOperationException) {
        null
    }

    private fun destroyView() {
        viewWatcher?.cancel()
        viewWatcher = null
        viewAllowed = null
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

    private fun blockedResponse() = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private companion object {
        const val POLL_MS = 500L
        const val GATE_WAIT_MS = 15_000L
        const val FORM_WAIT_MS = 15_000L
        const val CHALLENGE_GRACE_MS = 20_000L
        const val RESULT_WAIT_MS = 20_000L
        const val TIMEOUT_MS = 70_000L
    }
}
