package pl.hejtownik.core.livewatch.source

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.VirtualClock
import pl.hejtownik.core.livewatch.hits.WatchHits
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class WatchHitsRequestsTest {

    private class Rig(scope: TestScope, withWatch: Boolean) {
        val clock = VirtualClock(scope.testScheduler).also { it.offset = 1.hours }
        val reads = ScriptedReads()
        val feed = LiveFeed()
        private val matcher = WatchMatcher.compile(
            listOf(WatchEntry(id = "e1", text = "afera", kind = EntryKind.Word, match = MatchMode.Exact, obfuscation = Obfuscation.Off)),
        )
        val hits = WatchHits(clock, { matcher })
        val fetcher = HejtoLiveFetcher(reads, feed, clock, if (withWatch) hits else null, random = { 0.0 })
        val outcomes = mutableListOf<FetchOutcome>()

        suspend fun play() {
            reads.posts += ok((1..3).reversed().map { post(it, title = if (it == 2) "Afera w tytule" else "Tytul $it") }, limit = 30)
            reads.comments += ok((1..3).reversed().map { comment(it, body = if (it == 3) "to jest afera" else "zwykly") }, limit = 30)
            outcomes += fetcher.fetch(LiveSource.Posts)
            outcomes += fetcher.fetch(LiveSource.Comments)
            reads.posts += ok((2..5).reversed().map { post(it, body = if (it == 5) "znowu afera" else "cisza") }, limit = 10)
            reads.comments += ok((3..4).reversed().map { comment(it, body = "afera afera") }, limit = 30)
            outcomes += fetcher.fetch(LiveSource.Posts)
            outcomes += fetcher.fetch(LiveSource.Comments)
        }
    }

    @Test
    fun withTheWatchOnTheRequestsAreExactlyTheOnesMadeWithoutIt() = runTest {
        val off = Rig(this, withWatch = false).also { it.play() }
        val on = Rig(this, withWatch = true).also { it.play() }
        assertEquals(off.reads.calls.map { Triple(it.name, it.page, it.limit) }, on.reads.calls.map { Triple(it.name, it.page, it.limit) })
        assertEquals(4, on.reads.calls.size)
        assertEquals(off.outcomes, on.outcomes)
        assertEquals(off.feed.posts.value.items, on.feed.posts.value.items)
        assertEquals(off.feed.comments.value.items, on.feed.comments.value.items)
    }

    @Test
    fun theHitsComeOnlyFromTheItemsThatWereFetchedAndEveryOneIsChecked() = runTest {
        val rig = Rig(this, withWatch = true).also { it.play() }
        val state = rig.hits.state.value
        assertEquals(setOf("post:p2", "post:p5", "comment:c3", "comment:c4"), state.hits.map { it.key }.toSet())
        assertEquals(3L + 3L + 2L + 1L, state.checkedTotal)
        assertTrue(rig.reads.calls.all { it.name == "posts" || it.name == "comments" })
    }
}
