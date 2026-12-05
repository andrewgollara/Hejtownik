package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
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
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.repo.MessagingProblem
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
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {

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
    private val users = FakeUserRepository()
    private val blocked = BlockedUsersStore()
    private val snack = SnackbarController()
    private val viewer = ViewerStore().apply { set("kasia") }
    private val uuid = "conv-1"
    private val access = MessagingAccessStore(clock).apply {
        bind("kasia")
        set("kasia", pl.hejtownik.core.model.MessagingAccess.Verified)
    }
    private val unread = UnreadMessagesStore()
    private val seenState = MemoryMessagingState(MessagingState(account = "kasia"))
    private val drafts = DraftStore()

    private fun thread(count: Int, status: ConversationStatus = ConversationStatus.Active) {
        repo.active += conversation(uuid, status = status)
        repo.threads[uuid] = MutableList(count) { i ->
            val n = count - i
            message("m$n", author = if (n % 2 == 1) "anna_test" else "kasia", createdAt = clock.now() - (count - n + 1).minutes)
        }
    }

    private suspend fun TestScope.viewModel(session: SessionManager? = null, scope: CoroutineScope = CoroutineScope(dispatcher + kotlinx.coroutines.SupervisorJob())) = ConversationViewModel(
        uuid = uuid,
        conversations = repo,
        sessionManager = session ?: loggedInSession(dispatcher),
        viewer = viewer,
        blocked = blocked,
        accessStore = access,
        unreadMessages = unread,
        users = users,
        runner = InteractionRunner(isLoggedIn = { true }, scope = scope, messages = snack),
        messages = snack,
        strings = TestMessageStrings,
        reader = ScriptedImageReader(),
        uploader = ScriptedImageUploader(),
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        uptimeMillis = { dispatcher.scheduler.currentTime },
        seen = MessageSeen(seenState),
        drafts = drafts,
    )

    private val ConversationViewModel.current get() = state.value
    private fun ConversationViewModel.bubbleKeys() = current.items.filterIsInstance<BubbleItem>().map { it.key }
    private fun TestScope.polling(vm: ConversationViewModel): Job = backgroundScope.launch { vm.pollWhileShown() }
    private fun ConversationUiState.pendingIds() =
        items.filterIsInstance<BubbleItem>().map { it.key }.filter { it.startsWith("pending:") }.map { it.removePrefix("pending:") }

    @Test
    fun openingReadsTheDetailsMarkingItReadAndThenTheNewestPage() = runTest(dispatcher) {
        thread(3)
        val vm = viewModel()
        assertEquals(ConversationLoadState.Initial, vm.current.loadState)
        advanceUntilIdle()
        assertEquals(listOf("details:conv-1:markAsRead=true", "messages:conv-1:0"), repo.calls)
        assertEquals(ConversationLoadState.Content, vm.current.loadState)
        assertEquals(listOf("m1", "m2", "m3"), vm.bubbleKeys(), "oldest first")
        assertEquals("anna_test", vm.current.title)
        assertEquals(ComposerBlock.None, vm.current.composerBlock)
    }

    @Test
    fun aFailedQuickReplyOpensTheComposerPrefilledOnceAndTheDraftIsForgotten() = runTest(dispatcher) {
        thread(3)
        drafts.put(uuid, "Nie wysłana odpowiedź")
        val vm = viewModel()
        assertEquals("Nie wysłana odpowiedź", vm.current.draft)
        assertNull(drafts.take(uuid), "taken over by the screen: nothing of it stays in the store")
        val again = viewModel()
        assertEquals("", again.current.draft, "only once")
    }

    @Test
    fun aDraftOfAnotherConversationIsNotTakenOver() = runTest(dispatcher) {
        thread(3)
        drafts.put("conv-2", "cudza")
        assertEquals("", viewModel().current.draft)
        assertEquals("cudza", drafts.take("conv-2"))
    }

    @Test
    fun theNewestMessageOnScreenIsRecordedAsSeenAndNeverAnnouncedLater() = runTest(dispatcher) {
        thread(3)
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("m1", "m2", "m3"), vm.bubbleKeys())
        assertEquals("m3", seenState.state.value.announced[uuid], "messageShown was called with the newest message of the open conversation")

        val asTheListSaysIt = conversation(uuid, isRead = false, last = message("m3", author = "anna_test"))
        assertTrue(selectCandidates(listOf(asTheListSaysIt), "kasia", seenState.state.value.announced, baselined = true).candidates.isEmpty())
    }

    @Test
    fun anUnknownConversationIsMissingNotAnError() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ConversationLoadState.Missing, vm.current.loadState)
        assertEquals(emptyList(), vm.current.items)
    }

    @Test
    fun aFailedOpeningIsAnErrorAndRetryOpensItAgain() = runTest(dispatcher) {
        thread(2)
        repo.messagesFailure = ApiError.Network(RuntimeException("offline"))
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ConversationLoadState.Error(FeedError.Network), vm.current.loadState)
        repo.messagesFailure = null
        vm.retry()
        advanceUntilIdle()
        assertEquals(ConversationLoadState.Content, vm.current.loadState)
        assertEquals(2, vm.bubbleKeys().size)
    }

    @Test
    fun aGuestOpensNothingAndAsksForNothing() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel(guestSession(dispatcher))
        polling(vm)
        advanceTimeBy(60_000L)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun withoutAVerifiedAccessNothingIsSentNotEvenTheOpening() = runTest(dispatcher) {
        thread(2)
        access.bind(null)
        access.bind("kasia")
        val vm = viewModel()
        polling(vm)
        advanceTimeBy(60_000L)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls, "no details (which would mark it read), no messages, no poll")
        assertEquals(ConversationLoadState.AccessRequired, vm.current.loadState)
        vm.setDraft("x")
        vm.send()
        advanceUntilIdle()
        assertEquals(emptyList(), repo.sentTexts)
    }

    @Test
    fun onceTheAccessIsVerifiedARetryOpensTheConversation() = runTest(dispatcher) {
        thread(2)
        access.bind(null)
        access.bind("kasia")
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ConversationLoadState.AccessRequired, vm.current.loadState)
        access.set("kasia", pl.hejtownik.core.model.MessagingAccess.Verified)
        vm.retry()
        advanceUntilIdle()
        assertEquals(ConversationLoadState.Content, vm.current.loadState)
    }

    @Test
    fun aConversationThatCouldNotBeOpenedGivesTheUnreadNumberBack() = runTest(dispatcher) {
        unread.set(1)
        unread.noteOpened(uuid)
        assertEquals(0, unread.count.value)
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ConversationLoadState.Missing, vm.current.loadState)
        assertEquals(1, unread.count.value)
    }

    @Test
    fun aConversationThatOpenedKeepsTheLoweredNumber() = runTest(dispatcher) {
        thread(2)
        unread.set(1)
        unread.noteOpened(uuid)
        viewModel()
        advanceUntilIdle()
        assertEquals(0, unread.count.value)
    }

    @Test
    fun olderMessagesArePagedByOffsetMergedAndTheEndIsKnownFromTheTotal() = runTest(dispatcher) {
        thread(25)
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(20, vm.bubbleKeys().size)
        assertTrue(vm.current.hasOlder)
        vm.loadOlder()
        advanceUntilIdle()
        assertEquals("messages:conv-1:20", repo.calls.last())
        assertEquals((1..25).map { "m$it" }, vm.bubbleKeys())
        assertFalse(vm.current.hasOlder)
        vm.loadOlder()
        advanceUntilIdle()
        assertEquals(1, repo.calls.count { it == "messages:conv-1:20" })
    }

    @Test
    fun aFailedOlderPageKeepsWhatIsShownAndOffersARetry() = runTest(dispatcher) {
        thread(25)
        val vm = viewModel()
        advanceUntilIdle()
        repo.messagesFailure = ApiError.Server(500)
        vm.loadOlder()
        advanceUntilIdle()
        assertEquals(FeedError.Server, vm.current.olderError)
        assertEquals(20, vm.bubbleKeys().size)
        repo.messagesFailure = null
        vm.loadOlder()
        advanceUntilIdle()
        assertNull(vm.current.olderError)
        assertEquals(25, vm.bubbleKeys().size)
    }

    @Test
    fun theThreadIsPolledEveryTenSecondsAndANewMessageAppears() = runTest(dispatcher) {
        thread(3)
        val vm = viewModel()
        polling(vm)
        advanceUntilIdle()
        val calls = repo.calls.size
        repo.receive(uuid, "m4", at = clock.now())
        advanceTimeBy(9_999L)
        runCurrent()
        assertEquals(calls, repo.calls.size)
        advanceTimeBy(2L)
        runCurrent()
        assertEquals(listOf("m1", "m2", "m3", "m4"), vm.bubbleKeys())
        assertTrue("messages:conv-1:0" in repo.calls.takeLast(2), "the poll asked for the newest page: ${repo.calls}")
    }

    @Test
    fun aMessageThatArrivesWhileTheConversationIsOpenIsMarkedReadButAtMostOncePerTenSeconds() = runTest(dispatcher) {
        thread(3)
        val vm = viewModel()
        polling(vm)
        advanceUntilIdle()
        assertEquals(0, repo.calls.count { it.startsWith("markRead") })

        repo.receive(uuid, "m4", at = clock.now())
        advanceTimeBy(10_001L)
        runCurrent()
        assertEquals(1, repo.calls.count { it == "markRead:conv-1" })

        repo.receive(uuid, "m5", at = clock.now())
        advanceTimeBy(10_001L)
        runCurrent()
        assertEquals(2, repo.calls.count { it == "markRead:conv-1" }, "the next tick is ten seconds on: allowed")
    }

    @Test
    fun myOwnNewMessageNeverTriggersAMarkRead() = runTest(dispatcher) {
        thread(3)
        val vm = viewModel()
        polling(vm)
        advanceUntilIdle()
        repo.receive(uuid, "m4", from = "kasia", at = clock.now())
        advanceTimeBy(10_001L)
        runCurrent()
        assertEquals(listOf("m1", "m2", "m3", "m4"), vm.bubbleKeys())
        assertEquals(0, repo.calls.count { it.startsWith("markRead") })
    }

    @Test
    fun aFailingPollBacksOffAndKeepsTheThread() = runTest(dispatcher) {
        thread(3)
        val vm = viewModel()
        polling(vm)
        advanceUntilIdle()
        val calls = repo.calls.size
        repo.messagesFailure = ApiError.Server(503)
        advanceTimeBy(10_001L)
        runCurrent()
        assertEquals(calls + 1, repo.calls.size)
        advanceTimeBy(19_000L)
        runCurrent()
        assertEquals(calls + 1, repo.calls.size, "waits 20 s after the first failure")
        assertEquals(3, vm.bubbleKeys().size)
        assertEquals(ConversationLoadState.Content, vm.current.loadState)
    }

    @Test
    fun aSentMessageIsShownPendingAtOnceAndReplacedByTheServersCopy() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        repo.sendGate = CompletableDeferred()
        vm.setDraft("  Cześć!  ")
        vm.send()
        runCurrent()
        assertTrue(vm.current.sending)
        assertEquals("", vm.current.draft, "the box is empty once the text is on its way")
        assertEquals(listOf("m1", "m2", "pending:${vm.current.pendingIds().single()}"), vm.bubbleKeys())
        assertEquals(BubbleState.Sending, vm.current.items.filterIsInstance<BubbleItem>().last().state)
        repo.sendGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("Cześć!"), repo.sentTexts, "trimmed")
        assertFalse(vm.current.sending)
        assertEquals(listOf("m1", "m2", "sent-1"), vm.bubbleKeys(), "the server's own copy replaced the pending one")
    }

    @Test
    fun aDoubleTapSendsOneMessageAndABlankTextSendsNothing() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        vm.setDraft("   ")
        vm.send()
        advanceUntilIdle()
        assertEquals(emptyList(), repo.sentTexts)

        repo.sendGate = CompletableDeferred()
        vm.setDraft("raz")
        vm.send()
        vm.setDraft("dwa")
        vm.send()
        runCurrent()
        repo.sendGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("raz"), repo.sentTexts, "single flight: the second tap found one in progress")
    }

    @Test
    fun aRefusalIsDefiniteSoTheTextStaysInTheBoxAndTheProblemIsShown() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        repo.sendFailure = ApiError.Forbidden
        vm.setDraft("nie dojdzie")
        vm.send()
        advanceUntilIdle()
        assertEquals("nie dojdzie", vm.current.draft)
        assertEquals(MessagingProblem.NotAllowed, vm.current.sendProblem)
        assertEquals(listOf("m1", "m2"), vm.bubbleKeys(), "nothing pending is left behind")

        repo.sendFailure = ApiError.Validation("Treść jest za długa", mapOf("content" to listOf("za długa")))
        vm.send()
        advanceUntilIdle()
        assertIs<MessagingProblem.Invalid>(vm.current.sendProblem)

        repo.sendFailure = ApiError.RateLimited(30.seconds)
        vm.send()
        advanceUntilIdle()
        assertIs<MessagingProblem.TooFast>(vm.current.sendProblem)
        assertEquals("nie dojdzie", vm.current.draft)

        repo.sendFailure = null
        vm.send()
        advanceUntilIdle()
        assertNull(vm.current.sendProblem, "a new attempt clears the old problem")
    }

    @Test
    fun aLostConnectionLeavesAFailedMessageAndRetryFirstLooksWhetherItArrived() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()

        repo.sendFailure = ApiError.Network(RuntimeException("reset"))
        repo.storeEvenWhenSendFails = true
        vm.setDraft("czy doszło")
        vm.send()
        advanceUntilIdle()
        val failed = vm.current.items.filterIsInstance<BubbleItem>().last()
        assertEquals(BubbleState.Failed(MessagingProblem.Offline), failed.state)
        assertEquals("", vm.current.draft, "an unknown outcome is never put back into the box (that would invite a second copy)")

        repo.sendFailure = null
        vm.retry(failed.key.removePrefix("pending:"))
        advanceUntilIdle()
        assertEquals(1, repo.sentTexts.size, "found on the server: not sent again")
        assertEquals(listOf("m1", "m2", "sent-1"), vm.bubbleKeys())
    }

    @Test
    fun retryResendsOnlyWhenTheMessageIsReallyNotThere() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        repo.sendFailure = ApiError.Network(RuntimeException("down"))
        vm.setDraft("jeszcze raz")
        vm.send()
        advanceUntilIdle()
        val failed = vm.current.items.filterIsInstance<BubbleItem>().last()

        repo.sendFailure = null
        vm.retry(failed.key.removePrefix("pending:"))
        advanceUntilIdle()
        assertEquals(listOf("jeszcze raz", "jeszcze raz"), repo.sentTexts)
        assertEquals(listOf("m1", "m2", "sent-1"), vm.bubbleKeys())
    }

    @Test
    fun aServerErrorAfterSendingIsAnUnknownOutcomeToo() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        repo.sendFailure = ApiError.Server(502)
        vm.setDraft("hm")
        vm.send()
        advanceUntilIdle()
        assertEquals(BubbleState.Failed(MessagingProblem.Unavailable), vm.current.items.filterIsInstance<BubbleItem>().last().state)
        assertEquals("", vm.current.draft)
    }

    @Test
    fun aMessageIsOnlyEverSentToTheConversationOfThisScreen() = runTest(dispatcher) {
        thread(1)
        val vm = viewModel()
        advanceUntilIdle()
        vm.setDraft("x")
        vm.send()
        advanceUntilIdle()
        assertEquals(listOf("send:conv-1"), repo.calls.filter { it.startsWith("send") })
    }

    @Test
    fun anArchivedBlockedOrLeftConversationHasNoComposerAndSendsNothing() = runTest(dispatcher) {
        for ((status, block) in listOf(
            ConversationStatus.Archived to ComposerBlock.Archived,
            ConversationStatus.Blocked to ComposerBlock.Blocked,
            ConversationStatus.Left to ComposerBlock.Left,
        )) {
            repo.active.clear()
            repo.calls.clear()
            thread(2, status)
            val vm = viewModel()
            advanceUntilIdle()
            assertEquals(block, vm.current.composerBlock, "$status")
            vm.setDraft("x")
            vm.send()
            advanceUntilIdle()
            assertEquals(emptyList(), repo.sentTexts, "$status")
        }
    }

    @Test
    fun archivingAndRestoringChangeTheComposer() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        vm.archive()
        advanceUntilIdle()
        assertEquals(ComposerBlock.Archived, vm.current.composerBlock)
        assertTrue(repo.calls.contains("archive:conv-1"))
        vm.unarchive()
        advanceUntilIdle()
        assertEquals(ComposerBlock.None, vm.current.composerBlock)
        assertTrue(repo.calls.contains("unarchive:conv-1"))
    }

    @Test
    fun deletingTheConversationEndsTheScreenAndAFailureDoesNot() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        repo.deleteResult = ApiResult.Err(ApiError.Server(500))
        vm.deleteConversation()
        advanceUntilIdle()
        assertFalse(vm.current.finished)
        assertIs<SnackbarText.ConversationActionFailed>(snack.current.value?.text)
        repo.deleteResult = ApiResult.Ok(Unit)
        vm.deleteConversation()
        advanceUntilIdle()
        assertTrue(vm.current.finished)
    }

    @Test
    fun onlyMyOwnMessageCanBeDeletedAndItDisappearsOnSuccess() = runTest(dispatcher) {
        thread(4)
        val vm = viewModel()
        advanceUntilIdle()
        vm.deleteMessage("m3")
        advanceUntilIdle()
        assertTrue(repo.calls.none { it.startsWith("deleteMessage") }, "m3 is anna's: the server would answer 403, so nothing is asked")
        vm.deleteMessage("m4")
        advanceUntilIdle()
        assertTrue(repo.calls.contains("deleteMessage:conv-1:m4"))
        assertEquals(listOf("m1", "m2", "m3"), vm.bubbleKeys())
    }

    @Test
    fun aRefusedDeleteKeepsTheMessageAndSaysSo() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        repo.deleteMessageResult = ApiResult.Err(ApiError.Forbidden)
        vm.deleteMessage("m2")
        advanceUntilIdle()
        assertEquals(listOf("m1", "m2"), vm.bubbleKeys())
        assertIs<SnackbarText.ConversationActionFailed>(snack.current.value?.text)
    }

    @Test
    fun blockingTheOtherPersonGoesThroughTheSharedRelationActions() = runTest(dispatcher) {
        thread(2)
        val vm = viewModel()
        advanceUntilIdle()
        assertFalse(vm.current.counterpartBlocked)
        vm.blockCounterpart(onRequireLogin = {})
        assertTrue(vm.current.counterpartBlocked, "the change is shown at once")
        advanceUntilIdle()
        assertTrue(users.calls.contains("block:anna_test"), "calls: ${users.calls}")
        assertTrue(blocked.isBlocked("anna_test"))
        assertTrue(vm.current.counterpartBlocked)
    }

    @Test
    fun anAnswerAfterTheLogoutIsDroppedAndTheScreenEnds() = runTest(dispatcher) {
        thread(2)
        repo.messagesGate = CompletableDeferred()
        val session = loggedInSession(dispatcher)
        val vm = viewModel(session)
        runCurrent()
        session.logout()
        repo.messagesGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList(), vm.current.items)
        assertTrue(vm.current.finished)
    }

    @Test
    fun aRotationKeepsTheDraftBecauseTheViewModelSurvivesItAndAPollNeverOverwritesIt() = runTest(dispatcher) {

        thread(3)
        val vm = viewModel()
        polling(vm)
        advanceUntilIdle()
        vm.setDraft("w trakcie pisania")
        val version = vm.current.draftVersion
        repo.receive(uuid, "m4", at = clock.now())
        advanceTimeBy(11_000L)
        runCurrent()
        assertEquals(listOf("m1", "m2", "m3", "m4"), vm.bubbleKeys(), "the poll did run")
        val afterRotation = vm.state.value
        assertEquals("w trakcie pisania", afterRotation.draft)
        assertEquals(version, afterRotation.draftVersion, "only the view model's own changes (a send, a failed send) bump the version that resets the field")
    }

    @Test
    fun theDraftLivesInTheViewModelOnlyAndTheTextIsNeverInItsToString() = runTest(dispatcher) {
        thread(1)
        val vm = viewModel()
        advanceUntilIdle()
        vm.setDraft("bardzo prywatne")
        assertEquals("bardzo prywatne", vm.current.draft)
        assertFalse("prywatne" in vm.current.toString(), vm.current.toString())
        assertNotNull(vm.current)
    }
}
