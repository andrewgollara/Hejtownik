package pl.hejtownik.android.messages

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.android.settings.PollInterval
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

private class RecordingScheduler : WorkScheduler {
    val calls = mutableListOf<String>()

    var stateAtCancel: (() -> MessagingState)? = null
    val statesAtCancel = mutableListOf<MessagingState>()
    override fun schedule(intervalMinutes: Int) {
        calls += "schedule:$intervalMinutes"
    }

    override fun cancel() {
        calls += "cancel"
        stateAtCancel?.let { statesAtCancel += it() }
    }
}

private class RecordingCleanup : MessagingCleanup {
    var cancels = 0
    var stateAtCancel: (() -> MessagingState)? = null
    val statesAtCancel = mutableListOf<MessagingState>()
    var shortcutRemovals = 0
    val statesAtShortcutRemoval = mutableListOf<MessagingState>()
    override fun cancelNotifications() {
        cancels++
        stateAtCancel?.let { statesAtCancel += it() }
    }

    override fun removeShortcutsAndDrafts() {
        shortcutRemovals++
        stateAtCancel?.let { statesAtShortcutRemoval += it() }
    }
}

private val Later = Instant.parse("2100-01-01T00:00:00Z")
private fun loggedIn(name: String = "kasia") = SessionState.LoggedIn(name, Later)
private val verified = MessagingState(account = "kasia", access = MessagingAccess.Verified)

@OptIn(ExperimentalCoroutinesApi::class)
class MessagingCoordinatorTest {

    private val on = MessagingSettings(messagingEnabledByUser = true)

    private class Rig(session: SessionState, settings: MessagingSettings, state: MessagingState, allowed: Boolean, scope: TestScope) {
        val session = MutableStateFlow(session)
        val settings = MutableStateFlow(settings)
        val store = MemoryMessagingState(state)
        val scheduler = RecordingScheduler()
        val cleanup = RecordingCleanup()
        var allowed = allowed
        var consentCleared = 0
        val coordinator = MessagingCoordinator(
            this.session, this.settings, store, scheduler, cleanup, { this.allowed }, scope.backgroundScope,
            clearConsent = {
                consentCleared++
                this.settings.value = this.settings.value.copy(messagingEnabledByUser = false, repliesEnabled = false)
            },
        )

        init {
            coordinator.start()
        }
    }

    private fun TestScope.rig(
        session: SessionState = loggedIn(),
        settings: MessagingSettings = on,
        state: MessagingState = verified,
        allowed: Boolean = true,
    ): Rig = Rig(session, settings, state, allowed, this)

    @Test
    fun theWorkIsScheduledOnlyWithASessionConsentPermissionAndAVerifiedVerdictOfThisAccount() {
        val s = loggedIn()
        assertEquals(MessagingPlan.Poll(15), planFor(s, on, verified, true))
        assertEquals(MessagingPlan.Idle, planFor(SessionState.LoggedOut(null), on, verified, true), "no session")
        assertEquals(MessagingPlan.Idle, planFor(SessionState.Unknown, on, verified, true), "session not restored yet")
        assertEquals(MessagingPlan.Idle, planFor(s, MessagingSettings(), verified, true), "no consent")
        assertEquals(MessagingPlan.Idle, planFor(s, on, verified, false), "no permission to post")
        assertEquals(MessagingPlan.Idle, planFor(s, on, verified.copy(access = MessagingAccess.Unknown), true), "Unknown: the worker never probes")
        assertEquals(MessagingPlan.Idle, planFor(s, on, verified.copy(access = MessagingAccess.NoAccess(null)), true), "NoAccess")
        assertEquals(MessagingPlan.Idle, planFor(s, on, verified.copy(account = "ola"), true), "a verdict of another account")
        assertEquals(MessagingPlan.Poll(120), planFor(s, MessagingSettings(repliesEnabled = true, pollInterval = PollInterval.TwoHours), verified, true), "replies alone are a consent too")
    }

    @Test
    fun repliesAloneNeedNoVerdictOnlyASessionPermissionAndTheStateOfThisAccount() {
        val s = loggedIn()
        val replies = MessagingSettings(repliesEnabled = true)
        for (access in listOf(MessagingAccess.Unknown, MessagingAccess.NoAccess(null), MessagingAccess.Verified)) {
            assertEquals(MessagingPlan.Poll(15), planFor(s, replies, verified.copy(access = access), true), "replies with $access")
        }
        assertEquals(MessagingPlan.Idle, planFor(s, replies, verified.copy(account = "ola", access = MessagingAccess.Unknown), true), "the state of another account")
        assertEquals(MessagingPlan.Idle, planFor(s, replies, verified.copy(account = null), true), "an unbound state")
        assertEquals(MessagingPlan.Idle, planFor(s, replies, verified, false), "no permission to post")
        assertEquals(MessagingPlan.Idle, planFor(SessionState.LoggedOut(null), replies, verified, true), "no session")
        assertEquals(MessagingPlan.Idle, planFor(s, MessagingSettings(), verified.copy(access = MessagingAccess.Unknown), true), "no consent at all")
    }

    @Test
    fun messagesStillNeedTheVerdictAlsoWhenRepliesAreOn() {
        val s = loggedIn()
        val both = MessagingSettings(messagingEnabledByUser = true, repliesEnabled = true)
        assertEquals(MessagingPlan.Poll(15), planFor(s, both, verified.copy(access = MessagingAccess.NoAccess(null)), true), "replies keep the work alive")
        assertEquals(MessagingPlan.Poll(15), planFor(s, both, verified, true))
        assertEquals(MessagingPlan.Idle, planFor(s, on, verified.copy(access = MessagingAccess.NoAccess(null)), true), "messages alone, refused")
    }

    @Test
    fun enablingSchedulesOnceAndAnIntervalChangeReschedulesWithTheNewOne() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(settings = MessagingSettings())
        assertEquals(listOf("cancel"), r.scheduler.calls, "the first sight reconciles: nothing wanted, nothing scheduled")

        r.settings.value = on
        assertEquals("schedule:15", r.scheduler.calls.last())

        r.settings.value = on.copy(pollInterval = PollInterval.Hour)
        assertEquals("schedule:60", r.scheduler.calls.last())
    }

    @Test
    fun aBurstOfChangesThatDoNotChangeThePlanEnqueuesOnce() = runTest(UnconfinedTestDispatcher()) {
        val r = rig()
        val scheduled = r.scheduler.calls.size
        r.settings.value = on.copy(onlyFromFollowed = true)
        r.settings.value = on.copy(onlyFromFollowed = true, textMode = MessageTextMode.Never)
        r.settings.value = on.copy(repliesEnabled = true)
        assertEquals(scheduled, r.scheduler.calls.size, "(enabled, interval) did not change: distinctUntilChanged")
    }

    @Test
    fun withdrawingConsentOrThePermissionCancelsTheWorkAndForgetsTheBaseline() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(state = verified.copy(baselined = true, repliesWatermark = Later))
        r.settings.value = MessagingSettings()
        assertEquals("cancel", r.scheduler.calls.last())
        assertEquals(false, r.store.state.value.baselined, "switching it on again must not announce what was already there")
        assertEquals(null, r.store.state.value.repliesWatermark)

        r.settings.value = on
        r.allowed = false
        r.coordinator.recheck()
        assertEquals("cancel", r.scheduler.calls.last(), "no permission: no work")
        r.allowed = true
        r.coordinator.recheck()
        assertEquals("schedule:15", r.scheduler.calls.last())
    }

    @Test
    fun aVerdictWrittenByAScreenStartsThePollingWithoutAnyInMemoryCopy() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(state = MessagingState(account = "kasia"))
        assertEquals("cancel", r.scheduler.calls.last())
        r.store.update { it.copy(access = MessagingAccess.Verified) }
        assertEquals("schedule:15", r.scheduler.calls.last())
        r.store.update { it.copy(access = MessagingAccess.NoAccess(Later)) }
        assertEquals("cancel", r.scheduler.calls.last())
    }

    @Test
    fun aLogoutCancelsTheWorkAndOurNotificationsAndResetsTheState() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(state = verified.withSeen("c1", "m1"))
        val cancelsBefore = r.cleanup.cancels
        r.session.value = SessionState.LoggedOut(null)
        assertEquals("cancel", r.scheduler.calls.last())
        assertEquals(cancelsBefore + 1, r.cleanup.cancels)
        assertEquals(MessagingState(), r.store.state.value, "no verdict, no dedupe list, no account")
    }

    @Test
    fun beforeLogoutDoesItAllWhileTheSessionIsStillThere() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(state = verified.withSeen("c1", "m1"))
        val cancelsBefore = r.cleanup.cancels
        r.coordinator.beforeLogout()
        assertTrue(r.session.value is SessionState.LoggedIn, "the session is not cleared by it")
        assertEquals("cancel", r.scheduler.calls.last())
        assertEquals(cancelsBefore + 1, r.cleanup.cancels)

        assertEquals(MessagingState(account = "kasia"), r.store.state.value)
    }

    @Test
    fun beforeLogoutResetsTheStateFirstThenCancelsAndWithdrawsTheDeviceWideConsent() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(settings = on.copy(repliesEnabled = true), state = verified.copy(baselined = true))
        r.scheduler.stateAtCancel = { r.store.state.value }
        r.cleanup.stateAtCancel = { r.store.state.value }
        r.coordinator.beforeLogout()
        assertEquals(1, r.consentCleared)
        assertEquals(false, r.settings.value.messagingEnabledByUser)
        assertEquals(false, r.settings.value.repliesEnabled, "account B must not inherit the opt-in of A")

        assertTrue(r.scheduler.statesAtCancel.last().access == MessagingAccess.Unknown, "state reset before scheduler.cancel")
        assertTrue(r.cleanup.statesAtCancel.last().access == MessagingAccess.Unknown, "state reset before the notifications are cancelled")
        assertTrue(r.cleanup.statesAtCancel.last().announced.isEmpty())
    }

    @Test
    fun aChangeOfAccountWithdrawsTheConsentOfTheOneWhoLeft() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(session = loggedIn("ola"), state = verified)
        assertEquals(1, r.consentCleared)
        assertEquals(false, r.settings.value.messagingEnabledByUser, "ola sees the consent card, not the yes of kasia")
    }

    @Test
    fun consentIsKeptWhileTheSameAccountStaysLoggedIn() = runTest(UnconfinedTestDispatcher()) {
        val r = rig()
        r.settings.value = on.copy(textMode = MessageTextMode.Never)
        r.session.value = loggedIn("KASIA")
        assertEquals(0, r.consentCleared)
        assertTrue(r.settings.value.messagingEnabledByUser)
    }

    @Test
    fun theFirstSightOfALoggedOutSessionReconcilesLeftoversOfAnEarlierRun() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(session = SessionState.LoggedOut(null), state = verified)
        assertEquals(1, r.cleanup.cancels, "the app started logged out with a verdict and notifications possibly left behind")
        assertEquals(MessagingState(), r.store.state.value)
    }

    @Test
    fun aDifferentAccountStartsCleanAndNothingOfTheLastOneRemains() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(session = loggedIn("ola"), state = verified.withSeen("c1", "m1"))
        assertTrue(r.cleanup.cancels >= 1)
        assertEquals(MessagingState(account = "ola"), r.store.state.value)
        assertEquals("cancel", r.scheduler.calls.last(), "and nothing is scheduled for a verdict that is not hers")
    }

    @Test
    fun aChangeOfTheTextModeCancelsTheExistingMessageNotifications() = runTest(UnconfinedTestDispatcher()) {
        val r = rig()
        val cancels = r.cleanup.cancels
        r.settings.value = on.copy(onlyFromFollowed = true)
        assertEquals(cancels, r.cleanup.cancels, "another setting leaves them alone")
        r.settings.value = on.copy(textMode = MessageTextMode.Never)
        assertEquals(cancels + 1, r.cleanup.cancels)
    }

    @Test
    fun anUnrestoredSessionDoesNothingYet() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(session = SessionState.Unknown)
        assertTrue(r.scheduler.calls.isEmpty())
        assertEquals(0, r.cleanup.cancels)
        r.session.value = loggedIn()
        assertEquals("schedule:15", r.scheduler.calls.last())
    }

    @Test
    fun aLogoutRemovesOurShortcutsAndDraftsAsWellAsTheNotifications() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(state = verified.withSeen("c1", "m1"))
        val before = r.cleanup.shortcutRemovals
        r.session.value = SessionState.LoggedOut(null)
        assertEquals(before + 1, r.cleanup.shortcutRemovals)
    }

    @Test
    fun beforeLogoutRemovesShortcutsAfterTheStateIsResetAndBeforeTheSessionGoes() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(state = verified.copy(baselined = true))
        r.cleanup.stateAtCancel = { r.store.state.value }
        val before = r.cleanup.shortcutRemovals
        r.coordinator.beforeLogout()
        assertEquals(before + 1, r.cleanup.shortcutRemovals)
        assertTrue(r.session.value is SessionState.LoggedIn, "the session is still there")
        assertTrue(r.cleanup.statesAtShortcutRemoval.last().access == MessagingAccess.Unknown, "state reset before the shortcuts are removed")
    }

    @Test
    fun theFirstSightOfALoggedOutSessionAlsoRemovesLeftoverShortcuts() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(session = SessionState.LoggedOut(null), state = verified)
        assertEquals(1, r.cleanup.shortcutRemovals, "the reconcile of the design notes reaches the shortcuts too")
    }

    @Test
    fun aChangeOfAccountRemovesTheShortcutsOfTheOneWhoLeft() = runTest(UnconfinedTestDispatcher()) {
        val r = rig(session = loggedIn("ola"), state = verified.withSeen("c1", "m1"))
        assertTrue(r.cleanup.shortcutRemovals >= 1)
    }

    @Test
    fun aChangeOfTheTextModeLeavesTheShortcutsAlone() = runTest(UnconfinedTestDispatcher()) {
        val r = rig()
        val removals = r.cleanup.shortcutRemovals
        r.settings.value = on.copy(textMode = MessageTextMode.Never)
        assertEquals(removals, r.cleanup.shortcutRemovals)
    }
}
