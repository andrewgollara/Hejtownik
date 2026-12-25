package pl.hejtownik.core.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RouteControllerTest {

    @Test
    fun offIsTheDefaultPolicyAndAlwaysPasses() {
        val off = RoutePolicy.Off
        assertEquals(RouteMode.Off, off.mode)
        assertEquals(RouteState.Off, off.state.value)
        off.check()
        assertEquals(RouteProxy.System, off.proxyFor())
    }

    @Test
    fun aPersistedOffStartsOffAndNeverBlocks() {
        val route = RouteController(RouteMode.Off)
        assertEquals(RouteState.Off, route.state.value)
        route.check()
        assertEquals(RouteProxy.System, route.proxyFor())
    }

    @Test
    fun aPersistedTorOrWireGuardStartsBlockedNeverOff() {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val route = RouteController(mode)
            assertEquals(mode, route.mode)
            assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value, "$mode")
            val thrown = assertFailsWith<RouteBlockedException>("$mode") { route.check() }
            assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), thrown.state)
        }
    }

    @Test
    fun theBlockedExceptionIsAnIoException() {

        assertIs<kotlinx.io.IOException>(RouteBlockedException(RouteState.Blocked(RouteBlock.TunnelDown)))
    }

    @Test
    fun anEngineReportMakesItReadyAndLetsRequestsPass() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, socksPort = 9050)
        assertEquals(RouteState.Ready, route.state.value)
        route.check()
        assertEquals(RouteProxy.Socks("127.0.0.1", 9050), route.proxyFor())
    }

    @Test
    fun torReadyWithoutAPortStaysClosed() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, socksPort = null)
        assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor())
        assertFailsWith<RouteBlockedException> { route.check() }
    }

    @Test
    fun wireGuardReadyUsesTheSystemRoute() {
        val route = RouteController(RouteMode.WireGuard)
        route.reportReady(RouteMode.WireGuard)
        route.check()
        assertEquals(RouteProxy.System, route.proxyFor())
    }

    @Test
    fun blockedNeverMeansNoProxyItMeansAClosedSocksPort() {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val route = RouteController(mode)
            assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor(), "$mode")
            route.reportReady(mode, 9050)
            route.report(mode, RouteBlock.TunnelDown)
            assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor(), "$mode after going down")
            assertFailsWith<RouteBlockedException> { route.check() }
        }
    }

    @Test
    fun anEngineThatDiesFlipsTheGateBack() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, 9050)
        route.report(RouteMode.Tor, RouteBlock.Failed("died"))
        assertEquals(RouteState.Blocked(RouteBlock.Failed("died")), route.state.value)
        assertFailsWith<RouteBlockedException> { route.check() }
    }

    @Test
    fun aSwitchClosesTheGateBeforeAnythingIsPersistedAndBeforeTheNewModeStarts() {
        val seenAtPersist = mutableListOf<Pair<RouteMode, RouteState>>()
        lateinit var route: RouteController
        route = RouteController(RouteMode.Off) { target -> seenAtPersist += target to route.state.value }

        route.beginSwitch(RouteMode.Tor)
        assertEquals(listOf<Pair<RouteMode, RouteState>>(RouteMode.Tor to RouteState.Blocked(RouteBlock.Switching)), seenAtPersist, "the gate was already closed when the mode was written")
        assertEquals(RouteMode.Tor, route.mode)
        assertFailsWith<RouteBlockedException> { route.check() }

        route.completeSwitch()
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value, "the new engine has to report before anything leaves")
        assertFailsWith<RouteBlockedException> { route.check() }
    }

    @Test
    fun leavingAModeKeepsTheGateClosedUntilTheOldEngineIsStopped() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, 9050)

        route.beginSwitch(RouteMode.Off)
        assertEquals(RouteState.Blocked(RouteBlock.Switching), route.state.value)
        assertFailsWith<RouteBlockedException> { route.check() }

        route.completeSwitch()
        assertEquals(RouteMode.Off, route.mode)
        assertEquals(RouteState.Off, route.state.value)
        route.check()
    }

    @Test
    fun torAndWireGuardAreNeverOnTogether() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, 9050)
        route.beginSwitch(RouteMode.WireGuard)

        assertEquals(RouteMode.WireGuard, route.mode)
        assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor())
        assertFailsWith<RouteBlockedException> { route.check() }
        route.reportReady(RouteMode.Tor, 9050)
        assertEquals(RouteState.Blocked(RouteBlock.Switching), route.state.value, "a stale engine cannot open the gate")
        route.completeSwitch()
        route.reportReady(RouteMode.Tor, 9050)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value, "still a stale engine")
        route.reportReady(RouteMode.WireGuard)
        route.check()
    }

    @Test
    fun theEpochMovesOnEveryTransitionButNotOnProgress() {
        val route = RouteController(RouteMode.Tor)
        val start = route.epoch.value
        route.report(RouteMode.Tor, RouteBlock.Starting(10))
        route.report(RouteMode.Tor, RouteBlock.Starting(40))
        assertEquals(start, route.epoch.value, "bootstrap progress is not a transition")
        route.reportReady(RouteMode.Tor, 9050)
        val ready = route.epoch.value
        assertNotEquals(start, ready)
        route.report(RouteMode.Tor, RouteBlock.TunnelDown)
        val down = route.epoch.value
        assertNotEquals(ready, down)
        route.beginSwitch(RouteMode.Off)
        assertNotEquals(down, route.epoch.value)
        val switching = route.epoch.value
        route.completeSwitch()
        assertNotEquals(switching, route.epoch.value)
    }

    @Test
    fun aReportForAnotherModeIsDropped() {
        val route = RouteController(RouteMode.Off)
        route.reportReady(RouteMode.Tor, 9050)
        assertEquals(RouteState.Off, route.state.value)
        route.check()
    }

    @Test
    fun aSwitchToTheSameOffModeChangesNothing() {
        var writes = 0
        val route = RouteController(RouteMode.Off) { writes++ }
        val epoch = route.epoch.value
        route.beginSwitch(RouteMode.Off)
        assertEquals(RouteState.Off, route.state.value)
        assertEquals(epoch, route.epoch.value)
        assertEquals(0, writes)
    }

    @Test
    fun aNewPortAfterAFailureIsUsedAndMovesTheEpoch() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, 9050)
        route.report(RouteMode.Tor, RouteBlock.TunnelDown)
        route.reportReady(RouteMode.Tor, 9051)
        assertEquals(RouteProxy.Socks("127.0.0.1", 9051), route.proxyFor())
        val epoch = route.epoch.value
        route.reportReady(RouteMode.Tor, 9052)
        assertNotEquals(epoch, route.epoch.value, "a port change under a ready gate is a transition: held connections are dropped")
    }

    @Test
    fun anImpossiblePortIsAFailureNotAReadyGate() {
        for (port in listOf(0, -1, 65536)) {
            val route = RouteController(RouteMode.Tor)
            route.reportReady(RouteMode.Tor, port)
            assertFailsWith<RouteBlockedException>("$port") { route.check() }
            assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor())
        }
    }

    @Test
    fun aSwitchStartedWhileTheModeIsBeingWrittenEndsWithTheLastModeOnDisk() {
        val written = mutableListOf<RouteMode>()
        lateinit var route: RouteController
        var reentered = false
        route = RouteController(RouteMode.Off) { mode ->
            written += mode
            if (!reentered) {
                reentered = true
                route.beginSwitch(RouteMode.WireGuard)
            }
        }
        route.beginSwitch(RouteMode.Tor)
        assertEquals(RouteMode.WireGuard, route.mode)
        assertEquals(RouteMode.WireGuard, written.last(), "what is on disk is what the controller is heading for: $written")
        assertFailsWith<RouteBlockedException> { route.check() }
    }

    @Test
    fun aStoreThatFailsToWriteLeavesTheGateClosed() {
        val route = RouteController(RouteMode.Off) { error("disk full") }
        assertFailsWith<IllegalStateException> { route.beginSwitch(RouteMode.Tor) }
        assertFailsWith<RouteBlockedException> { route.check() }
        assertEquals(RouteState.Blocked(RouteBlock.Switching), route.state.value)
    }

    @Test
    fun theOffPolicyIsASingleSharedObject() {
        assertSame(RoutePolicy.Off, RoutePolicy.Off)
        assertTrue(RoutePolicy.Off.epoch.value == 0)
    }



    @Test
    fun proxyReadyRoutesThroughTheGivenHostAndPort() {
        val route = RouteController(RouteMode.Proxy)
        route.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.5")
        assertEquals(RouteState.Ready, route.state.value)
        route.check()
        assertEquals(RouteProxy.Socks("192.168.1.5", 1080), route.proxyFor())
    }

    @Test
    fun anotherHostOnTheSamePortMovesTheEpochSoPooledConnectionsOfTheOldHostAreDropped() {
        val route = RouteController(RouteMode.Proxy)
        route.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.5")
        val before = route.epoch.value
        route.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.5")
        assertEquals(before, route.epoch.value, "the same report again changes nothing")
        route.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.6")
        assertNotEquals(before, route.epoch.value)
        assertEquals(RouteProxy.Socks("192.168.1.6", 1080), route.proxyFor())
    }

    @Test
    fun aProxyReportForAModeThatIsNotCurrentIsDropped() {
        val route = RouteController(RouteMode.Off)
        route.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.5")
        assertEquals(RouteState.Off, route.state.value)
        assertEquals(RouteProxy.System, route.proxyFor())

        val tor = RouteController(RouteMode.Tor)
        tor.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.5")
        assertTrue(tor.state.value is RouteState.Blocked, "a Tor gate is not opened by a proxy report")
    }

    @Test
    fun switchingFromAProxyToTorForgetsTheProxyHost() {
        val route = RouteController(RouteMode.Proxy)
        route.reportReady(RouteMode.Proxy, socksPort = 1080, socksHost = "192.168.1.5")
        route.beginSwitch(RouteMode.Tor)
        route.completeSwitch()
        route.reportReady(RouteMode.Tor, socksPort = 9050, socksHost = "192.168.1.5")
        assertEquals(RouteProxy.Socks(RouteProxy.Loopback, 9050), route.proxyFor())
    }

    @Test
    fun proxyReadyWithoutAUsableAddressStaysClosed() {
        for ((host, port) in listOf(
            "127.0.0.1" to null, "127.0.0.1" to 0, "127.0.0.1" to 1, "127.0.0.1" to 65536,
            "proxy.example.org" to 1080, "" to 1080, "::1" to 1080, "300.1.1.1" to 1080, "1.2.3" to 1080, "01.2.3.4" to 1080, "127.0.0.1 " to 1080,
            "0.0.0.0" to 1080, "0.1.2.3" to 1080, "224.0.0.1" to 1080, "255.255.255.255" to 1080,
        )) {
            val route = RouteController(RouteMode.Proxy)
            route.reportReady(RouteMode.Proxy, socksPort = port, socksHost = host)
            assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor(), "$host:$port")
            assertFailsWith<RouteBlockedException>("$host:$port") { route.check() }
        }
    }

    @Test
    fun torIgnoresAnyHostAndAlwaysUsesTheLoopback() {
        val route = RouteController(RouteMode.Tor)
        route.reportReady(RouteMode.Tor, socksPort = 9050, socksHost = "10.0.0.9")
        assertEquals(RouteProxy.Socks("127.0.0.1", 9050), route.proxyFor())
    }

    @Test
    fun aProxyThatGoesAwayLeavesNoHostBehind() {
        val route = RouteController(RouteMode.Proxy)
        route.reportReady(RouteMode.Proxy, 1080, "10.0.0.2")
        route.report(RouteMode.Proxy, RouteBlock.Failed("x"))
        assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), route.proxyFor())
        route.beginSwitch(RouteMode.Off)
        route.completeSwitch()
        assertEquals(RouteProxy.System, route.proxyFor())
    }

    @Test
    fun ipv4LiteralsAreRecognisedStrictly() {
        for (ok in listOf("127.0.0.1", "10.0.0.1", "192.168.178.51", "0.0.0.0", "255.255.255.255")) assertTrue(RouteProxy.isIpv4Literal(ok), ok)
        for (bad in listOf("", "localhost", "1.2.3", "1.2.3.4.5", "256.1.1.1", "01.2.3.4", "1.2.3.-4", "1.2.3.4 ", " 1.2.3.4", "1..2.3", "::1", "1.2.3.4:80", "１.2.3.4")) {
            assertTrue(!RouteProxy.isIpv4Literal(bad), "\"$bad\"")
        }
    }
}
