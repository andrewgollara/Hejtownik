package pl.hejtownik.android.route

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RoutedPlayersTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val origin = HttpStub()
    private val socks = Socks5Stub()

    @After
    fun stop() {
        origin.close()
        socks.close()
    }

    private fun players(route: RoutePolicy) = RoutedPlayers(route, userAgent = "Hejtownik/test (Android)")

    private fun RoutedPlayers.read(url: String): String {
        val source = dataSourceFactory(context).createDataSource()
        try {
            source.open(DataSpec(Uri.parse(url)))
            val buffer = ByteArray(16)
            val n = source.read(buffer, 0, buffer.size)
            return String(buffer, 0, n)
        } finally {
            source.close()
        }
    }

    private fun torReady() = RouteController(RouteMode.Tor).also { it.reportReady(RouteMode.Tor, socks.port) }

    @Test
    fun offPlaysDirectWithTheHonestUserAgentAndNoCompression() {
        assertEquals("ok", players(RoutePolicy.Off).read("http://127.0.0.1:${origin.port}/v.mp4"))
        assertEquals(0, socks.accepts)
        val head = origin.heads.single().lowercase()
        assertTrue("user-agent: hejtownik/test (android)" in head, head)
        assertTrue("accept-encoding: identity" in head, "the player asks for the bytes as they are: $head")
    }

    @Test
    fun aRedirectOnTheSameSchemeIsFollowedByTheClientItself() {
        assertEquals("ok", players(RoutePolicy.Off).read("http://127.0.0.1:${origin.port}/redirect"))
        assertEquals(2, origin.heads.size)
        assertTrue(origin.heads.last().startsWith("GET /target "))
    }

    @Test
    fun aBlockedRouteOpensNoConnectionAndSaysWhy() {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val failure = assertFailsWith<IOException>("$mode") { players(RouteController(mode)).read("http://127.0.0.1:${origin.port}/v.mp4") }
            var cause: Throwable? = failure
            while (cause != null && cause !is pl.hejtownik.core.route.RouteBlockedException) cause = cause.cause
            assertTrue(cause != null, "$mode: the reason survives in the cause chain: $failure")
        }
        assertEquals(0, origin.accepts)
        assertEquals(0, socks.accepts)
    }

    @Test
    fun torSendsTheNameToTheProxyAndNothingGoesDirect() {
        assertEquals("ok", players(torReady()).read("http://cdn.hejto.invalid:${origin.port}/v.mp4"))
        assertEquals("cdn.hejto.invalid", socks.connects.single().host)
        assertEquals(3, socks.connects.single().addressType)
        assertEquals(0, origin.accepts)
    }

    @Test
    fun onlyHttpIsServedNothingElseWithASocketOfItsOwn() {
        for (url in listOf("udp://127.0.0.1:${origin.port}/", "rtmp://127.0.0.1:${origin.port}/live", "file:///etc/hosts")) {
            assertFailsWith<IOException>(url) { players(RoutePolicy.Off).read(url) }
        }
        assertEquals(0, origin.accepts)
    }

    @Test
    fun theEpochIsTheRoutesEpochSoPlayersCanBeReleasedOnAChange() {
        val route = RouteController(RouteMode.Tor)
        val players = players(route)
        val before = players.epoch.value
        route.reportReady(RouteMode.Tor, socks.port)
        assertTrue(players.epoch.value != before)
    }

    @Test
    fun theClientKeepsNoCookiesAndNoCache() {
        val client = players(RoutePolicy.Off).client
        assertEquals(okhttp3.CookieJar.NO_COOKIES, client.cookieJar)
        assertNull(client.cache)
        assertTrue(client.followRedirects)
        assertTrue(!client.followSslRedirects, "https to http is not followed, as with the old default data source")
    }
}
