package pl.hejtownik.core.automation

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
}
