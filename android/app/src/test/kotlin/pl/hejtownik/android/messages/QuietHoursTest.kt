package pl.hejtownik.android.messages

import pl.hejtownik.android.settings.QuietHoursSetting
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class QuietHoursTest {
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val night = QuietHoursSetting(enabled = true, fromMinute = 22 * 60, toMinute = 7 * 60)

    private fun quiet(setting: QuietHoursSetting, at: String, zone: ZoneId = warsaw) = QuietHours.isQuiet(setting, Instant.parse(at), zone)

    @Test
    fun offIsNeverQuiet() {
        assertFalse(quiet(night.copy(enabled = false), "2026-11-17T23:00:00+01:00"))
    }

    @Test
    fun aWindowThatCrossesMidnightIsQuietOnBothSidesOfIt() {
        assertTrue(quiet(night, "2026-11-17T22:00:00+01:00"), "the start minute is inside")
        assertTrue(quiet(night, "2026-11-17T23:59:00+01:00"))
        assertTrue(quiet(night, "2026-11-18T00:00:00+01:00"))
        assertTrue(quiet(night, "2026-11-18T06:59:00+01:00"))
        assertFalse(quiet(night, "2026-11-18T07:00:00+01:00"), "the end minute is outside: half open")
        assertFalse(quiet(night, "2026-11-17T12:00:00+01:00"))
        assertFalse(quiet(night, "2026-11-17T21:59:00+01:00"))
    }

    @Test
    fun aDaytimeWindowIsQuietInsideItOnly() {
        val lunch = QuietHoursSetting(enabled = true, fromMinute = 12 * 60, toMinute = 13 * 60)
        assertTrue(quiet(lunch, "2026-11-17T12:30:00+01:00"))
        assertFalse(quiet(lunch, "2026-11-17T13:00:00+01:00"))
        assertFalse(quiet(lunch, "2026-11-17T11:59:00+01:00"))
    }

    @Test
    fun aWindowWithEqualEndsIsEmptyNotAllDay() {
        assertFalse(quiet(QuietHoursSetting(enabled = true, fromMinute = 600, toMinute = 600), "2026-11-17T10:00:00+01:00"))
    }

    @Test
    fun theWindowIsTheLocalWallClockOfTheZoneSoDaylightSavingMovesIt() {

        assertTrue(quiet(night, "2026-07-15T20:30:00Z", warsaw))
        assertFalse(quiet(night, "2026-07-15T19:30:00Z", warsaw), "21:30 summer time")

        assertFalse(quiet(night, "2026-01-15T20:30:00Z", warsaw), "21:30 winter time")
        assertTrue(quiet(night, "2026-01-15T21:30:00Z", warsaw), "22:30 winter time")
    }

    @Test
    fun theSameInstantIsDifferentInTwoZones() {
        val instant = "2026-11-17T21:30:00Z"
        assertTrue(quiet(night, instant, warsaw))
        assertFalse(quiet(night, instant, ZoneId.of("Europe/London")))
    }

    @Test
    fun theHoursAfterTheSpringForwardJumpAreStillCounted() {
        val setting = QuietHoursSetting(enabled = true, fromMinute = 0, toMinute = 6 * 60)

        assertTrue(quiet(setting, "2026-03-29T05:59:00+02:00"))
        assertFalse(quiet(setting, "2026-03-29T06:00:00+02:00"))
        assertEquals(true, quiet(setting, "2026-03-29T03:30:00+02:00"))
    }
}
