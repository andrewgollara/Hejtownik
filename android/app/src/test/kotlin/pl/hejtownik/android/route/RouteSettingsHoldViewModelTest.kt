package pl.hejtownik.android.route

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSettingsHoldViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private class ChoosableEngine(override val mode: RouteMode) : RouteEngine {
        var starts = 0
        override val availability: RouteAvailability = RouteAvailability.Available
        override suspend fun start(controller: RouteController) {
            starts++
        }

        override suspend fun stop() = Unit
    }

    @Test
    fun torCannotBeChosenWhileItIsHeldEvenOverAnEngineThatIsThere() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val tor = ChoosableEngine(RouteMode.Tor)
        val vm = RouteSettingsViewModel(RouteSwitcher(controller, listOf(tor, ChoosableEngine(RouteMode.WireGuard)), scope), offersTor = false)
        advanceUntilIdle()
        assertFalse(vm.state.value.offers(RouteMode.Tor))
        assertEquals(RouteChange.Unavailable(RouteUnavailable.NotInThisVersion), vm.select(RouteMode.Tor))
        advanceUntilIdle()
        assertEquals(RouteMode.Off, controller.mode)
        assertEquals(0, tor.starts, "the engine of Tor was never asked to start")

        assertEquals(RouteChange.Accepted, vm.select(RouteMode.WireGuard))
    }

    @Test
    fun theModuleActionsOfAHeldBuildNeverReachTheManagerEvenWhenItIsARealOne() = runTest(dispatcher) {
        val calls = mutableListOf<String>()
        val installer = object : TorModuleInstaller {
            override fun install(progress: (Long, Long) -> Unit): TorInstallOutcome {
                calls += "install"
                return TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed)
            }

            override fun cancel() {
                calls += "cancel"
            }
        }
        val inventory = object : TorModuleInventory {
            override val pinnedSize: Long = 1000
            override fun inspect() = TorModuleOnDisk.Absent
            override fun removeAll(): Boolean {
                calls += "remove"
                return true
            }
        }
        val controller = RouteController(RouteMode.Off)
        val manager = TorModuleManager(inventory, installer, scope, controller, io = dispatcher)
        val vm = RouteSettingsViewModel(RouteSwitcher(controller, defaultRouteEngines(), scope), module = manager, offersTor = false)
        advanceUntilIdle()
        vm.downloadModule()
        vm.cancelDownload()
        vm.removeModule()
        vm.keepModule()
        advanceUntilIdle()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun theNoticeOfAFallenBackModeIsShownUntilItIsDismissed() = runTest(dispatcher) {
        var cleared = 0
        val vm = RouteSettingsViewModel(
            RouteSwitcher(RouteController(RouteMode.Off), defaultRouteEngines(), scope),
            offersTor = false,
            torHeldNotice = TorHeldNotice(pending = true) { cleared++ },
        )
        advanceUntilIdle()
        assertTrue(vm.state.value.torHeldNotice)
        vm.dismissTorHeldNotice()
        advanceUntilIdle()
        assertFalse(vm.state.value.torHeldNotice)
        assertEquals(1, cleared)
    }

    @Test
    fun withoutAFallbackThereIsNoNotice() = runTest(dispatcher) {
        val vm = RouteSettingsViewModel(RouteSwitcher(RouteController(RouteMode.Off), defaultRouteEngines(), scope))
        advanceUntilIdle()
        assertFalse(vm.state.value.torHeldNotice)
        vm.dismissTorHeldNotice()
    }
}
