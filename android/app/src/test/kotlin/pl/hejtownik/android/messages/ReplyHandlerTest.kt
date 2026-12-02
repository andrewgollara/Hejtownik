package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.messages.notify.ReplyOutcome
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

internal class RecordingReceiverNotifier : ReceiverNotifier {
    val replies = mutableListOf<Triple<String, ReplyOutcome, MessageTextMode>>()
    val cancelled = mutableListOf<String>()
    override fun reply(conversation: String, outcome: ReplyOutcome, mode: MessageTextMode) {
        replies += Triple(conversation, outcome, mode)
    }

    override fun cancelConversation(conversation: String) {
        cancelled += conversation
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReplyHandlerTest {

    private val later = Instant.parse("2100-01-01T00:00:00Z")
    private val data = "hejtownik-internal://conv/c1"
    private val repo = FakeConversationRepository(me = "kasia")
    private val notifier = RecordingReceiverNotifier()
    private val drafts = DraftStore()
    private val marked = mutableListOf<String>()
    private var session: SessionState = SessionState.LoggedIn("kasia", later)
    private var state = MessagingState(account = "kasia", access = MessagingAccess.Verified).withSeen("c1", "m-new")
    private var mode = MessageTextMode.HiddenOnLockScreen

    private var restoreDelay: Long? = 0

    private fun handler() = ReplyHandler(
        sessions = {
            val wait = restoreDelay
            if (wait == null) awaitCancellation() else delay(wait)
            session
        },
        state = { state },
        conversations = repo,
        drafts = drafts,
        notifier = notifier,
        textMode = { mode },
        onMarkedRead = { marked += it },
    )

    private fun thread() {
        repo.active += conversation("c1")
        repo.threads["c1"] = mutableListOf(message("m-new", author = "anna_test"), message("m-old", author = "anna_test"))
    }

    @Test
    fun aReplySendsTheTrimmedTextRepostsAndMarksReadWhenTheShownMessageIsStillTheNewest() = runTest {
        thread()
        val outcome = handler().handle(data, "c1", "  Cześć!  ")
        assertEquals("Cześć!", repo.sentTexts.single())
        assertEquals("Cześć!", assertIs<ReplyOutcome.Sent>(outcome).text)
        assertEquals(listOf("send:c1", "messages:c1:0", "markRead:c1"), repo.calls, "send, then the check, then markRead: nothing else")
        assertEquals(listOf("c1"), marked)
        val (conversation, posted, postedMode) = notifier.replies.single()
        assertEquals("c1", conversation)
        assertIs<ReplyOutcome.Sent>(posted)
        assertEquals(MessageTextMode.HiddenOnLockScreen, postedMode)
        assertNull(drafts.take("c1"), "a sent reply leaves no draft")
    }

    @Test
    fun theRepostComesBeforeAnyFollowUpSoTheSpinnerStopsFirst() = runTest {
        thread()
        val gate = CompletableDeferred<Unit>().also { repo.messagesGate = it }
        val job = launchHandle(handler())
        testScheduler.runCurrent()
        assertEquals(1, notifier.replies.size, "reposted while the follow-up is still waiting")
        gate.complete(Unit)
        job.await()
    }

    private fun kotlinx.coroutines.test.TestScope.launchHandle(h: ReplyHandler) = async { h.handle(data, "c1", "x") }

    @Test
    fun theModeTheNotificationMustObeyTravelsWithTheOutcome() = runTest {
        thread()
        mode = MessageTextMode.Never
        handler().handle(data, null, "x")
        assertEquals(MessageTextMode.Never, notifier.replies.single().third, "16.5: the adapter appends no own text in Never")
    }

    @Test
    fun markReadIsSkippedWhenAnotherMessageArrivedSinceTheNotification() = runTest {
        thread()
        repo.receive("c1", "m-even-newer")
        val outcome = handler().handle(data, null, "x")
        assertIs<ReplyOutcome.Sent>(outcome, "the reply itself still went out")
        assertFalse("markRead:c1" in repo.calls, "16.12: unseen messages are not marked read")
        assertTrue(marked.isEmpty())
    }

    @Test
    fun markReadIsSkippedWhenTheNotificationShowedNothingWeKnowOf() = runTest {
        thread()
        state = state.copy(announced = emptyMap())
        handler().handle(data, null, "x")
        assertFalse("markRead:c1" in repo.calls)
    }

    @Test
    fun ownMessagesDoNotCountAsNewerWhenCheckingWhatTheNotificationShowed() = runTest {
        thread()
        handler().handle(data, null, "x")

        assertEquals("sent-1", repo.threads.getValue("c1").first().uuid)
        assertTrue("markRead:c1" in repo.calls)
    }

    @Test
    fun aFailedCheckAfterASuccessfulSendSkipsMarkReadAndStaysSent() = runTest {
        thread()
        repo.messagesFailure = ApiError.Server(500)
        val outcome = handler().handle(data, null, "x")
        assertIs<ReplyOutcome.Sent>(outcome)
        assertFalse("markRead:c1" in repo.calls)
    }

    @Test
    fun aCheckThatNeverAnswersIsAbandonedAfterItsOwnBudget() = runTest {
        thread()
        repo.messagesGate = CompletableDeferred()
        val outcome = handler().handle(data, null, "x")
        assertIs<ReplyOutcome.Sent>(outcome)
        assertFalse("markRead:c1" in repo.calls)
        assertTrue(testScheduler.currentTime <= 8_000, "send + follow-up stay inside the receiver's time (virtual ${testScheduler.currentTime} ms)")
    }

    @Test
    fun aDefiniteRefusalIsAFailedLineWithTheDraftKept() = runTest {
        thread()
        for (error in listOf(ApiError.Forbidden, ApiError.NotFound, ApiError.Validation("x"), ApiError.RateLimited(null), ApiError.Unauthorized)) {
            notifier.replies.clear()
            repo.sendFailure = error
            val outcome = handler().handle(data, null, "Tajne")
            val failed = assertIs<ReplyOutcome.Failed>(outcome, "$error")
            assertFalse(failed.unknown, "$error is a definite answer")
            assertEquals("Tajne", drafts.take("c1"), "the in-memory draft opens the composer pre-filled")
        }
        assertFalse(repo.calls.any { it.startsWith("markRead") }, "a failed send never marks anything read")
    }

    @Test
    fun anUnknownOutcomeSaysSo() = runTest {
        thread()
        for (error in listOf(ApiError.Network(RuntimeException("x")), ApiError.Server(503), ApiError.Decoding("$.a", "b"))) {
            repo.sendFailure = error
            assertTrue(assertIs<ReplyOutcome.Failed>(handler().handle(data, null, "x")).unknown, "$error")
        }
    }

    @Test
    fun aSendThatNeverAnswersTimesOutAsUnknownWithinTheBudgetAndKeepsTheDraft() = runTest {
        thread()
        repo.sendGate = CompletableDeferred()
        val outcome = handler().handle(data, null, "Tajne")
        assertTrue(assertIs<ReplyOutcome.Failed>(outcome).unknown)
        assertTrue(testScheduler.currentTime in 5_000..8_000, "~8 s at most: ${testScheduler.currentTime}")
        assertEquals("Tajne", drafts.take("c1"))
        assertEquals(1, notifier.replies.size, "the failed line is posted, so the spinner stops")
    }

    @Test
    fun aSessionThatIsNotReadyFailsVisiblyKeepsTheDraftAndTouchesNoServer() = runTest {
        thread()
        session = SessionState.Unknown
        val outcome = handler().handle(data, null, "Tajne")
        assertIs<ReplyOutcome.NotReady>(outcome)
        assertTrue(repo.calls.isEmpty(), "never queued, never sent: the text goes nowhere but the in-memory draft")
        assertEquals("Tajne", drafts.take("c1"))
        assertEquals(1, notifier.replies.size)
    }

    @Test
    fun aBlankReplyOnlyRepostsTheNotification() = runTest {
        thread()
        assertEquals(ReplyOutcome.Blank, handler().handle(data, null, "   "))
        assertEquals(ReplyOutcome.Blank, handler().handle(data, null, null))
        assertTrue(repo.calls.isEmpty())
        assertEquals(2, notifier.replies.size)
    }

    @Test
    fun withoutALoggedInSessionTheIntentIsDroppedSilently() = runTest {
        thread()
        session = SessionState.LoggedOut(null)
        assertEquals(ReplyOutcome.Dropped, handler().handle(data, null, "x"))
        assertTrue(repo.calls.isEmpty())
        assertNull(drafts.take("c1"), "no draft of a session that is gone")
        assertEquals(ReplyOutcome.Dropped, notifier.replies.single().second, "the adapter takes the notification down; nothing is shown")
    }

    @Test
    fun theStrictGuardDropsAnotherAccountAndAnUnverifiedVerdict() = runTest {
        thread()
        state = state.copy(account = "ola")
        assertEquals(ReplyOutcome.Dropped, handler().handle(data, null, "x"))
        state = MessagingState(account = "kasia", access = MessagingAccess.NoAccess(null))
        assertEquals(ReplyOutcome.Dropped, handler().handle(data, null, "x"))
        state = MessagingState(account = "kasia")
        assertEquals(ReplyOutcome.Dropped, handler().handle(data, null, "x"))
        state = MessagingState()
        assertEquals(ReplyOutcome.Dropped, handler().handle(data, null, "x"))
        assertTrue(repo.calls.isEmpty())
    }

    @Test
    fun aBadOrDisagreeingIdentityIsDroppedWithoutAnyNotificationChange() = runTest {
        thread()
        for ((d, e) in listOf("hejtownik-internal://conv/a b" to null, data to "other", "https://www.hejto.pl/" to null, null to "c1")) {
            assertEquals(ReplyOutcome.Dropped, handler().handle(d, e, "x"), "$d $e")
        }
        assertTrue(repo.calls.isEmpty())
        assertTrue(notifier.replies.isEmpty(), "an id that is not ours is not even named")
        assertTrue(notifier.cancelled.isEmpty())
    }

    @Test
    fun anUnknownConversationIsAFailedLineNotACrash() = runTest {

        repo.sendFailure = ApiError.NotFound
        val outcome = handler().handle(data, null, "x")
        assertFalse(assertIs<ReplyOutcome.Failed>(outcome).unknown)
    }

    @Test
    fun theTextIsOnlyEverSentAndKeptInTheDraftStoreNeverPrinted() = runTest {
        thread()
        val outcome = handler().handle(data, null, "Tajne słowo")
        assertFalse("Tajne" in outcome.toString())
        assertFalse(repo.calls.any { "Tajne" in it })
    }

    @Test
    fun aSessionRestoreThatNeverFinishesEndsAsNotReadyAtTheOverallDeadlineAndKeepsTheDraft() = runTest {
        thread()
        restoreDelay = null
        val outcome = handler().handle(data, null, "Tajne")
        assertIs<ReplyOutcome.NotReady>(outcome)
        assertEquals(ReplyHandler.TOTAL_TIMEOUT_MILLIS, testScheduler.currentTime, "the whole run is under one deadline")
        assertTrue(repo.calls.isEmpty(), "nothing was sent")
        assertEquals("Tajne", drafts.take("c1"), "the draft is kept")
        assertIs<ReplyOutcome.NotReady>(notifier.replies.single().second, "and the notification shows the failed line instead of spinning")
    }

    @Test
    fun aSlowRestoreLeavesTheSendLessTimeAndAnExpiredSendIsAnUnknownOutcome() = runTest {
        thread()
        restoreDelay = 5_000
        repo.sendGate = CompletableDeferred()
        val outcome = handler().handle(data, null, "Tajne")
        assertTrue(assertIs<ReplyOutcome.Failed>(outcome).unknown, "the send had started: it may have gone out")
        assertEquals(ReplyHandler.TOTAL_TIMEOUT_MILLIS, testScheduler.currentTime)
        assertEquals("Tajne", drafts.take("c1"))
        assertEquals(1, notifier.replies.size)
    }

    @Test
    fun aDeadlineThatExpiresAfterTheOutcomeWasShownChangesNothing() = runTest {
        thread()
        restoreDelay = 7_000
        repo.messagesGate = CompletableDeferred()
        val outcome = handler().handle(data, null, "x")
        assertIs<ReplyOutcome.Sent>(outcome, "the reply went out and was shown; only the follow-up was cut short")
        assertEquals(1, notifier.replies.size)
        assertFalse("markRead:c1" in repo.calls)
    }

    @Test
    fun aSecondAttemptAfterAnUnknownOutcomeSendsAgainKeepsTheDraftBetweenAndClearsItOnSuccess() = runTest {
        thread()
        repo.sendFailure = ApiError.Network(RuntimeException("x"))
        assertTrue(assertIs<ReplyOutcome.Failed>(handler().handle(data, null, "Raz")).unknown)
        assertEquals("Raz", drafts.take("c1").also { drafts.put("c1", it!!) }, "the draft is there after the failure")
        repo.sendFailure = null
        assertIs<ReplyOutcome.Sent>(handler().handle(data, null, "Raz"))
        assertNull(drafts.take("c1"), "a success leaves no draft behind")
        assertEquals(listOf("Raz", "Raz"), repo.sentTexts, "the second attempt is a real second send (the receiver cannot reconcile; the line said the outcome was unknown)")
    }

    @Test
    fun anIdentityThatIsNotOursIsDroppedWhileAPlainButUnknownConversationIsADefiniteFailure() = runTest {

        assertEquals(ReplyOutcome.Dropped, handler().handle("hejtownik-internal://conv/a b", null, "x"))
        assertTrue(notifier.replies.isEmpty())
        repo.sendFailure = ApiError.NotFound
        val outcome = handler().handle("hejtownik-internal://conv/nobody-knows-this", null, "x")
        assertFalse(assertIs<ReplyOutcome.Failed>(outcome).unknown)
        assertEquals("nobody-knows-this", notifier.replies.single().first)
    }

    @Test
    fun aDraftIsNotKeptWhenTheAccountWasLoggedOutWhileTheSendWasInFlight() = runTest {
        thread()
        repo.sendGate = CompletableDeferred()
        repo.sendFailure = ApiError.Network(RuntimeException("x"))
        val job = async { handler().handle(data, null, "Tajne") }
        testScheduler.runCurrent()
        state = MessagingState()
        repo.sendGate!!.complete(Unit)
        assertIs<ReplyOutcome.Failed>(job.await())
        assertNull(drafts.take("c1"), "a draft put after the cleanup would outlive the account")
    }

    @Test
    fun aDraftIsNotKeptWhenAnotherAccountTookOverWhileTheSendWasInFlight() = runTest {
        thread()
        repo.sendGate = CompletableDeferred()
        repo.sendFailure = ApiError.Network(RuntimeException("x"))
        val job = async { handler().handle(data, null, "Tajne") }
        testScheduler.runCurrent()
        state = MessagingState(account = "ola", access = MessagingAccess.Verified)
        repo.sendGate!!.complete(Unit)
        assertIs<ReplyOutcome.Failed>(job.await())
        assertNull(drafts.take("c1"), "the next account must not inherit kasia's unsent text")
    }
}
