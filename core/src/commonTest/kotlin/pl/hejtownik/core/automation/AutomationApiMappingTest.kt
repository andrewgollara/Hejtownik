package pl.hejtownik.core.automation

import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UserSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class AutomationApiMappingTest {
    private val now = Instant.parse("2027-01-01T00:00:00Z")
    private val someone = UserSummary(username = "kasia")

    private fun post(author: UserSummary = someone, build: (Post) -> Post = { it }) =
        build(Post(slug = "s1", uuid = "u1", author = author, createdAt = now))

    @Test
    fun aPlainPostOfSomeoneElseIsOpen() {
        val p = post().toAutomationPost("ola")
        assertFalse(p.own)
        assertFalse(p.sensitive)
        assertFalse(p.liked)
        assertTrue(p.likesEnabled && p.commentsEnabled)
    }

    @Test
    fun theAccountsOwnPostsAreRecognisedWhateverTheCase() {
        assertTrue(post().toAutomationPost("KASIA").own)
    }

    @Test
    fun withoutTheAccountNameEveryPostCountsAsOwnSoNoneIsTouched() {
        assertTrue(post().toAutomationPost(null).own)
    }

    @Test
    fun sensitivePostsAreMarked() {
        assertTrue(post { it.copy(nsfw = true) }.toAutomationPost("ola").sensitive)
        assertTrue(post { it.copy(controversial = true) }.toAutomationPost("ola").sensitive)
        assertTrue(post { it.copy(warContent = true) }.toAutomationPost("ola").sensitive)
        assertTrue(post { it.copy(masked = true) }.toAutomationPost("ola").sensitive)
        assertTrue(post { it.copy(explicitLanguage = true) }.toAutomationPost("ola").sensitive)
    }

    @Test
    fun likedAndCommentedAndDisabledCarryOver() {
        val p = post { it.copy(isLiked = true, isCommented = true, likesEnabled = false, commentsEnabled = false) }.toAutomationPost("ola")
        assertEquals(listOf(true, true, false, false), listOf(p.liked, p.commented, p.likesEnabled, p.commentsEnabled))
    }

    private fun comment(uuid: String, author: String = "adam", build: (Comment) -> Comment = { it }) =
        build(Comment(uuid = uuid, contentPlain = "  Ala   ma\nkota ", author = UserSummary(username = author), createdAt = now))

    @Test
    fun theCommentsOfTheFeedAnswerAreCarriedWithTheirFlagsAndRepliesToo() {
        val reply = comment("r1", "ewa")
        val p = post { it.copy(comments = listOf(comment("c1").copy(replies = listOf(reply)), comment("c2", "OLA"))) }.toAutomationPost("ola", isBlocked = { it == "ewa" })

        assertEquals(listOf("c1", "r1", "c2"), p.comments.map { it.uuid })
        assertEquals(listOf(false, true, false), p.comments.map { it.blocked })
        assertEquals(listOf(false, false, true), p.comments.map { it.own }, "the account's own comment, whatever the case")
        assertEquals("Ala ma kota", p.comments.first().snippet)
        assertEquals("s1", p.comments.first().postSlug)
    }

    @Test
    fun reportedExplicitAndDeletedCommentsAreMarked() {
        val p = post {
            it.copy(
                comments = listOf(
                    comment("a") { c -> c.copy(isReported = true) },
                    comment("b") { c -> c.copy(numReports = 2) },
                    comment("c") { c -> c.copy(explicitLanguage = true) },
                    comment("d") { c -> c.copy(status = "deleted") },
                    comment("e") { c -> c.copy(isLiked = true, likesEnabled = false) },
                ),
            )
        }.toAutomationPost("ola")

        assertEquals(listOf(true, true, false, false, false), p.comments.map { it.reported })
        assertEquals(listOf(false, false, true, false, false), p.comments.map { it.explicit })
        assertEquals(listOf(false, false, false, true, false), p.comments.map { it.deleted })
        assertTrue(p.comments.last().liked && !p.comments.last().likesEnabled)
    }

    @Test
    fun withoutTheAccountNameEveryCommentCountsAsOwn() {
        assertTrue(post { it.copy(comments = listOf(comment("a"))) }.toAutomationPost(null).comments.single().own)
    }
}
