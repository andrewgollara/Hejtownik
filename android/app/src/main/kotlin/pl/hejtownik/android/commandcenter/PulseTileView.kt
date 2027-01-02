package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import kotlin.time.Duration
import kotlin.time.Instant

enum class TileMode { Loading, Normal, Stale, Error, Hidden }

data class TileView(val mode: TileMode, val age: Duration?, val failure: FailureKind?)

fun tileView(tile: PulseTile, now: Instant, phase: LivePhase): TileView =
    if (tile.source == null) TileView(if (tile.value == null) TileMode.Loading else TileMode.Normal, null, null)
    else widgetView(hasData = tile.value != null, source = tile.source, now = now, phase = phase)

fun widgetView(hasData: Boolean, source: SourceStatus, now: Instant, phase: LivePhase): TileView {
    when (source.availability) {
        SourceAvailability.Hidden, SourceAvailability.Disabled -> return TileView(TileMode.Hidden, null, null)
        else -> Unit
    }
    val last = source.lastSuccessAt
    val age = last?.let { (now - it).coerceAtLeast(Duration.ZERO) }
    val parked = source.availability is SourceAvailability.Parked
    val failed = source.consecutiveFailures > 0 || parked
    val failure = if (parked) FailureKind.BadShape else source.lastFailure
    if (!hasData) return TileView(if (failed) TileMode.Error else TileMode.Loading, age, failure)
    val missed = age != null && source.interval > Duration.ZERO && age / source.interval >= 2.0
    val stale = failed || missed || phase == LivePhase.SessionExpired
    return TileView(if (stale) TileMode.Stale else TileMode.Normal, age, failure)
}
