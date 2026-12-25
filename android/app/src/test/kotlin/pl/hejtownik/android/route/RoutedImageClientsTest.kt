package pl.hejtownik.android.route

import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import pl.hejtownik.android.image.IMAGE_MAX_BYTES
import pl.hejtownik.android.image.createImageHttpClient
import pl.hejtownik.android.image.createMediaSaveClient
import pl.hejtownik.android.image.routedImageEngine
import pl.hejtownik.android.mediasave.KtorMediaFetcher
import pl.hejtownik.android.mediasave.MediaFetchException
import pl.hejtownik.android.mediasave.MediaFetchProblem
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RoutedImageClientsTest {
    private val socks = Socks5Stub()
    private val origin = HttpStub()

    init {
        socks.dropAfterConnect = true
    }

    @After
    fun stop() {
        socks.close()
        origin.close()
    }

    private fun torReady() = RouteController(RouteMode.Tor).also { it.reportReady(RouteMode.Tor, socks.port) }

    @Test
    fun theImageClientOpensNothingWhileBlocked() = runBlocking {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val client = createImageHttpClient(routedImageEngine(RouteController(mode), IMAGE_MAX_BYTES), userAgent = "t")
            assertFailsWith<RouteBlockedException>("$mode") { client.get("https://cdn.hejto.pl/a.jpg") }
            client.close()
        }
        assertEquals(0, socks.accepts)
        assertEquals(0, origin.accepts)
    }

    @Test
    fun theImageClientSendsTheHostnameToTheProxyInTorMode() = runBlocking {
        val client = createImageHttpClient(routedImageEngine(torReady(), IMAGE_MAX_BYTES), userAgent = "t")

        assertFailsWith<IOException> { client.get("https://cdn.hejto.pl/a.jpg") }
        client.close()
        assertEquals("cdn.hejto.pl", socks.connects.first().host)
        assertEquals(3, socks.connects.first().addressType)
        assertEquals(0, origin.accepts)
    }

    @Test
    fun theMediaFetcherOpensNothingWhileBlockedAndReportsAPlainNetworkProblem() = runBlocking {
        val fetcher = KtorMediaFetcher { createMediaSaveClient(1000, routedImageEngine(RouteController(RouteMode.Tor), 1000), userAgent = "t") }
        val failure = assertFailsWith<MediaFetchException> { fetcher.open("https://cdn.hejto.pl/uploads/a.jpg") { } }
        assertEquals(MediaFetchProblem.Network, failure.problem)
        assertTrue(failure.cause is RouteBlockedException, "the reason is kept: ${failure.cause}")
        assertEquals(0, socks.accepts)
        assertEquals(0, origin.accepts)
    }

    @Test
    fun theMediaFetcherSendsTheHostnameToTheProxyInTorMode() = runBlocking {
        val fetcher = KtorMediaFetcher { createMediaSaveClient(1000, routedImageEngine(torReady(), 1000), userAgent = "t") }
        assertFailsWith<MediaFetchException> { fetcher.open("https://cdn.hejto.pl/uploads/a.jpg") { } }
        assertEquals("cdn.hejto.pl", socks.connects.first().host)
        assertEquals(0, origin.accepts)
    }
}
