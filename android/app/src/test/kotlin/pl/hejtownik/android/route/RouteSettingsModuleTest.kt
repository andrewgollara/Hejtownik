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
class RouteSettingsModuleTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private class Disk(var disk: TorModuleOnDisk) : TorModuleInventory {
        var removed = 0
        override val pinnedSize: Long = 7_500_000
        override fun inspect() = disk
        override fun removeAll(): Boolean {
            removed++
            disk = TorModuleOnDisk.Absent
            return true
        }
    }

    private class Installer : TorModuleInstaller {
        var installs = 0
        var cancels = 0
        override fun install(progress: (Long, Long) -> Unit): TorInstallOutcome {
            installs++
            return TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed)
        }

        override fun cancel() {
            cancels++
        }
    }

    private class ChoosableEngine(override val mode: RouteMode) : RouteEngine {
        override val availability: RouteAvailability = RouteAvailability.Available
        override suspend fun start(controller: pl.hejtownik.core.route.RouteController) = Unit
        override suspend fun stop() = Unit
    }

    private fun build(disk: Disk?, installer: Installer = Installer(), controller: RouteController = RouteController(RouteMode.Off)): Triple<RouteSettingsViewModel, RouteController, Installer> {
        val manager = if (disk == null) TorModuleManager.none() else TorModuleManager(disk, installer, scope, controller, io = dispatcher, settleTimeoutMillis = 1_000)
        val switcher = RouteSwitcher(controller, listOf(ChoosableEngine(RouteMode.Tor), ChoosableEngine(RouteMode.WireGuard)), scope)
        return Triple(RouteSettingsViewModel(switcher, module = manager), controller, installer)
    }

    @Test
    fun theScreenSeesTheModuleStateAndAThroughtlessBuildSeesNone() = runTest(dispatcher) {
        val (vm) = build(Disk(TorModuleOnDisk.Present))
        advanceUntilIdle()
        assertEquals(TorModuleState.Installed(7_500_000), vm.state.value.module)
        val (plain) = build(null)
        advanceUntilIdle()
        assertEquals(TorModuleState.Hidden, plain.state.value.module)
    }

    @Test
    fun torCannotBeChosenWithoutItsModuleAndTheScreenIsToldWhy() = runTest(dispatcher) {
        for (disk in listOf(TorModuleOnDisk.Absent, TorModuleOnDisk.Outdated, TorModuleOnDisk.Damaged)) {
            val (vm, controller) = build(Disk(disk))
            advanceUntilIdle()
            assertEquals(RouteChange.ModuleNeeded, vm.select(RouteMode.Tor), "$disk")
            advanceUntilIdle()
            assertEquals(RouteMode.Off, controller.mode, "nothing changed")
        }
    }

    @Test
    fun torCanBeChosenWithItsModuleAndAModeThatIsNotThereStillSaysUnavailable() = runTest(dispatcher) {
        val (vm, controller) = build(Disk(TorModuleOnDisk.Present))
        advanceUntilIdle()
        assertEquals(RouteChange.Accepted, vm.select(RouteMode.Tor))
        advanceUntilIdle()
        assertEquals(RouteMode.Tor, controller.mode)


        val manager = TorModuleManager(Disk(TorModuleOnDisk.Absent), Installer(), scope, RouteController(RouteMode.Off), io = dispatcher)
        val notYet = RouteSettingsViewModel(RouteSwitcher(RouteController(RouteMode.Off), defaultRouteEngines(), scope), module = manager)
        advanceUntilIdle()
        assertEquals(RouteChange.Unavailable(RouteUnavailable.NotInThisVersion), notYet.select(RouteMode.Tor))
    }

    @Test
    fun wireGuardAndOffNeverNeedTheModule() = runTest(dispatcher) {
        val (vm) = build(Disk(TorModuleOnDisk.Absent))
        advanceUntilIdle()
        assertEquals(RouteChange.Accepted, vm.select(RouteMode.WireGuard))
    }

    @Test
    fun theDownloadCancelAndRemoveActionsReachTheManager() = runTest(dispatcher) {
        val disk = Disk(TorModuleOnDisk.Absent)
        val (vm, _, installer) = build(disk)
        advanceUntilIdle()
        vm.downloadModule()
        advanceUntilIdle()
        assertEquals(1, installer.installs)
        assertEquals(TorModuleState.Failed(TorInstallFailure.NetworkFailed, 7_500_000), vm.state.value.module)

        disk.disk = TorModuleOnDisk.Present
        vm.state.value
        vm.removeModule()
        advanceUntilIdle()
        assertEquals(1, disk.removed)
    }

    @Test
    fun turningTorOffRaisesTheQuestionOnTheScreenAndKeepingAnswersIt() = runTest(dispatcher) {
        val disk = Disk(TorModuleOnDisk.Present)
        val (vm, controller) = build(disk, controller = RouteController(RouteMode.Tor))
        advanceUntilIdle()
        assertFalse(vm.state.value.askRemoval)

        vm.disable()
        advanceUntilIdle()
        assertEquals(RouteMode.Off, controller.mode)
        assertTrue(vm.state.value.askRemoval, "Tor went off with a module on the phone")
        assertEquals(0, disk.removed, "asking removes nothing")

        vm.keepModule()
        advanceUntilIdle()
        assertFalse(vm.state.value.askRemoval)
        assertEquals(0, disk.removed)
    }

    @Test
    fun answeringRemoveDeletesTheModuleAfterTorStopped() = runTest(dispatcher) {
        val disk = Disk(TorModuleOnDisk.Present)
        val (vm) = build(disk, controller = RouteController(RouteMode.Tor))
        advanceUntilIdle()
        vm.disable()
        advanceUntilIdle()
        vm.removeModule()
        advanceUntilIdle()
        assertEquals(1, disk.removed)
        assertEquals(TorModuleState.NotInstalled(7_500_000), vm.state.value.module)
        assertFalse(vm.state.value.askRemoval)
    }
}
