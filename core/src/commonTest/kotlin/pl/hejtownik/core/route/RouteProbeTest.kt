package pl.hejtownik.core.route

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.createHejtoHttpClient
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteProbeTest {

    private fun probe(routed: MockEngine, direct: MockEngine = MockEngine { respond("", HttpStatusCode.OK) }) =
        RouteProbe(routed = createHejtoHttpClient(routed), direct = { createHejtoHttpClient(direct) }, userAgent = "Hejtownik/test")

    @Test
    fun anHtmlRefusalIsReportedWithStatusTypeAndEdgeHeaderNamesOnly() = runTest {
        val engine = MockEngine {
            respond(
                "<html>Attention Required</html>",
                HttpStatusCode.Forbidden,
                headersOf(
                    HttpHeaders.ContentType to listOf("text/html; charset=UTF-8"),
                    "CF-Ray" to listOf("8a1b2c3d4e5f-WAW"),
                    "cf-mitigated" to listOf("challenge"),
                    HttpHeaders.SetCookie to listOf("__cf_bm=secret-cookie-value"),
                    "X-Other" to listOf("1"),
                ),
            )
        }
        val outcome = probe(engine).viaRoute()
        val answer = assertIs<ProbeOutcome.Answered>(outcome).answer
        assertEquals(403, answer.status)
        assertEquals("text/html", answer.contentType)
        assertTrue(answer.html)
        assertEquals(listOf("cf-mitigated", "cf-ray"), answer.edgeHeaders)
        assertFalse("secret-cookie-value" in answer.toString())
        assertFalse("8a1b2c3d4e5f" in answer.toString())
    }

    @Test
    fun aJsonAnswerIsNotHtmlAndHasNoEdgeHeaders() = runTest {
        val engine = MockEngine { respond("""{"_embedded":{}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
        val answer = assertIs<ProbeOutcome.Answered>(probe(engine).viaRoute()).answer
        assertEquals(200, answer.status)
        assertEquals("application/json", answer.contentType)
        assertFalse(answer.html)
        assertEquals(emptyList(), answer.edgeHeaders)
    }

    @Test
    fun aMediaTypeWithOtherCharactersIsShownAsUnknown() = runTest {
        for (odd in listOf("text/html<script>", "text/ht ml", "t\u0105/x", "a".repeat(80))) {
            val engine = MockEngine { respond("", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, odd)) }
            val answer = assertIs<ProbeOutcome.Answered>(probe(engine).viaRoute()).answer
            assertEquals(RouteProbe.UNKNOWN_TYPE, answer.contentType, odd)
            assertFalse(answer.html)
        }
    }

    @Test
    fun noContentTypeIsReportedAsNone() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.Forbidden) }
        val answer = assertIs<ProbeOutcome.Answered>(probe(engine).viaRoute()).answer
        assertNull(answer.contentType)
        assertFalse(answer.html)
    }

    @Test
    fun theRequestIsAnUnauthenticatedGetOfOnePublicListWithNoCookiesOrTokens() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.OK) }
        probe(engine).viaRoute()
        val request = engine.requestHistory.single()
        assertEquals("GET", request.method.value)
        assertEquals("api.hejto.pl", request.url.host)
        assertEquals("/posts", request.url.encodedPath)
        assertNull(request.headers[HttpHeaders.Authorization])
        assertNull(request.headers[HttpHeaders.Cookie])
        assertEquals("Hejtownik/test", request.headers[HttpHeaders.UserAgent])
    }

    @Test
    fun aTransportFailureIsUnreachedAndCarriesNoMessage() = runTest {
        val engine = MockEngine { throw IOException("connect to 10.1.2.3:9050 failed") }
        val outcome = probe(engine).viaRoute()
        assertEquals(ProbeOutcome.Unreached, outcome)
        assertFalse("10.1.2.3" in outcome.toString())
    }

    @Test
    fun aClosedGateIsReportedAsHeldBack() = runTest {
        val engine = MockEngine { throw RouteBlockedException(RouteState.Blocked(RouteBlock.Switching)) }
        assertEquals(ProbeOutcome.HeldBack, probe(engine).viaRoute())
    }

    @Test
    fun theDirectComparisonUsesTheDirectClientOnlyAndClosesIt() = runTest {
        val routed = MockEngine { respond("", HttpStatusCode.Forbidden) }
        val direct = MockEngine { respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
        val probe = probe(routed, direct)
        val answer = assertIs<ProbeOutcome.Answered>(probe.withoutRoute()).answer
        assertEquals(200, answer.status)
        assertTrue(routed.requestHistory.isEmpty())
        assertEquals(1, direct.requestHistory.size)
    }

    @Test
    fun viaRouteNeverTouchesTheDirectClient() = runTest {
        val direct = MockEngine { respond("", HttpStatusCode.OK) }
        probe(MockEngine { respond("", HttpStatusCode.Forbidden) }, direct).viaRoute()
        assertTrue(direct.requestHistory.isEmpty())
    }
}
