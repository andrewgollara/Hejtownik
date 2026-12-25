package pl.hejtownik.android.route

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSwitcherTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private class ScriptedEngine(override val mode: RouteMode, override val availability: RouteAvailability = RouteAvailability.Available) : RouteEngine {
        val calls = mutableListOf<String>()
        var holdStop: CompletableDeferred<Unit>? = null
        var failStart = false

        override suspend fun start(controller: RouteController) {
            calls += "start"
            if (failStart) error("boom")
            controller.report(mode, RouteBlock.Starting(10))
        }

        override suspend fun stop() {
            calls += "stop"
            holdStop?.await()
        }

        var reaped = 0
        var failReap = false
        var holdReap: CompletableDeferred<Unit>? = null

        override suspend fun reapStray() {
            reaped++
            holdReap?.await()
            if (failReap) error("boom")
        }

        var checkResult: RouteCheck = RouteCheck.NotAvailable

        override suspend fun check(): RouteCheck = checkResult
    }

    private fun switcher(
        controller: RouteController?,
        vararg engines: RouteEngine,
    ) = RouteSwitcher(controller, engines.toList(), scope)

    private fun placeholders() = listOf(NotYetEngine(RouteMode.Tor), NotYetEngine(RouteMode.WireGuard))



    @Test
    fun theStandInIsUnavailableAndNeverReportsReady() = runTest(dispatcher) {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard)) {
            val engine = NotYetEngine(mode)
            assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), engine.availability)
            val controller = RouteController(mode)
            engine.start(controller)
            assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable)), controller.state.value, "$mode")
            assertFailsWith<RouteBlockedException> { controller.check() }
        }
    }



    @Test
    fun aModeWhoseEngineIsNotThereIsRefusedAndTheGateStaysAsItWas() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val switcher = switcher(controller, *placeholders().toTypedArray())
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard)) {
            assertEquals(RouteChange.Unavailable(RouteUnavailable.NotInThisVersion), switcher.select(mode), "$mode")
        }
        advanceUntilIdle()
        assertEquals(RouteMode.Off, controller.mode)
        assertEquals(RouteState.Off, controller.state.value)
        controller.check()
    }

    @Test
    fun aModeWithNoEngineAtAllIsRefusedToo() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        assertEquals(RouteChange.Unavailable(RouteUnavailable.NotInThisVersion), switcher(controller).select(RouteMode.Tor))
        assertEquals(RouteMode.Off, controller.mode)
    }

    @Test
    fun withoutAControllerNothingCanBeSwitched() = runTest(dispatcher) {
        val switcher = switcher(null, ScriptedEngine(RouteMode.Tor))
        assertEquals(RouteChange.NoControl, switcher.select(RouteMode.Tor))
        assertEquals(RoutePolicy.Off, switcher.policy)
    }

    @Test
    fun offIsAlwaysAvailable() = runTest(dispatcher) {
        assertEquals(RouteAvailability.Available, switcher(RouteController(RouteMode.Off)).availability(RouteMode.Off))
    }



    @Test
    fun anAvailableModeClosesTheGateStopsNothingAndLetsTheEngineSpeak() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val tor = ScriptedEngine(RouteMode.Tor)
        val switcher = switcher(controller, tor)

        assertEquals(RouteChange.Accepted, switcher.select(RouteMode.Tor))
        advanceUntilIdle()

        assertEquals(RouteMode.Tor, controller.mode)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(10)), controller.state.value, "only the engine's own report counts, nothing is ready by itself")
        assertEquals(listOf("start"), tor.calls)
        assertFailsWith<RouteBlockedException> { controller.check() }
    }

    @Test
    fun theGateIsClosedWhileTheOldEngineIsStillStopping() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        controller.reportReady(RouteMode.Tor, 9050)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.holdStop = CompletableDeferred() }
        val wireguard = ScriptedEngine(RouteMode.WireGuard)
        val switcher = switcher(controller, tor, wireguard)

        assertEquals(RouteChange.Accepted, switcher.select(RouteMode.WireGuard))
        runCurrent()

        assertEquals(RouteState.Blocked(RouteBlock.Switching), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
        assertEquals(emptyList(), wireguard.calls, "the new engine waits for the old one to be gone")

        tor.holdStop!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("stop"), tor.calls)
        assertEquals(listOf("start"), wireguard.calls)
        assertEquals(RouteMode.WireGuard, controller.mode)
    }

    @Test
    fun theLastWordWinsWhenTheOldEngineIsSlowToStop() = runTest(dispatcher) {

        val controller = RouteController(RouteMode.Tor)
        controller.reportReady(RouteMode.Tor, 9050)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.holdStop = CompletableDeferred() }
        val seen = mutableListOf<RouteState>()
        val watcher = scope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.state.collect { seen += it } }
        val switcher = switcher(controller, tor)

        assertEquals(RouteChange.Accepted, switcher.disable())
        runCurrent()
        assertEquals(RouteChange.Accepted, switcher.select(RouteMode.Tor), "the mode in force is still Tor, but the person's last word is not")
        tor.holdStop!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(RouteMode.Tor, controller.mode)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(10)), controller.state.value)
        assertEquals(listOf("stop", "start"), tor.calls)
        assertTrue(RouteState.Off !in seen, "the gate opened as Off on the way: $seen")
        watcher.cancel()
    }

    @Test
    fun aSecondTapOnOffWhileTheFirstIsStillRunningIsAlreadyThere() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        controller.reportReady(RouteMode.Tor, 9050)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.holdStop = CompletableDeferred() }
        val switcher = switcher(controller, tor)
        switcher.disable()
        runCurrent()
        assertEquals(RouteChange.AlreadyThere, switcher.disable(), "Off is what was asked for already")
        tor.holdStop!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(RouteState.Off, controller.state.value)
    }

    @Test
    fun selectingTheModeAlreadyInForceDoesNothing() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        controller.reportReady(RouteMode.Tor, 9050)
        val tor = ScriptedEngine(RouteMode.Tor)
        assertEquals(RouteChange.AlreadyThere, switcher(controller, tor).select(RouteMode.Tor))
        advanceUntilIdle()
        assertEquals(RouteState.Ready, controller.state.value)
        assertEquals(emptyList(), tor.calls)
    }

    @Test
    fun offIsReachedFromAnyStateEvenFromAModeThatCouldNotStart() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val switcher = switcher(controller, *placeholders().toTypedArray())
        switcher.resume()
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable)), controller.state.value)

        assertEquals(RouteChange.Accepted, switcher.disable())
        advanceUntilIdle()

        assertEquals(RouteMode.Off, controller.mode)
        assertEquals(RouteState.Off, controller.state.value)
        controller.check()
    }

    @Test
    fun offWhenAlreadyOffIsAlreadyThere() = runTest(dispatcher) {
        assertEquals(RouteChange.AlreadyThere, switcher(RouteController(RouteMode.Off)).disable())
    }

    @Test
    fun anEngineThatThrowsOnStartLeavesTheGateClosedWithAFailure() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.failStart = true }
        switcher(controller, tor).select(RouteMode.Tor)
        advanceUntilIdle()
        assertEquals(RouteMode.Tor, controller.mode, "the app does not drift back to Off by itself (spec 6)")
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
    }

    @Test
    fun anOldEngineThatThrowsOnStopDoesNotLeaveTheSwitchHanging() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val tor = object : RouteEngine {
            override val mode = RouteMode.Tor
            override val availability = RouteAvailability.Available
            override suspend fun start(controller: RouteController) = Unit
            override suspend fun stop() = error("boom")
        }
        switcher(controller, tor).disable()
        advanceUntilIdle()
        assertEquals(RouteState.Off, controller.state.value)
    }



    @Test
    fun resumeStartsTheEngineOfThePersistedMode() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.WireGuard)
        val wireguard = ScriptedEngine(RouteMode.WireGuard)
        switcher(controller, wireguard).resume()
        advanceUntilIdle()
        assertEquals(listOf("start"), wireguard.calls)
    }

    @Test
    fun resumeWithModeOffTouchesNothing() = runTest(dispatcher) {
        val tor = ScriptedEngine(RouteMode.Tor)
        switcher(RouteController(RouteMode.Off), tor).resume()
        advanceUntilIdle()
        assertEquals(emptyList(), tor.calls)
    }

    @Test
    fun resumeWithModeOffEndsWhatAnEngineMayHaveLeftBehind() = runTest(dispatcher) {

        val tor = ScriptedEngine(RouteMode.Tor)
        val wireguard = ScriptedEngine(RouteMode.WireGuard)
        switcher(RouteController(RouteMode.Off), tor, wireguard).resume()
        advanceUntilIdle()
        assertEquals(1, tor.reaped)
        assertEquals(1, wireguard.reaped)
        assertEquals(emptyList(), tor.calls + wireguard.calls, "reaping is not starting or stopping")
    }

    @Test
    fun aTorTappedWhileAStrayIsBeingReapedWaitsForTheReapAndIsThenStarted() = runTest(dispatcher) {
        val tor = ScriptedEngine(RouteMode.Tor)
        tor.holdReap = CompletableDeferred()
        val controller = RouteController(RouteMode.Off)
        val switcher = switcher(controller, tor, ScriptedEngine(RouteMode.WireGuard))
        switcher.resume()
        runCurrent()
        assertEquals(1, tor.reaped)
        switcher.select(RouteMode.Tor)
        runCurrent()
        assertEquals(emptyList(), tor.calls, "the new start must not run while the stray is still being ended")
        tor.holdReap!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("start"), tor.calls)
        assertEquals(1, tor.reaped, "the engine just started is not reaped")
    }

    @Test
    fun resumeReapsTheEnginesOfTheOtherModesButNotTheOneItStarts() = runTest(dispatcher) {
        val tor = ScriptedEngine(RouteMode.Tor)
        val wireguard = ScriptedEngine(RouteMode.WireGuard)
        switcher(RouteController(RouteMode.WireGuard), tor, wireguard).resume()
        advanceUntilIdle()
        assertEquals(1, tor.reaped)
        assertEquals(0, wireguard.reaped)
        assertEquals(listOf("start"), wireguard.calls)
    }

    @Test
    fun anEngineThatFailsToReapNeitherStopsTheStartNorEscapes() = runTest(dispatcher) {
        val tor = ScriptedEngine(RouteMode.Tor).apply { failReap = true }
        val wireguard = ScriptedEngine(RouteMode.WireGuard)
        switcher(RouteController(RouteMode.WireGuard), tor, wireguard).resume()
        advanceUntilIdle()
        assertEquals(listOf("start"), wireguard.calls)
    }

    @Test
    fun resumeOfAModeWithNoEngineSaysNotAvailableInsteadOfWaitingForever() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        switcher(controller).resume()
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable)), controller.state.value)
    }

    @Test
    fun retryRestartsTheEngineOfTheCurrentModeAndNeverOpensTheGateBySelf() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val tor = ScriptedEngine(RouteMode.Tor)
        val switcher = switcher(controller, tor)
        controller.report(RouteMode.Tor, RouteBlock.Failed("x"))

        switcher.retry()
        advanceUntilIdle()

        assertEquals(listOf("stop", "start"), tor.calls)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(10)), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
    }

    @Test
    fun aStoreThatCannotWriteTheModeDoesNotCrashAndLeavesTheGateClosed() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off) { error("disk full") }
        val tor = ScriptedEngine(RouteMode.Tor)
        assertEquals(RouteChange.Accepted, switcher(controller, tor).select(RouteMode.Tor))
        advanceUntilIdle()
        assertEquals(RouteMode.Tor, controller.mode)
        assertFailsWith<RouteBlockedException> { controller.check() }
    }

    @Test
    fun retryWhoseEngineThrowsOnStartEndsBlockedWithAFailure() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.failStart = true }
        switcher(controller, tor).retry()
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
    }

    @Test
    fun retryFromReadyClosesTheGateBeforeTheEngineIsStopped() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        controller.reportReady(RouteMode.Tor, 9050)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.holdStop = CompletableDeferred() }
        switcher(controller, tor).retry()
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), controller.state.value, "closed while the engine is still stopping")
        assertFailsWith<RouteBlockedException> { controller.check() }
        tor.holdStop!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("stop", "start"), tor.calls)
    }

    @Test
    fun retryBehindAQueuedOffDoesNotRestartTheEngineOnlyToStopItAgain() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val tor = ScriptedEngine(RouteMode.Tor)
        val switcher = switcher(controller, tor)
        switcher.disable()
        switcher.retry()
        advanceUntilIdle()
        assertEquals(listOf("stop"), tor.calls)
        assertEquals(RouteState.Off, controller.state.value)
    }

    @Test
    fun aChangeFromOneEngineThroughAnotherToOffNeverOpensTheGateOnTheWay() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        controller.reportReady(RouteMode.Tor, 9050)
        val tor = ScriptedEngine(RouteMode.Tor).also { it.holdStop = CompletableDeferred() }
        val wireguard = ScriptedEngine(RouteMode.WireGuard)
        val seen = mutableListOf<RouteState>()
        val watcher = scope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.state.collect { seen += it } }
        val switcher = switcher(controller, tor, wireguard)
        switcher.select(RouteMode.WireGuard)
        runCurrent()
        switcher.disable()
        tor.holdStop!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(RouteState.Off, controller.state.value)
        assertEquals(emptyList(), wireguard.calls, "the engine that was never wanted is never started")
        assertEquals(1, seen.count { it == RouteState.Off }, "Off appears once, at the end: $seen")
        watcher.cancel()
    }

    @Test
    fun retryWithModeOffDoesNothing() = runTest(dispatcher) {
        val tor = ScriptedEngine(RouteMode.Tor)
        switcher(RouteController(RouteMode.Off), tor).retry()
        advanceUntilIdle()
        assertEquals(emptyList(), tor.calls)
    }



    @Test
    fun theViewFollowsModeAndState() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        assertEquals(RouteView(RouteMode.Tor, RouteState.Blocked(RouteBlock.Starting(null))), controller.view().first())
        controller.reportReady(RouteMode.Tor, 9050)
        assertEquals(RouteView(RouteMode.Tor, RouteState.Ready), controller.view().first())
        assertIs<RouteView>(RoutePolicy.Off.view().first())
        assertTrue(RoutePolicy.Off.view().first().state == RouteState.Off)
    }



    @Test
    fun theCheckAsksTheEngineOfTheModeAndAModeWithoutAnEngineHasNothingToSay() = runTest(dispatcher) {
        val engine = ScriptedEngine(RouteMode.WireGuard).apply { checkResult = RouteCheck.Handshake(ageSeconds = 3, rxBytes = 1, txBytes = 2) }
        val switcher = switcher(RouteController(RouteMode.Off), engine)
        assertEquals(RouteCheck.Handshake(3, 1, 2), switcher.check(RouteMode.WireGuard))
        assertEquals(RouteCheck.NotAvailable, switcher.check(RouteMode.Tor))
        assertEquals(RouteCheck.NotAvailable, switcher.check(RouteMode.Off))
        assertEquals(RouteCheck.NotAvailable, NotYetEngine(RouteMode.Tor).check())
    }

    @Test
    fun disableAndThenRunsTheBlockOnlyAfterTheOldEngineHasStoppedAndTheGateIsOff() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.WireGuard)
        val engine = ScriptedEngine(RouteMode.WireGuard).apply { holdStop = CompletableDeferred() }
        val switcher = switcher(controller, engine)
        val seen = mutableListOf<String>()
        assertEquals(RouteChange.Accepted, switcher.disableAndThen { seen += "block:${controller.state.value}:${engine.calls}" })
        runCurrent()
        assertEquals(emptyList(), seen, "the engine is still stopping: the block waits")
        engine.holdStop!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("block:Off:[stop]"), seen)
        assertEquals(RouteMode.Off, controller.mode)
    }

    @Test
    fun disableAndThenWhenAlreadyOffStillRunsTheBlockAndWithoutAControllerNothingRuns() = runTest(dispatcher) {
        val seen = mutableListOf<String>()
        val off = switcher(RouteController(RouteMode.Off), ScriptedEngine(RouteMode.WireGuard))
        assertEquals(RouteChange.AlreadyThere, off.disableAndThen { seen += "ran" })
        advanceUntilIdle()
        assertEquals(listOf("ran"), seen)
        assertEquals(RouteChange.NoControl, switcher(null).disableAndThen { seen += "never" })
        advanceUntilIdle()
        assertEquals(listOf("ran"), seen)
    }

    @Test
    fun aBlockThatThrowsDoesNotBreakTheSwitcher() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.WireGuard)
        val switcher = switcher(controller, ScriptedEngine(RouteMode.WireGuard))
        switcher.disableAndThen { error("boom") }
        advanceUntilIdle()
        assertEquals(RouteState.Off, controller.state.value)
        assertEquals(RouteChange.AlreadyThere, switcher.select(RouteMode.Off))
    }
}
