package pl.hejtownik.android.feed

import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RelativeTimeTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val now = Instant.parse("2026-10-04T12:00:00+02:00")

    private fun label(createdAt: String, nowAt: Instant = now, zone: ZoneId = warsaw): String =
        formatRelativeTime(Instant.parse(createdAt), nowAt, zone, TestRelativeTimeStrings)

    @Test
    fun underAMinuteIsJustNow() {
        assertEquals("teraz", label("2026-10-04T12:00:00+02:00"))
        assertEquals("teraz", label("2026-10-04T11:59:01+02:00"))
    }

    @Test
    fun aTimestampInTheFutureIsJustNowNotANegativeAge() {

        assertEquals("teraz", label("2026-10-04T12:03:00+02:00"))
        assertEquals("teraz", label("2026-10-05T12:00:00+02:00"))
    }

    @Test
    fun minutesCoverTheNumbersWherePolishPluralsChange() {

        assertEquals("1 min temu", label("2026-10-04T11:59:00+02:00"))
        assertEquals("2 min temu", label("2026-10-04T11:58:00+02:00"))
        assertEquals("5 min temu", label("2026-10-04T11:55:00+02:00"))
        assertEquals("22 min temu", label("2026-10-04T11:38:00+02:00"))
        assertEquals("25 min temu", label("2026-10-04T11:35:00+02:00"))
        assertEquals("59 min temu", label("2026-10-04T11:00:01+02:00"))
    }

    @Test
    fun hoursStartAtSixtyMinutesAndRunToTwentyFour() {
        assertEquals("1 godz. temu", label("2026-10-04T11:00:00+02:00"))
        assertEquals("2 godz. temu", label("2026-10-04T10:00:00+02:00"))
        assertEquals("5 godz. temu", label("2026-10-04T07:00:00+02:00"))
        assertEquals("11 godz. temu", label("2026-10-04T01:00:00+02:00"))
        assertEquals("22 godz. temu", label("2026-10-03T14:00:00+02:00"))
        assertEquals("23 godz. temu", label("2026-10-03T12:00:01+02:00"))
    }

    @Test
    fun lessThanADayAgoIsHoursEvenAcrossMidnight() {

        val nowAt = Instant.parse("2026-10-04T01:00:00+02:00")
        assertEquals("1 godz. temu", label("2026-10-03T23:30:00+02:00", nowAt))
    }

    @Test
    fun theCalendarDayBeforeIsYesterdayOnceADayHasPassed() {
        assertEquals("wczoraj", label("2026-10-03T12:00:00+02:00"))
        assertEquals("wczoraj", label("2026-10-03T08:00:00+02:00"))
        assertEquals("wczoraj", label("2026-10-03T00:00:00+02:00"))
    }

    @Test
    fun twoToSixDaysAreCountedInCalendarDays() {
        assertEquals("2 dni temu", label("2026-10-02T23:00:00+02:00"))
        assertEquals("2 dni temu", label("2026-10-02T12:00:00+02:00"))
        assertEquals("5 dni temu", label("2026-09-29T12:00:00+02:00"))
        assertEquals("6 dni temu", label("2026-09-28T01:00:00+02:00"))
    }

    @Test
    fun aWeekOrMoreIsADate() {
        assertEquals("27.09.2026", label("2026-09-27T12:00:00+02:00"))
        assertEquals("05.01.2025", label("2025-01-05T08:30:00+01:00"))
        assertEquals("31.12.2019", label("2019-12-31T23:59:59+01:00"))
    }

    @Test
    fun theDayBoundaryFollowsTheZoneItIsAskedFor() {

        val nowAt = Instant.parse("2026-10-04T22:30:00Z")
        val createdAt = "2026-10-03T21:00:00Z"
        assertEquals("2 dni temu", label(createdAt, nowAt, warsaw))
        assertEquals("wczoraj", label(createdAt, nowAt, ZoneId.of("UTC")))
    }

    @Test
    fun aTimestampWithAnotherOffsetIsComparedByTheInstant() {

        assertEquals("teraz", label("2026-10-04T10:00:00-04:00"))

        assertEquals("3 godz. temu", label("2026-10-04T03:00:00-04:00"))
    }

    @Test
    fun theDateKeepsLatinDigitsWhateverNumberingSystemTheDeviceUses() {

        val previous = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("pl-PL-u-nu-arab"))
        try {
            assertEquals("05.01.2025", label("2025-01-05T08:30:00+01:00"))
            assertEquals("27.09.2026", label("2026-09-27T12:00:00+02:00"))
        } finally {
            Locale.setDefault(previous)
        }
    }
}
