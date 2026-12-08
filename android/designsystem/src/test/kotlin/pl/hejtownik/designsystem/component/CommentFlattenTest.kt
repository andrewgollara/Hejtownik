package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CommentFlattenTest {

    private fun comment(id: String, vararg replies: CommentUi, depth: Int = 0): CommentUi = CommentUi(
        id = id,
        authorName = "autor-$id",
        authorAvatarUrl = null,
        timeLabel = "teraz",
        contentMarkdown = "treść $id",
        likeCount = 0,
        liked = false,
        depth = depth,
        replies = replies.toList(),
        replyCount = replies.sumOf { it.replyCount + 1 },
    )

    private fun List<CommentRowUi>.ids() = map { it.comment.id }

    @Test
    fun aListOfLeavesIsOneRowEachWithoutRails() {
        val rows = flattenComments(listOf(comment("a"), comment("b")), collapsed = emptySet())
        assertEquals(listOf("a", "b"), rows.ids())
        assertTrue(rows.all { it.railOwners.isEmpty() && !it.hasReplies && !it.collapsed && it.hiddenReplyCount == 0 })
    }

    @Test
    fun repliesFollowTheirParentDepthFirstAndCarryARailPerAncestor() {
        val tree = comment("a", comment("b", comment("c", depth = 2), depth = 1), comment("d", depth = 1))
        val rows = flattenComments(listOf(tree, comment("e")), collapsed = emptySet())
        assertEquals(listOf("a", "b", "c", "d", "e"), rows.ids())
        assertEquals(listOf(emptyList(), listOf("a"), listOf("a", "b"), listOf("a"), emptyList()), rows.map { it.railOwners })
        assertEquals(listOf(true, true, false, false, false), rows.map { it.hasReplies })
    }

    @Test
    fun aCollapsedThreadShowsOnlyItsHeadAndSaysHowManyAreHidden() {
        val tree = comment("a", comment("b", comment("c", depth = 2), depth = 1), comment("d", depth = 1))
        val rows = flattenComments(listOf(tree, comment("e")), collapsed = setOf("a"))
        assertEquals(listOf("a", "e"), rows.ids())
        assertTrue(rows[0].collapsed)
        assertEquals(3, rows[0].hiddenReplyCount, "b, c and d are all hidden")
        assertFalse(rows[1].collapsed)
    }

    @Test
    fun collapsingANestedReplyKeepsItsSiblingsAndAncestorsOpen() {
        val tree = comment("a", comment("b", comment("c", depth = 2), depth = 1), comment("d", depth = 1))
        val rows = flattenComments(listOf(tree), collapsed = setOf("b"))
        assertEquals(listOf("a", "b", "d"), rows.ids())
        assertFalse(rows[0].collapsed)
        assertTrue(rows[1].collapsed)
        assertEquals(1, rows[1].hiddenReplyCount)
    }

    @Test
    fun aCollapsedAncestorHidesAnAlreadyCollapsedDescendantToo() {
        val tree = comment("a", comment("b", comment("c", depth = 2), depth = 1))
        assertEquals(listOf("a"), flattenComments(listOf(tree), collapsed = setOf("a", "b")).ids())
    }

    @Test
    fun collapsingALeafOrAnUnknownIdChangesNothing() {
        val tree = comment("a", comment("b", depth = 1))
        val rows = flattenComments(listOf(tree), collapsed = setOf("b", "zzz"))
        assertEquals(listOf("a", "b"), rows.ids())
        assertFalse(rows[1].collapsed, "a comment without replies has nothing to collapse")
        assertEquals(0, rows[1].hiddenReplyCount)
    }

    @Test
    fun railsStopAtTheVisualIndentCapButRowsKeepTheirRealDepth() {

        var chain = comment("n6", depth = 6)
        for (d in 5 downTo 0) chain = comment("n$d", chain, depth = d)
        val rows = flattenComments(listOf(chain), collapsed = emptySet())
        assertEquals(7, rows.size)
        for (row in rows) {
            assertEquals(minOf(row.comment.depth, MaxVisualIndent), row.railOwners.size, "depth ${row.comment.depth}")
        }
        assertEquals(listOf("n0", "n1", "n2", "n3"), rows.last().railOwners)
        assertEquals(6, rows.last().comment.depth)
    }

    @Test
    fun aVeryDeepChainDoesNotOverflowTheStack() {

        var chain = comment("leaf", depth = 20_000)
        for (d in 19_999 downTo 0) chain = comment("n$d", chain, depth = d)
        val rows = flattenComments(listOf(chain), collapsed = emptySet())
        assertEquals(20_001, rows.size)
        assertEquals(MaxVisualIndent, rows.last().railOwners.size)
    }

    @Test
    fun everyReplyKnowsWhomItAnswersAndATopLevelCommentNobody() {
        val tree = comment("a", comment("b", comment("c", depth = 2), depth = 1), depth = 0)
        val rows = flattenComments(listOf(tree), collapsed = emptySet())
        assertEquals(listOf(null, "a", "b"), rows.map { it.parentId })
        assertEquals(listOf(null, tree.authorName, tree.replies.single().authorName), rows.map { it.parentAuthor })
    }

    @Test
    fun theCapsAreTheDocumentedOnes() {
        assertEquals(12, MaxCommentDepth)
        assertEquals(4, MaxVisualIndent)
    }
}
