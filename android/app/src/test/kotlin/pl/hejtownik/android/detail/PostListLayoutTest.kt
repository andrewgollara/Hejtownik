package pl.hejtownik.android.detail

import pl.hejtownik.designsystem.component.DetailImageUi
import pl.hejtownik.designsystem.component.LinkBlockUi
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.component.OfferBlockUi
import pl.hejtownik.designsystem.component.samplePostDetail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostListLayoutTest {

    private val bare = samplePostDetail.copy(images = emptyList(), link = null, offer = null, media = emptyList(), tags = emptyList())

    private fun preview(url: String) = MediaUi.LinkPreview(
        key = url, url = url, host = "golero.pl", site = null, title = "t", description = null,
        imageUrl = null, faviconUrl = null, showPlayBadge = false,
    )

    @Test
    fun aBarePostHasTheHeaderAndItsBodyBlocksBeforeTheComments() {

        assertEquals(4, commentsHeaderIndex(bare, bodyBlocks = 3))
        assertEquals(1, commentsHeaderIndex(bare, bodyBlocks = 0))
    }

    @Test
    fun picturesMediaLinkOfferAndTagsEachAddTheirRows() {
        val link = LinkBlockUi(url = "https://golero.pl/a", host = "golero.pl", title = null, faviconUrl = null)
        val post = bare.copy(
            images = listOf(DetailImageUi("https://cdn.hejto.pl/a.jpg"), DetailImageUi("https://cdn.hejto.pl/b.jpg")),
            link = link,
            offer = OfferBlockUi(price = null, storeUrl = "https://golero.pl/a", storeHost = "golero.pl"),
            tags = listOf("kotlin"),
        )

        assertEquals(7, commentsHeaderIndex(post, bodyBlocks = 2))
    }

    @Test
    fun theSimilarPostsRowIsOneMoreRowBeforeTheComments() {
        assertEquals(4, commentsHeaderIndex(bare, bodyBlocks = 3))
        assertEquals(5, commentsHeaderIndex(bare, bodyBlocks = 3, similarRow = true))
        assertNull(commentsHeaderIndex(bare.copy(maskReason = "18+"), bodyBlocks = 3, similarRow = true))
    }

    @Test
    fun everyMediaEntryIsItsOwnRow() {
        val media = listOf(
            preview("https://a.example/x"),
            preview("https://b.example/y"),
        )
        assertEquals(1 + 1 + 2, commentsHeaderIndex(bare.copy(media = media), bodyBlocks = 1))
    }

    @Test
    fun aLinkThatIsAlreadyAPreviewHasNoSecondCard() {
        val url = "https://golero.pl/a"
        val link = LinkBlockUi(url = url, host = "golero.pl", title = null, faviconUrl = null)
        val preview = preview(url)
        val withBoth = bare.copy(link = link, media = listOf(preview))
        assertFalse(withBoth.showsLinkCard())
        assertEquals(1 + 1 + 1, commentsHeaderIndex(withBoth, bodyBlocks = 1))
        assertTrue(bare.copy(link = link).showsLinkCard())
    }

    @Test
    fun aLinkSpelledDifferentlyFromItsPreviewHasNoSecondCardEither() {
        val link = LinkBlockUi(url = "https://youtu.be/3v7FA9Pztr4", host = "youtu.be", title = null, faviconUrl = null)
        val preview = preview("https://www.youtube.com/watch?v=3v7FA9Pztr4&feature=youtu.be")
        assertTrue(bare.copy(link = link, media = listOf(preview)).showsLinkCard(), "by the address alone the two differ")
        assertFalse(bare.copy(link = link, media = listOf(preview), linkIsPreviewed = true).showsLinkCard())
    }

    @Test
    fun aMaskedPostHasNoCommentsToJumpTo() {
        assertNull(commentsHeaderIndex(bare.copy(maskReason = "Treści 18+"), bodyBlocks = 0))
    }
}
