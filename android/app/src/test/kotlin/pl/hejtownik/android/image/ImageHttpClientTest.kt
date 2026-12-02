package pl.hejtownik.android.image

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.request.get
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ImageHttpClientTest {

    @Test
    fun followsRedirectsAndCarriesNeitherCookiesNorAuthorization() = runTest {
        val seen = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            seen += request
            if (request.url.encodedPath == "/start") {
                respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(
                        HttpHeaders.Location to listOf("https://cdn.hejto.pl/final.jpg"),
                        HttpHeaders.SetCookie to listOf("sid=fake; Path=/"),
                    ),
                )
            } else {
                respondOk("image-bytes")
            }
        }
        val client = createImageHttpClient(engine, userAgent = "Hejtownik/test (JVM)")

        val response = client.get("https://cdn.hejto.pl/start")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(listOf("/start", "/final.jpg"), seen.map { it.url.encodedPath }, "the redirect was followed")
        for (request in seen) {
            assertNull(request.headers[HttpHeaders.Authorization], "no Authorization for ${request.url}")
            assertNull(request.headers[HttpHeaders.Cookie], "no Cookie for ${request.url}")
        }
        client.close()
    }

    @Test
    fun identifiesItselfWithTheHonestUserAgent() = runTest {
        var userAgent: String? = null
        val client = createImageHttpClient(
            MockEngine { request ->
                userAgent = request.headers[HttpHeaders.UserAgent]
                respondOk("image-bytes")
            },
            userAgent = "Hejtownik/test (JVM)",
        )

        client.get("https://cdn.hejto.pl/a.jpg")

        assertEquals("Hejtownik/test (JVM)", userAgent)
        client.close()
    }
}
