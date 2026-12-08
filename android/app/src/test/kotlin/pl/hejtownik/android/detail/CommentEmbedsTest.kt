package pl.hejtownik.android.detail

import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.TestRelativeTimeStrings
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.MediaUi
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommentEmbedsTest {

    private fun map(vararg comments: pl.hejtownik.core.model.Comment): List<CommentUi> =
        comments.toList().toCommentTree(TestNow, ZoneId.of("Europe/Warsaw"), TestRelativeTimeStrings, HashSet())

    private fun urls(ui: CommentUi) = ui.media.map { (it as MediaUi.LinkPreview).url }

    @Test
    fun aBareYoutubeLinkIsTheOnlyContentAndMakesOnePlaceholder() {
        val ui = map(testComment("c1", content = "https://youtu.be/dQw4w9WgXcQ")).single()
        assertEquals(listOf("https://youtu.be/dQw4w9WgXcQ"), urls(ui))
        val media = ui.media.single() as MediaUi.LinkPreview
        assertTrue(media.showPlayBadge)
        assertEquals(null, media.imageUrl, "the placeholder downloads no thumbnail")
        assertEquals(null, media.otherSiteImageUrl)
    }

    @Test
    fun everyYoutubeFormAndTheOtherProvidersAreRecognised() {
        val text = """
            https://www.youtube.com/watch?v=dQw4w9WgXcQ
            https://www.youtube.com/shorts/aaaaaaaaaaa
        """.trimIndent()
        assertEquals(2, map(testComment("a", content = text)).single().media.size)
        assertEquals(1, map(testComment("b", content = "https://streamable.com/v4fw2a")).single().media.size)
        assertEquals(1, map(testComment("c", content = "https://vimeo.com/123456789")).single().media.size)
        assertEquals(1, map(testComment("d", content = "https://www.tiktok.com/@some.user/video/7123456789012345678")).single().media.size)
    }

    @Test
    fun aLinkInsideMarkdownAndNextToTextAndPunctuationIsFound() {
        assertEquals(1, map(testComment("a", content = "Zobacz [to](https://youtu.be/dQw4w9WgXcQ) koniecznie")).single().media.size)
        assertEquals(1, map(testComment("b", content = "Patrz: https://youtu.be/dQw4w9WgXcQ.")).single().media.size)
        assertEquals(1, map(testComment("c", content = "(https://youtu.be/dQw4w9WgXcQ)")).single().media.size)
        assertEquals(1, map(testComment("d", content = "<https://youtu.be/dQw4w9WgXcQ>")).single().media.size)
    }

    @Test
    fun atMostTwoEmbedsPerCommentAndTheSameVideoOnlyOnce() {
        val text = "https://youtu.be/aaaaaaaaaaa https://youtu.be/bbbbbbbbbbb https://youtu.be/ccccccccccc https://youtu.be/aaaaaaaaaaa"
        assertEquals(listOf("https://youtu.be/aaaaaaaaaaa", "https://youtu.be/bbbbbbbbbbb"), urls(map(testComment("a", content = text)).single()))
        val twice = "https://youtu.be/aaaaaaaaaaa https://www.youtube.com/watch?v=aaaaaaaaaaa"
        assertEquals(1, map(testComment("b", content = twice)).single().media.size)
    }

    @Test
    fun notAnEmbedIsNoMedia() {
        for (text in listOf(
            "zwykły tekst bez linku",
            "https://example.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com.evil.com/watch?v=dQw4w9WgXcQ",
            "http://youtu.be/dQw4w9WgXcQ",
            "https://user:pw@youtu.be/dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&v=bbbbbbbbbbb",
            "https://www.youtube.com/@kanal",
            "https://streamable.com/login",
            "javascript:alert(1) https://youtu.be/short",
        )) {
            assertTrue(map(testComment("x", content = text)).single().media.isEmpty(), text)
        }
    }

    @Test
    fun repliesAtAnyDepthGetTheirOwnEmbeds() {
        val tree = map(testComment("a", testComment("b", testComment("c", content = "https://youtu.be/dQw4w9WgXcQ"), content = "bez"), content = "https://vimeo.com/123456789"))
        val all = generateSequence(listOf(tree.single())) { level -> level.flatMap { it.replies }.takeIf { it.isNotEmpty() } }.flatten().toList()
        assertEquals(listOf(1, 0, 1), all.map { it.media.size })
    }

    @Test
    fun theTextStaysAsWrittenSoTheLinkStaysTappable() {
        val ui = map(testComment("a", content = "https://youtu.be/dQw4w9WgXcQ")).single()
        assertEquals("https://youtu.be/dQw4w9WgXcQ", ui.contentMarkdown)
    }

    @Test
    fun aHugeCommentIsScannedWithoutBlowingUp() {
        val text = "https://youtu.be/aaaaaaaaaaa ".repeat(5000) + "x".repeat(100_000)
        assertEquals(1, map(testComment("a", content = text)).single().media.size)
    }

    private fun embeds(text: String) = map(testComment("x", content = text)).single().media

    @Test
    fun aLinkInsideASpoilerMakesNoEmbedButOneBesideItDoes() {
        assertTrue(embeds("||https://youtu.be/dQw4w9WgXcQ||").isEmpty())
        assertTrue(embeds("||patrz https://youtu.be/dQw4w9WgXcQ tutaj||").isEmpty())
        assertEquals(1, embeds("||spoiler|| https://youtu.be/dQw4w9WgXcQ").size)
        assertEquals(1, embeds("https://youtu.be/dQw4w9WgXcQ ||spoiler||").size)
        assertEquals(listOf("https://youtu.be/bbbbbbbbbbb"), embeds("||https://youtu.be/aaaaaaaaaaa|| https://youtu.be/bbbbbbbbbbb").map { (it as MediaUi.LinkPreview).url })

        assertEquals(1, embeds("|| https://youtu.be/dQw4w9WgXcQ ||").size)
        assertEquals(1, embeds("|| https://youtu.be/dQw4w9WgXcQ").size)
    }

    @Test
    fun aLinkInCodeMakesNoEmbed() {
        assertTrue(embeds("```\nhttps://youtu.be/dQw4w9WgXcQ\n```").isEmpty())
        assertTrue(embeds("~~~\nhttps://youtu.be/dQw4w9WgXcQ\n~~~").isEmpty())
        assertTrue(embeds("```\nhttps://youtu.be/dQw4w9WgXcQ").isEmpty(), "an unclosed fence hides the rest")
        assertTrue(embeds("`https://youtu.be/dQw4w9WgXcQ`").isEmpty())
        assertTrue(embeds("``https://youtu.be/dQw4w9WgXcQ``").isEmpty())
        assertEquals(1, embeds("`kod` https://youtu.be/dQw4w9WgXcQ").size)
    }

    @Test
    fun aDeletedCommentHasNoMedia() {
        val deleted = testComment("d", content = "https://youtu.be/dQw4w9WgXcQ").copy(status = "deleted")
        assertTrue(map(deleted).single().media.isEmpty())
    }

    @Test
    fun hostileInputMakesNoEmbed() {
        for (text in listOf(
            "https://user:pw@youtu.be/dQw4w9WgXcQ",
            "https://youtu.be:8080/dQw4w9WgXcQ",
            "http://youtu.be/dQw4w9WgXcQ",
            "HTTPS://youtu.be/dQw4w9WgXcQ",
            "https://youtu.be/%64QW4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ%2e",
            "https://www.youtube.com/embed/../watch?v=dQw4w9WgXcQ",
            "https://youtu.bе/dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ#t=1",
            "https://youtu.be//dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ/",
        )) {
            assertTrue(embeds(text).isEmpty(), text)
        }
    }

    @Test
    fun anEntityInTheQueryIsDecodedOnceAndStillOnlyTheIdIsTaken() {
        val media = embeds("https://www.youtube.com/watch?v=dQw4w9WgXcQ&amp;t=5s").single() as MediaUi.LinkPreview
        assertEquals("youtube.com", media.host)
    }

    @Test
    fun onlyTheFirstFortyAddressesAreLookedAt() {
        val junk = (1..40).joinToString(" ") { "https://example.com/$it" }
        assertTrue(embeds("$junk https://youtu.be/dQw4w9WgXcQ").isEmpty())
    }

    @Test
    fun aReplyAtTheDepthCapAndBelowItKeepsItsEmbed() {
        var chain = testComment("leaf", content = "https://youtu.be/dQw4w9WgXcQ")
        for (i in 1..(pl.hejtownik.designsystem.component.MaxCommentDepth + 2)) chain = testComment("n$i", chain, content = "tekst $i")
        val all = generateSequence(map(chain)) { level -> level.flatMap { it.replies }.takeIf { it.isNotEmpty() } }.flatten().toList()
        assertEquals(1, all.count { it.media.isNotEmpty() })
        assertEquals(1, map(chain).flatMapRecursive().count { it.media.isNotEmpty() })
    }

    private fun List<CommentUi>.flatMapRecursive(): List<CommentUi> = flatMap { listOf(it) + it.replies.flatMapRecursive() }
}
