package pl.hejtownik.android.profile

import pl.hejtownik.android.detail.testComment
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.core.model.CommentPost
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProfileCommentMapperTest {

    private val zone = ZoneId.of("Europe/Warsaw")

    private fun map(comment: pl.hejtownik.core.model.Comment) = comment.toProfileComment(TestNow, zone, TestFeedStrings)

    @Test
    fun theSlugOfTheCommentIsUsedWhenThePostNamesNone() {
        val ui = map(testComment("c1").copy(post = CommentPost(slug = null, title = "Tytuł", excerpt = null), postSlug = "wpis-a"))
        assertEquals("wpis-a", ui?.postSlug)
        assertEquals("Tytuł", ui?.postLabel)
    }

    @Test
    fun theSlugOfThePostWinsWhenBothAreThere() {
        val ui = map(testComment("c1").copy(post = CommentPost(slug = "z-posta"), postSlug = "z-komentarza"))
        assertEquals("z-posta", ui?.postSlug)
    }

    @Test
    fun aCommentThatNamesNoPostAtAllIsLeftOut() {
        assertNull(map(testComment("c1").copy(post = CommentPost(slug = " ", title = "T"), postSlug = null)))
        assertNull(map(testComment("c1")))
    }

    @Test
    fun aDeletedCommentIsLeftOut() {
        assertNull(map(testComment("c1").copy(status = "deleted", postSlug = "wpis-a")))
    }
}
