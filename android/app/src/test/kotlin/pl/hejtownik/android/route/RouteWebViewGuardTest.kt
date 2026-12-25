package pl.hejtownik.android.route

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private class FakeWebViewProxy(override var supported: Boolean = true) : WebViewProxy {
    val calls = mutableListOf<String>()
    var overrideAnswer: (WebViewProxyRule) -> Boolean = { true }
    var clearAnswer: Boolean = true
    var holdOverride: CompletableDeferred<Unit>? = null
    var holdClear: CompletableDeferred<Unit>? = null

    override suspend fun override(rule: WebViewProxyRule): Boolean {
        calls += "override ${rule.url}"
        holdOverride?.await()
        return overrideAnswer(rule)
    }

    override suspend fun clear(): Boolean {
        calls += "clear"
        holdClear?.await()
        return clearAnswer
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RouteWebViewGuardTest {

    private fun TestScope.guard(
        route: RouteController,
        proxy: FakeWebViewProxy,
        httpTunnelPort: () -> Int? = { null },
        torWebViewsEnabled: Boolean = true,
    ) = RouteWebViewGuard(route, proxy, httpTunnelPort, backgroundScope, confirmTimeout = 10.seconds, torWebViewsEnabled = torWebViewsEnabled).also { runCurrent() }

    private fun torReady(port: Int = 9050) = RouteController(RouteMode.Tor).also { it.reportReady(RouteMode.Tor, port) }

    @Test
    fun theRuleStringsAreTheOnesTheProbeProved() {
        assertEquals("socks5://127.0.0.1:9050", WebViewProxyRule.Socks5(9050).url, "socks5:// gives remote DNS; socks:// and socks4:// are never used, socks5h:// is refused by the library")
        assertEquals("http://127.0.0.1:8118", WebViewProxyRule.HttpTunnel(8118).url, "the HTTPTunnelPort fallback: the host name travels in the CONNECT")
        assertFailsWith<IllegalArgumentException> { WebViewProxyRule.Socks5(0) }
        assertFailsWith<IllegalArgumentException> { WebViewProxyRule.HttpTunnel(70000) }
    }

    @Test
    fun withTheRouteOffAWebViewIsAllowedAtOnceAndNothingIsTouched() = runTest {
        val proxy = FakeWebViewProxy()
        val gate = guard(RouteController(RouteMode.Off), proxy)
        assertEquals(WebViewAccess.Allowed(0), gate.access.value)
        assertEquals(emptyList(), proxy.calls, "an override nobody set is not cleared")
    }

    @Test
    fun withTorNotReadyEveryWebViewIsRefusedAndNoOverrideIsSet() = runTest {
        val proxy = FakeWebViewProxy()
        val route = RouteController(RouteMode.Tor)
        val gate = guard(route, proxy)
        assertEquals(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), gate.access.value)
        route.report(RouteMode.Tor, RouteBlock.Starting(40))
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), gate.access.value)
        assertEquals(emptyList(), proxy.calls)
    }

    @Test
    fun aWebViewIsAllowedOnlyAfterTheOverrideIsConfirmedAndThenWithExactlyOneSocks5Rule() = runTest {
        val proxy = FakeWebViewProxy().apply { holdOverride = CompletableDeferred() }
        val route = torReady(9333)
        val gate = guard(route, proxy)
        assertEquals(listOf("override socks5://127.0.0.1:9333"), proxy.calls, "one rule, the local SOCKS port, nothing else")
        assertEquals(WebViewAccess.Pending, gate.access.value, "the platform has not confirmed yet: no WebView")
        proxy.holdOverride!!.complete(Unit)
        runCurrent()
        assertEquals(WebViewAccess.Allowed(route.epoch.value), gate.access.value)
    }

    @Test
    fun theGateClosesTheMomentTorLeavesReadyAndTheStaleRuleStaysAsTheBackstop() = runTest {
        val proxy = FakeWebViewProxy()
        val route = torReady()
        val gate = guard(route, proxy)
        assertIs<WebViewAccess.Allowed>(gate.access.value)
        route.report(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStopped))
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), gate.access.value)
        assertEquals(1, proxy.calls.size, "no clear: a rule that points at a dead port makes the page fail (ERR_PROXY_CONNECTION_FAILED), never go direct")
    }

    @Test
    fun aNewEpochAppliesTheRuleAgainAndAWebViewOfTheOldEpochIsNotTheNewOnesToKeep() = runTest {
        val proxy = FakeWebViewProxy()
        val route = torReady(9050)
        val gate = guard(route, proxy)
        val first = gate.access.value as WebViewAccess.Allowed
        route.report(RouteMode.Tor, RouteBlock.Starting(null))
        runCurrent()
        route.reportReady(RouteMode.Tor, 9051)
        runCurrent()
        val second = gate.access.value as WebViewAccess.Allowed
        assertTrue(second.epoch > first.epoch, "hosts key their WebView on the epoch and rebuild")
        assertEquals(listOf("override socks5://127.0.0.1:9050", "override socks5://127.0.0.1:9051"), proxy.calls)
    }

    @Test
    fun aPhoneWithoutProxyOverrideRefusesEveryWebViewInTorMode() = runTest {
        val proxy = FakeWebViewProxy(supported = false)
        val gate = guard(torReady(), proxy)
        assertEquals(WebViewAccess.Refused(WebViewRefusal.Unsupported), gate.access.value)
        assertEquals(emptyList(), proxy.calls)
    }

    @Test
    fun whenSocks5IsNotAcceptedTheHttpTunnelRuleIsTheOnlyFallback() = runTest {
        val proxy = FakeWebViewProxy().apply { overrideAnswer = { it is WebViewProxyRule.HttpTunnel } }
        val gate = guard(torReady(9050), proxy, httpTunnelPort = { 8118 })
        assertEquals(listOf("override socks5://127.0.0.1:9050", "override http://127.0.0.1:8118"), proxy.calls)
        assertIs<WebViewAccess.Allowed>(gate.access.value)
    }

    @Test
    fun noConfirmationMeansNoWebViewAndNeverADirectOne() = runTest {
        val noFallback = FakeWebViewProxy().apply { overrideAnswer = { false } }
        assertEquals(WebViewAccess.Refused(WebViewRefusal.NotConfirmed), guard(torReady(), noFallback).access.value)
        val bothFail = FakeWebViewProxy().apply { overrideAnswer = { false } }
        assertEquals(WebViewAccess.Refused(WebViewRefusal.NotConfirmed), guard(torReady(), bothFail, httpTunnelPort = { 8118 }).access.value)
        assertEquals(2, bothFail.calls.size)
    }

    @Test
    fun aPlatformThatNeverCallsBackEndsInRefusalAfterTheTimeout() = runTest {
        val proxy = FakeWebViewProxy().apply { holdOverride = CompletableDeferred() }
        val gate = guard(torReady(), proxy)
        assertEquals(WebViewAccess.Pending, gate.access.value)
        advanceTimeBy(11.seconds)
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.NotConfirmed), gate.access.value)
    }

    @Test
    fun theRouteLeavingReadyWhileTheOverrideIsInFlightNeverEndsInAllowed() = runTest {
        val proxy = FakeWebViewProxy().apply { holdOverride = CompletableDeferred() }
        val route = torReady()
        val gate = guard(route, proxy)
        route.report(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStopped))
        proxy.holdOverride!!.complete(Unit)
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), gate.access.value)
    }

    @Test
    fun withWireGuardEveryWebViewStaysRefusedEvenWhenTheTunnelIsUp() = runTest {

        val proxy = FakeWebViewProxy()
        val route = RouteController(RouteMode.WireGuard).also { it.reportReady(RouteMode.WireGuard) }
        val gate = guard(route, proxy)
        assertEquals(WebViewAccess.Refused(WebViewRefusal.WireGuardNotVerified), gate.access.value)
        assertEquals(emptyList(), proxy.calls)
    }

    @Test
    fun backToOffTheOverrideIsClearedAndConfirmedBeforeAWebViewIsAllowed() = runTest {
        val proxy = FakeWebViewProxy()
        val route = torReady()
        val gate = guard(route, proxy)
        proxy.holdClear = CompletableDeferred()
        route.beginSwitch(RouteMode.Off)
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), gate.access.value)
        route.completeSwitch()
        runCurrent()
        assertEquals(WebViewAccess.Pending, gate.access.value, "the old rule is still in force until the platform says it is gone")
        proxy.holdClear!!.complete(Unit)
        runCurrent()
        assertEquals(WebViewAccess.Allowed(route.epoch.value), gate.access.value)
        assertEquals("clear", proxy.calls.last())
    }

    @Test
    fun anOverrideThatCannotBeClearedKeepsWebViewsRefusedInOff() = runTest {
        val proxy = FakeWebViewProxy()
        val route = torReady()
        val gate = guard(route, proxy)
        proxy.clearAnswer = false
        route.beginSwitch(RouteMode.Off)
        route.completeSwitch()
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.NotConfirmed), gate.access.value, "a leftover rule would send a plain WebView to a dead port: refuse, do not guess")
    }

    @Test
    fun awaitDecisionWaitsForTheFirstAnswerThatIsNotPending() = runTest {
        val proxy = FakeWebViewProxy().apply { holdOverride = CompletableDeferred() }
        val gate = guard(torReady(), proxy)
        val decision = CompletableDeferred<WebViewAccess>()
        backgroundScope.launch { decision.complete(gate.awaitDecision()) }
        runCurrent()
        assertTrue(!decision.isCompleted)
        proxy.holdOverride!!.complete(Unit)
        runCurrent()
        assertIs<WebViewAccess.Allowed>(decision.await())
    }



    @Test
    fun theHoldOnEveryTorWebViewIsOnAndOnlyTheDeviceTestMayLiftIt() {
        assertEquals(false, RouteWebViewGuard.TOR_WEBVIEWS_ENABLED, "the app binds the guard with this value")
    }

    @Test
    fun withTheHoldOnATorRouteThatIsReadyStillGetsNoWebViewAndNoOverride() = runTest {
        val proxy = FakeWebViewProxy()
        val route = torReady()
        val gate = guard(route, proxy, torWebViewsEnabled = false)
        assertEquals(WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld), gate.access.value)
        assertEquals(emptyList(), proxy.calls, "the override is not even applied: there is no WebView to carry it")
        route.report(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStopped))
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld), gate.access.value, "every state of a Tor route says the same")
        route.reportReady(RouteMode.Tor, 9050)
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld), gate.access.value)
        assertEquals(emptyList(), proxy.calls)
    }

    @Test
    fun withAnExternalProxyEveryWebViewIsHeldInEveryStateAndNoOverrideIsEverSet() = runTest {

        val proxy = FakeWebViewProxy()
        val route = RouteController(RouteMode.Proxy)
        val gate = guard(route, proxy, torWebViewsEnabled = true)
        assertEquals(WebViewAccess.Refused(WebViewRefusal.ProxyWebViewsHeld), gate.access.value)
        route.reportReady(RouteMode.Proxy, 9050, "127.0.0.1")
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.ProxyWebViewsHeld), gate.access.value, "ready changes nothing")
        route.report(RouteMode.Proxy, RouteBlock.Failed(RouteFailure.ProxyUnreachable))
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.ProxyWebViewsHeld), gate.access.value)
        assertEquals(emptyList(), proxy.calls)
        route.reportReady(RouteMode.Proxy, 9050, "127.0.0.1")
        runCurrent()
        assertEquals(false, gate.permits(WebViewAccess.Allowed(route.epoch.value)), "nothing permits a WebView over a proxy")
    }

    @Test
    fun theHoldDoesNotTouchOffOrWireGuard() = runTest {
        val off = guard(RouteController(RouteMode.Off), FakeWebViewProxy(), torWebViewsEnabled = false)
        assertEquals(WebViewAccess.Allowed(0), off.access.value)
        val wg = guard(RouteController(RouteMode.WireGuard), FakeWebViewProxy(), torWebViewsEnabled = false)
        assertEquals(WebViewAccess.Refused(WebViewRefusal.WireGuardNotVerified), wg.access.value)
    }

    @Test
    fun permitsIsFalseTheMomentTheRouteMovesEvenBeforeTheAnswerCatchesUp() = runTest {
        val route = RouteController(RouteMode.Off)
        val gate = guard(route, FakeWebViewProxy())
        val allowed = gate.access.value as WebViewAccess.Allowed
        assertTrue(gate.permits(allowed))

        route.beginSwitch(RouteMode.Tor)
        assertEquals(allowed, gate.access.value, "the published answer trails the route")
        assertEquals(false, gate.permits(allowed), "a plain WebView must not be made for a route that is already Tor")
        runCurrent()
        assertEquals(false, gate.permits(allowed))
    }

    @Test
    fun withTheHoldLiftedTorPermitsOnlyWhileReady() = runTest {
        val route = torReady()
        val gate = guard(route, FakeWebViewProxy())
        val allowed = gate.access.value as WebViewAccess.Allowed
        assertTrue(gate.permits(allowed))
        route.report(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStopped))
        assertEquals(false, gate.permits(allowed), "not Ready: no WebView, before the guard has even looked")
    }

    @Test
    fun anExceptionInTheDecisionIsARefusalNotAFrozenAllowedAnswer() = runTest {
        val proxy = FakeWebViewProxy().apply { overrideAnswer = { false } }
        val route = torReady()
        val gate = guard(route, proxy, httpTunnelPort = { error("boom") })
        assertEquals(WebViewAccess.Refused(WebViewRefusal.NotConfirmed), gate.access.value)

        route.report(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStopped))
        runCurrent()
        assertEquals(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), gate.access.value)
    }
}
