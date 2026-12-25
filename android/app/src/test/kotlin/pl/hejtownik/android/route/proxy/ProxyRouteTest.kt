package pl.hejtownik.android.route.proxy

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteProxy
import pl.hejtownik.core.route.RouteState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ProxyRouteTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private val store = FakeProxyEndpointStore()

    private class FakeProbe(var answer: Boolean = true) : ProxyProbe {
        val asked = mutableListOf<ProxyEndpoint>()
        var hold: CompletableDeferred<Unit>? = null
        override suspend fun reachable(endpoint: ProxyEndpoint): Boolean {
            asked += endpoint
            hold?.await()
            return answer
        }
    }

    private val probe = FakeProbe()

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun route() = ProxyRoute(store, scope, probe)

    private val orbot = ProxyEndpoint("127.0.0.1", 9050)

    private fun controller() = RouteController(RouteMode.Proxy)

    @Test
    fun withNothingSavedTheModeIsUnavailableAndAStartIsAFailureWithAReason() = runTest(dispatcher) {
        val engine = route()
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoProxy), engine.availability)
        assertEquals(ProxySetup.None, engine.setup.value)
        val controller = controller()
        engine.start(controller)
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NoProxy)), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
        assertTrue(probe.asked.isEmpty(), "nothing was contacted")
    }

    @Test
    fun anUnusableStoredValueNeverGoesReady() = runTest(dispatcher) {
        store.stored = ProxyStored.Invalid
        val engine = route()
        assertEquals(ProxySetup.Invalid, engine.setup.value)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoProxy), engine.availability)
        val controller = controller()
        engine.start(controller)
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.InvalidProxy)), controller.state.value)
    }

    @Test
    fun aSavedAddressThatAnswersOpensTheGateThroughThatAddress() = runTest(dispatcher) {
        assertTrue(route().save(orbot, confirmed = false))
        val engine = route()
        val controller = controller()
        engine.start(controller)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), controller.state.value, "closed until the probe answers")
        advanceUntilIdle()
        assertEquals(RouteState.Ready, controller.state.value)
        assertEquals(RouteProxy.Socks("127.0.0.1", 9050), controller.proxyFor())
        assertEquals(listOf(orbot), probe.asked)
    }

    @Test
    fun aPrivateLanAddressIsUsedAsIs() = runTest(dispatcher) {
        val lan = ProxyEndpoint("192.168.178.20", 1080)
        assertTrue(route().save(lan, confirmed = false))
        val controller = controller()
        route().start(controller)
        advanceUntilIdle()
        assertEquals(RouteProxy.Socks("192.168.178.20", 1080), controller.proxyFor())
    }

    @Test
    fun anAddressThatDoesNotAnswerKeepsTheGateClosedAndNeverGoesDirect() = runTest(dispatcher) {
        store.write(orbot, false)
        probe.answer = false
        val controller = controller()
        route().start(controller)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.ProxyUnreachable)), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
        assertEquals(RouteProxy.Socks("127.0.0.1", RouteProxy.ClosedPort), controller.proxyFor())
    }

    @Test
    fun aPublicAddressWithoutTheConfirmationIsNeverKeptNorReady() = runTest(dispatcher) {
        val far = ProxyEndpoint("203.0.113.9", 1080)
        val engine = route()
        assertFalse(engine.save(far, confirmed = false))
        assertEquals(ProxySetup.None, engine.setup.value)
        assertTrue(engine.save(far, confirmed = true))
        assertEquals(ProxySetup.Saved(far), engine.setup.value)
        assertEquals(RouteAvailability.Available, engine.availability)
    }

    @Test
    fun startReturnsAtOnceEvenWhileTheProbeIsWaiting() = runTest(dispatcher) {
        store.write(orbot, false)
        probe.hold = CompletableDeferred()
        val engine = route()
        val controller = controller()
        engine.start(controller)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), controller.state.value)
        engine.stop()
        probe.hold!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), controller.state.value, "a stopped engine opens nothing late")
    }

    @Test
    fun aProbeThatThrowsKeepsTheGateClosedWithAFailureAndEscapesNowhere() = runTest(dispatcher) {
        store.write(orbot, false)
        val engine = ProxyRoute(store, scope, ProxyProbe { error("boom 127.0.0.1:9050") })
        val controller = controller()
        engine.start(controller)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
    }

    @Test
    fun aSecondStartCancelsTheFirstSoAnOldAnswerOpensNothing() = runTest(dispatcher) {
        store.write(orbot, false)
        probe.hold = CompletableDeferred()
        val engine = route()
        val controller = controller()
        engine.start(controller)
        runCurrent()
        val first = probe.hold!!
        probe.hold = null
        probe.answer = false
        engine.start(controller)
        advanceUntilIdle()
        first.complete(Unit)
        probe.answer = true
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.ProxyUnreachable)), controller.state.value, "only the second start's answer counted")
    }

    @Test
    fun aRetryAfterAFailureReachesReadyOnTheSameEngine() = runTest(dispatcher) {
        store.write(orbot, false)
        probe.answer = false
        val engine = route()
        val controller = controller()
        engine.start(controller)
        advanceUntilIdle()
        assertTrue(controller.state.value is RouteState.Blocked)
        probe.answer = true
        engine.start(controller)
        advanceUntilIdle()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun deletingTheAddressMakesTheModeUnavailableAgain() = runTest(dispatcher) {
        val engine = route()
        engine.save(orbot, false)
        assertEquals(RouteAvailability.Available, engine.availability)
        assertTrue(engine.delete())
        assertEquals(ProxySetup.None, engine.setup.value)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoProxy), engine.availability)
    }

    @Test
    fun aStoreThatCannotWriteIsReportedAndNothingLooksSaved() = runTest(dispatcher) {
        store.failWrites = true
        val engine = route()
        assertFalse(engine.save(orbot, false))
        assertEquals(ProxySetup.None, engine.setup.value)
    }
}
