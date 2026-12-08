package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

class ThrobberStyleTest {

    @Test
    fun theStoredWordsAreFixedAndRoundTrip() {
        assertEquals(listOf("standard", "sheep", "astronaut"), ThrobberStyle.entries.map { it.stored })
        for (style in ThrobberStyle.entries) assertEquals(style, ThrobberStyle.fromStored(style.stored, legacySheep = null))
    }

    @Test
    fun nothingStoredOrAnUnknownWordIsTheStandardOne() {
        assertEquals(ThrobberStyle.Standard, ThrobberStyle.fromStored(null, legacySheep = null))
        assertEquals(ThrobberStyle.Standard, ThrobberStyle.fromStored("from-the-future", legacySheep = true))
        assertEquals(ThrobberStyle.Standard, ThrobberStyle.fromStored("", legacySheep = null))
    }

    @Test
    fun theOldSwitchMigratesOnlyWhenNoNewChoiceWasStored() {
        assertEquals(ThrobberStyle.Sheep, ThrobberStyle.fromStored(null, legacySheep = true))
        assertEquals(ThrobberStyle.Standard, ThrobberStyle.fromStored(null, legacySheep = false))
        assertEquals(ThrobberStyle.Astronaut, ThrobberStyle.fromStored("astronaut", legacySheep = true))
        assertEquals(ThrobberStyle.Standard, ThrobberStyle.fromStored("standard", legacySheep = true))
    }

    @Test
    fun theThrobbersAreOneAndAHalfTimesTheSlot() {
        assertEquals(1.5f, ThrobberMetrics.Scale)
        assertEquals(36f, ThrobberMetrics.artSide(androidx.compose.ui.unit.Dp(24f)).value)
        assertEquals(72f, ThrobberMetrics.artSide(SheepMetrics.indicator).value)
    }
}
