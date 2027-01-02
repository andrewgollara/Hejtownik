package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.hits.WatchCardView
import pl.hejtownik.core.livewatch.hits.WatchReason
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class WatchFeedListTest {
    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    private fun card(n: Int, ageMinutes: Int) = WatchCardView(
        key = "post:$n", kind = ContentKind.Post, contentId = "p$n", postSlug = "s$n", author = "a$n", at = now - ageMinutes.minutes,
        severity = WatchSeverity.Warn, intent = WatchIntent.Watch, snippet = Snippet("t", emptyList()), snippetInTitle = false,
        reasons = listOf(WatchReason("e", "w", EntryKind.Word, MatchMode.Exact, "w")),
    )

    @Test
    fun theFirstViewShowsTheNewestUpToTheLimit() {
        val latest = (1..9).map { card(it, it) }
        val view = WatchFeedList.view(latest, emptyList(), 6)
        assertEquals(latest.take(6).map { it.key }, view.rows.map { it.key })
        assertEquals(0, view.pending)
    }

    @Test
    fun newerItemsWaitBehindTheCountAndNothingIsInsertedAboveWhatIsRead() {
        val before = (3..8).map { card(it, it) }
        val shown = WatchFeedList.view(before, emptyList(), 6).shownKeys
        val after = listOf(card(1, 1), card(2, 2)) + before
        val view = WatchFeedList.view(after, shown, 6)
        assertEquals(before.map { it.key }, view.rows.map { it.key })
        assertEquals(2, view.pending)
        assertEquals(after.take(6).map { it.key }, WatchFeedList.showNew(after, 6))
    }

    @Test
    fun anItemThatLeavesTheListLeavesTheViewAtOnceAndOlderOnesAreNotNews() {
        val before = (1..6).map { card(it, it) }
        val shown = WatchFeedList.view(before, emptyList(), 6).shownKeys
        val after = before.filter { it.key != "post:3" } + card(9, 90)
        val view = WatchFeedList.view(after, shown, 6)
        assertEquals(listOf("post:1", "post:2", "post:4", "post:5", "post:6"), view.rows.map { it.key })
        assertEquals(0, view.pending)
    }
}
