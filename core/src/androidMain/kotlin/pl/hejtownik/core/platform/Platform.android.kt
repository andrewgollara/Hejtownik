package pl.hejtownik.core.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.applyRoute

actual fun platformName(): String = "Android"

actual fun createHttpClientEngine(route: RoutePolicy): HttpClientEngine = OkHttp.create {
    config {
        applyHejtoOkHttpPolicy()
        applyRoute(route)
    }
}

internal fun OkHttpClient.Builder.applyHejtoOkHttpPolicy(): OkHttpClient.Builder = apply {
    cookieJar(CookieJar.NO_COOKIES)
    cache(null)
    followRedirects(false)
    followSslRedirects(false)
}
