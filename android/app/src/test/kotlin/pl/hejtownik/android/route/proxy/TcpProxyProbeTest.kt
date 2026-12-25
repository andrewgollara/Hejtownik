package pl.hejtownik.android.route.proxy

import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TcpProxyProbeTest {

    private val probe = TcpProxyProbe(timeoutMillis = 1_500)

    @Test
    fun aListeningAddressAnswersYes() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            assertTrue(probe.reachable(ProxyEndpoint("127.0.0.1", server.localPort)))
        }
    }

    @Test
    fun aRefusedAddressAnswersNo() = runBlocking {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        assertFalse(probe.reachable(ProxyEndpoint("127.0.0.1", port)))
    }

    @Test
    fun aNameOrAnythingButAnIpv4LiteralAnswersNoWithoutALookup() = runBlocking {
        for (host in listOf("localhost", "proxy.example.invalid", "::1", "1.2.3", "300.1.1.1", "")) {
            assertFalse(probe.reachable(ProxyEndpoint(host, 9050)), host)
        }
    }
}
