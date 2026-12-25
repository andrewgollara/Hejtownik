package pl.hejtownik.android.route.tor

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.TorModuleInventory
import pl.hejtownik.android.route.TorModuleOnDisk
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteProxy
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.tor.TorFailure
import pl.hejtownik.tor.TorStatus
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TorRouteTest {
    private val dispatcher = StandardTestDispatcher()
    private val escaped = mutableListOf<Throwable>()
    private val scope = CoroutineScope(dispatcher + SupervisorJob() + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> escaped += e })

    @AfterTest
    fun tearDown() = scope.cancel()

    private class FakeLink : TorLink {
        var script = Channel<TorLinkEvent>(Channel.UNLIMITED)
        var connects = 0
        var ends = 0
        var connected = false

        var endGate: CompletableDeferred<Unit>? = null

        override fun connect(): Flow<TorLinkEvent> = flow {
            connects++
            connected = true
            try {
                for (event in script) {
                    emit(event)
                    if (event is TorLinkEvent.Gone || event is TorLinkEvent.Refused) return@flow
                }
            } finally {
                connected = false
            }
        }

        override suspend fun end() {
            ends++
            endGate?.await()
            script = Channel(Channel.UNLIMITED)
        }

        fun say(event: TorLinkEvent) {
            script.trySend(event)
        }

        fun say(status: TorStatus) = say(TorLinkEvent.Status(status))
    }

    private class FakeInventory(var onDisk: TorModuleOnDisk = TorModuleOnDisk.Present) : TorModuleInventory {
        override val pinnedSize: Long = 7_500_000
        override fun inspect() = onDisk
        override fun removeAll() = true
    }

    private class RecordingStarter(var failWith: Exception? = null) : TorStarter {
        var starts = 0
        override fun start() {
            failWith?.let { throw it }
            starts++
        }
    }

    private val link = FakeLink()
    private val inventory = FakeInventory()
    private val starter = RecordingStarter()
    private val visible = MutableStateFlow(true)
    private val background = MutableStateFlow(false)
    private val keeper = TorKeeper(starter, visible, background, idleAfter = 2.minutes)
    private val controller = RouteController(RouteMode.Tor)
    private val route = TorRoute(link, keeper, inventory, scope, io = dispatcher, bootstrapTimeout = 90.seconds)

    private val closedStarting = RouteState.Blocked(RouteBlock.Starting(null))
    private val pid = 4242

    private fun assertClosed() {
        assertFailsWith<RouteBlockedException> { controller.check() }
        assertEquals(RouteProxy.Socks(RouteProxy.Loopback, RouteProxy.ClosedPort), controller.proxyFor(), "a closed gate points at the closed port, never at the system")
    }



    @Test
    fun itIsTheTorEngineAndIsAvailableOnThisBuild() {
        assertEquals(RouteMode.Tor, route.mode)
        assertEquals(RouteAvailability.Available, route.availability)
    }



    @Test
    fun withoutTheModuleNothingIsStartedAndTheReasonIsSaid() = runTest(dispatcher) {
        for (onDisk in listOf(TorModuleOnDisk.Absent, TorModuleOnDisk.Outdated, TorModuleOnDisk.UnsupportedPhone)) {
            inventory.onDisk = onDisk
            val fresh = RouteController(RouteMode.Tor)
            route.start(fresh)
            runCurrent()
            assertEquals(RouteState.Blocked(RouteBlock.ModuleMissing), fresh.state.value, "$onDisk")
        }
        assertEquals(0, starter.starts)
        assertEquals(0, link.connects)
    }

    @Test
    fun aDamagedModuleIsInvalidAndNothingIsStarted() = runTest(dispatcher) {
        inventory.onDisk = TorModuleOnDisk.Damaged
        route.start(controller)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.ModuleInvalid), controller.state.value)
        assertEquals(0, starter.starts)
    }



    @Test
    fun startReturnsAtOnceWithTheGateClosedAndTheServiceIsStartedByTheKeeper() = runTest(dispatcher) {
        route.start(controller)
        assertEquals(closedStarting, controller.state.value, "start only reports Starting; it does not wait for tor")
        assertClosed()
        runCurrent()
        assertEquals(1, starter.starts)
        assertEquals(1, link.connects)
        assertEquals(closedStarting, controller.state.value)
    }

    @Test
    fun theProgressOfTorIsReportedAndTheGateStaysClosed() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Starting(45, pid))
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Starting(45)), controller.state.value)
        assertClosed()
        link.say(TorStatus.Starting(null, pid))
        runCurrent()
        assertEquals(closedStarting, controller.state.value)
    }

    @Test
    fun onlyTheReadyStatusWithAPortOpensTheGateOnThatPort() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Starting(100, pid))
        runCurrent()
        assertClosed()
        link.say(TorStatus.Ready(37201, 37202, pid))
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        controller.check()
        assertEquals(RouteProxy.Socks("127.0.0.1", 37201), controller.proxyFor())
        assertEquals(37202, route.httpTunnelPort.value)
    }

    @Test
    fun aLateStartingStatusDoesNotCloseAGateThatIsOpen() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        link.say(TorStatus.Starting(12, pid))
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        assertNull(route.httpTunnelPort.value)
    }



    @Test
    fun startedInTheBackgroundItWaitsClosedAndStartsTheServiceWhenTheAppIsSeen() = runTest(dispatcher) {
        visible.value = false
        route.start(controller)
        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(0, starter.starts, "a worker or a cold start in the background never starts the service")
        assertEquals(0, link.connects)
        assertEquals(closedStarting, controller.state.value)
        assertClosed()
        visible.value = true
        runCurrent()
        assertEquals(1, starter.starts)
        assertEquals(1, link.connects)
    }

    @Test
    fun theBootstrapTimeoutDoesNotRunWhileTheServiceWaitsForTheAppToBeSeen() = runTest(dispatcher) {
        visible.value = false
        route.start(controller)
        advanceTimeBy(10.minutes)
        runCurrent()
        assertEquals(closedStarting, controller.state.value, "waiting in the background is not a failure")
    }

    @Test
    fun aRefusalOfThePlatformToStartTheServiceIsFailureWithItsOwnReasonAndNothingGoesOut() = runTest(dispatcher) {
        starter.failWith = IllegalStateException("not allowed")
        route.start(controller)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorStartRefused)), controller.state.value)
        assertEquals(0, link.connects)
        assertClosed()
    }



    @Test
    fun noReadyWithinNinetySecondsIsATimeoutAndTorIsEnded() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Starting(30, pid))
        advanceTimeBy(89.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Starting(30)), controller.state.value)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorTimeout)), controller.state.value)
        assertEquals(1, link.ends, "a Tor that cannot bootstrap is not left running in the background")
        assertClosed()
    }

    @Test
    fun readyJustInTimeIsNotATimeoutAndNeverBecomesOne() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        advanceTimeBy(89.seconds)
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        advanceTimeBy(30.minutes)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value, "the timeout is for the bootstrap only")
        assertEquals(0, link.ends)
    }



    @Test
    fun theServiceGivingUpIsReportedWithTheReasonOfItsCode() = runTest(dispatcher) {
        val cases = mapOf(
            TorFailure.ModuleMissing to RouteBlock.ModuleMissing,
            TorFailure.ModuleInvalid to RouteBlock.ModuleInvalid,
            TorFailure.LinkFailed to RouteBlock.Failed(RouteFailure.TorStopped),
            TorFailure.NoListener to RouteBlock.Failed(RouteFailure.TorStopped),
            TorFailure.RunnerStopped to RouteBlock.Failed(RouteFailure.TorStopped),
            TorFailure.Unknown to RouteBlock.Failed(RouteFailure.TorStopped),
        )
        for ((failure, block) in cases) {
            val fresh = RouteController(RouteMode.Tor)
            val own = FakeLink()
            val each = TorRoute(own, keeper, inventory, scope, io = dispatcher)
            each.start(fresh)
            runCurrent()
            own.say(TorStatus.Failed(failure, pid))
            runCurrent()
            assertEquals(RouteState.Blocked(block), fresh.state.value, "$failure")
            assertEquals(1, own.ends, "$failure: the process is ended after a failure")
            assertFailsWith<RouteBlockedException> { fresh.check() }
        }
    }

    @Test
    fun theProcessDyingBeforeReadyIsAFailure() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorLinkEvent.Gone)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorStopped)), controller.state.value)
        assertClosed()
    }

    @Test
    fun theProcessDyingWhileReadyClosesTheGateAtOnceAndDoesNotComeBackBySelf() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, 9151, pid))
        runCurrent()
        controller.check()
        link.say(TorLinkEvent.Gone)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorStopped)), controller.state.value)
        assertClosed()
        advanceTimeBy(30.minutes)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorStopped)), controller.state.value, "no automatic restart: retry is the person's")
        assertEquals(1, starter.starts)
    }

    @Test
    fun aRefusedBindIsAFailureNotAReadyGate() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorLinkEvent.Refused)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
        assertClosed()
    }

    @Test
    fun aLinkThatThrowsIsAFailureAndNothingEscapesIntoTheScope() = runTest(dispatcher) {
        val broken = object : TorLink {
            override fun connect(): Flow<TorLinkEvent> = flow { error("boom with a secret address 10.1.2.3") }
            override suspend fun end() = Unit
        }
        TorRoute(broken, keeper, inventory, scope, io = dispatcher).start(controller)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
        assertTrue(escaped.isEmpty(), "nothing escaped into the application scope: $escaped")
    }



    @Test
    fun stopEndsTheProcessAndLateEventsChangeNothing() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        val before = controller.state.value
        val old = link.script
        route.stop()
        assertEquals(1, link.ends)
        assertFalse(link.connected, "the bound flow is cancelled: the link is unbound")
        old.trySend(TorLinkEvent.Status(TorStatus.Starting(5, pid)))
        old.trySend(TorLinkEvent.Gone)
        runCurrent()
        assertEquals(before, controller.state.value, "after stop the engine reports nothing more (the switcher owns the state now)")
        assertNull(route.httpTunnelPort.value)
    }

    @Test
    fun stopWithoutAnythingRunningStillEndsTheProcessSideSafely() = runTest(dispatcher) {
        route.stop()
        assertEquals(1, link.ends)
    }

    @Test
    fun startingAgainReplacesTheRunBeforeIt() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        route.stop()
        route.start(controller)
        runCurrent()
        assertEquals(2, starter.starts)
        assertEquals(2, link.connects)
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun aStrayProcessOfAnOffRouteIsEnded() = runTest(dispatcher) {
        route.reapStray()
        assertEquals(1, link.ends)
    }



    @Test
    fun anAppLeftForTwoMinutesWithNothingToPollStopsTorAndKeepsTheGateClosed() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        visible.value = false
        advanceTimeBy(2.minutes - 1.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(1, link.ends, "Tor is stopped after two minutes in the background")
        assertEquals(closedStarting, controller.state.value, "the route stays Tor, closed: nothing goes direct")
        assertNull(route.httpTunnelPort.value)
        assertFalse(link.connected, "the link is unbound after the idle stop")
        assertClosed()
        assertEquals(1, starter.starts, "and it is not started again while the app is not visible")
        advanceTimeBy(30.minutes)
        runCurrent()
        assertEquals(1, starter.starts)
    }

    @Test
    fun theGateIsClosedBeforeTheIdleStopHasEndedTheProcess() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        controller.check()
        link.endGate = CompletableDeferred()
        visible.value = false
        advanceTimeBy(2.minutes + 1.seconds)
        runCurrent()
        assertEquals(1, link.ends, "the stop has begun and is waiting for the process to go")
        assertEquals(closedStarting, controller.state.value, "the gate is already closed while the process still runs")
        assertClosed()
        link.endGate!!.complete(Unit)
        runCurrent()
    }

    @Test
    fun aTorProcessFoundByAnAppStartedInTheBackgroundIsEndedAfterTheIdleTimeAndNothingIsStarted() = runTest(dispatcher) {
        visible.value = false
        route.start(controller)
        runCurrent()
        advanceTimeBy(2.minutes - 1.seconds)
        runCurrent()
        assertEquals(0, link.ends)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(1, link.ends, "the stray process and its notification are let go")
        assertEquals(0, starter.starts)
        assertClosed()
        visible.value = true
        runCurrent()
        assertEquals(1, starter.starts, "and it starts when the app is seen")
    }

    @Test
    fun aFailureOfTheRunEndsTheProcessItStarted() = runTest(dispatcher) {
        val broken = object : TorLink {
            var ends = 0
            override fun connect(): Flow<TorLinkEvent> = flow { error("boom") }
            override suspend fun end() {
                ends++
            }
        }
        TorRoute(broken, keeper, inventory, scope, io = dispatcher).start(controller)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
        assertEquals(1, broken.ends, "the service that was started is stopped again")
    }

    @Test
    fun theRunnerStoppingWhileReadyClosesTheGateAndEndsTheProcess() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, 9151, pid))
        runCurrent()
        link.say(TorStatus.Failed(TorFailure.RunnerStopped, pid))
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorStopped)), controller.state.value)
        assertEquals(1, link.ends)
        assertFalse(link.connected)
        assertNull(route.httpTunnelPort.value)
        assertClosed()
    }

    @Test
    fun startingAgainWithoutAStopReplacesTheRunAndUnbindsTheOldLink() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        route.start(controller)
        runCurrent()
        assertEquals(2, link.connects)
        assertEquals(2, starter.starts)
        assertTrue(link.connected, "exactly the new run is bound")
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun stopWhileWaitingForTheAppToBeSeenStartsNothingLater() = runTest(dispatcher) {
        visible.value = false
        route.start(controller)
        runCurrent()
        route.stop()
        visible.value = true
        runCurrent()
        assertEquals(0, starter.starts)
        assertEquals(0, link.connects)
    }

    @Test
    fun theAppComingBackAfterTheStopStartsTorAgain() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        visible.value = false
        advanceTimeBy(3.minutes)
        runCurrent()
        assertEquals(1, link.ends)
        visible.value = true
        runCurrent()
        assertEquals(2, starter.starts)
        assertEquals(2, link.connects)
        link.say(TorStatus.Ready(9444, null, pid + 1))
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        assertEquals(RouteProxy.Socks("127.0.0.1", 9444), controller.proxyFor(), "the new process's own port")
    }

    @Test
    fun withMessageNotificationsOnTorStaysUpInTheBackground() = runTest(dispatcher) {
        background.value = true
        route.start(controller)
        runCurrent()
        link.say(TorStatus.Ready(9150, null, pid))
        runCurrent()
        visible.value = false
        advanceTimeBy((6 * 60).minutes)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        assertEquals(0, link.ends)
    }

    @Test
    fun theBootstrapTimeoutOfNinetySecondsComesBeforeTheIdleStopOfTwoMinutes() = runTest(dispatcher) {
        route.start(controller)
        runCurrent()
        visible.value = false
        advanceTimeBy(95.seconds)
        runCurrent()

        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.TorTimeout)), controller.state.value)
        assertEquals(1, link.ends)
    }
}
