package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoDataVizModelTest {

    @Test
    fun ageStepsChangeAtThirtyMinutesTwoHoursAndSixHours() {
        assertEquals(HejtoAgeStep.Fresh, hejtoAgeStep(0))
        assertEquals(HejtoAgeStep.Fresh, hejtoAgeStep(30 * 60_000L - 1))
        assertEquals(HejtoAgeStep.Notice, hejtoAgeStep(30 * 60_000L))
        assertEquals(HejtoAgeStep.Notice, hejtoAgeStep(2 * 3_600_000L - 1))
        assertEquals(HejtoAgeStep.Late, hejtoAgeStep(2 * 3_600_000L))
        assertEquals(HejtoAgeStep.Late, hejtoAgeStep(6 * 3_600_000L - 1))
        assertEquals(HejtoAgeStep.Overdue, hejtoAgeStep(6 * 3_600_000L))
        assertEquals(HejtoAgeStep.Fresh, hejtoAgeStep(-5))
    }

    @Test
    fun ageIsTheLargestWholeUnitRoundedDown() {
        assertEquals(HejtoAge(0, HejtoAgeUnit.Seconds), hejtoAge(999))
        assertEquals(HejtoAge(12, HejtoAgeUnit.Seconds), hejtoAge(12_500))
        assertEquals(HejtoAge(59, HejtoAgeUnit.Seconds), hejtoAge(59_999))
        assertEquals(HejtoAge(1, HejtoAgeUnit.Minutes), hejtoAge(60_000))
        assertEquals(HejtoAge(59, HejtoAgeUnit.Minutes), hejtoAge(3_599_000))
        assertEquals(HejtoAge(1, HejtoAgeUnit.Hours), hejtoAge(3_600_000))
        assertEquals(HejtoAge(23, HejtoAgeUnit.Hours), hejtoAge(86_399_000))
        assertEquals(HejtoAge(3, HejtoAgeUnit.Days), hejtoAge(3 * 86_400_000L + 5))
        assertEquals(HejtoAge(0, HejtoAgeUnit.Seconds), hejtoAge(-4_000))
    }

    @Test
    fun aScreenReaderHearsNothingFinerThanAMinute() {
        assertNull(coarseHejtoAge(0))
        assertNull(coarseHejtoAge(59_999))
        assertEquals(HejtoAge(1, HejtoAgeUnit.Minutes), coarseHejtoAge(60_000))
        assertEquals(coarseHejtoAge(61_000), coarseHejtoAge(119_000))
    }

    @Test
    fun theSevenFreshnessStatesAllHaveATone() {
        assertEquals(7, HejtoFreshnessState.entries.size)
        assertEquals(HejtoTone.Good, HejtoFreshnessState.Live.tone())
        assertTrue(HejtoFreshnessState.Live.isCurrent)
        assertTrue(HejtoFreshnessState.Calm.isCurrent)
        assertTrue(HejtoFreshnessState.entries.filter { it.isCurrent }.size == 2)
    }

    @Test
    fun aPulseNeverLastsMoreThan600MillisecondsAndIsOffUnderReducedMotion() {
        assertTrue(pulseMillis(reducedMotion = false) in 1..600)
        assertEquals(0, pulseMillis(reducedMotion = true))
    }

    @Test
    fun announcementsAreSpacedByTheInterval() {
        assertEquals(0L, announcementDelayMillis(null, 1_000))
        assertEquals(7_000L, announcementDelayMillis(lastAnnouncedAtMillis = 1_000, nowMillis = 4_000))
        assertEquals(0L, announcementDelayMillis(lastAnnouncedAtMillis = 1_000, nowMillis = 11_000))
        assertEquals(0L, announcementDelayMillis(lastAnnouncedAtMillis = 1_000, nowMillis = 50_000))
        assertEquals(HejtoAnnouncementIntervalMillis, announcementDelayMillis(lastAnnouncedAtMillis = 5_000, nowMillis = 1_000))
    }

    @Test
    fun summaryOfNothingOrOneSampleIsEmptyNotFlat() {
        assertTrue(summarizeSparkline(emptyList()).isEmpty)
        assertTrue(summarizeSparkline(listOf(null, null, null)).isEmpty)
        val one = summarizeSparkline(listOf(null, 4f, null))
        assertTrue(one.isEmpty)
        assertEquals(HejtoTrend.Unknown, one.trend)
        assertEquals(1, one.samples)
    }

    @Test
    fun summaryNamesRangeTrendAndInnerGapsOnly() {
        val s = summarizeSparkline(listOf(null, 3f, 5f, null, null, 9f, 17f, null))
        assertEquals(4, s.samples)
        assertEquals(2, s.gaps)
        assertEquals(3f, s.min)
        assertEquals(17f, s.max)
        assertEquals(HejtoTrend.Up, s.trend)
        assertTrue(!s.isEmpty)
    }

    @Test
    fun trendWordsFollowTheFirstAndTheLastSample() {
        assertEquals(HejtoTrend.Down, summarizeSparkline(listOf(10f, 6f, 8f, 2f)).trend)
        assertEquals(HejtoTrend.Flat, summarizeSparkline(listOf(4f, 4f, 4f)).trend)
        assertEquals(HejtoTrend.Flat, summarizeSparkline(listOf(5f, 1f, 9f, 5.2f)).trend)
        assertEquals(HejtoTrend.Up, summarizeSparkline(listOf(5f, 1f, 9f, 8f)).trend)
    }

    @Test
    fun nonFiniteValuesCountAsMissing() {
        val s = summarizeSparkline(listOf(1f, Float.NaN, 3f, Float.POSITIVE_INFINITY, 5f))
        assertEquals(3, s.samples)
        assertEquals(2, s.gaps)
    }

    @Test
    fun valuesAreWrittenPlainlyWithAPolishComma() {
        assertEquals("14", formatSparklineValue(14f))
        assertEquals("0", formatSparklineValue(0.01f))
        assertEquals("3,5", formatSparklineValue(3.5f))
        assertEquals("-2", formatSparklineValue(-2f))
        assertEquals("-1,5", formatSparklineValue(-1.5f))
        assertEquals("1000", formatSparklineValue(1000f))
    }

    @Test
    fun aGapSplitsTheLineAndNothingIsDrawnAcrossIt() {
        val g = sparklineGeometry(listOf(1f, 2f, null, 4f, 5f, 6f), width = 100f, height = 20f, inset = 2f)
        assertEquals(2, g.segments.size)
        assertEquals(2, g.segments[0].size)
        assertEquals(3, g.segments[1].size)
        assertTrue(g.singles.isEmpty())
        val endOfFirst = g.segments[0].last().x
        val startOfSecond = g.segments[1].first().x
        assertTrue(startOfSecond - endOfFirst > 30f, "the missing sample leaves a visible hole")
    }

    @Test
    fun anIsolatedSampleIsADotNotALine() {
        val g = sparklineGeometry(listOf(1f, null, 3f, null, 2f, 4f), width = 60f, height = 20f, inset = 2f)
        assertEquals(1, g.segments.size)
        assertEquals(2, g.singles.size)
    }

    @Test
    fun anEmptySeriesDrawsNothing() {
        val g = sparklineGeometry(listOf(null, null), 50f, 10f, 1f)
        assertTrue(g.segments.isEmpty() && g.singles.isEmpty())
        assertNull(g.last)
    }

    @Test
    fun highValuesAreDrawnHigherAndTheRangeFillsTheHeight() {
        val g = sparklineGeometry(listOf(0f, 10f), width = 40f, height = 24f, inset = 2f)
        val (low, high) = g.segments.single()
        assertEquals(22f, low.y)
        assertEquals(2f, high.y)
        assertEquals(2f, low.x)
        assertEquals(38f, high.x)
        assertEquals(low, g.min)
        assertEquals(high, g.max)
        assertEquals(high, g.last)
    }

    @Test
    fun aConstantSeriesSitsInTheMiddleAndMarksNoExtremes() {
        val g = sparklineGeometry(listOf(3f, 3f, 3f), width = 30f, height = 20f, inset = 2f)
        assertTrue(g.segments.single().all { it.y == 10f })
        assertNull(g.min)
        assertNull(g.max)
    }

    @Test
    fun theNowDotIsOnlyDrawnWhenTheLastSampleExists() {
        assertNotNull(sparklineGeometry(listOf(1f, 2f, 3f), 30f, 10f, 1f).last)
        assertNull(sparklineGeometry(listOf(1f, 2f, null), 30f, 10f, 1f).last)
    }
}
