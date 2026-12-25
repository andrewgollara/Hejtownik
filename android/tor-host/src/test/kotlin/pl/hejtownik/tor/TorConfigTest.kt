package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorConfigTest {
    private val lines: List<String> get() = TorConfig.torrc().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    private fun option(name: String): List<String> = lines.filter { it.substringBefore(' ') == name }.map { it.substringAfter(' ').trim() }

    @Test
    fun theProxyPortsAreOnLoopbackAndChosenByTor() {
        assertEquals(listOf("127.0.0.1:auto"), option("SocksPort"))
        assertEquals(listOf("127.0.0.1:auto"), option("HTTPTunnelPort"))
    }

    @Test
    fun noPredictablePortAndNothingBoundToAnotherAddress() {
        val text = TorConfig.torrc()
        assertFalse("9050" in text, "upstream's predictable SOCKS port must not come back")
        assertFalse("8118" in text, "upstream's predictable HTTP tunnel port must not come back")
        assertFalse("0.0.0.0" in text || "[::" in text, "no wildcard address")
        for (value in option("SocksPort") + option("HTTPTunnelPort")) assertTrue(value.startsWith("127.0.0.1:"), "loopback only: $value")
    }

    @Test
    fun itIsAClientOnlyWithSafeLoggingAndNoLogFile() {
        assertEquals(listOf("1"), option("ClientOnly"))
        assertEquals(listOf("1"), option("SafeLogging"))
        assertTrue(option("Log").isEmpty(), "no Log line: nothing may be written to disk or to a file")
        assertFalse(TorConfig.torrc().contains("LogTimeGranularity"))
    }

    @Test
    fun theCircuitLifetimeIsTheNamedConstant() {
        assertEquals(1800, TorConfig.MAX_CIRCUIT_DIRTINESS_SECONDS)
        assertEquals(listOf(TorConfig.MAX_CIRCUIT_DIRTINESS_SECONDS.toString()), option("MaxCircuitDirtiness"))
    }

    @Test
    fun directoriesAndTheControlSocketAreNotSetHere() {

        for (key in listOf("DataDirectory", "CacheDirectory", "ControlSocket", "ControlPort", "CookieAuthentication", "DisableNetwork", "ExitRelay", "ORPort")) {
            assertTrue(option(key).isEmpty(), "$key is not set in the torrc")
        }
    }

    @Test
    fun onlyTheReviewedOptionsAppear() {

        val reviewed = setOf("SocksPort", "HTTPTunnelPort", "ClientOnly", "SafeLogging", "MaxCircuitDirtiness", "AvoidDiskWrites")
        assertEquals(emptySet(), lines.map { it.substringBefore(' ') }.toSet() - reviewed)
        assertEquals(lines.size, lines.map { it.substringBefore(' ') }.toSet().size, "an option is not set twice")
    }

    @Test
    fun itIsPlainAsciiEndingInANewline() {
        val text = TorConfig.torrc()
        assertTrue(text.all { it.code in 9..126 }, "ASCII only")
        assertTrue(text.endsWith("\n"))
    }
}
