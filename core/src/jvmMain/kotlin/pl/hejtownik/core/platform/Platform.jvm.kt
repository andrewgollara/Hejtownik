package pl.hejtownik.core.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import pl.hejtownik.core.route.RoutePolicy

actual fun platformName(): String = "JVM"

@Suppress("UNUSED_PARAMETER")
actual fun createHttpClientEngine(route: RoutePolicy): HttpClientEngine = OkHttp.create {
    config { applyHejtoOkHttpPolicy() }
}

internal fun OkHttpClient.Builder.applyHejtoOkHttpPolicy(): OkHttpClient.Builder = apply {
    cookieJar(CookieJar.NO_COOKIES)
    cache(null)
    followRedirects(false)
    followSslRedirects(false)
}
