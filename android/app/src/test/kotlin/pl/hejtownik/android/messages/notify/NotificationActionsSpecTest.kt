package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.messages.MessageCandidate
import pl.hejtownik.android.settings.MessageTextMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationActionsSpecTest {

    private val candidate = MessageCandidate("c1", "m1", "anna_test", "Tajna treść", null)

    private fun spec(mode: MessageTextMode) = assertNotNull(buildMessageSpec(candidate, mode, TestNotifyStrings, alreadyShown = false))

    @Test
    fun everyModeCarriesAReplyAndAMarkReadActionBothRequiringAuthenticationOnALockedDevice() {
        for (mode in MessageTextMode.entries) {
            val actions = spec(mode).actions
            assertEquals(listOf(NotificationActionKind.Reply, NotificationActionKind.MarkRead), actions.map { it.kind }, "$mode")
            assertTrue(actions.all { it.authenticationRequired }, "$mode: setAuthenticationRequired(true) on both (API 31+)")
        }
    }

    @Test
    fun theReplyIsARemoteInputWithoutGeneratedRepliesAddressedToTheMutableReplyIntent() {
        val reply = spec(MessageTextMode.Always).actions.first { it.kind == NotificationActionKind.Reply }
        assertEquals("reply", reply.remoteInputKey)
        assertEquals(REPLY_INPUT_KEY, reply.remoteInputKey)
        assertFalse(reply.allowGeneratedReplies, "no suggested answers: the text of a stranger is not fed to anything")
        assertEquals(PendingIntentSpec.reply("c1"), reply.intent)
        assertTrue(reply.intent.mutable)
        assertEquals("Odpowiedz", reply.label)
        assertEquals("Twoja odpowiedź", reply.remoteInputLabel)
    }

    @Test
    fun theMarkReadActionIsImmutableAndHasNoTextInput() {
        val mark = spec(MessageTextMode.Always).actions.first { it.kind == NotificationActionKind.MarkRead }
        assertNull(mark.remoteInputKey)
        assertEquals(PendingIntentSpec.markReadAction("c1"), mark.intent)
        assertFalse(mark.intent.mutable)
    }

    @Test
    fun noActionSharesAnIdentityWithTheTapOrWithTheOtherAction() {
        val s = spec(MessageTextMode.Always)
        val keys = (s.actions.map { it.intent.filterKey } + s.contentIntent.filterKey)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun theActionsNeverCarryTheTextOfAMessage() {
        for (mode in MessageTextMode.entries) {
            val s = spec(mode)
            assertFalse("Tajna" in s.actions.joinToString { it.label + it.remoteInputLabel + it.intent })
        }
    }

    @Test
    fun aSentReplyAppendsTheOwnLineExceptWhereTheModeNeverShowsText() {
        assertEquals("moja odpowiedź", assertIs<ReplyRepost.Sent>(repostFor(ReplyOutcome.Sent("moja odpowiedź"), MessageTextMode.HiddenOnLockScreen, TestNotifyStrings)).ownLine)
        assertEquals("moja odpowiedź", assertIs<ReplyRepost.Sent>(repostFor(ReplyOutcome.Sent("moja odpowiedź"), MessageTextMode.Always, TestNotifyStrings)).ownLine)
        assertNull(assertIs<ReplyRepost.Sent>(repostFor(ReplyOutcome.Sent("moja odpowiedź"), MessageTextMode.Never, TestNotifyStrings)).ownLine, "16.5: no own text in Never")
    }

    @Test
    fun aFailedReplyShowsAVisibleFailedLineWithTheTextExceptInNever() {
        val failed = ReplyOutcome.Failed("moja odpowiedź", unknown = false)
        assertEquals("Nie wysłano: moja odpowiedź", assertIs<ReplyRepost.Failed>(repostFor(failed, MessageTextMode.Always, TestNotifyStrings)).line)
        assertEquals("Nie wysłano", assertIs<ReplyRepost.Failed>(repostFor(failed, MessageTextMode.Never, TestNotifyStrings)).line)
        assertTrue(assertIs<ReplyRepost.Failed>(repostFor(failed, MessageTextMode.Never, TestNotifyStrings)).offerOpen, "\"Otwórz\" is offered")
    }

    @Test
    fun anUnknownOutcomeSaysSoBecauseAResendCouldDuplicate() {
        val unknown = ReplyOutcome.Failed("x", unknown = true)
        assertEquals("Nie wiadomo, czy wysłano: x", assertIs<ReplyRepost.Failed>(repostFor(unknown, MessageTextMode.Always, TestNotifyStrings)).line)
        assertEquals("Nie wiadomo, czy wysłano", assertIs<ReplyRepost.Failed>(repostFor(unknown, MessageTextMode.Never, TestNotifyStrings)).line)
    }

    @Test
    fun aSessionThatIsNotReadyFailsVisiblyToo() {
        val repost = assertIs<ReplyRepost.Failed>(repostFor(ReplyOutcome.NotReady("x"), MessageTextMode.HiddenOnLockScreen, TestNotifyStrings))
        assertEquals("Nie wysłano: x", repost.line)
        assertTrue(repost.offerOpen)
    }

    @Test
    fun anOwnLineReadBackFromTheNotificationStaysTheViewersAndNeverBecomesAPersonNamedAt() {

        val afterReply = listOf(StyledLine("Nowa 12", 1L, "bartek_test"), StyledLine("moja odpowiedz", 2L, ""))
        val merged = mergeLines(afterReply, StyledLine("Nowa 13", 3L, "bartek_test"))
        assertEquals(listOf(false, true, false), merged.map { it.isOwn })
        assertEquals(listOf("bartek_test", "", "bartek_test"), merged.map { it.personKey })
        assertTrue(merged.filterNot { it.isOwn }.all { it.personKey.isNotBlank() }, "every other person is keyed by a cleaned username")
        assertFalse(StyledLine("x", 1L, "anna_test").isOwn)
    }

    @Test
    fun aBlankReplyAndADroppedOneChangeNothingButStopTheSpinnerOrNothingAtAll() {
        assertEquals(ReplyRepost.Unchanged, repostFor(ReplyOutcome.Blank, MessageTextMode.Always, TestNotifyStrings))
        assertEquals(ReplyRepost.None, repostFor(ReplyOutcome.Dropped, MessageTextMode.Always, TestNotifyStrings))
    }

    @Test
    fun theLineOfALongReplyIsCapped() {
        val long = "a".repeat(5000)
        val line = assertIs<ReplyRepost.Sent>(repostFor(ReplyOutcome.Sent(long), MessageTextMode.Always, TestNotifyStrings)).ownLine!!
        assertTrue(line.length <= NOTIFICATION_LINE_LIMIT)
    }

    @Test
    fun anOutcomeNeverPrintsTheTextOfTheReply() {
        for (outcome in listOf(ReplyOutcome.Sent("Tajne"), ReplyOutcome.Failed("Tajne", true), ReplyOutcome.NotReady("Tajne"))) {
            assertFalse("Tajne" in outcome.toString(), outcome::class.simpleName)
        }
        assertFalse("Tajne" in ReplyRepost.Failed("Nie wysłano: Tajne", true).toString())
        assertFalse("Tajne" in ReplyRepost.Sent("Tajne").toString())
    }
}
