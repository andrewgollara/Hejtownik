package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.messages.MessageCandidate
import pl.hejtownik.android.settings.MessageTextMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class NotificationSpecTest {

    private val candidate = MessageCandidate("c1", "m1", "anna_test", "Tajna treść wiadomości", Instant.parse("2026-11-17T11:00:00+01:00"))

    private fun spec(mode: MessageTextMode, alreadyShown: Boolean = false) = assertNotNull(buildMessageSpec(candidate, mode, TestNotifyStrings, alreadyShown))

    @Test
    fun theDefaultModeShowsTheTextPrivatelyWithAPublicVersionThatNamesNobodyAndQuotesNothing() {
        val spec = spec(MessageTextMode.HiddenOnLockScreen)
        assertEquals("Tajna treść wiadomości", spec.lineText)
        assertEquals(NotificationVisibility.Private, spec.visibility)
        assertEquals("Nowa wiadomość", spec.publicText, "no name, no text on the secure lock screen")
    }

    @Test
    fun alwaysShowsTheTextPubliclyWithNoSeparatePublicVersion() {
        val spec = spec(MessageTextMode.Always)
        assertEquals("Tajna treść wiadomości", spec.lineText)
        assertEquals(NotificationVisibility.Public, spec.visibility)
        assertNull(spec.publicText)
    }

    @Test
    fun neverNeverLetsTheTextOfAMessageIntoTheNotification() {
        val spec = spec(MessageTextMode.Never)
        assertEquals("Nowa wiadomość", spec.lineText)
        assertEquals(NotificationVisibility.Private, spec.visibility)
        assertEquals("Nowa wiadomość", spec.publicText)
        assertFalse("Tajna" in spec.toString() + spec.lineText + spec.publicText)
    }

    @Test
    fun aMessageWithoutAnExcerptSaysNewMessageInEveryMode() {
        val bare = MessageCandidate("c1", "m1", "anna_test", null, null)
        for (mode in MessageTextMode.entries) assertEquals("Nowa wiadomość", buildMessageSpec(bare, mode, TestNotifyStrings, false)!!.lineText, "$mode")
    }

    @Test
    fun thePersonIsKeyedAndNamedByTheCleanedUsernameOnly() {
        val spec = spec(MessageTextMode.Always)
        assertEquals("anna_test", spec.personKey)
        assertEquals("@anna_test", spec.personName)
    }

    @Test
    fun oneNotificationPerConversationWhichANewMessageReplacesAndWhichDoesNotAlertTwice() {
        val first = spec(MessageTextMode.Always)
        assertEquals("c1", first.tag, "notify(tag = conversation uuid, id = MESSAGE_ID)")
        assertEquals(NotificationIds.MESSAGE_ID, first.id)
        assertEquals(NotificationIds.CHANNEL_MESSAGES, first.channel)
        assertFalse(first.onlyAlertOnce)
        assertTrue(spec(MessageTextMode.Always, alreadyShown = true).onlyAlertOnce, "an update of a shown notification is silent")
        assertEquals(NotificationIds.GROUP_MESSAGES, first.group)
        assertTrue(first.autoCancel && first.categoryIsMessage)
    }

    @Test
    fun theTapOpensThisConversationThroughItsIdentityIntent() {
        val spec = spec(MessageTextMode.Always)
        assertEquals(PendingIntentSpec.openConversation("c1"), spec.contentIntent)
        assertFalse(spec.contentIntent.mutable)
    }

    @Test
    fun aConversationIdThatIsNotPlainBuildsNothing() {
        val odd = MessageCandidate("c1/../x", "m1", "anna_test", "x", null)
        assertNull(buildMessageSpec(odd, MessageTextMode.Always, TestNotifyStrings, false))
    }

    @Test
    fun theSpecNeverPrintsTheText() {
        assertFalse("Tajna" in spec(MessageTextMode.Always).toString())
        assertFalse("Tajna" in candidate.toString())
    }

    @Test
    fun aChangeOfTheModeCancelsEveryExistingMessageNotificationAndNoChangeCancelsNone() {
        for (a in MessageTextMode.entries) for (b in MessageTextMode.entries) {
            assertEquals(a != b, NotificationPrivacy.mustCancelExisting(a, b), "$a -> $b")
        }
    }

    @Test
    fun aNewLineIsAppendedToWhatTheNotificationShowedBeforeAndTheNewestEightAreKept() {
        var lines = emptyList<StyledLine>()
        for (i in 1..10) lines = mergeLines(lines, StyledLine("tekst $i", i.toLong(), "anna_test"))
        assertEquals(MAX_STYLE_LINES, lines.size)
        assertEquals("tekst 3", lines.first().text)
        assertEquals("tekst 10", lines.last().text)
    }

    @Test
    fun theSameMessageIsNotAppendedTwice() {
        val line = StyledLine("tekst", 1L, "anna_test")
        assertEquals(listOf(line), mergeLines(listOf(line), line))
    }

    @Test
    fun aSummaryIsPostedFromTwoConversationsOn() {
        assertFalse(needsGroupSummary(0))
        assertFalse(needsGroupSummary(1))
        assertTrue(needsGroupSummary(2))
    }
}
