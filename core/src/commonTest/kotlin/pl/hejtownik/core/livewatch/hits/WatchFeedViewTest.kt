package pl.hejtownik.core.livewatch.hits

import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.IgnoredPost
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class WatchFeedViewTest {
    private val clock = HandClock(TestEpoch + 10.hours)
    private val info = watchEntry("cisza", severity = WatchSeverity.Info)
    private val warn = watchEntry("afera", severity = WatchSeverity.Warn)
    private val alert = watchEntry("spam", severity = WatchSeverity.Alert, intent = WatchIntent.Act)
    private val entries = listOf(info, warn, alert)

    private fun watch() = WatchHits(clock, { matcherOf(*entries.toTypedArray()) })

    private fun WatchHits.comment(uuid: String, body: String, author: String = "demo_a", age: Duration = 10.seconds, slug: String? = "slug-p") =
        scan(liveComment(uuid, clock.now() - age, author, slug), textOf(body))

    private fun build(hits: WatchHits, list: WatchList = WatchList(entries = entries)) = WatchFeedView.build(hits.state.value, list, clock.now())

    @Test
    fun severityAndIntentComeFromTheEntriesThatStillCountAndSeveralEntriesAreOneCard() {
        val hits = watch()
        hits.comment("c1", "afera i spam")
        val card = assertIs<WatchCardView>(build(hits).single())
        assertEquals(WatchSeverity.Alert, card.severity)
        assertEquals(WatchIntent.Act, card.intent)
        assertEquals(listOf("e-afera", "e-spam"), card.reasons.map { it.entryId })
        assertEquals(listOf("afera", "spam"), card.reasons.map { it.matched })
        val snoozed = WatchList(entries = entries.map { if (it.id == "e-spam") it.copy(snoozeUntil = clock.now() + 1.hours) else it })
        val calmer = assertIs<WatchCardView>(build(hits, snoozed).single())
        assertEquals(WatchSeverity.Warn, calmer.severity)
        assertEquals(WatchIntent.Watch, calmer.intent)
        assertEquals(listOf("e-afera"), calmer.reasons.map { it.entryId })
    }

    @Test
    fun aCardWhoseEntriesAreAllGoneDisabledOrSnoozedIsLeftOutAndComesBackWhenTheSnoozeEnds() {
        val hits = watch()
        hits.comment("c1", "spam")
        assertEquals(0, build(hits, WatchList(entries = emptyList())).size)
        assertEquals(0, build(hits, WatchList(entries = entries.map { it.copy(enabled = false) })).size)
        val snoozed = WatchList(entries = entries.map { it.copy(snoozeUntil = clock.now() + 1.hours) })
        assertEquals(0, build(hits, snoozed).size)
        clock.advance(2.hours)
        assertEquals(1, build(hits, snoozed).size)
    }

    @Test
    fun ignoredAuthorsAndPostsHideTheirCardsFromTheListsOwnTruth() {
        val hits = watch()
        hits.comment("c1", "afera", author = "Demo_X")
        hits.comment("c2", "afera", author = "demo_y", slug = "slug-q")
        hits.comment("c3", "afera", author = "demo_z")
        val list = WatchList(
            entries = entries,
            ignoredAuthors = listOf(IgnoredAuthor("demo_x", until = null)),
            ignoredPosts = listOf(IgnoredPost("slug-q", until = clock.now() + 1.hours)),
        )
        assertEquals(listOf("comment:c3"), build(hits, list).map { it.key })
        clock.advance(2.hours)
        assertEquals(listOf("comment:c2", "comment:c3"), build(hits, list).map { it.key }.sorted())
    }

    @Test
    fun theListIsOrderedBySeverityThenNewestFirst() {
        val hits = watch()
        hits.comment("i1", "cisza", age = 1.minutes)
        hits.comment("w1", "afera", age = 5.minutes)
        hits.comment("a1", "spam", age = 9.minutes)
        hits.comment("w2", "afera", age = 3.minutes)
        assertEquals(listOf("comment:a1", "comment:w2", "comment:w1", "comment:i1"), build(hits).map { it.key })
    }

    @Test
    fun moreThanFiveHitsByOneAuthorWithinTenMinutesCollapseIntoOneSeries() {
        val hits = watch()
        for (n in 1..6) hits.comment("s$n", "afera", author = "Demo_S", age = (n * 90).seconds)
        hits.comment("other", "afera", author = "demo_o")
        val feed = build(hits)
        assertEquals(2, feed.size)
        val series = feed.filterIsInstance<WatchSeriesView>().single()
        assertEquals("Demo_S", series.author)
        assertEquals(6, series.members.size)
        assertEquals("comment:s1", series.members.first().key)
        assertEquals("series:demo_s", series.key)
        assertEquals(7, WatchFeedView.inLastHour(feed, clock.now()))
    }

    @Test
    fun fiveHitsOrHitsSpreadOverMoreThanTenMinutesStayCards() {
        val hits = watch()
        for (n in 1..5) hits.comment("f$n", "afera", author = "demo_f", age = (n * 60).seconds)
        for (n in 1..6) hits.comment("g$n", "afera", author = "demo_g", age = (n * 3).minutes)
        val feed = build(hits)
        assertTrue(feed.none { it is WatchSeriesView && it.author == "demo_f" })
        assertTrue(feed.none { it is WatchSeriesView })
        assertEquals(11, feed.size)
    }

    @Test
    fun theSeriesTakesTheHighestSeverityOfItsMembers() {
        val hits = watch()
        for (n in 1..5) hits.comment("m$n", "cisza", author = "demo_m", age = (n * 30).seconds)
        hits.comment("m6", "spam", author = "demo_m", age = 4.minutes)
        val series = assertIs<WatchSeriesView>(build(hits).single())
        assertEquals(WatchSeverity.Alert, series.severity)
        assertEquals(WatchIntent.Act, series.intent)
    }

    @Test
    fun theHourCountUsesTheItemsOwnTimeAndHitsPastTheDayAreLeftOut() {
        val hits = watch()
        hits.comment("n1", "afera", age = 10.minutes)
        hits.comment("n2", "afera", age = 2.hours)
        assertEquals(1, WatchFeedView.inLastHour(build(hits), clock.now()))
        clock.advance(25.hours)
        assertFalse(build(hits).isNotEmpty())
    }

    @Test
    fun nothingPrintsAWordOfTheText() {
        val hits = watch()
        for (n in 1..6) hits.comment("p$n", "sekretna afera", author = "demo_p", age = n.minutes)
        val printed = build(hits).joinToString { it.toString() } + build(hits).filterIsInstance<WatchSeriesView>().flatMap { it.members }.joinToString { it.toString() + it.reasons.joinToString { r -> r.toString() } }
        assertFalse("sekretna" in printed || "afera" in printed)
    }

    @Test
    fun aCardNamesAtMostTheLimitOfReasonsAndKeepsTheDeletedFlag() {
        val many = (1..30).map { watchEntry("afera", id = "x$it") }
        val hits = WatchHits(clock, { matcherOf(*many.toTypedArray()) })
        hits.scan(liveComment("c1", clock.now() - 5.seconds).copy(flags = pl.hejtownik.core.livewatch.source.LiveFlags(deleted = true)), textOf("afera"))
        val card = assertIs<WatchCardView>(WatchFeedView.build(hits.state.value, WatchList(entries = many), clock.now()).single())
        assertEquals(pl.hejtownik.core.watch.WatchLimits.MAX_MATCHED_HITS, card.reasons.size)
        assertTrue(card.deleted)
    }
}
