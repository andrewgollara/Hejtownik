package pl.hejtownik.android.settings

import pl.hejtownik.android.messages.QuietHours
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class QuietHoursSettingTest {

    @Test
    fun aMinuteIsShownOnThe24HourClockWithTwoDigitsEach() {
        assertEquals("00:00", QuietHoursSetting.format(0))
        assertEquals("07:05", QuietHoursSetting.format(7 * 60 + 5))
        assertEquals("22:00", QuietHoursSetting.format(22 * 60))
        assertEquals("23:59", QuietHoursSetting.format(QuietHoursSetting.MINUTES_PER_DAY - 1))
    }

    @Test
    fun aDamagedMinuteIsShownAsMidnightNotAsGarbage() {
        assertEquals("00:00", QuietHoursSetting.format(-1))
        assertEquals("00:00", QuietHoursSetting.format(1440))
    }

    @Test
    fun aPickedHourAndMinuteBecomeTheMinuteOfTheDayAndRoundTrip() {
        assertEquals(23 * 60 + 30, QuietHoursSetting.minuteOf(23, 30))
        assertEquals(0, QuietHoursSetting.minuteOf(0, 0))
        for (minute in listOf(0, 59, 60, 7 * 60 + 15, 12 * 60, 1439)) {
            assertEquals(minute, QuietHoursSetting.minuteOf(minute / 60, minute % 60))
        }
        assertEquals(23 * 60 + 59, QuietHoursSetting.minuteOf(99, 99), "out of range is clamped into the day")
    }

    @Test
    fun theDefaultWindowCrossesMidnightAndAnEqualWindowIsEmpty() {
        val default = QuietHoursSetting()
        assertTrue(default.crossesMidnight)
        assertFalse(default.isEmptyWindow)
        assertFalse(QuietHoursSetting(fromMinute = 6 * 60, toMinute = 8 * 60).crossesMidnight)
        assertTrue(QuietHoursSetting(fromMinute = 600, toMinute = 600).isEmptyWindow)
    }

    @Test
    fun theNoteTheScreenShowsAgreesWithWhatQuietHoursDoesWithTheWindow() {
        val warsaw = ZoneId.of("Europe/Warsaw")
        val midnightNight = Instant.parse("2026-11-17T23:30:00+01:00")
        val crossing = QuietHoursSetting(enabled = true, fromMinute = 22 * 60, toMinute = 7 * 60)
        assertTrue(crossing.crossesMidnight && QuietHours.isQuiet(crossing, midnightNight, warsaw), "an overnight window is quiet after 22:00 and the row says it runs through midnight")
        val empty = QuietHoursSetting(enabled = true, fromMinute = 600, toMinute = 600)
        assertTrue(empty.isEmptyWindow && !QuietHours.isQuiet(empty, Instant.parse("2026-11-17T10:00:00+01:00"), warsaw), "an empty window is never quiet and the row says so")
    }

    @Test
    fun afterTheClocksGoBackTheWindowStillEndsAtSevenOnTheLocalClock() {
        val warsaw = ZoneId.of("Europe/Warsaw")
        val setting = QuietHoursSetting(enabled = true, fromMinute = 22 * 60, toMinute = 7 * 60)

        assertTrue(QuietHours.isQuiet(setting, Instant.parse("2027-10-31T06:30:00+01:00"), warsaw))
        assertFalse(QuietHours.isQuiet(setting, Instant.parse("2027-10-31T07:00:00+01:00"), warsaw))
    }
}
