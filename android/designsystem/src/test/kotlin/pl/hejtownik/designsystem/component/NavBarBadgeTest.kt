package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavBarBadgeTest {

    @Test
    fun zeroOrLessShowsNoBadge() {
        assertNull(navBarBadgeText(0))
        assertNull(navBarBadgeText(-1))
        assertNull(navBarBadgeText(Int.MIN_VALUE))
    }

    @Test
    fun aNumberUpToNinetyNineIsShownAsItIs() {
        assertEquals("1", navBarBadgeText(1))
        assertEquals("42", navBarBadgeText(42))
        assertEquals("99", navBarBadgeText(99))
    }

    @Test
    fun beyondNinetyNineItIsCapped() {
        assertEquals("99+", navBarBadgeText(100))
        assertEquals("99+", navBarBadgeText(12_345))
        assertEquals("99+", navBarBadgeText(Int.MAX_VALUE))
    }
}
