package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.messages.MessagingState
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReceiverGuardTest {

    private val in2100 = Instant.parse("2100-01-01T00:00:00Z")
    private val kasia = SessionState.LoggedIn("kasia", in2100)
    private val state = MessagingState(account = "kasia", access = MessagingAccess.Verified)
    private val data = "hejtownik-internal://conv/abc-1"

    @Test
    fun aValidIntentOfALoggedInSessionIsAccepted() {
        val verdict = assertIs<IntentVerdict.Accept>(ReceiverGuard.check(data, "abc-1", kasia, state))
        assertEquals("abc-1", verdict.conversation)
        assertEquals("kasia", verdict.account)
    }

    @Test
    fun withoutALoggedInSessionItIsDropped() {
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check(data, null, SessionState.LoggedOut(null), state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check(data, null, SessionState.Unknown, state))
    }

    @Test
    fun aBadIdOrADisagreeingExtraIsDropped() {
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check("hejtownik-internal://conv/a b", null, kasia, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check(data, "other", kasia, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check("https://www.hejto.pl/", null, kasia, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check(null, null, kasia, state))
    }

    @Test
    fun aStateOfAnotherAccountMeansADrop() {
        assertEquals(IntentVerdict.Drop, ReceiverGuard.check(data, null, SessionState.LoggedIn("ola", in2100), state))
        assertIs<IntentVerdict.Accept>(ReceiverGuard.check(data, null, SessionState.LoggedIn("KASIA", in2100), state), "the name is compared without case")
    }

    @Test
    fun aStateThatHasNotSeenAnyAccountYetDoesNotBlockButTheScreenStillNeedsAVerifiedVerdict() {
        assertIs<IntentVerdict.Accept>(ReceiverGuard.check(data, null, kasia, MessagingState()))
    }

    @Test
    fun anUnrestoredSessionIsPendingNotFinished() {
        assertTrue(ReceiverGuard.unknownIsPending(SessionState.Unknown))
        assertFalse(ReceiverGuard.unknownIsPending(SessionState.LoggedOut(null)), "only a LoggedOut session finishes the activity")
        assertFalse(ReceiverGuard.unknownIsPending(kasia))
    }

    @Test
    fun anAcceptedVerdictPrintsTheConversationOnly() {
        assertEquals("Accept(conversation=abc-1)", ReceiverGuard.check(data, null, kasia, state).toString())
    }

    @Test
    fun theStrictVariantAcceptsOnlyTheSessionsOwnVerifiedAccount() {
        val verdict = assertIs<IntentVerdict.Accept>(ReceiverGuard.checkStrict(data, "abc-1", kasia, state))
        assertEquals("abc-1", verdict.conversation)
        assertEquals("kasia", verdict.account)
        assertIs<IntentVerdict.Accept>(ReceiverGuard.checkStrict(data, null, SessionState.LoggedIn("KASIA", in2100), state), "the name is compared without case")
    }

    @Test
    fun theStrictVariantDropsAStateThatHasNotSeenTheAccountYetWhichTheLenientOneAccepts() {
        val unbound = MessagingState(access = MessagingAccess.Verified)
        assertIs<IntentVerdict.Accept>(ReceiverGuard.check(data, null, kasia, unbound), "the lenient guard (the screen) lets the foreground bind the account")
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, null, kasia, unbound), "a mutating receiver needs a state that belongs to this account")
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, null, kasia, MessagingState()))
    }

    @Test
    fun theStrictVariantDropsEveryVerdictThatIsNotVerified() {
        for (access in listOf(MessagingAccess.Unknown, MessagingAccess.NoAccess(null), MessagingAccess.NoAccess(Instant.parse("2026-11-17T10:00:00Z")))) {
            assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, null, kasia, MessagingState(account = "kasia", access = access)), "$access")
        }
    }

    @Test
    fun theStrictVariantDropsAnotherAccountNoSessionAndABadIdentityLikeTheLenientOne() {
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, null, SessionState.LoggedIn("ola", in2100), state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, null, SessionState.LoggedOut(null), state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, null, SessionState.Unknown, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict("hejtownik-internal://conv/a b", null, kasia, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(data, "other", kasia, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict("https://www.hejto.pl/", null, kasia, state))
        assertEquals(IntentVerdict.Drop, ReceiverGuard.checkStrict(null, "abc-1", kasia, state))
    }
}
