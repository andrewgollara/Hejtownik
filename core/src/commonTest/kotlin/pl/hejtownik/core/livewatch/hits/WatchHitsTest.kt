package pl.hejtownik.core.livewatch.hits

import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class WatchHitsTest {
    private val clock = HandClock()
    private var matcher: WatchMatcher? = matcherOf(watchEntry("afera"), watchEntry("spam", intent = WatchIntent.Act, severity = WatchSeverity.Alert))
    private var ignoredAuthors = emptySet<String>()
    private var ignoredPosts = emptySet<String>()

    private fun hits(capacity: Int = 500) = WatchHits(
        clock = clock,
        matcher = { matcher },
        ignored = { author, slug, _ -> author in ignoredAuthors || slug in ignoredPosts },
        capacity = capacity,
    )

    private fun WatchHits.post(uuid: String, body: String, author: String = "demo_a", age: kotlin.time.Duration = 10.seconds) =
        scan(livePost(uuid, clock.now() - age, author), textOf(body, title = "Tytul"))

    private fun WatchHits.comment(uuid: String, body: String, author: String = "demo_a", age: kotlin.time.Duration = 10.seconds) =
        scan(liveComment(uuid, clock.now() - age, author), textOf(body))

    @Test
    fun aHitKeepsTheMatchTheSnippetAndTheItemsIdentity() {
        val watch = hits()
        watch.comment("c1", "To jest afera w komentarzach", author = "demo_b")
        val record = watch.state.value.hits.single()
        assertEquals("comment:c1", record.key)
        assertEquals(ContentKind.Comment, record.match.contentKind)
        assertEquals("c1", record.match.contentId)
        assertEquals("slug-p", record.match.postSlug)
        assertEquals("demo_b", record.match.authorName)
        assertEquals(listOf("e-afera"), record.match.entryIds)
        assertEquals("To jest afera w komentarzach", record.match.snippet.text)
        assertEquals(listOf(8..12), record.match.snippet.highlights)
    }

    @Test
    fun aPostIsScannedWithItsTitleAndAnItemNothingMatchedLeavesNoHit() {
        val watch = hits()
        watch.post("p1", "zwykla tresc")
        assertTrue(watch.state.value.hits.isEmpty())
        watch.scan(livePost("p2", clock.now()), textOf("zwykla tresc", title = "Afera w tytule"))
        val record = watch.state.value.hits.single()
        assertTrue(record.match.snippetInTitle)
        assertEquals("slug-p2", record.match.postSlug)
    }

    @Test
    fun oneCardPerItemEvenWhenScannedAgainOrManyEntriesHit() {
        val watch = hits()
        watch.comment("c1", "afera i spam razem")
        watch.comment("c1", "afera i spam razem")
        val record = watch.state.value.hits.single()
        assertEquals(listOf("e-afera", "e-spam"), record.match.entryIds)
        assertEquals(WatchSeverity.Alert, record.match.severity)
        assertEquals(WatchIntent.Act, record.match.intent)
    }

    @Test
    fun theCheckedCountIsTheProofAndOnlyCountsTheLastHour() {
        val watch = hits()
        repeat(3) { watch.comment("a$it", "nic") }
        clock.advance(30.minutes)
        repeat(2) { watch.comment("b$it", "nic") }
        assertEquals(5, watch.state.value.checkedIn(clock.now()))
        assertEquals(5L, watch.state.value.checkedTotal)
        clock.advance(45.minutes)
        assertEquals(2, watch.state.value.checkedIn(clock.now()))
        watch.comment("late", "nic")
        assertEquals(3, watch.state.value.checkedIn(clock.now()))
        assertEquals(6L, watch.state.value.checkedTotal)
    }

    @Test
    fun withoutAnActiveListNothingIsScannedOrCounted() {
        val watch = hits()
        matcher = null
        watch.comment("c1", "afera")
        matcher = WatchMatcher.EMPTY
        watch.comment("c2", "afera")
        assertEquals(0L, watch.state.value.checkedTotal)
        assertTrue(watch.state.value.hits.isEmpty())
    }

    @Test
    fun anIgnoredAuthorOrPostIsCheckedButNeverKept() {
        val watch = hits()
        ignoredAuthors = setOf("demo_x")
        ignoredPosts = setOf("slug-p9")
        watch.comment("c1", "afera", author = "demo_x")
        watch.comment("c2", "afera", author = "demo_y")
        watch.scan(liveComment("c3", clock.now(), "demo_z", postSlug = "slug-p9"), textOf("afera"))
        assertEquals(listOf("comment:c2"), watch.state.value.hits.map { it.key })
        assertEquals(3L, watch.state.value.checkedTotal)
    }

    @Test
    fun theBufferIsBoundedAndNewestFirstAndDropsWhatIsTooOld() {
        val watch = hits(capacity = 3)
        for (n in 1..5) watch.comment("c$n", "afera", age = (10 - n).minutes)
        assertEquals(listOf("comment:c5", "comment:c4", "comment:c3"), watch.state.value.hits.map { it.key })
        clock.advance(25.hours)
        watch.comment("fresh", "afera", age = 0.seconds)
        assertEquals(listOf("comment:fresh"), watch.state.value.hits.map { it.key })
    }

    @Test
    fun aLateArrivingOlderItemTakesItsPlaceByItsOwnTime() {
        val watch = hits()
        watch.comment("new", "afera", age = 1.minutes)
        watch.comment("old", "afera", age = 20.minutes)
        watch.comment("mid", "afera", age = 5.minutes)
        assertEquals(listOf("comment:new", "comment:mid", "comment:old"), watch.state.value.hits.map { it.key })
    }

    @Test
    fun anActIntentHitVibratesOnceNoOftenerThanTheLimitAndOnlyForFreshItems() {
        val watch = hits()
        watch.comment("w", "afera")
        assertEquals(0L, watch.state.value.alertSerial)
        watch.comment("a1", "spam")
        assertEquals(1L, watch.state.value.alertSerial)
        clock.advance(10.seconds)
        watch.comment("a2", "spam")
        assertEquals(1L, watch.state.value.alertSerial)
        clock.advance(25.seconds)
        watch.comment("a3", "spam")
        assertEquals(2L, watch.state.value.alertSerial)
        clock.advance(1.minutes)
        watch.comment("old", "spam", age = 2.hours)
        assertEquals(2L, watch.state.value.alertSerial)
        assertEquals(5, watch.state.value.hits.size)
    }

    @Test
    fun dismissingAHitRemovesItKeepsItGoneWhenSeenAgainAndCountsTheFalseAlarmPerEntry() {
        val watch = hits()
        watch.comment("c1", "To afera, nie spam")
        watch.dismiss("comment:c1")
        assertTrue(watch.state.value.hits.isEmpty())
        watch.comment("c1", "To afera, nie spam")
        assertTrue(watch.state.value.hits.isEmpty())
        val alarms = watch.state.value.falseAlarms
        assertEquals(listOf("e-afera", "e-spam"), alarms.map { it.entryId })
        assertEquals(listOf("afera", "spam"), alarms.map { it.matched })
        watch.dismiss("comment:nope")
        assertEquals(2, watch.state.value.falseAlarms.size)
    }

    @Test
    fun falseAlarmsOlderThanAWeekAreForgotten() {
        val watch = hits()
        watch.comment("c1", "afera")
        watch.dismiss("comment:c1")
        clock.advance((8 * 24).hours)
        watch.comment("c2", "afera")
        watch.dismiss("comment:c2")
        assertEquals(1, watch.state.value.falseAlarms.size)
    }

    @Test
    fun forgettingAnAuthorAPostOrAnEntryDropsOnlyTheirHits() {
        val watch = hits()
        watch.comment("c1", "afera", author = "Demo_X")
        watch.scan(liveComment("c2", clock.now(), "demo_y", postSlug = "slug-gone"), textOf("afera"))
        watch.comment("c3", "spam", author = "demo_z")
        watch.comment("c4", "afera i spam", author = "demo_w")
        watch.forgetAuthor("demo_x")
        assertEquals(listOf("comment:c2", "comment:c3", "comment:c4"), watch.state.value.hits.map { it.key }.sorted())
        watch.forgetPost("slug-gone")
        watch.forgetEntry("e-spam")
        assertEquals(listOf("comment:c4"), watch.state.value.hits.map { it.key })
    }

    @Test
    fun clearDropsEverythingAndOtherItemsAreIgnored() {
        val watch = hits()
        watch.comment("c1", "afera")
        watch.clear()
        assertTrue(watch.state.value.hits.isEmpty())
        assertEquals(0L, watch.state.value.checkedTotal)
        assertEquals(WatchHitsSnapshot.Empty.alertSerial, watch.state.value.alertSerial)
    }

    @Test
    fun nothingPrintsAWordOfTheText() {
        val watch = hits()
        watch.comment("c1", "sekretna afera")
        watch.dismiss("comment:c1")
        watch.comment("c2", "sekretna afera")
        val state = watch.state.value
        val printed = listOf(state.toString(), state.hits.joinToString { it.toString() }, state.falseAlarms.joinToString { it.toString() })
        assertFalse(printed.any { "sekretna" in it || "afera" in it })
        val kept = hits()
        kept.comment("c3", "sekretna afera")
        val record = kept.state.value.hits.single()
        assertFalse("sekretna" in record.toString() || "sekretna" in record.match.toString() || "sekretna" in record.match.snippet.toString())
    }

    @Test
    fun aFloodOfWeakHitsCannotPushOutAnAlert() {
        val watch = hits(capacity = 5)
        watch.comment("alert", "spam", author = "demo_a", age = 50.minutes)
        for (n in 1..40) watch.comment("w$n", "afera", author = "flood_$n", age = (40 - n).seconds)
        val keys = watch.state.value.hits.map { it.key }
        assertEquals(5, keys.size)
        assertTrue("comment:alert" in keys, "the older Alert hit survived the flood: $keys")
        assertEquals(listOf("comment:w40", "comment:w39", "comment:w38", "comment:w37"), keys.filter { it != "comment:alert" })
    }

    @Test
    fun oneAuthorHoldsAtMostTheirShareAndTheirWeakestOldestGoFirst() {
        val watch = WatchHits(clock, { matcher }, capacity = 500, maxPerAuthor = 3)
        watch.comment("a1", "afera", author = "Spammer", age = 40.seconds)
        watch.comment("a2", "spam", author = "spammer", age = 30.seconds)
        watch.comment("a3", "afera", author = "SPAMMER", age = 20.seconds)
        watch.comment("a4", "afera", author = "spammer", age = 10.seconds)
        watch.comment("other", "afera", author = "demo_b", age = 60.seconds)
        val keys = watch.state.value.hits.map { it.key }.toSet()
        assertEquals(setOf("comment:a2", "comment:a3", "comment:a4", "comment:other"), keys)
    }

    @Test
    fun aHitThatIsEvictedAtOnceDoesNotBuzz() {
        val watch = WatchHits(clock, { matcher }, capacity = 500, maxPerAuthor = 1)
        watch.comment("first", "spam", author = "demo_a", age = 5.seconds)
        assertEquals(1L, watch.state.value.alertSerial)
        clock.advance(1.minutes)
        watch.comment("older", "spam", author = "demo_a", age = 2.minutes)
        assertEquals(1L, watch.state.value.alertSerial)
        assertEquals(listOf("comment:first"), watch.state.value.hits.map { it.key })
    }

    @Test
    fun afterCloseALateScanKeepsNothingAndTheAlertCounterNeverGoesBack() {
        val watch = hits()
        watch.comment("a1", "spam")
        assertEquals(1L, watch.state.value.alertSerial)
        watch.clear()
        assertTrue(watch.state.value.hits.isEmpty())
        assertEquals(1L, watch.state.value.alertSerial)
        watch.close()
        watch.comment("late", "spam")
        assertTrue(watch.state.value.hits.isEmpty())
        assertEquals(0L, watch.state.value.checkedTotal)
        assertEquals(1L, watch.state.value.alertSerial)
    }

    @Test
    fun anItemFromTheFutureIsNotNewerThanTheMomentItWasScanned() {
        val watch = hits()
        watch.comment("now", "afera", age = 5.seconds)
        watch.comment("future", "afera", age = (-3).hours)
        val records = watch.state.value.hits
        assertEquals(listOf("comment:future", "comment:now"), records.map { it.key })
        assertEquals(clock.now(), records.first().at)
    }

    @Test
    fun aHitKeepsWhetherTheItemWasAlreadyDeleted() {
        val watch = hits()
        watch.scan(liveComment("d1", clock.now(), "demo_a").copy(flags = pl.hejtownik.core.livewatch.source.LiveFlags(deleted = true)), textOf("afera"))
        watch.comment("d2", "afera")
        assertEquals(mapOf("comment:d1" to true, "comment:d2" to false), watch.state.value.hits.associate { it.key to it.deleted })
    }
}
