package pl.hejtownik.android.feed

import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

interface RelativeTimeStrings {
    val justNow: String
    fun minutesAgo(minutes: Int): String
    fun hoursAgo(hours: Int): String
    val yesterday: String
    fun daysAgo(days: Int): String
}

fun formatRelativeTime(createdAt: Instant, now: Instant, zone: ZoneId, strings: RelativeTimeStrings): String {
    val age = now - createdAt
    if (age < 1.minutes) return strings.justNow
    if (age < 1.hours) return strings.minutesAgo(age.inWholeMinutes.toInt())
    if (age < 1.days) return strings.hoursAgo(age.inWholeHours.toInt())
    val created = createdAt.localDate(zone)
    val calendarDays = ChronoUnit.DAYS.between(created, now.localDate(zone))
    return when {

        calendarDays < 1 -> strings.hoursAgo(age.inWholeHours.toInt())
        calendarDays == 1L -> strings.yesterday
        calendarDays < 7 -> strings.daysAgo(calendarDays.toInt())

        else -> String.format(Locale.ROOT, "%02d.%02d.%d", created.dayOfMonth, created.monthValue, created.year)
    }
}

private fun Instant.localDate(zone: ZoneId) =
    JavaInstant.ofEpochMilli(toEpochMilliseconds()).atZone(zone).toLocalDate()
