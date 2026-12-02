package pl.hejtownik.core.repo

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchQueryTest {

    @Test
    fun anUnderscoreGetsABackslashInFront() {
        assertEquals("hyde\\_park", escapeSearchWildcards("hyde_park"))
        assertEquals("\\_\\_a\\_", escapeSearchWildcards("__a_"))
    }

    @Test
    fun aPercentSignGetsABackslashInFront() {
        assertEquals("100\\%", escapeSearchWildcards("100%"))
    }

    @Test
    fun aBackslashIsDoubledSoItReachesTheServerAsTyped() {
        assertEquals("\\\\", escapeSearchWildcards("\\"))
        assertEquals("a\\\\b", escapeSearchWildcards("a\\b"))
    }

    @Test
    fun aTypedBackslashBeforeAnUnderscoreStaysABackslashAndAnUnderscore() {

        assertEquals("a\\\\\\_b", escapeSearchWildcards("a\\_b"))
    }

    @Test
    fun mixedUnderscoresAndPercentsAreEachEscapedOnceInOrder() {
        assertEquals("\\_\\%\\_a\\%\\%", escapeSearchWildcards("_%_a%%"))
        assertEquals("\\%\\_", escapeSearchWildcards("%_"))
    }

    @Test
    fun textWithoutWildcardsIsUntouched() {
        assertEquals("żółć & co", escapeSearchWildcards("żółć & co"))
        assertEquals("", escapeSearchWildcards(""))
    }
}
