package pl.hejtownik.android.route.wg

import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteCheck
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteSwitcher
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
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class WireGuardRouteTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private val secrets = MapSecretStore()
    private val store = WgConfigStore(secrets)
    private val backend = FakeTunnelBackend()
    private val epochStart = 1_700_000_000_000L

    @AfterTest
    fun tearDown() = scope.cancel()

    private val foreground = MutableStateFlow(true)

    private fun route(backend: TunnelBackend = this.backend) = WireGuardRoute(
        backend = backend,
        foreground = foreground,
        store = store,
        scope = scope,
        clock = { epochStart + dispatcher.scheduler.currentTime },
        handshakeTimeout = 20.seconds,
        pollInterval = 500.milliseconds,
        pokeInterval = 3.seconds,
    )

    private suspend fun withConfig() = assertTrue(store.save(WgFixtures.config()))

    private val blockedStarting = RouteState.Blocked(RouteBlock.Starting(null))



    @Test
    fun withoutAConfigurationTheModeCannotBeChosenAndStartingReportsWhyAndNeverReady() = runTest(dispatcher) {
        val route = route()
        advanceUntilIdle()
        assertEquals(WgSetup.None, route.setup.value)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoConfig), route.availability)
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NoConfig)), controller.state.value)
        assertEquals(emptyList(), backend.calls, "no tunnel is brought up without a configuration")
    }

    @Test
    fun aSavedConfigurationMakesTheModeAvailableAndShowsItsSummary() = runTest(dispatcher) {
        withConfig()
        val route = route()
        advanceUntilIdle()
        assertEquals(RouteAvailability.Available, route.availability)
        assertEquals(WgSetup.Saved(WgFixtures.config().summary), route.setup.value)
    }

    @Test
    fun aStoredValueThatIsNotValidAnyMoreIsInvalidAndStartingFailsWithItsOwnReason() = runTest(dispatcher) {
        secrets.values[WgConfigStore.KEY] = "[Interface]\nPostUp = true\n"
        val route = route()
        advanceUntilIdle()
        assertEquals(WgSetup.Invalid, route.setup.value)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoConfig), route.availability)
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.InvalidConfig)), controller.state.value)
    }

    @Test
    fun aBuildWithoutATunnelBackendSaysNotInThisVersion() = runTest(dispatcher) {
        withConfig()
        val route = route(FakeTunnelBackend(available = false))
        advanceUntilIdle()
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), route.availability)
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable)), controller.state.value)
    }

    @Test
    fun savingAndDeletingMoveTheSetup() = runTest(dispatcher) {
        val route = route()
        advanceUntilIdle()
        assertTrue(route.save(WgFixtures.config()))
        assertEquals(WgSetup.Saved(WgFixtures.config().summary), route.setup.value)
        route.delete()
        assertEquals(WgSetup.None, route.setup.value)
        assertEquals(emptyMap(), secrets.values)
    }



    @Test
    fun theGateOpensOnlyWhenTheTunnelIsUpAndAHandshakeWasSeen() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        runCurrent()

        assertEquals(listOf("up", "poke"), backend.calls.take(2))
        assertEquals(blockedStarting, controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
        assertEquals(RouteProxy.Socks(RouteProxy.Loopback, RouteProxy.ClosedPort), controller.proxyFor(), "closed means the closed port, never the system route")

        advanceTimeBy(5.seconds)
        runCurrent()
        assertEquals(blockedStarting, controller.state.value, "no handshake yet, still closed after five seconds")

        backend.stats = TunnelStats(lastHandshakeEpochMillis = epochStart + 6_000, rxBytes = 92, txBytes = 148)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        controller.check()
        assertEquals(RouteProxy.System, controller.proxyFor(), "a ready WireGuard route is the system's own: the OS puts the app's UID in the tunnel")
    }

    @Test
    fun theServerBeingKickedUntilItAnswersAndNotMoreOftenThanEveryFewSeconds() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        runCurrent()
        advanceTimeBy(10.seconds)
        runCurrent()
        val pokes = backend.calls.count { it == "poke" }
        assertTrue(pokes in 3..5, "one kick at the start and one every three seconds: $pokes")
        backend.stats = TunnelStats(epochStart + 11_000, 1, 1)
        advanceTimeBy(1.seconds)
        runCurrent()
        val after = backend.calls.count { it == "poke" }
        advanceTimeBy(30.seconds)
        runCurrent()
        assertEquals(after, backend.calls.count { it == "poke" }, "no kicks once the handshake was seen")
    }

    @Test
    fun noHandshakeInTimeIsAFailureThatStaysClosedAndNeverOpens() = runTest(dispatcher) {
        withConfig()
        backend.stats = TunnelStats(lastHandshakeEpochMillis = null, rxBytes = 0, txBytes = 148)
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceTimeBy(25.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.HandshakeTimeout)), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }

        backend.stats = TunnelStats(epochStart + 30_000, 1, 1)
        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.HandshakeTimeout)), controller.state.value)
    }

    @Test
    fun aHandshakeThatPredatesTheStartIsNotAnAnswer() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)

        backend.stats = TunnelStats(epochStart - 10_000, 5, 5)
        route.start(controller)
        advanceTimeBy(5.seconds)
        runCurrent()
        assertEquals(blockedStarting, controller.state.value)
    }

    @Test
    fun theTunnelBeingLostClosesTheGateAtOnceWhetherReadyOrStillWaiting() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        backend.stats = TunnelStats(epochStart + 1, 1, 1)
        route.start(controller)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        backend.dropFromOutside()
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.TunnelDown), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }

        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.TunnelDown), controller.state.value)
    }

    @Test
    fun theTunnelBeingLostBeforeTheHandshakeIsTunnelDownToo() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        runCurrent()
        backend.dropFromOutside()
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.TunnelDown), controller.state.value)
    }



    @Test
    fun withoutTheSystemsConsentNothingIsStartedAndTheReasonIsConsentNeeded() = runTest(dispatcher) {
        withConfig()
        backend.consent = Intent()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.ConsentNeeded), controller.state.value)
        assertEquals(emptyList(), backend.calls, "the tunnel is not touched before the person agreed")
        assertTrue(route.consentIntent() != null, "the screen asks the engine for the dialog to show")
    }

    @Test
    fun aBackendThatRefusesForWantOfConsentIsConsentNeededToo() = runTest(dispatcher) {
        withConfig()
        backend.upFailure = TunnelStartException(TunnelFailure.NotAuthorized)
        val controller = RouteController(RouteMode.WireGuard)
        route().start(controller)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.ConsentNeeded), controller.state.value)
    }

    @Test
    fun everyKindOfFailureHasACodeOfItsOwnAndNeverTheLibrarysText() = runTest(dispatcher) {
        withConfig()
        val expected = mapOf(
            TunnelStartException(TunnelFailure.DnsFailure) to RouteFailure.ServerNotFound,
            TunnelStartException(TunnelFailure.InvalidConfig) to RouteFailure.InvalidConfig,
            TunnelStartException(TunnelFailure.VpnNotStarted) to WgFailure.VpnNotStarted,
            TunnelStartException(TunnelFailure.TunnelNotCreated) to WgFailure.TunnelRefused,
            TunnelStartException(TunnelFailure.ActivationFailed) to WgFailure.TunnelRefused,
            TunnelStartException(TunnelFailure.Other) to RouteFailure.StartFailed,

            IllegalStateException("PrivateKey = SECRETMARKER vpn.example.test") to RouteFailure.StartFailed,
        )
        for ((failure, code) in expected) {
            backend.upFailure = failure
            val controller = RouteController(RouteMode.WireGuard)
            val route = route()
            route.start(controller)
            advanceUntilIdle()
            val state = controller.state.value
            assertEquals(RouteState.Blocked(RouteBlock.Failed(code)), state, "$failure")
            assertFalse("SECRETMARKER" in state.toString() || "vpn.example" in state.toString())
            route.stop()
        }
    }



    @Test
    fun noHandshakeWhileNothingLeftThePhoneIsItsOwnReasonFromOneThatWasSentButNotAnswered() = runTest(dispatcher) {
        withConfig()

        backend.stats = TunnelStats(lastHandshakeEpochMillis = null, rxBytes = 0, txBytes = 0)
        val silent = RouteController(RouteMode.WireGuard)
        route().start(silent)
        advanceTimeBy(25.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(WgFailure.NothingSent)), silent.state.value)


        backend.dropFromOutside()
        backend.stats = TunnelStats(lastHandshakeEpochMillis = null, rxBytes = 0, txBytes = 444)
        val sent = RouteController(RouteMode.WireGuard)
        route().start(sent)
        advanceTimeBy(25.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.HandshakeTimeout)), sent.state.value)
    }

    @Test
    fun countersThatCannotBeReadAtTheTimeoutAreTheServersSideNotNothingSent() = runTest(dispatcher) {
        withConfig()

        for (unreadable in listOf<() -> Unit>({ backend.statsUnreadable = true }, { backend.statsUnreadable = false; backend.statsFailure = IllegalStateException("gone") })) {
            backend.dropFromOutside()
            unreadable()
            val controller = RouteController(RouteMode.WireGuard)
            route().start(controller)
            advanceTimeBy(25.seconds)
            runCurrent()
            assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.HandshakeTimeout)), controller.state.value)
        }
    }

    @Test
    fun theTimeoutIsTwentySecondsAndTheLineSaysSo() {
        assertEquals(20, WgFailure.HANDSHAKE_SECONDS)
    }

    @Test
    fun aStoredConfigurationThatBreaksARuleNamesTheFieldAndNeverTheValue() = runTest(dispatcher) {

        secrets.values[WgConfigStore.KEY] = WgFixtures.text.replace("vpn.example.test:51820", "SECRETMARKER.example.test")
        val route = route()
        advanceUntilIdle()
        assertEquals(WgSetup.Invalid, route.setup.value)
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        val state = controller.state.value
        assertEquals(RouteState.Blocked(RouteBlock.Failed(checkNotNull(WgFailure.invalidField(WgRejectKind.BadEndpoint)))), state)
        assertEquals(WgRejectKind.BadEndpoint, WgFailure.fieldOf(RouteBlock.Failed(WgFailure.invalidField(WgRejectKind.BadEndpoint)!!)))
        assertFalse("SECRETMARKER" in state.toString(), state.toString())
        assertEquals(emptyList(), backend.calls, "a configuration that is not valid never reaches the tunnel")
    }

    @Test
    fun aMissingKeyIsNamedAsMissingAndARuleWithoutAFieldStaysTheGenericInvalidReason() = runTest(dispatcher) {
        secrets.values[WgConfigStore.KEY] = WgFixtures.text.lines().filterNot { it.startsWith("PublicKey") }.joinToString("\n")
        val missing = RouteController(RouteMode.WireGuard)
        route().start(missing)
        assertEquals(RouteState.Blocked(RouteBlock.Failed(checkNotNull(WgFailure.invalidField(WgRejectKind.MissingPublicKey)))), missing.state.value)

        secrets.values[WgConfigStore.KEY] = WgFixtures.text + "\n[Peer]\nPublicKey = ${WgFixtures.publicKey}\n"
        val many = RouteController(RouteMode.WireGuard)
        route().start(many)
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.InvalidConfig)), many.state.value)
    }

    @Test
    fun theFailureCodesOfTheValidatorAreUniqueAndHaveNoValueInThem() {
        val codes = WgRejectKind.entries.mapNotNull { WgFailure.invalidField(it) }
        assertEquals(codes.size, codes.toSet().size)
        for (code in codes) assertTrue(code.all { it.isLetterOrDigit() || it == '_' }, code)
    }



    @Test
    fun stoppingBringsTheTunnelDownAndAStartThatIsStillRunningNeverOpensTheGateAfterwards() = runTest(dispatcher) {
        withConfig()
        val hold = CompletableDeferred<Unit>()
        backend.beforeUp = { hold.await() }
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        runCurrent()
        route.stop()
        hold.complete(Unit)
        backend.stats = TunnelStats(epochStart + 1, 1, 1)
        advanceTimeBy(30.seconds)
        runCurrent()
        assertTrue(backend.calls.contains("down"))
        assertFalse(backend.isUp.value)
        assertTrue(controller.state.value != RouteState.Ready)
    }

    @Test
    fun stoppingWhenNothingWasStartedIsHarmless() = runTest(dispatcher) {
        route().stop()
        assertEquals(listOf("down"), backend.calls)
    }



    @Test
    fun throughTheSwitcherTheModeComesUpOnlyAfterTheHandshake() = runTest(dispatcher) {
        withConfig()
        val route = route()
        advanceUntilIdle()
        val controller = RouteController(RouteMode.Off)
        val switcher = RouteSwitcher(controller, listOf(route), scope)
        backend.onPoke = { backend.stats = TunnelStats(epochStart + dispatcher.scheduler.currentTime, 10, 20) }
        switcher.select(RouteMode.WireGuard)
        runCurrent()
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        switcher.disable()
        advanceUntilIdle()
        assertEquals(RouteState.Off, controller.state.value)
        assertFalse(backend.isUp.value, "turning the mode off takes the tunnel down")
    }

    @Test
    fun throughTheSwitcherAModeWithoutAConfigurationIsRefused() = runTest(dispatcher) {
        val route = route()
        advanceUntilIdle()
        val controller = RouteController(RouteMode.Off)
        val switcher = RouteSwitcher(controller, listOf(route), scope)
        assertEquals(pl.hejtownik.android.route.RouteChange.Unavailable(RouteUnavailable.NoConfig), switcher.select(RouteMode.WireGuard))
        assertEquals(RouteState.Off, controller.state.value)
    }

    @Test
    fun aPersistedWireGuardWithoutAConfigurationStartsBlockedAndStaysBlocked() = runTest(dispatcher) {
        val route = route()
        advanceUntilIdle()
        val controller = RouteController(RouteMode.WireGuard)
        val switcher = RouteSwitcher(controller, listOf(route), scope)
        switcher.resume()
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NoConfig)), controller.state.value)
        assertEquals(RouteMode.WireGuard, controller.mode, "the mode does not drift back to Off by itself")
    }



    @Test
    fun theCheckReportsTheHandshakeAgeAndTheCountersWithoutAnyRequest() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        backend.stats = TunnelStats(epochStart + 1, 1, 1)
        route.start(controller)
        advanceTimeBy(2.seconds)
        runCurrent()
        backend.stats = TunnelStats(lastHandshakeEpochMillis = epochStart + 1_000, rxBytes = 12_345, txBytes = 678)
        advanceTimeBy(40.seconds)
        val callsBefore = backend.calls.toList()
        val result = route.check()
        assertEquals(RouteCheck.Handshake(ageSeconds = (dispatcher.scheduler.currentTime - 1_000) / 1000, rxBytes = 12_345, txBytes = 678), result)
        assertEquals(callsBefore, backend.calls, "the check only reads: it does not poke or send anything")
    }

    @Test
    fun theCheckWithNoHandshakeOrNoTunnelSaysSo() = runTest(dispatcher) {
        withConfig()
        val route = route()
        advanceUntilIdle()
        assertEquals(RouteCheck.TunnelNotUp, route.check())
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        runCurrent()
        assertEquals(RouteCheck.Handshake(ageSeconds = null, rxBytes = 0, txBytes = 0), route.check())
        route.stop()
    }

    @Test
    fun theCheckWithoutAConfigurationSaysTheTunnelIsNotUp() = runTest(dispatcher) {
        val route = route()
        advanceUntilIdle()
        assertEquals(RouteCheck.TunnelNotUp, route.check())
    }



    @Test
    fun aStatsCallThatThrowsIsNoHandshakeYetAndTheTimeoutDecides() = runTest(dispatcher) {
        withConfig()
        backend.statsFailure = IllegalStateException("PrivateKey = SECRETMARKER vpn.example.test")
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceTimeBy(19.seconds)
        runCurrent()
        assertEquals(blockedStarting, controller.state.value, "still waiting, nothing crashed")
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.HandshakeTimeout)), controller.state.value)
        assertFalse("SECRETMARKER" in controller.state.value.toString())
    }

    @Test
    fun aStatsCallThatThrowsOnceAndThenAnswersStillOpensTheGate() = runTest(dispatcher) {
        withConfig()
        backend.statsFailure = IllegalStateException("gone for a moment")
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceTimeBy(2.seconds)
        runCurrent()
        backend.statsFailure = null
        backend.stats = TunnelStats(epochStart + 2_500, 1, 1)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun anythingElseThatThrowsInTheBringUpIsAFailureThatKeepsTheGateClosed() = runTest(dispatcher) {
        withConfig()
        val broken = object : TunnelBackend by backend {
            override val isUp: kotlinx.coroutines.flow.StateFlow<Boolean> get() = throw IllegalStateException("PrivateKey = SECRETMARKER")
        }
        val route = route(broken)
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceTimeBy(30.seconds)
        runCurrent()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.StartFailed)), controller.state.value)
        assertFailsWith<RouteBlockedException> { controller.check() }
    }

    @Test
    fun aTunnelThatWillNotComeDownIsAskedAgainOnceAndTheFailureIsNeverThrownAtTheCaller() = runTest(dispatcher) {
        withConfig()
        backend.downFailures = 1
        val route = route()
        route.start(RouteController(RouteMode.WireGuard))
        runCurrent()
        route.stop()
        assertEquals(2, backend.calls.count { it == "down" })
        assertFalse(backend.isUp.value, "the second try took it down")

        backend.downFailures = 5
        route.stop()
        assertEquals(4, backend.calls.count { it == "down" }, "one retry, then it is left to the system: nothing is thrown")
    }



    @Test
    fun aHandshakeTimeFlooredToTheSecondStillCountsButNotAnOlderOne() = runTest(dispatcher) {
        withConfig()
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        backend.stats = TunnelStats(epochStart - 1_500, 5, 5)
        route.start(controller)
        advanceTimeBy(5.seconds)
        runCurrent()
        assertEquals(blockedStarting, controller.state.value, "1.5 s before the start is an older handshake")
        backend.stats = TunnelStats(epochStart - 900, 5, 5)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value, "a time the library floored to the second is inside the slack")
    }



    @Test
    fun aStartInTheBackgroundBringsNothingUpAndStaysClosedUntilTheAppIsInTheForeground() = runTest(dispatcher) {
        withConfig()
        foreground.value = false
        val route = route()
        val controller = RouteController(RouteMode.WireGuard)
        route.start(controller)
        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(emptyList(), backend.calls, "the VPN service is never started from the background")
        assertEquals(blockedStarting, controller.state.value, "closed, and not a failure: it waits")
        assertFailsWith<RouteBlockedException> { controller.check() }

        foreground.value = true
        runCurrent()
        assertEquals("up", backend.calls.first())
        backend.stats = TunnelStats(epochStart + 60_000 + 1, 1, 1)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun stoppingWhileWaitingForTheForegroundEndsTheWait() = runTest(dispatcher) {
        withConfig()
        foreground.value = false
        val route = route()
        route.start(RouteController(RouteMode.WireGuard))
        runCurrent()
        route.stop()
        foreground.value = true
        advanceTimeBy(10.seconds)
        runCurrent()
        assertFalse("up" in backend.calls, "a wait that was stopped never starts the tunnel later")
    }
}
