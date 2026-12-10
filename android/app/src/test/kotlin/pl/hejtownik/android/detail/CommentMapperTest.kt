package pl.hejtownik.android.detail

import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.TestRelativeTimeStrings
import pl.hejtownik.android.feed.avatarImage
import pl.hejtownik.android.feed.postImage
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.MaxCommentDepth
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CommentMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun map(vararg comments: pl.hejtownik.core.model.Comment, seen: MutableSet<String> = HashSet()) =
        comments.toList().toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, seen)

    private fun List<CommentUi>.everyComment(): List<CommentUi> = flatMap { listOf(it) + it.replies.everyComment() }

    @Test
    fun theAuthorsRankIsShownByDefaultAndWhenTheSwitchIsOn() {
        val comments = listOf(testComment("u1", author = "kasia", rank = "Wzorowy"))
        assertEquals("Wzorowy", comments.toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet()).single().authorRank)
        assertEquals("Wzorowy", comments.toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet(), showRanks = true).single().authorRank)
    }

    @Test
    fun noRankIsCarriedWhenTheSwitchIsOffInTheWholeThread() {
        val comments = listOf(testComment("u1", testComment("u2", rank = "Pionier"), rank = "Wzorowy"))
        val forest = comments.toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet(), showRanks = false)
        assertTrue(forest.everyComment().isNotEmpty())
        assertTrue(forest.everyComment().all { it.authorRank == null })
    }

    @Test
    fun aMissingOrBlankRankIsNoRankAndALongOneIsCut() {
        val forest = listOf(
            testComment("a", rank = null),
            testComment("b", rank = "   "),
            testComment("c", rank = "x".repeat(200)),
        ).toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet())
        assertNull(forest[0].authorRank)
        assertNull(forest[1].authorRank)
        assertEquals(40, forest[2].authorRank?.length)
    }

    @Test
    fun theRankColourIsCarriedOnlyWithTheRankAndOnlyWhenItIsASixDigitHex() {
        val forest = listOf(
            testComment("a", rank = "Lider", rankColor = "#2e7d32"),
            testComment("b", rank = "Lider", rankColor = "red"),
            testComment("c", rank = null, rankColor = "#2e7d32"),
        ).toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet())
        assertEquals(0x2E7D32, forest[0].authorRankColorRgb)
        assertNull(forest[1].authorRankColorRgb)
        assertNull(forest[2].authorRankColorRgb, "no rank, no colour: the ring and the rank name go together")
    }

    @Test
    fun noRankColourIsCarriedWhenTheRankSwitchIsOff() {
        val forest = listOf(testComment("a", rank = "Lider", rankColor = "#2e7d32"))
            .toCommentTree(TestNow, warsaw, TestRelativeTimeStrings, HashSet(), showRanks = false)
        assertNull(forest.single().authorRankColorRgb)
    }

    @Test
    fun mapsTheFieldsOfAComment() {
        val ui = map(
            testComment(
                "u1",
                content = "Cześć [@ala](/uzytkownik/ala)",
                author = "kasia",
                avatar = avatarImage("k"),
                numLikes = 7,
                isLiked = true,
                createdAt = Instant.parse("2026-10-04T11:55:00+02:00"),
            ),
        ).single()
        assertEquals("u1", ui.id)
        assertEquals("kasia", ui.authorName)
        assertEquals("https://cdn.hejto.pl/uploads/users/images/avatars/250x250/k.jpg", ui.authorAvatarUrl)
        assertEquals("5 min temu", ui.timeLabel)
        assertEquals("Cześć [@ala](/uzytkownik/ala)", ui.contentMarkdown)
        assertEquals(7, ui.likeCount)
        assertTrue(ui.liked)
        assertEquals(0, ui.depth)
        assertEquals(0, ui.replyCount)
        assertEquals(emptyList(), ui.replies)
    }

    @Test
    fun theContentHasItsHtmlEntitiesDecodedOnceAndInvisibleCharactersRemoved() {
        assertEquals("Tom & Jerry \"x\"", map(testComment("a", content = "Tom &amp; Jerry &quot;x&quot;")).single().contentMarkdown)
        assertEquals("&lt;", map(testComment("a", content = "&amp;lt;")).single().contentMarkdown, "decoded once, not twice")
        assertEquals("Tekst", map(testComment("a", content = "${Char(0xFEFF)}Tekst${Char(0x200B)}")).single().contentMarkdown)
    }

    @Test
    fun anAvatarOrPictureThatIsNotHttpsIsDropped() {
        val ui = map(
            testComment("a", avatar = avatarImage("k", scheme = "http"), images = listOf(postImage("p", scheme = "http"), postImage("q"))),
        ).single()
        assertNull(ui.authorAvatarUrl)
        assertEquals(1, ui.imageUrls.size, "only the https picture is kept")
        assertTrue(ui.imageUrls.single().startsWith("https://"))
    }

    @Test
    fun aVideoEntryIsNotAPicture() {
        assertEquals(emptyList(), map(testComment("a", images = listOf(postImage("v", type = "video")))).single().imageUrls)
    }

    @Test
    fun likesSwitchedOffAreCarriedOver() {
        assertFalse(map(testComment("a", likesEnabled = false)).single().likesEnabled)
        assertTrue(map(testComment("a")).single().likesEnabled)
    }

    @Test
    fun aCommentFromTheFutureReadsTeraz() {

        assertEquals("teraz", map(testComment("a", createdAt = Instant.parse("2026-10-05T12:00:00+02:00"))).single().timeLabel)
    }

    @Test
    fun repliesAreNestedWithTheirDepthAndEveryAncestorCountsThem() {
        val tree = map(
            testComment("a", testComment("b", testComment("c")), testComment("d")),
            testComment("e"),
        )
        assertEquals(listOf("a", "e"), tree.map { it.id })
        val a = tree[0]
        assertEquals(listOf("b", "d"), a.replies.map { it.id })
        assertEquals(listOf(0, 1, 2, 1, 0), tree.everyComment().map { it.depth })
        assertEquals(3, a.replyCount, "b, c and d")
        assertEquals(1, a.replies[0].replyCount, "c")
        assertEquals(0, a.replies[1].replyCount)
        assertEquals(0, tree[1].replyCount)
    }

    @Test
    fun onlyTheCommentsBelowTheSecondLevelAreMarkedAsSeenOnlyInTheApp() {
        val tree = map(testComment("a", testComment("b", testComment("c", testComment("d"))), testComment("e")), testComment("f"))
        val marked = tree.everyComment().associate { it.id to it.onlyInApp }
        assertEquals(mapOf("a" to false, "b" to false, "c" to true, "d" to true, "e" to false, "f" to false), marked)
    }

    @Test
    fun theTopLevelCommentAndTheDepthOfACommentAreFoundInTheTree() {
        val tree = map(testComment("a", testComment("b", testComment("c"))), testComment("d"))
        assertEquals(CommentPlaceUi(depth = 0, rootId = "a"), commentPlaceIn(tree, "a"))
        assertEquals(CommentPlaceUi(depth = 1, rootId = "a"), commentPlaceIn(tree, "b"))
        assertEquals(CommentPlaceUi(depth = 2, rootId = "a"), commentPlaceIn(tree, "c"))
        assertEquals(CommentPlaceUi(depth = 0, rootId = "d"), commentPlaceIn(tree, "d"))
        assertEquals(null, commentPlaceIn(tree, "zzz"))
    }

    @Test
    fun replyOrderIsKept() {
        val tree = map(testComment("a", testComment("z"), testComment("m"), testComment("b")))
        assertEquals(listOf("z", "m", "b"), tree.single().replies.map { it.id })
    }

    @Test
    fun aThreadAsDeepAsTheCapKeepsItsNesting() {
        val tree = map(commentChain(MaxCommentDepth + 1))
        val all = tree.everyComment()
        assertEquals(MaxCommentDepth + 1, all.size)
        assertEquals((0..MaxCommentDepth).toList(), all.map { it.depth })
        assertEquals(MaxCommentDepth, tree.single().replyCount)
    }

    @Test
    fun repliesDeeperThanTheCapAreListedAsSiblingsAtTheCap() {
        val tree = map(commentChain(MaxCommentDepth + 6))
        val all = tree.everyComment()
        assertEquals(MaxCommentDepth + 6, all.size, "nothing is lost")
        assertTrue(all.all { it.depth <= MaxCommentDepth }, "no comment is deeper than the cap")

        val atCap = all.filter { it.depth == MaxCommentDepth }
        assertEquals((MaxCommentDepth..MaxCommentDepth + 5).map { "c$it" }, atCap.map { it.id })
        assertTrue(atCap.all { it.replies.isEmpty() && it.replyCount == 0 })

        assertEquals(MaxCommentDepth + 5, tree.single().replyCount)
    }

    @Test
    fun theFlattenedDescendantsKeepDepthFirstOrderWithTheirSiblings() {

        var deepest = testComment("x", testComment("x1", testComment("x1a")), testComment("x2"))
        for (d in MaxCommentDepth - 1 downTo 0) deepest = testComment("n$d", deepest)
        val all = map(deepest).everyComment()
        assertEquals(listOf("x", "x1", "x1a", "x2"), all.filter { it.depth == MaxCommentDepth }.map { it.id })
    }

    @Test
    fun anAbsurdlyDeepThreadDoesNotOverflowTheStack() {
        val tree = map(commentChain(60_000))
        assertEquals(60_000, tree.everyComment().size)
        assertEquals(59_999, tree.single().replyCount)
    }

    @Test
    fun aVeryWideThreadMapsToo() {
        val replies = (1..5_000).map { testComment("r$it") }.toTypedArray()
        val tree = map(testComment("root", *replies))
        assertEquals(5_000, tree.single().replies.size)
        assertEquals(5_000, tree.single().replyCount)
    }

    @Test
    fun aCommentSeenBeforeIsDroppedWithItsReplies() {

        val seen = HashSet<String>()
        assertEquals(listOf("a", "b"), map(testComment("a"), testComment("b"), seen = seen).map { it.id })
        val second = map(testComment("b", testComment("b1")), testComment("c"), seen = seen)
        assertEquals(listOf("c"), second.map { it.id })
        assertFalse("b1" in seen, "the dropped comment's replies were never taken")
    }

    @Test
    fun anIdRepeatedInsideOneThreadIsDropped() {
        val tree = map(testComment("a", testComment("b"), testComment("b", testComment("deep")), testComment("a")))
        assertEquals(listOf("a", "b"), tree.everyComment().map { it.id })
        assertEquals(1, tree.single().replyCount)
    }
}
