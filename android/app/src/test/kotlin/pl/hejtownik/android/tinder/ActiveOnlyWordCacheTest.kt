package pl.hejtownik.android.tinder

import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.repo.CachedCandidate
import pl.hejtownik.core.words.StemCount
import kotlin.test.Test
import kotlin.test.assertTrue

class ActiveOnlyWordCacheTest {

    private val person = CachedCandidate("anna", "Kompan", null, 1_000L, 100, mapOf("rower" to StemCount(3, "rower")))

    @Test
    fun aSaveAfterTheWipeWhileTheDeckIsOffWritesNothing() = runTest {
        var active = true
        val inner = MemoryWordCacheStore()
        val cache = ActiveOnlyWordCache(inner) { active }
        cache.saveCandidates(listOf(person))
        assertTrue(!inner.isEmpty())
        active = false
        cache.clear()
        cache.saveCandidates(listOf(person))
        assertTrue(inner.isEmpty(), "a read that outlived the switch brings nothing back")
    }
}
