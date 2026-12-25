package pl.hejtownik.android.route.proxy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ProxyEndpointParserTest {

    private fun valid(text: String): ProxyEndpoint = assertIs<ProxyParse.Valid>(ProxyEndpointParser.parse(text), text).endpoint

    private fun rejected(text: String): ProxyRejectKind = assertIs<ProxyParse.Rejected>(ProxyEndpointParser.parse(text), text).kind

    @Test
    fun orbotsAddressIsAccepted() {
        assertEquals(ProxyEndpoint("127.0.0.1", 9050), valid("127.0.0.1:9050"))
        assertEquals(ProxyHostClass.Loopback, valid("127.0.0.1:9050").hostClass)
    }

    @Test
    fun localhostIsTheLoopbackAddressAndSurroundingSpacesAreIgnored() {
        assertEquals(ProxyEndpoint("127.0.0.1", 9050), valid("  localhost:9050 "))
        assertEquals(ProxyEndpoint("127.0.0.1", 9050), valid("LocalHost:9050"))
    }

    @Test
    fun privateAddressesAreClassifiedAndNeedNoConfirmation() {
        for (host in listOf("10.0.0.2", "10.255.255.255", "172.16.0.1", "172.31.255.254", "192.168.178.51", "169.254.1.1", "100.64.0.1", "100.127.255.254", "127.8.8.8")) {
            assertEquals(false, valid("$host:1080").needsConfirmation, host)
        }
        assertEquals(ProxyHostClass.Private, valid("192.168.0.9:1080").hostClass)
    }

    @Test
    fun anythingElseNeedsAnExplicitConfirmation() {
        for (host in listOf("8.8.8.8", "172.15.0.1", "172.32.0.1", "100.63.255.255", "100.128.0.1", "11.0.0.1", "192.169.0.1", "169.253.1.1", "203.0.113.7")) {
            val endpoint = valid("$host:1080")
            assertEquals(ProxyHostClass.Other, endpoint.hostClass, host)
            assertEquals(true, endpoint.needsConfirmation, host)
        }
    }

    @Test
    fun namesAreRefusedBecauseAnAddressLookupWouldLeaveTheProxy() {
        for (text in listOf("proxy.example.org:1080", "tor.local:9050", "myproxy:9050", "1.2.3:9050", "1.2.3.4.5:9050", "01.2.3.4:9050", "256.1.1.1:9050")) {
            assertEquals(ProxyRejectKind.NotAnAddress, rejected(text), text)
        }
    }

    @Test
    fun ipv6IsRefused() {
        for (text in listOf("[::1]:9050", "::1:9050", "fe80::1:9050")) assertEquals(ProxyRejectKind.NotAnAddress, rejected(text), text)
    }

    @Test
    fun addressesNothingCanListenOnAreRefused() {
        for (text in listOf("0.0.0.0:9050", "224.0.0.1:9050", "239.255.255.250:9050", "255.255.255.255:9050", "240.0.0.1:9050")) {
            assertEquals(ProxyRejectKind.BadAddress, rejected(text), text)
        }
    }

    @Test
    fun portsAreChecked() {
        assertEquals(ProxyRejectKind.NoPort, rejected("127.0.0.1"))
        assertEquals(ProxyRejectKind.NoPort, rejected("localhost"))
        for (text in listOf("127.0.0.1:", "127.0.0.1:0", "127.0.0.1:1", "127.0.0.1:65536", "127.0.0.1:-5", "127.0.0.1:+9050", "127.0.0.1:90 50", "127.0.0.1:9050x", "127.0.0.1:99999999999")) {
            assertEquals(ProxyRejectKind.BadPort, rejected(text), text)
        }
        assertEquals(65535, valid("127.0.0.1:65535").port)
        assertEquals(2, valid("127.0.0.1:2").port)
    }

    @Test
    fun credentialsAndSchemesAreNotSupported() {
        assertEquals(ProxyRejectKind.Credentials, rejected("user:pass@127.0.0.1:9050"))
        assertEquals(ProxyRejectKind.Credentials, rejected("user@127.0.0.1:9050"))
        assertEquals(ProxyRejectKind.Scheme, rejected("socks5://127.0.0.1:9050"))
        assertEquals(ProxyRejectKind.Scheme, rejected("http://127.0.0.1:9050"))
    }

    @Test
    fun emptyAndOversizedInputIsRefused() {
        assertEquals(ProxyRejectKind.Empty, rejected(""))
        assertEquals(ProxyRejectKind.Empty, rejected("   \n"))
        assertEquals(ProxyRejectKind.TooLong, rejected("1".repeat(200)))
    }

    @Test
    fun aRefusalNeverRepeatsWhatWasTyped() {

        val result = ProxyEndpointParser.parse("hunter2@10.0.0.1:1080")
        assertEquals("Rejected(kind=Credentials)", result.toString())
    }
}
