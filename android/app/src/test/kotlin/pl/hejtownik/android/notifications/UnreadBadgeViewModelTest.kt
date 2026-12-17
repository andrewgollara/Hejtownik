package pl.hejtownik.android.notifications

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Account
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class UnreadBadgeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val users = FakeUserRepository()
    private val store = UnreadNotificationsStore()
    private val viewer = ViewerStore()

    private fun viewModel(session: SessionManager) = UnreadBadgeViewModel(users, session, store, viewer)

    private fun account(unread: Int, username: String = "kasia") = ApiResult.Ok(Account(username = username, numUnreadNotifications = unread))

    @Test
    fun aGuestIsNeverAskedAndSeesNoBadge() = runTest(dispatcher) {
        store.set(5)
        val vm = viewModel(guestSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        advanceTimeBy(10 * 60_000L)
        runCurrent()
        assertEquals(emptyList(), users.calls)
        assertEquals(0, vm.count.value, "whatever was left over from a session is gone")
    }

    @Test
    fun aLoggedInViewerIsAskedAtOnceAndThenEveryMinute() = runTest(dispatcher) {
        users.account = account(3)
        val vm = viewModel(loggedInSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertEquals(3, vm.count.value)
        assertEquals(1, users.calls.count { it == "me" })

        users.account = account(4)
        advanceTimeBy(59_000)
        assertEquals(3, vm.count.value, "not before a minute")
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(4, vm.count.value)
        assertEquals(2, users.calls.count { it == "me" })
    }

    @Test
    fun aPollThatFailsKeepsTheNumberThatWasThere() = runTest(dispatcher) {
        users.account = account(3)
        val vm = viewModel(loggedInSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        users.account = ApiResult.Err(ApiError.Server(500))
        advanceTimeBy(61_000)
        runCurrent()
        assertEquals(3, vm.count.value)
    }

    @Test
    fun aNegativeCountIsZero() = runTest(dispatcher) {
        users.account = account(-4)
        val vm = viewModel(loggedInSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertEquals(0, vm.count.value)
    }

    @Test
    fun loggingInStartsAskingAndLoggingOutZeroesTheBadgeAndStops() = runTest(dispatcher) {
        users.account = account(2)
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        backgroundScope.launch { vm.pollWhileActive() }
        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(emptyList(), users.calls)

        session.login(FakeCredentials)
        advanceUntilIdle()
        runCurrent()
        assertEquals(2, vm.count.value)

        session.logout()
        runCurrent()
        assertEquals(0, vm.count.value)
        val calls = users.calls.size
        advanceTimeBy(10 * 60_000L)
        runCurrent()
        assertEquals(calls, users.calls.size, "no polling once logged out")
    }



    @Test
    fun theAccountsNameIsPublishedAsWhoTheViewerIs() = runTest(dispatcher) {
        users.account = account(unread = 1, username = "Kasia123")
        val vm = viewModel(loggedInSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertEquals("Kasia123", viewer.username.value)
        assertEquals(1, users.calls.count { it == "me" }, "the badge's request is the only one")
    }

    @Test
    fun aPollThatFailsKeepsWhoTheViewerIs() = runTest(dispatcher) {
        users.account = account(unread = 1)
        val vm = viewModel(loggedInSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        users.account = ApiResult.Err(ApiError.Server(500))
        advanceTimeBy(61_000)
        runCurrent()
        assertEquals("kasia", viewer.username.value)
    }

    @Test
    fun switchingToAnotherAccountWithoutALogoutForgetsTheLastOnesNameAndBanner() = runTest(dispatcher) {
        users.account = account(unread = 2, username = "kasia")
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        backgroundScope.launch { vm.pollWhileActive() }
        session.login(FakeCredentials)
        advanceUntilIdle()
        runCurrent()
        assertEquals("kasia", viewer.account.value?.username)


        users.account = account(unread = 9, username = "jan")
        users.meGate = CompletableDeferred()
        session.login(pl.hejtownik.core.auth.Credentials(username = "jan", password = "not-a-real-password"))
        runCurrent()
        assertNull(viewer.account.value)
        assertEquals(0, vm.count.value)

        users.meGate!!.complete(Unit)
        advanceUntilIdle()
        runCurrent()
        assertEquals("jan", viewer.account.value?.username)
        assertEquals(9, vm.count.value)
    }

    @Test
    fun comingBackToTheAppKeepsTheViewerAndTheNumbersUntilTheNewAnswer() = runTest(dispatcher) {
        users.account = account(unread = 3, username = "kasia")
        val vm = viewModel(loggedInSession(dispatcher))
        val first = backgroundScope.launch { vm.pollWhileActive() }
        advanceUntilIdle()
        runCurrent()
        assertEquals("kasia", viewer.account.value?.username)
        assertEquals(3, vm.count.value)


        first.cancel()
        users.account = account(unread = 5, username = "kasia")
        users.meGate = CompletableDeferred()
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertEquals("kasia", viewer.account.value?.username, "the open menu must not flip to the guest's header while the answer is on its way")
        assertEquals(3, vm.count.value)

        users.meGate!!.complete(Unit)
        advanceUntilIdle()
        runCurrent()
        assertEquals(5, vm.count.value)
    }

    @Test
    fun aLogoutWhileThePollIsStoppedStillClearsTheViewerAndTheNumbersOnTheNextResume() = runTest(dispatcher) {
        users.account = account(unread = 3, username = "kasia")
        val session = loggedInSession(dispatcher)
        val vm = viewModel(session)
        val first = backgroundScope.launch { vm.pollWhileActive() }
        advanceUntilIdle()
        runCurrent()
        assertEquals("kasia", viewer.account.value?.username)

        first.cancel()
        session.logout()
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertNull(viewer.account.value, "nothing of the last account is shown to the guest who comes back")
        assertEquals(0, vm.count.value)
    }

    @Test
    fun aGuestIsNobodyWhateverWasLeftOver() = runTest(dispatcher) {
        viewer.set("left-over")
        val vm = viewModel(guestSession(dispatcher))
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertNull(viewer.username.value)
    }

    @Test
    fun loggingOutForgetsWhoTheViewerWasAndTheNextAccountIsLearnedAtLogin() = runTest(dispatcher) {
        users.account = account(unread = 2, username = "kasia")
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertNull(viewer.username.value, "a guest")
        session.login(FakeCredentials)
        runCurrent()
        assertEquals("kasia", viewer.username.value)

        session.logout()
        runCurrent()
        assertNull(viewer.username.value)

        users.account = account(unread = 0, username = "jan")
        session.login(FakeCredentials)
        runCurrent()
        assertEquals("jan", viewer.username.value)
    }

    @Test
    fun aFailedFirstPollIsRetriedSoonerThanAMinuteAndBacksOffUpToTheInterval() = runTest(dispatcher) {
        users.account = ApiResult.Err(ApiError.Network(RuntimeException("x")))
        val vm = viewModel(loggedInSession(dispatcher))
        assertEquals(60_000L, vm.nextDelay(0))
        assertEquals(10_000L, vm.nextDelay(1))
        assertEquals(20_000L, vm.nextDelay(2))
        assertEquals(40_000L, vm.nextDelay(3))
        assertEquals(60_000L, vm.nextDelay(4), "never longer than the interval")
        assertEquals(60_000L, vm.nextDelay(40))

        backgroundScope.launch { vm.pollWhileActive() }
        runCurrent()
        assertEquals(1, users.calls.count { it == "me" })
        users.account = account(2)
        advanceTimeBy(10_001)
        runCurrent()
        assertEquals(2, vm.count.value, "the retry came after ten seconds, not a minute")
        assertEquals(2, users.calls.count { it == "me" })
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(2, users.calls.count { it == "me" }, "after an answer the interval is a full minute again")
    }
}
