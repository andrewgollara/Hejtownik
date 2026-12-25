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
import pl.hejtownik.android.route.proxy.FakeProxyEndpointStore
import pl.hejtownik.android.route.proxy.ProxyEditUi
import pl.hejtownik.android.route.proxy.ProxyEndpoint
import pl.hejtownik.android.route.proxy.ProxyProbe
import pl.hejtownik.android.route.proxy.ProxyRejectKind
import pl.hejtownik.android.route.proxy.ProxyRoute
import pl.hejtownik.android.route.proxy.ProxySetup
import pl.hejtownik.android.route.proxy.ProxyStored
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteProxy
import pl.hejtownik.core.route.RouteState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSettingsProxyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private val store = FakeProxyEndpointStore()
    private var probeAnswer = true
    private val probed = mutableListOf<ProxyEndpoint>()
    private val probe = ProxyProbe { endpoint -> probed += endpoint; probeAnswer }
    private val proxy = ProxyRoute(store, scope, probe)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private fun viewModel(controller: RouteController) = RouteSettingsViewModel(RouteSwitcher(controller, defaultRouteEngines(proxy = proxy), scope), proxy = proxy)

    @Test
    fun withNothingSavedTheProxyCannotBeChosen() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        advanceUntilIdle()
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoProxy), vm.state.value.proxy)
        assertEquals(RouteChange.Unavailable(RouteUnavailable.NoProxy), vm.select(RouteMode.Proxy))
    }

    @Test
    fun aLocalAddressIsSavedAtOnceAndMakesTheProxyChoosable() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.saveProxy("127.0.0.1:9050")
        advanceUntilIdle()
        assertEquals(ProxySetup.Saved(ProxyEndpoint("127.0.0.1", 9050)), vm.state.value.proxySetup)
        assertEquals(ProxyEditUi.None, vm.state.value.proxyEdit)
        assertEquals(RouteAvailability.Available, vm.state.value.proxy)
        assertTrue(probed.isEmpty(), "saving an address contacts nothing; only turning the mode on does")
    }

    @Test
    fun choosingTheProxyOpensTheGateThroughTheSavedAddressOnlyAfterItAnswered() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.saveProxy("192.168.178.20:1080")
        advanceUntilIdle()
        assertEquals(RouteChange.Accepted, vm.select(RouteMode.Proxy))
        advanceUntilIdle()
        assertEquals(RouteState.Ready, controller.state.value)
        assertEquals(RouteProxy.Socks("192.168.178.20", 1080), controller.proxyFor())
        assertEquals(listOf(ProxyEndpoint("192.168.178.20", 1080)), probed)
    }

    @Test
    fun aFarAddressAsksFirstAndIsNotKeptUntilConfirmed() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.saveProxy("203.0.113.9:1080")
        advanceUntilIdle()
        val ask = assertIs<ProxyEditUi.Confirm>(vm.state.value.proxyEdit)
        assertEquals(ProxyEndpoint("203.0.113.9", 1080), ask.endpoint)
        assertEquals(ProxyStored.Missing, store.stored, "nothing is kept before the answer")
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NoProxy), vm.state.value.proxy)

        vm.confirmProxy()
        advanceUntilIdle()
        assertEquals(ProxyEditUi.None, vm.state.value.proxyEdit)
        assertEquals(ProxySetup.Saved(ProxyEndpoint("203.0.113.9", 1080)), vm.state.value.proxySetup)
    }

    @Test
    fun decliningTheConfirmationKeepsNothing() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.saveProxy("203.0.113.9:1080")
        advanceUntilIdle()
        vm.cancelProxyEdit()
        advanceUntilIdle()
        assertEquals(ProxyEditUi.None, vm.state.value.proxyEdit)
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
        vm.confirmProxy()
        advanceUntilIdle()
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
    }

    @Test
    fun aRefusedInputSaysWhichRuleItBrokeAndKeepsNothing() = runTest(dispatcher) {
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.saveProxy("user:secret@127.0.0.1:9050")
        advanceUntilIdle()
        assertEquals(ProxyEditUi.Rejected(ProxyRejectKind.Credentials), vm.state.value.proxyEdit)
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
        assertTrue("secret" !in vm.state.value.toString(), "the state never repeats what was typed")
        vm.cancelProxyEdit()
        advanceUntilIdle()
        assertEquals(ProxyEditUi.None, vm.state.value.proxyEdit)
    }

    @Test
    fun aStoreThatCannotWriteIsSaidAndNothingLooksSaved() = runTest(dispatcher) {
        store.failWrites = true
        val vm = viewModel(RouteController(RouteMode.Off))
        vm.saveProxy("127.0.0.1:9050")
        advanceUntilIdle()
        assertEquals(ProxyEditUi.NotSaved, vm.state.value.proxyEdit)
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
    }

    @Test
    fun savingANewAddressWhileTheProxyIsInForceRestartsItOnTheNewAddress() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.saveProxy("127.0.0.1:9050")
        vm.select(RouteMode.Proxy)
        advanceUntilIdle()
        assertEquals(RouteProxy.Socks("127.0.0.1", 9050), controller.proxyFor())

        vm.saveProxy("10.0.0.7:1080")
        advanceUntilIdle()
        assertEquals(RouteState.Ready, controller.state.value)
        assertEquals(RouteProxy.Socks("10.0.0.7", 1080), controller.proxyFor())
    }

    @Test
    fun anAddressThatDoesNotAnswerLeavesTheGateClosedWithAReasonAndRetryTriesAgain() = runTest(dispatcher) {
        probeAnswer = false
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.saveProxy("127.0.0.1:9050")
        vm.select(RouteMode.Proxy)
        advanceUntilIdle()
        assertEquals(RouteState.Blocked(RouteBlock.Failed(RouteFailure.ProxyUnreachable)), controller.state.value)
        probeAnswer = true
        vm.retry()
        advanceUntilIdle()
        assertEquals(RouteState.Ready, controller.state.value)
    }

    @Test
    fun deletingTheAddressOfTheProxyInForceSwitchesItOffFirst() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Off)
        val vm = viewModel(controller)
        vm.saveProxy("127.0.0.1:9050")
        vm.select(RouteMode.Proxy)
        advanceUntilIdle()
        vm.deleteProxy()
        advanceUntilIdle()
        assertEquals(RouteMode.Off, controller.mode)
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
        assertEquals(ProxyStored.Missing, store.stored)
    }

    @Test
    fun withoutAnEngineTheScreenHasNoProxyToEdit() = runTest(dispatcher) {
        val vm = RouteSettingsViewModel(RouteSwitcher(RouteController(RouteMode.Off), defaultRouteEngines(), scope))
        vm.saveProxy("127.0.0.1:9050")
        advanceUntilIdle()
        assertEquals(ProxySetup.None, vm.state.value.proxySetup)
        assertEquals(RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion), vm.state.value.proxy)
    }
}
