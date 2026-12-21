package pl.hejtownik.android.tinder

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import pl.hejtownik.core.repo.CachedCandidate
import pl.hejtownik.core.repo.CachedViewer
import pl.hejtownik.core.repo.RequestBudget
import pl.hejtownik.core.repo.StopReason
import pl.hejtownik.core.repo.WordMatchLimits
import pl.hejtownik.core.words.StemCount
import pl.hejtownik.core.words.WordProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WordCacheStoreTest {

    private val disk = InMemoryPreferences()
    private val words = DataStoreWordCache(disk)
    private val day = 24L * 60 * 60 * 1000

    private fun viewer(at: Long, stems: Map<String, StemCount> = mapOf("rower" to StemCount(5, "rower"), "kawa" to StemCount(3, "kawa"))) =
        CachedViewer(WordProfile(stems, 200, 4), at, false, listOf("rowery", "kawa"), listOf("sport"))

    private fun candidate(name: String, at: Long, stems: Map<String, StemCount> = mapOf("rower" to StemCount(4, "rower"))) =
        CachedCandidate(name, "Gwiazdor", "https://cdn.hejto.pl/a.png", at, 90, stems)

    @Test
    fun theViewerAndTheCandidatesComeBackWithCountsAndNothingElse() = runBlocking {
        words.saveViewer(viewer(1_000))
        words.saveCandidates(listOf(candidate("anna", 1_000)))
        val loaded = words.load(2_000)
        assertEquals(mapOf("rower" to StemCount(5, "rower"), "kawa" to StemCount(3, "kawa")), loaded.viewer?.profile?.stems)
        assertEquals(200, loaded.viewer?.profile?.tokenTotal)
        assertEquals(listOf("rowery", "kawa"), loaded.viewer?.topTags)
        val back = loaded.candidates.single()
        assertEquals("anna", back.username)
        assertEquals(StemCount(4, "rower"), back.stems.getValue("rower"))
        assertEquals("https://cdn.hejto.pl/a.png", back.avatarUrl)
        assertEquals(90, back.tokens)
    }

    @Test
    fun theViewerGoesAfterThreeDaysAndACandidateAfterSeven() = runBlocking {
        words.saveViewer(viewer(0))
        words.saveCandidates(listOf(candidate("anna", 0), candidate("bartek", 6 * day)))
        val at4 = words.load(4 * day)
        assertNull(at4.viewer)
        assertEquals(listOf("anna", "bartek"), at4.candidates.map { it.username }.sorted())
        val at8 = words.load(8 * day)
        assertEquals(listOf("bartek"), at8.candidates.map { it.username })
        assertTrue(disk.data.first().asMap().keys.none { it.name == "p:anna" || it.name == "viewer" }, "what is past its time is deleted from the file, not only hidden")
    }

    @Test
    fun aStemSeenOnlyOnceInACandidateIsNotKept() = runBlocking {
        words.saveCandidates(listOf(candidate("anna", 0, mapOf("rower" to StemCount(1, "rower"), "kawa" to StemCount(2, "kawa")))))
        assertEquals(setOf("kawa"), words.load(1).candidates.single().stems.keys)
    }

    @Test
    fun theCacheKeepsAtMostOneHundredAndFiftyCandidatesAndTheOldestGoFirst() = runBlocking {
        words.saveCandidates((0 until WordMatchLimits.MAX_CANDIDATES + 5).map { candidate("u$it", it.toLong()) })
        val kept = words.load(10).candidates.map { it.username }
        assertEquals(WordMatchLimits.MAX_CANDIDATES, kept.size)
        assertTrue("u0" !in kept && "u${WordMatchLimits.MAX_CANDIDATES + 4}" in kept)
    }

    @Test
    fun aNameThatIsNotAUsernameIsNeverWrittenAsAKey() = runBlocking {
        words.saveCandidates(listOf(candidate("../../x", 0), candidate("a b", 0)))
        assertTrue(words.isEmpty())
    }

    @Test
    fun removeAndClearEmptyTheFile() = runBlocking {
        words.saveViewer(viewer(0))
        words.saveCandidates(listOf(candidate("anna", 0), candidate("bartek", 0)))
        words.remove("Anna")
        assertEquals(listOf("bartek"), words.load(1).candidates.map { it.username })
        words.clear()
        assertTrue(words.isEmpty())
        assertNull(words.load(1).viewer)
    }

    @Test
    fun theCounterRoundTripsAndStartsEmpty() = runBlocking {
        val limits = DataStoreTinderLimits(InMemoryPreferences())
        assertEquals(RequestBudget(), limits.load())
        limits.save(RequestBudget(day = 20_000, count = 120, cooldownUntilMillis = 99_000, strikesToday = 2))
        assertEquals(RequestBudget(day = 20_000, count = 120, cooldownUntilMillis = 99_000, strikesToday = 2), limits.load())
    }

    @Test
    fun theReasonOfACooldownAndTheBackoffRoundTrip() = runBlocking {
        val limits = DataStoreTinderLimits(InMemoryPreferences())
        val budget = RequestBudget(day = 20_000, count = 5, cooldownUntilMillis = 99_000, strikesToday = 1, lastHarvestMillis = 7, cooldownReason = StopReason.RefusedSeveral, backoffUntilMillis = 55_000)
        limits.save(budget)
        assertEquals(budget, limits.load())
        limits.save(budget.copy(cooldownReason = null, backoffUntilMillis = 0))
        assertEquals(budget.copy(cooldownReason = null, backoffUntilMillis = 0), limits.load())
    }

    @Test
    fun theCauseAndTheTopCommentsSkipRoundTripAndAnOddPathIsDropped() = runBlocking {
        val disk = InMemoryPreferences()
        val limits = DataStoreTinderLimits(disk)
        val budget = RequestBudget(day = 20_000, cooldownUntilMillis = 99_000, cooldownReason = StopReason.Refused, topCommentsSkipUntilMillis = 77_000, causePath = "/post-comments", causeStatus = 403)
        limits.save(budget)
        assertEquals(budget, limits.load())
        disk.updateData { prefs -> prefs.toMutablePreferences().apply { this[androidx.datastore.preferences.core.stringPreferencesKey("cause_path")] = "/users?author=ktos" } }
        assertEquals(null, limits.load().causePath)
    }

    @Test
    fun aFileFromBeforeTheReasonWasKeptStillLoadsWithAnUnknownReason() = runBlocking {
        val disk = InMemoryPreferences()
        disk.updateData { prefs ->
            prefs.toMutablePreferences().apply {
                this[androidx.datastore.preferences.core.longPreferencesKey("day")] = 20_000L
                this[androidx.datastore.preferences.core.intPreferencesKey("count")] = 9
                this[androidx.datastore.preferences.core.longPreferencesKey("cooldown_until")] = 99_000L
                this[androidx.datastore.preferences.core.intPreferencesKey("strikes")] = 1
            }
        }
        val loaded = DataStoreTinderLimits(disk).load()
        assertEquals(99_000L, loaded.cooldownUntilMillis)
        assertNull(loaded.cooldownReason)
        assertEquals(0L, loaded.backoffUntilMillis)
        assertEquals(9, loaded.count)
    }
}
