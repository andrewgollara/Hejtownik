package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.editor.KnownPeople
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.repo.ConversationListStatus
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class MessagesViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val clock = TestClock()
    private val repo = FakeConversationRepository(clock)
    private val unread = UnreadMessagesStore()
    private val access = MessagingAccessStore(clock)
    private val blocked = BlockedUsersStore()
    private val known = KnownPeople()
    private val snack = SnackbarController()
    private val viewer = ViewerStore().apply { set("kasia") }
    private val seenState = MemoryMessagingState(MessagingState(account = "kasia"))

    private fun viewModel(session: SessionManager) = MessagesViewModel(
        conversations = repo,
        sessionManager = session,
        viewer = viewer,
        unreadMessages = unread,
        accessStore = access,
        blocked = blocked,
        messages = snack,
        strings = TestMessageStrings,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        seen = MessageSeen(seenState),
        knownPeople = known,
    )

    private val MessagesViewModel.current get() = state.value
    private fun MessagesViewModel.names() = current.rows.map { it.name }
    private fun TestScope.polling(vm: MessagesViewModel): Job = backgroundScope.launch { vm.pollWhileShown() }

    private fun fill(vararg names: String) {
        repo.active.clear()
        names.forEachIndexed { i, name -> repo.active += conversation("c$i-$name", with = name) }
    }

    @Test
    fun aGuestNeverAsksForAnythingNotEvenWhilePolling() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        polling(vm)
        advanceTimeBy(10 * 60_000L)
        advanceUntilIdle()
        assertFalse(vm.current.loggedIn)
        assertEquals(emptyList(), repo.calls, "no probe, no list, no poll")
    }

    @Test
    fun theFirstOpeningProbesOnceAndThenLoadsTheList() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("checkAccess", "list:active::0"), repo.calls)
        assertEquals(MessagingAccess.Verified, vm.current.access)
        assertEquals(FeedLoadState.Content, vm.current.loadState)
        assertEquals(listOf("anna_test", "bartek_test"), vm.names())
    }

    @Test
    fun theConversationsOnTheListAreRecordedAsSeenAndNeverAnnouncedLater() = runTest(dispatcher) {
        repo.active += conversation("c-unread", with = "anna_test", isRead = false, last = message("m-unread", author = "anna_test"))
        repo.active += conversation("c-read", with = "bartek_test", isRead = true, last = message("m-read", author = "bartek_test"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, vm.current.loadState)
        assertEquals(mapOf("c-unread" to "m-unread", "c-read" to "m-read"), seenState.state.value.announced, "listShown was called with what the list shows")
        assertTrue(selectCandidates(repo.active, "kasia", seenState.state.value.announced, baselined = true).candidates.isEmpty(), "the unread one is seen: the background never announces it")
    }

    @Test
    fun aVerifiedAccountIsNotProbedAgain() = runTest(dispatcher) {
        fill("anna_test")
        access.bind("kasia")
        access.set("kasia", MessagingAccess.Verified)
        viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("list:active::0"), repo.calls)
    }

    @Test
    fun anAccountWithoutAccessGetsOneCalmStateAndNoRequestsAfterTheProbe() = runTest(dispatcher) {
        repo.access = ApiResult.Ok(MessagingAccess.NoAccess(clock.now()))
        val vm = viewModel(loggedInSession(dispatcher))
        polling(vm)
        advanceTimeBy(10 * 60_000L)
        advanceUntilIdle()
        assertEquals(listOf("checkAccess"), repo.calls, "the probe is the only request; the poll does nothing")
        assertIs<MessagingAccess.NoAccess>(vm.current.access)
        assertFalse(vm.current.canRecheck)
    }

    @Test
    fun theProbeIsRepeatedOnlyByTheUserAndOnlyAfterADay() = runTest(dispatcher) {
        repo.access = ApiResult.Ok(MessagingAccess.NoAccess(clock.now()))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("checkAccess"), repo.calls, "too soon: nothing is sent")

        clock.advance(24.hours)
        repo.access = ApiResult.Ok(MessagingAccess.Verified)
        fill("anna_test")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("checkAccess", "checkAccess", "list:active::0"), repo.calls)
        assertEquals(MessagingAccess.Verified, vm.current.access)
        assertEquals(listOf("anna_test"), vm.names())
    }

    @Test
    fun aProbeThatCouldNotBeAnsweredKeepsTheAccessUnknownAndOffersARetry() = runTest(dispatcher) {
        repo.access = ApiResult.Err(ApiError.Network(RuntimeException("offline")))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(MessagingAccess.Unknown, vm.current.access)
        assertEquals(FeedError.Network, vm.current.probeError)
        assertEquals(listOf("checkAccess"), repo.calls)

        repo.access = ApiResult.Ok(MessagingAccess.Verified)
        fill("anna_test")
        vm.retry()
        advanceUntilIdle()
        assertNull(vm.current.probeError)
        assertEquals(listOf("anna_test"), vm.names())
    }

    @Test
    fun theWorkOfAProbeThatEndsInASignedOutSessionIsNotShownAsAnAccessProblem() = runTest(dispatcher) {
        repo.access = ApiResult.Err(ApiError.Unauthorized)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(MessagingAccess.Unknown, vm.current.access, "a 401 on the very first call is the session's business, not a verdict")
        assertEquals(FeedError.Unauthorized, vm.current.probeError)
    }

    @Test
    fun anEmptyListIsTheEmptyState() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.current.loadState)
        assertTrue(vm.current.endReached)
    }

    @Test
    fun aFailedFirstPageIsAnErrorStateAndRetryLoadsIt() = runTest(dispatcher) {
        fill("anna_test")
        repo.listFailure = ApiError.Server(503)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.Server), vm.current.loadState)
        repo.listFailure = null
        vm.retry()
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, vm.current.loadState)
    }

    @Test
    fun rowsOfBlockedPeopleAreHiddenAndABlockedConversationIsMuted() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        repo.active += conversation("cb", with = "celina_test", status = ConversationStatus.Blocked)
        blocked.set("Bartek_Test", true)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("anna_test", "celina_test"), vm.names())
        assertTrue(vm.current.rows.last().muted)
    }

    @Test
    fun conversationPartnersAreRememberedForSuggestionsButNeverABlockedOne() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        blocked.set("Bartek_Test", true)
        viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("anna_test"), known.matching("test", 10).map { it.name })
    }

    @Test
    fun theNextPageIsAppendedAndAnExhaustedListEnds() = runTest(dispatcher) {
        repo.active += List(25) { conversation("c$it", with = "u$it") }
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(20, vm.current.rows.size)
        assertFalse(vm.current.endReached)
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(25, vm.current.rows.size)
        assertTrue(vm.current.endReached)
        assertEquals("list:active::20", repo.calls.last())
        vm.loadNext()
        advanceUntilIdle()
        assertEquals(1, repo.calls.count { it == "list:active::20" }, "nothing more to ask for")
    }

    @Test
    fun theArchivedTabAsksForArchivedConversationsFromTheStart() = runTest(dispatcher) {
        fill("anna_test")
        repo.archived += conversation("old", with = "stary_test", status = ConversationStatus.Archived)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.setTab(ConversationListStatus.Archived)
        advanceUntilIdle()
        assertEquals("list:archived::0", repo.calls.last())
        assertEquals(listOf("stary_test"), vm.names())
        assertEquals(ConversationListStatus.Archived, vm.current.tab)
    }

    @Test
    fun aSearchWaitsForTheTypingToStopAndNeedsTwoCharacters() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        val before = repo.calls.size

        vm.setQuery("b")
        advanceTimeBy(1_000L)
        assertEquals(before, repo.calls.size, "one character asks for nothing")

        vm.setQuery("ba")
        vm.setQuery("bar")
        advanceTimeBy(399L)
        runCurrent()
        assertEquals(before, repo.calls.size, "still typing")
        advanceTimeBy(2L)
        advanceUntilIdle()
        assertEquals(listOf("list:active:bar:0"), repo.calls.drop(before), "one request for the last text")
        assertEquals(listOf("bartek_test"), vm.names())

        vm.setQuery("")
        advanceUntilIdle()
        assertEquals("list:active::0", repo.calls.last(), "clearing the box brings the whole list back")
        assertEquals(2, vm.current.rows.size)
    }

    @Test
    fun refreshingAsksForTheFirstPageOnceAndKeepsTheRowsUnderTheIndicator() = runTest(dispatcher) {
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.listGate = CompletableDeferred()
        repo.active.add(0, conversation("new", with = "nowy_test"))
        vm.refresh()
        runCurrent()
        assertTrue(vm.current.refreshing)
        assertEquals(listOf("anna_test"), vm.names())
        repo.listGate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.current.refreshing)
        assertEquals(listOf("nowy_test", "anna_test"), vm.names())
        assertEquals(1, repo.calls.count { it == "list:active::0" } - 1, "exactly one more list request")
    }

    @Test
    fun aFailedRefreshKeepsTheListAndShowsTheBar() = runTest(dispatcher) {
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.listFailure = ApiError.Network(RuntimeException("offline"))
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("anna_test"), vm.names())
        assertEquals(FeedError.Network, vm.current.refreshError)
    }

    @Test
    fun theListIsPolledEveryTwentySecondsAndNewMessagesAppear() = runTest(dispatcher) {
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        polling(vm)
        advanceUntilIdle()
        val calls = repo.calls.size
        repo.active.add(0, conversation("new", with = "nowy_test", isRead = false))
        advanceTimeBy(19_999L)
        runCurrent()
        assertEquals(calls, repo.calls.size)
        advanceTimeBy(2L)
        runCurrent()
        assertEquals(listOf("nowy_test", "anna_test"), vm.names())
        assertEquals("list:active::0", repo.calls.last())
        assertFalse(vm.current.refreshing, "a poll is quiet")
        assertNull(vm.current.refreshError)
    }

    @Test
    fun aFailingPollBacksOffAndNeverShowsAnError() = runTest(dispatcher) {
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        polling(vm)
        advanceUntilIdle()
        val first = repo.calls.size
        repo.listFailure = ApiError.Server(503)
        advanceTimeBy(20_001L)
        runCurrent()
        assertEquals(first + 1, repo.calls.size)
        advanceTimeBy(39_000L)
        runCurrent()
        assertEquals(first + 1, repo.calls.size, "the next try waits 40 s, not 20")
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(first + 2, repo.calls.size)
        assertEquals(listOf("anna_test"), vm.names())
        assertNull(vm.current.refreshError, "a quiet poll's failure is not announced")
    }

    @Test
    fun aPollNeverProbesAndNeverReadsDetails() = runTest(dispatcher) {
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        polling(vm)
        advanceTimeBy(5 * 60_000L)
        advanceUntilIdle()
        assertEquals(1, repo.calls.count { it == "checkAccess" })
        assertTrue(repo.calls.none { it.startsWith("details") || it.startsWith("markRead") }, "the list never marks anything read")
    }

    @Test
    fun returningToTheScreenReadsTheListAtOnceWithoutWaitingForTheNextTick() = runTest(dispatcher) {
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        val before = repo.calls.count { it == "list:active::0" }
        repo.active.add(0, conversation("new", with = "nowy_test"))
        polling(vm)
        runCurrent()
        assertEquals(before + 1, repo.calls.count { it == "list:active::0" })
        assertEquals(listOf("nowy_test", "anna_test"), vm.names())
    }

    @Test
    fun aPollWaitsWhileAnArchiveOrDeleteIsInFlight() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.archiveGate = CompletableDeferred()
        vm.archive("c0-anna_test")
        runCurrent()
        val before = repo.calls.count { it.startsWith("list") }
        polling(vm)
        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(before, repo.calls.count { it.startsWith("list") }, "no list request while the write is out: it could bring the row back")
        assertEquals(listOf("bartek_test"), vm.names())
        repo.archiveGate!!.complete(Unit)
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(listOf("bartek_test"), vm.names(), "after the server holds the change the poll agrees with it")
    }

    @Test
    fun aRefusedAccountIsNotReProbedByMerelyOpeningTheScreenEvenAfterADay() = runTest(dispatcher) {
        access.bind("kasia")
        access.set("kasia", MessagingAccess.NoAccess(clock.now()))
        clock.advance(25.hours)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls, "only the person's tap on Sprawdź ponownie asks again")
        assertTrue(vm.current.canRecheck)
        repo.access = ApiResult.Ok(MessagingAccess.Verified)
        vm.refresh()
        advanceUntilIdle()
        assertEquals("checkAccess", repo.calls.first())
        assertEquals(MessagingAccess.Verified, vm.current.access)
    }

    @Test
    fun openingAnUnreadConversationMarksTheRowReadAndLowersTheBadge() = runTest(dispatcher) {
        fill("anna_test")
        repo.active += conversation("u", with = "bartek_test", isRead = false)
        unread.set(1)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.rows.last().unread)
        vm.opened("u")
        assertFalse(vm.current.rows.last().unread)
        assertEquals(0, unread.count.value)
        vm.opened("c0-anna_test")
        assertEquals(0, unread.count.value, "an already read conversation changes nothing")
    }

    @Test
    fun archivingRemovesTheRowAtOnceAndUndoBringsItBack() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.archive("c0-anna_test")
        assertEquals(listOf("bartek_test"), vm.names())
        advanceUntilIdle()
        assertTrue(repo.calls.contains("archive:c0-anna_test"))
        val message = assertNotNull(snack.current.value)
        assertIs<SnackbarText.ConversationArchived>(message.text)
        assertEquals(SnackbarActionLabel.Undo, message.action?.label)

        snack.performAction(message)
        advanceUntilIdle()
        assertTrue(repo.calls.contains("unarchive:c0-anna_test"))
        assertEquals(listOf("anna_test", "bartek_test"), vm.names(), "the list is read again after the undo")
    }

    @Test
    fun aRefusedArchiveBringsTheRowBackAndSaysSo() = runTest(dispatcher) {
        fill("anna_test")
        repo.archiveResult = ApiResult.Err(ApiError.Forbidden)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.archive("c0-anna_test")
        advanceUntilIdle()
        assertEquals(listOf("anna_test"), vm.names())
        assertIs<SnackbarText.ConversationActionFailed>(snack.current.value?.text)
    }

    @Test
    fun restoringFromTheArchiveRemovesTheRowFromThatTab() = runTest(dispatcher) {
        repo.archived += conversation("old", with = "stary_test", status = ConversationStatus.Archived)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.setTab(ConversationListStatus.Archived)
        advanceUntilIdle()
        vm.unarchive("old")
        advanceUntilIdle()
        assertEquals(emptyList(), vm.names())
        assertTrue(repo.calls.contains("unarchive:old"))
    }

    @Test
    fun deletingRemovesTheRowAndAFailureRestoresIt() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.delete("c0-anna_test")
        advanceUntilIdle()
        assertEquals(listOf("bartek_test"), vm.names())
        assertTrue(repo.calls.contains("delete:c0-anna_test"))

        repo.deleteResult = ApiResult.Err(ApiError.Server(500))
        vm.delete("c1-bartek_test")
        advanceUntilIdle()
        assertEquals(listOf("bartek_test"), vm.names())
        assertIs<SnackbarText.ConversationActionFailed>(snack.current.value?.text)
    }

    @Test
    fun aMessagesRequestAnsweredAfterTheLogoutDoesNotFillTheNextAccountsList() = runTest(dispatcher) {
        fill("anna_test")
        repo.listGate = CompletableDeferred()
        val session = loggedInSession(dispatcher)
        val vm = viewModel(session)
        runCurrent()
        session.logout()
        repo.listGate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.current.loggedIn)
        assertEquals(emptyList(), vm.names())
        assertEquals(MessagingAccess.Unknown, access.access.value, "the verdict is forgotten with the account")
    }
}
