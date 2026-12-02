@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.testing.TestClock
import kotlin.time.ExperimentalTime

internal const val TEST_UA = "Hejtownik/0.1.0 (test)"

internal val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

internal class ApiHarness(val api: HejtoApi, val engine: MockEngine, val clock: TestClock, val client: HttpClient) {
    val requests get() = engine.requestHistory
}

internal fun apiOver(
    tokenSource: TokenSource = NoTokenSource,
    clock: TestClock = TestClock(),
    logger: CoreLogger = CoreLogger.None,
    baseUrl: String = "https://api.hejto.pl",
    handler: MockRequestHandler,
): ApiHarness {
    val engine = MockEngine(handler)
    val client = createHejtoHttpClient(engine)
    val api = HejtoApi(
        client = client,
        tokenSource = tokenSource,
        userAgent = TEST_UA,
        baseUrl = baseUrl,
        clock = clock,
        logger = logger,
    )
    return ApiHarness(api, engine, clock, client)
}
