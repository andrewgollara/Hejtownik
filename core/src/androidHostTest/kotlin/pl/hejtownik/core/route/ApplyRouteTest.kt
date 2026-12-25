package pl.hejtownik.core.route

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.hejtownik.core.platform.createHttpClientEngine
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import java.net.UnknownHostException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ApplyRouteTest {
    private val origin = HttpStub()
    private val socks = Socks5Stub()

    @AfterTest
    fun stop() {
        origin.close()
        socks.close()
    }

    private fun client(route: RoutePolicy): OkHttpClient = OkHttpClient.Builder().applyRoute(route).build()

    private fun OkHttpClient.fetch(url: String): String =
        newCall(Request.Builder().url(url).build()).execute().use { it.body!!.string() }

    private fun torReady(): RouteController = RouteController(RouteMode.Tor).also { it.reportReady(RouteMode.Tor, socks.port) }

    @Test
    fun torSendsTheHostnameAsADomainNameAndNeverResolvesIt() {
        val route = torReady()
        val http = client(route)

        assertEquals("ok", http.fetch("http://api.hejto.invalid:${origin.port}/x"))

        val connect = socks.connects.single()
        assertEquals(3, connect.addressType, "SOCKS5 address type 3 = the name itself, so the exit resolves it")
        assertEquals("api.hejto.invalid", connect.host)
        assertEquals(origin.port, connect.port)
        assertEquals(0, origin.accepts, "nothing went to the origin directly")
    }

    @Test
    fun theDnsTripwireThrowsInTorModeAndDelegatesElsewhere() {
        assertFailsWith<UnknownHostException> { client(torReady()).dns.lookup("api.hejto.invalid") }
        assertFailsWith<UnknownHostException> { client(RouteController(RouteMode.Tor)).dns.lookup("api.hejto.invalid") }
        assertTrue(client(RoutePolicy.Off).dns.lookup("localhost").isNotEmpty())
        val wireGuard = RouteController(RouteMode.WireGuard).also { it.reportReady(RouteMode.WireGuard) }
        assertTrue(client(wireGuard).dns.lookup("localhost").isNotEmpty())
    }

    @Test
    fun aBlockedGateOpensNoConnectionAnywhere() {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val route = RouteController(mode)
            if (mode == RouteMode.Tor) route.reportReady(RouteMode.Tor, socks.port).also { route.report(RouteMode.Tor, RouteBlock.TunnelDown) }
            if (mode == RouteMode.Proxy) route.reportReady(RouteMode.Proxy, socks.port, "127.0.0.1").also { route.report(RouteMode.Proxy, RouteBlock.Failed("down")) }
            val thrown = assertFailsWith<IOException>("$mode") { client(route).fetch("http://127.0.0.1:${origin.port}/x") }
            assertTrue(thrown is RouteBlockedException, "$mode: $thrown")
        }
        assertEquals(0, origin.accepts)
        assertEquals(0, socks.accepts)
    }

    @Test
    fun theGateCoversEveryHostNotOnlyHejto() {
        val route = RouteController(RouteMode.Tor)
        for (host in listOf("hejto.pl", "cdn.hejto.pl", "example.org", "127.0.0.1")) {
            assertFailsWith<RouteBlockedException>(host) { client(route).fetch("http://$host:${origin.port}/") }
        }
        assertEquals(0, origin.accepts)
    }

    @Test
    fun theProxySelectorNeverReturnsDirectOrNothingWhileBlocked() {
        val uri = URI("https://hejto.pl/x")
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val route = RouteController(mode)
            val chosen = client(route).proxySelector.select(uri)
            assertEquals(1, chosen.size, "$mode")
            val proxy = chosen.single()
            assertEquals(Proxy.Type.SOCKS, proxy.type(), "$mode")
            assertEquals(RouteProxy.ClosedPort, (proxy.address() as InetSocketAddress).port, "$mode")
            assertNotEquals(Proxy.NO_PROXY, proxy)
        }
    }

    @Test
    fun theClosedPortIsReallyRefused() {

        val socket = java.net.Socket()
        val failure = assertFailsWith<IOException> { socket.connect(InetSocketAddress(java.net.InetAddress.getByName("127.0.0.1"), RouteProxy.ClosedPort), 2000) }
        socket.close()
        assertTrue(failure !is java.net.SocketTimeoutException, "refused at once, not after waiting: $failure")
    }

    @Test
    fun torReadyUsesTheSocksPortAndOffAndWireGuardDelegateToTheSystemSelector() {
        val uri = URI("https://hejto.pl/x")
        val tor = client(torReady()).proxySelector.select(uri).single()
        assertEquals(Proxy.Type.SOCKS, tor.type())
        assertEquals(socks.port, (tor.address() as InetSocketAddress).port)

        val system = ProxySelector.getDefault()?.select(uri) ?: listOf(Proxy.NO_PROXY)
        assertEquals(system, client(RoutePolicy.Off).proxySelector.select(uri))
        val wireGuard = RouteController(RouteMode.WireGuard).also { it.reportReady(RouteMode.WireGuard) }
        assertEquals(system, client(wireGuard).proxySelector.select(uri))
    }

    @Test
    fun offGoesDirectAndNeverTouchesTheProxy() {
        assertEquals("ok", client(RoutePolicy.Off).fetch("http://127.0.0.1:${origin.port}/x"))
        assertEquals(1, origin.accepts)
        assertEquals(0, socks.accepts)
    }

    @Test
    fun aDirectConnectionFromTheOffTimeIsNeverReusedAfterTorTakesOver() {
        val route = RouteController(RouteMode.Off)
        val http = client(route)
        assertEquals("ok", http.fetch("http://127.0.0.1:${origin.port}/x"))
        assertEquals(1, origin.accepts)

        route.beginSwitch(RouteMode.Tor)
        route.completeSwitch()
        route.reportReady(RouteMode.Tor, socks.port)
        assertEquals("ok", http.fetch("http://127.0.0.1:${origin.port}/y"))

        assertEquals(1, socks.connects.size, "the second request went through the proxy")
        assertEquals(1, origin.requests.size, "the origin saw only the Off-time request: the pooled direct connection was not reused")
    }

    @Test
    fun aTorConnectionIsNotReusedOnceTheModeIsOffAgain() {
        val route = torReady()
        val http = client(route)
        assertEquals("ok", http.fetch("http://127.0.0.1:${origin.port}/x"))
        assertEquals(1, socks.connects.size)

        route.beginSwitch(RouteMode.Off)
        route.completeSwitch()
        assertEquals("ok", http.fetch("http://127.0.0.1:${origin.port}/y"))
        assertEquals(1, origin.accepts, "the Off request opened its own direct connection")
    }

    private class SilentRoute : RoutePolicy {
        @Volatile var proxy: RouteProxy = RouteProxy.System
        override val mode = RouteMode.Off
        override val state: kotlinx.coroutines.flow.StateFlow<RouteState> = kotlinx.coroutines.flow.MutableStateFlow(RouteState.Off)
        override val epoch: kotlinx.coroutines.flow.StateFlow<Int> = kotlinx.coroutines.flow.MutableStateFlow(0)
        override fun proxyFor() = proxy
    }

    @Test
    fun aConnectionThroughAProxyOfTheTimeBeforeIsRefusedWhenTheAddressChangesOnTheSamePort() {
        val route = SilentRoute()
        route.proxy = RouteProxy.Socks("127.0.0.1", socks.port)
        val http = client(route)
        assertEquals("ok", http.fetch("http://example.invalid/x"))
        route.proxy = RouteProxy.Socks("127.0.0.2", socks.port)


        assertFailsWith<IOException> { http.fetch("http://example.invalid/y") }
        assertEquals(1, socks.connects.size, "the first proxy was not used again after the address changed")
    }

    @Test
    fun aLeftoverConnectionThroughAnyProxyIsRefusedOnceTheRouteIsTheSystemOne() {
        val route = SilentRoute()
        route.proxy = RouteProxy.Socks("127.0.0.1", socks.port)
        val http = client(route)
        assertEquals("ok", http.fetch("http://example.invalid/x"))
        route.proxy = RouteProxy.System


        assertFailsWith<IOException> { http.fetch("http://example.invalid/y") }
        assertEquals(1, socks.connects.size, "a connection made through the loopback proxy is not reused for the system route")
    }

    @Test
    fun aPooledConnectionOfAnotherRouteIsRefusedEvenWhenNoEpochMoved() {
        val route = SilentRoute()
        val http = client(route)
        assertEquals("ok", http.fetch("http://127.0.0.1:${origin.port}/x"))
        route.proxy = RouteProxy.Socks(RouteProxy.Loopback, socks.port)

        runCatching { http.fetch("http://127.0.0.1:${origin.port}/y") }

        assertEquals(1, origin.requests.size, "the origin never saw a second request on the stale direct connection")
    }

    @Test
    fun aCallThatStartedBeforeASwitchIsCancelledWhenTheRouteChanges() {
        val route = RouteController(RouteMode.Off)
        val http = client(route)
        val response = http.newCall(Request.Builder().url("http://127.0.0.1:${origin.port}/slow").build()).execute()
        val reading = java.util.concurrent.Executors.newSingleThreadExecutor().submit<String> { response.body!!.string() }
        Thread.sleep(300)

        route.beginSwitch(RouteMode.Tor)

        val failure = assertFailsWith<java.util.concurrent.ExecutionException> { reading.get(10, java.util.concurrent.TimeUnit.SECONDS) }
        assertTrue(failure.cause is IOException, "the direct download was cut: ${failure.cause}")
        response.close()
    }

    @Test
    fun aCallStartedAfterTheSwitchIsNotTouchedByTheWatcher() {
        val route = RouteController(RouteMode.Off)
        val http = client(route)
        route.beginSwitch(RouteMode.Tor)
        route.completeSwitch()
        route.reportReady(RouteMode.Tor, socks.port)
        repeat(5) { assertEquals("ok", http.fetch("http://api.hejto.invalid:${origin.port}/x")) }
    }

    @Test
    fun theKtorEngineIsRoutedToo() = runBlocking {
        val blocked = HttpClient(createHttpClientEngine(RouteController(RouteMode.Tor)))
        assertFailsWith<IOException> { blocked.get("http://127.0.0.1:${origin.port}/x").bodyAsText() }
        blocked.close()
        assertEquals(0, origin.accepts)

        val ready = HttpClient(createHttpClientEngine(torReady()))
        assertEquals("ok", ready.get("http://api.hejto.invalid:${origin.port}/x").bodyAsText())
        ready.close()
        assertEquals("api.hejto.invalid", socks.connects.single().host)
        assertEquals(0, origin.accepts)
    }

    @Test
    fun theDefaultEngineParameterIsOff() = runBlocking {
        val direct = HttpClient(createHttpClientEngine())
        assertEquals("ok", direct.get("http://127.0.0.1:${origin.port}/x").bodyAsText())
        direct.close()
    }



    private fun proxyReady(): RouteController = RouteController(RouteMode.Proxy).also { it.reportReady(RouteMode.Proxy, socks.port, "127.0.0.1") }

    @Test
    fun proxyModeSendsTheHostnameAsADomainNameAndNeverResolvesIt() {
        val http = client(proxyReady())
        assertEquals("ok", http.fetch("http://api.hejto.invalid:${origin.port}/x"))
        val connect = socks.connects.single()
        assertEquals(3, connect.addressType, "SOCKS5 address type 3 = the name itself, so the proxy resolves it")
        assertEquals("api.hejto.invalid", connect.host)
        assertEquals(0, origin.accepts, "nothing went to the origin directly")
    }

    @Test
    fun theDnsTripwireThrowsInProxyModeToo() {
        assertFailsWith<UnknownHostException> { client(proxyReady()).dns.lookup("api.hejto.invalid") }
        assertFailsWith<UnknownHostException> { client(RouteController(RouteMode.Proxy)).dns.lookup("api.hejto.invalid") }
    }

    @Test
    fun proxyModeUsesTheConfiguredHostAndPortAndNothingElse() {
        val route = RouteController(RouteMode.Proxy).also { it.reportReady(RouteMode.Proxy, 1080, "192.168.7.9") }
        val chosen = client(route).proxySelector.select(URI("https://hejto.pl/x")).single()
        assertEquals(Proxy.Type.SOCKS, chosen.type())
        val address = chosen.address() as InetSocketAddress
        assertEquals("192.168.7.9", address.address.hostAddress)
        assertEquals(1080, address.port)
        assertTrue(!address.isUnresolved, "an address literal, never a name lookup")
    }

    @Test
    fun aDeadProxyFailsClosedAndNeverFallsBackToADirectConnection() {
        val dead = Socks5Stub().also { it.close() }
        val route = RouteController(RouteMode.Proxy).also { it.reportReady(RouteMode.Proxy, dead.port, "127.0.0.1") }
        assertFailsWith<IOException> { client(route).fetch("http://127.0.0.1:${origin.port}/x") }
        assertEquals(0, origin.accepts, "no direct connection when the proxy does not answer")
    }
}
