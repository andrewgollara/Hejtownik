package pl.hejtownik.core.route

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import pl.hejtownik.core.api.createHejtoHttpClient
import pl.hejtownik.core.api.privacySignals
import pl.hejtownik.core.platform.createHttpClientEngine

data class ProbeAnswer(val status: Int, val contentType: String?, val html: Boolean, val edgeHeaders: List<String>)

sealed interface ProbeOutcome {
    data class Answered(val answer: ProbeAnswer) : ProbeOutcome

    data object Unreached : ProbeOutcome

    data object HeldBack : ProbeOutcome
}

class RouteProbe(
    private val routed: HttpClient,
    private val direct: () -> HttpClient,
    private val userAgent: String,
    private val url: String = PROBE_URL,
) {
    suspend fun viaRoute(): ProbeOutcome = ask(routed)

    suspend fun withoutRoute(): ProbeOutcome {
        val client = direct()
        return try {
            ask(client)
        } finally {
            client.close()
        }
    }

    private suspend fun ask(client: HttpClient): ProbeOutcome = try {
        client.prepareGet {
            url(this@RouteProbe.url)
            header(HttpHeaders.UserAgent, userAgent)
            header(HttpHeaders.Accept, "application/json")
            header(HttpHeaders.AcceptLanguage, "pl-PL")
            privacySignals()
        }.execute { response -> ProbeOutcome.Answered(answerOf(response)) }
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
        ProbeOutcome.Unreached
    } catch (_: RouteBlockedException) {
        ProbeOutcome.HeldBack
    } catch (_: Exception) {
        ProbeOutcome.Unreached
    }

    private fun answerOf(response: HttpResponse): ProbeAnswer {
        val type = response.headers[HttpHeaders.ContentType]?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?.let { if (it.length <= MAX_TYPE && TYPE_CHARS.matches(it)) it else UNKNOWN_TYPE }
        val edge = EDGE_HEADERS.filter { name -> response.headers.contains(name) }.sorted()
        return ProbeAnswer(response.status.value, type, type == "text/html" || type == "application/xhtml+xml", edge)
    }

    companion object {
        fun directClient(): HttpClient = createHejtoHttpClient(createHttpClientEngine(RoutePolicy.Off))

        const val PROBE_URL = "https://api.hejto.pl/posts?limit=1"
        private const val MAX_TYPE = 60

        const val UNKNOWN_TYPE = "nieznany"
        private val TYPE_CHARS = Regex("[a-z0-9.+/-]+")

        val EDGE_HEADERS: List<String> = listOf(
            "cf-ray", "cf-mitigated", "cf-chl-bypass", "x-sucuri-id", "x-datadome", "x-datadome-response", "x-iinfo", "x-akamai-request-id", "x-amz-cf-id",
        )
    }
}
