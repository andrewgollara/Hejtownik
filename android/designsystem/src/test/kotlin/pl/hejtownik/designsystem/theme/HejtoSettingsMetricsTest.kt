package pl.hejtownik.designsystem.theme

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class HejtoSettingsMetricsTest {

    @Test
    fun theDistancesBetweenAndInsideRowsAreTheNumbersTheDesignAsksFor() {
        assertEquals(0.dp, HejtoSettingsMetrics.rowGap)
        assertEquals(4.dp, HejtoSettingsMetrics.rowTextPadding)
        assertEquals(16.dp, HejtoSettingsMetrics.rowPartsGap)
        assertEquals(4.dp, HejtoSettingsMetrics.controlGap)
        assertEquals(4.dp, HejtoSettingsMetrics.controlRowPadding)
        assertEquals(4.dp, HejtoSettingsMetrics.groupPaddingVertical)
        assertEquals(16.dp, HejtoSettingsMetrics.groupPaddingHorizontal)
        assertEquals(16.dp, HejtoSettingsMetrics.groupMargin)
        assertEquals(8.dp, HejtoSettingsMetrics.subheadingTop)
        assertEquals(4.dp, HejtoSettingsMetrics.subheadingBottom)
        assertEquals(4.dp, HejtoSettingsMetrics.noteVerticalPadding)
    }

    @Test
    fun theControlsAndTheIconsHaveTheirOwnSizes() {
        assertEquals(40.dp, HejtoSettingsMetrics.segmentedHeight)
        assertEquals(20.dp, HejtoSettingsMetrics.infoIcon)
        assertEquals(32.dp, HejtoSettingsMetrics.chevronBadge)
        assertEquals(32.dp, HejtoSettingsMetrics.headerIndent)
    }
}
