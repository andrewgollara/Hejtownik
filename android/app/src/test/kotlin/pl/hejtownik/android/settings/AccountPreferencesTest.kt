package pl.hejtownik.android.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.ContentPreferences
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultSort
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountPreferencesTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private val repository = FakeAccountSettingsRepository()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scope.cancel()
    }

    private fun preferences(session: SessionManager) =
        AccountPreferences(session, repository, scope, readTimeoutMillis = TIMEOUT, retryDelayMillis = RETRY)

    private fun TestScope.passTime(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun aGuestIsSettledAtOnceWithNothingToApplyAndNothingIsAskedFor() = runTest(dispatcher) {
        val prefs = preferences(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(ContentPreferences.of(null), prefs.preferences.value)
        assertEquals(0, repository.reads)
    }

    @Test
    fun aMemberIsNotSettledUntilTheAccountSettingsAreRead() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = true, defaultSort = DefaultSort.Top7d))
        val gate = CompletableDeferred<Unit>().also { repository.settingsGate = it }
        val prefs = preferences(loggedInSession(dispatcher))
        runCurrent()
        assertFalse(prefs.preferences.value.settled, "the feed waits for the answer")

        gate.complete(Unit)
        runCurrent()
        assertEquals(ContentPreferences.of(AccountSettings(showNsfw = true, defaultSort = DefaultSort.Top7d)), prefs.preferences.value)
        assertTrue(prefs.preferences.value.settled)
    }

    @Test
    fun aFailedReadSettlesWithNothingSentSoTheFeedIsNeverHeldBack() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Err(ApiError.Server(500))
        val prefs = preferences(loggedInSession(dispatcher))
        runCurrent()
        assertEquals(ContentPreferences.of(null), prefs.preferences.value)
    }

    @Test
    fun theFeedWaitsNoLongerThanTheTimeoutForASlowAnswer() = runTest(dispatcher) {
        repository.settingsGate = CompletableDeferred()
        val prefs = preferences(loggedInSession(dispatcher))
        passTime(TIMEOUT - 1)
        assertFalse(prefs.preferences.value.settled, "still within the time the feed is willing to wait")
        passTime(2)
        assertEquals(ContentPreferences.of(null), prefs.preferences.value, "settled with nothing sent")
        assertTrue(prefs.preferences.value.settled)
    }

    @Test
    fun aLateAnswerIsAppliedWhenItArrivesAfterTheTimeout() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = true))
        val gate = CompletableDeferred<Unit>().also { repository.settingsGate = it }
        val prefs = preferences(loggedInSession(dispatcher))
        passTime(TIMEOUT + 1)
        assertEquals(ContentPreferences.of(null), prefs.preferences.value)

        gate.complete(Unit)
        runCurrent()
        assertEquals(true, prefs.preferences.value.showNsfw, "the late answer reaches the feed, which reloads on the change")
        assertEquals(1, repository.reads, "it is the same request, not a second one")
    }

    @Test
    fun aLateAnswerDoesNotOverwriteWhatTheSettingsScreenReportedMeanwhile() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = false))
        val gate = CompletableDeferred<Unit>().also { repository.settingsGate = it }
        val prefs = preferences(loggedInSession(dispatcher))
        passTime(TIMEOUT + 1)
        prefs.report(AccountSettings(showNsfw = true))
        gate.complete(Unit)
        runCurrent()
        assertEquals(true, prefs.preferences.value.showNsfw)
    }

    @Test
    fun aFailedReadIsTriedOnceMoreAfterAShortDelayAndTheAnswerIsApplied() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Err(ApiError.Network(RuntimeException("offline")))
        val prefs = preferences(loggedInSession(dispatcher))
        runCurrent()
        assertEquals(1, repository.reads)
        assertEquals(ContentPreferences.of(null), prefs.preferences.value)

        repository.settingsResult = ApiResult.Ok(AccountSettings(showWarContent = true))
        passTime(RETRY + 1)
        assertEquals(2, repository.reads)
        assertEquals(true, prefs.preferences.value.showWarContent)
    }

    @Test
    fun theRetryIsOneAndOnlyOneEvenWhenItFailsToo() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Err(ApiError.Server(503))
        val prefs = preferences(loggedInSession(dispatcher))
        passTime(RETRY * 10)
        assertEquals(2, repository.reads, "no loop")
        assertEquals(ContentPreferences.of(null), prefs.preferences.value)
    }

    @Test
    fun aChangeMadeOnTheSettingsScreenReachesTheFeedAtOnce() = runTest(dispatcher) {
        val prefs = preferences(loggedInSession(dispatcher))
        runCurrent()
        prefs.report(AccountSettings(showWarContent = true))
        assertEquals(true, prefs.preferences.value.showWarContent)
    }

    @Test
    fun aReportMadeWhileTheReadIsInFlightIsNotOverwrittenByTheOlderAnswer() = runTest(dispatcher) {
        repository.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = false))
        val gate = CompletableDeferred<Unit>().also { repository.settingsGate = it }
        val prefs = preferences(loggedInSession(dispatcher))
        runCurrent()
        prefs.report(AccountSettings(showNsfw = true))
        gate.complete(Unit)
        runCurrent()
        assertEquals(true, prefs.preferences.value.showNsfw)
    }

    private companion object {
        const val TIMEOUT = 4_000L
        const val RETRY = 30_000L
    }
}
