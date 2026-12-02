package pl.hejtownik.core.platform

import io.ktor.client.engine.HttpClientEngine
import pl.hejtownik.core.HejtownikCore

expect fun platformName(): String

expect fun createHttpClientEngine(): HttpClientEngine

fun defaultUserAgent(): String = "Hejtownik/${HejtownikCore.VERSION} (${platformName()})"
