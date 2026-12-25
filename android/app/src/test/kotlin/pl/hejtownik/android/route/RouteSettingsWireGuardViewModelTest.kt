package pl.hejtownik.android.route

import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.route.wg.FakeTunnelBackend
import pl.hejtownik.android.route.wg.MapSecretStore
import pl.hejtownik.android.route.wg.TunnelStats
import pl.hejtownik.android.route.wg.WgConfigStore
import pl.hejtownik.android.route.wg.WgFixtures
import pl.hejtownik.android.route.wg.WgImportUi
import pl.hejtownik.android.route.wg.WgRejectKind
import pl.hejtownik.android.route.wg.WgSetup
import pl.hejtownik.android.route.wg.WireGuardRoute
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSettingsWireGuardViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private val secrets = MapSecretStore()
    private val backend = FakeTunnelBackend()
    private val epoch = 1_700_000_000_000L

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private val wireGuard = WireGuardRoute(backend, WgConfigStore(secrets), scope, clock = { epoch + dispatcher.scheduler.currentTime })

    private fun viewModel(controller: RouteController) = RouteSettingsViewModel(RouteSwitcher(controller, defaultRouteEngines(wireGuard), scope), wireGuard)

    @Test
    fun withNothingImportedWireGuardCannotBeChosenAndTheSetupSaysSo() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        advanceUntilIdle()
        assertEquals(WgSetup.None, vm.state.value.wgSetup)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoConfig), vm.state.value.wireGuard)
        assertEquals(RouteChange.Unavailable(RouteUnavailable.NoConfig), vm.select(RouteMode.WireGuard))
    }

    @Test
    fun aGoodConfigurationIsPreviewedWithoutBeingKeptAndThenSavedOnConfirm() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.importText(WgFixtures.text)
        advanceUntilIdle()
        assertEquals(WgImportUi.Preview(WgFixtures.config().summary), vm.state.value.wgImport)
        assertEquals(emptyMap(), secrets.values, "a preview keeps nothing")
        assertFalse(WgFixtures.privateKey in vm.state.value.toString(), "the state of the screen never holds the private key")

        vm.confirmImport()
        advanceUntilIdle()
        assertNull(vm.state.value.wgImport)
        assertEquals(WgSetup.Saved(WgFixtures.config().summary), vm.state.value.wgSetup)
        assertEquals(RouteAvailability.Available, vm.state.value.wireGuard)
        assertEquals(setOf(WgConfigStore.KEY), secrets.values.keys)
    }

    @Test
    fun aRefusedConfigurationShowsWhichRuleItBrokeAndKeepsNothing() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.importText(WgFixtures.text.replace("PublicKey", "PostUp = x\nPublicKey"))
        advanceUntilIdle()
        val shown = assertIs<WgImportUi.Rejected>(vm.state.value.wgImport)
        assertEquals(WgRejectKind.Script, shown.reject.kind)
        vm.confirmImport()
        advanceUntilIdle()
        assertEquals(emptyMap(), secrets.values)
        vm.cancelImport()
        advanceUntilIdle()
        assertNull(vm.state.value.wgImport)
    }

    @Test
    fun cancellingThePreviewForgetsTheConfigurationSoAConfirmAfterwardsSavesNothing() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.importText(WgFixtures.text)
        advanceUntilIdle()
        vm.cancelImport()
        vm.confirmImport()
        advanceUntilIdle()
        assertEquals(emptyMap(), secrets.values)
    }

    @Test
    fun aSaveThatDidNotReachTheStoreIsSaidSoAndNothingLooksSaved() = runTest(dispatcher) {
        val dropping = object : pl.hejtownik.core.auth.SecretStore {
            override suspend fun read(key: String): String? = null
            override suspend fun write(key: String, value: String) = Unit
            override suspend fun remove(key: String) = Unit
        }
        val route = WireGuardRoute(backend, WgConfigStore(dropping), scope)
        val vm = RouteSettingsViewModel(RouteSwitcher(RouteController(RouteMode.Off), defaultRouteEngines(route), scope), route)
        vm.importText(WgFixtures.text)
        vm.confirmImport()
        advanceUntilIdle()
        assertEquals(WgImportUi.NotSaved, vm.state.value.wgImport)
        assertEquals(WgSetup.None, vm.state.value.wgSetup)
    }

    @Test
    fun savingANewConfigurationWhileWireGuardIsOnRestartsTheTunnelWithIt() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.importText(WgFixtures.text)
        vm.confirmImport()
        advanceUntilIdle()
        backend.onPoke = { backend.stats = TunnelStats(epoch + dispatcher.scheduler.currentTime, 1, 1) }
        vm.select(RouteMode.WireGuard)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
        val ups = backend.calls.count { it == "up" }

        vm.importText(WgFixtures.text.replace("vpn.example.test", "other.example.test"))
        vm.confirmImport()
        advanceTimeBy(5.seconds)
        runCurrent()
        assertTrue(backend.calls.count { it == "up" } > ups, "the engine was started again with the new configuration")
        assertEquals("other.example.test:51820", (vm.state.value.wgSetup as WgSetup.Saved).summary.endpoint)
    }

    @Test
    fun deletingTheConfigurationOfTheActiveModeSwitchesToOffFirstAndThenDeletes() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.importText(WgFixtures.text)
        vm.confirmImport()
        advanceUntilIdle()
        backend.onPoke = { backend.stats = TunnelStats(epoch + dispatcher.scheduler.currentTime, 1, 1) }
        vm.select(RouteMode.WireGuard)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)

        vm.deleteWireGuard()
        advanceUntilIdle()
        assertEquals(RouteMode.Off, controller.mode)
        assertEquals(RouteState.Off, controller.state.value)
        assertFalse(backend.isUp.value, "the tunnel is down")
        assertEquals(emptyMap(), secrets.values)
        assertEquals(WgSetup.None, vm.state.value.wgSetup)
    }

    @Test
    fun deletingWhileAnotherModeIsInForceDoesNotTouchTheRoute() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val vm = viewModel(controller)
        vm.importText(WgFixtures.text)
        vm.confirmImport()
        advanceUntilIdle()
        vm.deleteWireGuard()
        advanceUntilIdle()
        assertEquals(RouteMode.Tor, controller.mode, "removing a WireGuard configuration is not a reason to leave Tor")
        assertEquals(emptyMap(), secrets.values)
    }

    @Test
    fun consentIsAskedFromTheEngineAndAGrantRestartsItWhileADenialChangesNothing() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.importText(WgFixtures.text)
        vm.confirmImport()
        advanceUntilIdle()
        backend.consent = Intent()
        vm.select(RouteMode.WireGuard)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.ConsentNeeded), controller.state.value)
        assertTrue(vm.consentIntent() != null)

        vm.onConsentResult(granted = false)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.ConsentNeeded), controller.state.value, "a refusal leaves the gate as it was")
        assertEquals(emptyList(), backend.calls)

        backend.consent = null
        backend.onPoke = { backend.stats = TunnelStats(epoch + dispatcher.scheduler.currentTime, 1, 1) }
        vm.onConsentResult(granted = true)
        advanceTimeBy(3.seconds)
        runCurrent()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun theCheckShowsTheHandshakeAndIsDroppedWhenTheModeChanges() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.importText(WgFixtures.text)
        vm.confirmImport()
        advanceUntilIdle()
        backend.onPoke = { backend.stats = TunnelStats(epoch + dispatcher.scheduler.currentTime, 1_000, 2_000) }
        vm.select(RouteMode.WireGuard)
        advanceTimeBy(2.seconds)
        runCurrent()
        vm.check()
        advanceUntilIdle()
        val result = assertIs<RouteCheck.Handshake>(vm.state.value.checkResult)
        assertEquals(1_000, result.rxBytes)
        assertTrue(vm.state.value.checkAsked)
        vm.disable()
        advanceUntilIdle()
        assertNull(vm.state.value.checkResult)
        assertFalse(vm.state.value.checkAsked)
    }
}
