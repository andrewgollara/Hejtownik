package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MarkReadHandlerTest {

    private val later = Instant.parse("2100-01-01T00:00:00Z")
    private val data = "hejtownik-internal://conv/c1"
    private val repo = FakeConversationRepository(me = "kasia")
    private val notifier = RecordingReceiverNotifier()
    private val marked = mutableListOf<String>()
    private var session: SessionState = SessionState.LoggedIn("kasia", later)
    private var state = MessagingState(account = "kasia", access = MessagingAccess.Verified)

    private fun handler() = MarkReadHandler(sessions = { session }, state = { state }, conversations = repo, notifier = notifier, onMarkedRead = { marked += it })

    @Test
    fun itMarksThisConversationReadAndCancelsItsNotificationAndLowersTheCount() = runTest {
        assertEquals(MarkReadOutcome.Done, handler().handle(data, "c1"))
        assertEquals(listOf("markRead:c1"), repo.calls, "one call: no details, no messages, no other conversation")
        assertEquals(listOf("c1"), notifier.cancelled)
        assertEquals(listOf("c1"), marked)
        assertTrue(notifier.replies.isEmpty())
    }

    @Test
    fun aFailureLeavesTheNotificationInPlaceAndTheCountAlone() = runTest {
        val failing = object : pl.hejtownik.core.repo.ConversationRepository by repo {
            override suspend fun markRead(uuid: String) = pl.hejtownik.core.api.ApiResult.Err(pl.hejtownik.core.api.ApiError.Server(500))
        }
        val outcome = MarkReadHandler({ session }, { state }, failing, notifier, onMarkedRead = { marked += it }).handle(data, null)
        assertEquals(MarkReadOutcome.Failed, outcome)
        assertTrue(notifier.cancelled.isEmpty())
        assertTrue(marked.isEmpty())
    }

    @Test
    fun aCallThatNeverAnswersIsGivenUpOnWithinTheBudget() = runTest {
        val gate = CompletableDeferred<Unit>()
        val hanging = object : pl.hejtownik.core.repo.ConversationRepository by repo {
            override suspend fun markRead(uuid: String): pl.hejtownik.core.api.ApiResult<Unit> {
                gate.await()
                return pl.hejtownik.core.api.ApiResult.Ok(Unit)
            }
        }
        assertEquals(MarkReadOutcome.Failed, MarkReadHandler({ session }, { state }, hanging, notifier, onMarkedRead = { marked += it }).handle(data, null))
        assertTrue(testScheduler.currentTime <= 8_000)
        assertTrue(notifier.cancelled.isEmpty())
    }

    @Test
    fun aSessionRestoreThatNeverFinishesFailsAtTheOverallDeadlineAndKeepsTheNotification() = runTest {
        val hanging = MarkReadHandler({ awaitCancellation() }, { state }, repo, notifier, onMarkedRead = { marked += it })
        assertEquals(MarkReadOutcome.Failed, hanging.handle(data, null))
        assertEquals(MarkReadHandler.TOTAL_TIMEOUT_MILLIS, testScheduler.currentTime)
        assertTrue(repo.calls.isEmpty())
        assertTrue(notifier.cancelled.isEmpty())
        assertTrue(marked.isEmpty())
    }

    @Test
    fun theStrictGuardDropsWhatIsNotOurs() = runTest {
        session = SessionState.LoggedOut(null)
        assertEquals(MarkReadOutcome.Dropped, handler().handle(data, null))
        session = SessionState.LoggedIn("kasia", later)
        state = state.copy(account = "ola")
        assertEquals(MarkReadOutcome.Dropped, handler().handle(data, null))
        state = MessagingState(account = "kasia", access = MessagingAccess.Unknown)
        assertEquals(MarkReadOutcome.Dropped, handler().handle(data, null))
        state = MessagingState()
        assertEquals(MarkReadOutcome.Dropped, handler().handle(data, null))
        assertEquals(MarkReadOutcome.Dropped, handler().handle("hejtownik-internal://conv/a b", null))
        assertEquals(MarkReadOutcome.Dropped, handler().handle(data, "other"))
        assertTrue(repo.calls.isEmpty())
        assertTrue(marked.isEmpty())
    }

    @Test
    fun aSessionThatIsNotReadyDoesNothingAndKeepsTheNotification() = runTest {
        session = SessionState.Unknown
        assertEquals(MarkReadOutcome.Failed, handler().handle(data, null))
        assertTrue(repo.calls.isEmpty())
        assertTrue(notifier.cancelled.isEmpty())
    }
}
