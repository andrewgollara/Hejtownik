package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class PulseTileViewTest {
    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)
    private val interval = 20.seconds

    private fun source(
        last: Instant? = now - 5.seconds,
        failures: Int = 0,
        failure: FailureKind? = null,
        availability: SourceAvailability = SourceAvailability.Active,
    ) = SourceStatus(last, now + interval, failures, failure, interval, availability)

    private fun view(tile: PulseTile, phase: LivePhase = LivePhase.Running) = tileView(tile, now, phase)

    @Test
    fun noAnswerYetIsASkeletonNotAZero() {
        assertEquals(TileMode.Loading, view(PulseTile(value = null, source = source(last = null))).mode)
    }

    @Test
    fun aFirstAnswerIsNormalAndAZeroIsAValue() {
        assertEquals(TileMode.Normal, view(PulseTile(value = 0, source = source())).mode)
    }

    @Test
    fun aSourceThatFailedBeforeAnyAnswerIsAnErrorWithItsReason() {
        val v = view(PulseTile(value = null, source = source(last = null, failures = 2, failure = FailureKind.Offline)))
        assertEquals(TileMode.Error, v.mode)
        assertEquals(FailureKind.Offline, v.failure)
    }

    @Test
    fun aParkedSourceWithoutDataIsAnErrorOfTheChangedFormat() {
        val v = view(PulseTile(value = null, source = source(last = null, availability = SourceAvailability.Parked(now + 5.minutes))))
        assertEquals(TileMode.Error, v.mode)
        assertEquals(FailureKind.BadShape, v.failure)
    }

    @Test
    fun aValueStaysUntilTwoIntervalsAreMissedThenItIsGreyedWithItsAge() {
        assertEquals(TileMode.Normal, view(PulseTile(value = 3, source = source(last = now - 39.seconds))).mode)
        val old = view(PulseTile(value = 3, source = source(last = now - 3.minutes)))
        assertEquals(TileMode.Stale, old.mode)
        assertEquals(3.minutes, old.age)
    }

    @Test
    fun aFailureWithAValueGreysItAtOnce() {
        assertEquals(TileMode.Stale, view(PulseTile(value = 3, source = source(failures = 1, failure = FailureKind.ServerError))).mode)
    }

    @Test
    fun anExpiredSessionKeepsTheLastValuesGreyed() {
        assertEquals(TileMode.Stale, view(PulseTile(value = 3, source = source()), LivePhase.SessionExpired).mode)
    }

    @Test
    fun aRefusedOrSwitchedOffSourceHasNoTile() {
        assertEquals(TileMode.Hidden, view(PulseTile(value = 3, source = source(availability = SourceAvailability.Hidden))).mode)
        assertEquals(TileMode.Hidden, view(PulseTile(value = 3, source = source(availability = SourceAvailability.Disabled))).mode)
    }

    @Test
    fun aTileOnNoSourceIsAlwaysNormal() {
        assertEquals(TileMode.Normal, view(PulseTile(value = 0)).mode)
    }
}

class LocalDayTest {
    private val saved = TimeZone.getDefault()

    @AfterTest
    fun restore() = TimeZone.setDefault(saved)

    @Test
    fun theDayTurnsAtLocalMidnightNotAtUtcMidnight() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))

        val before = Instant.parse("2026-12-28T22:30:00Z")
        val after = Instant.parse("2026-12-28T23:30:00Z")
        assertEquals(localDayOf(before) + 1, localDayOf(after))
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        assertEquals(localDayOf(before), localDayOf(after))
    }
}
