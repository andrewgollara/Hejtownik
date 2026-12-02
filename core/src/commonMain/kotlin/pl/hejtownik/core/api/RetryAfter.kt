@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.api

import io.ktor.http.fromHttpToGmtDate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal object RetryAfter {
    fun parse(header: String?, now: Instant): Duration? {
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        value.toLongOrNull()?.let { return it.coerceAtLeast(0).seconds }
        val date = try {
            value.fromHttpToGmtDate()
        } catch (e: Exception) {
            return null
        }
        return (date.timestamp - now.toEpochMilliseconds()).coerceAtLeast(0).milliseconds
    }
}
