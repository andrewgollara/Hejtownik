package pl.hejtownik.core.platform

import io.ktor.client.engine.HttpClientEngine
import pl.hejtownik.core.HejtownikCore
import pl.hejtownik.core.route.RoutePolicy

expect fun platformName(): String

expect fun createHttpClientEngine(route: RoutePolicy = RoutePolicy.Off): HttpClientEngine

fun defaultUserAgent(): String = "Hejtownik/${HejtownikCore.VERSION} (${platformName()})"
