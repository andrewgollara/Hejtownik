package pl.hejtownik.android.messages

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class UnreadMessagesStoreTest {

    @Test
    fun theCountStartsAtZeroAndANegativeNumberIsZero() {
        val store = UnreadMessagesStore()
        assertEquals(0, store.count.value)
        store.set(4)
        assertEquals(4, store.count.value)
        store.set(-3)
        assertEquals(0, store.count.value)
    }

    @Test
    fun openingAConversationLowersTheCountByOneAndNeverBelowZero() {
        val store = UnreadMessagesStore()
        store.set(2)
        store.decrement()
        assertEquals(1, store.count.value)
        store.decrement()
        store.decrement()
        assertEquals(0, store.count.value)
    }
}

class UnreadOpenedTest {
    @Test
    fun anOpenedConversationLowersTheNumberOnceAndCanGiveItBack() {
        val store = UnreadMessagesStore()
        store.set(2)
        store.noteOpened("a")
        store.noteOpened("a")
        assertEquals(1, store.count.value, "the same conversation is counted once")
        store.undoOpened("a")
        assertEquals(2, store.count.value)
        store.undoOpened("a")
        assertEquals(2, store.count.value, "nothing to give back twice")
        store.undoOpened("never-opened")
        assertEquals(2, store.count.value)
    }

    @Test
    fun theServersNumberIsTheTruthAndForgetsWhatWasLoweredLocally() {
        val store = UnreadMessagesStore()
        store.set(2)
        store.noteOpened("a")
        store.set(3)
        store.undoOpened("a")
        assertEquals(3, store.count.value)
    }
}

class MessagingAccessStoreTest {

    private val clock = TestClock()
    private val store = MessagingAccessStore(clock)

    @Test
    fun nothingIsKnownUntilAnAccountIsBoundAndTheVerdictBelongsToThatAccount() {
        assertEquals(MessagingAccess.Unknown, store.access.value)
        store.bind("kasia")
        store.set("kasia", MessagingAccess.Verified)
        assertEquals(MessagingAccess.Verified, store.access.value)
        store.bind("KASIA")
        assertEquals(MessagingAccess.Verified, store.access.value, "the same account in another case keeps the verdict")
        store.bind("bartek")
        assertEquals(MessagingAccess.Unknown, store.access.value, "another account starts from nothing")
    }

    @Test
    fun aLogoutForgetsTheVerdict() {
        store.bind("kasia")
        store.set("kasia", MessagingAccess.NoAccess(clock.now()))
        store.bind(null)
        assertEquals(MessagingAccess.Unknown, store.access.value)
    }

    @Test
    fun aLateAnswerOfAnotherAccountIsDropped() {
        store.bind("kasia")
        store.bind("bartek")
        store.set("kasia", MessagingAccess.Verified)
        assertEquals(MessagingAccess.Unknown, store.access.value)
    }

    @Test
    fun theProbeIsAllowedWhenUnknownNeverWhenVerifiedAndAfterADayWhenRefused() {
        store.bind("kasia")
        assertTrue(store.mayProbe())
        store.set("kasia", MessagingAccess.Verified)
        assertFalse(store.mayProbe())
        store.set("kasia", MessagingAccess.NoAccess(clock.now()))
        assertFalse(store.mayProbe(), "refused just now: not again at once")
        clock.advance(23.hours)
        assertFalse(store.mayProbe())
        clock.advance(1.hours)
        assertTrue(store.mayProbe(), "once in 24 hours, and only when the person asks")
    }
}

class PollBackoffTest {

    private val backoff = PollBackoff(baseMillis = 20_000L)

    @Test
    fun aQuietPollWaitsTheBaseInterval() {
        assertEquals(20_000L, backoff.afterSuccess())
    }

    @Test
    fun everyFailureDoublesTheWaitUpToTwoMinutes() {
        val waits = List(5) { backoff.afterFailure(ApiError.Server(503)) }
        assertEquals(listOf(40_000L, 80_000L, 120_000L, 120_000L, 120_000L), waits)
    }

    @Test
    fun aSuccessStartsOver() {
        backoff.afterFailure(ApiError.Server(503))
        backoff.afterFailure(ApiError.Server(503))
        assertEquals(20_000L, backoff.afterSuccess())
        assertEquals(40_000L, backoff.afterFailure(ApiError.Network(RuntimeException("x"))))
    }

    @Test
    fun theServersRetryAfterIsHonouredWhenLongerButCapped() {
        assertEquals(3.minutes.inWholeMilliseconds, backoff.afterFailure(ApiError.RateLimited(3.minutes)))
        assertEquals(80_000L, backoff.afterFailure(ApiError.RateLimited(10.seconds)), "a shorter hint never shortens the back-off")
        assertEquals(10.minutes.inWholeMilliseconds, backoff.afterFailure(ApiError.RateLimited(1.hours)), "an absurd hint is capped")
    }
}
