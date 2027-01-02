package pl.hejtownik.android.route

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.route.proxy.FakeProxyEndpointStore
import pl.hejtownik.android.route.proxy.ProxyEndpoint
import pl.hejtownik.android.route.proxy.ProxyProbe
import pl.hejtownik.android.route.proxy.ProxyRoute
import pl.hejtownik.core.api.createHejtoHttpClient
import pl.hejtownik.core.route.ProbeOutcome
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteProbe
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSettingsServerTestViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private val store = FakeProxyEndpointStore().also { it.write(ProxyEndpoint("127.0.0.1", 9050), confirmed = false) }
    private val proxy = ProxyRoute(store, scope, ProxyProbe { true })
    private val routedEngine = MockEngine { respond("<html>x</html>", HttpStatusCode.Forbidden, headersOf(HttpHeaders.ContentType to listOf("text/html"), "cf-ray" to listOf("abc"))) }
    private val directEngine = MockEngine { respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
    private val probe = RouteProbe(createHejtoHttpClient(routedEngine), { createHejtoHttpClient(directEngine) }, "Hejtownik/test")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private suspend fun kotlinx.coroutines.test.TestScope.proxyReady(withProbe: RouteProbe? = probe): RouteSettingsViewModel {
        val controller = RouteController(RouteMode.Off)
        val vm = RouteSettingsViewModel(RouteSwitcher(controller, defaultRouteEngines(proxy = proxy), scope), proxy = proxy, probe = withProbe)
        advanceUntilIdle()
        vm.select(RouteMode.Proxy)
        advanceUntilIdle()
        return vm
    }

    private suspend fun kotlinx.coroutines.test.TestScope.awaiting(done: () -> Boolean) {
        repeat(300) {
            advanceUntilIdle()
            if (done()) return
            withContext(Dispatchers.Default) { delay(10) }
        }
    }

    @Test
    fun theTestIsNotOfferedWithoutARouteInForce() = runTest(dispatcher) {
        val vm = RouteSettingsViewModel(RouteSwitcher(RouteController(RouteMode.Off), defaultRouteEngines(proxy = proxy), scope), proxy = proxy, probe = probe)
        advanceUntilIdle()
        assertFalse(vm.state.value.serverTestOffered)
        vm.testServer()
        advanceUntilIdle()
        assertTrue(routedEngine.requestHistory.isEmpty())
    }

    @Test
    fun theTestIsOfferedForAReadyProxyAndAsksThroughTheRouteOnly() = runTest(dispatcher) {
        val vm = proxyReady()
        assertTrue(vm.state.value.serverTestOffered)
        vm.testServer()
        awaiting { vm.state.value.serverTest.route != null }
        val test = vm.state.value.serverTest
        val answer = assertIs<ProbeOutcome.Answered>(test.route).answer
        assertEquals(403, answer.status)
        assertTrue(answer.html)
        assertEquals(listOf("cf-ray"), answer.edgeHeaders)
        assertEquals(1, routedEngine.requestHistory.size)
        assertTrue(directEngine.requestHistory.isEmpty())
        assertEquals(null, test.direct)
    }

    @Test
    fun theDirectComparisonAsksFirstAndGoesOutOnlyAfterTheConfirmation() = runTest(dispatcher) {
        val vm = proxyReady()
        vm.testServer()
        awaiting { vm.state.value.serverTest.route != null }
        vm.askDirectTest()
        advanceUntilIdle()
        assertTrue(vm.state.value.serverTest.askDirect)
        assertTrue(directEngine.requestHistory.isEmpty())
        vm.cancelDirectTest()
        advanceUntilIdle()
        assertFalse(vm.state.value.serverTest.askDirect)
        assertTrue(directEngine.requestHistory.isEmpty())
        vm.askDirectTest()
        vm.confirmDirectTest()
        awaiting { vm.state.value.serverTest.direct != null }
        assertEquals(200, assertIs<ProbeOutcome.Answered>(vm.state.value.serverTest.direct).answer.status)
        assertFalse(vm.state.value.serverTest.askDirect)
        assertEquals(1, directEngine.requestHistory.size)
    }

    @Test
    fun theDirectRequestCannotBeConfirmedBeforeItWasAsked() = runTest(dispatcher) {
        val vm = proxyReady()
        vm.testServer()
        awaiting { vm.state.value.serverTest.route != null }
        vm.confirmDirectTest()
        advanceUntilIdle()
        assertTrue(directEngine.requestHistory.isEmpty())
    }

    @Test
    fun theResultBelongsToTheModeItWasAskedFor() = runTest(dispatcher) {
        val vm = proxyReady()
        vm.testServer()
        awaiting { vm.state.value.serverTest.route != null }
        vm.disable()
        advanceUntilIdle()
        assertEquals(null, vm.state.value.serverTest.route)
        assertFalse(vm.state.value.serverTestOffered)
    }

    @Test
    fun theAnswerAndTheQuestionAreForgottenWhenTheModeChangesAndComesBack() = runTest(dispatcher) {
        val vm = proxyReady()
        vm.testServer()
        awaiting { vm.state.value.serverTest.route != null }
        vm.askDirectTest()
        advanceUntilIdle()
        vm.disable()
        advanceUntilIdle()
        vm.select(RouteMode.Proxy)
        advanceUntilIdle()
        assertEquals(ServerTestUi(), vm.state.value.serverTest)
        assertTrue(directEngine.requestHistory.isEmpty())
    }

    @Test
    fun leavingTheScreenClearsTheTest() = runTest(dispatcher) {
        val vm = proxyReady()
        vm.testServer()
        awaiting { vm.state.value.serverTest.route != null }
        vm.askDirectTest()
        advanceUntilIdle()
        vm.clearServerTest()
        advanceUntilIdle()
        assertEquals(ServerTestUi(), vm.state.value.serverTest)
    }

    @Test
    fun withoutAProbeNothingIsOffered() = runTest(dispatcher) {
        val vm = proxyReady(withProbe = null)
        assertFalse(vm.state.value.serverTestOffered)
    }
}
