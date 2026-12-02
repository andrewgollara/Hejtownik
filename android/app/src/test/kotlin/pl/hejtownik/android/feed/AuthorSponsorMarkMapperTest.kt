package pl.hejtownik.android.feed

import pl.hejtownik.android.detail.testComment
import pl.hejtownik.android.detail.toCommentTree
import pl.hejtownik.android.detail.toPostDetailUi
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UserSummary
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthorSponsorMarkMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun Post.by(author: UserSummary) = copy(author = author)

    private fun Comment.by(author: UserSummary) = copy(author = author)

    private val plain = UserSummary(username = "kasia")
    private val sponsor = UserSummary(username = "user_09", sponsor = true)
    private val former = UserSummary(username = "byly", exSponsor = true)

    private val table = listOf(
        plain to (false to false),
        sponsor to (true to false),
        former to (false to true),
        UserSummary(username = "both", sponsor = true, exSponsor = true) to (true to true),
    )

    @Test
    fun aFeedCardCarriesTheAuthorsSponsorFlags() {
        for ((author, expected) in table) {
            val card = testPost().by(author).toFeedItem(TestNow, warsaw, TestFeedStrings, revealed = false).card
            assertEquals(expected, card.authorSponsor to card.authorExSponsor, author.username)
        }
    }

    @Test
    fun thePostScreenCarriesTheAuthorsSponsorFlags() {
        for ((author, expected) in table) {
            val ui = testPost().by(author).toPostDetailUi(TestNow, warsaw, TestFeedStrings)
            assertEquals(expected, ui.authorSponsor to ui.authorExSponsor, author.username)
        }
    }

    @Test
    fun aMaskedPostStillShowsWhoWroteIt() {
        val ui = testPost(masked = true).by(sponsor).toPostDetailUi(TestNow, warsaw, TestFeedStrings)
        assertTrue(ui.authorSponsor, "the author row is not part of the masked content")
    }

    @Test
    fun aCommentAndItsRepliesCarryTheirOwnAuthorsFlags() {
        val reply = testComment("r1").by(former)
        val tree = listOf(testComment("c1", reply).by(sponsor), testComment("c2").by(plain)).toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet())
        assertTrue(tree[0].authorSponsor && !tree[0].authorExSponsor)
        assertTrue(!tree[0].replies.single().authorSponsor && tree[0].replies.single().authorExSponsor)
        assertFalse(tree[1].authorSponsor || tree[1].authorExSponsor)
    }

    @Test
    fun aRealSponsorFlagOfTheApiIsReadFromTheAuthorObject() {

        val author = pl.hejtownik.core.api.HejtoJson.default.decodeFromString(
            UserSummary.serializer(),
            """{"username":"user_09","current_rank":"Lider","current_color":"#B266FF","verified":false,"sponsor":true,"ex_sponsor":false}""",
        )
        assertTrue(testPost().by(author).toFeedItem(TestNow, warsaw, TestFeedStrings, revealed = false).card.authorSponsor)
    }
}
