package pl.hejtownik.android.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecentSearchesTest {

    @Test
    fun aQueryIsOneTrimmedLineAndABlankOneIsNothing() {
        assertEquals("kot i pies", RecentSearches.normalize("  kot \n  i\tpies  "))
        assertNull(RecentSearches.normalize("   "))
        assertNull(RecentSearches.normalize(""))
        assertEquals(RecentSearches.MAX_LENGTH, RecentSearches.normalize("a".repeat(500))?.length)
    }

    @Test
    fun theNewestIsOnTopAndARepeatMovesUpWithoutDuplicates() {
        var list = emptyList<String>()
        list = RecentSearches.remember(list, "kot")
        list = RecentSearches.remember(list, "pies")
        list = RecentSearches.remember(list, "KOT")
        assertEquals(listOf("KOT", "pies"), list, "the case is not told apart; the newest spelling wins")
    }

    @Test
    fun aBlankQueryChangesNothing() {
        assertEquals(listOf("kot"), RecentSearches.remember(listOf("kot"), "  "))
    }

    @Test
    fun theListIsCappedAtTheMostRecentTen() {
        var list = emptyList<String>()
        for (i in 1..15) list = RecentSearches.remember(list, "q$i")
        assertEquals(RecentSearches.MAX, list.size)
        assertEquals("q15", list.first())
        assertEquals("q6", list.last())
    }

    @Test
    fun forgetRemovesOneEntryWhateverItsCase() {
        assertEquals(listOf("pies"), RecentSearches.forget(listOf("Kot", "pies"), "kot"))
    }

    @Test
    fun encodeAndDecodeRoundTripAndDecodeSurvivesDamage() {
        val list = listOf("kot i pies", "żółw", "a")
        assertEquals(list, RecentSearches.decode(RecentSearches.encode(list)))
        assertEquals(emptyList(), RecentSearches.decode(null))
        assertEquals(emptyList(), RecentSearches.decode(""))
        assertEquals(listOf("a", "b"), RecentSearches.decode("a\n\n  \nA\nb"), "blank lines and repeats are dropped")
        assertEquals(RecentSearches.MAX, RecentSearches.decode((1..30).joinToString("\n") { "q$it" }).size)
    }

    @Test
    fun theMemoryHistoryFollowsTheRules() {
        val history = MemorySearchHistory()
        history.remember("kot")
        history.remember("pies")
        assertEquals(listOf("pies", "kot"), history.recent.value)
        history.forget("KOT")
        assertEquals(listOf("pies"), history.recent.value)
        history.clear()
        assertEquals(emptyList(), history.recent.value)
    }
}
