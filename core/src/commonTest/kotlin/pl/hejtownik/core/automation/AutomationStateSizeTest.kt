package pl.hejtownik.core.automation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class AutomationStateSizeTest {
    private val now = Instant.parse("2027-03-04T12:00:00Z")
    private val huge = "x".repeat(5_000)

    private fun worstCase(): AutomationState {
        var state = AutomationState(account = "ola")
        repeat(300) { i ->
            state = state.rememberingComment(CommentLikeRecord("$i-$huge", huge, huge, now - i.minutes))
            state = state.rehearsing(DryRunEntry(now, AutomationKind.CommentLike, huge, huge, huge, huge, huge))
            state = state.remembering("$i-$huge")
        }
        return state
    }

    @Test
    fun theWorstCaseStillEncodesWithinTheLimitAndDecodesIntact() {
        val state = worstCase()

        val text = AutomationStateCodec.encode(state)

        assertTrue(text.length <= AutomationStateCodec.MAX_TEXT, "encoded ${text.length}")
        val back = AutomationStateCodec.decode(text)
        assertFalse(back.damaged, "a state at its limit is never read back as damaged")
        assertEquals("ola", back.account)
        assertTrue(back.commentLikes.isNotEmpty() && back.commentLikes.last().uuid.startsWith("299-"), "the newest entries stay")
        assertTrue(back.dryLog.isNotEmpty())
    }

    @Test
    fun theStoredStringsAreCapped() {
        val state = worstCase()

        assertTrue(state.commentLikes.all { it.uuid.length <= StoredFields.UUID && it.postSlug.length <= StoredFields.SLUG && it.author.length <= StoredFields.AUTHOR })
        assertTrue(state.dryLog.all { it.snippet.length <= StoredFields.SNIPPET && it.postSlug.length <= StoredFields.SLUG && (it.author?.length ?: 0) <= StoredFields.AUTHOR })
        assertTrue(state.recentSlugs.all { it.length <= StoredFields.SLUG })
    }

    @Test
    fun theOldestEntriesGoFirstWhenTheEncodedTextIsTooBig() {
        val state = worstCase()
        val trimmed = AutomationStateCodec.decode(AutomationStateCodec.encode(state))

        val kept = trimmed.commentLikes.map { it.uuid }
        assertEquals(state.commentLikes.map { it.uuid }.takeLast(kept.size), kept, "what is kept is the newest tail, in order")
    }

    @Test
    fun aSmallStateIsNotTouched() {
        val state = AutomationState(account = "ola").rememberingComment(CommentLikeRecord("c1", "p1", "ewa", now))
        assertEquals(state, AutomationStateCodec.decode(AutomationStateCodec.encode(state)))
    }

    @Test
    fun commentLikesOlderThanAWeekAreForgotten() {
        val state = AutomationState(
            commentLikes = listOf(CommentLikeRecord("old", "p1", "ewa", now - 8.days), CommentLikeRecord("new", "p2", "ola", now - 2.days)),
            dryLog = listOf(DryRunEntry(now - 8.days, AutomationKind.Piorun, "p1"), DryRunEntry(now - 1.hours, AutomationKind.Piorun, "p2")),
        )

        val pruned = state.pruned(now)

        assertEquals(listOf("new"), pruned.commentLikes.map { it.uuid })
        assertEquals(listOf("p2"), pruned.dryLog.map { it.postSlug })
    }
}
