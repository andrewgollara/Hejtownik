package pl.hejtownik.android.notifications

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.repo.NotificationScope
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsReadStateTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val repo = FakeNotificationRepository()
    private val accountReads = FakeUserRepository()
    private val unread = UnreadNotificationsStore().apply { set(7) }
    private val messages = SnackbarController()
    private var now: Instant = NotificationNow
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    private suspend fun viewModel(session: SessionManager? = null) = NotificationsViewModel(
        notifications = repo,
        sessionManager = session ?: loggedInSession(dispatcher),
        unread = unread,
        unreadCount = UnreadCountRefresher(accountReads, unread, ViewerStore()),
        messages = messages,
        strings = TestNotificationStrings,
        savedState = SavedStateHandle(),
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        uptimeMillis = { dispatcher.scheduler.currentTime },
        applicationScope = CoroutineScope(dispatcher),
    )

    private val NotificationsViewModel.current get() = state.value
    private fun NotificationsViewModel.unreadIds() = current.items.filter { it.unread }.map { it.id }
    private fun serverCountsUnread(count: Int) {
        accountReads.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = count))
    }

    private fun page(vararg ids: String, read: Boolean = false) =
        ids.map { testNotification(uuid = it, readAt = if (read) Instant.parse("2026-10-04T11:30:00+02:00") else null) }

    private fun postRow(id: String, slug: String = "moj-wpis") = testNotification(uuid = id, raw = buildJsonObject { put("post_slug", slug) })

    private fun questRow(id: String) =
        testNotification(uuid = id, type = "user_quest", sender = null, excerpt = "Wyzwanie ukończone", resourceName = "quest", resourceAction = "complete")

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

    private fun TestScope.backgroundPolling(vm: NotificationsViewModel) = backgroundScope.launch { vm.pollWhileShown() }



    @Test
    fun aRowThatLeadsToAPostIsWrittenByItsUuidAfterTheGraceIfTheServerStillHasItUnread() = runTest(dispatcher) {

        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"), postRow("b", "inny"))
        val vm = viewModel()
        advanceUntilIdle()

        vm.markRead("a")
        runCurrent()
        assertEquals(emptyList(), repo.markReadCalls, "nothing at the tap: the post screen asks which notifications are new first")

        advanceTimeBy(NotificationsViewModel.POST_MARK_GRACE_MILLIS + 1)
        runCurrent()
        assertEquals(listOf(listOf("a")), repo.markReadCalls, "after the grace the notification itself is written, once")
        assertEquals(listOf("b"), vm.unreadIds())
    }

    @Test
    fun aTapWriteIsNotCancelledWhenTheScreenGoesAway() = runTest(dispatcher) {
        serverCountsUnread(5)
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadGate = CompletableDeferred()
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()
        assertEquals(listOf(listOf("a")), repo.markReadCalls)

        clear(vm)
        runCurrent()
        repo.markReadGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue("me" in accountReads.calls, "the write carried on in the application's scope and asked for the badge")
        assertEquals(5, unread.count.value)
    }

    @Test
    fun aFailedWriteIsRetriedAndASecondTrySucceedsWithoutAMessage() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResults += ApiResult.Err(ApiError.Server(503))
        val vm = viewModel()
        advanceUntilIdle()

        vm.markRead("a")
        runCurrent()
        assertEquals(1, repo.markReadCalls.size)
        assertEquals(listOf("b"), vm.unreadIds(), "still read on screen while it is retried")
        advanceUntilIdle()

        assertEquals(listOf(listOf("a"), listOf("a")), repo.markReadCalls)
        assertEquals(listOf("b"), vm.unreadIds())
        assertNull(messages.current.value)
    }

    @Test
    fun aWriteThatKeepsFailingGivesUpAfterTheRetriesPutsTheRowBackAndSaysSo() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel()
        advanceUntilIdle()

        vm.markRead("a")
        advanceUntilIdle()

        assertEquals(3, repo.markReadCalls.size, "one try and two retries, no storm")
        assertEquals(listOf("a", "b"), vm.unreadIds())
        assertEquals(7, unread.count.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Server, ""), messages.current.value?.text)
    }



    @Test
    fun aListAskedForBeforeTheWriteAnsweredButArrivingAfterItCannotBringTheTintBack() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel()
        advanceUntilIdle()

        repo.gate = CompletableDeferred()
        vm.refresh()
        runCurrent()
        assertTrue(vm.current.refreshing)
        vm.markRead("a")
        runCurrent()
        assertEquals(1, repo.markReadCalls.size, "the write is done while the list is still on its way")

        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("b"), vm.unreadIds(), "the list predates the write: the row stays read")
    }

    @Test
    fun aRowReadByTapStaysReadWhenALaterRefreshStillSaysUnreadBecauseTheServerLagsBehind() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(1, repo.markReadCalls.size)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("b"), vm.unreadIds(), "the write succeeded: a refresh does not resurrect the row")
    }

    @Test
    fun aRowThatLeadsToAPostStaysReadThroughRefreshesWhileItsPostMarkIsOutstanding() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"))
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()

        vm.refresh()
        runCurrent()
        assertEquals(emptyList(), vm.unreadIds(), "the post screen's mark may still be out: the row is not resurrected")
    }

    @Test
    fun onceTheServerReportsTheRowReadTheLocalMemoryIsDroppedAndANewUnreadShowsAsUnread() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()

        repo.pages[NotificationScope.My to 1] = page("a", read = true) + page("b")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("b"), vm.unreadIds())


        repo.pages[NotificationScope.My to 1] = page("a", "b")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), vm.unreadIds())
    }

    @Test
    fun aGroupThatGotNewUnreadMembersAfterTheTapShowsUnreadAgain() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(testNotification(uuid = "g", unreadCount = 2))
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("g")
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds())

        repo.pages[NotificationScope.My to 1] = listOf(testNotification(uuid = "g", unreadCount = 3))
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("g"), vm.unreadIds())
    }

    @Test
    fun aServerThatMarkedNothingAndStillHasTheRowUnreadPutsItBackAndSaysSoInsteadOfLettingItReappearSilently() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Ok(0)
        serverCountsUnread(7)
        val vm = viewModel()
        advanceUntilIdle()

        vm.markRead("a")
        advanceUntilIdle()

        assertEquals(listOf("a", "b"), vm.unreadIds())
        assertEquals(7, unread.count.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Other, ""), messages.current.value?.text)
        assertEquals(emptyList(), repo.markPostReadCalls, "no post to fall back on")
    }

    @Test
    fun aServerThatMarkedNothingBecauseTheRowWasAlreadyReadElsewhereIsNotAFailure() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        repo.markReadResult = ApiResult.Ok(0)
        serverCountsUnread(1)
        val vm = viewModel()
        advanceUntilIdle()

        repo.pages[NotificationScope.My to 1] = page("a", read = true) + page("b")

        vm.markRead("a")
        advanceUntilIdle()

        assertEquals(listOf("b"), vm.unreadIds())
        assertNull(messages.current.value)
    }

    @Test
    fun aServerThatMarkedNothingForARowOfAPostIsAskedToMarkThePostInstead() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(postRow("a", "moj-wpis"), postRow("b", "inny"))
        repo.markReadResult = ApiResult.Ok(0)
        serverCountsUnread(1)
        val vm = viewModel()
        advanceUntilIdle()

        vm.markRead("a")
        advanceUntilIdle()

        assertEquals(listOf("moj-wpis" to false), repo.markPostReadCalls)
        assertEquals(listOf("b"), vm.unreadIds())
        assertNull(messages.current.value)
    }



    @Test
    fun aQuestNotificationHasNoTargetAndTappingItMarksItReadOnTheServerAndKeepsItRead() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(questRow("q"), testNotification(uuid = "b"))
        val vm = viewModel()
        advanceUntilIdle()
        val row = vm.current.items.first { it.id == "q" }
        assertNull(row.target)
        assertTrue(row.unread)

        vm.markRead("q")
        advanceUntilIdle()
        assertEquals(listOf(listOf("q")), repo.markReadCalls)
        assertEquals(listOf("b"), vm.unreadIds())

        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("b"), vm.unreadIds())
    }

    @Test
    fun aQuestNotificationCanBeSwipedReadAndStaysRead() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(questRow("q"))
        val vm = viewModel()
        advanceUntilIdle()
        vm.markReadWithUndo("q")
        runCurrent()
        messages.dismissed(messages.current.value!!)
        advanceTimeBy(NotificationsViewModel.UNDO_GRACE_MILLIS + 1)
        runCurrent()
        assertEquals(listOf(listOf("q")), repo.markReadCalls)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds())
    }

    @Test
    fun theBulkActionCoversAQuestNotificationAndNoLaterListBringsItBack() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(questRow("q"), testNotification(uuid = "b"))
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.current.canMarkAllRead(badgeCount = 7))

        vm.markAllRead {}
        advanceUntilIdle()
        assertEquals(1, repo.markAllReadCalls)
        assertEquals(emptyList(), vm.unreadIds())

        vm.refresh()
        advanceUntilIdle()
        assertEquals(emptyList(), vm.unreadIds(), "the bulk write succeeded: the quest row is not resurrected by the next list")
    }

    @Test
    fun aQuestNotificationTheServerRefusesToMarkIsNeverSilentlyUnreadAgain() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(questRow("q"))
        repo.markReadResult = ApiResult.Ok(0)
        serverCountsUnread(1)
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("q")
        advanceUntilIdle()
        assertEquals(listOf("q"), vm.unreadIds())
        assertNotNull(messages.current.value, "the failure is visible")
    }



    @Test
    fun aWriteWaitingForItsGraceIsNeverSentForAnotherViewerWhoLoggedInMeanwhile() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"))
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(session)
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()

        clear(vm)
        runCurrent()
        session.logout()
        session.login(Credentials(username = "ktos-inny", password = "not-a-real-password"))
        advanceUntilIdle()

        advanceTimeBy(NotificationsViewModel.POST_MARK_GRACE_MILLIS + 1)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.markReadCalls, "no write for the new session")
        assertEquals(emptyList(), repo.markPostReadCalls)
        assertEquals(emptyList(), accountReads.calls, "and no badge read on its behalf")
        assertNull(messages.current.value)
    }

    @Test
    fun aRetryWaitingOnTheOldViewerNeverTouchesTheBadgeOrTheSnackbarOfTheNextOne() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a")
        repo.markReadResult = ApiResult.Err(ApiError.Server(500))
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(session)
        advanceUntilIdle()
        unread.set(3)
        vm.markRead("a")
        runCurrent()
        assertEquals(1, repo.markReadCalls.size)
        assertEquals(2, unread.count.value)

        clear(vm)
        runCurrent()
        session.logout()
        session.login(Credentials(username = "ktos-inny", password = "not-a-real-password"))
        unread.set(9)
        advanceUntilIdle()

        assertEquals(1, repo.markReadCalls.size, "the retries stop with the viewer")
        assertEquals(9, unread.count.value, "the next viewer's badge is not corrected for a failure of the last one")
        assertNull(messages.current.value)
    }

    @Test
    fun markAllDuringTheGraceOfAPostRowSendsNoWriteForIt() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"), testNotification(uuid = "b"))
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()
        vm.markAllRead {}
        advanceUntilIdle()
        assertEquals(1, repo.markAllReadCalls)
        assertEquals(emptyList(), repo.markReadCalls)
    }

    @Test
    fun aPostRowTheServerAlreadyShowedReadWhileWaitingIsNotWrittenAgain() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = listOf(postRow("a"), testNotification(uuid = "b"))
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        runCurrent()

        repo.pages[NotificationScope.My to 1] = page("a", read = true) + page("b")
        vm.refresh()
        runCurrent()

        advanceUntilIdle()
        assertEquals(emptyList(), repo.markReadCalls, "nothing left to write")
        assertEquals(listOf("b"), vm.unreadIds())
    }

    @Test
    fun theMinutePollKeepsARowReadThatTheServerStillCallsUnread() = runTest(dispatcher) {
        repo.pages[NotificationScope.My to 1] = page("a", "b")
        val vm = viewModel()
        advanceUntilIdle()
        vm.markRead("a")
        advanceUntilIdle()
        assertEquals(1, repo.markReadCalls.size)

        val polling = backgroundPolling(vm)
        advanceTimeBy(NotificationsViewModel.POLL_INTERVAL_MILLIS + 1)
        runCurrent()
        assertTrue(repo.listCalls.size >= 2, "the poll asked again")
        assertEquals(listOf("b"), vm.unreadIds())
        polling.cancel()
    }
}
