@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.repo

import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.words.Corpus
import pl.hejtownik.core.words.WordProfile
import pl.hejtownik.core.words.WordProfileBuilder
import pl.hejtownik.core.words.WordTokenizer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

class WordMatchSessionTest {

    private val random = Random(2)
    private val sport = Corpus.profile(random, Corpus.sport, docs = 12, minCount = 1, stems = 128)

    private fun sample(topic: List<String>, seed: Int): WordProfile {
        val b = WordProfileBuilder(WordTokenizer())
        repeat(3) { b.addDocument(Corpus.text(Random(seed + it), topic, 30)) }
        return b.build(64, 1)
    }

    private class Fake(
        val people: List<Candidate>,
        val own: WordRead<OwnWords>,
        val readable: (String) -> WordRead<Refined?>,
    ) : WordMatchRepository {
        var ownCalls = 0
        var harvests = 0
        var runs = 0
        val refined = ArrayList<String>()
        override fun beginRun() {
            runs++
        }
        override suspend fun cooldownUntilMillis(): Long? = null
        override suspend fun ownWords(viewer: String, excluded: Set<String>, flags: ContentFlags): WordRead<OwnWords> {
            ownCalls++
            return own
        }
        override suspend fun harvest(viewer: String, own: OwnWords?, localBlocked: Set<String>, flags: ContentFlags, force: Boolean): WordRead<Harvest> {
            harvests++
            return WordRead(Harvest(people, people.map { it.username.lowercase() }.toSet(), people.size, people.size))
        }
        override suspend fun refine(username: String, viewer: String, knownNames: Set<String>, flags: ContentFlags): WordRead<Refined?> {
            refined += username
            return readable(username)
        }
        override suspend fun latestPosts(username: String, flags: ContentFlags): WordRead<List<LatestPost>> = WordRead(emptyList())
    }

    private fun people(n: Int, topic: List<String> = Corpus.sport) = (1..n).map { Candidate("osoba$it", "Specjalista", null, sample(topic, it)) }

    private fun refinedOf(seed: Int, topic: List<String> = Corpus.sport) = WordRead<Refined?>(Refined(Corpus.profile(Random(seed), topic, 6, 2, 64), listOf(LatestPost("s", "t", 0, emptyList()))))

    private fun ownOf(profile: WordProfile = sport) = WordRead(OwnWords(profile, listOf("rower"), listOf("sport"), false))

    private fun params() = OpenParams(viewer = "ja")

    @Test
    fun theFirstWindowIsEightPeopleAndTheNextWindowOnlyWhenAsked() = runTest {
        val fake = Fake(people(30), ownOf()) { refinedOf(it.length + it.last().code) }
        val session = WordMatchSession(fake, MemoryWordCache(), { 1_000_000L }, random)
        val outcome = session.open(params())
        assertEquals(SessionState.Ready, outcome.state)
        assertEquals(8, fake.refined.size)
        session.refineMore()
        assertEquals(16, fake.refined.size)
        assertEquals(1, fake.harvests, "nothing starts a further wave by itself")
        assertEquals(1, fake.runs)
    }

    @Test
    fun aRunReadsAtMostFortyEightPeopleAndThenStops() = runTest {
        val fake = Fake(people(80), ownOf()) { refinedOf(it.length * 7 + it.last().code) }
        val session = WordMatchSession(fake, MemoryWordCache(), { 1_000_000L }, random)
        session.open(params())
        repeat(10) { session.refineMore() }
        assertEquals(WordMatchLimits.SHORTLIST_PER_RUN, fake.refined.size)
        assertFalse(session.poolExhausted)
        session.searchFurther()
        assertEquals(2, fake.harvests)
        assertEquals(2, fake.runs)
        assertEquals(WordMatchLimits.SHORTLIST_PER_RUN + 8, fake.refined.size)
    }

    @Test
    fun freshCachedPeopleAndAFreshViewerCostNoRequests() = runTest {
        val cache = MemoryWordCache()
        val first = Fake(people(10), ownOf()) { refinedOf(it.length + it.last().code) }
        val a = WordMatchSession(first, cache, { 1_000_000L }, random)
        a.open(params())
        assertEquals(1, first.ownCalls)
        val second = Fake(people(10), WordRead(OwnWords(WordProfile.Empty, emptyList(), emptyList(), false), error = ApiError.Server(500))) { refinedOf(it.length + it.last().code) }
        val b = WordMatchSession(second, cache, { 1_000_000L + 60_000 }, random)
        val outcome = b.open(params())
        assertEquals(0, second.ownCalls)
        assertTrue(second.refined.none { it in first.refined }, "the people read before are not read again")
        assertEquals(SessionState.Ready, outcome.state)
        assertTrue(b.deck().isNotEmpty())
    }

    @Test
    fun anExpiredCacheIsReadAgain() = runTest {
        val cache = MemoryWordCache()
        val first = Fake(people(10), ownOf()) { refinedOf(it.length + it.last().code) }
        WordMatchSession(first, cache, { 1_000_000L }, random).open(params())
        val later = 1_000_000L + WordMatchLimits.CANDIDATE_TTL_MILLIS + 1
        val again = Fake(people(10), ownOf()) { refinedOf(it.length + it.last().code) }
        WordMatchSession(again, cache, { later }, random).open(params())
        assertEquals(1, again.ownCalls)
        assertEquals(8, again.refined.size)
    }

    @Test
    fun theViewersWordsAreSavedOnlyWhenTheirReadWasComplete() = runTest {
        val cache = MemoryWordCache()
        val partial = WordRead(OwnWords(sport, emptyList(), emptyList(), false), stop = Stop(StopReason.RateLimited, 5))
        val fake = Fake(people(5), partial) { refinedOf(1) }
        val outcome = WordMatchSession(fake, cache, { 1_000_000L }, random).open(params())
        assertNull(cache.viewer)
        assertEquals(SessionState.NoViewer, outcome.state)
    }

    @Test
    fun aPersonWhoCannotBeReadIsDroppedForGoodAndNeverCached() = runTest {
        val cache = MemoryWordCache()
        val fake = Fake(people(10), ownOf()) { name -> if (name == "osoba1") WordRead(null) else refinedOf(name.length + name.last().code) }
        val session = WordMatchSession(fake, cache, { 1_000_000L }, random)
        session.open(params())
        assertNull(cache.candidates["osoba1"])
        assertTrue(session.deck().none { it.id == "osoba1" })
        session.searchFurther()
        assertEquals(1, fake.refined.count { it == "osoba1" })
    }

    @Test
    fun whatIsKeptOnDiskIsRepeatedWordsOnlyAndHoldsNoDeniedWord() = runTest {
        val cache = MemoryWordCache()
        val fake = Fake(people(25), ownOf()) { refinedOf(it.length * 13 + it.last().code) }
        WordMatchSession(fake, cache, { 1_000_000L }, random).open(params())
        assertTrue(cache.candidates.isNotEmpty())
        for (c in cache.candidates.values) {
            assertTrue(c.stems.size <= WordProfileBuilder.CANDIDATE_STEMS)
            assertTrue(c.stems.values.all { it.count >= 2 })
            for (stem in c.stems.keys) assertFalse(pl.hejtownik.core.words.SensitiveWords.isDenied(stem))
        }
    }

    @Test
    fun peopleReadInAnEarlierRunStillRankFromTheCacheWithoutBeingReadAgain() = runTest {
        val cache = MemoryWordCache()
        val read = Fake(people(25), ownOf()) { refinedOf(it.length * 13 + it.last().code) }
        val first = WordMatchSession(read, cache, { 1_000_000L }, random)
        first.open(params())
        val before = first.deck().map { it.id }.toSet()
        assertTrue(before.isNotEmpty())
        assertTrue(cache.candidates.values.all { it.stems.size >= 15 }, "what was kept is enough to compare")
        val kept = cache.candidates.keys.toSet()
        val again = Fake(people(25), ownOf()) { refinedOf(it.length * 13 + it.last().code) }
        val second = WordMatchSession(again, cache, { 1_000_100L }, random)
        second.open(params())
        assertTrue(again.refined.none { it.lowercase() in kept }, "nobody cached is read again")
        assertTrue(second.deck().map { it.id }.toSet().containsAll(before.filter { it.lowercase() in kept }), "cached people are in the deck")
        assertTrue(second.deck().isNotEmpty())
    }

    @Test
    fun theDeckShowsLevelsAndWordsAndNoNumber() = runTest {
        val fake = Fake(people(30), ownOf()) { refinedOf(it.length * 3 + it.last().code, if (it.endsWith("1")) Corpus.kuchnia else Corpus.sport) }
        val session = WordMatchSession(fake, MemoryWordCache(), { 1_000_000L }, random)
        session.open(params())
        val deck = session.deck()
        assertTrue(deck.size >= 3)
        assertTrue(deck.all { Regex("\\d\\.\\d").find(it.toString()) == null })
        assertTrue(deck.any { it.chips.size in 2..5 } || deck.all { it.chips.isEmpty() })
        val pinned = deck[2].id
        assertEquals(pinned, session.deck(pinned = pinned).first().id)
        assertNotNull(session.info(pinned))
        assertEquals(1, session.latest(pinned).size)
    }

    @Test
    fun withNoWordsAtAllTheOrderIsTheCommunitysActivityAndNoChipIsShown() = runTest {
        val tiny = WordRead(OwnWords(WordProfile.Empty, emptyList(), emptyList(), true))
        val fake = Fake(people(12), tiny) { refinedOf(it.length + it.last().code) }
        val session = WordMatchSession(fake, MemoryWordCache(), { 1_000_000L }, random)
        val outcome = session.open(params())
        assertEquals(SessionState.NoWords, outcome.state)
        val deck = session.deck()
        assertEquals(8, deck.size)
        assertTrue(deck.all { it.chips.isEmpty() })
        assertTrue(deck.all { it.level == null }, "an order of activity claims no similarity")
        assertEquals(listOf("osoba1", "osoba2", "osoba3"), deck.take(3).map { it.id })
    }

    @Test
    fun aRenamedLadderIsReportedNotAnEmptyDeck() = runTest {
        val fake = object : WordMatchRepository by Fake(emptyList(), ownOf(), { refinedOf(1) }) {
            override suspend fun harvest(viewer: String, own: OwnWords?, localBlocked: Set<String>, flags: ContentFlags, force: Boolean) =
                WordRead(Harvest(emptyList(), emptySet(), 30, 3))
        }
        assertEquals(SessionState.RanksNotRecognised, WordMatchSession(fake, MemoryWordCache(), { 1L }, random).open(params()).state)
    }

    @Test
    fun forgettingSomebodyRemovesThemFromTheDeckAndTheCache() = runTest {
        val cache = MemoryWordCache()
        val fake = Fake(people(10), ownOf()) { refinedOf(it.length + it.last().code) }
        val session = WordMatchSession(fake, cache, { 1_000_000L }, random)
        session.open(params())
        val victim = session.deck().first().id
        session.forget(victim)
        assertTrue(session.deck().none { it.id == victim })
        assertNull(cache.candidates[victim.lowercase()])
        assertNull(session.info(victim))
    }
}
