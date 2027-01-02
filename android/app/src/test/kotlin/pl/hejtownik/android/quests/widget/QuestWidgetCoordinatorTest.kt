package pl.hejtownik.android.quests.widget

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.auth.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class QuestWidgetCoordinatorTest {
    private class Scheduler : QuestWidgetScheduler {
        val calls = mutableListOf<String>()
        override fun ensureScheduled() { calls += "ensure" }
        override fun cancel() { calls += "cancel" }
    }

    private val loggedIn = SessionState.LoggedIn("ola", Instant.parse("2027-01-01T00:00:00Z"))
    private val session = MutableStateFlow<SessionState>(SessionState.Unknown)
    private val scheduler = Scheduler()
    private val store = MemoryWidgetStore()
    private val host = FakeHost()

    private fun TestScope.coordinator() = QuestWidgetCoordinator(
        sessions = session, host = host, store = store, scheduler = scheduler,
        scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
    )

    private fun snapshot() = QuestWidgetSnapshot(QuestWidgetKind.Idle, "ola", writtenAt = Instant.parse("2026-12-21T12:00:00Z"))

    @Test
    fun theFirstWidgetSchedulesTheJobAndDrawsItself() = runTest {
        coordinator().firstWidgetPlaced()
        assertEquals(listOf("ensure"), scheduler.calls)
        assertEquals(1, host.refreshes)
    }

    @Test
    fun theLastWidgetEndsTheJobAndDeletesTheSnapshot() = runTest {
        store.stored = snapshot()
        coordinator().lastWidgetRemoved()
        assertEquals(listOf("cancel"), scheduler.calls)
        assertNull(store.stored)
    }

    @Test
    fun aLogoutDeletesTheSnapshotEndsTheJobAndRedraws() = runTest {
        session.value = loggedIn
        coordinator().watch()
        assertEquals(listOf("ensure"), scheduler.calls)
        store.stored = snapshot()
        session.value = SessionState.LoggedOut(null)
        assertNull(store.stored)
        assertEquals(listOf("ensure", "cancel"), scheduler.calls)
        assertEquals(2, host.refreshes)
    }

    @Test
    fun aSwitchFromOneAccountToAnotherClearsTheSnapshotAndRestartsTheJob() = runTest {
        session.value = loggedIn
        coordinator().watch()
        store.stored = snapshot()
        session.value = SessionState.LoggedIn("ala", Instant.parse("2027-01-01T00:00:00Z"))
        assertNull(store.stored)
        assertEquals(listOf("ensure", "cancel", "ensure"), scheduler.calls)
        assertEquals(2, host.refreshes)
    }

    @Test
    fun aStartWithTheSameAccountKeepsItsSnapshot() = runTest {
        session.value = loggedIn
        store.stored = snapshot()
        coordinator().watch()
        assertEquals(snapshot(), store.stored)
    }

    @Test
    fun aLoginWithAWidgetPlacedSchedulesTheJobAgain() = runTest {
        session.value = SessionState.LoggedOut(null)
        coordinator().watch()
        session.value = loggedIn
        assertEquals(listOf("cancel", "ensure"), scheduler.calls)
    }

    @Test
    fun withoutAWidgetAStartReconcilesAwayAnyLeftoverJobAndSnapshot() = runTest {
        host.placed = false
        store.stored = snapshot()
        session.value = loggedIn
        coordinator().watch()
        assertEquals(listOf("cancel"), scheduler.calls)
        assertNull(store.stored)
        assertEquals(0, host.refreshes)
    }

    @Test
    fun anUnrestoredSessionSaysNothing() = runTest {
        coordinator().watch()
        assertEquals(emptyList(), scheduler.calls)
    }
}
