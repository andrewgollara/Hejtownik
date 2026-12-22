package pl.hejtownik.android.quests.reminder

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.messages.NotificationPermission
import pl.hejtownik.core.auth.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class QuestReminderCoordinatorTest {
    private class Scheduler : QuestReminderScheduler {
        val calls = mutableListOf<String>()
        override fun ensureScheduled(delay: Duration) { calls += "ensure" }
        override fun scheduleNext(delay: Duration) { calls += "next" }
        override fun cancel() { calls += "cancel" }
    }

    private class Notifier : QuestNotifier {
        val calls = mutableListOf<String>()
        override fun offerReady() { calls += "offer" }
        override fun endingSoon() { calls += "ending" }
        override fun cancelOffer() { calls += "cancelOffer" }
        override fun cancelEnding() { calls += "cancelEnding" }
    }

    private class Store : QuestReminderStore {
        var cleared = 0
        override suspend fun load() = QuestReminderState()
        override suspend fun save(state: QuestReminderState) {}
        override suspend fun clear() { cleared++ }
    }

    private val loggedIn = SessionState.LoggedIn("ola", Instant.parse("2027-01-01T00:00:00Z"))
    private val session = MutableStateFlow<SessionState>(SessionState.Unknown)
    private val wanted = MutableStateFlow(false)
    private var allowed = true
    private val scheduler = Scheduler()
    private val notifier = Notifier()
    private val store = Store()

    private fun TestScope.coordinator() = QuestReminderCoordinator(
        sessions = session, wanted = wanted, store = store, scheduler = scheduler, notifier = notifier,
        permission = NotificationPermission { allowed }, scope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
    ).also { it.start() }

    @Test
    fun offByDefaultNothingIsScheduledAndTheStateIsForgotten() = runTest {
        session.value = loggedIn
        coordinator()
        assertEquals(listOf("cancel"), scheduler.calls)
        assertEquals(1, store.cleared)
    }

    @Test
    fun anUnrestoredSessionSaysNothing() = runTest {
        wanted.value = true
        coordinator()
        assertEquals(emptyList(), scheduler.calls)
    }

    @Test
    fun switchedOnAndLoggedInSchedulesOnce() = runTest {
        session.value = loggedIn
        wanted.value = true
        val c = coordinator()
        c.recheck()
        assertEquals(listOf("ensure"), scheduler.calls)
    }

    @Test
    fun logoutCancelsAndTakesTheNotificationsDown() = runTest {
        session.value = loggedIn
        wanted.value = true
        coordinator()
        session.value = SessionState.LoggedOut(null)
        assertEquals(listOf("ensure", "cancel"), scheduler.calls)
        assertEquals(listOf("cancelOffer", "cancelEnding"), notifier.calls)
        assertEquals(1, store.cleared)
    }

    @Test
    fun withoutNotificationPermissionNothingRunsUntilItIsGiven() = runTest {
        session.value = loggedIn
        wanted.value = true
        allowed = false
        val c = coordinator()
        assertEquals(listOf("cancel"), scheduler.calls)
        allowed = true
        c.recheck()
        assertEquals(listOf("cancel", "ensure"), scheduler.calls)
    }
}
