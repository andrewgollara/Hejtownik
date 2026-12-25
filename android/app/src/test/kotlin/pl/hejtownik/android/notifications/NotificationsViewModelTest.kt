package pl.hejtownik.android.notifications

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarLength
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.model.Account
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.NotificationScope
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val repo = FakeNotificationRepository()
    private val accountReads = FakeUserRepository()
    private val unread = UnreadNotificationsStore().apply { set(7) }
    private val messages = SnackbarController()
    private var logins = 0

    private var now: Instant = NotificationNow

    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    private fun viewModel(
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        controller: SnackbarController = messages,
        applicationScope: CoroutineScope = CoroutineScope(dispatcher),
        pollIntervalMillis: Long = NotificationsViewModel.POLL_INTERVAL_MILLIS,
    ) = NotificationsViewModel(
        notifications = repo,
        sessionManager = session,
        unread = unread,
        unreadCount = UnreadCountRefresher(accountReads, unread, ViewerStore()),
        messages = controller,
        strings = TestNotificationStrings,
        savedState = handle,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        uptimeMillis = { dispatcher.scheduler.currentTime },
        applicationScope = applicationScope,
        pollIntervalMillis = pollIntervalMillis,
    )

    private val NotificationsViewModel.current get() = state.value

    private fun page(vararg ids: String, read: Boolean = false) = ids.map {
        testNotification(uuid = it, readAt = if (read) Instant.parse("2026-10-04T11:30:00+02:00") else null)
    }

    private fun NotificationsViewModel.ids() = current.items.map { it.id }



    @Test
    fun aGuestNeverAsksForNotificationsNotEvenWhilePolling() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        val polling = backgroundPolling(vm)
        advanceTimeBy(10 * 60_000L)
        advanceUntilIdle()
        assertFalse(vm.current.loggedIn)
        assertEquals(emptyList(), repo.listCalls)
        polling.cancel()
    }



    @Test
    fun aLoggedInViewerGetsTheFirstPageOfTheirOwnNotifications() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel(loggedInSession(dispatcher))
        assertEquals(FeedLoadState.Initial, vm.current.loadState)
        advanceUntilIdle()
        assertTrue(vm.current.loggedIn)
        assertEquals(FeedLoadState.Content, vm.current.loadState)
        assertEquals(listOf("a", "b"), vm.ids())
        assertEquals(listOf(NotificationScope.My to 1), repo.listCalls)
    }

    @Test
    fun anEmptyFirstPageIsTheEmptyState() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.current.loadState)
        assertTrue(vm.current.endReached)
    }

    @Test
    fun nextPagesAreAppendedAndAnEmptyPageEndsTheList() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.pages[NotificationScope.My to 2] = page("c", "a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), vm.ids(), "a notification that came back on a later page is shown once")
        assertFalse(vm.current.endReached)
        vm.loadNext()
        advanceUntilIdle()
        assertTrue(vm.current.endReached, "page 3 is empty: the capped page count is only a guess")
        val calls = repo.listCalls.size
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(calls, repo.listCalls.size, "nothing is asked for past the end")
    }

    @Test
    fun aFailedFirstPageIsAnErrorByTypeWithARetry() = runTest(dispatcher) {
        repo.failure = ApiError.Server(503)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.Server), vm.current.loadState)

        repo.failure = null
        repo.pages[NotificationScope.My to 1] = page("a")
        vm.retry()
        advanceUntilIdle()
        assertEquals(listOf("a"), vm.ids())
    }

    @Test
    fun aPageTheModelCannotReadIsNeverSilent() = runTest(dispatcher) {

        repo.failure = ApiError.Decoding(path = "/account/notifications", detail = "missing uuid")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.Decoding), vm.current.loadState)
        assertTrue(vm.current.items.isEmpty())
    }

    @Test
    fun aFailedNextPageKeepsTheListAndWaitsForARetry() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.failure = ApiError.RateLimited(null)
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(FeedError.RateLimited, vm.current.appendError)
        assertEquals(listOf("a"), vm.ids())

        repo.failure = null
        repo.pages[NotificationScope.My to 2] = page("b")
        vm.retry()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), vm.ids())
        assertNull(vm.current.appendError)
    }



    @Test
    fun theScopeToggleReloadsFromTheFirstPageOfThatScope() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.pages[NotificationScope.Followed to 1] = page("f1", "f2")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.setScope(NotificationScope.Followed)
        assertEquals(FeedLoadState.Initial, vm.current.loadState)
        assertEquals(NotificationScope.Followed, vm.current.scope)
        advanceUntilIdle()
        assertEquals(listOf("f1", "f2"), vm.ids())
        assertEquals(NotificationScope.Followed to 1, repo.listCalls.last())
        val calls = repo.listCalls.size
        vm.setScope(NotificationScope.Followed)
        advanceUntilIdle()
        assertEquals(calls, repo.listCalls.size, "choosing the scope already chosen costs nothing")
    }

    @Test
    fun theScopeSurvivesProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        viewModel(loggedInSession(dispatcher), handle).setScope(NotificationScope.Followed)
        advanceUntilIdle()
        repo.listCalls.clear()
        val after = viewModel(loggedInSession(dispatcher), handle)
        assertEquals(NotificationScope.Followed, after.current.scope)
        advanceUntilIdle()
        assertEquals(listOf(NotificationScope.Followed to 1), repo.listCalls)
    }

    @Test
    fun anAnswerForTheScopeThePersonLeftNeverLandsInTheNewOne() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.pages[NotificationScope.Followed to 1] = page("f")
        repo.gate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        vm.setScope(NotificationScope.Followed)
        runCurrent()
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("f"), vm.ids())
    }



    @Test
    fun pullToRefreshKeepsTheListUnderTheIndicatorUntilTheNewPageArrives() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.pages[NotificationScope.My to 1] = page("n", "a")
        repo.gate = CompletableDeferred()
        vm.refresh()
        runCurrent()
        assertTrue(vm.current.refreshing)
        assertEquals(listOf("a"), vm.ids())
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("n", "a"), vm.ids())
        assertFalse(vm.current.refreshing)
    }

    @Test
    fun aFailedRefreshLeavesTheListAndSaysSo() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.failure = ApiError.Decoding("/account/notifications", "x")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), vm.ids())
        assertEquals(FeedError.Decoding, vm.current.refreshError)
        assertFalse(vm.current.refreshing)
    }



    @Test
    fun loggingInLoadsTheNotificationsAndLoggingOutClearsThem() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.listCalls)

        session.login(FakeCredentials)
        advanceUntilIdle()
        assertTrue(vm.current.loggedIn)
        assertEquals(listOf("a"), vm.ids())

        session.logout()
        advanceUntilIdle()
        assertFalse(vm.current.loggedIn)
        assertEquals(emptyList(), vm.ids(), "the previous viewer's notifications are gone")
        assertEquals(FeedLoadState.Initial, vm.current.loadState)
    }

    @Test
    fun anAnswerThatArrivesAfterLoggingOutIsDropped() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.gate = CompletableDeferred()
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(session)
        runCurrent()
        session.logout()
        runCurrent()
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList(), vm.ids())
        assertFalse(vm.current.loggedIn)
    }



    @Test
    fun markAllReadMarksTheListClearsTheBadgeAndSaysSo() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.hasUnread)
        vm.markAllRead { logins++ }
        assertTrue(vm.current.markingRead)
        advanceUntilIdle()
        assertEquals(1, repo.markAllReadCalls)
        assertFalse(vm.current.hasUnread)
        assertFalse(vm.current.markingRead)
        assertEquals(0, unread.count.value)
        assertEquals(SnackbarText.NotificationsMarkedRead, messages.current.value?.text)
        assertEquals(0, logins)
    }

    @Test
    fun aListPollInFlightWhenMarkAllReadSucceedsCannotTintARowAgain() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        backgroundScope.launch { vm.pollWhileShown() }
        repo.pages[NotificationScope.My to 1] = page("n", "a", "b")
        repo.gate = CompletableDeferred()
        advanceTimeBy(NotificationsViewModel.POLL_INTERVAL_MILLIS + 1)
        runCurrent()
        assertEquals(2, repo.listCalls.size, "the poll's request is out, held by the gate")

        repo.markAllReadGate = null
        vm.markAllRead { logins++ }

        runCurrent()
        assertFalse(vm.current.hasUnread)
        repo.gate!!.complete(Unit)
        runCurrent()

        assertEquals(listOf("n", "a", "b"), vm.ids())
        assertFalse(vm.current.hasUnread, "the answer predates the mark: its rows arrive read")
    }

    @Test
    fun aBadgePollInFlightWhenMarkAllReadSucceedsDoesNotBringTheOldCountBack() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        accountReads.account = ApiResult.Ok(pl.hejtownik.core.model.Account(username = "kasia", numUnreadNotifications = 5))
        accountReads.meGate = CompletableDeferred()
        val refresher = UnreadCountRefresher(accountReads, unread, ViewerStore())
        backgroundScope.launch { refresher.refresh() }
        runCurrent()

        vm.markAllRead { logins++ }
        runCurrent()
        assertEquals(0, unread.count.value)
        accountReads.meGate!!.complete(Unit)
        runCurrent()

        assertEquals(1, accountReads.calls.count { it == "me" }, "the poll asked once and has answered")
        assertEquals(0, unread.count.value, "a count asked before the clear is older than the clear")
    }

    @Test
    fun aFailureLeavesTheListAndTheBadgeAndOffersARetry() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markAllReadResult = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markAllRead { logins++ }
        advanceUntilIdle()
        assertTrue(vm.current.hasUnread)
        assertEquals(7, unread.count.value)
        val message = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkAllRead, FailureReason.Server, ""), message.text)
        assertEquals(SnackbarActionLabel.Retry, message.action?.label)

        repo.markAllReadResult = ApiResult.Ok(Unit)
        messages.performAction(message)
        advanceUntilIdle()
        assertFalse(vm.current.hasUnread)
        assertEquals(2, repo.markAllReadCalls)
    }

    @Test
    fun anEndedSessionOpensTheLoginWithoutAMessage() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markAllReadResult = ApiResult.Err(ApiError.Unauthorized)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markAllRead { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertNull(messages.current.value)
        assertTrue(vm.current.hasUnread)
    }

    @Test
    fun aSecondTapWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markAllReadGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markAllRead { logins++ }
        vm.markAllRead { logins++ }
        runCurrent()
        repo.markAllReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.markAllReadCalls)
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        vm.markAllRead { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals(0, repo.markAllReadCalls)
    }



    private fun TestScope.backgroundPolling(vm: NotificationsViewModel) = backgroundScope.launch { vm.pollWhileShown() }

    @Test
    fun pollingAsksAgainEveryMinuteNotSoonerAndShowsWhatIsNew() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        backgroundPolling(vm)
        runCurrent()
        assertEquals(1, repo.listCalls.size, "starting to poll right after a load does not repeat the load")

        repo.pages[NotificationScope.My to 1] = page("n", "a")
        advanceTimeBy(59_000)
        assertEquals(1, repo.listCalls.size, "not before a minute")
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(2, repo.listCalls.size)
        assertEquals(listOf("n", "a"), vm.ids())
        assertFalse(vm.current.refreshing, "a poll does not show the refresh indicator")

        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(3, repo.listCalls.size)
    }

    @Test
    fun pollingKeepsThePagesTheViewerHasAlreadyLoaded() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.pages[NotificationScope.My to 2] = page("c", "d")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.loadNext()
        advanceUntilIdle()
        backgroundPolling(vm)
        repo.pages[NotificationScope.My to 1] = page("n", "a")
        advanceTimeBy(61_000)
        runCurrent()

        assertEquals(listOf("n", "a", "b", "c", "d"), vm.ids())
    }

    @Test
    fun pollingUpdatesTheReadStateOfWhatIsAlreadyShown() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.items.single().unread)
        backgroundPolling(vm)
        repo.pages[NotificationScope.My to 1] = page("a", read = true)
        advanceTimeBy(61_000)
        runCurrent()
        assertFalse(vm.current.items.single().unread)
    }

    @Test
    fun aPollThatFailsIsSilentAndTheNextOneTriesAgain() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        backgroundPolling(vm)
        repo.failure = ApiError.Network(java.io.IOException())
        advanceTimeBy(61_000)
        runCurrent()
        assertEquals(listOf("a"), vm.ids())
        assertNull(vm.current.refreshError)
        assertEquals(FeedLoadState.Content, vm.current.loadState)

        repo.failure = null
        repo.pages[NotificationScope.My to 1] = page("n", "a")
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(listOf("n", "a"), vm.ids())
    }

    @Test
    fun comingBackAfterALongTimeRefreshesAtOnce() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        advanceTimeBy(10 * 60_000L)
        repo.pages[NotificationScope.My to 1] = page("n", "a")
        backgroundPolling(vm)
        runCurrent()
        assertEquals(listOf("n", "a"), vm.ids())
    }

    @Test
    fun noPollOverlapsAPullToRefreshOrANextPageInFlight() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        backgroundPolling(vm)
        repo.gate = CompletableDeferred()
        vm.refresh()
        runCurrent()
        val calls = repo.listCalls.size
        advanceTimeBy(61_000)
        runCurrent()
        assertEquals(calls, repo.listCalls.size, "the refresh in flight is the poll")
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun pollingStopsWhenTheSessionEndsAndStartsWhenOneBegins() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        advanceUntilIdle()
        backgroundPolling(vm)
        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(emptyList(), repo.listCalls, "a guest is never polled")

        session.login(FakeCredentials)
        advanceUntilIdle()
        val afterLogin = repo.listCalls.size
        assertEquals(1, afterLogin)
        advanceTimeBy(61_000)
        runCurrent()
        assertEquals(afterLogin + 1, repo.listCalls.size)

        session.logout()
        runCurrent()
        val afterLogout = repo.listCalls.size
        advanceTimeBy(10 * 60_000L)
        runCurrent()
        assertEquals(afterLogout, repo.listCalls.size, "no polling once logged out")
    }

    @Test
    fun aFailedFirstLoadIsNotRetriedByThePollSoItDoesNotFlashSkeletonsOffline() = runTest(dispatcher) {
        repo.failure = ApiError.Network(java.io.IOException())
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        backgroundPolling(vm)
        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(FeedLoadState.Error(FeedError.Network), vm.current.loadState)
        assertEquals(1, repo.listCalls.size)
    }

    @Test
    fun theAgesAreRecomputedWithoutAskingTheServer() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals("1 godz. temu", vm.current.items.single().timeLabel)
        now = Instant.parse("2026-10-04T14:00:00+02:00")
        vm.relabel()
        assertEquals("3 godz. temu", vm.current.items.single().timeLabel)
        assertEquals(1, repo.listCalls.size)
    }



    private fun NotificationsViewModel.unreadIds() = current.items.filter { it.unread }.map { it.id }

    @Test
    fun tappingARowMarksOnlyThatNotificationReadAtOnceAndDropsTheBadgeBeforeTheServerAnswers() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b", "c")
        repo.markReadGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        vm.markRead("b")
        runCurrent()

        assertEquals(listOf("a", "c"), vm.unreadIds(), "the row lost its tint while the request is still out")
        assertEquals(6, unread.count.value)
        assertEquals(listOf(listOf("b")), repo.markReadCalls)

        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a", "c"), vm.unreadIds())
        assertEquals(6, unread.count.value)
        assertNull(messages.current.value, "a success is not announced")
    }

    @Test
    fun tappingANewPostNotificationMarksItReadByItsUuidEvenThoughItLeadsToAPost() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(
            testNotification(
                uuid = "p", type = "followed_user_post", resourceName = "post", resourceAction = "create",
                raw = buildJsonObject { putJsonObject("resource_params") { put("slug", "nowy-wpis") } },
            ),
            testNotification(uuid = "q"),
        )
        accountReads.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 6))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(NotificationTarget.Post("nowy-wpis"), vm.current.items.first { it.id == "p" }.target)

        vm.markRead("p")
        advanceUntilIdle()

        assertEquals(listOf(listOf("p")), repo.markReadCalls)
        assertEquals(listOf("q"), vm.unreadIds())
        assertEquals(6, unread.count.value, "the badge shows the server's number afterwards")
    }

    @Test
    fun aNotificationThatIsAlreadyReadSendsNothing() = runTest(dispatcher) {
        unread.set(0)
        repo.pages[NotificationScope.My to 1] = page("a", read = true)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        unread.set(7)
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(emptyList(), repo.markReadCalls)
        assertEquals(7, unread.count.value)
    }

    @Test
    fun aNotificationThatIsNotOnTheListSendsNothing() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("elsewhere")
        advanceUntilIdle()
        assertEquals(emptyList(), repo.markReadCalls)
        assertEquals(7, unread.count.value)
    }

    @Test
    fun aSecondTapWhileTheFirstIsInFlightDoesNotMarkTwiceNorDropTheBadgeTwice() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()
        vm.markRead("a")
        runCurrent()
        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
        assertEquals(6, unread.count.value)
    }

    @Test
    fun tappingTheSameRowAgainAfterItWasMarkedSendsNothing() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(1, repo.markReadCalls.size)
        assertEquals(6, unread.count.value)
    }

    @Test
    fun aFailedMarkPutsTheTintAndTheBadgeBackAndSaysSo() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        repo.markReadGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        vm.markRead("a")
        runCurrent()
        assertEquals(6, unread.count.value, "optimistic first")
        assertEquals(listOf("b"), vm.unreadIds())
        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("a", "b"), vm.unreadIds())
        assertEquals(7, unread.count.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Server, ""), messages.current.value?.text)
    }

    @Test
    fun afterAFailureTheRowCanBeTappedAgain() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markReadResult = ApiResult.Err(ApiError.Network(java.io.IOException()))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        repo.markReadResult = ApiResult.Ok(1)
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(4, repo.markReadCalls.size, "three tries for the first tap (two retries), one for the second")
        assertEquals(emptyList(), vm.unreadIds())
        assertEquals(6, unread.count.value)
    }

    @Test
    fun anEndedSessionPutsTheRowBackWithoutAMessage() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markReadResult = ApiResult.Err(ApiError.Unauthorized)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(listOf("a"), vm.unreadIds())
        assertEquals(7, unread.count.value)
        assertNull(messages.current.value)
    }

    @Test
    fun aGuestSendsNothing() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(emptyList(), repo.markReadCalls)
    }

    @Test
    fun aPollThatArrivesWhileTheMarkIsInFlightDoesNotBringTheTintBack() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        backgroundPolling(vm)
        vm.markRead("a")
        runCurrent()
        advanceTimeBy(61_000)
        runCurrent()
        assertEquals(2, repo.listCalls.size, "the poll ran and the server still said unread")
        assertEquals(listOf("b"), vm.unreadIds())
    }

    @Test
    fun aRefreshAfterASuccessfulMarkShowsWhatTheServerSays() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()

        repo.pages[NotificationScope.My to 1] = page("c") + page("a", read = true) + page("b")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("c", "b"), vm.unreadIds())
    }

    @Test
    fun aMarkThatFailsAfterMarkAllSucceededDoesNotUndoMarkAll() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadGate = CompletableDeferred()
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()
        vm.markAllRead { logins++ }
        runCurrent()
        assertEquals(emptyList(), vm.unreadIds())
        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds())
        assertEquals(0, unread.count.value)
    }



    private fun serverCountsUnread(count: Int) {
        accountReads.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = count))
    }

    private fun postRow(id: String, slug: String = "moj-wpis") =
        testNotification(uuid = id, raw = buildJsonObject { put("post_slug", slug) })

    @Test
    fun aRowThatLeadsToAPostFlipsLocallyAndSendsNoWriteAtTheTap() = runTest(dispatcher) {



        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"), postRow("b", "inny"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertNotNull(vm.current.items.first { it.id == "a" }.target)

        vm.markRead("a")
        runCurrent()

        assertEquals(listOf("b"), vm.unreadIds(), "the tint is gone at once")
        assertEquals(6, unread.count.value, "and the badge dropped")
        assertEquals(emptyList(), repo.markReadCalls, "no per-row PUT at the tap")
        assertEquals(emptyList(), accountReads.calls, "the post screen refreshes the count after its own mark")
        assertNull(messages.current.value)
    }

    @Test
    fun aPostRowStaysReadOnTheNextRefreshBecauseItsOwnUuidIsWrittenAsAFallback() = runTest(dispatcher) {

        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds())
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds())
    }

    @Test
    fun aSuccessfulMarkAsksTheServerForTheRealUnreadNumber() = runTest(dispatcher) {

        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Ok(3)
        serverCountsUnread(4)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(4, unread.count.value)
        assertEquals(1, accountReads.calls.count { it == "me" })
        assertEquals(1, repo.listCalls.size, "a count above zero needs no list refresh")
    }

    @Test
    fun aSuccessWithoutACountStillRefreshesTheBadgeButNotTheList() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Ok(null)
        serverCountsUnread(6)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(6, unread.count.value)
        assertEquals(1, repo.listCalls.size)
        assertEquals(listOf("b"), vm.unreadIds())
    }

    @Test
    fun aServerThatMarkedNothingAndStillHoldsTheRowUnreadPutsItBackWithAMessage() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Ok(0)
        repo.markReadGate = CompletableDeferred()
        serverCountsUnread(7)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        vm.markRead("a")
        runCurrent()
        assertEquals(listOf("b"), vm.unreadIds(), "optimistic while the request is out")

        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, repo.listCalls.size, "marked == 0: the list is asked for again")
        assertEquals(listOf("a", "b"), vm.unreadIds(), "the server still has it unread, so the row says so")
        assertEquals(7, unread.count.value, "and the badge is the server's")
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Other, ""), messages.current.value?.text, "and the person is told")
    }

    @Test
    fun aFailedMarkDoesNotAskForTheCountItPutsTheNumberBackItself() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        serverCountsUnread(1)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(emptyList(), accountReads.calls)
        assertEquals(7, unread.count.value)
    }






    private suspend fun TestScope.swipeSetup(vararg ids: String = arrayOf("a", "b", "c")): NotificationsViewModel {
        repo.pages[NotificationScope.My to 1] = page(*ids)
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        return vm
    }

    private fun TestScope.letTheSnackbarGo() {
        messages.dismissed(messages.current.value!!)
        advanceTimeBy(NotificationsViewModel.UNDO_GRACE_MILLIS + 1)
        runCurrent()
    }

    @Test
    fun aSwipeMarksTheRowReadAtOnceDropsTheBadgeAndOffersAnUndoButSendsNothingYet() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()

        assertEquals(listOf("b", "c"), vm.unreadIds())
        assertEquals(6, unread.count.value)
        val message = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.NotificationMarkedRead("a"), message.text)
        assertEquals(SnackbarActionLabel.Undo, message.action?.label)
        assertEquals(SnackbarLength.Short, message.length)
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(emptyList(), repo.markReadCalls, "the undo is still on screen")
    }

    @Test
    fun onceTheSnackbarIsGoneTheMarkIsSentEvenForARowThatLeadsToAPost() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(postRow("p"))
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        vm.markReadWithUndo("p")
        runCurrent()
        letTheSnackbarGo()

        assertEquals(listOf(listOf("p")), repo.markReadCalls)
        assertEquals(emptyList(), vm.unreadIds())
        assertEquals(6, unread.count.value)
    }

    @Test
    fun undoBringsTheTintAndTheBadgeBackAndSendsNothingEver() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()
        assertTrue(messages.performAction(messages.current.value!!))
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(listOf("a", "b", "c"), vm.unreadIds())
        assertEquals(7, unread.count.value)
        assertEquals(emptyList(), repo.markReadCalls)
    }

    @Test
    fun aPollDuringTheUndoWindowDoesNotBringTheTintBack() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b", "c")
        val vm = viewModel(loggedInSession(dispatcher), pollIntervalMillis = 5_000)
        runCurrent()
        backgroundPolling(vm)
        vm.markReadWithUndo("a")
        runCurrent()
        advanceTimeBy(12_000)
        runCurrent()
        assertTrue(repo.listCalls.size >= 3, "the polls ran and the server still said unread: ${repo.listCalls}")
        assertEquals(listOf("b", "c"), vm.unreadIds())
        assertEquals(emptyList(), repo.markReadCalls, "and the undo is still on screen")
    }

    @Test
    fun aSwipeOnAReadRowAnUnknownRowOrAsAGuestDoesNothing() = runTest(dispatcher) {
        unread.set(0)
        repo.pages[NotificationScope.My to 1] = page("a", read = true)
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        unread.set(7)
        vm.markReadWithUndo("a")
        vm.markReadWithUndo("elsewhere")
        val guest = viewModel(guestSession(dispatcher))
        guest.markReadWithUndo("a")
        runCurrent()
        assertNull(messages.current.value)
        assertEquals(7, unread.count.value)
        assertEquals(emptyList(), repo.markReadCalls)
    }

    @Test
    fun swipingTheSameRowTwiceDoesNotCountItTwice() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        vm.markReadWithUndo("a")
        runCurrent()
        letTheSnackbarGo()
        assertEquals(6, unread.count.value)
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
    }

    @Test
    fun twoSwipesGetTwoUndosAndTwoWritesOneAfterTheOther() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        vm.markReadWithUndo("b")
        runCurrent()
        assertEquals(SnackbarText.NotificationMarkedRead("a"), messages.current.value?.text)
        letTheSnackbarGo()
        assertEquals(listOf(listOf("a")), repo.markReadCalls, "b is still waiting behind a's snackbar")
        assertEquals(SnackbarText.NotificationMarkedRead("b"), messages.current.value?.text)
        letTheSnackbarGo()
        assertEquals(listOf(listOf("a"), listOf("b")), repo.markReadCalls)
        assertEquals(listOf("c"), vm.unreadIds())
    }

    @Test
    fun aFailedWriteAfterASwipePutsTheRowAndTheBadgeBackAndSaysSo() = runTest(dispatcher) {
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()
        letTheSnackbarGo()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), vm.unreadIds())
        assertEquals(7, unread.count.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Server, ""), messages.current.value?.text)
    }

    @Test
    fun aSwipeWhoseSnackbarNeverShowsIsStillSentAfterTheFallback() = runTest(dispatcher) {

        val tiny = SnackbarController(maxQueued = 0)
        tiny.show(pl.hejtownik.android.interact.SnackbarMessage(SnackbarText.PostPublished))
        repo.pages[NotificationScope.My to 1] = page("a")
        val vm = viewModel(loggedInSession(dispatcher), controller = tiny)
        runCurrent()
        vm.markReadWithUndo("a")
        advanceTimeBy(NotificationsViewModel.UNDO_FALLBACK_MILLIS - 1)
        runCurrent()
        assertEquals(emptyList(), repo.markReadCalls)
        advanceTimeBy(NotificationsViewModel.UNDO_GRACE_MILLIS + 2)
        runCurrent()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
    }

    @Test
    fun leavingTheScreenSendsTheMarksStillWaitingBecauseThePersonDidSwipe() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()
        vm.flushPendingReads()
        runCurrent()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, repo.markReadCalls.size, "and not a second time when the snackbar goes")
    }

    @Test
    fun markAllReadMakesAPendingSwipeAndItsUndoMoot() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()
        val swipeMessage = messages.current.value!!
        vm.markAllRead {}
        runCurrent()
        assertEquals(emptyList(), vm.unreadIds())
        messages.performAction(swipeMessage)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(emptyList(), vm.unreadIds(), "an undo after the server marked everything read must not show a false unread row")
        assertEquals(emptyList(), repo.markReadCalls, "the bulk call already did it")
        assertEquals(0, unread.count.value)
    }

    private fun unreadRow() = NotificationItem("u", NotificationKind.Like, "t", null, true, "", NotificationNow, null)



    private fun clear(vm: NotificationsViewModel) {
        val store = ViewModelStore()
        ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = vm as T
            },
        )[NotificationsViewModel::class.java]
        store.clear()
    }

    @Test
    fun theUndoWindowIsNotCutShortWhileTheSnackbarIsStillOnScreen() = runTest(dispatcher) {

        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()
        advanceTimeBy(NotificationsViewModel.UNDO_FALLBACK_MILLIS * 3)
        runCurrent()
        assertEquals(emptyList(), repo.markReadCalls, "still on screen, so still undoable")
        assertEquals(SnackbarText.NotificationMarkedRead("a"), messages.current.value?.text)
        letTheSnackbarGo()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
    }

    @Test
    fun leavingTheScreenTakesTheStaleUndoOffTheScreenAndOutOfTheQueue() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        vm.markReadWithUndo("b")
        runCurrent()
        assertEquals(SnackbarText.NotificationMarkedRead("a"), messages.current.value?.text)
        vm.flushPendingReads()
        runCurrent()
        assertNull(messages.current.value, "neither the one on screen nor the one waiting survives: their Cofnij would do nothing")
        assertEquals(listOf(listOf("a", "b")), repo.markReadCalls.map { it.sorted() })
    }

    @Test
    fun clearingTheViewModelFlushesThroughOnClearedItself() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        runCurrent()
        clear(vm)
        runCurrent()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
        assertNull(messages.current.value)
    }

    @Test
    fun aWriteInFlightWhenTheViewModelIsClearedStillFinishesAndAsksForTheBadge() = runTest(dispatcher) {
        serverCountsUnread(2)
        val vm = swipeSetup()
        repo.markReadGate = CompletableDeferred()
        vm.markReadWithUndo("a")
        runCurrent()
        letTheSnackbarGo()
        assertEquals(listOf(listOf("a")), repo.markReadCalls, "the write is out and waiting for the server")
        clear(vm)
        runCurrent()
        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue("me" in accountReads.calls, "the application's scope carried on: the badge was asked for after the answer")
        assertEquals(2, unread.count.value)
    }

    @Test
    fun aWriteInFlightWhenTheViewModelIsClearedPutsTheBadgeBackIfTheServerRefuses() = runTest(dispatcher) {
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        val vm = swipeSetup()
        repo.markReadGate = CompletableDeferred()
        vm.markReadWithUndo("a")
        runCurrent()
        letTheSnackbarGo()
        clear(vm)
        runCurrent()
        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(7, unread.count.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Server, ""), messages.current.value?.text)
    }

    @Test
    fun markAllReadTakesThePendingUndosOffTheScreen() = runTest(dispatcher) {
        val vm = swipeSetup()
        vm.markReadWithUndo("a")
        vm.markReadWithUndo("b")
        runCurrent()
        vm.markAllRead {}
        runCurrent()
        assertEquals(SnackbarText.NotificationsMarkedRead, messages.current.value?.text, "only the bulk message is left")
        messages.dismissed(messages.current.value!!)
        assertNull(messages.current.value, "no stale Cofnij was waiting behind it")
    }

    @Test
    fun aSwipeWhileMarkAllReadIsInFlightIsMootOnceItSucceeds() = runTest(dispatcher) {
        val vm = swipeSetup()
        repo.markAllReadGate = CompletableDeferred()
        vm.markAllRead {}
        runCurrent()
        vm.markReadWithUndo("a")
        runCurrent()
        assertEquals(SnackbarText.NotificationMarkedRead("a"), messages.current.value?.text)
        repo.markAllReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds())
        assertEquals(emptyList(), repo.markReadCalls, "the bulk call covered it")
        assertEquals(SnackbarText.NotificationsMarkedRead, messages.current.value?.text)
        assertEquals(0, unread.count.value)
    }

    @Test
    fun aSwipeWhileMarkAllReadIsInFlightStillWorksIfThatFails() = runTest(dispatcher) {
        val vm = swipeSetup()
        repo.markAllReadResult = ApiResult.Err(ApiError.Server(500))
        repo.markAllReadGate = CompletableDeferred()
        vm.markAllRead {}
        runCurrent()
        vm.markReadWithUndo("a")
        runCurrent()
        repo.markAllReadGate!!.complete(Unit)
        runCurrent()

        letTheSnackbarGo()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)
    }

    @Test
    fun loggingOutDropsAPendingSwipeAndItsSnackbarWithoutSendingAnything() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(session)
        advanceUntilIdle()
        vm.markReadWithUndo("a")
        runCurrent()
        session.logout()
        advanceUntilIdle()

        assertEquals(emptyList(), repo.markReadCalls)
        assertNull(messages.current.value, "no Cofnij is left for a viewer who is gone")
        assertEquals(emptyList(), vm.ids())
    }

    @Test
    fun aBadgeAlreadyAtZeroStaysZeroThroughASwipeAndItsUndo() = runTest(dispatcher) {
        unread.set(0)
        val vm = swipeSetup("a")
        vm.markReadWithUndo("a")
        runCurrent()
        assertEquals(0, unread.count.value, "never below zero")
        messages.performAction(messages.current.value!!)
        assertEquals(0, unread.count.value, "an undo gives back only what the swipe took")
        assertEquals(listOf("a"), vm.unreadIds())
    }

    @Test
    fun relabelMovesARowToTheNextDaysGroupWhenMidnightPasses() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(testNotification(uuid = "a", createdAt = Instant.parse("2026-10-04T11:00:00+02:00")))
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        assertEquals(listOf(NotificationDay.Today), groupByDay(vm.current.items).map { it.day })
        now = Instant.parse("2026-10-05T00:30:00+02:00")
        vm.relabel()
        assertEquals(listOf(NotificationDay.Yesterday), groupByDay(vm.current.items).map { it.day })
        now = Instant.parse("2026-10-07T09:00:00+02:00")
        vm.relabel()
        assertEquals(listOf(NotificationDay.Earlier), groupByDay(vm.current.items).map { it.day })
    }



    @Test
    fun markAllReadIsOfferedWhileSomethingIsUnreadOrTheBadgeSaysSo() {
        assertTrue(NotificationsUiState(loggedIn = true, items = listOf(unreadRow())).canMarkAllRead(badgeCount = 0))
        assertTrue(
            NotificationsUiState(loggedIn = true, items = listOf(unreadRow().copy(unread = false))).canMarkAllRead(badgeCount = 5),
            "the first page is all read but the account has more unread elsewhere",
        )
        assertFalse(NotificationsUiState(loggedIn = true, items = listOf(unreadRow().copy(unread = false))).canMarkAllRead(badgeCount = 0))
        assertFalse(NotificationsUiState(loggedIn = false, items = listOf(unreadRow())).canMarkAllRead(badgeCount = 3), "a guest has nothing")
        assertFalse(NotificationsUiState(loggedIn = true, items = listOf(unreadRow()), markingRead = true).canMarkAllRead(badgeCount = 3), "a call is already out")
    }

    @Test
    fun theTopBarShowsMarkAllForAListOrABadgeButNeverForAGuest() {
        assertTrue(NotificationsUiState(loggedIn = true, items = listOf(unreadRow())).showsMarkAllRead(badgeCount = 0))
        assertTrue(NotificationsUiState(loggedIn = true).showsMarkAllRead(badgeCount = 2), "an empty followed list, but unread notifications elsewhere")
        assertFalse(NotificationsUiState(loggedIn = true).showsMarkAllRead(badgeCount = 0))
        assertFalse(NotificationsUiState(loggedIn = false, items = listOf(unreadRow())).showsMarkAllRead(badgeCount = 4))
    }

    @Test
    fun theBulkCallStillWorksWhenOnlyTheBadgeKnewAboutUnreadOnes() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", read = true)
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        assertTrue(vm.current.canMarkAllRead(badgeCount = unread.count.value))
        vm.markAllRead {}
        advanceUntilIdle()
        assertEquals(1, repo.markAllReadCalls)
        assertEquals(0, unread.count.value)
    }



    @Test
    fun withoutAnyRowFlagTheNewestRowsUpToTheBadgeAreShownUnread() = runTest(dispatcher) {
        unread.set(2)
        repo.pages[NotificationScope.My to 1] = page("a", "b", "c", read = true)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf(true, true, false), vm.current.items.map { it.unread })
    }

    @Test
    fun aListThatFlagsItsOwnUnreadRowsIsNotTouchedByTheFallback() = runTest(dispatcher) {
        unread.set(3)
        repo.pages[NotificationScope.My to 1] = listOf(
            testNotification(uuid = "a", readAt = Instant.parse("2026-10-04T11:30:00+02:00")),
            testNotification(uuid = "b"),
            testNotification(uuid = "c", readAt = Instant.parse("2026-10-04T11:30:00+02:00")),
        )
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf(false, true, false), vm.current.items.map { it.unread })
    }

    @Test
    fun theFallbackNeverTouchesTheFollowedScope() = runTest(dispatcher) {
        unread.set(2)
        repo.pages[NotificationScope.Followed to 1] = page("a", "b", read = true)
        val vm = viewModel(loggedInSession(dispatcher), SavedStateHandle(mapOf(NotificationsViewModel.KEY_SCOPE to NotificationScope.Followed.name)))
        advanceUntilIdle()
        assertEquals(listOf(false, false), vm.current.items.map { it.unread })
    }

    @Test
    fun aRowReadByTapStaysReadAfterAPoll() = runTest(dispatcher) {
        unread.set(2)
        repo.pages[NotificationScope.My to 1] = page("a", "b", "c", read = true)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.markRead("a")
        advanceTimeBy(NotificationsViewModel.POLL_INTERVAL_MILLIS + 1)
        val polling = launch { vm.pollWhileShown() }
        advanceTimeBy(NotificationsViewModel.POLL_INTERVAL_MILLIS + 1)
        runCurrent()
        assertEquals(listOf(false, true, false), vm.current.items.map { it.unread })
        polling.cancel()
    }

    @Test
    fun theShapeReportCoversTheFirstThreeNotificationsOfTheListAndNothingElse() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = List(4) {
            testNotification(uuid = "id-$it", excerpt = "tajny", raw = buildJsonObject { put("uuid", "id-$it"); put("type", "post_comment") })
        }
        val vm = viewModel(loggedInSession(dispatcher))
        assertNull(vm.shapeReport())
        advanceUntilIdle()
        val report = vm.shapeReport()!!
        assertEquals(3, report.lines().size)
        assertTrue("type: string=post_comment" in report)
        assertFalse("id-" in report || "tajny" in report)
    }
}
