package pl.hejtownik.android.mediasave

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.image.createMediaSaveClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val START = "https://cdn.hejto.pl/uploads/a.jpg"

class MediaSaveClientTest {

    private fun fetcher(engine: MockEngine, max: Long = 1000) = KtorMediaFetcher { createMediaSaveClient(max, engine, userAgent = "t") }

    private suspend fun KtorMediaFetcher.problem(url: String): MediaFetchProblem =
        try {
            open(url) { }
            error("expected a failure")
        } catch (e: MediaFetchException) {
            e.problem
        }

    @Test
    fun aRedirectInsideHejtoIsFollowed() = runTest {
        val seen = mutableListOf<String>()
        val engine = MockEngine { request ->
            seen += request.url.toString()
            if (request.url.host == "cdn.hejto.pl" && request.url.encodedPath == "/uploads/a.jpg") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://img.hejto.pl/b.jpg"))
            } else {
                respond("pic", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/jpeg"))
            }
        }
        var type: String? = null
        fetcher(engine).open(START) { type = it.contentType }
        assertEquals("image/jpeg", type)
        assertEquals(2, seen.size)
    }

    @Test
    fun aRedirectOffHejtoIsRefusedAndNeverSent() = runTest {
        for (target in listOf("https://evil.example/x.jpg", "http://cdn.hejto.pl/x.jpg", "https://hejto.pl.evil.example/x.jpg", "https://192.168.0.1/x.jpg")) {
            val seen = mutableListOf<String>()
            val engine = MockEngine { request ->
                seen += request.url.toString()
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, target))
            }
            assertEquals(MediaFetchProblem.Refused, fetcher(engine).problem(START), target)
            assertEquals(1, seen.size, "only the first, allowed address was requested: $target")
        }
    }

    @Test
    fun noCookieOrAuthorizationTravels() = runTest {
        var headers: io.ktor.http.Headers? = null
        val engine = MockEngine { request ->
            headers = request.headers
            respondOk("x")
        }
        fetcher(engine).open(START) { }
        assertNull(headers!![HttpHeaders.Authorization])
        assertNull(headers!![HttpHeaders.Cookie])
    }

    @Test
    fun aMissingFileAndAServerErrorAreNamed() = runTest {
        assertEquals(MediaFetchProblem.NotFound, fetcher(MockEngine { respond("", HttpStatusCode.NotFound) }).problem(START))
        assertEquals(MediaFetchProblem.Network, fetcher(MockEngine { respond("", HttpStatusCode.InternalServerError) }).problem(START))
    }

    @Test
    fun aDeclaredSizeOverTheClientCapIsRefusedAtTheHeaders() = runTest {
        val engine = MockEngine { respond("x", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "1001")) }
        assertEquals(MediaFetchProblem.TooLarge, fetcher(engine, max = 1000).problem(START))
    }

    @Test
    fun theBodyIsReadInPiecesAndEndsWithMinusOne() = runTest {
        val engine = MockEngine { respond("hello", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png")) }
        var text = ""
        fetcher(engine).open(START) { body ->
            val buffer = ByteArray(2)
            while (true) {
                val n = body.read(buffer)
                if (n < 0) break
                text += String(buffer, 0, n)
            }
        }
        assertEquals("hello", text)
        assertTrue(true)
    }

    @Test
    fun aFailureInsideTheBlockIsNotRenamedAsANetworkProblem() = runTest {
        val engine = MockEngine { respondOk("x") }
        val thrown = try {
            fetcher(engine).open(START) { throw MediaGalleryException("disk") }
            null
        } catch (e: MediaGalleryException) {
            e
        }
        assertEquals("disk", thrown?.message)
    }
}
