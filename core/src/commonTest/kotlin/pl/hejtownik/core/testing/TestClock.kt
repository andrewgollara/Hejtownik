@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.testing

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class TestClock(var current: Instant = Instant.fromEpochMilliseconds(1_790_751_775_000L)) : Clock {
    override fun now(): Instant = current
}
