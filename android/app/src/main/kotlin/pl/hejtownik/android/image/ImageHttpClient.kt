package pl.hejtownik.android.image

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.takeFrom
import io.ktor.client.statement.discardRemaining
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import io.ktor.http.contentLength
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.link.isPublicHttpsImage
import pl.hejtownik.core.platform.defaultUserAgent
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.applyRoute
import java.io.IOException

internal const val IMAGE_MAX_BYTES: Long = 5L * 1024 * 1024

internal const val IMAGE_CALL_TIMEOUT_MS: Long = 20_000L

private const val IMAGE_CONNECT_TIMEOUT_MS = 10_000L

class ImageTooLargeException(message: String) : IOException(message)

private fun imageSizeLimit(maxBytes: Long) = createClientPlugin("ImageSizeLimit") {
    onResponse { response ->
        val declared = response.contentLength()
        if (declared != null && declared > maxBytes) {
            throw ImageTooLargeException("the image says it is $declared bytes, the limit is $maxBytes")
        }
    }
}

class ImageHopRefusedException(message: String) : IOException(message)

private const val IMAGE_MAX_REDIRECTS = 5

private val RedirectStatuses = setOf(301, 302, 303, 307, 308)

private fun imageRedirects(hopAllowed: (String) -> Boolean) = createClientPlugin("ImageRedirects") {
    client.plugin(HttpSend).intercept { first ->
        var request = first
        for (hop in 0..IMAGE_MAX_REDIRECTS) {
            val url = request.url.buildString()
            if (!isPublicHttpsImage(url) || !hopAllowed(url)) throw ImageHopRefusedException("an image request to ${request.url.host} is not allowed")
            val call = execute(request)
            val location = call.response.headers[HttpHeaders.Location]
            if (call.response.status.value !in RedirectStatuses || location == null) return@intercept call

            call.response.discardRemaining()
            val next = HttpRequestBuilder().takeFrom(request)
            next.url.takeFrom(URLBuilder(request.url.build()).takeFrom(location).buildString())
            request = next
        }
        throw ImageHopRefusedException("too many redirects")
    }
}

fun createImageHttpClient(
    engine: HttpClientEngine,
    userAgent: String = defaultUserAgent(),
    callTimeoutMs: Long = IMAGE_CALL_TIMEOUT_MS,
): HttpClient = buildImageClient(engine, userAgent, callTimeoutMs, IMAGE_MAX_BYTES) { true }

fun createMediaSaveClient(
    maxBytes: Long,
    engine: HttpClientEngine,
    userAgent: String = defaultUserAgent(),
    callTimeoutMs: Long = MEDIA_SAVE_CALL_TIMEOUT_MS,
): HttpClient = buildImageClient(engine, userAgent, callTimeoutMs, maxBytes, ::isHejtoHttpsUrl)

fun routedImageEngine(route: RoutePolicy, maxBytes: Long): HttpClientEngine = OkHttp.create {
    addNetworkInterceptor(ImageBodyLimitInterceptor(maxBytes))
    config { applyRoute(route) }
}

internal const val MEDIA_SAVE_CALL_TIMEOUT_MS: Long = 10L * 60 * 1000

private fun buildImageClient(
    engine: HttpClientEngine,
    userAgent: String,
    callTimeoutMs: Long,
    maxBytes: Long,
    hopAllowed: (String) -> Boolean,
): HttpClient = HttpClient(engine) {

    followRedirects = false
    install(UserAgent) { agent = userAgent }
    install(HttpTimeout) {
        requestTimeoutMillis = callTimeoutMs
        connectTimeoutMillis = IMAGE_CONNECT_TIMEOUT_MS.coerceAtMost(callTimeoutMs)
        socketTimeoutMillis = callTimeoutMs
    }
    install(imageSizeLimit(maxBytes))
    install(imageRedirects(hopAllowed))
}

internal class LimitedSource(delegate: Source, private val limit: Long) : ForwardingSource(delegate) {
    private var total = 0L

    override fun read(sink: Buffer, byteCount: Long): Long {
        val read = super.read(sink, byteCount)
        if (read > 0) {
            total += read
            if (total > limit) throw ImageTooLargeException("the image is longer than $limit bytes")
        }
        return read
    }
}

internal class ImageBodyLimitInterceptor(private val limit: Long) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response
        return response.newBuilder().body(LimitedBody(body, limit)).build()
    }
}

private class LimitedBody(private val delegate: ResponseBody, limit: Long) : ResponseBody() {
    private val limited: BufferedSource = LimitedSource(delegate.source(), limit).buffer()

    override fun contentType(): MediaType? = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun source(): BufferedSource = limited

    override fun close() = delegate.close()
}
