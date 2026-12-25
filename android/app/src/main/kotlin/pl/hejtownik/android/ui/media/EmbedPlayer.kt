package pl.hejtownik.android.ui.media

import android.annotation.SuppressLint
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import pl.hejtownik.android.R
import pl.hejtownik.android.route.WebViewAccess
import pl.hejtownik.android.route.WebViewRefusal
import pl.hejtownik.android.route.watch
import pl.hejtownik.android.ui.route.LocalWebViewAccess
import pl.hejtownik.android.ui.route.LocalWebViewGate
import pl.hejtownik.android.media.EmbedNavigation
import pl.hejtownik.android.media.LiveEmbeds
import pl.hejtownik.android.media.cancelsLoad
import pl.hejtownik.android.media.embedNavigationFor
import pl.hejtownik.android.media.embedRequestHeaders
import pl.hejtownik.core.link.EmbedProvider
import pl.hejtownik.core.link.EmbedSpec
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.MinTouchTarget

internal const val EMBED_LOAD_TIMEOUT_MS = 25_000L

private val TallEmbedMaxWidth = 320.dp

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbedPlayer(
    spec: EmbedSpec,
    linkUrl: String,
    onOpenExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {

    val access = LocalWebViewAccess.current
    val allowed = access as? WebViewAccess.Allowed
    val gate = LocalWebViewGate.current

    val lifecycleScope = LocalLifecycleOwner.current.lifecycleScope
    val epoch = allowed?.epoch
    val watchers = remember(spec, epoch) { arrayOfNulls<Job>(1) }
    var failed by remember(spec, epoch) { mutableStateOf(false) }

    var loaded by remember(spec, epoch) { mutableStateOf(false) }
    LaunchedEffect(spec, failed, epoch) {
        if (allowed != null && !failed && !loaded) {
            delay(EMBED_LOAD_TIMEOUT_MS)
            if (!loaded) failed = true
        }
    }
    val openExternal by rememberUpdatedState(onOpenExternal)
    val label = stringResource(spec.provider.labelRes())
    val shape = MaterialTheme.shapes.medium

    if (allowed == null) {
        EmbedHeld(access = access, onOpenExternal = { openExternal(linkUrl) }, modifier = modifier)
        return
    }
    if (failed) {
        EmbedUnavailable(onRetry = { loaded = false; failed = false }, onOpenExternal = { openExternal(linkUrl) }, modifier = modifier)
        return
    }
    key(allowed.epoch) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .then(if (spec.provider.aspectRatio < 1f) Modifier.widthIn(max = TallEmbedMaxWidth) else Modifier)
                    .fillMaxWidth()
                    .aspectRatio(spec.provider.aspectRatio)
                    .align(Alignment.CenterHorizontally)
                    .clip(shape)
                    .background(Color.Black)
                    .semantics { contentDescription = label },
            ) {
                AndroidView(
                    factory = { context ->


                        var half: WebView? = null
                        var counted = false
                        try {
                            WebView(context).apply {
                                half = this


                                check(gate.permits(allowed))
                                watchers[0] = gate.watch(allowed, lifecycleScope) { discard() }

                                if (liveEmbeds.opened()) wipeWebState()
                                counted = true
                                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                setBackgroundColor(android.graphics.Color.BLACK)
                                lock()
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                                webViewClient = EmbedClient(
                                    spec = spec,
                                    onOpenExternal = { url -> openExternal(url) },
                                    onFailed = { failed = true },
                                    onLoaded = { loaded = true },
                                )
                                webChromeClient = EmbedChromeClient()
                                loadUrl(spec.embedUrl, embedRequestHeaders(spec.provider))
                            }
                        } catch (e: RuntimeException) {


                            if (counted) liveEmbeds.closed()
                            half?.let { view ->
                                runCatching {
                                    view.stopLoading()
                                    view.destroy()
                                }
                            }
                            View(context).also { placeholder -> placeholder.post { failed = true } }
                        }
                    },
                    onRelease = { view ->
                        watchers[0]?.cancel()
                        (view as? WebView)?.discard()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            TextButton(
                onClick = { openExternal(linkUrl) },
                modifier = Modifier.heightIn(min = MinTouchTarget).align(Alignment.End),
            ) {
                Icon(imageVector = HejtoIcons.OpenInNew, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                Text(stringResource(R.string.media_open_external), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun EmbedUnavailable(onRetry: () -> Unit, onOpenExternal: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.media_embed_error),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.media_retry))
            }
            TextButton(onClick = onOpenExternal, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.media_open_external))
            }
        }
    }
}

@Composable
private fun EmbedHeld(access: WebViewAccess, onOpenExternal: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(heldTextRes(access)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = onOpenExternal, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.media_open_external))
        }
    }
}

internal fun heldTextRes(access: WebViewAccess): Int = when (access) {
    WebViewAccess.Pending -> R.string.media_embed_tor_pending
    is WebViewAccess.Allowed -> R.string.media_embed_tor_pending
    is WebViewAccess.Refused -> when (access.why) {
        WebViewRefusal.RouteNotReady, WebViewRefusal.Unsupported, WebViewRefusal.TorWebViewsHeld -> R.string.media_embed_tor_held
        WebViewRefusal.WireGuardNotVerified -> R.string.media_embed_routed
        WebViewRefusal.ProxyWebViewsHeld -> R.string.media_embed_proxy_held
        WebViewRefusal.NotConfirmed -> R.string.media_embed_tor_unconfirmed
    }
}

internal fun EmbedProvider.labelRes(): Int = when (this) {
    EmbedProvider.YouTube -> R.string.media_embed_label_youtube
    EmbedProvider.Streamable -> R.string.media_embed_label_streamable
    EmbedProvider.TikTok -> R.string.media_embed_label_tiktok
    EmbedProvider.Vimeo -> R.string.media_embed_label_vimeo
}

internal fun EmbedProvider.nameRes(): Int = when (this) {
    EmbedProvider.YouTube -> R.string.media_embed_name_youtube
    EmbedProvider.Streamable -> R.string.media_embed_name_streamable
    EmbedProvider.TikTok -> R.string.media_embed_name_tiktok
    EmbedProvider.Vimeo -> R.string.media_embed_name_vimeo
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.lock() {
    with(settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = true
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        mediaPlaybackRequiresUserGesture = true
        setGeolocationEnabled(false)
        @Suppress("DEPRECATION")
        saveFormData = false
        cacheMode = WebSettings.LOAD_DEFAULT
    }
    isHorizontalScrollBarEnabled = false
    isVerticalScrollBarEnabled = false
}

private val liveEmbeds = LiveEmbeds()

private fun wipeWebState() {
    val cookies = CookieManager.getInstance()
    cookies.removeAllCookies { cookies.flush() }
    WebStorage.getInstance().deleteAllData()
}

private val DiscardedTag = Any()

private fun WebView.discard() {

    if (tag === DiscardedTag) return
    tag = DiscardedTag
    stopLoading()
    (parent as? ViewGroup)?.removeView(this)
    removeAllViews()
    clearHistory()

    if (liveEmbeds.closed()) {
        clearCache(true)
        wipeWebState()
    }
    destroy()
}

private class EmbedClient(
    private val spec: EmbedSpec,
    private val onOpenExternal: (String) -> Unit,
    private val onFailed: () -> Unit,
    private val onLoaded: () -> Unit,
) : WebViewClient() {

    override fun onPageFinished(view: WebView, url: String?) {
        onLoaded()
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val navigation = embedNavigationFor(
            spec = spec,
            url = request.url.toString(),
            hasGesture = request.hasGesture(),
            isMainFrame = request.isForMainFrame,
            isRedirect = request.isRedirect,
        )
        if (navigation is EmbedNavigation.OpenExternally) onOpenExternal(navigation.url)
        return navigation.cancelsLoad()
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        onFailed()
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onFailed()
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
        if (request.isForMainFrame && errorResponse.statusCode >= HTTP_ERROR_FROM) onFailed()
    }

    override fun onSafeBrowsingHit(view: WebView, request: WebResourceRequest, threatType: Int, callback: SafeBrowsingResponse) {
        callback.backToSafety(true)
        onFailed()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {

        onFailed()
        return true
    }

    private companion object {
        const val HTTP_ERROR_FROM = 400
    }
}

private class EmbedChromeClient : WebChromeClient() {
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean = false

    override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
        result.cancel()
        return true
    }

    override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
        result.cancel()
        return true
    }

    override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
        result.cancel()
        return true
    }

    override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean {
        result.cancel()
        return true
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        callback.invoke(origin, false, false)
    }
}
