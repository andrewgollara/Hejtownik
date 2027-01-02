package pl.hejtownik.android.commandcenter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class PolishModelsTest {
    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    @Test
    fun theDefaultLayoutIsTheSpecOrderWithNothingHiddenAndStoresNothing() {
        val layout = WidgetLayout()
        assertEquals(
            listOf(
                CommandCenterWidget.Pulse, CommandCenterWidget.ReportQueue, CommandCenterWidget.WatchFeed, CommandCenterWidget.HotThreads,
                CommandCenterWidget.NewContent, CommandCenterWidget.StaffActivity, CommandCenterWidget.HotSpots, CommandCenterWidget.Trends,
            ),
            layout.order,
        )
        assertEquals(CommandCenterWidget.entries.filter { it != CommandCenterWidget.ActionLog }.toSet(), layout.order.toSet())
        assertEquals(emptyList(), layout.encodedOrder())
        assertEquals(emptySet(), layout.encodedHidden())
    }

    @Test
    fun hidingAndMovingChangeWhatIsShownAndRoundTripThroughTheStoredNames() {
        val moved = WidgetLayout().moveDown(CommandCenterWidget.Pulse).toggle(CommandCenterWidget.Trends)
        val shown = moved.shown(CommandCenterWidget.entries.toSet())
        assertEquals(CommandCenterWidget.ReportQueue, shown.first())
        assertFalse(CommandCenterWidget.Trends in shown)
        val back = WidgetLayout.of(moved.encodedOrder(), moved.encodedHidden())
        assertEquals(moved, back)
        assertEquals(moved.toggle(CommandCenterWidget.Trends), moved.copy(hidden = emptySet()))
    }

    @Test
    fun theLevelStillDecidesWhatExistsAndTheLogRowIsNotArrangeable() {
        val layout = WidgetLayout()
        assertEquals(listOf(CommandCenterWidget.Pulse), layout.shown(setOf(CommandCenterWidget.Pulse, CommandCenterWidget.ActionLog)))
        assertSame(layout, layout.toggle(CommandCenterWidget.ActionLog))
        assertSame(layout, layout.moveUp(CommandCenterWidget.Pulse), "the first cannot move up")
        assertSame(layout, layout.moveDown(CommandCenterWidget.Trends), "the last cannot move down")
    }

    @Test
    fun storedLayoutIsReadLeniently() {
        val layout = WidgetLayout.of(listOf("Trends", "Nope", "Trends", "Pulse"), setOf("Nope", "WatchFeed"))
        assertEquals(CommandCenterWidget.Trends, layout.order[0])
        assertEquals(CommandCenterWidget.Pulse, layout.order[1])
        assertEquals(WidgetLayout.Default.size, layout.order.size, "a widget missing from the stored order is appended")
        assertEquals(setOf(CommandCenterWidget.WatchFeed), layout.hidden)
    }

    @Test
    fun marksAreBoundedAndKeepTheNewest() {
        var marks = PanelMarks.None
        marks = marks.withSeen((1..PanelMarks.CAPACITY + 50).map { "k$it" })
        assertEquals(PanelMarks.CAPACITY, marks.seen.size)
        assertTrue(marks.isSeen("k${PanelMarks.CAPACITY + 50}"))
        assertFalse(marks.isSeen("k1"))
        assertSame(marks, marks.withSeen(listOf("k60")), "nothing new changes nothing")
    }

    @Test
    fun handledKeysAreSharedByPostAndCommentAndOnlyForContentTheSheetCanActOn() {
        assertEquals("post:wpis", handledKeyOf(false, "wpis"))
        assertEquals("comment:uuid", handledKeyOf(true, "uuid"))
        assertEquals(handledKeyOf(false, "wpis"), handledKeyOfReport("post", "wpis"))
        assertEquals(handledKeyOf(true, "uuid"), handledKeyOfReport("post_comment", "uuid"))
        assertNull(handledKeyOfReport("user", "ktos"))
        assertNull(handledKeyOfReport("post", ""))
        val marks = PanelMarks.None.withHandled(handledKeyOf(false, "wpis"))
        assertTrue(marks.isHandled(handledKeyOfReport("post", "wpis")))
        assertFalse(marks.isHandled(null))
    }

    @Test
    fun theAccentGoesToAtMostThreeElementsInDrawingOrder() {
        val needs = NeedsYou.of(NeedsYou.PENDING, NeedsYou.report("a"), NeedsYou.report("a"), NeedsYou.watch("w"), NeedsYou.thread("t"), NeedsYou.TREND_PENDING)
        assertEquals(NeedsYou.MAX, needs.size)
        assertTrue(NeedsYou.PENDING in needs)
        assertTrue(NeedsYou.report("a") in needs)
        assertTrue(NeedsYou.watch("w") in needs)
        assertFalse(NeedsYou.thread("t") in needs)
        assertFalse(NeedsYou.TREND_PENDING in needs)
        assertFalse(NeedsYou.PENDING in NeedsYou.None)
        assertTrue(NeedsYou.PENDING in NeedsYou.Unlimited, "a widget drawn alone keeps its colours")
    }

    @Test
    fun theDrawerBadgeIsTheLastReadingAndFadesWhenOldOrGone() {
        val badge = PulseBadge()
        assertEquals(0, PulseBadge.countAt(badge.sample.value, now))
        badge.publish(31, now)
        assertEquals(31, PulseBadge.countAt(badge.sample.value, now + 5.minutes))
        assertEquals(0, PulseBadge.countAt(badge.sample.value, now + PulseBadge.FRESH_FOR + 1.minutes), "an old reading is not shown")
        badge.publish(null, now)
        assertNull(badge.sample.value)
        badge.publish(4, now)
        badge.clear()
        assertNull(badge.sample.value)
        badge.publish(-1, now)
        assertNull(badge.sample.value)
    }

    @Test
    fun seenItemsLeaveTheNewItemsCountAndTheListDoesNotMove() {
        val posts = (1..4).map { CommandCenterWidgetFixtures.livePost("p$it", now - it.minutes) }
        val latest = NewContentStream.rows(posts, emptyList(), StreamFilter())
        val first = NewContentStream.view(latest, emptyList())
        val more = NewContentStream.rows(posts + CommandCenterWidgetFixtures.livePost("n1", now + 1.minutes), emptyList(), StreamFilter())
        assertEquals(1, NewContentStream.view(more, first.shownKeys).pending)
        assertEquals(0, NewContentStream.view(more, first.shownKeys, seen = setOf("post:n1")).pending)
        assertEquals(first.shownKeys, NewContentStream.view(more, first.shownKeys, seen = setOf("post:n1")).shownKeys)
    }
}
