package pl.hejtownik.android.moderation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.MemorySecretStore
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.moderation.ActionLog
import pl.hejtownik.core.moderation.ModerationOp
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ActionLogForgetterTest {

    private val dispatcher = StandardTestDispatcher()
    private val secrets = MemorySecretStore()
    private var now = Instant.fromEpochMilliseconds(1_800_000_000_000)
    private val clock = object : Clock {
        override fun now(): Instant = now
    }
    private val warn = ModerationOp.Warn("someone", "reason")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun newLog() = ActionLog(secrets, clock)

    private suspend fun leftover(): ActionLog = newLog().also { it.done(warn) }

    private fun viewerOf(role: String) = ViewerStore().also { it.setAccount(Account(username = "kasia", roles = listOf(role)).toViewerAccount()) }

    private fun TestScope.start(session: SessionManager, log: ActionLog) {
        ActionLogForgetter(session, log, backgroundScope).start()
        runCurrent()
    }

    @Test
    fun aLogoutEmptiesTheLog() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        val log = leftover()
        start(session, log)
        log.refresh()
        assertEquals(1, log.entries.value.size, "logged in: kept")
        session.logout()
        runCurrent()
        assertTrue(log.entries.value.isEmpty())
        assertNull(secrets.read(ActionLog.KEY))
    }

    @Test
    fun anotherAccountStartsWithAnEmptyLog() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        val log = newLog()
        start(session, log)
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        log.done(warn)
        session.logout()
        runCurrent()
        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()
        assertTrue(log.entries.value.isEmpty())
    }

    @Test
    fun aStartWithNobodyLoggedInEmptiesWhatWasLeft() = runTest(dispatcher) {
        val log = leftover()
        start(guestSession(dispatcher), log)
        assertNull(secrets.read(ActionLog.KEY))
    }

    @Test
    fun theThirtyDaysAreEnforcedAtStartWithoutOpeningTheSheet() = runTest(dispatcher) {
        leftover()
        now += 31.days
        start(loggedInSession(dispatcher), newLog())
        val reread = newLog().also { it.refresh() }
        assertTrue(reread.entries.value.isEmpty(), "the stored copy no longer holds the expired entry")
    }

    @Test
    fun aLostRoleKeepsTheLogOnThePhoneAndHidesItUntilTheRoleIsBack() = runTest(dispatcher) {
        val log = leftover()
        val viewer = viewerOf("ROLE_MODERATOR")
        start(loggedInSession(dispatcher), log)
        val model = ActionLogViewModel(log, viewer)
        model.refresh()
        advanceUntilIdle()
        assertEquals(1, model.entries.value.size)
        viewer.revokeModerator()
        advanceUntilIdle()
        assertTrue(model.entries.value.isEmpty(), "hidden while the viewer is no moderator")
        assertEquals(1, log.entries.value.size, "but still on the phone")
        assertTrue(secrets.read(ActionLog.KEY) != null)
        val restarted = ActionLogViewModel(log, viewerOf("ROLE_MODERATOR_1"))
        advanceUntilIdle()
        assertEquals(1, restarted.entries.value.size, "visible again when the same account holds the role again")
    }

    @Test
    fun aDemotionAndARaiseAgainHidesAndShowsTheLog() = runTest(dispatcher) {
        val log = leftover()
        val viewer = viewerOf("ROLE_MODERATOR")
        val model = ActionLogViewModel(log, viewer)
        model.refresh()
        advanceUntilIdle()
        viewer.setAccount(Account(username = "kasia", roles = listOf("ROLE_USER")).toViewerAccount())
        advanceUntilIdle()
        assertTrue(model.entries.value.isEmpty())
        assertEquals(1, log.entries.value.size)
        viewer.setAccount(Account(username = "kasia", roles = listOf("ROLE_MODERATOR_1")).toViewerAccount())
        advanceUntilIdle()
        assertEquals(1, model.entries.value.size)
    }

    @Test
    fun aRestartAsNonModeratorKeepsTheStoredLog() = runTest(dispatcher) {
        leftover()
        val log = newLog()
        start(loggedInSession(dispatcher), log)
        val model = ActionLogViewModel(log, viewerOf("ROLE_USER"))
        model.refresh()
        advanceUntilIdle()
        assertTrue(model.entries.value.isEmpty())
        assertTrue(secrets.read(ActionLog.KEY) != null)
    }

    @Test
    fun clearOnTheSheetDeletesIt() = runTest(dispatcher) {
        val log = leftover()
        val model = ActionLogViewModel(log, viewerOf("ROLE_MODERATOR"))
        model.refresh()
        advanceUntilIdle()
        assertEquals(1, model.entries.value.size)
        model.clear()
        advanceUntilIdle()
        assertTrue(model.entries.value.isEmpty())
        assertNull(secrets.read(ActionLog.KEY))
    }
}
