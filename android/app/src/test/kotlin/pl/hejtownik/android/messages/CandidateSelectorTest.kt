package pl.hejtownik.android.messages

import pl.hejtownik.core.model.ConversationStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CandidateSelectorTest {

    private fun unread(uuid: String, lastUuid: String, from: String = "anna_test", status: ConversationStatus = ConversationStatus.Active, excerpt: String? = "Cześć") =
        conversation(uuid, with = from, isRead = false, status = status, last = message(lastUuid, author = from, content = "pełny tekst $lastUuid", excerpt = excerpt))

    @Test
    fun anUnreadActiveMessageOfSomebodyElseIsACandidateWithAnExcerptAndACleanName() {
        val selection = selectCandidates(listOf(unread("c1", "m1")), me = "kasia", announced = emptyMap(), baselined = true)
        val candidate = selection.candidates.single()
        assertEquals("c1", candidate.conversationUuid)
        assertEquals("m1", candidate.messageUuid)
        assertEquals("anna_test", candidate.sender)
        assertEquals("Cześć", candidate.excerpt)
        assertEquals(mapOf("c1" to "m1"), selection.seen)
        assertFalse(selection.silent)
    }

    @Test
    fun theFirstRunAfterEnablingOrAnAccountChangeAnnouncesNothingAndRecordsEveryLastMessage() {
        val list = listOf(unread("c1", "m1"), conversation("c2", isRead = true, last = message("m2")), conversation("c3", last = null))
        val selection = selectCandidates(list, "kasia", emptyMap(), baselined = false)
        assertTrue(selection.candidates.isEmpty())
        assertTrue(selection.silent)
        assertEquals(mapOf("c1" to "m1", "c2" to "m2"), selection.seen, "read and unread alike: whatever is the last message now is 'old'")
    }

    @Test
    fun aMessageAlreadyAnnouncedOrSeenIsNotAnnouncedAgainButANewerOneInTheSameConversationIs() {
        val announced = mapOf("c1" to "m1")
        assertTrue(selectCandidates(listOf(unread("c1", "m1")), "kasia", announced, true).candidates.isEmpty(), "dedupe by the message uuid")
        assertEquals(listOf("m2"), selectCandidates(listOf(unread("c1", "m2")), "kasia", announced, true).candidates.map { it.messageUuid }, "not by a count")
    }

    @Test
    fun aReadConversationIsNotACandidate() {
        val list = listOf(conversation("c1", isRead = true, last = message("m1")))
        assertTrue(selectCandidates(list, "kasia", emptyMap(), true).candidates.isEmpty())
    }

    @Test
    fun myOwnLastMessageIsNotAnnouncedWhateverTheCase() {
        val list = listOf(unread("c1", "m1", from = "Kasia"))
        assertTrue(selectCandidates(list, "kasia", emptyMap(), true).candidates.isEmpty())
    }

    @Test
    fun aConversationThatIsNotActiveIsSkippedWhichFailsClosedForABlockedSenderOnAColdWorker() {
        for (status in listOf(ConversationStatus.Blocked, ConversationStatus.Archived, ConversationStatus.Left, ConversationStatus.Unknown("???"), ConversationStatus.Unknown(""))) {
            assertTrue(selectCandidates(listOf(unread("c1", "m1", status = status)), "kasia", emptyMap(), true).candidates.isEmpty(), "$status")
        }
    }

    @Test
    fun aSenderOrAnIdThatIsNotPlainIsSkippedNothingOddReachesANotification() {
        val odd = listOf(
            unread("c1", "m1", from = "kasia/../x"),
            unread("c 2", "m2"),
            unread("c3", "m 3"),
            unread("c4", "m4", from = "<b>anna</b>"),
        )
        assertTrue(selectCandidates(odd, "kasia", emptyMap(), true).candidates.isEmpty())
        assertNull(selectCandidates(listOf(conversation("c5", isRead = false, last = message("m5", author = "x y"))), "kasia", emptyMap(), true).candidates.firstOrNull())
    }

    @Test
    fun theExcerptIsPlainCappedAndFallsBackToTheContent() {
        val hostile = "‮gpj.exe‬ zażółć   gęślą\n\njaźń " + "x".repeat(1_000)
        val selection = selectCandidates(listOf(unread("c1", "m1", excerpt = hostile)), "kasia", emptyMap(), true)
        val text = selection.candidates.single().excerpt!!
        assertTrue(text.length <= NOTIFICATION_EXCERPT_LIMIT, "capped: ${text.length}")
        assertFalse('‮' in text || '‬' in text, "bidi controls are gone")
        assertFalse('\n' in text, "one line")
        assertTrue(text.startsWith("gpj.exe zażółć gęślą jaźń"))

        val noExcerpt = selectCandidates(listOf(unread("c1", "m1", excerpt = null)), "kasia", emptyMap(), true).candidates.single()
        assertEquals("pełny tekst m1", noExcerpt.excerpt, "the content when the list has no excerpt")
    }

    @Test
    fun aCandidateNeverPrintsItsTextOrName() {
        val text = selectCandidates(listOf(unread("c1", "m1", excerpt = "tajny tekst")), "kasia", emptyMap(), true).candidates.single().toString()
        assertFalse("tajny" in text || "anna_test" in text, text)
    }
}
