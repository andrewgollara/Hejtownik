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
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private fun viewModel(controller: RouteController) =
        RouteSettingsViewModel(RouteSwitcher(controller, defaultRouteEngines(), scope))

    @Test
    fun theStateStartsFromTheControllerAndNamesWhatCannotBeChosen() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        advanceUntilIdle()
        assertEquals(RouteMode.Off, vm.state.value.view.mode)
        assertEquals(RouteState.Off, vm.state.value.view.state)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), vm.state.value.tor)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), vm.state.value.wireGuard)
        assertEquals(RouteAvailability.Available, vm.state.value.availability(RouteMode.Off))
    }

    @Test
    fun choosingAModeThatIsNotThereChangesNothing() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        assertEquals(RouteChange.Unavailable(RouteUnavailable.NotInThisVersion), vm.select(RouteMode.Tor))
        advanceUntilIdle()
        assertEquals(RouteMode.Off, vm.state.value.view.mode)
    }

    @Test
    fun checkingIsRememberedOnlyForTheModeInForceAndNeverWhenOff() = runTest(dispatcher) {
        val off = viewModel(RouteController(RouteMode.Off))
        off.check()
        advanceUntilIdle()
        assertFalse(off.state.value.checkAsked, "there is nothing to check while the route is off")

        val tor = RouteController(RouteMode.Tor)
        val vm = viewModel(tor)
        advanceUntilIdle()
        vm.check()
        advanceUntilIdle()
        assertTrue(vm.state.value.checkAsked)
        vm.disable()
        advanceUntilIdle()
        assertFalse(vm.state.value.checkAsked)
        assertEquals(RouteState.Off, vm.state.value.view.state)
    }

    @Test
    fun aPersistedModeWithNoEngineIsShownAsBlockedNotAsReady() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val switcher = RouteSwitcher(controller, defaultRouteEngines(), scope)
        val vm = RouteSettingsViewModel(switcher)
        switcher.resume()
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable)), vm.state.value.view.state)
    }



    private fun viewModel(controller: RouteController, allowed: () -> Boolean) =
        RouteSettingsViewModel(RouteSwitcher(controller, defaultRouteEngines(), scope), notificationsAllowed = allowed)

    @Test
    fun theTorNotificationIsSaidToBeHiddenOnlyWhileTorIsInForceAndNotificationsAreDenied() = runTest(dispatcher) {
        var allowed = false
        val tor = viewModel(RouteController(RouteMode.Tor), allowed = { allowed })
        advanceUntilIdle()
        assertTrue(tor.state.value.torNotificationHidden)
        allowed = true
        tor.notificationsChanged()
        advanceUntilIdle()
        assertFalse(tor.state.value.torNotificationHidden, "allowed again: the note goes away when the screen comes back")

        val off = viewModel(RouteController(RouteMode.Off), allowed = { false })
        advanceUntilIdle()
        assertFalse(off.state.value.torNotificationHidden, "no Tor in force: nothing to hide")
    }
}
