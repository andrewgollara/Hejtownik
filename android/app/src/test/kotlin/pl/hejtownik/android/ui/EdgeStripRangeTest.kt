package pl.hejtownik.android.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EdgeStripRangeTest {

    @Test
    fun withoutAnInsetTheStripIsAtTheEdgeItself() {
        val range = stripRange(systemZone = 0f, strip = 72f, windowWidth = 1233f, rtl = false)
        assertEquals(0f..72f, range)
    }

    @Test
    fun withAnInsetTheStripBeginsWhereTheSystemsZoneEnds() {
        val range = stripRange(systemZone = 90f, strip = 72f, windowWidth = 1233f, rtl = false)
        assertEquals(90f..162f, range)
        assertFalse(20f in range)
        assertTrue(100f in range)
        assertFalse(200f in range)
    }

    @Test
    fun inRightToLeftTheStripIsMirroredInsideTheWindow() {
        val range = stripRange(systemZone = 90f, strip = 72f, windowWidth = 1233f, rtl = true)
        assertEquals(1071f..1143f, range)
        assertFalse(1223f in range)
        assertTrue(1100f in range)
        assertFalse(20f in range)
    }
}
