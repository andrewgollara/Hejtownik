package pl.hejtownik.core.api

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header

object PrivacySignals {
    const val GPC_HEADER = "Sec-GPC"
    const val DNT_HEADER = "DNT"
    const val ON = "1"

    val headers: Map<String, String> = linkedMapOf(GPC_HEADER to ON, DNT_HEADER to ON)
}

fun HttpRequestBuilder.privacySignals() {
    for ((name, value) in PrivacySignals.headers) header(name, value)
}
