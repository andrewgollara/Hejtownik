package pl.hejtownik.android.commandcenter

import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures.liveComment
import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures.livePost
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.source.LiveFlags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class NewContentStreamTest {
    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    private fun latest(filter: StreamFilter = StreamFilter(), extra: Int = 0): List<StreamRow> {
        val posts = (1..10).map { livePost("p$it", now - (it * 2).minutes) } + (1..extra).map { livePost("n$it", now + it.seconds) }
        val comments = (1..10).map { liveComment("c$it", now - (it * 2 - 1).minutes) }
        return NewContentStream.rows(posts, comments, filter)
    }

    @Test
    fun postsAndCommentsAreMixedNewestFirst() {
        val rows = latest()
        assertEquals(listOf("comment:c1", "post:p1", "comment:c2", "post:p2"), rows.take(4).map { it.key })
    }

    @Test
    fun theFiltersKeepKindsAndFlaggedItems() {
        val posts = listOf(livePost("p1", now), livePost("p2", now - 1.minutes, flags = LiveFlags(nsfw = true)))
        val comments = listOf(liveComment("c1", now, flags = LiveFlags(pendingReports = 1)), liveComment("c2", now - 1.minutes))
        assertEquals(listOf("post:p1", "post:p2"), NewContentStream.rows(posts, comments, StreamFilter(comments = false)).map { it.key }.sorted())
        assertEquals(listOf("comment:c1", "comment:c2"), NewContentStream.rows(posts, comments, StreamFilter(posts = false)).map { it.key }.sorted())
        assertEquals(listOf("comment:c1", "post:p2"), NewContentStream.rows(posts, comments, StreamFilter(flaggedOnly = true)).map { it.key }.sorted())
        assertEquals(emptyList(), NewContentStream.rows(posts, comments, StreamFilter(posts = false, comments = false)))
    }

    @Test
    fun theFirstViewTakesTheNewestItemsAtOnce() {
        val view = NewContentStream.view(latest(), emptyList())
        assertEquals(NewContentStream.SHOWN, view.rows.size)
        assertEquals(0, view.pending)
        assertEquals(view.rows.map { it.key }, view.shownKeys)
    }

    @Test
    fun newItemsWaitBehindThePillAndTheShownListDoesNotMove() {
        val first = NewContentStream.view(latest(), emptyList())
        val after = NewContentStream.view(latest(extra = 3), first.shownKeys)
        assertEquals(first.rows.map { it.key }, after.rows.map { it.key }, "nothing was inserted above what is being read")
        assertEquals(3, after.pending)
        assertEquals(first.shownKeys, after.shownKeys)
    }

    @Test
    fun fortyUpdatesInARowNeverMoveTheFirstVisibleItem() {
        val first = NewContentStream.view(latest(), emptyList())
        val firstKey = first.rows.first().key
        var shown = first.shownKeys
        for (step in 1..40) {
            val view = NewContentStream.view(latest(extra = step), shown)
            shown = view.shownKeys
            assertEquals(firstKey, view.rows.first().key, "step $step")
            assertEquals(first.rows.map { it.key }, view.rows.map { it.key }, "step $step")
            assertEquals(step, view.pending)
        }
    }

    @Test
    fun askingForTheNewItemsShowsThemFirstAndClearsThePill() {
        val first = NewContentStream.view(latest(), emptyList())
        val all = latest(extra = 3)
        val shown = NewContentStream.showNew(all)
        val view = NewContentStream.view(all, shown)
        assertEquals(listOf("post:n3", "post:n2", "post:n1"), view.rows.take(3).map { it.key })
        assertEquals(0, view.pending)
        assertTrue(first.rows.first().key !in view.rows.take(3).map { it.key })
    }

    @Test
    fun aShownItemUpdatesInPlaceWithoutMoving() {
        val first = NewContentStream.view(latest(), emptyList())
        val key = first.rows[2].key
        val updated = latest().map { if (it.key == key) it.copy(flags = LiveFlags(deleted = true)) else it }
        val view = NewContentStream.view(updated, first.shownKeys)
        assertEquals(first.rows.map { it.key }, view.rows.map { it.key })
        assertTrue(view.rows[2].flags.deleted)
    }

    @Test
    fun itemsThatLeaveTheFeedDropOutOfTheBottomOnly() {
        val first = NewContentStream.view(latest(), emptyList())
        val trimmed = latest().dropLast(8)
        val view = NewContentStream.view(trimmed, first.shownKeys)
        assertEquals(first.rows.take(view.rows.size).map { it.key }, view.rows.map { it.key })
    }

    @Test
    fun theOldTailOfTheFeedIsNotCountedAsNews() {
        val first = NewContentStream.view(latest(), emptyList())
        assertTrue(latest().size > first.rows.size)
        assertEquals(0, NewContentStream.view(latest(), first.shownKeys).pending)
    }

    @Test
    fun aRowTellsWhereItOpens() {
        val rows = NewContentStream.rows(listOf(livePost("p1", now)), listOf(liveComment("c1", now), liveComment("c2", now - 1.minutes, postSlug = null)), StreamFilter())
        val post = rows.single { it.key == "post:p1" }
        assertEquals("wpis-p1", post.postSlug)
        val comment = rows.single { it.key == "comment:c1" }
        assertEquals("wpis-p1" to "c1", comment.postSlug to comment.commentUuid)
        assertEquals(null, rows.single { it.key == "comment:c2" }.postSlug)
    }

    private fun view(mode: TileMode, age: Int? = null, failure: FailureKind? = null) = TileView(mode, age?.minutes, failure)

    @Test
    fun theWidgetIsHiddenOnlyWhenBothSourcesAreRefused() {
        assertEquals(TileMode.Hidden, streamWidgetView(view(TileMode.Hidden), view(TileMode.Hidden)).mode)
        val postsOnly = streamWidgetView(view(TileMode.Normal), view(TileMode.Hidden))
        assertEquals(TileMode.Normal, postsOnly.mode)
        assertTrue(postsOnly.commentsHidden)
        assertTrue(!postsOnly.postsHidden)
    }

    @Test
    fun theSkeletonStaysUntilBothActiveSourcesAnsweredAndAnErrorNeedsAllToFail() {
        assertEquals(TileMode.Loading, streamWidgetView(view(TileMode.Normal), view(TileMode.Loading)).mode)
        assertEquals(TileMode.Error, streamWidgetView(view(TileMode.Error, failure = FailureKind.Offline), view(TileMode.Error)).mode)
        assertEquals(TileMode.Stale, streamWidgetView(view(TileMode.Normal), view(TileMode.Error)).mode)
        val stale = streamWidgetView(view(TileMode.Stale, age = 3), view(TileMode.Stale, age = 5))
        assertEquals(TileMode.Stale, stale.mode)
        assertEquals(5.minutes, stale.age)
    }
}
