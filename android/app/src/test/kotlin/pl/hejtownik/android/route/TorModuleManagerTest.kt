package pl.hejtownik.android.route

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TorModuleManagerTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private class FakeInventory(var disk: TorModuleOnDisk, override val pinnedSize: Long? = 7_500_000) : TorModuleInventory {
        var removed = 0
        override fun inspect() = disk
        override fun removeAll(): Boolean {
            removed++
            disk = TorModuleOnDisk.Absent
            return true
        }
    }

    private class FakeInstaller(var outcome: TorInstallOutcome = TorInstallOutcome.Installed) : TorModuleInstaller {
        var installs = 0
        var cancels = 0
        var onInstall: () -> Unit = {}
        var onInstalled: () -> Unit = {}
        override fun install(progress: (Long, Long) -> Unit): TorInstallOutcome {
            installs++
            progress(1_000, 7_500_000)
            onInstall()
            if (outcome == TorInstallOutcome.Installed) onInstalled()
            return outcome
        }

        override fun cancel() {
            cancels++
        }
    }

    private fun manager(inventory: FakeInventory?, installer: FakeInstaller?, controller: RouteController = RouteController(RouteMode.Off)) =
        TorModuleManager(inventory, installer, scope, controller, io = dispatcher, settleTimeoutMillis = 1_000).also { it.refresh() }

    @Test
    fun aBuildWithoutAnInstallerShowsNothingAndDoesNothing() = runTest(dispatcher) {
        val none = TorModuleManager.none()
        none.download()
        none.remove()
        none.cancel()
        advanceUntilIdle()
        assertEquals(TorModuleState.Hidden, none.state.value)
        assertFalse(none.state.value.blocksTor)
        assertFalse(none.askRemoval.value)
        val half = manager(FakeInventory(TorModuleOnDisk.Present), null)
        assertEquals(TorModuleState.Hidden, half.state.value)
    }

    @Test
    fun theStateFollowsWhatIsOnTheDisk() = runTest(dispatcher) {
        val expected = mapOf(
            TorModuleOnDisk.Absent to TorModuleState.NotInstalled(7_500_000),
            TorModuleOnDisk.Present to TorModuleState.Installed(7_500_000),
            TorModuleOnDisk.Outdated to TorModuleState.Outdated(7_500_000),
            TorModuleOnDisk.Damaged to TorModuleState.Damaged(7_500_000),
            TorModuleOnDisk.UnsupportedPhone to TorModuleState.UnsupportedPhone,
        )
        for ((disk, state) in expected) {
            val m = manager(FakeInventory(disk, pinnedSize = if (disk == TorModuleOnDisk.UnsupportedPhone) null else 7_500_000), FakeInstaller())
            assertEquals(TorModuleState.Checking, m.state.value, "checking until the disk was looked at")
            advanceUntilIdle()
            assertEquals(state, m.state.value, "$disk")
        }
        assertFalse(TorModuleState.Installed(1).blocksTor)
        assertTrue(TorModuleState.NotInstalled(1).blocksTor && TorModuleState.Outdated(1).blocksTor && TorModuleState.UnsupportedPhone.blocksTor)
    }

    @Test
    fun nothingIsDownloadedUntilDownloadIsCalled() = runTest(dispatcher) {
        val installer = FakeInstaller()
        manager(FakeInventory(TorModuleOnDisk.Absent), installer)
        advanceUntilIdle()
        assertEquals(0, installer.installs)
    }

    @Test
    fun aDownloadShowsProgressAndEndsInstalled() = runTest(dispatcher) {
        val inventory = FakeInventory(TorModuleOnDisk.Absent)
        val installer = FakeInstaller()
        val m = manager(inventory, installer)
        val seen = mutableListOf<TorModuleState>()
        installer.onInstall = { seen += m.state.value }
        installer.onInstalled = { inventory.disk = TorModuleOnDisk.Present }
        advanceUntilIdle()

        m.download()
        assertEquals(TorModuleState.Downloading(0, 7_500_000), m.state.value, "the state changes at once, on the tap")
        advanceUntilIdle()

        assertEquals(listOf<TorModuleState>(TorModuleState.Downloading(1_000, 7_500_000)), seen)
        assertEquals(TorModuleState.Installed(7_500_000), m.state.value)
        assertEquals(1, installer.installs)
    }

    @Test
    fun aFailureIsKeptAsTheStateAndARefreshClearsIt() = runTest(dispatcher) {
        val installer = FakeInstaller(TorInstallOutcome.Failed(TorInstallFailure.BadDigest))
        val m = manager(FakeInventory(TorModuleOnDisk.Absent), installer)
        advanceUntilIdle()
        m.download()
        advanceUntilIdle()
        assertEquals(TorModuleState.Failed(TorInstallFailure.BadDigest, 7_500_000), m.state.value)
        assertTrue(m.state.value.blocksTor)


        installer.outcome = TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed)
        m.download()
        advanceUntilIdle()
        assertEquals(TorModuleState.Failed(TorInstallFailure.NetworkFailed, 7_500_000), m.state.value)
        assertEquals(2, installer.installs)

        m.refresh()
        advanceUntilIdle()
        assertEquals(TorModuleState.NotInstalled(7_500_000), m.state.value)
    }

    @Test
    fun anInstallerThatThrowsIsANetworkFailureNotACrash() = runTest(dispatcher) {
        val installer = object : TorModuleInstaller {
            override fun install(progress: (Long, Long) -> Unit): TorInstallOutcome = throw IllegalStateException("boom")
            override fun cancel() = Unit
        }
        val m = TorModuleManager(FakeInventory(TorModuleOnDisk.Absent), installer, scope, RouteController(RouteMode.Off), io = dispatcher).also { it.refresh() }
        advanceUntilIdle()
        m.download()
        advanceUntilIdle()
        assertEquals(TorModuleState.Failed(TorInstallFailure.NetworkFailed, 7_500_000), m.state.value)
    }

    @Test
    fun cancelReachesTheInstallerOnlyWhileDownloadingAndEndsWithoutAFailureMessage() = runTest(dispatcher) {
        val installer = FakeInstaller(TorInstallOutcome.Cancelled)
        val m = manager(FakeInventory(TorModuleOnDisk.Absent), installer)
        advanceUntilIdle()
        m.cancel()
        assertEquals(0, installer.cancels, "nothing runs, nothing to cancel")
        installer.onInstall = { m.cancel() }
        m.download()
        advanceUntilIdle()
        assertEquals(1, installer.cancels)
        assertEquals(TorModuleState.NotInstalled(7_500_000), m.state.value, "a cancel is not a failure")
    }

    @Test
    fun aSecondTapWhileDownloadingStartsNothing() = runTest(dispatcher) {
        val installer = FakeInstaller()
        val m = manager(FakeInventory(TorModuleOnDisk.Absent), installer)
        advanceUntilIdle()
        installer.onInstall = { m.download() }
        m.download()
        m.download()
        advanceUntilIdle()
        assertEquals(1, installer.installs)
    }

    @Test
    fun noDownloadWhenInstalledOnAnUnsupportedPhoneOrUnderWireGuard() = runTest(dispatcher) {
        for ((disk, size) in listOf(TorModuleOnDisk.Present to 7_500_000L, TorModuleOnDisk.UnsupportedPhone to null)) {
            val installer = FakeInstaller()
            val m = manager(FakeInventory(disk, size), installer)
            advanceUntilIdle()
            m.download()
            advanceUntilIdle()
            assertEquals(0, installer.installs, "$disk")
        }
        val installer = FakeInstaller()
        val wireGuard = manager(FakeInventory(TorModuleOnDisk.Absent), installer, RouteController(RouteMode.WireGuard))
        advanceUntilIdle()
        wireGuard.download()
        advanceUntilIdle()
        assertEquals(0, installer.installs, "GitHub would see the tunnel's address, not the phone's")
    }

    @Test
    fun anOutdatedAndADamagedModuleCanBeDownloadedAgain() = runTest(dispatcher) {
        for (disk in listOf(TorModuleOnDisk.Outdated, TorModuleOnDisk.Damaged)) {
            val installer = FakeInstaller()
            val m = manager(FakeInventory(disk), installer)
            advanceUntilIdle()
            m.download()
            advanceUntilIdle()
            assertEquals(1, installer.installs, "$disk")
        }
    }



    @Test
    fun turningTorOffWithAModuleOnThePhoneAsksWhetherToRemoveIt() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val inventory = FakeInventory(TorModuleOnDisk.Present)
        val m = manager(inventory, FakeInstaller(), controller)
        advanceUntilIdle()
        assertFalse(m.askRemoval.value, "starting in Tor mode asks nothing")

        controller.beginSwitch(RouteMode.Off)
        advanceUntilIdle()
        assertFalse(m.askRemoval.value, "not while Tor is still stopping")
        controller.completeSwitch()
        advanceUntilIdle()
        assertTrue(m.askRemoval.value)
        assertEquals(0, inventory.removed, "asking removes nothing")

        m.keepModule()
        assertFalse(m.askRemoval.value)
        assertEquals(0, inventory.removed)
        assertEquals(TorModuleState.Installed(7_500_000), m.state.value)
    }

    @Test
    fun noQuestionWhenThereIsNothingToRemoveOrTorWasNotInForce() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val m = manager(FakeInventory(TorModuleOnDisk.Absent), FakeInstaller(), controller)
        advanceUntilIdle()
        controller.beginSwitch(RouteMode.Off)
        controller.completeSwitch()
        advanceUntilIdle()
        assertFalse(m.askRemoval.value, "no module, no question")

        val off = RouteController(RouteMode.Off)
        val m2 = manager(FakeInventory(TorModuleOnDisk.Present), FakeInstaller(), off)
        advanceUntilIdle()
        off.beginSwitch(RouteMode.WireGuard)
        off.completeSwitch()
        advanceUntilIdle()
        assertFalse(m2.askRemoval.value, "Tor was not in force")
    }

    @Test
    fun leavingTorForWireGuardAsksToo() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val m = manager(FakeInventory(TorModuleOnDisk.Outdated), FakeInstaller(), controller)
        advanceUntilIdle()
        controller.beginSwitch(RouteMode.WireGuard)
        advanceUntilIdle()
        assertTrue(m.askRemoval.value)
    }

    @Test
    fun removingDeletesEverythingWaitsForTheSwitchAndAnswersTheQuestion() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val inventory = FakeInventory(TorModuleOnDisk.Present)
        val m = manager(inventory, FakeInstaller(), controller)
        advanceUntilIdle()
        controller.beginSwitch(RouteMode.Off)
        advanceUntilIdle()

        m.remove()
        runCurrent()
        assertEquals(0, inventory.removed, "the old engine is still stopping")

        controller.completeSwitch()
        advanceUntilIdle()
        assertEquals(1, inventory.removed)
        assertEquals(TorModuleState.NotInstalled(7_500_000), m.state.value)
        assertFalse(m.askRemoval.value)
    }

    @Test
    fun removingIsRefusedWhileTorIsInForceAndGivesUpWhenTheSwitchNeverEnds() = runTest(dispatcher) {
        val inventory = FakeInventory(TorModuleOnDisk.Present)
        val inForce = manager(inventory, FakeInstaller(), RouteController(RouteMode.Tor))
        advanceUntilIdle()
        inForce.remove()
        advanceUntilIdle()
        assertEquals(0, inventory.removed)
        assertEquals(TorModuleState.Installed(7_500_000), inForce.state.value)

        val stuck = RouteController(RouteMode.Tor)
        val m = manager(inventory, FakeInstaller(), stuck)
        advanceUntilIdle()
        stuck.beginSwitch(RouteMode.Off)
        m.remove()
        advanceUntilIdle()
        assertEquals(0, inventory.removed, "a switch that never ends removes nothing")
    }

    @Test
    fun removingWhileOffDeletesAtOnce() = runTest(dispatcher) {
        val inventory = FakeInventory(TorModuleOnDisk.Damaged)
        val m = manager(inventory, FakeInstaller())
        advanceUntilIdle()
        m.remove()
        advanceUntilIdle()
        assertEquals(1, inventory.removed)
        assertIs<TorModuleState.NotInstalled>(m.state.value)
    }

    @Test
    fun noRemovalWhileADownloadRuns() = runTest(dispatcher) {
        val inventory = FakeInventory(TorModuleOnDisk.Absent)
        val installer = FakeInstaller()
        val m = manager(inventory, installer)
        advanceUntilIdle()
        installer.onInstall = { m.remove() }
        m.download()
        advanceUntilIdle()
        assertEquals(0, inventory.removed)
    }

    @Test
    fun makingTheManagerDoesNoDiskWorkUntilTheScreenAsks() = runTest(dispatcher) {
        val inventory = object : TorModuleInventory {
            var inspections = 0
            override val pinnedSize: Long = 1
            override fun inspect(): TorModuleOnDisk = TorModuleOnDisk.Present.also { inspections++ }
            override fun removeAll() = true
        }
        val m = TorModuleManager(inventory, FakeInstaller(), scope, RouteController(RouteMode.Off), io = dispatcher)
        advanceUntilIdle()
        assertEquals(0, inventory.inspections)
        assertEquals(TorModuleState.Checking, m.state.value)
        m.refresh()
        advanceUntilIdle()
        assertEquals(1, inventory.inspections)
    }

    @Test
    fun theQuestionRaisedWhileARemovalWaitsIsAnsweredByTheRemoval() = runTest(dispatcher) {
        val controller = RouteController(RouteMode.Tor)
        val inventory = FakeInventory(TorModuleOnDisk.Present)
        val m = manager(inventory, FakeInstaller(), controller)
        advanceUntilIdle()
        controller.beginSwitch(RouteMode.Off)
        runCurrent()
        m.remove()
        runCurrent()
        controller.completeSwitch()
        advanceUntilIdle()
        assertEquals(1, inventory.removed)
        assertFalse(m.askRemoval.value, "removed, so nothing is left to ask about")
    }

    @Test
    fun aDownloadCannotStartFromTheCheckingState() = runTest(dispatcher) {
        val installer = FakeInstaller()
        val m = TorModuleManager(FakeInventory(TorModuleOnDisk.Absent), installer, scope, RouteController(RouteMode.Off), io = dispatcher)
        m.download()
        advanceUntilIdle()
        assertEquals(0, installer.installs)
    }
}
