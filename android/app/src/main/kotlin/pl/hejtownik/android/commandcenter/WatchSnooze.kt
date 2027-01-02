package pl.hejtownik.android.commandcenter

import java.time.ZoneId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal object WatchSnooze {
    val Day: Duration = 24.hours
    val Week: Duration = 7.days
    val Hour: Duration = 1.hours

    fun untilTomorrow(now: Instant, zone: ZoneId = ZoneId.systemDefault()): Instant {
        val start = java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone)
        return Instant.fromEpochMilliseconds(start.toInstant().toEpochMilli())
    }
}
