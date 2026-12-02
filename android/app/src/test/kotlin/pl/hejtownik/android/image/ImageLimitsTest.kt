package pl.hejtownik.android.image

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ImageLimitsTest {

    @Test
    fun aResponseThatSaysItIsTooBigIsRefused() = runTest {
        val client = createImageHttpClient(
            MockEngine { respond("x", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, (IMAGE_MAX_BYTES + 1).toString())) },
            userAgent = "t",
        )
        assertFailsWith<ImageTooLargeException> { client.prepareGet("https://i.ytimg.com/a.jpg").execute { it.status } }
        client.close()
    }

    @Test
    fun aResponseOfTheLimitOrLessIsServed() = runTest {
        val client = createImageHttpClient(
            MockEngine { respond("x", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, IMAGE_MAX_BYTES.toString())) },
            userAgent = "t",
        )
        assertEquals(HttpStatusCode.OK, client.prepareGet("https://i.ytimg.com/a.jpg").execute { it.status })
        client.close()
    }

    @Test
    fun aResponseWithoutALengthIsServedHere() = runTest {

        val client = createImageHttpClient(MockEngine { respondOk("bytes") }, userAgent = "t")
        assertEquals(HttpStatusCode.OK, client.get("https://i.ytimg.com/a.jpg").status)
        client.close()
    }

    @Test
    fun aCallThatNeverFinishesIsGivenUpOn() = runTest {
        val client = createImageHttpClient(
            MockEngine {
                delay(60_000)
                respondOk("late")
            },
            userAgent = "t",
            callTimeoutMs = 100,
        )
        assertFailsWith<HttpRequestTimeoutException> { client.get("https://i.ytimg.com/slow.jpg") }
        client.close()
    }

    @Test
    fun aBodyThatGrowsPastTheLimitIsCutOff() {
        val source = LimitedSource(Buffer().write(ByteArray(100)), limit = 64)
        val sink = Buffer()
        assertFailsWith<ImageTooLargeException> {
            while (source.read(sink, 16) != -1L) {  }
        }
        assertTrue(sink.size <= 64 + 16, "at most one read past the limit was taken: ${sink.size}")
    }

    @Test
    fun aBodyWithinTheLimitIsReadWhole() {
        val source = LimitedSource(Buffer().write(ByteArray(64)), limit = 64)
        val sink = Buffer()
        while (source.read(sink, 16) != -1L) {  }
        assertEquals(64, sink.size)
    }

    @Test
    fun aRedirectToAnAddressThatIsNotAPublicHttpsPictureIsRefusedBeforeItIsSent() = runTest {
        val sent = mutableListOf<String>()
        for (target in listOf("https://192.168.0.1/a.jpg", "https://router.lan/a.jpg", "https://evil.example.com:8443/a.jpg", "https://user@evil.example.com/a.jpg")) {
            sent.clear()
            val client = createImageHttpClient(
                MockEngine { request ->
                    sent += request.url.toString()
                    if (request.url.host == "cdn.hejto.pl" && request.url.encodedPath == "/redirect") {
                        respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, target))
                    } else {
                        respond("x", HttpStatusCode.OK)
                    }
                },
                userAgent = "t",
            )
            assertFailsWith<ImageHopRefusedException>(target) { client.prepareGet("https://cdn.hejto.pl/redirect").execute { it.status } }
            assertEquals(listOf("https://cdn.hejto.pl/redirect"), sent, "nothing was sent to $target")
            client.close()
        }
    }

    @Test
    fun aRedirectFromHttpsToPlainHttpIsNotFollowed() = runTest {
        val sent = mutableListOf<String>()
        val client = createImageHttpClient(
            MockEngine { request ->
                sent += request.url.toString()
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "http://cdn.hejto.pl/a.jpg"))
            },
            userAgent = "t",
        )
        assertFailsWith<ImageHopRefusedException> { client.prepareGet("https://cdn.hejto.pl/r").execute { it.status } }
        assertEquals(1, sent.size, "the plain http address was never requested")
        client.close()
    }

    @Test
    fun aRedirectWithinPublicHttpsPicturesIsFollowed() = runTest {
        val client = createImageHttpClient(
            MockEngine { request ->
                if (request.url.host == "cdn.hejto.pl") respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://i.ytimg.com/a.jpg")) else respond("x", HttpStatusCode.OK)
            },
            userAgent = "t",
        )
        assertEquals(HttpStatusCode.OK, client.prepareGet("https://cdn.hejto.pl/r").execute { it.status })
        client.close()
    }

    @Test
    fun theFirstAddressIsCheckedToo() = runTest {
        val client = createImageHttpClient(MockEngine { respondOk("x") }, userAgent = "t")
        assertFailsWith<ImageHopRefusedException> { client.prepareGet("http://i.ytimg.com/a.jpg").execute { it.status } }
        client.close()
    }
}
